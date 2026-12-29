package com.redstar.redefinencm

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import com.redstar.adaptive.WindowFrame
import kotlin.math.roundToInt

// Only inspect the outer pager's attached pages. Never resize the fragment,
// ViewPager2 page frame, navigation bar or mini player. IDs live in HostIds.

internal class MainPages(
    private val activity: Activity, private val slim: SlimStore? = null, val dock: FloatingDock? = null,
) : ViewTreeObserver.OnGlobalLayoutListener {
    private val decor = activity.window.decorView
    private var list: ViewGroup? = null
    private val pages = mutableMapOf<ViewGroup, WidePage>()
    var resumed = false
        private set
    private var frame: WindowFrame? = null
    private var wide = false

    /** The window owner sends null when the option is disabled or a page leaves its scope. */
    fun windowChanged(frame: WindowFrame?) {
        if (frame == this.frame) return
        this.frame = frame
        dock?.windowChanged(frame)
        if (resumed) onGlobalLayout()
    }

    fun resume() {
        pause()
        resumed = true
        decor.viewTreeObserver.addOnGlobalLayoutListener(this)
        if (decor.isAttachedToWindow) onGlobalLayout()
        dock?.resume()
    }

    fun pause() {
        resumed = false
        pausePageLayouts()
        dock?.pause()
    }

    private fun pausePageLayouts() {
        decor.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
        pages.values.forEach { it.pause() }
    }

    fun close() {
        pause()
        clearPages()
        list = null
        dock?.close()
    }

    private fun clearPages() {
        pages.values.forEach { it.clear() }
        pages.clear()
    }

    override fun onGlobalLayout() {
        if (!resumed) return
        try {
            val rows = list?.takeIf { it.isAttachedToWindow } ?: run {
                clearPages()
                val pager = decor.findViewById<View>(MAIN_PAGER) as? ViewGroup ?: return
                if (pager.javaClass.name != "androidx.viewpager2.widget.ViewPager2") return
                val child = pager.getChildAt(0) as? ViewGroup ?: return
                if (child.id != MAIN_LIST) return
                list = child
                child
            }
            // A full-width unfolded window can still have a narrow page beside the native rail,
            // or a single usable pane when the hinge occludes part of the display.
            val window = frame
            wide = window != null && window.wide && useWideLayout(rows.width, window.height, window.density)
            val mine = wide || slim?.disabledChoices?.value?.any { it in 29..43 && it != 35 || it == 54 } == true
            if (!wide && !mine) {
                if (pages.isNotEmpty()) clearPages()
                return
            }
            val iterator = pages.iterator()
            while (iterator.hasNext()) {
                val (root, page) = iterator.next()
                if ((root.parent as? View)?.parent !== rows || !(if (root.id == MINE_PROXY) mine else wide) ||
                    page is HomeRecommendations && !page.attached) {
                    page.clear()
                    iterator.remove()
                }
            }
            for (i in 0 until rows.childCount) {
                val holder = rows.getChildAt(i) as? FrameLayout ?: continue
                if (holder.childCount != 1) continue
                val root = holder.group(0) ?: continue
                if (if (root.id == MINE_PROXY) !mine else !wide) continue
                val page = pages[root] ?: identify(root)?.also { pages[root] = it } ?: continue
                page.update()
            }
        } catch (e: RuntimeException) {
            android.util.Log.w(TAG, "Browsing layout unavailable: ${e.javaClass.simpleName}")
            pausePageLayouts()
            clearPages()
            list = null
        }
    }

    private fun identify(root: ViewGroup): WidePage? {
        if (root.id == MINE_PROXY) return MineHeader(root, { slim?.off(it) == true }, { wide }, { frame }).also {
            slim?.minePage = java.lang.ref.WeakReference(it)
        }
        return root.discoveryFeed()?.let { feed -> HomeRecommendations(feed) { frame } }
    }
}

internal fun ViewGroup.discoveryFeed(): ViewGroup? {
    if (direct(DISCOVERY_FLOOR) == null) return null
    val container = direct(DISCOVERY_LAYOUT) ?: direct(DISCOVERY_TABS) ?: return null
    return container.findViewById<ViewGroup>(FEED)?.takeIf {
        it.javaClass.name == "$HOST_CODE.dsl.container.view.MixContainerRecyclerView"
    }
}

internal interface WidePage {
    fun update()
    fun pause()
    fun clear()
}

internal fun useWideLayout(width: Int, height: Int, density: Float) =
    height > 0 && (width >= 600 * density || width > height && width >= 520 * density)

/** Local edges of an actual separating feature; do not invent a midpoint for flat displays. */
internal data class PageFold(val before: Int, val after: Int)

internal fun View.verticalFold(frame: WindowFrame?): PageFold? {
    val hinge = frame?.hinge?.takeIf { it.vertical } ?: return null
    val location = IntArray(2)
    getLocationInWindow(location)
    val bounds = hinge.bounds
    if (bounds.top >= location[1] + height || bounds.bottom <= location[1]) return null
    val start = bounds.left - location[0]
    val end = bounds.right - location[0]
    if (start <= 0 || start > end || end >= width) return null
    return PageFold(start - dp(8), end + dp(8))
}

internal fun View.dp(value: Int) = (resources.displayMetrics.density * value).roundToInt()
internal fun ViewGroup.group(index: Int) = getChildAt(index) as? ViewGroup
internal fun ViewGroup.direct(id: Int): ViewGroup? {
    for (i in 0 until childCount) if (getChildAt(i).id == id) return group(i)
    return null
}
