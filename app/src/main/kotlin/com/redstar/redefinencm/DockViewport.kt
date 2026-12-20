package com.redstar.redefinencm

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.abs

private const val PAGER = "androidx.viewpager2.widget.ViewPager2"
private const val PAGER_ROWS = "$PAGER\$RecyclerViewImpl"
private const val RN_PAGER = "com.reactnativepagerview.NestedScrollableHost"
private const val RN_GROUP = "com.facebook.react.views.view.ReactViewGroup"
private const val RN_SCROLL = "com.facebook.react.views.scroll.ReactScrollView"
private const val RN_LIST = "com.shopify.reactnative.flash_list.AutoLayoutView"

/** Expand the native pager only when its attached pages have a verified scroll end. */
internal class DockViewport private constructor(private val pager: ViewGroup, private val rows: ViewGroup) {
    private val reserves = mutableMapOf<ViewGroup, ScrollReserve>()
    private val feeds = WeakHashMap<ViewGroup, WeakReference<ViewGroup>>()
    private var doubleFlow: Method? = null
    private var targetScroll: Method? = null
    private var mineRoot: WeakReference<ViewGroup>? = null

    fun attachedTo(header: ViewGroup) = pager.parent === header && rows.parent === pager

    fun scrollers(): List<ViewGroup>? {
        if (rows.parent !== pager) return null
        val result = ArrayList<ViewGroup>(rows.childCount)
        val pages = rows.attachedPages() ?: return null
        for (page in pages) {
            if (page.id == MINE_PROXY) {
                val scroll = mineRoot?.get()?.takeIf { it.isUnder(page) } ?: page.mineRootScroll()
                    ?.also { mineRoot = WeakReference(it) } ?: return null
                val stack = scroll.group(0) ?: return null
                val body = stack.group(stack.childCount - 1) ?: return null
                result += mineDockLists(body) ?: return null
            } else {
                val feed = feeds[page]?.get()?.takeIf { it.isUnder(page) } ?: page.discoveryFeed()
                    ?.also { feeds[page] = WeakReference(it) } ?: return null
                // Double-flow delegates its tail to a nested RN list, not this holder.
                val check = doubleFlow?.takeIf { it.declaringClass.isInstance(feed) } ?: try {
                    feed.javaClass.getMethod("getHasDoubleFlow").takeIf { it.returnType == Boolean::class.javaPrimitiveType }
                        ?.also { doubleFlow = it } ?: return null
                } catch (_: ReflectiveOperationException) { return null }
                val nested = try { check.invoke(feed) } catch (_: ReflectiveOperationException) { return null }
                val scroll = if (nested == true) {
                    // Double-flow feeds scroll in a ReactScrollView owned by the
                    // current card. The outer holder deliberately has no footer.
                    val getter = targetScroll?.takeIf { it.declaringClass.isInstance(feed) } ?: try {
                        feed.javaClass.getMethod("getTargetRV").also { targetScroll = it }
                    } catch (_: ReflectiveOperationException) { return null }
                    try { getter.invoke(feed) as? ViewGroup } catch (_: ReflectiveOperationException) { return null }
                        ?: return null
                } else if (nested == false) feed else return null
                if (!scroll.isShown) return null
                result += scroll
            }
        }
        return result
    }

    fun fit(scrollers: List<ViewGroup>, extra: Int): Boolean {
        var changed = false
        val old = reserves.iterator()
        while (old.hasNext()) {
            val (view, reserve) = old.next()
            if (view in scrollers) continue
            if (reserve.restore(view)) changed = true
            old.remove()
        }
        for (view in scrollers) if (reserves.getOrPut(view) { ScrollReserve(view.clipToPadding) }.fit(view, extra)) changed = true
        return changed
    }

    fun restore() {
        reserves.forEach { (view, reserve) -> reserve.restore(view) }
        reserves.clear()
    }

    companion object {
        fun find(header: ViewGroup): DockViewport? {
            val pager = header.direct(MAIN_PAGER) ?: return null
            val rows = pager.pagerRows()?.takeIf { it.id == MAIN_LIST } ?: return null
            return DockViewport(pager, rows)
        }
    }
}

