package com.redstar.redefinencm

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import java.lang.reflect.Method
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@Suppress("UNUSED_PARAMETER", "unused")
class SearchChoicesTest {
    private fun gates(vararg disabled: Int) = object : SlimGates {
        override fun off(number: Int) = number in disabled
    }

    private class Probe : SlimGates {
        var disabled = emptySet<Int>()
        override fun off(number: Int) = number in disabled
        val edits = mutableMapOf<String, (Any?, List<Any?>) -> List<Any?>?>()
        val overrides = mutableMapOf<String, (Any?, List<Any?>) -> Any?>()
        val before = mutableMapOf<String, (Any?, List<Any?>) -> Boolean>()
        val after = mutableMapOf<String, (Any?, List<Any?>) -> Unit>()
        override fun replaceArgs(method: Method, intercept: (Any?, List<Any?>) -> List<Any?>?) {
            edits[method.name] = intercept
        }
        override fun override(method: Method, intercept: (Any?, List<Any?>) -> Any?) {
            overrides[method.name] = intercept
        }
        override fun before(method: Method, intercept: (Any?, List<Any?>) -> Boolean) {
            before[method.name] = intercept
        }
        override fun after(method: Method, intercept: (Any?, List<Any?>) -> Unit) {
            after[method.name] = intercept
        }
    }

    private fun install(vararg entries: Pair<String, Class<*>>): Probe {
        val types = entries.toMap()
        val loader = object : ClassLoader() {
            override fun loadClass(name: String) = types[name] ?: types[name.substringAfterLast('.')]
                ?: throw ClassNotFoundException(name)
        }
        return Probe().also { installSearchChoices(loader, it) }
    }

    class Guide
    class Hint
    class Spot(context: Context) : FrameLayout(context) { val layoutView: ViewGroup = FrameLayout(context) }
    class Listener(val a: Spot) { fun onAfterChildAdded(hint: Hint) {} }
    open class SearchBase(val spot: Spot) { protected fun getSpotLayout(): ViewGroup = spot }
    class Bar48(spot: Spot) : SearchBase(spot) {
        fun defaultSpotAsScan() = true
        fun S1() {}
        private fun V1(context: Context, guide: Guide) {}
        private fun b2(enabled: Boolean) {}
        fun Y1(guide: Guide, first: Boolean, second: Boolean, callback: () -> Unit) {}
    }
    class Bar43(spot: Spot) : SearchBase(spot) {
        fun defaultSpotAsScan() = true
        fun V1() {}
        fun b2(guide: Guide, first: Boolean, second: Boolean, callback: () -> Unit) {}
    }

    @Test fun searchBarOnlyDropsTheScanFallbackAndRestoresOrdinarySpotActions() {
        val context = RuntimeEnvironment.getApplication()
        for (newer in listOf(false, true)) {
            val spot = Spot(context).apply { isClickable = true; isFocusable = true }
            val bar = if (newer) Bar48(spot) else Bar43(spot)
            val hooks = install("DiscoverySearchBar" to bar.javaClass, "NeteaseSearchBarView" to SearchBase::class.java,
                "DiscoverySearchSpotHintContainer" to Spot::class.java, "DiscoverySearchSpotHintContainer\$a" to Listener::class.java,
                "a" to Hint::class.java, "SearchGuide" to Guide::class.java, "Function0" to Function0::class.java)
            val scan = hooks.before.getValue(if (newer) "S1" else "V1")
            val refresh = hooks.edits.getValue(if (newer) "Y1" else "b2")
            val args = listOf(Guide(), true, false, {})
            assertNull(refresh(bar, args))
            assertFalse(scan(bar, emptyList()))
            hooks.disabled = setOf(21, 25)
            val changed = refresh(bar, args)!!
            assertNotSame(args.first(), changed.first())
            assertEquals(args.drop(1), changed.drop(1))
            assertEquals(false, hooks.overrides.getValue("defaultSpotAsScan")(bar, emptyList()))
            assertTrue(scan(bar, emptyList()))
            assertFalse(spot.isClickable)
            assertFalse(spot.isFocusable)
            assertEquals(View.VISIBLE, spot.visibility)
            val other = View(context)
            spot.layoutView.addView(other)
            hooks.after.getValue("onAfterChildAdded")(Listener(spot), listOf(Hint()))
            assertTrue(spot.isClickable)
            assertTrue(spot.isFocusable)
            assertTrue(scan(bar, emptyList()))
            assertSame(other, spot.layoutView.getChildAt(0))
            assertTrue(spot.isClickable)
            spot.layoutView.removeAllViews()
            assertTrue(scan(bar, emptyList()))
            hooks.disabled = emptySet()
            assertFalse(scan(bar, emptyList()))
            assertTrue(spot.isClickable)
            assertTrue(spot.isFocusable)
        }
    }

