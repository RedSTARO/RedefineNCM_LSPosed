package com.redstar.redefinencm

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.isGone

/** The search shortcut strip is rendered in JS, independently of DiscoverySearchBar.
 * MainProcessRNActivity also hosts settings, charts etc.; never identify it by text alone. */
internal class SearchStart(val owner: Activity, private val store: SlimStore) {
    private val decor = owner.window.decorView
    private val shortcuts = RecognitionStrip()
    private val history = SearchHistorySection()
    private var pending = false
    private val refresh = Runnable {
        pending = false
        try {
            val body = if ((store.off(23) || store.off(26)) && decor.isAttachedToWindow) findBody() else null
            val row = body?.group(0)
            if (row != null && store.off(26)) shortcuts.apply(row) else shortcuts.clear()
            val content = body?.group(1)?.group(0)
            if (content != null && store.off(23)) history.apply(content) else history.clear()
        } catch (_: RuntimeException) { clear() } catch (_: LinkageError) { clear() }
    }

    fun onBatch() {
        if (!pending && (store.off(23) || store.off(26) || shortcuts.active || history.active)) pending = decor.post(refresh)
    }

    fun clear() {
        decor.removeCallbacks(refresh)
        pending = false
        shortcuts.clear()
        history.clear()
    }

    private fun findBody(): ViewGroup? {
        if (MUSIC_CONTAINER == 0) return null
        val content = decor.findViewById<ViewGroup>(android.R.id.content) ?: return null
        val frame = content.group(0)?.direct(MUSIC_CONTAINER) ?: return null
        if (frame.childCount !in 1..8) return null
        var page = (0 until frame.childCount).mapNotNull(frame::group).singleOrNull {
            it.javaClass.name == "$HOST_CODE.reactnative.RNHostGestureRootView"
        } ?: return null
        repeat(8) {
            if (page.childCount == 1) page = page.group(0) ?: return null
            else return searchStartBody(page)
        }
        return null
    }
}

// Keyboard/decoration views shift panel indices. Restrict inspection to the two
// immediate levels under the RN page, not the scrolling content or result rows.
internal fun searchStartBody(page: ViewGroup): ViewGroup? {
    if (page.childCount !in 4..7) return null
    var input = false
    var body: ViewGroup? = null
    for (i in 0 until page.childCount) {
        val panel = page.group(i) ?: continue
        if (panel.childCount !in 1..8) continue
        for (j in 0 until panel.childCount) {
            val section = panel.group(j) ?: continue
            if (section.childCount !in 2..8) continue
            if ((0 until section.childCount).any { section.getChildAt(it) is EditText }) input = true
            if (section.group(1)?.javaClass?.name == "com.facebook.react.views.scroll.ReactScrollView") {
                val row = section.group(0) ?: continue
                if (row.childCount != 7 || body != null) return null
                body = section
            }
        }
    }
    return body?.takeIf { input }
}

/** JS owns both its storage and the Yoga child indices. Collapse the first section
 * without examining any history entries, removing children or changing listeners. */
internal class SearchHistorySection {
    private var section: View? = null
    private var content: ViewGroup? = null
    private var bottom = 0
    private var original = 0
    private val shifted = mutableMapOf<View, Pair<Int, Int>>()
    val active get() = section != null

    fun apply(list: ViewGroup) {
        val first = list.group(0) ?: return clear()
        if (content !== list || first !== section) clear()
        val title = first.getChildAt(0) as? TextView ?: return clear()
        if (list.childCount !in 1..24 || first.childCount !in 2..6 || first.width != list.width ||
            first.top !in 0..list.dp(20) || first.height !in list.dp(24)..list.dp(280) ||
            first.visibility != View.VISIBLE && !(first === section && first.isGone) ||
            !"搜索历史".contentEquals(title.text) || first.group(1)?.isClickable != true) return clear()
        val next = mutableMapOf<View, Pair<Int, Int>>()
        for (i in 1 until list.childCount) {
            val child = list.getChildAt(i)
            val previous = shifted[child]
            val top = if (previous != null && child.top == previous.second) previous.first else child.top
            if (top < first.bottom - 1) return clear()
            next[child] = top to top - first.height
        }
        val base = if (list.bottom == bottom) original else list.bottom
        if (base < first.height) return clear()
        section = first
        content = list
        if (!first.isGone) first.isGone = true
        restoreExcept(next)
        for ((child, position) in next) {
            shifted[child] = position
            if (child.top != position.second) child.offsetTopAndBottom(position.second - child.top)
        }
        original = base
        bottom = base - first.height
        if (list.bottom != bottom) list.bottom = bottom
    }

    private fun restoreExcept(keep: Map<View, Pair<Int, Int>>) {
        shifted.entries.removeAll { (child, pos) ->
            if (child in keep) return@removeAll false
            if (child.parent === content && child.top == pos.second) child.offsetTopAndBottom(pos.first - pos.second)
            true
        }
    }

    fun clear() {
        restoreExcept(emptyMap())
        section?.let { if (it.isGone) it.isGone = false }
        content?.let { if (it.bottom == bottom) it.bottom = original }
        section = null
        content = null
        bottom = 0
        original = 0
    }
}

/** Keep the original RN touch targets and separators; center the remaining group as a unit. */
internal class RecognitionStrip {
    private var strip: ViewGroup? = null
    private val hidden = mutableSetOf<View>()
    private val shifted = mutableMapOf<View, Float>()
    val active get() = strip != null

    fun apply(row: ViewGroup) {
        if (strip !== row) clear()
        if (row.childCount != 7 || row.width <= 0 ||
            row.height !in row.dp(36)..row.dp(80) || row.layoutDirection != View.LAYOUT_DIRECTION_LTR) return clear()
        val cells = (0 until row.childCount).map { row.group(it) ?: return clear() }
        val labels = listOf("歌手", "曲风", "专区", "识曲")
        for ((index, cell) in cells.withIndex()) {
            if (index > 0 && cell.left < cells[index - 1].left) return clear()
            if (cell.visibility != View.VISIBLE && cell !in hidden) return clear()
            if (cell.translationX != (shifted[cell] ?: 0f)) return clear()
            if (index % 2 == 0) {
                if (!cell.isClickable || cell.width < row.dp(48)) return clear()
                val text = cell.group(0)?.getChildAt(0) as? TextView ?: return clear()
                if (!labels[index / 2].contentEquals(text.text)) return clear()
            } else if (cell.isClickable || cell.width !in 1..row.dp(3)) return clear()
        }
        val remove = setOf(cells[6], cells[5])
        if (active && (hidden != remove || shifted.keys.any { it.parent !== row })) clear()
        strip = row
        val offset = (cells[6].right - cells[5].left) / 2f
        for (cell in cells) {
            if (cell in remove) {
                hidden += cell
                if (!cell.isGone) cell.isGone = true
            } else {
                shifted[cell] = offset
                if (cell.translationX != offset) cell.translationX = offset
            }
        }
    }

    fun clear() {
        hidden.forEach { if (it.isGone) it.isGone = false }
        shifted.forEach { (cell, offset) -> if (cell.translationX == offset) cell.translationX = 0f }
        hidden.clear()
        shifted.clear()
        strip = null
    }
}
