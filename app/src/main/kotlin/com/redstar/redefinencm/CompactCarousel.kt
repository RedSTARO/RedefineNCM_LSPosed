@file:Suppress("DEPRECATION") // GXView uses AbsoluteLayout.LayoutParams.

package com.redstar.redefinencm

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.AbsoluteLayout
import android.widget.TextView
import java.lang.reflect.Proxy
import kotlin.math.roundToInt

internal fun compactCoverSize(width: Int, height: Int, density: Float, cover: Int, other: Int): Int? {
    fun dp(value: Int) = (density * value).roundToInt()
    if (width < dp(520) || height <= 0 || density <= 0 || other <= 0) return null
    // The template uses 16dp each side and 10dp between items. Keep its original
    // caption, header and end spacing; only the square artwork pays for the reduction.
    val columns = ((width - dp(22)) / dp(146).coerceAtLeast(1)).coerceIn(3, 5)
    val side = (width - 2 * dp(16) - (columns - 1) * dp(10)) / columns
    val target = minOf(side, dp(180), height - other - dp(8))
    return target.takeIf { it >= dp(116) && cover >= maxOf(dp(200), it + dp(32)) }
}

/** Keep the first card's title above an overlapping mini player, including after a side swap.
 * On short windows use the lower part of the artwork for the original caption instead of
 * shrinking its text/buttons. The next row remains reachable through the host's scroll. */
internal fun cardHeight(side: Int, caption: Int, available: Int, density: Float): Int {
    val regular = side + caption
    val limit = available - (8 * density).roundToInt()
    if (limit >= regular || limit < caption + (64 * density).roundToInt()) return regular
    return limit
}

/** All changes are to the holder's real layout parameters, including its hit box. GX does
 * not expose a reversible template-width API. Never change the shared template/cache, swap
 * the adapter, rebind song data or shrink the text with a scale on the whole item. */
