package com.redstar.redefinencm

import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.os.Bundle
import com.redstar.settings.decodePage
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsSyncTest {
    private val module = RuntimeEnvironment.getApplication()
    private val host = object : ContextWrapper(module) {
        override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("host-$name", mode)
    }
    private val source = SettingsSnapshot(module)
    private val target = SettingsSnapshot(host)
    private val tabs = listOf(BottomTab("main", "首页"), BottomTab("look", "直播"), BottomTab("mine", "我的"))
    private fun page() = decodePage(ncmPage(module, true).json())
    private fun row(key: String) = page().rows.single { it.key == key }
    private fun update(key: String, value: String) = ncmPage(module, true).update(key, value)
    private fun sync(store: SlimStore) {
        target.applyToHost(source.read())
        store.reload()
        source.acceptReport(target.report(store, source.revision))
    }

    @Test fun preMigrationChangesAreSparseAndLaterReportsCannotOverrideUserEdits() {
        val old = Options(floatingDock = true, roman = true, netease = false, blockLyricSwipe = false)
        old.save(host)
        val store = SlimStore(host, false)
        store.setChoice(23, true)
        store.record("home.live", "首页推荐", "直播推荐", "栏目匹配词：直播")
        store.setBlocked("home.live", true)
        store.bottomTabs.filter(tabs) { it as BottomTab }
        store.bottomTabs.select("look", true)
        val stale = target.report(store, 0)
        assertEquals("等待首次同步", page().status)
        assertFalse(page().statusConfirmed)
        update("motion", "false")
        assertFalse(source.read().containsKey("netease"))
        sync(store)
        assertEquals(old.copy(motion = false), Options.load(host))
        assertEquals(Options.load(host), Options.load(module))
        assertEquals("false", row("choice.23").value)
        assertEquals("false", row("home.live").value)
        assertEquals("true", row("tab:look").value)
        assertEquals("网易云已读取设置", page().status)
        assertTrue(page().statusConfirmed)
        update("home.live", "true")
        update("choice.23", "true")
        update("floatingDock", "false")
        source.acceptReport(stale)
        assertNotEquals(source.revision, source.received)
        assertFalse(page().statusConfirmed)
        sync(store)
        assertFalse(store.off(23))
        assertFalse(store.record("home.live", "首页推荐", "直播推荐", "栏目匹配词：直播"))
        assertFalse(Options.load(host).floatingDock)
    }

    @Test fun everyOptionAndAllSixtyRulesFeedTheRealHostWithoutWritingOtherPreferences() {
        val defaults = Options()
        val store = SlimStore(host, false)
        sync(store)
        for ((key, value) in defaults.values()) {
            assertEquals(value.toString(), row(key).value)
            update(key, (!value).toString())
            sync(store)
            assertEquals(!value, Options.load(host).values()[key])
            update(key, value.toString())
        }
        assertEquals(60, page().rows.count { it.key.startsWith("choice.") })
        for (rule in slimChoices) update(rule.id, "false")
        sync(store)
        assertEquals((1..60).toSet(), store.disabledChoices.value)
        update("slim.disabledOnly", "true")
        update("choice.12", "true")
        assertFalse(page().rows.any { it.key == "choice.12" })
        update("reset.slim", "reset")
        sync(store)
        assertTrue(store.disabledChoices.value.isEmpty())
        assertEquals(60, page().rows.count { it.key.startsWith("choice.") })
        update("player", "false")
        assertFalse(row("lyrics").enabled)
        assertThrows(IllegalArgumentException::class.java) { update("lyrics", "false") }
        assertThrows(IllegalArgumentException::class.java) { update("arbitrary", "true") }
        assertThrows(IllegalArgumentException::class.java) { update("motion", "notBoolean") }
    }

    @Test fun blockedAdPlacementsAreReportedWithoutChangingChildPreferences() {
        val store = SlimStore(host, false)
        val ad = "promo.daily_header"
        fun hit() = store.record(ad, "商业推广", "日推广告", "AdDataProcess")
        update("choice.45", "false")
        sync(store)
        assertTrue(hit())
        sync(store)
        assertEquals(setOf(ad), source.seen)
        assertEquals("true", row(ad).value)
        assertTrue(row(ad).summary.contains("最近一次运行命中"))
        assertTrue(row(ad).summary.contains("受第 45 项限制"))
        assertFalse(source.read().containsKey("off:$ad"))
        update("choice.45", "true")
        sync(store)
        assertFalse(hit())
        update(ad, "false")
        sync(store)
        assertTrue(hit())
        sync(SlimStore(host, false))
        assertTrue(row(ad).summary.contains("历史命中"))
    }

    @Test fun tabsUseActualOrderAndDoNotChangeTheRunningPager() {
        val store = SlimStore(host, false)
        assertFalse(row("tabs.mode").enabled)
        store.bottomTabs.filter(tabs) { it as BottomTab }
        sync(store)
        assertFalse(row("tab:main").enabled)
        assertFalse(row("tab:mine").enabled)
        assertThrows(IllegalArgumentException::class.java) { update("tab:main", "true") }
        update("tab:look", "true")
        update("tabs.mode", "allow")
        assertEquals("false", row("tab:look").value)
        assertEquals("true", row("tab:main").value)
        sync(store)
        assertSame(tabs, store.bottomTabs.filter(tabs) { it as BottomTab })
        assertEquals(tabs.filter { it.required }, BottomTabs(host).filter(tabs) { it as BottomTab })
        update("reset.tabs", "reset")
        sync(store)
        assertSame(tabs, BottomTabs(host).filter(tabs) { it as BottomTab })
    }

    @Test fun explicitResetsBeforeMigrationRestoreDefaultsOnlyForTheChosenGroup() {
        Options(lyrics = false, floatingDock = true, netease = false).save(host)
        val store = SlimStore(host, false)
        store.setChoice(60, true)
        store.record("mine.shop", "我的", "商城", "商城入口")
        store.setBlocked("mine.shop", true)
        store.bottomTabs.filter(tabs) { it as BottomTab }
        store.bottomTabs.select("look", true)
        update("reset.player", "reset")
        update("reset.slim", "reset")
        update("reset.tabs", "reset")
        sync(store)
        assertEquals(Options(floatingDock = true), Options.load(host))
        assertFalse(store.off(60))
        assertFalse(store.entries.value.single().blocked)
        assertEquals(TabRule(), BottomTabs(host).editor.value.rule)
        assertEquals("true", row("floatingDock").value)
    }

    @Test fun onlyBoundedValuesCrossTheBridgeAndNoManagerKeysReachTheHost() {
        assertFalse(grantHostAccess(module))
        assertFalse(decodePage(ncmPage(module, false).json()).status.contains("已读取"))
        val provider = Robolectric.setupContentProvider(HostSettingsProvider::class.java, settingsUri.authority!!)
        for (method in listOf("read", "write", "report")) {
            assertThrows(SecurityException::class.java) { provider.call(method, "player", Bundle()) }
        }
        val report = target.report(SlimStore(host), 0).apply {
            putBoolean("redstar.launcher", false)
            putBoolean("off:not_a_rule", true)
            putString("player", "false")
            putString("tabs", "[[\"/invalid\",\"no\"]]")
            getBundle("items")!!.apply {
                putString("choice.01", "a\nb\nc")
                putString("unrelated.id", "a\nb\nc")
                putString("home.bad", "a\n${"x".repeat(65)}\nc")
            }
        }
        source.acceptReport(report)
        assertTrue(SlimStore(module).entries.value.isEmpty())
        assertFalse(row("tabs.mode").enabled)
        assertEquals(setOf("revision", "resetSlim"), source.read().keySet())
        val invalid = Bundle(report).apply { putLong("revision", 500) }
        assertThrows(IllegalArgumentException::class.java) { source.acceptReport(invalid) }
        assertEquals(0L, source.received)
    }

    @Test fun cleanupOnlyRetiresTheOldModuleShortcut() {
        val manager = requireNotNull(host.getSystemService(ShortcutManager::class.java))
        val owner = host.packageName
        fun shortcut(id: String, action: String) = ShortcutInfo.Builder(host, id)
            .setShortLabel("测试").setIntent(Intent(action).setComponent(ComponentName(owner, "Launcher"))).build()
        val id = "redefinencm.settings"
        val action = "$owner.REDEFINE_SETTINGS"
        assertTrue(manager.setDynamicShortcuts(listOf(shortcut("music", action), shortcut(id, "unrelated"))))
        removeLegacyShortcut(host)
        assertEquals(2, manager.dynamicShortcuts.size)
        assertTrue(manager.setDynamicShortcuts(listOf(shortcut("music", action), shortcut(id, action))))
        repeat(2) { removeLegacyShortcut(host) }
        assertEquals(listOf("music"), manager.dynamicShortcuts.filter { it.isEnabled }.map { it.id })
    }
}
