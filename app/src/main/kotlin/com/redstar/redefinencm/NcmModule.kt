package com.redstar.redefinencm

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.Context
import android.content.pm.PackageManager
import android.media.session.MediaSession
import android.os.Build
import android.os.Process
import android.util.Log
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import io.github.libxposed.api.error.XposedFrameworkError

// These names bound startup compatibility, not UI or session discovery.
internal const val HOST = "com.redstar.redefinencm.music"
internal const val HOST_CODE = "com.netease.cloudmusic"
internal const val TAG = "RedefineNCM"

internal fun inScope(process: String?, packageName: String, firstPackage: Boolean, mainProcess: String? = null) =
    firstPackage && packageName.isNotBlank() && process == (mainProcess?.takeIf { it.isNotBlank() } ?: packageName)

// A matching process alone is not sufficient: do not hook unrelated applications. Resolve
// signatures without initializing the host service or invoking any of its business methods.
private fun hasPlaybackApi(loader: ClassLoader): Boolean {
    val service = loader.loadClass("$HOST_CODE.service.MainProcessPlayService")
    val current = service.getMethod("getPlayingMusicInfo")
    return java.lang.reflect.Modifier.isStatic(current.modifiers) &&
        current.returnType.getMethod("getFilterMusicId").returnType == Long::class.javaPrimitiveType
}

