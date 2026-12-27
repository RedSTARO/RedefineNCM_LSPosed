package com.redstar.redefinencm

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-port-mdpi")
class SlimGatesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = SlimStore(context, hardSlim = false)
    private val hooks = mutableMapOf<String, XposedInterface.Hooker>()
    private val gates = HookGates(store) { method, hook -> hooks[method.name] = hook }

    class Host {
        fun load() = Unit
        fun request(show: Boolean, text: String) = if (show) text else ""
        fun enabled() = true
        fun list() = listOf("music", "video")
    }

    private fun invoke(name: String, args: List<Any?> = emptyList(), body: (List<Any?>) -> Any?): Any? {
        val type = XposedInterface.Chain::class.java
        val chain = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, params ->
            when (method.name) {
                "getArgs" -> args
                "getThisObject" -> null
                "proceed" -> body((params?.singleOrNull() as? Array<*>)?.toList() ?: args)
                else -> error(method.name)
            }
        } as XposedInterface.Chain
        return hooks.getValue(name).intercept(chain)
    }

    @Test fun switchesPersistSeparatelyAndHistoryIsNotPresentedAsFresh() {
        assertTrue(store.entries.value.isEmpty())
        fun hit(target: SlimStore) = target.record("home.live", "首页", "直播推荐", "模块：HOME_LIVE")
        assertFalse(hit(store))
        store.setBlocked("home.live", true)
        assertTrue(hit(store))
        assertFalse(store.record("home.video", "首页", "视频", "视频推荐"))
        assertFalse(store.record("home.bad/id", "首页", "坏键", "x"))
        val restarted = SlimStore(context, hardSlim = false)
        assertEquals(2, restarted.entries.value.size)
        assertFalse(restarted.entries.value.any { it.seen })
        assertTrue(hit(restarted))
        val entry = restarted.entries.value.single { it.seen }
        assertTrue(entry.matches("直播 home-live"))
        assertFalse(entry.matches("视频"))
        restarted.reset()
        assertFalse(hit(SlimStore(context, hardSlim = false)))
    }

    @Test fun fixedRulesOverrideHistoryAndResetWithoutChangingNormalPreferences() {
        fun SlimStore.hit(id: String) = record(id, "测试", "入口", "类型")
        assertFalse(store.hit("home.mlog"))
        val slim = SlimStore(context, hardSlim = true)
        assertTrue(slim.entries.value.isEmpty())
        for (id in listOf("promo.cold_request", "promo.warm_splash", "web.ad_preload", "search.start_ad",
            "player.ad_bubble", "player.live_bubble", "home.mlog", "home.video", "home.live", "home.promotion",
            "drawer.mlog", "drawer.live", "mine.banner", "mine.video_live", "mine.mlog")) {
            assertTrue(id, slim.hit(id))
            slim.setBlocked(id, false)
            slim.reset()
            assertTrue(id, slim.hit(id))
        }
        assertTrue(slim.entries.value.isEmpty())
        assertFalse(slim.hit("home.circle"))
        assertFalse(slim.hit("mine.follow"))
        assertFalse(SlimStore(context, hardSlim = false).hit("home.mlog"))
        assertEquals(BuildConfig.HARD_SLIM, SlimStore(context).hit("home.mlog"))
    }

    @Test fun skipsBeforeLoadNotAfterAndDoesNotReplayExceptions() {
        gates.before(Host::class.java.getMethod("load")) { _, _ -> gates.blocked("home.live", "首页", "直播", "LIVE") }
        var calls = 0
        fun run() = invoke("load") { calls++; null }
        run()
        store.setBlocked("home.live", true)
        run()
        assertEquals(1, calls)
        store.setBlocked("home.live", false)
        val failure = IllegalStateException("host")
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            invoke("load") { calls++; throw failure }
        })
        assertEquals(2, calls)
    }

    @Test fun signatureAndFailureGuardsPreserveOriginalCall() {
        val host = Host::class.java
        gates.override(host.getMethod("enabled")) { _, _ -> false }
        assertEquals(false, invoke("enabled") { error("should not run") })
        var replacement: List<Any?>? = listOf(false, "music")
        gates.replaceArgs(host.getMethod("request", Boolean::class.javaPrimitiveType, String::class.java)) { _, _ -> replacement }
        val args = listOf(true, "music")
        assertEquals(replacement, invoke("request", args) { it })
        replacement = listOf("wrong", "music")
        assertSame(args, invoke("request", args) { it })
        gates.filterResult(host.getMethod("list")) { error("bad adapter") }
        val data = Host().list()
        assertSame(data, invoke("list") { data })
    }

    @Test fun explicitNullResultIsOptInAndNeverReplaysTheHost() {
        val host = Host::class.java
        gates.dropResult(host.getMethod("enabled")) { true }
        assertFalse(hooks.containsKey("enabled"))
        val data = Host().list()
        var calls = 0
        var checks = 0
        gates.dropResult(host.getMethod("list")) {
            checks++
            if (it !== data) error("unrecognized")
            gates.blocked("promo.sidebar_card", "商业推广", "侧栏内嵌广告", "VipItem.getSidebarAdItem")
        }
        fun run(value: Any?) = invoke("list") { calls++; value }
        assertSame(data, run(data))
        store.setChoice(45, true)
        assertNull(run(data))
        assertNull(run(null))
        val unknown = listOf("unknown")
        assertSame(unknown, run(unknown))
        store.reset()
        assertSame(data, run(data))
        val failure = IllegalStateException("host")
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            invoke("list") { calls++; throw failure }
        })
        assertEquals(6, calls)
        assertEquals(4, checks)
    }

    @Test fun allChoicesAreIndependentPersistentAndResettableBeforeDiscovery() {
        assertEquals((1..60).toList(), slimChoices.map { it.number })
        for (choice in slimChoices) {
            assertFalse(gates.off(choice.number))
            store.setBlocked(choice.id, true)
            assertEquals(setOf(choice.number), store.disabledChoices.value)
            assertTrue(gates.off(choice.number))
            assertTrue(SlimStore(context, false).off(choice.number))
            store.setBlocked(choice.id, false)
        }
        store.setChoice(45, true)
        assertTrue(gates.blocked("promo.cold_request", "广告", "开屏", "请求"))
        assertFalse(gates.blocked("home.live", "首页", "直播", "LIVE"))
        store.reset()
        assertFalse(SlimStore(context, false).off(45))
        assertFalse(gates.blocked("promo.cold_request", "广告", "开屏", "请求"))
    }

    @Test fun parentBlockSurvivesDuplicateDiscoveryAndCatalogueLimits() {
        store.setChoice(45, true)
        var reports = 0
        store.onDiscovery = { reports++ }
        repeat(3) { assertTrue(gates.promo("daily_header", "日推广告", "AdDataProcess")) }
        assertEquals(1, reports)
        assertTrue(store.entries.value.single().seen)
        assertFalse(store.entries.value.single().blocked)
        assertTrue(gates.promo("daily_header", "日推广告", "long".repeat(40)))
        val edit = SlimStore.preferences(context).edit()
        repeat(SlimStore.LIMIT) { edit.putString("item:home.test$it", "首页\n测试\n入口") }
        edit.apply()
        val full = SlimStore(context, false)
        assertEquals(SlimStore.LIMIT, full.entries.value.size)
        assertTrue(full.record("promo.comment_exposure", "商业推广", "评论广告位", "CommentExposure"))
        assertFalse(full.entries.value.any { it.id == "promo.comment_exposure" })
    }

    @Test fun bottomChoicesAreFrozenUntilRestartAndDoNotRewriteTheEditorRule() {
        val tabs = listOf(BottomTab("main", "首页"), BottomTab("search", "搜索"),
            BottomTab("social", "笔记"), BottomTab("mine", "我的"))
        fun visible(s: SlimStore) = s.bottomTabs.filter(tabs) { it as BottomTab }
        store.setChoice(15, true)
        assertSame(tabs, visible(store))
        assertEquals(tabs.filterNot { it.id == "social" }, visible(SlimStore(context, false)))
        store.setChoice(19, true)
        assertEquals(tabs.filter { it.required }, visible(SlimStore(context, false)))
        store.reset()
        assertSame(tabs, visible(SlimStore(context, false)))
    }

    @Test fun afterRunsOnceAndPreservesOriginalResultAndFailure() {
        var calls = 0
        gates.after(Host::class.java.getMethod("enabled")) { _, _ -> calls++; error("adapter") }
        assertEquals(true, invoke("enabled") { true })
        val failure = IllegalArgumentException("original")
        assertSame(failure, assertThrows(IllegalArgumentException::class.java) {
            invoke("enabled") { throw failure }
        })
        assertEquals(1, calls)
    }

    @Test fun reloadUpdatesBothLevelsWithoutForgettingProcessHits() {
        fun hit() = gates.blocked("home.live", "首页", "直播推荐", "模块：LIVE")
        assertFalse(hit())
        SlimStore.preferences(context).edit().putBoolean("off:choice.01", true)
            .putBoolean("off:home.live", true).apply()
        store.reload()
        assertTrue(store.entries.value.single().seen)
        assertTrue(gates.off(1))
        assertTrue(hit())
        SlimStore.preferences(context).edit().remove("off:choice.01").remove("off:home.live").apply()
        store.reload()
        assertFalse(gates.off(1))
        assertFalse(hit())
    }
}
