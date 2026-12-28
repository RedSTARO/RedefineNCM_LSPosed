package com.redstar.redefinencm

import android.view.View
import android.view.ViewGroup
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
class DrawerPromosTest {
    private val context = RuntimeEnvironment.getApplication()
    private val list = FrameLayout(context).apply { layout(0, 0, 400, 280) }
    private val layout = DrawerPromoLayout()
    private val blocked = mutableSetOf<String>()
    private val disabled = mutableSetOf<Int>()
    private val gates = object : SlimGates {
        override fun off(number: Int) = number in disabled
        override fun blocked(id: String, group: String, title: String, evidence: String): Boolean {
            assertEquals(45, parentChoice(id))
            assertFalse("private" in "$group$title$evidence")
            return id in blocked
        }
    }

    private fun FrameLayout.child(y: Int = 0, h: Int = 50) = FrameLayout(context).also {
        addView(it)
        it.layout(0, y, 400, y + h)
    }

    private fun row(top: Int, title: String, caption: String): FrameLayout {
        val cell = list.child(top)
        val body = cell.child().child().apply { isClickable = true }.child()
        body.addView(TextView(context).apply { text = title })
        body.addView(TextView(context).apply { text = caption })
        return cell
    }

    private fun ViewGroup.caption() = group(0)!!.group(0)!!.group(0)!!.getChildAt(1) as TextView
    private fun ViewGroup.title() = group(0)!!.group(0)!!.group(0)!!.getChildAt(0) as TextView
    private val shell = row(0, "我的云贝", "免费兑换黑胶VIP")
    private val offer = row(50, "1分钱领会员", "领24个月黑胶VIP")
    private val orders = row(100, "我的订单", "免费兑换黑胶VIP")
    private val settings = row(150, "设置", "private")
    private val rows = listOf(shell, offer, orders, settings)
    private var clips = 0
    private fun update() = layout.apply(list, rows, gates) { clips++ }

    @Test fun collapseShiftsRealBoundsOnceAndKeepsSeparateCaptionPreference() {
        update()
        assertEquals(0, clips)
        blocked += "promo.sidebar_offer"
        update(); update()
        assertEquals(1, clips)
        assertEquals(View.GONE, offer.visibility)
        assertEquals(50, orders.top)
        assertEquals(100, settings.top)
        assertEquals(230, list.bottom)
        assertSame(orders, list.getChildAt(2))
        assertEquals(View.VISIBLE, shell.caption().visibility)
        blocked += "promo.sidebar_caption"
        update()
        assertEquals(View.GONE, shell.caption().visibility)
        assertEquals(View.VISIBLE, shell.visibility)
        assertEquals(View.VISIBLE, orders.caption().visibility)
        blocked.clear()
        update()
        assertEquals(View.VISIBLE, shell.caption().visibility)
        assertEquals(View.VISIBLE, offer.visibility)
        assertEquals(100, orders.top)
        assertEquals(150, settings.top)
        assertEquals(280, list.bottom)
    }

    @Test fun clippedRowsRestoreOnRebindAndUnexpectedGeometryFailsOpen() {
        blocked += setOf("promo.sidebar_caption", "promo.sidebar_offer")
        list.removeView(orders) // RN's all-children table still contains this row.
        update()
        assertEquals(50, orders.top)
        shell.caption().text = "private"
        offer.caption().text = "private"
        update()
        assertEquals(View.GONE, offer.visibility)
        offer.title().text = "会员中心"
        update()
        assertEquals(View.VISIBLE, offer.visibility)
        assertEquals(View.VISIBLE, shell.caption().visibility)
        assertEquals(100, orders.top)
        offer.title().text = "1分钱领会员"
        update()
        assertEquals(View.GONE, offer.visibility)
        settings.layout(0, 172, 400, 222)
        update()
        assertEquals(172, settings.top)
        assertEquals(100, orders.top)
        assertEquals(280, list.bottom)
        assertEquals(View.VISIBLE, offer.visibility)
    }

    @Test fun titleOnlyPromotionStillCollapsesAfterReturningFromSettings() {
        val body = offer.group(0)!!.group(0)!!.group(0)!!
        body.removeViewAt(1)
        blocked += "promo.sidebar_offer"
        repeat(2) {
            update()
            assertEquals(View.GONE, offer.visibility)
            assertEquals(50, orders.top)
            layout.clear()
            assertEquals(100, orders.top)
        }
        offer.title().text = "1分钱领会员订单"
        update()
        assertEquals(View.VISIBLE, offer.visibility)
    }

    @Test fun businessRowsDoNotDependOnAdCaptionsAndKeepTheOriginalSettingsTarget() {
        shell.title().text = "商城"
        offer.title().text = "装扮中心"
        orders.title().text = "定时关闭"
        disabled.addAll(listOf(49, 50, 60))
        update(); update()
        assertTrue(rows.take(3).all { it.visibility == View.GONE })
        assertEquals(0, settings.top)
        assertEquals(130, list.height)
        disabled.remove(49)
        update()
        assertEquals(View.VISIBLE, shell.visibility)
        assertEquals(50, settings.top)
        orders.title().text = "定时关闭设置说明"
        update()
        assertEquals(View.VISIBLE, orders.visibility)
        assertEquals(50, orders.top)
        assertEquals(100, settings.top)
        layout.clear()
        assertEquals(150, settings.top)
        assertTrue(rows.all { it.visibility == View.VISIBLE })
        assertEquals(280, list.height)
    }

    @Test fun doNotRestoreVisibilityOwnedByTheHost() {
        shell.caption().visibility = View.INVISIBLE
        blocked += setOf("promo.sidebar_caption", "promo.sidebar_offer")
        update()
        offer.visibility = View.INVISIBLE
        list.bottom = 410
        layout.clear()
        assertEquals(View.INVISIBLE, offer.visibility)
        assertEquals(View.INVISIBLE, shell.caption().visibility)
        assertEquals(410, list.bottom)
        assertEquals(150, settings.top)
    }
}
