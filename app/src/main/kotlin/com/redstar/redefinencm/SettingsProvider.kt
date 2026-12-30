package com.redstar.redefinencm

import android.content.Context
import com.redstar.adaptive.WindowSession
import com.redstar.settings.ModuleProvider
import com.redstar.settings.SettingsPage

class SettingsProvider : ModuleProvider() {
    override fun settings(context: Context): SettingsPage = ncmPage(context, grantHostAccess(context))
}

internal fun ncmPage(context: Context, granted: Boolean): SettingsPage = synchronized(SettingsSnapshot::class.java) {
    val snapshot = SettingsSnapshot(context)
    val options = Options.load(context)
    val store = SlimStore(context)
    val disabled = store.disabledChoices.value
    val seen = snapshot.seen
    val rows = buildList {
        if (!store.hardSlim) addAll(slimChoices.map { it.row(it.number in disabled) })
        addAll(store.entries.value.map { it.copy(group = "细项 · ${it.group}", seen = it.id in seen) })
    }
    val status = when {
        !granted -> "未连接官方网易云音乐"
        snapshot.received < 0 -> "等待首次同步"
        snapshot.received != snapshot.revision -> "已保存，等待网易云读取"
        else -> "网易云已读取设置"
    }
    val summary = when {
        !granted -> "请安装官方网易云音乐，再刷新本页。当前修改仅保存在模块中。"
        snapshot.received < 0 -> "请在 LSPosed 中启用模块，重启网易云音乐后回到这里刷新。尚未同步的旧设置不会被其他开关覆盖。"
        snapshot.received != snapshot.revision -> "打开网易云音乐后返回刷新。若没有应答，请先打开 RedefineNCM 或允许它自启动。"
        else -> "已停用 ${rows.count { it.blocked }} 项，部分修改需重启应用"
    }
    fun save(change: () -> Unit) {
        synchronized(SettingsSnapshot::class.java) {
            change()
            snapshot.changed()
        }
        // Delivery is asynchronous. Do not claim success until the host acknowledges this revision.
        runCatching { context.contentResolver.notifyChange(settingsUri, null, 0) }.getOrNull()
    }
    fun option(key: String, value: Boolean) = save {
        Options.preferences(context).edit().putBoolean(key, value).apply()
    }
    val received = granted && snapshot.received >= 0 && snapshot.received == snapshot.revision
    SettingsPage(summary = summary, status = status, statusConfirmed = received, guide = """
        在 LSPosed 中启用模块，作用域仅选官方网易云音乐。先打开 RedefineNCM，再启动网易云音乐并回到这里刷新。首次同步会导入未修改的旧设置。

        若同步没有应答，请检查作用域。在 HyperOS 上可允许 RedefineNCM 自启动，或先从桌面打开它，再启动网易云音乐。

        歌词优先使用本地或原播放器已加载的内容。联网查词只发送歌曲 ID，不携带登录凭证。关闭两个在线来源可只用本地歌词。

        精简开关打开表示允许加载，关闭会拦截已适配的入口。细项和底栏名单还受上级开关限制。已打开的页面请重新进入，底栏和启动任务需重启网易云音乐。
    """.trimIndent()) {
        toggle(Options.ADAPTIVE, "屏幕与布局", "折叠屏与横屏适配", options.adaptive,
            "跟随系统旋转，首页和子页面按窗口宽度调整。新版播放页可单独开关。") { option(Options.ADAPTIVE, it) }
        toggle(WindowSession.LANDSCAPE, "屏幕与布局", "固定横屏", options.landscape,
            "只影响网易云音乐，不修改系统旋转设置。分屏和窗口模式按实际尺寸排版。", options.adaptive) {
            option(WindowSession.LANDSCAPE, it)
        }
        toggle("player", "播放页", "新版播放页", options.player, "关闭后使用网易云音乐原播放页") { option("player", it) }
        toggle("motion", "播放页", "播放动效", options.motion, "同时遵循系统的减少动态效果设置") { option("motion", it) }
        toggle("lyrics", "歌词", "AMLL 歌词", options.lyrics,
            if (options.player) "逐字高亮、点按跳转与横屏双栏" else "需先开启新版播放页", options.player) {
            option("lyrics", it)
        }
        toggle(Options.BLOCK_LYRIC_SWIPE, "歌词", "屏蔽上滑打开歌词", options.blockLyricSwipe,
            "仍可点封面或歌词按钮进入全屏歌词") { option(Options.BLOCK_LYRIC_SWIPE, it) }
        val words = options.player && options.lyrics
        toggle("netease", "歌词", "网易云歌词", options.netease, "向网易云音乐发送歌曲 ID 获取歌词", words) {
            option("netease", it)
        }
        toggle("ttml", "歌词", "优先使用社区 TTML", options.ttml,
            "本地无歌词时查 GitHub AMLL 歌词库，未命中或超时再按设置尝试网易云歌词", words) { option("ttml", it) }
        toggle("translations", "歌词", "译文", options.translations, enabled = words) { option("translations", it) }
        toggle("roman", "歌词", "罗马音", options.roman, enabled = words) { option("roman", it) }
        toggle(Options.FLOATING_DOCK, "浏览页", "悬浮底栏", options.floatingDock,
            "保留原导航和播放条；宽屏点按左右半边可换位，未适配的布局保持原样") { option(Options.FLOATING_DOCK, it) }

        val blockedOnly = snapshot.disabledOnly
        toggle("slim.disabledOnly", "网易云精简", "只看已停用", blockedOnly,
            "共 ${rows.size} 项，已停用 ${rows.count { it.blocked }} 项。关闭项目会拦截对应入口，重新进入页面后生效。") {
            snapshot.setFilter(it)
        }
        if (store.hardSlim) note("网易云精简", "精简版", "已固定移除的广告、短视频和直播入口无法通过重置恢复。")
        if (store.entries.value.isEmpty()) note("网易云精简", "尚未识别细项", "浏览首页、侧边栏或搜索页后返回刷新。")

        val tabs = store.bottomTabs
        val model = tabs.editor.value
        val allow = model.rule.allowList
        choice("tabs.mode", "底栏编辑", "名单模式", if (allow) "allow" else "deny",
            linkedMapOf("deny" to "黑名单", "allow" to "白名单"), when {
                model.tabs.isEmpty() -> "尚未识别底栏，请打开网易云音乐首页后返回刷新。"
                allow -> "勾选要保留的标签，新标签默认隐藏。"
                else -> "勾选要移除的标签，新标签默认显示。"
            }, model.tabs.isNotEmpty()) { save { tabs.mode(it == "allow") } }
        for (tab in model.tabs) {
            val title = if (model.tabs.count { it.label == tab.label } > 1) "${tab.label} · ${tab.id}" else tab.label
            val checked = if (tab.required) allow else tab.id in model.rule.selected
            val detail = when {
                tab.required -> "原生必留"
                model.locked(tab) -> "至少保留一项"
                allow -> "保留该标签"
                else -> "移除该标签"
            }
            toggle("tab:${tab.id}", "底栏编辑", title, checked, detail, !model.locked(tab)) {
                save { tabs.select(tab.id, it) }
            }
        }
        if (model.tabs.isNotEmpty()) {
            note("底栏编辑", "底栏预览 · ${model.preview.size} 项", model.preview.joinToString(" / ") { it.label })
            note("底栏编辑", "重启网易云音乐后生效", if (model.fallback) "当前没有保留任何标签，暂时显示原底栏。"
                else "切换名单模式时保留当前显示结果。")
        }

        for (row in rows) {
            if (blockedOnly && !row.blocked) continue
            val fixed = row.id.startsWith("choice.")
            val parent = when {
                row.id == "web.ad_preload" && 44 in disabled -> 44
                row.id == "search.start_ad" && 20 in disabled -> 20
                else -> parentChoice(row.id)
            }
            val lastHit = if (row.seen) "最近一次运行命中" else "历史命中"
            val detail = when {
                fixed -> row.evidence
                parent in disabled -> "$lastHit · 受第 $parent 项限制，开启该项后生效"
                else -> "$lastHit · ${row.stage}\n${row.evidence.take(160)}\n${row.id}"
            }
            toggle(row.id, if (fixed) "精简 · ${row.group}" else row.group, row.title, !row.blocked, detail) {
                save { store.setBlocked(row.id, !it) }
            }
        }
        reset("reset.player", "更多", "恢复播放与歌词默认设置") {
            save {
                val edit = Options.preferences(context).edit()
                for ((key, value) in Options().values()) {
                    if (key != Options.FLOATING_DOCK && key != Options.ADAPTIVE && key != WindowSession.LANDSCAPE) {
                        edit.putBoolean(key, value)
                    }
                }
                edit.apply()
            }
        }
        reset("reset.slim", "更多", "恢复精简列表（不含底栏）") {
            save {
                store.reset()
                SlimStore.preferences(context).edit().putBoolean("resetSlim", true).apply()
                snapshot.setFilter(false)
            }
        }
        reset("reset.tabs", "更多", if (store.hardSlim) "恢复精简版默认底栏" else "恢复原生底栏") {
            save { BottomTabs.preferences(context).edit().putBoolean("allow", false).putStringSet("selected", emptySet()).apply() }
        }
    }
}
