package com.redstar.redefinencm

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.view.ViewTreeObserver
import com.redstar.adaptive.WindowFrame

/** Pair only the adjacent quick-card carousel and three-song carousel. The host RecyclerView
 * still owns both holders, their scroll position, item count, recycling and touch dispatch. */
internal class HomeRecommendations(private val feed: ViewGroup, private val window: () -> WindowFrame? = { null }) : WidePage,
    ViewTreeObserver.OnScrollChangedListener, View.OnAttachStateChangeListener {
    private var pair: RecommendationPair? = null
    private val compact = mutableMapOf<ViewGroup, CompactCarousel>()
    private var listening = false
    private var firstVisible: View? = null
    private var lastVisible: View? = null
    private var mini: View? = null
    private val location = IntArray(2)
    private var checkedRoot: View? = null
    private fun dockOverlap(): Int {
        val window = window() ?: return 0
        if (window.height >= 520 * window.density || MINI == 0) return 0
        val root = feed.rootView
        if (root !== checkedRoot || mini?.isAttachedToWindow == false) {
            checkedRoot = root
            mini = root.findViewById(MINI)
        }
        val bar = mini?.takeIf { it.isShown && it.height > 0 } ?: return 0
        bar.getLocationInWindow(location)
        // Use fixed window boundaries, not the current scroll position or pull-to-refresh offset.
        return (window.height - location[1]).coerceIn(0, feed.dp(148))
    }
    val attached get() = feed.isAttachedToWindow

    override fun update() {
        if (!listening) {
            feed.viewTreeObserver.addOnScrollChangedListener(this)
            listening = true
        }
        firstVisible = feed.getChildAt(0)
        lastVisible = feed.getChildAt(feed.childCount - 1)
        val clearance = dockOverlap()
        for (i in 0 until feed.childCount) {
            val row = feed.group(i) ?: continue
            val current = compact[row]
            if (current != null) {
                if (!current.update(clearance)) releaseCompact(row)
                continue
            }
            val carousel = row.carousel() ?: continue
            val strip = CompactCarousel.bind(feed, row, carousel, clearance) ?: continue
            compact[row] = strip
            row.addOnAttachStateChangeListener(this)
        }
        val fold = feed.verticalFold(window())
        val current = pair
        if (current != null) {
            if (current.matches(feed, fold)) {
                current.fitCarousels()
                return
            }
            release()
        }
        for (i in 0 until feed.childCount - 1) {
            val cards = feed.group(i) ?: continue
            val songs = feed.group(i + 1) ?: continue
            if (cards in compact || songs in compact) continue
            val carousel = cards.carousel() ?: continue
            if (carousel.top != 0 || carousel.height !in feed.dp(120)..feed.dp(230)) continue
            val tile = carousel.group(0) ?: continue
            if (tile.width !in feed.dp(96)..feed.dp(180) || tile.height < tile.width) continue
            val tracks = songs.carousel() ?: continue
            if (tracks.top !in feed.dp(28)..feed.dp(64)) continue
            val column = tracks.group(0) ?: continue
            val list = column.group(0)?.group(0) ?: continue
            if (list.javaClass.simpleName != "GXScrollView" || list.childCount != 3 ||
                list.getChildAt(1).top <= list.getChildAt(0).top) continue
            val layout = RecommendationPair.create(feed, cards, songs, carousel, tracks, column.width, fold) ?: continue
            pair = layout
            cards.addOnAttachStateChangeListener(this)
            songs.addOnAttachStateChangeListener(this)
            layout.apply()
            return
        }
    }

    private fun ViewGroup.carousel(): ViewGroup? {
        if (javaClass.simpleName != "DSLWrapperViewV2") return null
        val block = group(0)?.group(0) ?: return null
        for (i in 0 until block.childCount) {
            val child = block.group(i) ?: continue
            if (child.javaClass.simpleName == "GXScrollView") return child
        }
        return null
    }

    // Rows can re-enter the viewport during scroll without a window layout. On an
    // ordinary scroll, both holders are already known and there is no work to do.
    override fun onScrollChanged() {
        if (listening && (firstVisible !== feed.getChildAt(0) || lastVisible !== feed.getChildAt(feed.childCount - 1))) update()
    }

    override fun onViewAttachedToWindow(v: View) = Unit
    override fun onViewDetachedFromWindow(v: View) {
        if (v is ViewGroup && v in compact) releaseCompact(v) else release()
    }

    private fun releaseCompact(row: ViewGroup) {
        val strip = compact.remove(row) ?: return
        row.removeOnAttachStateChangeListener(this)
        strip.restore()
    }

    private fun release() {
        val old = pair ?: return
        pair = null
        firstVisible = null
        old.cards.removeOnAttachStateChangeListener(this)
        old.songs.removeOnAttachStateChangeListener(this)
        old.restore()
    }

    override fun pause() {
        if (listening) feed.viewTreeObserver.takeIf { it.isAlive }?.removeOnScrollChangedListener(this)
        listening = false
    }

    override fun clear() {
        pause()
        release()
        compact.keys.toList().forEach(::releaseCompact)
        firstVisible = null
        lastVisible = null
    }
}

