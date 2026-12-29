package com.redstar.redefinencm

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import com.redstar.adaptive.WindowFrame
import kotlin.math.roundToInt

private const val RECYCLER = "androidx.recyclerview.widget.RecyclerView"
private const val GRID = "androidx.recyclerview.widget.GridLayoutManager"
private const val REACT_ROOT = "$HOST_CODE.reactnative.RNHostGestureRootView"
private const val REACT_SCROLL = "com.facebook.react.views.scroll.ReactScrollView"

/** Keep browser surfaces, pagers and their state. Only operate on the original page-size
 * scroll containers, never their recycled items or nested carousels. The window owner has
 * already accounted for physical occlusions and side cutouts at the content frame. */
internal class BrowsePages(activity: Activity) {
    private val decor = activity.window.decorView
    private val main = activity.javaClass.name == MAIN_ACTIVITY
    private val lists = mutableMapOf<ViewGroup, BrowseList>()
    private var react: ReactPage? = null
    private var content: ViewGroup? = null

    fun update(frame: WindowFrame) {
        if (!frame.wide) return restore()
        val root = content?.takeIf { it.isAttachedToWindow } ?: decor
            .findViewById<ViewGroup>(android.R.id.content)?.also { content = it } ?: return restore()
        if (!useWideLayout(root.width, frame.height, frame.density)) return restore()

        // Search start/results, charts and settings share the RN Activity. Give Yoga the
        // real available width via its Android parent, without editing JS children or text.
        val host = if (!main && MUSIC_CONTAINER != 0) root.group(0)?.direct(MUSIC_CONTAINER) else null
        val rn = (host as? LinearLayout)?.takeIf { it.orientation == LinearLayout.VERTICAL && it.childCount <= 10 }
            ?.let { parent ->
                (0 until parent.childCount).firstNotNullOfOrNull { i ->
                    parent.group(i)?.takeIf { it.isShown && it.javaClass.name == REACT_ROOT }
                }
            }
        if (react?.root !== rn) {
            react?.restore()
            react = rn?.let(::ReactPage)
        }
        if (rn != null && host != null) react?.fit(host, frame)

        // Only traverse wide, tall structural branches. Stop at the first scroller in
        // each branch, and never traverse a list's children to look for another list.
        val targets = if (rn != null) listOfNotNull(rn.searchScrollEnd()) else root.browseScrollers(main = main, known = lists.keys)
        lists.entries.removeAll { (view, list) ->
            if (view in targets) return@removeAll false
            list.restore()
            true
        }
        for (view in targets) lists.getOrPut(view) { BrowseList(view) }.fit(frame, main)
    }

    fun restore() {
        lists.values.forEach { it.restore() }
        lists.clear()
        react?.restore()
        react = null
        content = null
    }
}

private fun ViewGroup.searchScrollEnd(): ViewGroup? {
    // Same template recognition as SearchStart, including when history filtering is off.
    // The JS body can be taller than its visible area by the size of its fixed title row.
    var page = this
    repeat(8) {
        if (page.childCount != 1) return searchStartBody(page)?.group(1)
        page = page.group(0) ?: return null
    }
    return null
}

/** Shared with DockViewport for main tabs other than the specialised Mine/Discovery feeds. */
internal fun ViewGroup.browseScrollers(
    forDock: Boolean = false, main: Boolean = forDock, known: Set<ViewGroup> = emptySet(),
): List<ViewGroup> {
    val result = ArrayList<ViewGroup>(2)
    val minWidth = width * 3 / 4
    val minHeight = minOf(height / 3, dp(172))
    var budget = 64
    fun visit(node: ViewGroup, depth: Int) {
        if (budget-- <= 0 || depth > 16 || node.visibility != View.VISIBLE || node.width < minWidth ||
            node.height < minHeight || node.height <= 0 || node.width <= 0) return
        if (main && node.id != 0 && (node.id == MINE_PROXY || node.id == DRAWER_PANEL || node.id == FEED)) return
        val name = node.javaClass.name
        when {
            !forDock && (name == REACT_ROOT || name.startsWith("com.facebook.react.")) -> return
            node is WebView || node is HorizontalScrollView || name.startsWith("androidx.compose.") -> return
            name == "androidx.viewpager2.widget.ViewPager2\$RecyclerViewImpl" -> Unit // only its attached page frames
            node is ListView || node is ScrollView || name == "androidx.core.widget.NestedScrollView" ||
                name == REACT_SCROLL || node.isRecycler() -> {
                // Adding grid columns can make the entire adapter fit in one viewport.
                // Don't remove and reapply those columns forever as scrolling disappears.
                if (!node.canScrollHorizontally(1) && !node.canScrollHorizontally(-1) &&
                    (node in known || node is ListView || node is ScrollView ||
                        node.canScrollVertically(1) || node.canScrollVertically(-1) ||
                        node.isRecycler() && node.verticalRecycler())) result += node
                return
            }
        }
        // Never descend into an unknown repeated item collection or transient media overlay.
        if (node.childCount > 20) return
        for (i in 0 until node.childCount) {
            if (budget <= 0) break
            node.group(i)?.let { visit(it, depth + 1) }
        }
    }
    visit(this, 0)
    return result
}