internal class CompactCarousel private constructor(
    private val feed: ViewGroup,
    private val row: ViewGroup,
    private val list: ViewGroup,
    private val cover: Int,
    private val target: Int,
    private val labelHeight: Int,
    private val cardHeight: Int,
    private val clearance: Int,
) {
    private val width = feed.width
    private val height = feed.height
    private val geometry = CarouselLayout()
    private val holders = mutableMapOf<ViewGroup, CarouselLayout>()
    private var unlisten: (() -> Unit)? = null
    private var unsupported = false
    private var installed = false
    private var restored = false
    private val fallback = Runnable { restore() }

    companion object {
        fun bind(feed: ViewGroup, row: ViewGroup, list: ViewGroup, clearance: Int): CompactCarousel? {
            if (row.width != feed.width || list.width < row.width || list.childCount !in 2..12 ||
                list.layoutDirection != View.LAYOUT_DIRECTION_LTR || list.left != 0 || list.top < 0 ||
                list.bottom > row.height || list.javaClass.name != "com.alibaba.gaiax.render.view.container.GXScrollView") return null
            val first = list.group(0) ?: return null
            val next = list.group(1) ?: return null
            if (next.left <= first.left || first.top != 0 || first.height != list.height || next.top != 0) return null
            val cover = first.width
            val labelHeight = first.height - cover
            if (labelHeight !in feed.dp(32)..feed.dp(90)) return null
            val target = compactCoverSize(feed.width, feed.height, feed.resources.displayMetrics.density,
                cover, row.height - cover) ?: return null
            val height = cardHeight(target, labelHeight, feed.height - clearance - list.top,
                feed.resources.displayMetrics.density)
            val strip = CompactCarousel(feed, row, list, cover, target, labelHeight, height, clearance)
            return try {
                if (strip.prepare()) strip else null.also { strip.restore() }
            } catch (_: RuntimeException) { strip.restore(); null }
        }
    }

    private fun prepare(): Boolean {
        val root = row.group(0) ?: return false
        val block = root.group(0) ?: return false
        if (list.parent !== block || block.childCount != 3 || block.getChildAt(1) !== list ||
            root.javaClass.simpleName != "GXView" || block.javaClass.simpleName != "GXView" ||
            root.top != 0 || block.top != 0 || root.height != row.height || block.height != row.height) return false
        val header = block.getChildAt(0)
        val footer = block.getChildAt(2)
        if (header.bottom != list.top || footer.top != list.bottom || footer.bottom != row.height ||
            header.javaClass.simpleName != "GXView" || footer.javaClass.simpleName != "GXView") return false
        for (index in 0 until list.childCount) if (!attach(list.group(index) ?: return false)) return false
        if (!observeChildren()) return false
        val reduction = cover + labelHeight - cardHeight
        // Preserve the verified header and footer height, moving only the latter upwards.
        geometry.resize(header, width, header.height)
        geometry.resize(footer, width, footer.height)
        if (!geometry.move(footer, y = footer.top - reduction)) return false
        geometry.resize(list, width, cardHeight)
        geometry.resize(block, width, block.height - reduction)
        geometry.resize(root, width, root.height - reduction)
        geometry.resize(row, row.layoutParams.width, row.height - reduction)
        // One layout pass for all already-visible children. Later holders are adjusted
        // between RecyclerView's attach and measure steps without calling requestLayout.
        installed = true
        android.util.Log.d(TAG, "Carousel $cover -> ${target}x$cardHeight, ${holders.size} items")
        feed.requestLayout()
        return true
    }

    fun update(reserved: Int): Boolean {
        if (width != feed.width || height != feed.height || clearance != reserved ||
            list.parent !== row.group(0)?.group(0)) return false
        if (unsupported) return true // leave this template native until the holder is recycled
        if (!geometry.owned() || holders.values.any { !it.owned() }) disable()
        return true
    }

    private fun attach(item: ViewGroup): Boolean {
        if (item in holders) return true
        val root = item.group(0) ?: return false
        val button = root.group(0) ?: return false
        if (item.javaClass.simpleName != "GXItemContainer" || item.childCount != 1 || root.childCount != 1 ||
            button.childCount !in 2..6 || !button.isClickable || button.javaClass.simpleName != "GXView") return false
        // Music, daily and FM cards coexist in one adapter. Some have a full-card backdrop,
        // others have separate artwork/gradient layers. Identify the caption by its baseline.
        val bar = (0 until button.childCount).mapNotNull { button.group(it) }.singleOrNull {
            val p = it.layoutParams as? AbsoluteLayout.LayoutParams
            p != null && p.y == cover && p.height == labelHeight && it.javaClass.simpleName == "GXView"
        } ?: return false
        val caption = if (bar.getChildAt(0) is TextView) bar else (0 until bar.childCount)
            .mapNotNull { bar.group(it) }.singleOrNull { it.getChildAt(0) is TextView } ?: return false
        val changes = CarouselLayout()
        holders[item] = changes
        val h = cardHeight
        for (i in 0 until button.childCount) {
            val layer = button.getChildAt(i)
            if (layer === bar || layer.visibility == View.GONE) continue
            val p = layer.layoutParams as? AbsoluteLayout.LayoutParams ?: return false
            if (p.x != 0 || p.y != 0 || p.width != cover || layer.isClickable) return false
            when (p.height) {
                cover -> if (!changes.scaleArtwork(layer, target.toFloat() / cover)) return false
                cover + labelHeight -> changes.resize(layer, target, h)
                else -> return false
            }
        }
        changes.resize(item, target, h)
        changes.resize(root, target, h)
        changes.resize(button, target, h)
        val start = minOf((caption.layoutParams as? AbsoluteLayout.LayoutParams)?.x ?: return false, bar.dp(12))
        var end = target - bar.dp(8)
        if (!changes.move(bar, y = h - labelHeight)) return false
        if (h < target + labelHeight) changes.captionBackdrop(bar)
        if (bar !== caption) {
            changes.resize(bar, target, labelHeight)
            for (index in 0 until bar.childCount) {
                val part = bar.getChildAt(index)
                if (part === caption || part.visibility == View.GONE) continue
                val params = part.layoutParams as? AbsoluteLayout.LayoutParams ?: return false
                if (params.x == 0 && params.width == cover) changes.resize(part, target, params.height)
                else {
                    // The optional trailing action keeps its own size and touch listener.
                    val x = params.x - (cover - target)
                    if (x <= start || !changes.move(part, x = x)) return false
                    end = minOf(end, x - bar.dp(6))
                }
            }
        }
        val available = end - start
        if (available < bar.dp(60) || !changes.move(caption, x = start) || caption.childCount !in 1..3) return false
        changes.resize(caption, available, caption.layoutParams.height)
        for (i in 0 until caption.childCount) {
            val text = caption.getChildAt(i) as? TextView ?: return false
            val params = text.layoutParams as? AbsoluteLayout.LayoutParams ?: return false
            if (params.x >= available) return false
            if (params.width > available - params.x) changes.resize(text, available - params.x, params.height)
        }
        return true
    }

    /** The host and module use different AndroidX classloaders. Register with the host's
     * public RecyclerView observer, not a global ViewGroup hook or per-frame tree scan. */
    private fun observeChildren() = slimSignature {
        val type = list.javaClass.classLoader!!.loadClass("androidx.recyclerview.widget.RecyclerView\$OnChildAttachStateChangeListener")
        val remove = list.javaClass.getMethod("removeOnChildAttachStateChangeListener", type)
        val listener = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "CompactCarousel"
                else -> {
                    val item = args?.firstOrNull() as? ViewGroup
                    if (item != null && !unsupported && !restored) try {
                        when (method.name) {
                            "onChildViewAttachedToWindow" -> if (!attach(item)) {
                                if (android.util.Log.isLoggable(TAG, android.util.Log.DEBUG)) {
                                    android.util.Log.d(TAG, "Unmatched recommendation card ${item.javaClass.simpleName}")
                                }
                                disable()
                            }
                            "onChildViewDetachedFromWindow" -> holders.remove(item)?.restore()
                        }
                    } catch (_: RuntimeException) { disable() }
                    null
                }
            }
        }
        list.javaClass.getMethod("addOnChildAttachStateChangeListener", type).invoke(list, listener)
        unlisten = { slimSignature { remove.invoke(list, listener) } }
        true
    } == true

    private fun disable() {
        if (unsupported) return
        android.util.Log.d(TAG, "Carousel disabled, geometry=${geometry.owned()}, holders=${holders.size}")
        unsupported = true
        list.post(fallback) // do not mutate the listener collection during attach/detach dispatch
    }

    fun restore() {
        if (restored) return
        restored = true
        list.removeCallbacks(fallback)
        unlisten?.invoke()
        unlisten = null
        holders.values.forEach { it.restore() }
        holders.clear()
        geometry.restore()
        if (installed && row.isAttachedToWindow) feed.requestLayout()
    }
}

