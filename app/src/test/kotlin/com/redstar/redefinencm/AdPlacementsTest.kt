package com.redstar.redefinencm

import android.content.Context
import android.util.SparseArray
import android.view.View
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
@Suppress("unused", "UNUSED_PARAMETER")
class AdPlacementsTest {
    class Ad
    class Vip(val sidebarAdItem: Ad?)
    class Link {
        companion object { @JvmField val a = Link() }
        var banner: Ad? = null
        fun t(ad: Ad) {}
        fun e(): Ad? = null
        fun f(): Ad? = banner
        fun d(): String? = null
    }
    class BannerWriter {
        companion object {
            @JvmStatic fun a(items: List<Any>) = true
            @JvmStatic fun h(items: List<Any>) = true
            @JvmStatic fun i(items: List<Any>) {}
        }
    }
    class Exposure(val type: Int, val ad: Ad?) {
        companion object { @JvmStatic fun fromJsonObject(source: JSONObject): Exposure? = null }
    }
    class Requests {
        companion object {
            @JvmStatic fun I0() = Requests()
            @JvmStatic fun w(data: Page) = ""
            @JvmStatic fun x(state: Page): List<Any> = emptyList()
        }
        fun A0(a: String?, b: String?, ids: IntArray, params: Map<String, Any>): SparseArray<Ad>? = null
    }
    class Daily {
        fun getData(refresh: Boolean) {}
        companion object {
            @JvmStatic private fun `getData$lambda-0`(owner: Daily, refresh: Boolean, ads: HashMap<Int, Ad>?) {}
        }
    }
    class Related {
        fun setVideos(items: List<Any>, ad: Ad?, id: String, mv: Boolean, more: Boolean) {}
    }
    class PlaylistWidget(context: Context) : View(context) {
        fun onBindData(obj: HashMap<String, Any>) {}
    }
    class ConfigItem(val isAd: Boolean = false, val isValid: Boolean = false)
    class GuideLoader { fun b(id: Long, position: Int) = ConfigItem() }
    class Ranking {
        private fun f(id: Long) {}
        companion object { @JvmStatic private fun g(response: JSONObject) = response }
    }
    class Results {
        fun a(page: JSONObject, key: String) = Results()
        fun b(rows: JSONArray, a: String?, b: String?, c: String?): List<Any> = emptyList()
    }
    class Page {
        fun a(block: JSONObject) = Page()
        fun h(page: JSONObject, flag: Boolean) = Page()
        fun m(block: JSONObject, flag: Boolean) = Page()
        fun n(rows: JSONArray, flag: Boolean): List<Any> = emptyList()
    }
    class Resource(val resourceType: String)
    class Resources(val resourceData: List<Resource>)
    class Mine {
        fun W1(): Resources? = null
        fun d3(value: Resources) {}
    }

