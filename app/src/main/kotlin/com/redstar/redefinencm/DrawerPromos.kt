package com.redstar.redefinencm

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.lang.reflect.Method

// The rn-sidebar route builds its own FlatList in JS. The native account.j response and
// VipItem getter do not contain these rows. Never hook the shared RN network/cache bridge.
internal fun installDrawerPromos(loader: ClassLoader, gates: SlimGates): DrawerPromos? {
    if (listOf(DRAWER_PANEL, DRAWER_ACCOUNT, RN_ROOT_VIEW, RN_CONTENT).any { it == 0 }) return null
    val toggle = loader.loadClass("$HOST_CODE.music.biz.sidebar.ui.MainDrawer\$2")
    val slide = toggle.slimMethod("onDrawerSlide", Void.TYPE, View::class.java, java.lang.Float.TYPE)
    val open = toggle.slimMethod("onDrawerOpened", Void.TYPE, View::class.java)
    val close = toggle.slimMethod("onDrawerClosed", Void.TYPE, View::class.java)
    val group = loader.loadClass("com.facebook.react.views.view.ReactViewGroup")
    val clipped = group.slimMethod("getRemoveClippedSubviews", java.lang.Boolean.TYPE)
    // RN detaches offscreen rows; getChildAt alone would leave gaps or shift a different
    // row after scrolling. Use the same indexed getters as ReactClippingViewManager.
    fun Method.accessible(result: Class<*>) = apply {
        require(returnType == result && !java.lang.reflect.Modifier.isStatic(modifiers))
        isAccessible = true
    }
    val count = group.getDeclaredMethod("getAllChildrenCount").accessible(Integer.TYPE)
    val at = group.getDeclaredMethod("getChildAtWithSubviewClippingEnabled", Integer.TYPE).accessible(View::class.java)
    val update = group.slimMethod("updateClippingRect", Void.TYPE)
    val drawer = DrawerPromos(gates, { list ->
        if (!group.isInstance(list)) return@DrawerPromos emptyList()
        val clips = clipped.invoke(list) == true
        val size = if (clips) count.invoke(list) as Int else list.childCount
        if (size !in 1..64) return@DrawerPromos emptyList()
        List(size) { index ->
            val child = if (clips) at.invoke(list, index) else list.getChildAt(index)
            child as? ViewGroup ?: return@DrawerPromos emptyList()
        }
    }, { list -> update.invoke(list) })
    gates.after(slide) { _, args ->
        if ((args.getOrNull(1) as? Float ?: 0f) > 0f) drawer.open(args[0] as? ViewGroup)
    }
    gates.after(open) { _, args -> drawer.open(args.firstOrNull() as? ViewGroup) }
    gates.after(close) { _, _ -> drawer.close() }
    return drawer
}

internal class DrawerPromos(
    private val gates: SlimGates,
    private val children: (ViewGroup) -> List<ViewGroup>,
    private val reclip: (ViewGroup) -> Unit,
) : View.OnAttachStateChangeListener {
    private var panel: ViewGroup? = null
    private var pending = false
    private val layout = DrawerPromoLayout()
    private val refresh = Runnable {
        pending = false
        val root = panel ?: return@Runnable
        try {
            val list = root.menuList()
            if (list == null) layout.clear() else layout.apply(list, children(list), gates, reclip)
        } catch (_: Exception) { layout.clear() } catch (_: LinkageError) { layout.clear() }
    }

    fun open(view: ViewGroup?) {
        if (view == null || view.id != DRAWER_PANEL || panel === view) return
        close()
        panel = view
        view.addOnAttachStateChangeListener(this)
        onBatch()
    }

    fun onBatch() {
        val root = panel ?: return
        if (!pending && root.isAttachedToWindow) pending = root.post(refresh)
    }

    override fun onViewAttachedToWindow(v: View) = onBatch()
    override fun onViewDetachedFromWindow(v: View) = close()

    fun close() {
        val root = panel ?: return
        panel = null
        root.removeOnAttachStateChangeListener(this)
        root.removeCallbacks(refresh)
        pending = false
        layout.clear()
    }

    private fun ViewGroup.menuList(): ViewGroup? {
        val content = direct(DRAWER_ACCOUNT)?.direct(RN_ROOT_VIEW)?.direct(RN_CONTENT) ?: return null
        var root = content.group(0) ?: return null
        repeat(8) {
            if (root.childCount == 1) root = root.group(0) ?: return null
            else {
                if (root.childCount !in 2..12) return null
                val scroll = (0 until root.childCount).singleOrNull { index ->
                    val child = root.getChildAt(index)
                    child.tag == "DC_FlatList" && child.javaClass.name == "com.facebook.react.views.scroll.ReactScrollView"
                }?.let { root.group(it) } ?: return null
                return scroll.group(0)?.takeIf { scroll.childCount == 1 && it.width == width }
            }
        }
        return null
    }
}

