package com.redstar.redefinencm

import android.animation.ValueAnimator
import android.app.Activity
import android.content.SharedPreferences
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.LinearLayout
import android.widget.RelativeLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.redstar.adaptive.WindowFrame
import kotlin.math.abs
import kotlin.math.roundToInt

// Dock geometry IDs live in HostIds, resolved from the host resource table at startup.

/** Adjust the native dock's geometry and outer edge without replacing its controls or dispatch. */
internal class FloatingDock(activity: Activity) : AutoCloseable {
    private val decor = activity.window.decorView
    private val prefs = Options.preferences(activity)
    private val accessibility = activity.getSystemService(AccessibilityManager::class.java)
    private var resumed = false
    private var listening = false
    private var failed = false
    private var layout: NativeDock? = null
    private var window: WindowFrame? = null
    private var placement: DockPlacement? = null
    private var generation = 0
    private var right = true
    private var holdingDock = false
    private var position = 0f
    private var motion: ValueAnimator? = null
    private var deferringDraw = false
    private val location = IntArray(2)
    private val easing = AccelerateDecelerateInterpolator()
    private val global = ViewTreeObserver.OnGlobalLayoutListener { guarded { updateLayout() } }
    private val focus = ViewTreeObserver.OnWindowFocusChangeListener { guarded { settle() } }
    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        removeDrawDeferral()
        false // Only skip the frame with old bounds and new layout parameters.
    }
    private val preference = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == Options.FLOATING_DOCK) guarded { syncPreference() }
    }
    val tracksTaps get() = listening && placement?.moves == true

    fun windowChanged(frame: WindowFrame?) = guarded {
        if (window == frame) return@guarded
        window = frame
        if (listening) updateLayout()
    }

    fun resume() = guarded {
        if (resumed) return@guarded
        resumed = true
        prefs.registerOnSharedPreferenceChangeListener(preference)
        syncPreference()
    }

    fun pause() = guarded {
        pauseListening()
        // Keep geometry across native player launches, dialogs and foreground cycles.
        settle()
    }

    override fun close() {
        pauseListening()
        release()
    }

    private fun pauseListening() {
        if (resumed) prefs.unregisterOnSharedPreferenceChangeListener(preference)
        resumed = false
        observeLayout(false)
        removeDrawDeferral()
    }

    private fun syncPreference() {
        if (!resumed) return
        val enabled = try { prefs.getBoolean(Options.FLOATING_DOCK, false) } catch (_: ClassCastException) { false }
        observeLayout(enabled)
        if (enabled) updateLayout() else release()
    }

    private fun observeLayout(enable: Boolean) {
        if (enable == listening) return
        listening = enable
        decor.viewTreeObserver.takeIf { it.isAlive }?.apply {
            if (enable) {
                addOnGlobalLayoutListener(global)
                addOnWindowFocusChangeListener(focus)
            } else {
                removeOnGlobalLayoutListener(global)
                removeOnWindowFocusChangeListener(focus)
            }
        }
    }

    private fun updateLayout() {
        if (!listening || !decor.isAttachedToWindow) return
        val dock = layout?.takeIf { it.attached() } ?: run {
            release()
            NativeDock.find(decor)?.also { layout = it } ?: return
        }
        val next = if (dock.supportsFloating() && !dock.hasTabHint()) {
            // Compare in the window's own coordinate space (also correct for split screen).
            val insets = ViewCompat.getRootWindowInsets(decor)?.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.mandatorySystemGestures())
            dock.root.getLocationInWindow(location)
            val x = location[0]
            val y = location[1]
            decor.getLocationInWindow(location)
            val left = ((insets?.left ?: 0) - (x - location[0])).coerceAtLeast(0)
            val right = ((insets?.right ?: 0) - (location[0] + decor.width - x - dock.root.width)).coerceAtLeast(0)
            val bottom = ((insets?.bottom ?: 0) - (location[1] + decor.height - y - dock.root.height)).coerceAtLeast(0)
            val frame = window
            val imeOverlap = frame != null && frame.ime && frame.height - frame.imeBottom < y + dock.root.height - bottom
            if (imeOverlap) null else dockPlacement(dock.root.width, dock.root.height, dock.nav.resources.displayMetrics.density,
                dock.nav.resources.configuration.fontScale, dock.nav.childCount, left, right, bottom,
                dock.root.verticalFold(frame))
        } else null
        if (next == null) {
            if (placement != null) {
                generation++
                settleInput()
                placement = null
                dock.restore()
            }
            return
        }
        val changedPlacement = next != placement
        if (changedPlacement) {
            generation++
            settleInput()
            placement = next
            position = next.x(right)
        }
        val remeasuring = dock.fit(next, window != null)
        dock.place(position)
        if (changedPlacement && remeasuring && !deferringDraw) {
            decor.viewTreeObserver.addOnPreDrawListener(preDraw)
            deferringDraw = true
        }
    }

    private fun removeDrawDeferral() {
        if (!deferringDraw) return
        deferringDraw = false
        decor.viewTreeObserver.takeIf { it.isAlive }?.removeOnPreDrawListener(preDraw)
    }

    private fun activeDock(): NativeDock? = layout?.takeIf {
        tracksTaps && it.attached() && it.nav.isShown && it.nav.alpha > 0f && it.nav.width == placement?.width
    }

    private fun canFollowTouch() = decor.hasWindowFocus() && accessibility?.isTouchExplorationEnabled != true &&
        ViewCompat.getRootWindowInsets(decor)?.isVisible(WindowInsetsCompat.Type.ime()) != true

    private fun touchDock(event: MotionEvent): NativeDock? = if (canFollowTouch()) {
        activeDock()?.takeUnless { it.obscuresTouch(event.rawX, event.rawY) }
    } else null

    /** Moves the dock the instant a touch lands on a page half; native dispatch is untouched. */
    fun beforeTouch(event: MotionEvent) {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return
        if (!tracksTaps) return
        guarded {
            if (holdingDock) { holdingDock = false; slide() }
            val dock = touchDock(event) ?: return@guarded
            if (dock.hit(event.rawX, event.rawY)) {
                // Holding the physical control still matters if a previous tap is moving it.
                if (motion?.isRunning == true) {
                    holdingDock = true
                    stopMotion()
                }
            } else {
                // The dock follows the tapped half of a wide screen as soon as the finger lands.
                val side = sideAt(dock, event.rawX, event.rawY)
                if (side != null && side != right) {
                    right = side
                    if (activeDock() != null && canFollowTouch()) slide() else settle()
                }
            }
        }
    }

    /** Resumes a slide the user paused by holding the physical dock. */
    fun afterTouch() = guarded {
        if (!holdingDock) return@guarded
        holdingDock = false
        if (activeDock() != null && canFollowTouch()) slide() else settle()
    }

    private fun sideAt(dock: NativeDock, rawX: Float, rawY: Float): Boolean? {
        dock.root.getLocationOnScreen(location)
        val x = rawX - location[0]
        val y = rawY - location[1]
        if (x < 0f || x >= dock.root.width || y < 0f || y >= dock.root.height) return null
        val fold = dock.root.verticalFold(window)
        return if (fold == null) x >= dock.root.width / 2f else x >= (fold.before + fold.after) / 2f
    }

    private fun slide() {
        val target = placement?.x(right) ?: return
        stopMotion()
        if (position == target || !ValueAnimator.areAnimatorsEnabled() || window?.hinge?.vertical == true) {
            place(target)
            return
        }
        // Retarget from the currently displayed position; no layout passes during the animation.
        val animator = ValueAnimator.ofFloat(position, target).apply {
            interpolator = easing
            val density = decor.resources.displayMetrics.density
            duration = (180 + (abs(target - position) / density * 0.42f).roundToInt()).coerceAtMost(340).toLong()
            addUpdateListener { animation -> guarded { place(animation.animatedValue as Float) } }
        }
        motion = animator
        animator.start()
    }

    private fun place(x: Float) {
        position = x
        layout?.place(x)
    }

    private fun stopMotion() {
        motion?.cancel()
        motion = null
    }

    private fun settleInput() {
        holdingDock = false
        stopMotion()
    }

    private fun settle() {
        settleInput()
        placement?.let { place(it.x(right)) }
    }

    private fun release() {
        removeDrawDeferral()
        generation++
        settleInput()
        placement = null
        val old = layout
        layout = null
        old?.restore()
    }

    private inline fun guarded(block: () -> Unit) {
        if (failed) return
        try { block() }
        catch (error: RuntimeException) { fallBack(error) }
        catch (error: LinkageError) { fallBack(error) }
    }

    private fun fallBack(error: Throwable) {
        failed = true
        runCatching(::close)
        Log.w(TAG, "Using native dock: ${error.javaClass.simpleName}")
    }
}

