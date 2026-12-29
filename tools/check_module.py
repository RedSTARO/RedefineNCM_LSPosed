"""Check the packaged APK, not just the source tree. Requires Android Build Tools on PATH."""

import hashlib
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path
from zipfile import ZipFile

PACKAGE = "com.redstar.redefinencm"
ACTIVITY = "com.redstar.settings.ModuleActivity"
SETTINGS_PROVIDER = f"{PACKAGE}.SettingsProvider"
HOST_PROVIDER = f"{PACKAGE}.HostSettingsProvider"
KMP_UI = "com/leejlredstar/redefinencm/kmp/"
KMP_CLASS = re.compile(re.escape(KMP_UI) + (
    r'(?:ui/(?:adaptive|amll|component|icon|screen|theme)/[^/]+|'
    r'(?:i18n/AppStrings(?:Kt)?|'
    r'player/(?:MediaInfo|PlatformPlayer(?:Kt)?))(?:\$[^/]+)?)'
))


def require(condition, reason):
    if not condition:
        raise SystemExit(reason)


def check_class_namespace(cls):
    if 'leejl' in cls.lower():
        require(KMP_CLASS.fullmatch(cls), f'Unexpected class outside KMP presentation: {cls}')


def check_xposed_metadata(archive):
    def resource(name):
        return archive.read("META-INF/xposed/" + name).decode("utf-8").strip()

    entry = resource("java_init.list")
    require(entry == f"{PACKAGE}.NcmModule", "Unexpected module entry")
    require("META-INF/xposed/scope.list" not in archive.namelist(), "Unexpected fixed module scope")
    props = dict(line.split("=", 1) for line in resource("module.prop").splitlines())
    require(props == {"minApiVersion": "102", "targetApiVersion": "102", "staticScope": "false"},
            "Unexpected Xposed metadata")
    return entry


def parse_xmltree(tree):
    """Recover parentage from aapt2 dump xmltree; use compiled values, not Raw strings."""
    root = ET.Element('root')
    stack = [(-1, root)]
    for line in tree.decode('utf-8').splitlines():
        if tag := re.match(r'^( *)E: (\S+)', line):
            depth = len(tag[1])
            while stack[-1][0] >= depth:
                stack.pop()
            stack.append((depth, ET.SubElement(stack[-1][1], tag[2])))
        elif attr := re.match(r'\s*A: (?:http://schemas.android.com/apk/res/android:|android:)?'
                              r'(\w+)(?:\(0x\w+\))?=(.*)', line):
            value = attr[2].split(' (Raw: ', 1)[0]
            # An API integer or boolean is not interchangeable with a quoted string.
            if attr[1] not in {'value', 'enabled', 'exported'}:
                value = value.strip('"')
            node = stack[-1][1]
            require(attr[1] not in node.attrib, f'Duplicate attribute on {node.tag}: {attr[1]}')
            node.set(attr[1], value)
    require(len(root) == 1 and root[0].tag == 'manifest', 'Unexpected aapt2 manifest tree')
    return root[0]


def check_manifest(tree):
    manifest = parse_xmltree(tree)
    require(manifest.get('package') == PACKAGE, 'Unexpected module application ID')
    for node in manifest:
        require(node.tag in {'uses-sdk', 'queries', 'application'}, f'Unexpected manifest tag: {node.tag}')
    queries = sorted((n.tag, n.get('name', '')) for n in manifest.findall('queries/*'))
    require(queries == [('package', 'com.netease.cloudmusic'), ('package', 'com.redstar.lsposed')],
            f'Unexpected package visibility: {queries}')
    require(len(manifest.findall('application')) == 1, 'Expected one application')
    app = manifest.find('application')
    require(app.get('enabled', 'true') == 'true', 'Disabled application')

    # badging can omit launchable-activity for an alias. Check the actual filters and
    # consume each allowed component exactly once, including non-exported providers.
    remaining = [node for node in app if node.tag != 'uses-library']

    def component(tag, name, **attrs):
        node = next((n for n in remaining if n.tag == tag and n.get('name') == name), None)
        require(node is not None, f'Missing {tag}: {name}')
        remaining.remove(node)
        actual = {k: v for k, v in node.attrib.items() if k not in {'name', 'enabled', 'theme'}}
        require(node.get('enabled', 'true') == 'true' and actual == attrs,
                f'Unexpected {tag} attributes for {name}: {node.attrib}')
        return node

    def filters(node, *pairs):
        require(all(n.tag in {'intent-filter', 'meta-data'} for n in node),
                f"Unexpected child on {node.get('name')}")
        actual = [sorted((child.tag, child.get('name', '')) for child in intent)
                  for intent in node.findall('intent-filter')]
        expected = [[('action', action), ('category', category)] for action, category in pairs]
        require(sorted(actual) == sorted(expected), f"Unexpected filters on {node.get('name')}: {actual}")

    main = 'android.intent.action.MAIN'
    # Keyboard / keyboardHidden / navigation only; rotations still use normal state restoration.
    activity = component('activity', ACTIVITY, exported='true', resizeableActivity='true',
                         configChanges='0x00000070', windowSoftInputMode='0x00000010')
    filters(activity, (main, 'de.robv.android.xposed.category.MODULE_SETTINGS'),
            ('com.redstar.lsposed.action.MODULE_SETTINGS', 'android.intent.category.DEFAULT'))
    api = activity.findall("meta-data[@name='com.redstar.lsposed.API']")
    require([m.get('value') for m in api] == ['1'], 'Missing or invalid RedSTAR API version')
    summary = activity.findall("meta-data[@name='com.redstar.lsposed.SUMMARY']")
    require(len(summary) == 1 and summary[0].get('value', '').strip('" '), 'Missing RedSTAR subtitle')
    alias = component('activity-alias', f'{PACKAGE}.RedStarLauncher', exported='true', targetActivity=ACTIVITY)
    require(list(app).index(activity) < list(app).index(alias), 'Launcher alias must follow its target')
    filters(alias, (main, 'android.intent.category.LAUNCHER'))

    settings = component('provider', SETTINGS_PROVIDER, exported='true', authorities=f'{PACKAGE}.redstar.settings')
    require(len(settings) == 0, 'Unexpected settings provider children')
    host = component('provider', HOST_PROVIDER, exported='false', authorities=f'{PACKAGE}.host')
    require(len(host) == 1 and host[0].tag == 'grant-uri-permission' and host[0].attrib == {'path': '/settings'},
            'Host provider must grant only the /settings URI')
    require(not remaining, f"Unexpected components: {[(n.tag, n.get('name')) for n in remaining]}")


