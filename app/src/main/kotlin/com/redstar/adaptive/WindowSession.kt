// SPDX-License-Identifier: MIT · RedSTAR_LSPosed / kit
package com.redstar.adaptive

import android.app.Activity
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.WeakHashMap

/** No Activity or View in these values. Retain the last host request across stop/start, not tasks. */
internal class WindowPolicy {
    private data class Request(val original: Int, val applied: Int)
    private val requests = WeakHashMap<Activity, Request>()
    private val keyboard = WeakHashMap<Activity, Int>()
    private val active = mutableMapOf<Activity, WindowSession>()

    fun start(session: WindowSession) {
        active.put(session.activity, session)?.takeUnless { it === session }?.stop()
    }

    fun stop(session: WindowSession) {
        active.remove(session.activity, session)
    }

    /** Ask for the normal editor instead of an IME-owned fullscreen copy in short windows.
     * Only add layout flags. Do not replace the connection, touch text or modify actions. */
    fun preferInlineInput(view: View, info: EditorInfo) {
        if (Looper.myLooper() != Looper.getMainLooper() || !view.isAttachedToWindow) return
        val root = view.rootView
        if (root.width <= root.height || root.height < 240 * view.resources.displayMetrics.density) return
        if (active.values.none { it.followRotation && it.activity.window.peekDecorView() === root }) return
        info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    }

    /** Called by the host's setRequestedOrientation interceptor, not by the system server. */
    fun orientation(activity: Activity, request: Int, starting: () -> SharedPreferences?): Int {
        if (Looper.myLooper() != Looper.getMainLooper()) return request
        val session = active[activity]
        if (session?.writingOrientation == true) return request
        // A lock set in onCreate must not cause a second rotation (and relaunch) before onResume.
        val initial = if (session == null) starting() else null
        val landscape = session?.landscape ?: (initial?.getBoolean(WindowSession.LANDSCAPE, false) == true)
        if (!request.canAdapt(landscape) || !(session?.followRotation ?: (initial != null)) || activity.isInMultiWindowMode ||
            activity.isInPictureInPictureMode || activity.isFinishing || activity.isDestroyed) {
            requests.remove(activity)
            return request
        }
        val next = target(landscape)
        requests[activity] = Request(request, next)
        return next
    }

    fun applyRotation(session: WindowSession, enabled: Boolean) {
        val page = session.activity
        if (page.isFinishing || page.isDestroyed || page.isInPictureInPictureMode || page.isInMultiWindowMode) return
        val previous = requests[page]
        if (!enabled && previous == null) return
        val now = page.requestedOrientation
        val original = if (now == previous?.applied) previous.original else now
        val wanted = if (enabled && original.canAdapt(session.landscape)) target(session.landscape) else original
        if (wanted != now) session.requestOrientation(wanted)
        if (wanted != original) requests[page] = Request(original, wanted) else requests.remove(page)
    }

    // Keep the host's normal view-state restoration in charge of drafts, selection and focus.
    // Never copy text or reopen an editor that the user has since left.
    fun save(page: Activity, state: Bundle) = isolated("save keyboard") {
        val focus = page.currentFocus as? EditText ?: return@isolated
        if (focus.id > 0 && focus.showSoftInputOnFocus && page.windowFrame(null)?.ime == true) {
            state.putInt(IME_KEY, focus.id)
        }
    }

    fun created(page: Activity, state: Bundle?) = isolated("restore keyboard") {
        val id = state?.getInt(IME_KEY, View.NO_ID) ?: return@isolated
        if (id > 0) keyboard[page] = id
    }

    fun onFocus(page: Activity, frame: WindowFrame) {
        if (keyboard.isEmpty() || !page.hasWindowFocus()) return
        val id = keyboard.remove(page) ?: return
        val config = page.resources.configuration
        if (frame.ime || config.keyboard != Configuration.KEYBOARD_NOKEYS &&
            config.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO) return
        val focus = page.currentFocus as? EditText ?: return
        if (id != focus.id || !focus.showSoftInputOnFocus || !focus.isShown || !focus.isEnabled) return
        focus.post {
            if (focus.isAttachedToWindow && focus.hasWindowFocus() && focus.isFocused && focus.isShown) {
                isolated("show keyboard") {
                    page.getSystemService(InputMethodManager::class.java)?.showSoftInput(focus, 0)
                }
            }
        }
    }

    private fun target(landscape: Boolean) = if (landscape) ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_USER

    private fun Int.canAdapt(landscape: Boolean) = when (this) {
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT,
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT,
        ActivityInfo.SCREEN_ORIENTATION_LOCKED, ActivityInfo.SCREEN_ORIENTATION_NOSENSOR,
        ActivityInfo.SCREEN_ORIENTATION_BEHIND -> true
        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ActivityInfo.SCREEN_ORIENTATION_USER,
        ActivityInfo.SCREEN_ORIENTATION_FULL_USER, ActivityInfo.SCREEN_ORIENTATION_SENSOR,
        ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR -> landscape
        else -> false // Preserve manual landscape and reverse-landscape choices.
    }

    private companion object { const val IME_KEY = "com.redstar.adaptive.focusedEditor" }
}

