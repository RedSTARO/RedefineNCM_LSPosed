package com.redstar.redefinencm

import android.app.Activity
import android.app.Application
import android.content.res.Resources
import android.media.session.MediaController
import android.media.session.MediaSession
import android.os.Bundle
import android.util.Log
import android.util.LruCache
import android.view.ViewTreeObserver
import com.redstar.redefinencm.lyrics.LyricsRepository
import com.redstar.redefinencm.playback.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.WeakHashMap

internal const val MAIN_ACTIVITY = "$HOST_CODE.activity.MainActivity"
private const val ROUTE_KEY = "com.redstar.redefinencm.playback.route"

internal class Route {
    val key by lazy(LazyThreadSafetyMode.NONE) { UUID.randomUUID().toString() }
    var playback = false
    var expanded = false
    var native = false
    var panel: SavedPanel? = null
}

internal data class SavedPanel(val songId: Long, val state: Bundle)

// Only an opaque lookup key goes in the host bundle. Never parcel Compose state, song IDs,
// session generations or pending gestures into another class loader or process.
internal class PlayerRoutes {
    private val active = WeakHashMap<Activity, Route>()
    private val saved = LruCache<String, Route>(8)

    operator fun get(activity: Activity) = active[activity]
    fun bind(activity: Activity) = active.getOrPut(activity) { Route() }

    fun save(activity: Activity, outState: Bundle) {
        val route = active[activity] ?: return
        // The old window can outlive the new Activity's creation. Don't let either side's
        // teardown or late playback callback mutate the other's route.
        saved.put(route.key, Route().apply {
            expanded = route.expanded
            native = route.native
            panel = route.panel
        })
        outState.putString(ROUTE_KEY, route.key)
    }

    fun restore(activity: Activity, state: Bundle?) {
        val key = runCatching { state?.getString(ROUTE_KEY) }.getOrNull() ?: return
        saved.remove(key)?.let { active[activity] = it }
    }

    fun release(activity: Activity) {
        val route = active.remove(activity) ?: return
        if (!activity.isChangingConfigurations) saved.remove(route.key)
    }
}