/** Assign only dimensions owned by this template, never a whole stale LayoutParams object. */
private class CarouselLayout {
    private val undo = mutableListOf<() -> Unit>()
    private val checks = mutableListOf<() -> Boolean>()

    fun captionBackdrop(bar: View) {
        if (bar.background != null) return
        val shade = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x99000000.toInt(), 0xDC000000.toInt()))
        bar.background = shade
        undo += { if (bar.background === shade) bar.background = null }
    }

    fun resize(view: View, width: Int, height: Int) {
        val params = view.layoutParams
        val w = params.width
        val h = params.height
        if (w == width && h == height) return
        checks += { view.layoutParams === params && params.width == width && params.height == height }
        undo += {
            if (params.width == width) params.width = w
            if (params.height == height) params.height = h
            view.forceLayout()
        }
        params.width = width
        params.height = height
        view.forceLayout()
    }

    fun move(view: View, x: Int? = null, y: Int? = null): Boolean {
        val params = view.layoutParams as? AbsoluteLayout.LayoutParams ?: return false
        val oldX = params.x
        val oldY = params.y
        if (x != null) params.x = x
        if (y != null) params.y = y
        checks += { view.layoutParams === params && (x == null || params.x == x) && (y == null || params.y == y) }
        undo += {
            if (params.x == x) params.x = oldX
            if (params.y == y) params.y = oldY
            view.forceLayout()
        }
        view.forceLayout()
        return true
    }

    fun scaleArtwork(view: View, scale: Float): Boolean {
        if (view.scaleX != 1f || view.scaleY != 1f) return false
        val explicit = view.isPivotSet
        val px = view.pivotX
        val py = view.pivotY
        view.pivotX = 0f
        view.pivotY = 0f
        view.scaleX = scale
        view.scaleY = scale
        undo += {
            if (view.scaleX == scale) view.scaleX = 1f
            if (view.scaleY == scale) view.scaleY = 1f
            if (view.pivotX == 0f && view.pivotY == 0f) {
                if (explicit) { view.pivotX = px; view.pivotY = py } else view.resetPivot()
            }
        }
        return true
    }

    fun owned() = checks.all { it() }

    fun restore() {
        for (index in undo.indices.reversed()) undo[index]()
        undo.clear()
        checks.clear()
    }
}