internal data class DockPlacement(val width: Int, val left: Int, val right: Int, val lift: Int, val safeBottom: Int = 0) {
    val moves get() = left != right
    fun x(onRight: Boolean) = (if (onRight) right else left).toFloat()
}

internal fun dockPlacement(
    width: Int, height: Int, density: Float, fontScale: Float, tabs: Int, safeLeft: Int, safeRight: Int, safeBottom: Int,
    fold: PageFold? = null,
): DockPlacement? {
    fun dp(value: Int) = (value * density).roundToInt()
    if (tabs !in 2..7 || height - safeBottom < dp(240)) return null
    val safeWidth = width - safeLeft - safeRight
    val available = safeWidth - 2 * dp(12)
    val minimum = maxOf(dp(280), (dp(56) * tabs * fontScale.coerceAtLeast(1f)).roundToInt())
    if (available < minimum) return null // Don't compress native tab targets or playback controls.
    val wide = useWideLayout(safeWidth, height, density)
    val desired = if (wide) minOf(dp(420), (safeWidth * 0.58f).roundToInt()) else available
    val compact = desired.coerceIn(minimum, minOf(available, maxOf(minimum, dp(420))))
    val lift = dp(8) + safeBottom
    if (fold != null) {
        val fromLeft = safeLeft + dp(12)
        val fromRight = width - safeRight - dp(12)
        val first = fold.before - fromLeft
        val second = fromRight - fold.after
        // Shift between panes only if each holds a complete dock. Never split its touch targets.
        val size = minOf(compact, if (minOf(first, second) >= minimum) minOf(first, second) else maxOf(first, second))
        if (size < minimum) return null
        val firstX = if (size <= first) fromLeft else fromRight - size
        val secondX = if (size <= second) fromRight - size else fromLeft
        return DockPlacement(size, firstX, secondX, lift, safeBottom)
    }
    if (!wide || available - compact < dp(48)) {
        val center = safeLeft + (safeWidth - compact) / 2
        return DockPlacement(compact, center, center, lift, safeBottom)
    }
    return DockPlacement(compact, safeLeft + dp(12), width - safeRight - dp(12) - compact, lift, safeBottom)
}

