package com.redstar.redefinencm

import android.app.Activity
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal fun SlimGates.promo(id: String, title: String, evidence: String) =
    blocked("promo.$id", "商业推广", title, evidence)

/** Bind only dedicated commercial placements, never the common network client or startup task runner. */
internal fun installPromoSlim(loader: ClassLoader, gates: SlimGates) {
    val flag = java.lang.Boolean.TYPE
    val activity = Activity::class.java
    fun bind(path: String, install: (Class<*>) -> Unit) {
        try {
            install(loader.loadClass("$HOST_CODE.$path"))
        } catch (_: Exception) {
            // A moved/changed manager must not disable the other independent features.
        } catch (_: LinkageError) { }
    }
    fun Method.skip(id: String, title: String, evidence: String) {
        gates.before(this) { _, _ -> gates.promo(id, title, evidence) }
    }

    // a0 → V/X (9.6.43), Y → S/V (9.6.48). Validate a whole family before binding
    // either branch. V alone is ambiguous. Never skip the startup task or its navigation.
    bind("module.ad.LoadingAdManager\$LoadingManager") { manager ->
        fun family(start: String, fetch: String, jump: String, first: String, second: String): List<Method> {
            manager.entry(start)
            manager.entry(fetch, flag, hidden = true)
            manager.entry(jump, flag, flag, flag, hidden = true)
            return listOf(first, second).map { manager.entry(it, flag, flag, hidden = true) }
        }
        val paths = slimSignature { family("Y", "N", "b0", "S", "V") }
            ?: family("a0", "O", "d0", "V", "X")
        val evidence = "LoadingManager.${paths.joinToString("/") { it.name }} · shouldRequestLoadingAd"
        for (path in paths) gates.replaceArgs(path) { _, args ->
            if (args.size == 2 && args[0] == true && args[1] is Boolean &&
                gates.promo("cold_request", "冷启动开屏广告请求", evidence)) listOf(false, args[1]) else null
        }
    }
    // Leave the startup framework's registration and lifecycle observers alone. t only
    // schedules prefetchAdByOkHttp. An attach-time request may have run before installation.
    bind("module.ad.b") { manager ->
        manager.entry("g0")
        val check = manager.getDeclaredMethod("P")
        require(Modifier.isPrivate(check.modifiers) && !Modifier.isStatic(check.modifiers) && check.returnType == flag)
        manager.entry("t", hidden = true).skip("cold_prefetch", "开屏广告提前预取",
            "AdPreRequestTask · g0 → t · prefetchAdByOkHttp")
    }
    bind("module.ad.LoadingAdManager") { manager ->
        manager.entry("I", activity)
        manager.entry("M")
        // J is reached only after the foreground checks. I also clears flags, so let it run.
        manager.entry("J", activity, hidden = true).skip("warm_splash", "返回前台开屏广告",
            "LoadingAdManager.J · showAdIfAppForeground · warm_reboot")
    }
    bind("music.biz.search.manager.SearchAdManager") { manager ->
        manager.entry("onSearchDestroy")
        // SearchAdManager$a requests only meta.Ad, placement 0x2bf26. Never inspect the query.
        manager.entry("d", String::class.java).skip("search_dialog", "搜索推广弹窗",
            "SearchAdManager.d · 0x2bf26")
    }
    // Both the initial task and the late MainActivity.U5 callback use these two private-to-ad
    // bridge operations. The no-ad state setters and common bridge dispatch remain untouched.
    bind("music.base.bridge.ad.a") { bridge ->
        val full = bridge.entry("j", activity, static = true)
        val spin = bridge.entry("m", activity, static = true)
        for (name in listOf("B1", "C1")) {
            val reset = bridge.getDeclaredMethod(name)
            require(Modifier.isStatic(reset.modifiers) && reset.returnType == flag)
        }
        full.skip("full_egg", "首页联动广告彩蛋", "LinkAdTask · action_check_ad_full_egg_state")
        spin.skip("rotate_gallery", "首页旋转广告彩蛋", "AdRotateGalleryTask · action_check_ad_rotate_gallery")
    }
    installSearchResults(loader, gates)
    installFeedAds(loader, gates)
    installPlaylistAds(loader, gates)
}

private fun Class<*>.entry(name: String, vararg args: Class<*>, static: Boolean = false,
                            hidden: Boolean = false): Method =
    slimMethod(name, Void.TYPE, *args, static = static, hidden = hidden)
