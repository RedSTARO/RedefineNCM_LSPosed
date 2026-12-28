package com.redstar.redefinencm

import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerSlimTest {
    enum class Kind { VIP, DYNAMIC_ITEM, GROUP, STORE, MESSAGE, SETTING, LOGOUT, MY_ORDER, CLOCK_PLAY, ALARM_CLOCK }
    class Row(val enumType: Kind, val group: Int, val data: Any? = null)
    class Entry(val entry: Dynamic)
    class Dynamic(val name: String)
    class Response(val code: Int, val data: List<Row>)
    class Ball(val code: String, val name: String)
    class Primary
    class Resource(val resourceType: String)
    class Resources(val resourceData: List<Resource>)
    class Area(val dragonBalls: List<Ball>, val resourceData: List<Resource>, val addMiniProgram: Ball?,
               val primaryEntrance: Primary?, val hideAppSize: Int)
    class Page
    @Suppress("UNUSED_PARAMETER")
    class Model {
        private fun M1(page: Page) = arrayListOf<Any>()
        fun N1(rows: ArrayList<Any>) = rows
        private fun s3(area: Area) {}
        fun B3(resources: Resources) {}
        fun u2(): Resources? = null
    }
    class NewPage
    @Suppress("UNUSED_PARAMETER")
    class NewModel {
        private fun o1(page: NewPage) = arrayListOf<Any>()
        fun p1(rows: ArrayList<Any>) = rows
        private fun U2(area: Area) {}
        fun S3(area: Area) {} // Changes the repository, not the presentation.
    }
    @Suppress("UNUSED_PARAMETER")
    class IncompleteModel {
        private fun o1(page: NewPage) = arrayListOf<Any>()
        fun p1(rows: ArrayList<Any>) = rows
        private fun U2(area: Area) = true
    }

    private val loader = object : ClassLoader() {
        override fun loadClass(name: String): Class<*> = when (name.substringAfterLast('.')) {
            "AccountItem" -> Row::class.java
            "MainDrawer\$DrawerItemEnum" -> Kind::class.java
            "MainDrawerDynamicItem" -> Dynamic::class.java
            "Entry" -> Entry::class.java
            "j" -> Response::class.java
            "g" -> Model::class.java
            "d" -> Page::class.java
            "MyMusicDragonBallArea" -> Area::class.java
            "MyMusicDragonBall" -> Ball::class.java
            "PrimaryEntrance" -> Primary::class.java
            "MyResourceDataList" -> Resources::class.java
            "MyMusicResourceBean" -> Resource::class.java
            else -> throw ClassNotFoundException(name)
        }
    }
    private val off = mutableSetOf<String>()
    private val hits = mutableMapOf<String, String>()
    private val updates = mutableMapOf<String, (Any?, List<Any?>) -> List<Any?>?>()
    private lateinit var drawer: (Any?) -> Any?

    private fun install(host: ClassLoader) {
        updates.clear()
        installDrawerSlim(host, object : SlimGates {
            override fun blocked(id: String, group: String, title: String, evidence: String): Boolean {
                hits[id] = evidence
                return id in off
            }
            override fun filterResult(method: Method, filter: (Any?) -> Any?) { drawer = filter }
            override fun replaceArgs(method: Method, intercept: (Any?, List<Any?>) -> List<Any?>?) {
                updates[method.name] = intercept
            }
        })
    }

    init { install(loader) }

    private fun withNewShortcuts(model: Class<*>, legacy: Boolean = false) = object : ClassLoader() {
        override fun loadClass(name: String): Class<*> = when (name) {
            "mg2.g" -> model
            "va2.d" -> NewPage::class.java
            "ui2.g" -> if (legacy) Model::class.java else throw ClassNotFoundException(name)
            else -> loader.loadClass(name)
        }
    }

    @Test fun deviceToolsDoNotRemoveAlarmOrBluetoothPrivacyControls() {
        val alarm = Row(Kind.ALARM_CLOCK, 2)
        val timer = Row(Kind.CLOCK_PLAY, 2)
        val bluetooth = Row(Kind.DYNAMIC_ITEM, 1, Entry(Dynamic("蓝牙设备")))
        val privacy = Row(Kind.DYNAMIC_ITEM, 3, Entry(Dynamic("蓝牙设备")))
        val source = listOf(alarm, timer, bluetooth, privacy)
        assertSame(source, drawer(source))
        off += hits.keys.filter { parentChoice(it) == 60 }
        assertEquals(listOf(alarm, privacy), drawer(source))
        off.clear()
        assertSame(source, drawer(source))
    }

    @Test fun drawerIsOptInAndNeverReadsPrivacyOrOrdersAsBusinessRows() {
        val menu = Entry(Dynamic("直播中心 · 私人内容"))
        val vip = Row(Kind.VIP, 0)
        val header = Row(Kind.GROUP, 1)
        val live = Row(Kind.DYNAMIC_ITEM, 1, menu)
        val privacy = Row(Kind.DYNAMIC_ITEM, 3, menu)
        val settings = Row(Kind.SETTING, 2)
        val orders = Row(Kind.MY_ORDER, 2, menu)
        val logout = Row(Kind.LOGOUT, 3)
        val source = listOf(vip, header, live, settings, orders, privacy, logout)
        assertSame(source, drawer(source))
        assertEquals(setOf("drawer.vip", "drawer.live"), hits.keys)
        assertEquals("入口匹配词：直播", hits["drawer.live"])
        off += "drawer.live"
        assertEquals(listOf(vip, settings, orders, privacy, logout), drawer(source))
        assertEquals(7, source.size)
        off.clear()
        assertSame(source, drawer(source))
    }

    @Test fun drawerRetainsPartiallyFilteredHeaderAndIgnoresUnknownStructures() {
        val header = Row(Kind.GROUP, 1)
        val shop = Row(Kind.STORE, 1)
        val protected = Row(Kind.DYNAMIC_ITEM, 1, Entry(Dynamic("直播隐私设置")))
        off += "drawer.shop"
        assertEquals(listOf(header, protected), drawer(listOf(header, shop, protected)))
        assertEquals(setOf("drawer.shop"), hits.keys)
        val changed = listOf(shop, Any())
        assertSame(changed, drawer(changed))
    }

    @Test fun shortcutProjectionPreservesPlaylistAndMetadataOnInitialAndIncrementalLoads() {
        val bought = Ball("BOUGHT", "我的直播")
        val follow = Ball("FOLLOW", "关注")
        val live = Ball("unknown", "我的 直播")
        val source = Area(listOf(bought, follow, live), emptyList(), null, Primary(), 3)
        val playlist = Any()
        val header = arrayListOf(playlist, source)
        fun initial() = updates.getValue("N1")(null, listOf(header))?.single() as? ArrayList<*>
        assertNull(initial())
        assertEquals(setOf("mine.follow", "mine.live"), hits.keys)
        off += setOf("mine.live", "drawer.follow")
        val filtered = initial()!!
        assertSame(playlist, filtered.first())
        val next = filtered.last() as Area
        assertNotSame(source, next)
        assertEquals(listOf(bought, follow), next.dragonBalls)
        assertSame(source.primaryEntrance, next.primaryEntrance)
        assertEquals(3, next.hideAppSize)
        val refresh = updates.getValue("s3")(null, listOf(source))!!.single() as Area
        assertEquals(next.dragonBalls, refresh.dragonBalls)
        assertEquals(3, source.dragonBalls.size)
        assertSame(source, header.last())
    }

    @Test fun newShortcutsApplyToHeadersAndLiveDataWithoutTouchingTheRepository() {
        install(withNewShortcuts(NewModel::class.java))
        assertEquals(setOf("p1", "U2"), updates.keys)
        val bought = Ball("BOUGHT", "会员")
        val cloud = Ball("PRIVATE_CLOUD", "私人云盘")
        val source = Area(listOf(bought, Ball("VIP", "会员"), cloud), emptyList(), null, Primary(), 2)
        val playlist = Any()
        val header = arrayListOf(playlist, source)
        val initial = updates.getValue("p1")
        val refresh = updates.getValue("U2")
        assertNull(initial(null, listOf(header)))
        off += "mine.vip"
        val next = initial(null, listOf(header))!!.single() as ArrayList<*>
        assertSame(playlist, next.first())
        assertSame(source, header.last())
        assertEquals(listOf(bought, cloud), (next.last() as Area).dragonBalls)
        assertEquals(listOf(bought, cloud), (refresh(null, listOf(source))!!.single() as Area).dragonBalls)
        assertEquals(3, source.dragonBalls.size)
        off.clear()
        assertNull(refresh(null, listOf(source)))
    }

    @Test fun incompleteNewFamilyCannotLeaveAHalfBoundHeaderOrMixVersions() {
        install(withNewShortcuts(IncompleteModel::class.java))
        assertTrue(updates.isEmpty())
        install(withNewShortcuts(IncompleteModel::class.java, legacy = true))
        assertEquals(setOf("N1", "s3", "B3"), updates.keys)
    }

    @Test fun bannerRefreshDistinguishesTypesAndCanClearTheEntirePreviousCard() {
        val banner = Resource("memberBanner")
        val audio = Resource("listenLive")
        val unknown = Resource("unrecognized")
        fun update(vararg rows: Resource) = updates.getValue("B3")(null, listOf(Resources(rows.toList())))
            ?.single() as? Resources
        assertNull(update(banner, audio, unknown))
        off += "mine.vip_banner"
        assertEquals(listOf(audio, unknown), update(banner, audio, unknown)!!.resourceData)
        assertTrue(update(banner)!!.resourceData.isEmpty())
        assertEquals(setOf("mine.vip_banner", "mine.audio_live"), hits.keys)
    }
}
