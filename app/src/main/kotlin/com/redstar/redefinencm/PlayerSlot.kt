package com.redstar.redefinencm

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.runtime.Composable

/** Match only a standalone player root, never an embedded player or the home mini bar.
 *  With [hidden], a root already INVISIBLE because the replacement pre-hid it before the
 *  first draw also matches; every other requirement stays the same. */
internal fun playerRoot(activity: Activity, hidden: Boolean = false): ViewGroup? {
    val parent = activity.findViewById<View>(android.R.id.content) as? FrameLayout ?: return null
    if (!parent.isAttachedToWindow || parent.layoutTransition != null) return null
    if (parent.childCount == 2) {
        val extra = parent.getChildAt(1)
        if (extra.visibility != View.GONE || extra.javaClass.simpleName != "GlobalFloatingContainer") return null
    } else if (parent.childCount != 1) return null
    val root = parent.getChildAt(0) as? ViewGroup ?: return null
    val shown = root.isShown || (hidden && root.visibility == View.INVISIBLE && parent.isShown)
    if (!shown || !root.isEnabled || root.alpha != 1f || root.layoutParams !is FrameLayout.LayoutParams) return null
    val knownIds = root.id == PLAYER_ROOT
    if (!knownIds && root.javaClass.simpleName != "PlayerContainerRelativeLayout") return null
    if (root.showsPodcast()) return null
    var matched = false
    for (i in 0 until root.childCount) {
        val container = root.getChildAt(i) as? RelativeLayout ?: continue
        if (container.visibility != View.VISIBLE || container.alpha <= 0f) continue
        if (!(knownIds && container.id == PLAYER_CONTAINER) && !container.hasSongControls()) continue
        if (matched) return null
        matched = true
    }
    return root.takeIf { matched }
}

// Resource IDs can move between releases. Require both metadata and time labels in one
// visible controls column; a generic RelativeLayout or a title alone is not a player.
private fun RelativeLayout.hasSongControls(): Boolean {
    for (i in 0 until childCount) {
        val controls = getChildAt(i) as? LinearLayout ?: continue
        if (controls.visibility != View.VISIBLE) continue
        var title = false
        var times = 0
        for (j in 0 until controls.childCount) {
            val row = controls.getChildAt(j) as? ViewGroup ?: continue
            if (row.visibility != View.VISIBLE) continue
            for (k in 0 until row.childCount) {
                val text = row.getChildAt(k) as? TextView ?: continue
                if (text.visibility != View.VISIBLE) continue
                when (text.javaClass.simpleName) {
                    "PlayerPageMarqueeTextView" -> title = true
                    "PlayerPageTextView" -> times++
                }
            }
        }
        if (title && times == 2) return true
    }
    return false
}