    private val classes = mutableMapOf(
        "music.biz.sidebar.account.VipItem" to Vip::class.java, "music.biz.sidebar.ad.SidebarAdItem" to Ad::class.java,
        "meta.Ad" to Ad::class.java, "meta.Banner" to Ad::class.java, "module.ad.meta.AdInfo" to Ad::class.java,
        "module.comment.meta.CommentExposure" to Exposure::class.java, "utils.k" to Requests::class.java,
        "module.dailyrecomm.header.AdDataProcess" to Daily::class.java, "androidx.collection.ArrayMap" to HashMap::class.java,
        "ui.RelatedVideoView" to Related::class.java, "luna.LunaPlaylistDSLAdLinkView" to PlaylistWidget::class.java,
        "com.alibaba.fastjson.JSONObject" to HashMap::class.java,
        "module.playlist.meta.ResAndAdExposureConfig" to ConfigItem::class.java,
        "module.playlist.component.playlist.PLResourceGuideUIController\$a" to GuideLoader::class.java,
        "module.playlist.component.playlist.PLResourceGuideUIController" to Ranking::class.java,
        "music.biz.search.complex.data.SearchComplexResponse" to Results::class.java,
        "discovery.data.meta.block.DiscoveryBlock" to Page::class.java,
        "com.netease.luna.cm.container.Block" to Page::class.java, "dsl.container.data.MixContainerData" to Page::class.java,
        "meta.MyMusicResourceBean" to Resource::class.java, "meta.MyResourceDataList" to Resources::class.java,
        "mg2.g" to Mine::class.java, "fd0.j" to Link::class.java, "hm.c" to BannerWriter::class.java,
        "wm1.c" to Results::class.java,
        "ll.o" to Page::class.java, "is.a" to Page::class.java, "ll.k" to Requests::class.java,
        "discovery.view.model.DiscoveryDataState" to Page::class.java, "meta.OuterData" to Page::class.java,
    )
    private val loader = object : ClassLoader() {
        override fun loadClass(name: String) = classes[name.removePrefix("$HOST_CODE.")] ?: throw ClassNotFoundException(name)
    }
    private class Capture : SlimGates {
        var disabled = emptySet<Int>()
        val hits = mutableSetOf<String>()
        val drops = mutableMapOf<String, (Any) -> Boolean>()
        val filters = mutableMapOf<String, (Any?) -> Any?>()
        val edits = mutableMapOf<String, (Any?, List<Any?>) -> List<Any?>?>()
        val overrides = mutableMapOf<String, (Any?, List<Any?>) -> Any?>()
        val skips = mutableMapOf<String, (Any?, List<Any?>) -> Boolean>()
        override fun off(number: Int) = number in disabled
        override fun blocked(id: String, group: String, title: String, evidence: String): Boolean {
            assertFalse("private" in "$id$group$title$evidence")
            assertEquals(45, parentChoice(id))
            hits += id
            return off(45)
        }
        override fun dropResult(method: Method, drop: (Any) -> Boolean) { drops[method.name] = drop }
        override fun filterResult(method: Method, filter: (Any?) -> Any?) { filters[method.name] = filter }
        override fun replaceArgs(method: Method, intercept: (Any?, List<Any?>) -> List<Any?>?) {
            assertNull(edits.put(method.name, intercept))
        }
        override fun override(method: Method, intercept: (Any?, List<Any?>) -> Any?) { overrides[method.name] = intercept }
        override fun before(method: Method, intercept: (Any?, List<Any?>) -> Boolean) { skips[method.name] = intercept }
    }

    private fun install() = Capture().also {
        installHomeSlim(loader, it)
        installDrawerSlim(loader, it)
        installPromoSlim(loader, it)
    }

    @Test fun onlyKnownCommentExposuresAndLegacyPlacementCombinationsAreAds() {
        val gates = install()
        val drop = gates.drops.getValue("fromJsonObject")
        fun request(vararg ids: Int) = gates.overrides.getValue("A0")(null, listOf("private", null, ids, emptyMap<String, Any>()))
        assertFalse(drop(Exposure(11, Ad())))
        assertNull(request(131001, 130001, 130300))
        gates.disabled = setOf(45)
        assertFalse(drop(Exposure(11, null)))
        assertFalse(drop(Exposure(17, Ad())))
        assertTrue(drop(Exposure(11, Ad())))
        assertNull(request(131003, 130001, 130300))
        assertNull(request(0, 130210))
        assertNull(request(0, 130200, 130300))
        assertNull(request(130001))
        val first = request(131000, 130000, 130300) as SparseArray<*>
        assertEquals(0, first.size())
        assertNotSame(first, request(131000, 130000, 130300))
        assertEquals(0, (request(0, 130112, 130300) as SparseArray<*>).size())
        assertEquals(0, (request(0, 130213) as SparseArray<*>).size())
        assertEquals(setOf("promo.comment_request", "promo.comment_exposure"), gates.hits)
    }