internal fun recommendationColumns(
    width: Int, column: Int, minCards: Int, margin: Int, fold: PageFold?,
): PageFold? {
    // A full song column must be reachable without putting its first track under a hinge.
    if (fold != null) return fold.takeIf { it.before >= minCards && width - it.after >= column }
    val right = minOf(width - minCards, maxOf(width / 2, column + margin))
    if (right < column) return null
    return PageFold(width - right, width - right)
}

private data class HeadingFit(val header: View, val width: Int, val lift: Int)

/** The greeting is a separate holder above the cards, but the song title is part of the
 * three-track holder. Align the actual labels, not the differently padded holder tops. */
private fun ViewGroup.headingFit(songs: View, tracks: View, columnStart: Int): HeadingFit? {
    if (javaClass.simpleName != "DSLWrapperViewV2" || height !in dp(32)..dp(100) || visibility != View.VISIBLE) return null
    val band = group(0)?.group(0)?.group(0) ?: return null
    val greeting = band.getChildAt(band.childCount - 1) ?: return null
    if (greeting.javaClass.simpleName != "RecommendGreetTextView" || greeting.visibility != View.VISIBLE ||
        greeting.height <= 0) return null

    val block = (songs as? ViewGroup)?.group(0)?.group(0) ?: return null
    val header = block.group(0) ?: return null
    if (tracks.parent !== block || header.top != 0 || header.bottom != tracks.top || header.left != 0 ||
        header.visibility != View.VISIBLE || band.visibility != View.VISIBLE || header.childCount !in 1..6) return null
    // 9.6.50 leaves zero-sized image slots either side of the label. Only a single
    // visible title plus an empty action container is safe to narrow.
    var title: View? = null
    for (i in 0 until header.childCount) {
        val child = header.getChildAt(i)
        if (child.visibility != View.VISIBLE || child.width <= 0 || child.height <= 0) continue
        if (child.javaClass.simpleName == "GXText" && title == null) {
            title = child
        } else if (child !is ViewGroup || child.isClickable ||
            (0 until child.childCount).any { child.getChildAt(it).visibility == View.VISIBLE }) return null
    }

    val rect = Rect()
    greeting.getDrawingRect(rect)
    offsetDescendantRectToMyCoords(greeting, rect)
    val center = rect.centerY()
    title?.getDrawingRect(rect) ?: return null
    songs.offsetDescendantRectToMyCoords(title, rect)
    val lift = height - center + rect.centerY()
    if (lift !in 1..height || lift > tracks.top + dp(8)) return null

    // The native header itself is clickable. Constrain its real hit area so the greeting's
    // right-aligned membership button stays usable. Keep the original stacking if too tight.
    val headerWidth = rect.right + rect.left
    if (rect.left < 0 || columnStart + headerWidth > width) return null
    for (action in band.touchables) {
        if (action === greeting) continue
        action.getDrawingRect(rect)
        offsetDescendantRectToMyCoords(action, rect)
        if (rect.right > columnStart && rect.left < columnStart + headerWidth) return null
    }
    return HeadingFit(header, headerWidth, lift)
}