def verify(apk):
    with ZipFile(apk) as archive, tempfile.TemporaryDirectory() as tmp:
        entry = check_xposed_metadata(archive)
        # The player calls a ButtonGroup overload removed by alpha22. A runtime-only
        # window-size-class dependency used to silently upgrade the APK but not the compiler.
        require(archive.read('META-INF/androidx.compose.material3_material3.version').strip() == b'1.5.0-alpha17',
                'Unexpected Material3 runtime for the lyric controller')
        expected = {name.replace('.', '/') for name in (
            entry, ACTIVITY, SETTINGS_PROVIDER, HOST_PROVIDER,
            f'{PACKAGE}.HostRuntime', f'{PACKAGE}.ui.PlayerScreenKt',
            f'{PACKAGE}.lyrics.LyricsRepository', f'{PACKAGE}.amll.AmllLyricViewportKt',
            f'{PACKAGE}.playback.AndroidPlaybackPort',
        )}
        expected.update(KMP_UI + name for name in (
            'ui/screen/NowPlayingScreenKt',
            'ui/screen/LandscapeNowPlayingKt', 'ui/amll/NativeAmllScreenKt',
            'ui/component/AutoHideMiniPlayerControllerKt',
        ))
        for interface, implementation in (
            ('internal.MainDispatcherFactory', 'AndroidDispatcherFactory'),
            ('CoroutineExceptionHandler', 'AndroidExceptionPreHandler'),
        ):
            service = 'META-INF/services/kotlinx.coroutines.' + interface
            provider = 'kotlinx.coroutines.android.' + implementation
            require(service in archive.namelist() and archive.read(service).decode().strip() == provider,
                    'Missing Android coroutine provider: ' + provider)
            expected.add(provider.replace('.', '/'))
        require('lib/arm64-v8a/libandroidx.graphics.path.so' in archive.namelist(), 'Missing ARM64 path renderer')
        require(not any(n.startswith(('assets/npatch/', 'assets/xposed_init')) for n in archive.namelist()),
                'An embedded host or a legacy module entry is not allowed')
        for name in archive.namelist():
            if not re.fullmatch(r"classes\d*\.dex", name):
                continue
            dex = Path(tmp) / name
            content = archive.read(name)
            # Vendored KMP UI retains its upstream namespace; no other legacy module IDs are valid.
            remaining = content.replace(KMP_UI.encode(), b'').replace(KMP_UI.replace('/', '.').encode(), b'')
            require(b'leejl' not in remaining.lower(), 'Unexpected legacy namespace outside KMP UI')
            dex.write_bytes(content)
            dump = subprocess.check_output(["dexdump", str(dex)]).decode("utf-8", errors="replace")
            for block in re.split(r"(?m)^Class #\d+\s+-", dump):
                match = re.search(r"Class descriptor\s+: 'L([^;]+);'", block)
                if not match:
                    continue
                cls = match[1]
                check_class_namespace(cls)
                require(not cls.startswith(("io/github/libxposed/", PACKAGE.replace(".", "/") + "/demo/",
                                            "androidx/compose/ui/test/")), f"Unexpected class in module: {cls}")
                expected.discard(cls)
                if cls == entry.replace(".", "/"):
                    require("'Lio/github/libxposed/api/XposedModule;'" in block, "Wrong superclass")
                    methods = set(re.findall(r"name\s+: '([^']+)'", block))
                    require({"<init>", "onModuleLoaded", "onPackageReady"} <= methods, "Missing API 102 callbacks")
        require(not expected, f"Missing production code: {sorted(expected)}")
    manifest = subprocess.check_output(["aapt2", "dump", "badging", str(apk)])
    require(f"package: name='{PACKAGE}'".encode() in manifest, "Unexpected module application ID")
    permissions = set(re.findall(rb"uses-permission[^:]*: name='([^']+)'", manifest))
    require(not permissions, f"Unexpected module permission: {permissions}")
    tree = subprocess.check_output(["aapt2", "dump", "xmltree", str(apk), "--file", "AndroidManifest.xml"])
    check_manifest(tree)
    print(hashlib.sha256(apk.read_bytes()).hexdigest(), apk)


if __name__ == "__main__":
    require(len(sys.argv) > 1, "Usage: python tools/check_module.py module.apk [...]")
    for arg in sys.argv[1:]:
        verify(Path(arg))