class NcmModule : XposedModule() {
    private var process: String? = null
    private var registered = false
    private var installed = false
    private var slimStore: SlimStore? = null
    private var settingsSync: HostSettingsSync? = null
    private var hostHooked = false
    private val local = ProcessSessions()

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        if (!param.isSystemServer) process = param.processName
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (registered || process == null || !param.isFirstPackage) return
        val owner = param.packageName
        val info = optional("Application identity") { param.applicationInfo } ?: return
        if (info.packageName != owner || !inScope(process, owner, true, info.processName)) return
        val loader = optional("Host loader") { param.classLoader } ?: return
        // Some builds only expose the application or the native UI before Application.onCreate.
        if (optional("Playback API") { hasPlaybackApi(loader) } != true &&
            optional("Music application") {
                Application::class.java.isAssignableFrom(loader.loadClass("$HOST_CODE.CloudMusicApplication"))
            } != true && optional("Native playback UI") {
                android.view.ViewGroup::class.java.isAssignableFrom(loader.loadClass("$HOST_CODE.ui.PlayerContainerRelativeLayout")) &&
                    android.widget.TextView::class.java.isAssignableFrom(loader.loadClass("$HOST_CODE.ui.PlayerPageMarqueeTextView"))
            } != true) return
        if (process == owner && (owner == HOST || owner == HOST_CODE)) optional("NIS compatibility") {
            if (owner == HOST || frameworkName == "LSPosed" || frameworkName == "NPatch") hookNewApplication(owner)
        }
        if (BuildConfig.HARD_SLIM) optional("Stripped activities") {
            installHardWebLaunchGuard(owner) { method, interceptor ->
                optional("Activity launch guard") { hook(method).intercept(interceptor) }
            }
        }
        optional("Application lifecycle") { install(owner) }
    }

    // API 102 reports registration failures as Error, not Exception. Only isolate failures in
    // our code. The host method and its exceptions always pass through exactly once.
    private inline fun <T> optional(operation: String, block: () -> T): T? {
        return try {
            block()
        } catch (error: Throwable) {
            if (error !is Exception && error !is LinkageError && error !is XposedFrameworkError) throw error
            Log.w(TAG, "$operation unavailable: ${error.javaClass.simpleName}")
            null
        }
    }

    private fun hookNewApplication(owner: String) {
        val candidates = Instrumentation::class.java.methods
            .filter { it.name == "newApplication" }
        // LoadedApk calls this overload on Android; keep the other overload as a fallback.
        val methods = candidates.filter { it.parameterTypes.firstOrNull() == ClassLoader::class.java }
            .ifEmpty { candidates }
        for (method in methods) {
            try {
                hook(method).intercept { chain ->
                    try {
                        val loader = when (val first = chain.getArg(0)) {
                            is ClassLoader -> first
                            is Class<*> -> first.classLoader
                            else -> null
                        }
                        val context = chain.getArg(method.parameterCount - 1) as? Context
                        if (loader != null && context?.packageName == owner) {
                            val originalId = owner == HOST_CODE
                            val flags = if (originalId) PackageManager.GET_META_DATA else 0
                            val info = context.packageManager.getPackageInfo(owner, flags)
                            // The same ID may belong to an unmodified installation. Only use its
                            // startup compatibility path when the installed manifest is patched;
                            // the loader records this marker under the "npatch" key. No build
                            // number gates this: the NIS wrapper classes below decide.
                            if (!originalId || !info.applicationInfo?.metaData?.getString("npatch").isNullOrBlank()) {
                                hookHostSecurity(loader)
                            }
                        }
                    } catch (error: Throwable) {
                        Log.w(TAG, "NIS host lookup failed: ${error.javaClass.simpleName}")
                    }
                    chain.proceed()
                }
            } catch (error: Throwable) {
                Log.w(TAG, "newApplication hook unavailable: ${error.javaClass.simpleName}")
            }
        }
    }

    private fun hookHostSecurity(loader: ClassLoader) {
        if (hostHooked) return
        hostHooked = true
        try {
            val dialog = Class.forName("com.netease.nis.wrapper.NEDialog", false, loader)
            for (method in dialog.declaredMethods) {
                if (method.name !in setOf("exitApp", "showRiskMessage", "showProbation", "showDialog", "showToast")) {
                    continue
                }
                try {
                    hook(method).intercept { chain ->
                        Log.d(TAG, "Suppressed NIS dialog exit: ${method.name}")
                        if (method.name == "exitApp") true else null
                    }
                } catch (error: Throwable) {
                    Log.w(TAG, "NIS dialog hook unavailable: ${method.name}")
                }
            }
        } catch (error: Throwable) {
            Log.w(TAG, "NIS dialog class unavailable: ${error.javaClass.simpleName}")
        }
        try {
            val jni = Class.forName("com.netease.nis.wrapper.MyJni", false, loader)
            val nisApplication = Class.forName("com.netease.nis.wrapper.MyApplication", false, loader)
            val hooked = mutableSetOf<String>()
            for (type in listOf(jni, nisApplication)) {
                for (method in type.declaredMethods) {
                    if (!java.lang.reflect.Modifier.isNative(method.modifiers)) continue
                    try {
                        hook(method).intercept { chain ->
                            Log.d(TAG, "Bypassed NIS JNI ${type.simpleName}.${method.name}")
                            when {
                                method.name == "cl" -> chain.getArg(0)
                                method.name == "load" -> {
                                    prepareHostApplication(loader, nisApplication)
                                    true
                                }
                                method.name == "ra" -> {
                                    val context = chain.getArg(0) as? Context
                                    val application = chain.getArg(1) as? Application
                                    if (context != null && application != null) {
                                        attachInnerApplication(context, application)
                                        true
                                    } else false
                                }
                                method.returnType == Boolean::class.javaPrimitiveType -> false
                                method.returnType == String::class.java -> ""
                                else -> null
                            }
                        }
                        hooked += method.name
                    } catch (error: Throwable) {
                        Log.w(TAG, "NIS JNI hook unavailable: ${type.simpleName}.${method.name}")
                    }
                }
            }
            // Builds may add or drop unrelated native methods; only the load and ra entry
            // points drive the compatibility path, so require those and report the rest.
            if (!hooked.containsAll(setOf("load", "ra"))) {
                Log.w(TAG, "NIS JNI hooks incomplete: ${hooked.size} hooked, missing load/ra")
            }
            // Do not load libnesec at all; loading it can start its watchdog. This is the
            // method used by MyApplication before MyJni.load, not a root operation.
            val loaderClass = Class.forName("com.netease.nis.wrapper.o", false, loader)
            val loadLibrary = loaderClass.getDeclaredMethod("a", Context::class.java, String::class.java)
            hook(loadLibrary).intercept { chain ->
                Log.d(TAG, "Bypassed NIS native library load")
                null
            }
            // Skip the optional NIS bug-report/plugin block in MyApplication.attachBaseContext.
            val pluginBlock = jni.getDeclaredMethod("a", Context::class.java)
            hook(pluginBlock).intercept { chain ->
                Log.d(TAG, "Bypassed NIS optional plugin initialization")
                false
            }
            Log.i(TAG, "NIS compatibility hooks installed; native disabled")
        } catch (error: Throwable) {
            Log.w(TAG, "NIS JNI hook unavailable: ${error.javaClass.simpleName}")
        }
    }

    // The NIS native load() normally installs the real Tinker Application. Creating it
    // here in Java keeps the host startup path while never loading libnesec or its checks.
    private fun prepareHostApplication(loader: ClassLoader, nisApplication: Class<*>) {
        val type = Class.forName("com.netease.cloudmusic.CloudMusicApplication", false, loader)
        val host = type.getDeclaredConstructor().newInstance() as Application
        val field = nisApplication.getDeclaredField("newApp")
        field.isAccessible = true
        field.set(null, host)
        Log.d(TAG, "Prepared host application: ${type.name}")
    }

    // MyApplication creates the real MusicApp in attachBaseContext; without the native
    // NIS ra() call it must still receive the framework base context before providers start.
    private fun attachInnerApplication(context: Context, application: Application) {
        var type: Class<*>? = application.javaClass
        var method: java.lang.reflect.Method? = null
        while (type != null && method == null) {
            method = type.declaredMethods.firstOrNull {
                it.name == "attachBaseContext" && it.parameterTypes.contentEquals(arrayOf(Context::class.java))
            }
            type = type.superclass
        }
        checkNotNull(method) { "No attachBaseContext on ${application.javaClass.simpleName}" }
        method.isAccessible = true
        try {
            method.invoke(application, context)
        } catch (error: java.lang.reflect.InvocationTargetException) {
            throw error.targetException
        }
        Log.d(TAG, "Attached inner application: ${method.declaringClass.simpleName}")
    }

    private fun install(owner: String) {
        val method = Instrumentation::class.java.getMethod("callApplicationOnCreate", Application::class.java)
        hook(method).intercept { chain ->
            Log.d(TAG, "Application creation callback entered")
            val app = chain.getArg(0) as? Application
            val info = optional("Host version") {
                if (!installed && app != null && app.packageName == owner && Application.getProcessName() == process) {
                    app.packageManager.getPackageInfo(owner, 0).takeIf { it.packageName == owner }
                } else null
            }
            // The service can activate the session inside Application.onCreate. Observe the
            // public lifecycle before it runs; don't rely on media notification visibility.
            if (info != null && app != null) {
                // Resolve the host resource IDs by entry name before any UI code reads them.
                optional("Host resource ids") {
                    val resolved = refreshHostIds(app.resources, owner)
                    Log.d(TAG, "Host resource ids resolved: $resolved")
                }
                optional("Local sessions") { observeLocalSessions() }
                if (owner == HOST_CODE && settingsSync == null) optional("Module preferences") {
                    settingsSync = HostSettingsSync(app, moduleApplicationInfo).also { it.start() }
                }
                if (slimStore == null) optional("Feature settings") {
                    val store = SlimStore(app)
                    slimStore = store
                    optional("Feature discovery") { settingsSync?.attach(store) }
                    val gates = HookGates(store) { method, interceptor -> hook(method).intercept(interceptor) }
                    val loader = app.classLoader
                    optional("Home features") { installHomeSlim(loader, gates) }
                    optional("Bottom tabs") { installBottomTabs(loader, gates, store.bottomTabs) }
                    optional("Drawer features") { installDrawerSlim(loader, gates) }
                    optional("Drawer promotions") { store.drawerPromos = installDrawerPromos(loader, gates) }
                    optional("Player and search features") { installGuideSlim(loader, gates) }
                    optional("Promotions") { installPromoSlim(loader, gates) }
                    optional("RN batches") {
                        val batch = loader.loadClass("com.facebook.react.uimanager.UIViewOperationQueue\$3")
                        batch.getDeclaredField("val\$batchedOperations")
                        gates.after(batch.getDeclaredMethod("run")) { _, _ ->
                            store.minePage?.get()?.onBatch()
                            store.drawerPromos?.onBatch()
                            store.searchStart?.onBatch()
                        }
                    }
                    if (!store.hardSlim) {
                        optional("Business routes") {
                            installBusinessChoices(owner, store) { method, interceptor ->
                                optional("Business launch guard") { hook(method).intercept(interceptor) }
                            }
                        }
                        optional("Home choices") { installHomeChoices(loader, gates) }
                        optional("Guest choices") { installGuestChoices(loader, gates) }
                        optional("Search choices") { installSearchChoices(loader, gates) }
                        optional("Engine choices") { installEngineChoices(loader, gates) }
                        optional("Marketing choices") { installMarketingChoices(loader, gates) }
                    }
                    optional("Web preloading") {
                        if (BuildConfig.HARD_SLIM) installHardWebPreloads(loader, gates)
                        else installSystemWebView(loader, gates)
                    }
                }
            }
            // Never swallow the host's own failure or invoke the original method twice.
            val result = chain.proceed()
            if (info != null && app != null && !installed) {
                optional("Retire legacy shortcut") { removeLegacyShortcut(app) }
                optional("Module UI") {
                    val resources = app.packageManager.getResourcesForApplication(moduleApplicationInfo)
                    check(resources.getResourcePackageName(R.string.module_description) == BuildConfig.APPLICATION_ID)
                    val windows = AdaptivePages()
                    val runtime = HostRuntime(app, resources, local, slimStore, settingsSync, windows)
                    optional("Landscape editor") {
                        val method = TextView::class.java.getDeclaredMethod("onCreateInputConnection", EditorInfo::class.java)
                        hook(method).intercept { call ->
                            val input = call.proceed()
                            if (input != null) optional("Editor layout") {
                                windows.policy.preferInlineInput(call.thisObject as TextView, call.getArg(0) as EditorInfo)
                            }
                            input
                        }
                    }
                    optional("Page orientation") {
                        val setter = Activity::class.java.getMethod("setRequestedOrientation", Int::class.javaPrimitiveType)
                        hook(setter).intercept { call ->
                            val page = call.thisObject as? Activity ?: return@intercept call.proceed()
                            val value = call.getArg(0) as Int
                            val next = optional("Window rotation") {
                                if (page.packageName == owner) windows.orientation(page, value) else value
                            } ?: value
                            if (value == next) call.proceed() else call.proceed(arrayOf(next))
                        }
                    }
                    // Only when the host still exposes its navigation anchors; the native
                    // bar stays untouched on a build that renamed them.
                    optional("Floating dock") {
                        if (DRAWER != 0 && NAV != 0 && MINI_STACK != 0) {
                            observeDockTaps(app.classLoader, runtime)
                            runtime.floatingDockAvailable = true
                        }
                    }
                    optional("Player artwork") {
                        // The native disc receives its final image asynchronously. Its isolated
                        // drawable invalidation need not cause a layout or a metadata callback.
                        // The Glide callback inner class is renamed between builds; pick the
                        // candidate that actually owns the delivery method, and the owner field
                        // by its current or previous name.
                        val activityType = Class.forName("$HOST_CODE.activity.PlayerActivity", false, app.classLoader)
                        val callback = listOf("$HOST_CODE.activity.PlayerActivity\$h0",
                            "$HOST_CODE.activity.PlayerActivity\$i0")
                            .asSequence()
                            .mapNotNull { name -> runCatching { app.classLoader.loadClass(name) }.getOrNull() }
                            .firstOrNull { type -> type.declaredMethods.any {
                                it.name == "onSafeFinalBitmapSet" &&
                                    it.parameterTypes.firstOrNull() == android.graphics.Bitmap::class.java
                            } }
                            ?: error("No artwork delivery callback among known candidates")
                        val ownerField = callback.declaredFields.firstOrNull {
                            it.name == "g" && activityType.isAssignableFrom(it.type)
                        } ?: callback.declaredFields.firstOrNull { activityType.isAssignableFrom(it.type) }
                            ?: error("No activity field on ${callback.name}")
                        ownerField.isAccessible = true
                        val delivered = callback.declaredMethods.single {
                            it.name == "onSafeFinalBitmapSet" &&
                                it.parameterTypes.firstOrNull() == android.graphics.Bitmap::class.java
                        }
                        hook(delivered).intercept { call ->
                            val result = call.proceed()
                            optional("Player artwork delivery") {
                                val ownerActivity = ownerField.get(call.thisObject) as? Activity
                                ownerActivity?.window?.decorView?.post { runtime.artworkReady(ownerActivity) }
                            }
                            result
                        }
                    }
                    optional("Lyric swipe block") {
                        // The player page owns a dispatchTouchEvent gesture that opens lyrics on
                        // an upward swipe even over the replacement surface. Consume the release
                        // of a long upward swipe when the setting asks for the block; every other
                        // gesture passes through unchanged.
                        val delivery = Class.forName("$HOST_CODE.activity.PlayerActivity", false, app.classLoader)
                            .getMethod("dispatchTouchEvent", MotionEvent::class.java)
                        val down = HashMap<Activity, Float>()
                        hook(delivery).intercept { call ->
                            val event = call.getArg(0) as? MotionEvent
                            val activity = call.thisObject as? Activity
                            if (event == null || activity == null || !Options.load(activity).blockLyricSwipe) {
                                return@intercept call.proceed()
                            }
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN -> down[activity] = event.y
                                MotionEvent.ACTION_CANCEL -> down.remove(activity)
                                MotionEvent.ACTION_UP -> {
                                    val start = down.remove(activity)
                                    val threshold = 100f * activity.resources.displayMetrics.density
                                    if (start != null && event.y < start - threshold) return@intercept true
                                }
                            }
                            call.proceed()
                        }
                    }
                    app.registerActivityLifecycleCallbacks(runtime)
                    // The bootstrap Application can be replaced before the first Activity. The
                    // callbacks we just registered then belong to an Application with no windows.
                    optional("Activity lifecycle") { observeResumes(runtime) }
                    installed = true
                    Log.i(TAG, "module=${BuildConfig.VERSION_NAME} host=${info.versionName}/${info.longVersionCode} " +
                        "target=${app.applicationInfo.targetSdkVersion} sdk=${Build.VERSION.SDK_INT} " +
                        "process64=${Process.is64Bit()} framework=$frameworkName/$frameworkVersion")
                }
            }
            result
        }
        registered = true
        Log.d(TAG, "Application lifecycle observer registered")
    }

    private fun observeResumes(runtime: HostRuntime) {
        val method = Instrumentation::class.java.getMethod("callActivityOnResume", Activity::class.java)
        hook(method).intercept { chain ->
            val result = chain.proceed()
            optional("Activity resume") {
                (chain.getArg(0) as? Activity)?.let(runtime::onInstrumentedResume)
            }
            result
        }
    }

    private fun observeDockTaps(loader: ClassLoader, runtime: HostRuntime) {
        val main = loader.loadClass(MAIN_ACTIVITY).asSubclass(Activity::class.java)
        val method = main.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
        require(method.returnType == Boolean::class.javaPrimitiveType)
        hook(method).intercept { chain ->
            val event = chain.getArg(0) as? MotionEvent ?: return@intercept chain.proceed()
            val action = event.actionMasked
            val activity = chain.thisObject as? Activity
            val dock = activity?.let(runtime::dockForTouch)
            if (dock == null) return@intercept chain.proceed()
            dock.beforeTouch(event)
            // Never replace, dispatch again, or consume any part of the host's gesture.
            val result = chain.proceed()
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) dock.afterTouch()
            result
        }
    }

    private fun observeLocalSessions() {
        val type = MediaSession::class.java
        val release = hook(type.getMethod("release")).intercept { chain ->
            val result = chain.proceed()
            optional("Session removal") { (chain.thisObject as? MediaSession)?.let { local.update(it, false) } }
            result
        }
        try {
            hook(type.getMethod("setActive", Boolean::class.javaPrimitiveType)).intercept { chain ->
                val result = chain.proceed()
                optional("Session state") {
                    (chain.thisObject as? MediaSession)?.let { local.update(it, it.isActive) }
                }
                result
            }
        } catch (error: Throwable) {
            release.unhook()
            throw error
        }
    }
}
