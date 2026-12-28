package com.redstar.redefinencm

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "mdpi")
class SearchStartTest {
    private val context = RuntimeEnvironment.getApplication()
    private val row = FrameLayout(context).apply { layout(0, 0, 400, 50) }
    private val strip = RecognitionStrip()

    private fun build(labels: List<String>) {
        for ((i, label) in labels.withIndex()) {
            if (i != 0) {
                val divider = FrameLayout(context)
                row.addView(divider)
                divider.layout(i * 100 - 1, 12, i * 100, 38)
            }
            val cell = FrameLayout(context).also { it.isClickable = true }
            val wrapper = FrameLayout(context)
            wrapper.addView(TextView(context).also { it.text = label })
            cell.addView(wrapper)
            row.addView(cell)
            cell.layout(i * 100, 0, i * 100 + 99, 50)
        }
    }

    @Test fun hidesOnlyRecognitionAndAdjacentSeparatorAndRestoresOnReuse() {
        build(listOf("歌手", "曲风", "专区", "识曲"))
        val last = row.group(6)!!
        repeat(2) { strip.apply(row) }
        assertEquals(View.GONE, last.visibility)
        assertEquals(View.GONE, row.getChildAt(5).visibility)
        assertEquals(50f, row.getChildAt(0).translationX)
        assertEquals(View.VISIBLE, row.getChildAt(4).visibility)
        assertEquals(7, row.childCount)
        (last.group(0)!!.getChildAt(0) as TextView).text = "其他"
        strip.apply(row)
        assertFalse(strip.active)
        assertEquals(View.VISIBLE, last.visibility)
        assertEquals(0f, row.getChildAt(0).translationX)
    }

    @Test fun sharedContainerOrExistingTransformsAreNotOverridden() {
        build(listOf("歌手", "我的", "专区", "识曲"))
        strip.apply(row)
        assertFalse(strip.active)
        (row.group(2)!!.group(0)!!.getChildAt(0) as TextView).text = "曲风"
        row.getChildAt(0).translationX = 5f
        strip.apply(row)
        assertFalse(strip.active)
        assertEquals(5f, row.getChildAt(0).translationX)
    }

    @Test fun collapseOnlyTheHistorySectionAndRestoreOnRebindWithoutReadingItems() {
        val history = SearchHistorySection()
        val list = FrameLayout(context).apply { layout(0, 0, 400, 600) }
        val title = TextView(context).apply { text = "搜索历史" }
        val first = FrameLayout(context).apply {
            addView(title)
            addView(FrameLayout(context).apply { isClickable = true })
            addView(FrameLayout(context))
        }
        val next = FrameLayout(context)
        list.addView(first)
        list.addView(next)
        first.layout(0, 4, 400, 64)
        next.layout(0, 76, 400, 208)
        repeat(3) { history.apply(list) }
        assertEquals(View.GONE, first.visibility)
        assertEquals(16, next.top)
        assertEquals(540, list.bottom)
        // RN writes new bounds on the same row, after which our offset must not accumulate.
        next.layout(0, 81, 400, 213)
        history.apply(list)
        assertEquals(21, next.top)
        title.text = "搜索历史设置"
        history.apply(list)
        assertFalse(history.active)
        assertEquals(View.VISIBLE, first.visibility)
        assertEquals(81, next.top)
        assertEquals(600, list.bottom)
        assertEquals(2, list.childCount)
    }

    @Test fun doNotOverrideHostVisibilityOrCollapseAnOverlappingLayout() {
        val history = SearchHistorySection()
        val list = FrameLayout(context).apply { layout(0, 0, 400, 200) }
        val first = FrameLayout(context).apply {
            addView(TextView(context).apply { text = "搜索历史" })
            addView(FrameLayout(context).apply { isClickable = true })
        }
        val next = View(context)
        list.addView(first)
        list.addView(next)
        first.layout(0, 4, 400, 64)
        next.layout(0, 42, 400, 180)
        history.apply(list)
        assertFalse(history.active)
        next.layout(0, 70, 400, 180)
        history.apply(list)
        first.visibility = View.INVISIBLE
        next.layout(0, 82, 400, 192)
        list.bottom = 300
        history.clear()
        assertEquals(View.INVISIBLE, first.visibility)
        assertEquals(82, next.top)
        assertEquals(300, list.bottom)
    }
}
