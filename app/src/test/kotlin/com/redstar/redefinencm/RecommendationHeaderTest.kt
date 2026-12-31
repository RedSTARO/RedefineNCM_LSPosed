package com.redstar.redefinencm

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w860dp-h608dp-mdpi")
class RecommendationHeaderTest {
    private class DSLWrapperViewV2(context: Context) : FrameLayout(context)
    private class RecommendGreetTextView(context: Context) : TextView(context)
    private class GXText(context: Context) : TextView(context)

    private fun <T : View> FrameLayout.place(view: T, x: Int, y: Int, w: Int, h: Int): T {
        addView(view, FrameLayout.LayoutParams(w, h).apply { leftMargin = x; topMargin = y })
        view.layout(x, y, x + w, y + h)
        return view
    }

    @Test fun titleSharesGreetingRowWithoutStealingMembershipActionOrOverlappingNextRow() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val context = controller.get()
        val feed = FrameLayout(context)
        context.setContentView(feed)
        feed.layout(0, 0, 860, 608)
        fun row(y: Int, height: Int) = feed.place(DSLWrapperViewV2(context), 0, y, 860, height).apply {
            (layoutParams as FrameLayout.LayoutParams).topMargin = 0
        }
        fun FrameLayout.layer(y: Int = 0, h: Int = height) = place(FrameLayout(context), 0, y, 860, h)

        val greeting = row(0, 57)
        val band = greeting.layer().layer().layer(16, 31)
        val vip = band.layer().place(View(context), 676, 3, 168, 25).apply { isClickable = true }
        val hello = band.place(RecommendGreetTextView(context), 16, 0, 516, 31).apply { isClickable = true }
        val cards = row(57, 206)
        val quick = cards.place(View(context), 0, 0, 860, 176)
        val songs = row(263, 247)
        val params = songs.layoutParams as FrameLayout.LayoutParams
        params.bottomMargin = 4
        val block = songs.layer().layer()
        val header = block.layer(0, 42).apply { isClickable = true }
        header.place(View(context), 0, 0, 0, 0)
        val title = header.place(GXText(context), 16, 10, 171, 22)
        header.place(View(context), 0, 0, 0, 0)
        val extra = header.layer().place(View(context), 200, 0, 50, 42).apply { visibility = View.GONE }
        val tracks = block.place(View(context), 0, 42, 860, 186)
        val pair = requireNotNull(RecommendationPair.create(feed, cards, songs, quick, tracks, 329))
        pair.apply()
        fun checkAlignment() {
            val songTop = cards.bottom + params.topMargin
            assertEquals(band.top + hello.height / 2, songTop + title.top + title.height / 2)
            assertEquals(cards.top, songTop + tracks.top + 5) // native album-cover inset
            assertTrue(songTop + songs.height + params.bottomMargin > cards.bottom)
            assertTrue(params.leftMargin + header.width < vip.left)
            assertTrue(header.width >= title.right)
        }
        checkAlignment()
        pair.fitCarousels()
        checkAlignment()

        // Refreshing the greeting or song template can consume the space beside the title.
        vip.offsetLeftAndRight(-100)
        pair.fitCarousels()
        assertEquals(-cards.height, params.topMargin)
        assertEquals(4, params.bottomMargin)
        assertEquals(860, header.width)
        vip.offsetLeftAndRight(100)
        extra.visibility = View.VISIBLE
        pair.fitCarousels()
        assertEquals(-cards.height, params.topMargin)
        extra.visibility = View.GONE
        pair.fitCarousels()
        checkAlignment()

        feed.removeView(greeting)
        pair.fitCarousels()
        checkAlignment()
        pair.restore()
        assertEquals(0, params.topMargin)
        assertEquals(4, params.bottomMargin)
        assertEquals(860, header.width)
        assertTrue(header.isClickable && vip.isClickable)
        controller.pause().stop().destroy()
    }
}