internal class RecommendationPair private constructor(
    val cards: View, val songs: View, private val width: Int, private val columns: PageFold, private val fold: PageFold?,
    private val carousel: View, private val tracks: View,
) {
    private val cardHeight = cards.height
    private val songHeight = songs.height
    private val cardBounds = Rect(0, 0, columns.before, cardHeight)
    private val songBounds = Rect(0, 0, width - columns.after, songHeight)
    private val originalBottom = (songs.layoutParams as MarginLayoutParams).bottomMargin
    private var heading: HeadingFit? = null
    private val rise get() = cardHeight + (heading?.lift ?: 0)
    // Keep a positive decorated height for the linear layout manager even when the left
    // column is taller. The extra pixel belongs to the existing spacer below the cards.
    private val bottom get() = originalBottom + (rise + 1 - songHeight).coerceAtLeast(0)

    companion object {
        fun create(
            feed: ViewGroup, cards: View, songs: View, carousel: View, tracks: View, columnWidth: Int, fold: PageFold? = null,
        ): RecommendationPair? {
            val a = cards.layoutParams as? MarginLayoutParams ?: return null
            val b = songs.layoutParams as? MarginLayoutParams ?: return null
            val width = feed.width
            if (feed.layoutDirection != View.LAYOUT_DIRECTION_LTR || cards.width != width || songs.width != width ||
                a.leftMargin != 0 || a.rightMargin != 0 || b.leftMargin != 0 || b.rightMargin != 0 ||
                b.topMargin != 0 || b.isMarginRelative || a.isMarginRelative || cards.bottom != songs.top ||
                cards.clipBounds != null || songs.clipBounds != null ||
                columnWidth !in feed.dp(235)..feed.dp(400) || cards.height !in 1 until songs.height) return null
            // Reserve a complete song column. Larger windows can show more than one.
            val columns = recommendationColumns(width, columnWidth, feed.dp(190), feed.dp(10), fold) ?: return null
            return RecommendationPair(cards, songs, width, columns, fold, carousel, tracks)
        }
    }

    fun matches(feed: ViewGroup, currentFold: PageFold? = null) = currentFold == fold && feed.width == width &&
        cards.parent === feed && songs.parent === feed &&
        cards.height == cardHeight && songs.height == songHeight &&
        carousel.parent != null && tracks.parent != null &&
        feed.indexOfChild(songs) == feed.indexOfChild(cards) + 1

    fun apply() {
        val a = cards.layoutParams as MarginLayoutParams
        val b = songs.layoutParams as MarginLayoutParams
        a.rightMargin = width - columns.before
        b.leftMargin = columns.after
        b.topMargin = -cardHeight
        cards.clipBounds = cardBounds
        songs.clipBounds = songBounds
        fitCarousels()
        cards.requestLayout()
        songs.requestLayout()
    }

    // GaiaX computes its own item widths from the window, not the RecyclerView holder.
    // Give each inner horizontal list its real viewport so even the last item can scroll in.
    fun fitCarousels() {
        carousel.viewport(columns.before)
        tracks.viewport(width - columns.after)
        val feed = cards.parent as? ViewGroup ?: return
        val index = feed.indexOfChild(cards)
        // When the greeting scrolls out first, keep the lift until the pair is recycled.
        if (index > 0) {
            val next = feed.group(index - 1)?.takeIf { it.bottom == cards.top && it.width == width }
                ?.headingFit(songs, tracks, columns.after)
            if (next != heading) {
                restoreHeader()
                heading = next
                val margins = songs.layoutParams as MarginLayoutParams
                margins.topMargin = -rise
                // Lifting the title can make the cards the taller column. Keep the next
                // holder below both, without leaving the old header-sized gap.
                margins.bottomMargin = bottom
                songs.requestLayout()
            }
        }
        heading?.let { it.header.viewport(it.width) }
    }

    private fun restoreHeader() {
        val old = heading ?: return
        if (old.header.isAttachedToWindow && old.header.width == old.width) old.header.viewport(width)
    }

    private fun View.viewport(target: Int) {
        if (width == target || height <= 0) return
        measure(View.MeasureSpec.makeMeasureSpec(target, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(left, top, left + target, bottom)
    }

    fun restore() {
        val a = cards.layoutParams as? MarginLayoutParams
        val b = songs.layoutParams as? MarginLayoutParams
        if (cards.clipBounds == cardBounds) cards.clipBounds = null
        if (songs.clipBounds == songBounds) songs.clipBounds = null
        if (a?.rightMargin == width - columns.before) {
            a.rightMargin = 0
            cards.requestLayout()
        }
        if (b != null && b.leftMargin == columns.after && b.topMargin == -rise) {
            b.leftMargin = 0
            b.topMargin = 0
            if (b.bottomMargin == bottom) b.bottomMargin = originalBottom
            songs.requestLayout()
        }
        // A holder can detach in the middle of RecyclerView's layout. Its next measurement
        // will restore the full-width carousel; never re-enter a detached holder's layout.
        restoreHeader()
        if (carousel.isAttachedToWindow && carousel.width == columns.before) carousel.viewport(width)
        if (tracks.isAttachedToWindow && tracks.width == width - columns.after) tracks.viewport(width)
    }
}