private fun View.isRecycler(): Boolean {
    var type: Class<*>? = javaClass
    while (type != null && type != ViewGroup::class.java) {
        if (type.name == RECYCLER) return true
        type = type.superclass
    }
    return false
}

private fun View.verticalRecycler() = slimSignature {
    val manager = javaClass.getMethod("getLayoutManager").invoke(this) ?: return@slimSignature false
    manager.javaClass.getMethod("canScrollVertically").invoke(manager) == true
} == true

/** Physical padding measured from each edge, not an addition to the last layout. */
internal fun browseGutter(width: Int, density: Float, contentLimitDp: Int): Int {
    val dpWidth = width / density
    val edge = when {
        dpWidth >= 840f -> 32
        dpWidth >= 600f -> 24
        dpWidth >= 520f -> 16
        else -> 0
    }
    return maxOf(edge * density, (width - contentLimitDp * density) / 2).roundToInt()
}

internal fun coveredTail(viewBottom: Int, height: Int, bottom: Int, imeBottom: Int): Int =
    (viewBottom - (height - maxOf(bottom, imeBottom))).coerceAtLeast(0)

private class ReactPage(val root: ViewGroup) {
    private val left = DockDimension()
    private val right = DockDimension()
    private var rejectedWidth = 0
    private var pendingWidth = 0
    private val verify = Runnable {
        val expected = pendingWidth
        pendingWidth = 0
        val parent = root.parent as? LinearLayout ?: return@Runnable
        if (!root.isAttachedToWindow || parent.width - parent.paddingLeft - parent.paddingRight != expected) return@Runnable
        val child = root.group(0) ?: return@Runnable
        if (root.width < expected && child.width > root.width + root.dp(2)) {
            rejectedWidth = expected
            // This callback runs outside the owning WindowSession's layout guard.
            try { restore() } catch (_: RuntimeException) { /* Host has already replaced the page. */ }
        }
    }

    fun fit(parent: ViewGroup, frame: WindowFrame) {
        val lp = root.layoutParams as? LinearLayout.LayoutParams ?: return restore()
        if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT || lp.isMarginRelative ||
            root.height < parent.height / 2 || root.translationX != 0f) return restore()
        val width = parent.width - parent.paddingLeft - parent.paddingRight
        if (width == rejectedWidth) return restore()
        rejectedWidth = 0
        val gutter = browseGutter(width, frame.density, 960)
        val resized = resize(lp, left.apply(lp.leftMargin) { maxOf(it, gutter) }, right.apply(lp.rightMargin) { maxOf(it, gutter) })
        // Yoga reports the new layout asynchronously. If JS instead retained the display
        // width, protect the trailing search/action button and stop retrying at this size.
        val child = root.group(0)
        if (pendingWidth != width && (resized || child != null && child.width > root.width + root.dp(2))) {
            root.removeCallbacks(verify)
            pendingWidth = width
            root.postOnAnimationDelayed(verify, 120L)
        }
    }

    fun restore() {
        root.removeCallbacks(verify)
        pendingWidth = 0
        val lp = root.layoutParams as? LinearLayout.LayoutParams ?: return
        resize(lp, left.restore(lp.leftMargin), right.restore(lp.rightMargin))
    }

    private fun resize(lp: LinearLayout.LayoutParams, start: Int, end: Int): Boolean {
        if (lp.leftMargin == start && lp.rightMargin == end) return false
        lp.leftMargin = start
        lp.rightMargin = end
        root.layoutParams = lp
        return true
    }
}

private class BrowseList(private val view: ViewGroup) {
    private val left = DockDimension()
    private val right = DockDimension()
    private val bottom = DockDimension()
    private val location = IntArray(2)
    private val grid = if (view.isRecycler()) NativeGrid.bind(view) else null

    fun fit(frame: WindowFrame, main: Boolean) {
        // React child positions are owned by Yoga. Its root already supplies the gutters.
        val gutter = if (view.javaClass.name == REACT_SCROLL) 0
            else browseGutter(view.width, frame.density, if (grid != null) 1440 else 760)
        // MainActivity's DockViewport owns bottom padding. Composing two writers on
        // that edge would apply the same navigation inset twice on every layout.
        val tail = if (main) view.paddingBottom
        else if (view.layoutParams.height == ViewGroup.LayoutParams.WRAP_CONTENT) {
            // Extra bottom padding must not increase the reported height of an unconstrained
            // child on every pass and feed back into the amount of overlap we just measured.
            bottom.restore(view.paddingBottom)
        } else {
            view.getLocationInWindow(location)
            val overlap = coveredTail(location[1] + view.height, frame.height, frame.bottom,
                if (frame.ime) frame.imeBottom else 0)
            val maxOverlap = (view.height - view.paddingTop - view.dp(48)).coerceAtLeast(0)
            bottom.apply(view.paddingBottom) { maxOf(it, overlap.coerceAtMost(maxOverlap)) }
        }
        val start = left.apply(view.paddingLeft) { maxOf(it, gutter) }
        val end = right.apply(view.paddingRight) { maxOf(it, gutter) }
        setPadding(start, end, tail)
        grid?.fit(view.width - start - end, frame.density, view.resources.configuration.fontScale)
    }