    @Test fun preserveRefreshAndVideoArgumentsAndUseTheHostsEmptyAdBranches() {
        val gates = install()
        val daily = gates.edits.getValue("getData\$lambda-0")
        val refreshBanner = gates.overrides.getValue("x")
        val videos = gates.edits.getValue("setVideos")
        val original = listOf(listOf(Any()), Ad(), "private", true, false)
        val owner = Daily()
        val map = hashMapOf(30 to Ad())
        assertNull(videos(null, original))
        assertNull(daily(null, listOf(owner, true, map)))
        assertNull(refreshBanner(null, listOf(Page())))
        gates.disabled = setOf(45)
        assertEquals(emptyList<Any>(), refreshBanner(null, listOf(Page())))
        val filtered = videos(null, original)!!
        assertSame(original.first(), filtered.first())
        assertEquals(original.drop(2), filtered.drop(2))
        assertNull(filtered[1])
        assertNotNull(original[1])
        assertNull(videos(null, filtered))
        for (refresh in listOf(false, true)) {
            assertEquals(listOf(owner, refresh, null), daily(null, listOf(owner, refresh, map)))
            assertNull(daily(null, listOf(owner, refresh, null)))
            assertNull(daily(null, listOf(owner, refresh, hashMapOf<Int, Ad>())))
        }
        assertEquals(1, map.size)
        assertTrue(gates.drops.getValue("getSidebarAdItem")(Ad()))
        assertTrue(gates.drops.getValue("d")("private"))
        gates.disabled = emptySet()
        assertFalse(gates.drops.getValue("getSidebarAdItem")(Ad()))
        assertFalse(gates.drops.getValue("d")("private"))
    }

    @Test fun existingCarouselIsNotOverwrittenOrClearedByLinkedAd() {
        val gates = install()
        val rows = arrayListOf("music", "editorial")
        val args = listOf(rows)
        val fill = gates.skips.getValue("i")
        val replace = gates.overrides.getValue("a")
        val gallery = gates.overrides.getValue("h")
        gates.disabled = setOf(45)
        assertNull(replace(null, args))
        assertNull(gallery(null, args))
        assertFalse(fill(null, args))
        assertTrue(gates.hits.isEmpty())
        Link.a.banner = Ad()
        try {
            assertEquals(false, replace(null, args))
            assertEquals(false, gallery(null, args))
            assertTrue(fill(null, args))
            assertEquals(listOf("music", "editorial"), rows)
            assertEquals(setOf("promo.home_link"), gates.hits)
            gates.disabled = emptySet()
            assertFalse(fill(null, args))
            assertNull(replace(null, args))
        } finally {
            Link.a.banner = null
        }
    }

    @Test fun playlistAdWidgetRestoresOnlyItsOwnVisibilityOnRebind() {
        val gates = install()
        val widget = PlaylistWidget(RuntimeEnvironment.getApplication()).apply { visibility = View.INVISIBLE }
        fun bind(value: Any) = gates.skips.getValue("onBindData")(widget, listOf(hashMapOf("value" to value)))
        val ad = """{"showType":"AD","title":"private"}"""
        assertFalse(bind(ad))
        gates.disabled = setOf(45)
        assertTrue(bind(ad))
        assertTrue(bind(mapOf("showType" to "AD")))
        assertEquals(View.GONE, widget.visibility)
        assertFalse(bind("not-json"))
        assertEquals(View.INVISIBLE, widget.visibility)
        assertFalse(bind(mapOf("other" to "AD")))
        assertTrue(bind(ad))
        widget.visibility = View.VISIBLE
        assertFalse(bind(mapOf("showType" to "SONG")))
        assertEquals(View.VISIBLE, widget.visibility)
        assertTrue(bind(ad))
        gates.disabled = emptySet()
        assertFalse(bind(ad))
        assertEquals(View.VISIBLE, widget.visibility)
    }