/** One process-wide playback connection, one independent view lifecycle per visible window. */
internal class HostRuntime(
    private var app: Application,
    private val resources: Resources,
    private val local: ProcessSessions,
    private val slim: SlimStore? = null,
    private val settingsSync: HostSettingsSync? = null,
    private val windows: AdaptivePages? = null,
) : Application.ActivityLifecycleCallbacks {
    private val ownerPackage = app.packageName
    private val pending = mutableMapOf<Activity, LayoutProbe>()
    private val lyrics = LyricsRepository()
    private val routes = PlayerRoutes()
    private val mainPages = mutableMapOf<Activity, MainPages>()
    private val players = mutableMapOf<Activity, HostSurface>()
    private val connection = PlaybackConnection { value ->
        if (value == null) token = null
        players.values.toList().forEach { it.update(value) }
    }
    private var token: MediaSession.Token? = null
    private var front: HostSurface? = null
    private var discovery: Job? = null
    private val lock = Mutex()
    var floatingDockAvailable = false

    init {
        settingsSync?.onChanged = {
            slim?.drawerPromos?.onBatch()
            slim?.searchStart?.onBatch()
            players.values.toList().forEach { it.reloadOptions() }
            selectPlayer()
        }
    }

    fun dockForTouch(activity: Activity): FloatingDock? = mainPages[activity]?.dock?.takeIf { it.tracksTaps }

    fun onInstrumentedResume(activity: Activity) {
        if (activity.packageName != ownerPackage || activity.isFinishing || activity.isDestroyed) return
        val owner = activity.application ?: return
        if (owner === app) return // Normal dispatch already handled this, including native-only routes.
        owner.registerActivityLifecycleCallbacks(this)
        app.unregisterActivityLifecycleCallbacks(this)
        app = owner
        Log.i(TAG, "Following foreground Application")
        // Registration during resume misses this event; subsequent events go through the owner.
        onActivityResumed(activity)
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity.packageName != ownerPackage || activity.isFinishing || activity.isDestroyed) return
        settingsSync?.request()
        val existingMain = mainPages[activity]
        windows?.resume(activity, existingMain)
        players[activity]?.let {
            it.setResumed(true)
            return
        }
        if (routes[activity]?.native == true) return
        pending[activity]?.let {
            it.resumed = true
            return
        }
        try {
            // The launcher aliases all instantiate MainActivity. Keep its geometry across pauses.
            val main = activity.javaClass.name == MAIN_ACTIVITY
            if (main) mainPages.getOrPut(activity) {
                MainPages(activity, slim, if (floatingDockAvailable) FloatingDock(activity) else null)
            }.let {
                if (existingMain == null) windows?.resume(activity, it)
                if (!it.resumed) it.resume()
            }
            if (main) return
            if (slim != null && activity.javaClass.name == "$HOST_CODE.music.biz.rn.activity.MainProcessRNActivity") {
                if (slim.searchStart?.owner === activity) return
                slim.searchStart?.clear()
                slim.searchStart = SearchStart(activity, slim).also { it.onBatch() }
                return
            }
            val probe = LayoutProbe(activity)
            pending[activity] = probe
            probe.start()
        } catch (error: Exception) {
            fail(activity, error)
        } catch (error: LinkageError) {
            fail(activity, error)
        }
    }

    // A resumed Activity often still has an empty content frame.
    private inner class LayoutProbe(val activity: Activity) : ViewTreeObserver.OnGlobalLayoutListener, Runnable {
        private val decor = activity.window.decorView
        var resumed = true

        fun start() {
            decor.viewTreeObserver.addOnGlobalLayoutListener(this)
            if (decor.isAttachedToWindow) run() else decor.post(this)
        }

        override fun run() = onGlobalLayout()

        override fun onGlobalLayout() {
            if (pending[activity] !== this) return
            if (activity.isFinishing || activity.isDestroyed) return close()
            try {
                if (playerRoot(activity) == null) return
                close()
                mount(activity, resumed)
            } catch (error: Exception) {
                fail(activity, error)
            } catch (error: LinkageError) {
                fail(activity, error)
            }
        }

        fun close() {
            if (pending[activity] === this) pending.remove(activity)
            decor.removeCallbacks(this)
            decor.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
        }
    }

    private fun mount(activity: Activity, resumed: Boolean) {
        Log.i(TAG, "Resumed PLAYER")
        val route = routes.bind(activity)
        val surface = createSurface(activity, route)
        players[activity] = surface
        if (!surface.start()) return stopPlayer(activity)
        if (!resumed) surface.setResumed(false)
        selectPlayer()
    }

    // A newly resumed browser, comment page or another split-screen window must not tear down
    // a visible player. Transfer discovery only when the controlling surface actually changes.
    private fun selectPlayer() {
        val surface = players.values.lastOrNull { it.needsSession } ?: players.values.lastOrNull()
        if (front === surface && surface?.needsSession == true && discovery?.isActive == true) return
        discovery?.cancel()
        discovery = null
        front = surface
        if (surface == null || !surface.needsSession) return connection.detach()
        discovery = surface.scope.launch {
            var initial = 0
            while (isActive && front === surface) {
                lock.withLock { reconcile(surface) }
                if (!isActive || front !== surface) break
                val ready = connection.snapshot?.sample?.media != null
                players.values.toList().forEach { it.discovered() }
                // The first controller or its metadata can arrive just after resume.
                // Retry only this short start-up gap, not ordinary playback progress.
                delay(when {
                    ready -> 4_000L
                    initial < 4 -> 100L shl initial++
                    else -> 1_700L
                })
            }
        }
    }

    private fun createSurface(activity: Activity, route: Route): HostSurface {
        val lifecycle = SupervisorJob()
        val scope = CoroutineScope(lifecycle + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, error -> if (lifecycle.isActive) fail(activity, error) })
        return HostSurface(activity, resources, route, scope, lyrics,
            onFailure = { if (lifecycle.isActive) fail(activity, it) },
            verifySelection = { key -> verifySelection(activity, key) }, slim = slim,
            onNative = ::selectPlayer)
    }

    // Page actions aren't MediaController commands, but must honor the same token and
    // occurrence checks, including a metadata change still waiting in the callback queue.
    private suspend fun verifySelection(activity: Activity, key: Selection): Boolean = lock.withLock {
        val surface = players[activity] ?: return@withLock false
        if (connection.snapshot?.selection != key || !reconcile(surface)) {
            return@withLock false
        }
        connection.refresh()
        connection.snapshot?.selection == key
    }

    private suspend fun reconcile(surface: HostSurface): Boolean {
        val activityToken = try { surface.activity.mediaController?.sessionToken } catch (_: RuntimeException) { null }
        val owner = app
        val owned = withContext(Dispatchers.IO) { discover(owner, activityToken, local) }
        if (players[surface.activity] !== surface || !surface.needsSession) return false
        val match = owned.singleOrNull()?.token
        if (match == null) {
            connection.detach()
            return false
        }
        if (match != token) {
            connection.detach()
            val controller = try { MediaController(app, match) } catch (_: RuntimeException) { return false }
            token = match
            connection.attach(AndroidPlaybackPort(controller, metadataOnly = true))
            Log.d(TAG, "Session attached: media=${connection.snapshot?.sample?.media != null}")
            if (connection.snapshot == null) token = null
            return false
        }
        if (connection.snapshot?.sample?.media == null) connection.refresh()
        // A second window can join an already attached session without a metadata callback.
        connection.snapshot?.let(surface::acceptCurrent)
        return token == match
    }

    fun artworkReady(activity: Activity) {
        players[activity]?.discovered()
    }

    private fun fail(activity: Activity, e: Throwable) {
        // Never include exception messages, URIs, or host metadata in diagnostics.
        val where = e.stackTrace.take(5).joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
        Log.w(TAG, "Using native UI: ${e.javaClass.simpleName} at $where")
        // A player failure must not disable MainActivity's dock until a restart.
        pending[activity]?.close()
        stopPlayer(activity)
    }

    private fun stopPlayer(activity: Activity) {
        val surface = players.remove(activity) ?: return
        surface.close()
        selectPlayer()
    }

    override fun onActivityPaused(activity: Activity) {
        pending[activity]?.let { if (activity.isInMultiWindowMode) it.resumed = false else it.close() }
        players[activity]?.setResumed(false)
    }

    override fun onActivityStopped(activity: Activity) {
        // A paused activity can still be visible and resize, notably on Android 9.
        mainPages[activity]?.takeIf { it.resumed }?.pause()
        slim?.searchStart?.takeIf { it.owner === activity }?.let {
            it.clear()
            slim.searchStart = null
        }
        pending[activity]?.close()
        windows?.stop(activity)
        stopPlayer(activity)
    }

    override fun onActivityDestroyed(activity: Activity) {
        onActivityStopped(activity)
        mainPages.remove(activity)?.close()
        routes.release(activity)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity.packageName != ownerPackage) return
        windows?.created(activity, savedInstanceState)
        routes.restore(activity, savedInstanceState)
    }

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
        if (activity.packageName != ownerPackage || activity.isFinishing) return
        windows?.save(activity, outState)
        players[activity]?.savePanel()
        routes.save(activity, outState)
    }
}