/** Preserve React tags, child indices and listeners. Offsets change the actual touch and
 * clipping bounds, not just the pixels. Discard a saved offset if Yoga laid out the view again. */
internal class DrawerPromoLayout {
    private val hidden = mutableSetOf<View>()
    private val moved = mutableMapOf<View, Pair<Int, Int>>()
    private var content: ViewGroup? = null
    private var originalBottom = 0
    private var appliedBottom = 0

    fun apply(list: ViewGroup, rows: List<ViewGroup>, gates: SlimGates, reclip: (ViewGroup) -> Unit) {
        if (content !== list) clear()
        if (rows.size !in 2..64 || list.width == 0 || list.height == 0) return clear()
        val hide = mutableSetOf<View>()
        val moves = mutableMapOf<View, Pair<Int, Int>>()
        var removed = 0
        var bottom = 0
        for (cell in rows) {
            val old = moved[cell]
            val top = if (old != null && cell.top == old.second) old.first else cell.top
            if (cell.width != list.width || cell.height <= 0 || kotlin.math.abs(top - bottom) > 1) return clear()
            bottom = top + cell.height
            val button = cell.group(0)?.group(0)?.takeIf { it.isClickable && it.childCount == 1 }
            val body = button?.group(0)
            if (body != null && body.childCount in 1..6 && button.height in list.dp(36)..list.dp(68)) {
                val title = body.mineTitle()
                // The timer opens an RN sheet, not MusicTimeCloseSettingActivity. Filter
                // these exact service rows independently of their rotating ad captions.
                val remove = when (title) {
                    "商城" -> gates.off(49)
                    "装扮中心" -> gates.off(50)
                    "定时关闭" -> gates.off(60)
                    "1分钱领会员" -> gates.promo("sidebar_offer", "侧栏低价领会员推广", "rn-sidebar · 低价领会员行")
                    else -> false
                }
                if (remove) {
                    hide += cell
                    removed += cell.height
                    continue
                }
                val sub = body.offerCaption(title)
                if (sub != null &&
                    gates.promo("sidebar_caption", "侧栏入口推广副标题", "rn-sidebar · 功能入口右侧推广")) hide += sub
            }
            if (removed > 0) moves[cell] = top to (top - removed)
        }
        val base = if (list.bottom == appliedBottom) originalBottom else list.bottom
        if (removed > 0 && (bottom > base + 1 || removed >= base)) return clear()
        restoreExcept(hide, moves)
        for (view in hide) if (view.visibility == View.VISIBLE) {
            hidden += view
            view.visibility = View.GONE
        }
        for ((view, pos) in moves) {
            moved[view] = pos
            if (view.top != pos.second) view.offsetTopAndBottom(pos.second - view.top)
        }
        content = list
        originalBottom = base
        appliedBottom = base - removed
        if (list.bottom != appliedBottom) {
            list.bottom = appliedBottom
            reclip(list)
        }
    }

    private fun ViewGroup.offerCaption(title: String?): View? {
        val campaign = when (title) {
            "我的云贝", "云贝中心" -> "免费兑换黑胶VIP"
            "商城" -> "艺人专辑周边上新中"
            "装扮中心" -> "普通小狗收藏卡空降"
            "Beat专区" -> "新春Beat盛典结果揭晓"
            "彩铃专区" -> "pick你的音乐彩铃"
            else -> return null
        }
        var hasTitle = false
        for (index in 0 until childCount) {
            val label = getChildAt(index) as? TextView ?: continue
            if (hasTitle) return label.takeIf { !it.isClickable && campaign.contentEquals(it.text) }
            hasTitle = true
        }
        return null
    }

    private fun restoreExcept(keep: Set<View>, moves: Map<View, Pair<Int, Int>>) {
        hidden.removeAll { view ->
            if (view in keep) return@removeAll false
            if (view.visibility == View.GONE) view.visibility = View.VISIBLE
            true
        }
        moved.entries.removeAll { (view, pos) ->
            if (view in moves) return@removeAll false
            if (view.top == pos.second) view.offsetTopAndBottom(pos.first - view.top)
            true
        }
    }

    fun clear() {
        restoreExcept(emptySet(), emptyMap())
        content?.let { if (it.bottom == appliedBottom && it.bottom != originalBottom) it.bottom = originalBottom }
        content = null
        originalBottom = 0
        appliedBottom = 0
    }
}