// 9.6.43: RelativeLayout owns the nav anchor and the mini stack is ABOVE it. Keep
// the pager, guest guides, and the two original controls in their original parents.
private class NativeDock(
    val root: RelativeLayout,
    val nav: LinearLayout,
    private val header: ViewGroup,
    private val viewport: DockViewport,
    private val stack: LinearLayout,
    private val mini: LinearLayout,
    private val drawerPanel: View,
    private val rail: View,
    private val overlays: List<ViewGroup>,
    background: View,
    centerBackground: View,
    divider: View,
) {
    private val navPart = DockPart(nav, lift = true)
    private val miniPart = DockPart(mini, offset = stack)
    private val backgrounds = listOf(DockPart(background, lift = true), DockPart(centerBackground, lift = true))
    private val parts = listOf(navPart, miniPart, DockPart(divider)) + backgrounds
    private val reserve = DockDimension()
    private val location = IntArray(2)

    fun attached() = root.isAttachedToWindow && nav.parent === root && header.parent === root &&
        stack.parent === root && mini.parent === stack && viewport.attachedTo(header) &&
        parts.all { it.view.parent === (it.offset ?: root) }

    fun supportsFloating(): Boolean {
        val params = nav.layoutParams as? RelativeLayout.LayoutParams ?: return false
        val stackParams = stack.layoutParams as? RelativeLayout.LayoutParams ?: return false
        return rail.visibility != View.VISIBLE && nav.visibility == View.VISIBLE &&
            nav.orientation == LinearLayout.HORIZONTAL &&
            params.height > 0 && nav.height > 0 &&
            params.getRule(RelativeLayout.ALIGN_PARENT_BOTTOM) == RelativeLayout.TRUE &&
            stackParams.getRule(RelativeLayout.ABOVE) == NAV && stackParams.width == ViewGroup.LayoutParams.MATCH_PARENT &&
            navPart.originalWidth() == ViewGroup.LayoutParams.MATCH_PARENT &&
            miniPart.originalWidth() == ViewGroup.LayoutParams.MATCH_PARENT &&
            backgrounds.none { it.view.visibility == View.VISIBLE && it.originalBottom() != navPart.originalBottom() } &&
            header.width == root.width && parts.all { it.stillOwnsX() }
    }

    fun obscuresTouch(x: Float, y: Float): Boolean {
        // DrawerLayout uses INVISIBLE at zero slide offset; VISIBLE also covers a partially open drawer.
        if (drawerPanel.isShown && drawerPanel.alpha > 0f || hasTabHint()) return true
        return overlays.any { overlay ->
            inView(overlay, x, y) && (0 until overlay.childCount).any { inView(overlay.getChildAt(it), x, y) }
        }
    }

    fun hasTabHint(): Boolean {
        // The host positions these bubbles against the full-width nav, independently of its bounds.
        for (i in 0 until root.childCount) {
            val candidate = root.group(i) ?: continue
            if ((candidate.javaClass.name == "$HOST_CODE.main.hint.BottomTabGuideBubbleContainer" ||
                    candidate.javaClass.name == "$HOST_CODE.main.hint.ServerTabHintContainer") &&
                candidate.isShown && candidate.hasHintContent()) return true
        }
        return false
    }

    private fun ViewGroup.hasHintContent(): Boolean = (0 until childCount).any {
        val frame = getChildAt(it)
        frame.visibility == View.VISIBLE && (frame.width > 0 && frame.height > 0 ||
            frame is ViewGroup && (0 until frame.childCount).any { i -> frame.getChildAt(i).visibility == View.VISIBLE })
    }

    fun hit(x: Float, y: Float) = inView(nav, x, y) ||
        inView(inlineMiniRow() ?: mini, x, y)

    private fun inlineMiniRow(): ViewGroup? = mini.direct(MINI_CONTENT)?.takeIf {
        it is LinearLayout && it.isShown && it.width == mini.width && it.left == 0 &&
            it.height > 0 && it.top >= 0 && it.bottom == mini.height
    }

    private fun inView(view: View, x: Float, y: Float): Boolean {
        if (!view.isShown || view.alpha <= 0f || view.width == 0 || view.height == 0) return false
        view.getLocationOnScreen(location)
        return x >= location[0] && x < location[0] + view.width && y >= location[1] && y < location[1] + view.height
    }

    fun fit(plan: DockPlacement, adaptive: Boolean): Boolean {
        var changed = false
        parts.forEach {
            if (it.fit(plan.width, plan.lift) && it.view.visibility != View.GONE) changed = true
        }
        val nativeBottom = reserve.original(header.paddingBottom)
        val anchoredBottom = nativeBottom + plan.lift
        val navHeight = nav.layoutParams.height
        val floatingBottom = maxOf(plan.safeBottom, nativeBottom - navHeight)
        val scrollers = if (nativeBottom >= navHeight && floatingBottom < anchoredBottom) viewport.scrollers(adaptive) else null
        // Move the fixed reserve into the verified scroll ends, keeping the native mini tails.
        // Never restore a full-width fixed band while floating: the page always
        // extends behind the dock. Unrecognized/loading pages simply have no extra
        // scroll clearance until their real scroll container can be identified.
        val bottom = floatingBottom
        val extra = if (scrollers != null) anchoredBottom - floatingBottom + guideOverlap() else 0
        if (viewport.fit(scrollers.orEmpty(), extra)) changed = true
        if (header.setDockBottomPadding(reserve.apply(header.paddingBottom) { bottom })) changed = true
        if (nav.width == plan.width) clipOuterCorners(plan.width)
        return changed
    }

    private fun clipOuterCorners(width: Int) {
        // Legacy mini: the first 20dp belongs to the native shadow, not the
        // visible bar. Use the painted row as the top of the shared silhouette.
        val row = inlineMiniRow()?.takeIf { mini.width == width && stack.top + mini.bottom == nav.top }
        val top = if (row != null) stack.top + mini.top + row.top else nav.top
        val bottom = nav.bottom
        val radius = minOf(nav.dp(24).toFloat(), (bottom - top) / 2f, width / 2f)
        // Draw one continuous rim or none: a native skin may own either row's foreground.
        val rim = navPart.outline.canDrawRim && (row == null || miniPart.outline.canDrawRim)
        for (part in parts) {
            if (part === miniPart && row == null) {
                // The inset mini style already owns its shape and shadows.
                part.outline.restore()
            } else if (part.view.width == width && part.view.visibility == View.VISIBLE) {
                val y = part.view.top + (part.offset?.top ?: 0)
                part.outline.clip(width, top - y, bottom - y, radius,
                    drawRim = rim && (part === navPart || part === miniPart))
            } else {
                part.outline.restore()
            }
        }
    }

    private fun guideOverlap(): Int {
        if (!stack.isShown) return 0
        // The separate full-width guest prompts may sit above even the native mini shadow.
        // Only while visible, reserve the full extent from the first such prompt at list end.
        for (i in 0 until stack.childCount) {
            val child = stack.getChildAt(i)
            if (child !== mini && child.visibility == View.VISIBLE && child.height > 0) {
                return (stack.height - child.top).coerceAtLeast(0)
            }
        }
        return 0
    }

    fun place(x: Float) = parts.forEach { it.place(x) }

    fun restore() {
        parts.forEach { it.restore() }
        viewport.restore()
        header.setDockBottomPadding(reserve.restore(header.paddingBottom))
    }

    companion object {
        fun find(decor: View): NativeDock? {
            val content = decor.findViewById<ViewGroup>(android.R.id.content) ?: return null
            val host = content.group(0) ?: return null
            val drawer = if (host.id == DRAWER) host else host.direct(DRAWER) ?: return null
            if (drawer.javaClass.name != "$HOST_CODE.ui.HackyDrawerLayout") return null
            val panel = drawer.direct(DRAWER_PANEL) ?: return null
            val root = drawer.direct(VIDEO_CONTAINER)?.direct(MAIN_FRAME) as? RelativeLayout ?: return null
            val header = root.direct(HEADER)?.takeIf {
                it.javaClass.name == "$HOST_CODE.ui.topheader.TopHeaderLayout"
            } ?: return null
            val viewport = DockViewport.find(header) ?: return null
            val nav = root.direct(NAV) as? LinearLayout ?: return null
            if (nav.javaClass.name != "$HOST_CODE.theme.ui.NavigationTabLayout") return null
            val stack = root.direct(MINI_STACK) as? LinearLayout ?: return null
            val mini = stack.direct(MINI) as? LinearLayout ?: return null
            if (mini.javaClass.name != "$HOST_CODE.module.minibar.widget.MiniBarContainer") return null
            val overlay = root.direct(PAGE_OVERLAY) ?: return null
            // The native drawer, hint, activity overlay and launch containers may share this window.
            val overlays = buildList {
                add(overlay)
                val parent = drawer.parent as? ViewGroup
                for (id in MAIN_OVERLAYS) parent?.direct(id)?.let(::add)
            }
            return NativeDock(root, nav, header, viewport, stack, mini, panel, root.child(RAIL_BACKGROUND) ?: return null,
                overlays, root.child(NAV_BACKGROUND) ?: return null,
                root.child(NAV_CENTER_BACKGROUND) ?: return null, root.child(DIVIDER) ?: return null)
        }

        private fun ViewGroup.child(id: Int): View? {
            for (i in 0 until childCount) getChildAt(i).let { if (it.id == id) return it }
            return null
        }
    }
}