/** One listener set per visible Activity. Page adapters never own the host's Insets callbacks. */
internal class WindowSession(
    val activity: Activity,
    private val policy: WindowPolicy,
    private val prefs: SharedPreferences,
    private val key: String,
    private val browse: Boolean,
    private val observeHinge: Boolean = true,
    private val onPreferences: ((SharedPreferences) -> Boolean)? = null,
    private val onFrame: (WindowFrame?, Boolean) -> Unit,
) : ViewTreeObserver.OnGlobalLayoutListener, ViewTreeObserver.OnWindowFocusChangeListener,
    View.OnAttachStateChangeListener, SharedPreferences.OnSharedPreferenceChangeListener {
    private val decor = activity.window.decorView
    private val edges = if (browse) ContentEdges(activity) else null
    private var running = false
    private var enabled = false
    private var fullscreen = false
    private var rotationDirty = true
    private var multiWindow = false
    private var fold: WindowHinge? = null
    private var tracker: Job? = null
    private var updating = false
    var writingOrientation = false
        private set
    var landscape = false
        private set
    val followRotation get() = enabled && !fullscreen && !activity.window.isFloating

    fun start() {
        if (running) return refresh()
        running = true
        policy.start(this)
        decor.addOnAttachStateChangeListener(this)
        prefs.registerOnSharedPreferenceChangeListener(this)
        enabled = prefs.getBoolean(key, true)
        landscape = prefs.getBoolean(LANDSCAPE, false)
        if (decor.isAttachedToWindow) onViewAttachedToWindow(decor)
    }

    fun refresh() {
        rotationDirty = true
        onGlobalLayout()
    }

    fun fullscreen(active: Boolean) {
        if (fullscreen == active) return
        fullscreen = active
        rotationDirty = !active
    }

    internal fun requestOrientation(value: Int) {
        writingOrientation = true
        try { activity.requestedOrientation = value } finally { writingOrientation = false }
    }

    override fun onViewAttachedToWindow(v: View) {
        if (!running) return
        decor.viewTreeObserver.addOnGlobalLayoutListener(this)
        decor.viewTreeObserver.addOnWindowFocusChangeListener(this)
        trackFold()
        refresh()
    }

    private fun trackFold() {
        tracker?.cancel()
        tracker = null
        fold = null
        if (enabled && observeHinge && decor.isAttachedToWindow) {
            isolated("fold tracking") {
                tracker = CoroutineScope(Dispatchers.Main).launch {
                    windowHinges(activity).collect { hinge ->
                        if (fold != hinge) {
                            fold = hinge
                            onGlobalLayout()
                        }
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(focused: Boolean) {
        if (focused) onGlobalLayout()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (!running) return
        isolated("preferences") {
            val changed = onPreferences?.invoke(prefs) == true
            if (key == this.key || key == LANDSCAPE || key == null) {
                val wasEnabled = enabled
                enabled = prefs.getBoolean(this.key, true)
                landscape = prefs.getBoolean(LANDSCAPE, false)
                if (enabled != wasEnabled) trackFold()
                refresh()
            } else if (changed) onGlobalLayout()
        }
    }

    override fun onGlobalLayout() {
        if (!running || updating || !decor.isAttachedToWindow || !decor.isLaidOut) return
        updating = true
        try {
            val frame = activity.windowFrame(fold)
            if (frame != null && enabled) {
                edges?.apply(frame)
                policy.onFocus(activity, frame)
            } else edges?.restore()
            onFrame(frame, enabled)
            if (multiWindow != activity.isInMultiWindowMode) {
                multiWindow = activity.isInMultiWindowMode
                rotationDirty = true
            }
            // Never query requestedOrientation via Binder in the layout hot path.
            if (rotationDirty && frame != null && !multiWindow && !fullscreen) {
                rotationDirty = false
                isolated("window rotation") { policy.applyRotation(this, followRotation) }
            }
        } catch (error: Throwable) {
            if (error !is Exception && error !is LinkageError) throw error
            Log.w(TAG, "Using native layout: ${error.javaClass.simpleName}")
            stop()
        } finally { updating = false }
    }

    override fun onViewDetachedFromWindow(v: View) {
        tracker?.cancel()
        tracker = null
        fold = null
        decor.viewTreeObserver.takeIf { it.isAlive }?.run {
            removeOnGlobalLayoutListener(this@WindowSession)
            removeOnWindowFocusChangeListener(this@WindowSession)
        }
        isolated("restore page") { onFrame(null, false) }
        isolated("restore insets") { edges?.restore() }
    }

    fun stop() {
        if (!running) return
        running = false
        policy.stop(this)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        decor.removeOnAttachStateChangeListener(this)
        onViewDetachedFromWindow(decor)
    }

    companion object { const val LANDSCAPE = "prefer_landscape" }
}

private const val TAG = "RedSTAR.Window"

private inline fun isolated(name: String, action: () -> Unit) {
    try { action() } catch (error: Throwable) {
        if (error !is Exception && error !is LinkageError) throw error
        Log.w(TAG, "$name unavailable: ${error.javaClass.simpleName}")
    }
}