    @Test fun preserveOrdinaryPlaylistGuidesAndRankingResourcesWithoutMutatingCache() {
        val gates = install()
        val config = gates.filters.getValue("b")
        val ad = ConfigItem(isAd = true, isValid = true)
        val guide = ConfigItem(isValid = true)
        val ranking = gates.filters.getValue("g")
        val slide = JSONObject().put("showType", "SONG").put("name", "private")
        val rows = JSONArray().put(JSONObject().put("showType", "AD")).put(slide).put(JSONObject.NULL)
        val data = JSONObject().put("adResource", JSONObject()).put("commonResourceList", rows).put("extra", 4)
        val response = JSONObject().put("code", 200).put("data", data).put("xHeaderTraceId", "private")
        assertSame(ad, config(ad))
        assertSame(response, ranking(response))
        gates.disabled = setOf(45)
        assertSame(guide, config(guide))
        assertFalse((config(ad) as ConfigItem).isValid)
        assertTrue(ad.isAd && ad.isValid)
        val filtered = ranking(response) as JSONObject
        val kept = filtered.getJSONObject("data")
        assertEquals("private", filtered.getString("xHeaderTraceId"))
        assertFalse(kept.has("adResource"))
        assertEquals(4, kept.getInt("extra"))
        assertSame(slide, kept.getJSONArray("commonResourceList").get(0))
        assertTrue(kept.getJSONArray("commonResourceList").isNull(1))
        assertSame(filtered, ranking(filtered))
        assertTrue(data.has("adResource"))
        assertEquals(3, rows.length())
        response.put("code", 500)
        assertSame(response, ranking(response))
    }

    @Test fun newAndOldParsersShareOneSearchFilterAndIgnoreUnrelatedNames() {
        fun block(type: String) = JSONObject().put("blockCode", "search_block_$type")
        val song = block("song").put("title", "private").put("ad", JSONObject())
        val unknown = block("ad_other")
        val rows = JSONArray().put(song).put(block("ad")).put(unknown).put(block("video"))
        val args = listOf(rows, "private", null, "private")
        for ((current, legacy) in listOf("wm1.c" to "ln1.c", "ll.o" to "tl.o", "is.a" to "qs.a", "fd0.j" to "pd0.j")) {
            classes[legacy] = classes.getValue(current)
        }
        val newer = install()
        for (name in listOf("wm1.c", "ll.o", "is.a", "fd0.j")) classes[name] = Any::class.java
        for (gates in listOf(newer, install())) {
            assertTrue(gates.edits.keys.containsAll(setOf("b", "h", "n")))
            assertTrue(gates.drops.containsKey("d"))
            val parse = gates.edits.getValue("b")
            assertNull(parse(null, args))
            gates.disabled = setOf(45, 27)
            val next = parse(null, args)!!
            assertEquals(args.drop(1), next.drop(1))
            val kept = next[0] as JSONArray
            assertEquals(2, kept.length())
            assertSame(song, kept[0])
            assertSame(unknown, kept[1])
            assertEquals(4, rows.length())
            assertEquals(setOf("promo.search_result"), gates.hits)
            assertNull(parse(null, listOf(rows)))
        }
    }

    @Test fun newMinePublisherClearsAdOnlyAndKeepsUnknownResources() {
        val gates = install()
        val publish = gates.edits.getValue("d3")
        val ad = Resource("MINE_BANNER_ADVERTISEMENT")
        val keep = Resource("private")
        val source = Resources(listOf(ad, keep))
        assertNull(publish(null, listOf(source)))
        gates.disabled = setOf(45)
        assertEquals(listOf(keep), (publish(null, listOf(source))!!.single() as Resources).resourceData)
        assertEquals(2, source.resourceData.size)
        assertTrue((publish(null, listOf(Resources(listOf(ad))))!!.single() as Resources).resourceData.isEmpty())
    }
}