    fun restore() {
        setPadding(left.restore(view.paddingLeft), right.restore(view.paddingRight), bottom.restore(view.paddingBottom))
        grid?.restore()
    }

    private fun setPadding(l: Int, r: Int, b: Int) {
        if (view.paddingLeft == l && view.paddingRight == r && view.paddingBottom == b) return
        if (!view.isPaddingRelative) view.setPadding(l, view.paddingTop, r, b)
        else if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) view.setPaddingRelative(r, view.paddingTop, l, b)
        else view.setPaddingRelative(l, view.paddingTop, r, b)
    }
}

internal fun browseSpanCount(original: Int, available: Int, density: Float, fontScale: Float): Int {
    if (original !in 2..6 || available <= 0 || density <= 0f) return original
    val minTile = 156f * density * fontScale.coerceIn(1f, 1.5f)
    return (available / minTile).toInt().coerceIn(original, 8)
}

/** AndroidX is loaded by the client, not the module. Only grow plain vertical default-span
 * grids; custom header/footer spans, mixed lists, reverse layouts and pagers stay native. */
private class NativeGrid private constructor(private val view: ViewGroup, private val manager: Any) {
    private val layout = view.javaClass.getMethod("getLayoutManager")
    private val computing = view.javaClass.getMethod("isComputingLayout")
    private val scrolling = view.javaClass.getMethod("getScrollState")
    private val lookup = manager.javaClass.getMethod("getSpanSizeLookup")
    private val read = manager.javaClass.getMethod("getSpanCount")
    private val write = manager.javaClass.getMethod("setSpanCount", Integer.TYPE)
    private val first = manager.javaClass.getMethod("findFirstVisibleItemPosition")
    private val child = manager.javaClass.getMethod("findViewByPosition", Integer.TYPE)
    private val top = manager.javaClass.getMethod("getDecoratedTop", View::class.java)
    private val align = manager.javaClass.getMethod("scrollToPositionWithOffset", Integer.TYPE, Integer.TYPE)
    private val columns = DockDimension()

    fun fit(width: Int, density: Float, fontScale: Float) = change { browseSpanCount(it, width, density, fontScale) }
    fun restore() = change(null)

    private fun change(target: ((Int) -> Int)?) {
        slimSignature<Unit> {
            if (layout.invoke(view) !== manager || computing.invoke(view) != false) return@slimSignature
            val count = read.invoke(manager) as? Int ?: return@slimSignature
            val next = if (target == null || lookup.invoke(manager)?.javaClass?.name != "$GRID\$DefaultSpanSizeLookup") {
                columns.restore(count)
            } else {
                if (scrolling.invoke(view) != 0) return@slimSignature
                columns.apply(count) { original ->
                    val proposed = target(original)
                    // Some grids calculate fixed cover sizes in the adapter rather than
                    // measuring to the manager's cell. Never crop a hard-sized child.
                    val cell = (view.width - view.paddingLeft - view.paddingRight) / proposed.coerceAtLeast(1)
                    if (proposed > original && (0 until minOf(view.childCount, 12)).any {
                            view.getChildAt(it).layoutParams.width > cell
                        }) original else proposed
                }
            }
            if (next == count) return@slimSignature
            // A span change can otherwise jump to the start of the next group. Anchor the
            // same item at its decorated offset, without replacing or resetting the adapter.
            val index = first.invoke(manager) as Int
            val row = if (index >= 0) child.invoke(manager, index) as? View else null
            val offset = row?.let {
                (top.invoke(manager, it) as Int) - ((it.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0) - view.paddingTop
            }
            write.invoke(manager, next)
            if (offset != null) align.invoke(manager, index, offset)
        }
    }

    companion object {
        fun bind(view: ViewGroup): NativeGrid? = slimSignature {
            val manager = view.javaClass.getMethod("getLayoutManager").invoke(view) ?: return@slimSignature null
            val type = manager.javaClass
            if (type.name != GRID || type.getMethod("getOrientation").invoke(manager) != 1 ||
                type.getMethod("getReverseLayout").invoke(manager) != false) return@slimSignature null
            NativeGrid(view, manager)
        }
    }
}