// The outer RN scroll collapses the profile; only the terminal Shopify list should
// gain scroll range. Both levels of nested pagers keep their native bounds and IDs.
private fun mineDockLists(body: ViewGroup): List<ViewGroup>? {
    val rows = body.group(0)?.rnRows() ?: return null
    val result = ArrayList<ViewGroup>()
    for (category in rows.attachedPages() ?: return null) {
        val tabs = category.findRnPager(7)?.rnRows() ?: return null
        for (page in tabs.attachedPages() ?: return null) {
            val scroll = page.terminalRnScroll() ?: return null
            result += scroll
        }
    }
    return result
}

internal fun ViewGroup.findRnPager(depth: Int): ViewGroup? {
    if (javaClass.name == RN_PAGER) return this
    if (depth == 0 || childCount > 8 || javaClass.name != RN_GROUP) return null
    for (i in 0 until childCount) {
        val child = group(i) ?: continue
        // Only the main column leads to the tabs; don't enter hint/card subtrees.
        // RN often lays this column out 2 px narrower for a scrollbar (2364 -> 2362),
        // so a pixel-perfect width check would reject the real device.
        val tolerance = maxOf(4, (width * 0.01f).toInt())
        if (child.visibility != View.VISIBLE || abs(child.width - width) > tolerance ||
            child.height < height / 2) continue
        child.findRnPager(depth - 1)?.let { return it }
    }
    return null
}

private fun ViewGroup.terminalRnScroll(): ViewGroup? {
    var current = this
    repeat(6) {
        if (current.javaClass.name == RN_SCROLL) {
            if (current.childCount != 1 || !current.isShown) return null
            val content = current.group(0) ?: return null
            if (content.javaClass.name == RN_GROUP && (0 until content.childCount).any {
                    content.getChildAt(it).javaClass.name == RN_LIST
                }) return current
            return null
        }
        if (current.javaClass.name != RN_GROUP || current.childCount != 1) return null
        current = current.group(0) ?: return null
    }
    return null
}

private fun ViewGroup.rnRows() = if (javaClass.name == RN_PAGER) group(0)?.pagerRows() else null

private fun ViewGroup.pagerRows() = if (javaClass.name == PAGER) group(0)?.takeIf { it.javaClass.name == PAGER_ROWS } else null

private fun ViewGroup.attachedPages(): List<ViewGroup>? {
    val pages = ArrayList<ViewGroup>(childCount)
    for (i in 0 until childCount) {
        val child = getChildAt(i)
        if (child.visibility != View.VISIBLE || child.width == 0 || child.height == 0) continue
        val frame = child as? FrameLayout ?: return null
        if (frame.childCount != 1) return null
        pages += frame.group(0) ?: return null
    }
    return pages.takeUnless { it.isEmpty() }
}

private fun View.isUnder(ancestor: ViewGroup): Boolean {
    var current = parent
    while (current is View) {
        if (current === ancestor) return true
        current = current.parent
    }
    return false
}

private class ScrollReserve(private val clip: Boolean) {
    private val bottom = DockDimension()

    fun fit(view: ViewGroup, extra: Int): Boolean {
        val wasClipped = view.clipToPadding
        if (wasClipped) view.clipToPadding = false
        return view.setDockBottomPadding(bottom.apply(view.paddingBottom) { it + extra }) || wasClipped
    }

    fun restore(view: ViewGroup): Boolean {
        val changedClip = !view.clipToPadding && clip
        if (changedClip) view.clipToPadding = true
        return view.setDockBottomPadding(bottom.restore(view.paddingBottom)) || changedClip
    }
}

internal fun View.setDockBottomPadding(bottom: Int): Boolean {
    if (paddingBottom == bottom) return false
    if (isPaddingRelative) setPaddingRelative(paddingStart, paddingTop, paddingEnd, bottom)
    else setPadding(paddingLeft, paddingTop, paddingRight, bottom)
    return true
}