/** In-place content switch. No window or decor overlay. */
internal class PlayerSlot(
    private val activity: Activity,
    private val resources: Resources,
    private val onFailure: (Throwable) -> Unit,
    private val onBack: () -> Unit,
) : AutoCloseable {
    private var native: ViewGroup? = null
    private var nativeFocus: View? = null
    private var frame: BackFrame? = null
    private var layer: ModuleLayer? = null
    private var unregister: (() -> Unit)? = null
    private var restoreBars: (() -> Unit)? = null
    private var lightBars: Boolean? = null
    private var closed = false
    private var resumed = true

    // Some configuration changes replace setContentView without recreating the Activity.
    // Ignore temporary floating siblings, but never retain a detached or superseded slot.
    val ownsContent: Boolean
        get() {
            val current = frame ?: return false
            val parent = current.parent as? FrameLayout ?: return false
            val root = native ?: return false
            return current.isAttachedToWindow && parent.getChildAt(0) === current &&
                root.parent === parent && parent.getChildAt(1) === root &&
                root.visibility == View.INVISIBLE && !root.showsPodcast()
        }

    fun setResumed(resumed: Boolean) {
        this.resumed = resumed
        layer?.setResumed(resumed)
        refreshBack()
    }

    fun saveState(): Bundle? = layer?.saveState()

    // Check ownership and scene only. Song actions never need the native button hierarchy.
    val activeSongPage: Boolean
        get() {
            val current = frame ?: return false
            val parent = current.parent as? FrameLayout ?: return false
            if (!current.isShown || parent.getChildAt(0) !== current || parent.childCount !in 2..3 ||
                (parent.childCount == 3 && parent.getChildAt(2).visibility == View.VISIBLE)) return false
            val root = native ?: return false
            return root === parent.getChildAt(1) && root.isAttachedToWindow &&
                root.visibility == View.INVISIBLE && root.isEnabled && root.alpha > 0f && !root.showsPodcast()
        }

    fun open(
        onSongReady: () -> Unit = {},
        restored: Bundle? = null,
        hiddenRoot: View? = null,
        content: @Composable () -> Unit,
    ): Boolean {
        if (closed || activity.isFinishing || activity.isDestroyed) return false
        frame?.let { return it.isAttachedToWindow }
        val root = playerRoot(activity, hidden = hiddenRoot != null) ?: return false
        if (root.visibility == View.INVISIBLE && root !== hiddenRoot) return false
        val parent = root.parent as? FrameLayout ?: return false
        val params = root.layoutParams as? FrameLayout.LayoutParams ?: return false
        onSongReady()

        val composition = ModuleLayer(activity, resources, restored) { error ->
            if (!closed) try { close() } finally { onFailure(error) }
        }
        val replacement = BackFrame(activity, ::back, ::handlesBack, composition::configurationChanged)
        frame = replacement
        layer = composition
        var mounted = false
        try {
            composition.render(content)
            replacement.addView(composition.view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            native = root
            nativeFocus = root.findFocus()
            // The host still owns this hierarchy and reads metadata by ID. INVISIBLE keeps it
            // measured and attached but removes it from drawing, input and accessibility.
            root.visibility = View.INVISIBLE
            parent.addView(replacement, 0, FrameLayout.LayoutParams(params))
            if (closed || !composition.view.isAttachedToWindow || !composition.view.hasComposition) return false
            if (parent.hasWindowFocus()) replacement.requestFocus()
            refreshBack()
            mounted = true
            return true
        } finally {
            if (!mounted) close()
        }
    }

    private fun handlesBack() = resumed && !closed && activeSongPage && !activity.isFinishing && !activity.isDestroyed

    // An in-window host overlay or a podcast page owns its own back navigation. Never keep a
    // dormant callback at the top of the dispatcher stack while our controls are covered.
    fun refreshBack() {
        if (Build.VERSION.SDK_INT < 33 || closed) return
        if (!handlesBack()) {
            unregister?.invoke()
            unregister = null
        } else if (unregister == null) {
            val dispatcher = activity.onBackInvokedDispatcher
            val callback = OnBackInvokedCallback { back() }
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            unregister = { dispatcher.unregisterOnBackInvokedCallback(callback) }
        }
    }

    private fun back() {
        if (handlesBack()) onBack()
    }

    // Change only the icon bits. Keep the player's edge-to-edge policy, bar colours and insets.
    @Suppress("DEPRECATION")
    fun bars(light: Boolean) {
        if (closed || frame == null || lightBars == light) return
        val window = activity.window
        if (Build.VERSION.SDK_INT >= 30) {
            val controller = window.insetsController ?: return
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            if (restoreBars == null) {
                val original = controller.systemBarsAppearance and mask
                restoreBars = { controller.setSystemBarsAppearance(original, mask) }
            }
            controller.setSystemBarsAppearance(if (light) mask else 0, mask)
        } else {
            val decor = window.decorView
            val mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            if (restoreBars == null) {
                val original = decor.systemUiVisibility and mask
                restoreBars = { decor.systemUiVisibility = (decor.systemUiVisibility and mask.inv()) or original }
            }
            decor.systemUiVisibility = (decor.systemUiVisibility and mask.inv()) or (if (light) mask else 0)
        }
        lightBars = light
    }

    override fun close() {
        if (closed) return
        closed = true
        val replacement = frame
        val root = native
        val focus = nativeFocus
        val composition = layer
        native = null
        nativeFocus = null
        frame = null
        layer = null
        val leaving = activity.isFinishing || activity.isDestroyed
        runCatching { unregister?.invoke() }
        unregister = null
        if (leaving) {
            // The window is leaving. Restoring the native hierarchy now would flash the
            // original player during the exit animation; keep it hidden and release the
            // composition only when the window is actually removed.
            restoreBars = null
            if (replacement?.isAttachedToWindow != true) {
                composition?.close()
                return
            }
            replacement.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) = Unit
                override fun onViewDetachedFromWindow(view: View) {
                    view.removeOnAttachStateChangeListener(this)
                    composition?.close()
                }
            })
            return
        }
        try {
            (replacement?.parent as? ViewGroup)?.removeView(replacement)
        } finally {
            try {
                if (root?.visibility == View.INVISIBLE) root.visibility = View.VISIBLE
                if (focus?.isShown == true && focus.hasWindowFocus() && !activity.isFinishing && !activity.isDestroyed) {
                    focus.requestFocus()
                }
            } finally {
                try { restoreBars?.invoke() } finally {
                    restoreBars = null
                    composition?.close()
                }
            }
        }
    }

    // A listener on ComposeView misses keys when its AndroidComposeView child takes focus.
    // Confine the legacy fallback to this subtree; never intercept Activity/Window callbacks.
    @SuppressLint("ViewConstructor")
    private class BackFrame(
        activity: Activity,
        private val back: () -> Unit,
        private val handlesBack: () -> Boolean,
        private val configurationChanged: () -> Unit,
    ) : FrameLayout(activity) {
        private var tracking = false
        private val origin = IntArray(2)
        private var delivered: WindowInsets? = null

        init {
            descendantFocusability = FOCUS_AFTER_DESCENDANTS
            isFocusableInTouchMode = true
            isSaveFromParentEnabled = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        // The host's AppCompat parent can consume status bars before this late-mounted child
        // sees them. Rebase the window's insets to this frame. Do not inset the background or
        // consume insets for the host's siblings, even on Android 9/10.
        private fun deliverInsets(fallback: WindowInsets? = null) {
            val window = rootView
            if (width == 0 || height == 0 || window.width == 0 || window.height == 0) return
            getLocationInWindow(origin)
            val root = rootWindowInsets
            val local = when {
                root == null -> fallback
                width == window.width && height == window.height && origin[0] == 0 && origin[1] == 0 -> root
                Build.VERSION.SDK_INT >= 29 -> root.inset(
                    origin[0].coerceAtLeast(0), origin[1].coerceAtLeast(0),
                    (window.width - origin[0] - width).coerceAtLeast(0),
                    (window.height - origin[1] - height).coerceAtLeast(0),
                )
                else -> fallback
            } ?: return
            if (local == delivered) return
            delivered = local
            super.dispatchApplyWindowInsets(local)
        }

        override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
            deliverInsets(insets)
            return insets
        }

        override fun onConfigurationChanged(newConfig: Configuration) {
            super.onConfigurationChanged(newConfig)
            configurationChanged()
            delivered = null
            requestApplyInsets()
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            if (changed || delivered == null) deliverInsets()
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            if (!hasWindowFocus) tracking = false
            super.onWindowFocusChanged(hasWindowFocus)
            if (hasWindowFocus) deliverInsets()
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
            if (!handlesBack()) {
                tracking = false
                return super.dispatchKeyEvent(event)
            }
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0) tracking = true
                    if (tracking) return true
                }
                KeyEvent.ACTION_UP -> if (tracking) {
                    tracking = false
                    if (!event.isCanceled) back()
                    return true
                }
            }
            return super.dispatchKeyEvent(event)
        }
    }
}