private class DockPart(val view: View, private val lift: Boolean = false, val offset: View? = null) {
    private val width = DockDimension()
    private val bottom = DockDimension()
    private var ownX = 0f
    val outline = DockOutline(view)

    fun originalWidth() = width.original(view.layoutParams.width)
    fun originalBottom() = bottom.original((view.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
    fun stillOwnsX() = view.translationX == ownX

    fun fit(size: Int, gap: Int): Boolean {
        val params = view.layoutParams as ViewGroup.MarginLayoutParams
        return resize(params, width.apply(params.width) { size }, bottom.apply(params.bottomMargin) { it + if (lift) gap else 0 })
    }

    fun place(x: Float) {
        if (!stillOwnsX()) return
        val next = x - view.left - (offset?.left ?: 0)
        if (ownX == next) return
        ownX = next
        view.translationX = next
    }

    fun restore() {
        outline.restore()
        if (stillOwnsX()) view.translationX = 0f
        ownX = 0f
        val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        resize(params, width.restore(params.width), bottom.restore(params.bottomMargin))
    }

    private fun resize(params: ViewGroup.MarginLayoutParams, size: Int, margin: Int): Boolean {
        if (params.width == size && params.bottomMargin == margin) return false
        params.width = size
        params.bottomMargin = margin
        view.layoutParams = params
        return true
    }
}

/** Restore only our field, never an entire stale LayoutParams (the host changes height, rules and padding). */
internal class DockDimension {
    private var baseline = 0
    private var applied: Int? = null

    fun original(current: Int) = if (current == applied) baseline else current
    inline fun apply(current: Int, value: (Int) -> Int): Int {
        baseline = original(current)
        return value(baseline).also { applied = it }
    }
    fun restore(current: Int): Int = original(current).also { applied = null }
}
