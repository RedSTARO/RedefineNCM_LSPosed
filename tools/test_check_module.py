from io import BytesIO
import unittest
from zipfile import ZipFile

from check_module import KMP_UI, check_class_namespace, check_manifest, check_xposed_metadata


class ModuleMetadataTest(unittest.TestCase):
    def check(self, static_scope='false', scope=None):
        with ZipFile(BytesIO(), 'w') as archive:
            archive.writestr('META-INF/xposed/java_init.list', 'com.redstar.redefinencm.NcmModule\n')
            archive.writestr('META-INF/xposed/module.prop',
                             f'minApiVersion=102\ntargetApiVersion=102\nstaticScope={static_scope}\n')
            if scope is not None:
                archive.writestr('META-INF/xposed/scope.list', scope)
            return check_xposed_metadata(archive)

    def test_dynamic_scope_without_list(self):
        self.assertEqual('com.redstar.redefinencm.NcmModule', self.check())

    def test_reject_static_scope_or_packaged_list(self):
        with self.assertRaises(SystemExit):
            self.check(static_scope='true')
        for scope in ['', 'com.redstar.redefinencm.music\n']:
            with self.subTest(scope=scope), self.assertRaises(SystemExit):
                self.check(scope=scope)


class ModuleNamespaceTest(unittest.TestCase):
    def test_vendored_presentation_and_generated_classes(self):
        for name in ('ui/screen/NowPlayingScreenKt', 'ui/component/AutoHideMiniPlayerControllerKt',
                     'player/PlatformPlayer$canSeek$1', 'i18n/AppStringsKt'):
            with self.subTest(name=name):
                check_class_namespace(KMP_UI + name)

    def test_old_application_and_unrelated_kmp_services_are_not_ui(self):
        for name in ('com/leejlredstar/redefinencm/NcmModule', KMP_UI + 'NcmModule',
                     KMP_UI + 'player/PlatformPlayerService', KMP_UI + 'ui/other/Activity',
                     'other/' + KMP_UI + 'ui/amll/NativeAmllScreenKt'):
            with self.subTest(name=name), self.assertRaises(SystemExit):
                check_class_namespace(name)


class SettingsManifestTest(unittest.TestCase):
    tree = b'''E: manifest
  A: package="com.redstar.redefinencm"
  E: queries
    E: package
      A: android:name="com.netease.cloudmusic"
    E: package
      A: android:name="com.redstar.lsposed"
  E: application
    E: activity
      A: android:name="com.redstar.settings.ModuleActivity"
      A: android:exported=true
      A: android:configChanges=0x00000070
      A: android:windowSoftInputMode=0x00000010
      A: android:resizeableActivity=true
      E: intent-filter
        E: action
          A: android:name="android.intent.action.MAIN"
        E: category
          A: android:name="de.robv.android.xposed.category.MODULE_SETTINGS"
      E: intent-filter
        E: action
          A: android:name="com.redstar.lsposed.action.MODULE_SETTINGS"
        E: category
          A: android:name="android.intent.category.DEFAULT"
      E: meta-data
        A: android:name="com.redstar.lsposed.API"
        A: android:value=1
      E: meta-data
        A: android:name="com.redstar.lsposed.SUMMARY"
        A: android:value="Playback"
    E: activity-alias
      A: android:name="com.redstar.redefinencm.RedStarLauncher"
      A: android:targetActivity="com.redstar.settings.ModuleActivity"
      A: android:exported=true
      E: intent-filter
        E: action
          A: android:name="android.intent.action.MAIN"
        E: category
          A: android:name="android.intent.category.LAUNCHER"
    E: provider
      A: android:name="com.redstar.redefinencm.SettingsProvider"
      A: android:authorities="com.redstar.redefinencm.redstar.settings"
      A: android:exported=true
    E: provider
      A: android:name="com.redstar.redefinencm.HostSettingsProvider"
      A: android:authorities="com.redstar.redefinencm.host"
      A: android:exported=false
      E: grant-uri-permission
        A: android:path="/settings"
'''

    def test_require_distinct_trust_boundaries_and_routes(self):
        check_manifest(self.tree)
        for token, invalid in [(b'exported=false', b'exported=true'), (b'path=', b'pathPrefix='),
                               (b'resizeableActivity=true', b'resizeableActivity=false'),
                               (b'0x00000070', b'0x000000f0'), (b'0x00000010', b'0x00000030'),
                               (b'/settings', b'/'), (b'value=1', b'value="1"'), (b'LAUNCHER', b'DEFAULT'),
                               (b'com.netease.cloudmusic', b'com.redstar.redefinencm.music')]:
            with self.subTest(token=token), self.assertRaises(SystemExit):
                check_manifest(self.tree.replace(token, invalid))
        with self.assertRaises(SystemExit):
            check_manifest(self.tree + b'    E: receiver\n')