    class History
    class HistoryStore {
        companion object { @JvmStatic fun r(): List<History> = emptyList() }
        fun g(row: History) {}
    }
    class Search48 { companion object { @JvmStatic fun I9(): List<History> = emptyList() } }
    class Search43 { companion object { @JvmStatic fun H9(): List<History> = emptyList() } }

    @Test fun historyReadAndWriteArePairedAndPreserveTheUnderlyingStore() {
        for (newer in listOf(false, true)) {
            val activity = if (newer) Search48::class.java else Search43::class.java
            val manager = if (newer) "jo1.e" else "yo1.e"
            val hooks = install("SearchActivity" to activity, "SearchHistory" to History::class.java,
                manager to HistoryStore::class.java)
            val read = hooks.overrides.getValue(if (newer) "I9" else "H9")
            val save = hooks.before.getValue("g")
            assertNull(read(null, emptyList()))
            assertFalse(save(null, listOf(History())))
            hooks.disabled = setOf(23)
            val first = read(null, emptyList()) as List<*>
            assertTrue(first.isEmpty())
            assertNotSame(first, read(null, emptyList()))
            assertTrue(save(null, listOf(History())))
            assertFalse(hooks.overrides.containsKey("r"))
        }
        val mismatched = install("SearchActivity" to Search48::class.java, "SearchHistory" to History::class.java,
            "yo1.e" to HistoryStore::class.java)
        assertTrue(mismatched.overrides.isEmpty() && mismatched.before.isEmpty())
    }

    class Icon(context: Context) : View(context)
    class Mix48(val icon: Icon) {
        private fun t0(context: Context) {}
        fun m0() = icon
        private fun c0() {}
        private fun f0() {}
        fun Z() {}
    }
    class Mix43(val icon: Icon) {
        private fun v0(context: Context) {}
        fun o0() = icon
        private fun f0() {}
        fun c0() {}
    }
    class Ark48(val icon: Icon) {
        private fun T0(context: Context) {}
        fun K0() = icon
        private fun y0() {}
        private fun A0() {}
    }
    class Recommend48(val icon: Icon) {
        private fun A0(context: Context) {}
        fun t0() = icon
        private fun l0() {}
        private fun n0() {}
    }

    @Test fun recognitionUsesCompleteFamiliesWithoutReusingRenamedAnimationMethods() {
        val context = RuntimeEnvironment.getApplication()
        val icon = Icon(context)
        val hooks = install("CommonBarIconView" to Icon::class.java, "MixSearchCommonDelegate" to Mix48::class.java,
            "ArkCommonDelegateV3" to Ark48::class.java, "RecommendCommonDelegate" to Recommend48::class.java)
        assertEquals(setOf("t0", "Z", "T0", "A0"), hooks.after.keys)
        assertEquals(setOf("c0", "y0", "l0"), hooks.before.keys)
        hooks.disabled = setOf(26)
        for ((name, target) in listOf("t0" to Mix48(icon), "T0" to Ark48(icon), "A0" to Recommend48(icon))) {
            icon.visibility = View.VISIBLE
            hooks.after.getValue(name)(target, listOf(context))
            assertEquals(View.GONE, icon.visibility)
        }
        assertTrue(hooks.before.values.all { it(null, emptyList()) })
        hooks.disabled = emptySet()
        hooks.after.getValue("Z")(Mix48(icon), emptyList())
        assertEquals(View.VISIBLE, icon.visibility)
        val old = install("CommonBarIconView" to Icon::class.java, "MixSearchCommonDelegate" to Mix43::class.java)
        assertEquals(setOf("v0", "c0"), old.after.keys)
        assertEquals(setOf("f0"), old.before.keys)
    }

