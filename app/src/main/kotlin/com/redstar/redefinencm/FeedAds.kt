package com.redstar.redefinencm

import android.util.SparseArray
import java.lang.reflect.Modifier
import org.json.JSONObject

/** Each placement has its own native empty state. Do not replace Ad or its shared parser. */
internal fun installFeedAds(loader: ClassLoader, gates: SlimGates) {
    val flag = java.lang.Boolean.TYPE
    val string = String::class.java
    // Both AccountVipStatusViewHolder and the hybrid VipCardViewManager hide just the
    // ad subview on null, including when a previously populated card is rebound.
    slimSignature {
        val vip = loader.loadClass("$HOST_CODE.music.biz.sidebar.account.VipItem")
        val ad = loader.loadClass("$HOST_CODE.music.biz.sidebar.ad.SidebarAdItem")
        val get = vip.slimMethod("getSidebarAdItem", ad)
        gates.dropResult(get) { gates.promo("sidebar_card", "侧栏内嵌广告", "VipItem.getSidebarAdItem") }
    }

    // This refresh is independent of the initial blocks. dr.a / vq.a returns immediately
    // for an empty list, leaving the existing carousel and its ordinary slides intact.
    listOf("ll.k", "tl.k").firstNotNullOfOrNull { name ->
        slimSignature {
            val api = loader.loadClass(name)
            val state = loader.loadClass("$HOST_CODE.discovery.view.model.DiscoveryDataState")
            api.slimMethod("w", string, loader.loadClass("$HOST_CODE.meta.OuterData"), static = true)
            api.slimMethod("x", List::class.java, state, static = true)
        }
    }?.let { refresh ->
        gates.override(refresh) { _, _ ->
            if (gates.promo("banner_refresh", "首页轮播广告刷新", "homepage/banner/ad/get")) ArrayList<Any>() else null
        }
    }

    installBannerLink(loader, gates)

    // q.B skips null exposures. Match exactly the pair used by the comment ad holder
    // selector; ordinary discussions and pagination are not part of this hook.
    slimSignature {
        val model = loader.loadClass("$HOST_CODE.module.comment.meta.CommentExposure")
        val parse = model.slimMethod("fromJsonObject", model, JSONObject::class.java, static = true)
        val type = model.slimMethod("getType", Integer.TYPE)
        val ad = model.slimMethod("getAd", loader.loadClass("$HOST_CODE.meta.Ad"))
        gates.dropResult(parse) { row ->
            type.invoke(row) == 11 && ad.invoke(row) != null &&
                gates.promo("comment_exposure", "评论区穿插广告", "CommentExposure · type=11 + ad")
        }
    }
    // Legacy comment and reply loaders schedule a separate ad callable alongside the
    // comments. Return a fresh empty map only for the two known sets of placements.
    slimSignature {
        val ads = loader.loadClass("$HOST_CODE.utils.k")
        ads.slimMethod("I0", ads, static = true)
        val request = ads.slimMethod("A0", SparseArray::class.java, string, string, IntArray::class.java, Map::class.java)
        gates.override(request) { _, args ->
            val ids = args.getOrNull(2) as? IntArray ?: return@override null
            if (commentPlacements(ids) && gates.promo("comment_request", "旧版评论与楼层广告", "评论广告位 · utils.k.A0"))
                SparseArray<Any>(0) else null
        }
    }

    // Preserve the refresh flag and the callback: initial null calls adIgnore, allowing
    // the ordinary daily header to win arbitration instead of waiting for a timeout.
    slimSignature {
        val daily = loader.loadClass("$HOST_CODE.module.dailyrecomm.header.AdDataProcess")
        val map = loader.loadClass("androidx.collection.ArrayMap")
        require(Map::class.java.isAssignableFrom(map))
        daily.slimMethod("getData", Void.TYPE, flag)
        val ready = daily.slimMethod("getData\$lambda-0", Void.TYPE, daily, flag, map, static = true, hidden = true)
        gates.replaceArgs(ready) { _, args ->
            if (args.size == 3 && daily.isInstance(args[0]) && args[1] is Boolean &&
                (args[2] as? Map<*, *>)?.isNotEmpty() == true &&
                gates.promo("daily_header", "每日推荐头图广告", "AdDataProcess · Daily Ad Request"))
                listOf(args[0], args[1], null) else null
        }
    }
    slimSignature {
        val view = loader.loadClass("$HOST_CODE.ui.RelatedVideoView")
        val ad = loader.loadClass("$HOST_CODE.meta.Ad")
        val bind = view.slimMethod("setVideos", Void.TYPE, List::class.java, ad, string, flag, flag)
        gates.replaceArgs(bind) { _, args ->
            if (args.size == 5 && ad.isInstance(args[1]) &&
                gates.promo("related_video", "MV 相关视频广告", "RelatedVideoView.setVideos · Ad"))
                args.toMutableList().apply { this[1] = null } else null
        }
    }
}

private fun installBannerLink(loader: ClassLoader, gates: SlimGates) {
    fun blocked(source: String) = gates.promo("home_link", "开屏联动轮播回填", source)
    for ((owner, writer) in listOf("fd0.j" to "hm.c", "pd0.j" to "pm.c")) {
        // qq.r / iq.r X and Y insert a missing block from the cached JSON.
        val banner = slimSignature {
            val cache = loader.loadClass(owner)
            val info = loader.loadClass("$HOST_CODE.module.ad.meta.AdInfo")
            cache.slimMethod("t", Void.TYPE, info)
            cache.slimMethod("e", info)
            val getter = cache.slimMethod("f", loader.loadClass("$HOST_CODE.meta.Banner"))
            gates.dropResult(cache.slimMethod("d", String::class.java)) {
                it is String && it.isNotEmpty() && blocked("AdInfo.homepageBlockInfo")
            }
            getter
        } ?: continue
        // Existing carousels use a separate Banner object. Never null the getter:
        // h/i clear the supplied list before adding its result unconditionally.
        slimSignature {
            val cache = banner.declaringClass
            val instance = cache.getField("a")
            require(instance.type == cache && Modifier.isStatic(instance.modifiers))
            val insert = loader.loadClass(writer)
            val replace = insert.slimMethod("a", java.lang.Boolean.TYPE, List::class.java, static = true)
            val gallery = insert.slimMethod("h", java.lang.Boolean.TYPE, List::class.java, static = true)
            val fill = insert.slimMethod("i", Void.TYPE, List::class.java, static = true)
            fun skip(args: List<Any?>) = args.singleOrNull() is List<*> &&
                banner.invoke(instance.get(null)) != null && blocked("AdInfo.linkageBanner")
            for (method in listOf(replace, gallery)) gates.override(method) { _, args ->
                if (skip(args)) false else null
            }
            gates.before(fill) { _, args -> skip(args) }
        }
        return
    }
}

private fun commentPlacements(ids: IntArray): Boolean = when (ids.size) {
    2 -> ids[0] == 0 && when (ids[1]) {
        130200, 130201, 130203, 130204, 130211, 130212, 130213 -> true
        else -> false
    }
    3 -> ids[2] == 130300 && when (ids[1]) {
        130000, 130001, 130003, 130004, 130006 -> ids[0] == ids[1] + 1000
        130111, 130112, 130113 -> ids[0] == 0
        else -> false
    }
    else -> false
}
