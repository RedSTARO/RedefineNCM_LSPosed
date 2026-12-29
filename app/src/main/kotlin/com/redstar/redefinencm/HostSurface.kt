package com.redstar.redefinencm

import android.app.Activity
import android.content.res.Resources
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.leejlredstar.redefinencm.kmp.ui.adaptive.LocalSoftKeyboardVisible
import com.leejlredstar.redefinencm.kmp.ui.adaptive.LocalWindowFold
import com.leejlredstar.redefinencm.kmp.ui.adaptive.WindowFold
import com.leejlredstar.redefinencm.kmp.ui.component.AndroidReflowWindow
import com.leejlredstar.redefinencm.kmp.ui.component.LocalAndroidReflowWindow
import com.leejlredstar.redefinencm.kmp.ui.theme.LocalSystemBarBackgrounds
import com.leejlredstar.redefinencm.kmp.ui.theme.SystemBarBackgrounds
import com.redstar.adaptive.windowHinges
import com.redstar.redefinencm.lyrics.LyricsRepository
import com.redstar.redefinencm.lyrics.LyricsState
import com.redstar.redefinencm.playback.*
import com.redstar.redefinencm.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/** A visible activity owns exactly one set of views, gestures, artwork and lyric jobs. */
internal class HostSurface(
    val activity: Activity,
    private val resources: Resources,
    private val route: Route,
    val scope: CoroutineScope,
    private val lyrics: LyricsRepository,
    private val onFailure: (Throwable) -> Unit,
    private val songPage: HostSong = HostSong(activity.window.decorView),
    private val verifySelection: suspend (Selection) -> Boolean = { false },
    presentation: HostPresentation? = null,
    private val slim: SlimStore? = null,
    private val onNative: () -> Unit = {},
) : AutoCloseable {
    private val decor = activity.window.decorView as FrameLayout
    private var panel: PlayerSlot? = null
    private val buttons by lazy(LazyThreadSafetyMode.NONE) { HostPlayerButtons(activity, slim) }
    private val native by lazy(LazyThreadSafetyMode.NONE) { presentation ?: HostPresentation(activity) }
    private val nativeLyrics by lazy(LazyThreadSafetyMode.NONE) { HostLyrics(activity) }
    private val transport by lazy(LazyThreadSafetyMode.NONE) { HostTransport(activity) }
    private var metadata by mutableStateOf<TrackSnapshot?>(null)
    private var originalCover: Bitmap? = null
    private var resumed = true
    private var reflow by mutableStateOf<AndroidReflowWindow?>(null)
    private var keyboardVisible by mutableStateOf(false)
    private var buttonState by mutableStateOf<PageButtons?>(null)
    private var checking: Job? = null
    private var buttonRefresh: Job? = null
    private var modeObserver: AutoCloseable? = null
    private var closed = false
    // The native player is hidden before its first draw; this tracks that hidden state so
    // every exit that never mounted the replacement can put it back.
    private var nativeHidden: View? = null
    private val restorePending = Runnable { if (panel == null) restoreNativePlayer() }
    private var options by mutableStateOf(Options())
    private var active = false
    private var sessionSeen = false
    private var emptyController: Selection? = null
    private var discoveryComplete = false
    private var track by mutableStateOf<TrackSnapshot?>(null)
    private var cover by mutableStateOf<Bitmap?>(null)
    private var reading: Job? = null
    private var expanded by mutableStateOf(route.expanded)
    private var retry by mutableIntStateOf(0)
    private var seekRefresh by mutableIntStateOf(0)
    private val afterFocus = Runnable { if (active && !closed && decor.hasWindowFocus()) guarded { tryPlayer() } }
    private val globalLayout = ViewTreeObserver.OnGlobalLayoutListener {
        guarded {
            refreshWindow()
            tryPlayer()
        }
    }
    private val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
        guarded {
            refreshWindow()
            if (focused) {
                tryPlayer()
                if (panel == null && route.playback) decor.postOnAnimation(afterFocus)
            } else checking?.cancel()
        }
    }
    private val dp get() = decor.resources.displayMetrics.density
    val needsSession get() = active && options.player && !route.native && route.playback

    private fun refreshWindow() {
        keyboardVisible = decor.rootWindowInsets?.imeVisible() == true
        val size = IntSize(decor.width, decor.height)
        if (size.width <= 0 || size.height <= 0) return
        val rotation = decor.display?.rotation ?: 0
        val multi = activity.isInMultiWindowMode
        val old = reflow
        if (old == null || old.size != size || old.rotation != rotation || old.inMultiWindow != multi) {
            reflow = AndroidReflowWindow(size, rotation, multi)
        }
    }

    fun setResumed(value: Boolean) = guarded {
        resumed = value
        panel?.setResumed(value)
        if (value) {
            refreshWindow()
            tryPlayer()
        } else {
            checking?.cancel()
            buttonRefresh?.cancel()
        }
    }

    fun reloadOptions() = guarded {
        options = Options.load(activity)
        if (!options.lyrics) full(false)
        val enabled = options.player && !route.native && !activity.isFinishing
        if (enabled != route.playback) {
            route.playback = enabled
            if (enabled) {
                discoveryComplete = false
                hideNativePlayer()
            } else {
                route.panel = null
                full(false)
                metadata = null
                sessionSeen = false
                emptyController = null
                display(null)
            }
        }
    }

    fun start(): Boolean {
        if (closed || active) return false
        active = true
        refreshWindow()
        options = Options.load(activity)
        discoveryComplete = false
        route.playback = options.player && !route.native
        if (!options.lyrics) full(false)
        // Hide the native player before its first draw: its entrance animation would
        // otherwise flash the original controls until the replacement is mounted.
        if (route.playback) hideNativePlayer()
        decor.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        decor.viewTreeObserver.addOnGlobalLayoutListener(globalLayout)
        return active
    }

    private fun hideNativePlayer() {
        if (activity.isInPictureInPictureMode || keyboardVisible) return
        val root = playerRoot(activity) ?: return
        root.visibility = View.INVISIBLE
        nativeHidden = root
        // A transient split-window handoff can prevent the first focus or metadata delivery.
        // Never leave a blank player indefinitely if we cannot identify the song controls.
        decor.postDelayed(restorePending, 350L)
    }

    private fun restoreNativePlayer() {
        decor.removeCallbacks(restorePending)
        val root = nativeHidden ?: return
        nativeHidden = null
        // A leaving window must not reveal the native hierarchy again during its exit
        // animation; the replacement already covers it until the window is removed.
        if (activity.isFinishing || activity.isDestroyed) return
        if (root.visibility == View.INVISIBLE) root.visibility = View.VISIBLE
    }

    fun acceptCurrent(value: TrackSnapshot) {
        if (value !== metadata && value.selection != emptyController) update(value)
    }

    fun update(value: TrackSnapshot?) = guarded {
        if (!needsSession) return@guarded
        // STOPPED can still be an attached, uniquely owned controller. Keep its generation
        // separate from HostSong's local selection. It grants no transport or lyrics access.
        emptyController = value?.takeIf { it.sample.media == null &&
            (it.sample.clock.transport == Transport.STOPPED || it.sample.clock.transport == Transport.UNKNOWN)
        }?.selection
        if (value?.sample?.media != null) sessionSeen = true
        else if (!sessionSeen) return@guarded tryPlayer()
        metadata = value
        refreshPresentation()
    }

    // Even a missing token or unchanged snapshot must advance the initial mount. Once a
    // controller has supplied real metadata, losing it restores the native player.
    fun discovered() = guarded {
        if (!needsSession) return@guarded
        discoveryComplete = true
        tryPlayer()
    }

    private fun tryPlayer() {
        if (!needsSession) return
        if (nativeHidden?.isAttachedToWindow == false) restoreNativePlayer()
        if (panel?.ownsContent == false || activity.isInPictureInPictureMode) {
            savePanel()
            closePanel()
        }
        panel?.refreshBack()
        if (!canPresent()) return
        if (sessionSeen) {
            refreshPresentation()
            if (panel != null) refreshButtons()
            return
        }
        if (discoveryComplete) {
            val local = songPage.read()
            if (local !== track) return display(local)
            if (panel != null) return refreshButtons()
        }
        if (track?.sample?.media != null) openPanel()
    }

    // Only bind an opaque numeric MEDIA_ID when the native engine independently confirms it.
    // Keep the original observation so a delayed host update never borrows the previous song.
    private fun refreshPresentation() {
        val raw = metadata
        val media = raw?.sample?.media
        if (media == null) return display(null)
        val source = native.read()?.takeIf { it.matches(media) }
        if (source != null && panel?.activeSongPage == true && !unsafeToCover()) {
            native.bindIfMissing(raw.selection, source)
        }
        val supported = if (source?.playing != null) transport.supported(source.songId) else emptySet()
        val state = when {
            Action.PAUSE in supported -> Transport.PLAYING
            Action.PLAY in supported -> Transport.PAUSED
            source?.playing == true -> Transport.PLAYING
            source?.playing == false -> Transport.PAUSED
            else -> Transport.UNKNOWN
        }
        val song = media.copy(songId = source?.songId ?: media.songId,
            durationMs = source?.durationMs ?: media.durationMs)
        // Don't recompose the entire deck on each native layout/tick. The renderer observes
        // the timer independently; only a state or timing-availability change needs a new clock.
        val last = track?.takeIf { it.selection == raw.selection && it.sample.media?.songId == song.songId }
            ?.sample?.clock
        // A confirmed native lyric tick can be available even when the separate UI timer is idle.
        // Keep that availability for the same verified song. This anchor is not replayed as live time.
        val duration = song.durationMs
        val position = if (source == null) null else pausedPosition(raw, state, duration) ?: last?.positionMs?.takeIf {
            duration == null || it <= duration
        } ?: source.positionMs
        val clock = ClockAnchor(position, null, 0f, state)
        val next = raw.copy(sample = raw.sample.copy(media = song, clock = clock, advertised = supported))
        display(next, source?.artwork)
    }

    private fun HostPresentation.Sample.matches(media: Media): Boolean {
        return songId > 0 && (media.songId ?: media.candidateSongId) == songId
    }

    private fun pausedPosition(raw: TrackSnapshot, state: Transport, duration: Long?): Long? {
        if (state != Transport.PAUSED || raw.sample.clock.transport != Transport.PAUSED || duration == null) return null
        return raw.sample.clock.positionMs?.takeIf { it in 0L..duration }
    }

    private fun display(value: TrackSnapshot?, bitmap: Bitmap? = null) {
        val previous = track
        val song = value?.sample?.media
        track = value
        if (previous?.selection != value?.selection) clearButtons()
        if (previous?.selection != value?.selection || originalCover !== bitmap) {
            reading?.cancel()
            originalCover = bitmap
            cover = null
            if (bitmap != null && value != null) {
                reading = scope.launch {
                    val result = copyCover(bitmap)
                    if (value.selection == track?.selection && originalCover === bitmap && isActive) {
                        if (result != null && native.read()?.artwork === bitmap) cover = result
                        else originalCover = null
                    }
                }
            }
        }
        if (song == null) {
            closePanel()
        } else if (needsSession) {
            if (panel == null) openPanel() else if (previous != value || !sessionSeen) refreshButtons()
        }
    }

    private fun requestTransport(key: Selection, action: Action, target: Long?) {
        val lyricsPage = expanded
        fun current() = needsSession && lyricsPage == expanded && !unsafeToCover() &&
            panel?.activeSongPage == true && key == track?.selection &&
            track?.accepts(action, target) == true
        if (checking?.isActive == true || !current()) {
            Log.d(TAG, "transport ${action} refused: checking=${checking?.isActive == true} " +
                "songPage=${panel?.activeSongPage} key=${key == track?.selection} " +
                "accepts=${track?.accepts(action, target)}")
            return
        }
        checking = scope.launch {
            if (!verifySelection(key) || !current()) return@launch
            // Re-read the host on this main-thread turn. Never replay a failed business call.
            refreshPresentation()
            if (!current()) return@launch
            if (transport.submit(action, target, track?.sample?.media?.songId) && action == Action.SEEK) seekRefresh++
            if (needsSession && key == track?.selection && !unsafeToCover()) refreshPresentation()
        }
    }

    private fun clearButtons() {
        checking?.cancel()
        checking = null
        buttonRefresh?.cancel()
        buttonRefresh = null
        buttonState = null
    }

    private fun readButtons(): PageButtons? {
        val item = track ?: return null
        val controller = if (sessionSeen) item.selection else emptyController ?: return null
        return buttons.read(item, controller, lyrics = expanded)
    }

    private fun refreshButtons() {
        buttonState = if (needsSession && panel?.activeSongPage == true) {
            readButtons()
        } else null
    }

    private fun requestButton(expected: PageButtons, action: PageAction, fromLyrics: Boolean) {
        val key = expected.selection
        fun current() = needsSession && fromLyrics == expanded && key == track?.selection &&
            buttonState?.stillAllows(expected, action) == true &&
            panel?.activeSongPage == true && !unsafeToCover()
        if (!expected.allows(action) || checking?.isActive == true || !current()) {
            Log.d(TAG, "button ${action} refused: allowed=${expected.allows(action)} " +
                "checking=${checking?.isActive == true} still=${buttonState?.stillAllows(expected, action) == true} " +
                "songPage=${panel?.activeSongPage} key=${key == track?.selection}")
            return
        }
        checking = scope.launch {
            if (!verifySelection(expected.controller) || !current()) return@launch
            if (key.session < 0 && (expected.controller != emptyController || songPage.read()?.selection != key)) {
                tryPlayer()
                return@launch
            }
            val item = track ?: return@launch
            guarded {
                // The host can update the store while session discovery is in flight. Re-read it
                // inside request, on this same main-thread turn, before entering a business method.
                val submitted = buttons.request(item, expected, action, fromLyrics)
                if (!needsSession || key != track?.selection) return@guarded
                refreshButtons()
                if (submitted && (action == PageAction.FAVORITE || action == PageAction.MODE && modeObserver == null)) {
                    // Asynchronous store changes may not request layout. Bound this follow-up
                    // to one gesture; normal resync uses existing layout/focus/session events.
                    buttonRefresh?.cancel()
                    buttonRefresh = scope.launch {
                        for (wait in listOf(100L, 350L, 900L)) {
                            delay(wait)
                            if (!needsSession || key != track?.selection) break
                            refreshButtons()
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun WindowInsets.imeVisible(): Boolean = if (Build.VERSION.SDK_INT >= 30) isVisible(WindowInsets.Type.ime())
        else systemWindowInsetBottom - stableInsetBottom > 80 * dp

    private fun canPresent(): Boolean = decor.isAttachedToWindow && !activity.isFinishing && !activity.isDestroyed &&
        !activity.isInPictureInPictureMode && (activity.isInMultiWindowMode || decor.hasWindowFocus()) &&
        activity.currentFocus?.onCheckIsTextEditor() != true && decor.rootWindowInsets?.imeVisible() == false

    // Keeping the visible player current must never grant control to a stale or unfocused window.
    private fun unsafeToCover() = !resumed || !decor.hasWindowFocus() || !canPresent()

    fun savePanel() {
        val slot = panel ?: return
        val songId = track?.sample?.media?.songId?.takeIf { it > 0 } ?: return
        val state = runCatching { slot.saveState() }.getOrNull() ?: return
        route.panel = SavedPanel(songId, state)
    }

    private fun openPanel() = guarded {
        if (!needsSession || panel != null || !canPresent()) return@guarded
        if (nativeHidden?.isAttachedToWindow == false) restoreNativePlayer()
        val restored = route.panel?.takeIf { it.songId == track?.sample?.media?.songId }?.state
        val slot = PlayerSlot(activity, resources, onFailure, ::back)
        if (!slot.open(onSongReady = { buttonState = readButtons() }, restored = restored,
                hiddenRoot = nativeHidden) { Content(slot) }) {
            // Keep the native player usable when the replacement cannot mount; later
            // focus and layout events retry the mount.
            restoreNativePlayer()
            return@guarded
        }
        panel = slot
        route.panel = null
        decor.removeCallbacks(restorePending)
        nativeHidden = null
        slot.setResumed(resumed)
        modeObserver = buttons.observeMode { guarded { refreshButtons() } }
        Log.d(TAG, "Player mounted in place: session=$sessionSeen")
    }

    @Composable
    private fun Content(slot: PlayerSlot) {
        val item = track
        val prefs = options
        val light = !isSystemInDarkTheme()
        if (item != null && item.sample.media != null) {
            val time = position(item)
            val words = lyricState(item, prefs)
            val hinge = if (prefs.adaptive) {
                remember(activity) { windowHinges(activity) }.collectAsState(initial = null).value
            } else null
            val fold = remember(hinge) {
                hinge?.let { feature ->
                    val rect = feature.bounds
                    WindowFold(IntRect(rect.left, rect.top, rect.right, rect.bottom), feature.vertical, feature.occluding)
                }
            }
            val backgrounds = remember { SystemBarBackgrounds() }
            val lightBars = backgrounds.darkest?.not() ?: light
            SideEffect { slot.bars(lightBars) }
            CompositionLocalProvider(
                LocalSystemBarBackgrounds provides backgrounds,
                LocalWindowFold provides fold,
                LocalSoftKeyboardVisible provides keyboardVisible,
                LocalAndroidReflowWindow provides reflow,
            ) {
                val bound = buttonState
                val fromLyrics = expanded
                val current = { panel === slot && slot.activeSongPage && !unsafeToCover() }
                PlayerScreen(item, cover, words, time, fromLyrics, prefs.motion, prefs.lyrics,
                    onFullLyrics = { if (current()) full(it) }, onClose = { if (current()) back() },
                    onRetry = { if (current()) retry++ },
                    onAction = { key, action, target -> if (panel === slot) requestTransport(key, action, target) },
                    onOriginal = { if (current()) original() }, buttons = bound,
                    onPageAction = { action ->
                        if (panel === slot && bound != null) requestButton(bound, action, fromLyrics)
                    })
            }
        }
    }

    @Composable
    private fun lyricState(item: TrackSnapshot, prefs: Options): LyricsState {
        if (!prefs.lyrics || item.selection.session <= 0) return LyricsState.Missing
        val song = item.sample.media ?: return LyricsState.Missing
        return key(item.selection, song.songId, song.embeddedLyrics,
            prefs.netease, prefs.ttml, prefs.translations, prefs.roman, retry) {
            val bound = remember { song.songId?.let(nativeLyrics::read) }
            var loaded by remember {
                mutableStateOf(lyrics.cached(song.songId, song.embeddedLyrics, prefs.netease,
                    prefs.ttml, prefs.translations, prefs.roman, host = bound) ?: LyricsState.Loading)
            }
            LaunchedEffect(Unit) {
                if (loaded != LyricsState.Loading) return@LaunchedEffect
                loaded = try {
                    // Metadata can precede the verified song object. Don't flash “no lyrics”
                    // on that gap, and don't use a candidate ID for a cache or network lookup.
                    if (song.songId == null && song.candidateSongId != null && song.embeddedLyrics.isNullOrEmpty()) {
                        delay(750L)
                    }
                    val local = bound ?: song.songId?.let { id ->
                        nativeLyrics.read(id) ?: if (song.embeddedLyrics.isNullOrEmpty()) {
                            nativeLyrics.readCached(id) {
                                // Session metadata can beat PlayerActivity.currentMusic on re-entry.
                                // Use the page's existing readiness event, never poll or retry HTTP.
                                withTimeoutOrNull(750L) {
                                    snapshotFlow { buttonState?.songId }.first { it == id }
                                }
                            }
                        } else null
                    }
                    lyrics.load(song.songId, song.embeddedLyrics, prefs.netease, prefs.ttml,
                        prefs.translations, prefs.roman, host = local)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { LyricsState.Failed }
            }
            loaded
        }
    }

    @Composable
    private fun position(item: TrackSnapshot): State<Long?> {
        val owner = LocalLifecycleOwner.current
        val song = item.sample.media
        // A candidate is just a subscription key. Both native sources check the playing ID
        // before returning any time, and only refreshPresentation can grant network access.
        val id = song?.songId ?: song?.candidateSongId
        val initial = item.sample.clock.positionMs
        if (id == null || item.selection.session <= 0) return rememberUpdatedState(initial)
        val selection = item.selection
        return key(selection, id) {
            val timeline = remember { HostPosition(initial, song?.durationMs) }
            // STARTED includes a visible but unfocused split-screen player. The slot is
            // disposed on stop, so switching focus alone does not restart lyric subscriptions.
            LaunchedEffect(owner) {
                fun current() = track?.takeIf {
                    needsSession && it.selection == selection &&
                        (it.sample.media?.songId ?: it.sample.media?.candidateSongId) == id
                }
                fun publish(ms: Long, fromLyrics: Boolean, pausedSeek: Boolean = false,
                    sampledAt: Long? = null, speed: Float = 1f) {
                    val live = current() ?: return
                    val duration = live.sample.media?.durationMs
                    if (ms < 0 || (duration != null && ms > duration)) return
                    val first = timeline.time.value == null
                    val now = SystemClock.uptimeMillis()
                    if (fromLyrics) timeline.lyricTick(ms, now, sampledAt ?: now, speed)
                    else timeline.uiTick(ms, now, pausedSeek)
                    // Update the snapshot only when timing has become available, so the seek
                    // capability can recover without rebuilding the player on every lyric tick.
                    val observed = timeline.time.value ?: return
                    if (first && live.sample.media?.songId == null) refreshPresentation()
                    val checked = current() ?: return
                    if (checked.sample.media?.songId == id && checked.sample.clock.positionMs == null) {
                        track = checked.copy(sample = checked.sample.copy(clock =
                            checked.sample.clock.copy(positionMs = observed)))
                    }
                }
                owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    val lyricListener = native.observeLyricClock(id) { ms, at, speed ->
                        publish(ms, fromLyrics = true, sampledAt = at, speed = speed)
                    }
                    val uiListener = native.observePosition { songId, ms ->
                        if (songId == id) publish(ms, fromLyrics = false)
                    }
                    try {
                        var lastSeek = seekRefresh
                        snapshotFlow {
                            val sessionState = metadata?.sample?.clock?.transport
                            val playing = (sessionState == Transport.PLAYING ||
                                track?.sample?.clock?.transport == Transport.PLAYING) && sessionState != Transport.BUFFERING
                            // An existing layout/session refresh can find the timer after the
                            // initial paused probes stopped. Re-read it, never replay its anchor.
                            Triple(playing, seekRefresh, track?.sample?.clock?.positionMs)
                        }.collectLatest { (playing, seek, _) ->
                            timeline.setPlaying(playing)
                            val pausedSeek = !playing && seek != lastSeek
                            if (seek != lastSeek) timeline.seekStarted(SystemClock.uptimeMillis())
                            lastSeek = seek
                            val paused = metadata?.takeIf { it.selection == selection }?.let { raw ->
                                val sample = current()?.sample ?: return@let null
                                pausedPosition(raw, sample.clock.transport, sample.media?.durationMs)
                            }
                            if (!playing && !pausedSeek && paused != null) {
                                timeline.lyricTick(paused, SystemClock.uptimeMillis())
                                return@collectLatest
                            }
                            var probes = 0
                            var unchanged = 0
                            while (current() != null && (playing || probes++ < 3)) {
                                val wait = timeline.lyricFreshFor(SystemClock.uptimeMillis())
                                // Normally the native song-keyed callbacks deliver the high-rate
                                // clock. Only supplement the older/coarse timer while they are idle.
                                if (wait == 0L || !playing) {
                                    val before = timeline.time.value
                                    native.positionMs(id)?.let { publish(it, fromLyrics = false, pausedSeek = pausedSeek) }
                                    unchanged = if (timeline.time.value != before) 0 else (unchanged + 1).coerceAtMost(3)
                                }
                                delay(when {
                                    !playing -> 150L
                                    wait > 0 -> wait
                                    unchanged >= 3 -> 250L
                                    else -> 50L
                                })
                            }
                        }
                    } finally {
                        timeline.setPlaying(false)
                        uiListener?.close()
                        lyricListener?.close()
                    }
                }
            }
            timeline.time
        }
    }

    private fun full(show: Boolean) {
        if (show == expanded) return
        checking?.cancel()
        expanded = show
        route.expanded = show
        refreshButtons()
    }

    private fun original() = guarded {
        if (panel?.activeSongPage == true) {
            track?.sample?.media?.songId?.let { id ->
                native.positionMs(id)?.let { tick ->
                    val item = track ?: return@let
                    val paused = metadata?.takeIf { it.selection == item.selection }?.let { raw ->
                        pausedPosition(raw, item.sample.clock.transport, item.sample.media?.durationMs)
                    }
                    transport.restoreProgress(id, paused ?: tick)
                }
            }
        }
        route.playback = false
        full(false)
        route.native = true
        route.panel = null
        closePanel()
        onNative()
    }

    private fun back() = guarded {
        if (unsafeToCover() || panel?.activeSongPage != true) return@guarded
        if (expanded) {
            full(false)
        } else {
            route.playback = false
            activity.finish()
        }
    }

    private fun closePanel() {
        val window = panel ?: run {
            restoreNativePlayer()
            return
        }
        panel = null
        runCatching { modeObserver?.close() }
        modeObserver = null
        clearButtons()
        reading?.cancel()
        originalCover = null
        cover = null
        window.close()
    }

    private inline fun guarded(action: () -> Unit) {
        if (closed) return
        try { action() } catch (e: Exception) { onFailure(e) } catch (e: LinkageError) { onFailure(e) }
    }

    override fun close() {
        if (closed) return
        closed = true
        active = false
        if (!activity.isFinishing) savePanel()
        scope.cancel()
        decor.removeCallbacks(afterFocus)
        decor.viewTreeObserver.takeIf { it.isAlive }?.apply {
            removeOnGlobalLayoutListener(globalLayout)
            removeOnWindowFocusChangeListener(focus)
        }
        runCatching { closePanel() }
    }
}