    class Group
    class Tab(val tabType: Int, val tabName: String)
    class ResultTabs(val rows: ArrayList<Any>) {
        fun f(): List<Any> = rows
        fun j(group: Group, id: Int, ids: IntArray) {}
        fun p(group: Group, id: Int) {}
        fun v(remote: List<Any>, id: Int) {}
    }
    class LegacyTabs {
        fun f(): List<Any> = emptyList()
        fun v(): Array<Int> = emptyArray()
        fun x(remote: List<Any>, id: Int) {}
    }
    class LocalTabs {
        fun f(): List<Any> = emptyList()
        fun p(group: Group, id: Int) {}
    }

    @Test fun resultWritersDoNotDisableEachOtherOrLeaveAnEmptyPager() {
        fun bind(type: Class<*>) = install("SearchResultPageTab" to type, "SearchResultPageTab\$TabType" to Tab::class.java,
            "SearchResultPageTab\$c" to Group::class.java)
        assertEquals(setOf("x"), bind(LegacyTabs::class.java).after.keys)
        assertEquals(setOf("p"), bind(LocalTabs::class.java).after.keys)
        val hooks = bind(ResultTabs::class.java)
        assertEquals(setOf("j", "p", "v"), hooks.after.keys)
        val home = Tab(1018, "综合")
        val music = Tab(1, "单曲")
        val video = Tab(1014, "视频")
        val note = Tab(5002, "笔记")
        fun keep(vararg rows: Any) = ResultTabs(arrayListOf(*rows)).also {
            hooks.after.getValue("v")(it, emptyList())
        }.rows
        hooks.disabled = setOf(27)
        assertEquals(listOf(home, music), keep(home, music, video, note))
        assertEquals(listOf(video, note), keep(video, note))
        hooks.disabled = setOf(28)
        assertEquals(listOf(home, video), keep(home, music, video))
        assertEquals(listOf(home, music, "unknown"), keep(home, music, "unknown"))
        hooks.disabled = setOf(27, 28)
        assertEquals(listOf(home), keep(home, music, video, note))
    }

    @Test fun chartIsRestoredWhenReusedAndOtherChartsStayVisible() {
        val context = RuntimeEnvironment.getApplication()
        val row = FrameLayout(context)
        val labels = listOf("热搜榜", "新歌榜").map { name ->
            val title = TextView(context).apply { text = name }
            val header = FrameLayout(context).apply {
                isClickable = true
                addView(FrameLayout(context).apply { addView(title) })
            }
            row.addView(FrameLayout(context).apply { addView(header) })
            title
        }
        val hidden = mutableMapOf<View, Int>()
        filterHotRank(row, true, hidden)
        assertEquals(View.GONE, row.getChildAt(0).visibility)
        assertEquals(View.VISIBLE, row.getChildAt(1).visibility)
        labels.first().text = "原创榜"
        filterHotRank(row, true, hidden)
        assertEquals(View.VISIBLE, row.getChildAt(0).visibility)
        labels.first().text = "热搜榜"
        filterHotRank(row, true, hidden)
        filterHotRank(row, false, hidden)
        assertTrue(hidden.isEmpty())
        assertEquals(View.VISIBLE, row.getChildAt(0).visibility)
    }

    @Test fun resultGroupsRemainIndependentAndDoNotRewriteInput() {
        val input = JSONArray()
        for (kind in listOf("video", "song", "other")) input.put(JSONObject().put("blockCode", "search_block_$kind"))
        val args = listOf(input, "q", "", "")
        for (choice in listOf(27, 28)) {
            val copy = filteredSearchResults(args, gates(choice))!!
            assertEquals(2, (copy[0] as JSONArray).length())
            assertSame(input.get(if (choice == 27) 1 else 0), (copy[0] as JSONArray).get(0))
            assertEquals(args.drop(1), copy.drop(1))
        }
        assertNull(filteredSearchResults(args, gates()))
        assertEquals(3, input.length())
    }
}
