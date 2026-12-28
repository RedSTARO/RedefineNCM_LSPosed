package com.redstar.redefinencm

import android.content.Context
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import org.json.JSONObject

private const val NCM = "com.netease.cloudmusic."
private const val HINT = NCM + "module.hint."
private const val SEARCH_AD = NCM + "music.biz.search.start.rnview.RNSearchAdView"

// ia0.o0.o / y90.o0.o register these exact custom templates. Do not match arbitrary text, position,
// generic toasts, menu buttons, the AI DJ switch itself or account/entitlement templates.
private val playerGuides = mapOf(
    "AIDJSwitchGuideView" to ("aidj" to "AI DJ 切换引导"),
    "ControlBarAIDJSwitchGuideView" to ("aidj_bar" to "控制栏 AI DJ 切换引导"),
    "PlayerShareBubbleView" to ("share_bubble" to "分享气泡"),
    "PlayerTopRightDSLBubbleView" to ("top_right_bubble" to "右上角引导气泡"),
    "PlayerLiveBubbleView" to ("live_bubble" to "直播气泡"),
    "PlayerAdBubbleView" to ("ad_bubble" to "广告气泡"),
    "PlayerHelpSleepBubbleView" to ("sleep_bubble" to "助眠气泡"),
    "FmModeSwitchGuideDSLView" to ("fm_switch" to "私人漫游模式切换引导"),
    "FmModeSwitchGuideDSLViewV2" to ("fm_switch_v2" to "新版私人漫游模式切换引导"),
    "NewNoteGuide" to ("artist_note" to "歌手新动态引导"),
    "guideAppStoreGrade" to ("rate_app" to "应用商店评分引导"),
    "favBtnUpArrow" to ("favorite_arrow" to "收藏按钮箭头引导"),
    "PlayerMoreBreathHintView" to ("more_hint" to "更多按钮呼吸引导"),
)

private inline fun optionalGuide(block: () -> Unit) {
    try { block() } catch (_: ReflectiveOperationException) { } catch (_: LinkageError) { }
}

private inline fun SlimGates.dropGuide(key: String, channel: () -> Any?): Boolean = when (key) {
    "PlayerAdMenuView" -> promo("player_menu", "播放页菜单广告", key)
    "playViewAdDialog", "playViewAdDialogExternal" -> promo("player_dialog", "播放页广告弹窗", key)
    "playerVinylBottomRightAdYunbei", "playerVinylBottomRightAdContract" ->
        promo("player_vinyl", "唱片右下角广告", key)
    // These are separate from adMotivationCountdown (an existing reward's status).
    "PlayerIncentiveAdView", "incentiveAdGuide" -> off(46)
    "MineNavRightAdItemView" -> promo("mine_title", "我的页右上角广告", key)
    // The same view also carries ordinary navigation. Check the host's isAdChannel key.
    "HomeNavRightItemView" -> channel() == "homeRightItemAdRcmd" &&
        promo("home_title", "首页右上角广告", "HomeNavRightItemView · homeRightItemAdRcmd")
    else -> playerGuides[key]?.let { (id, title) ->
        blocked("player.$id", "播放页", title, "HintTemplate · $key")
    } == true
}

internal fun installGuideSlim(loader: ClassLoader, gates: SlimGates) {
    val string = String::class.java
    optionalGuide {
        val hint = loader.loadClass(HINT + "meta.Hint")
        val template = loader.loadClass(HINT + "meta.HintTemplate")
        val getTemplate = hint.getMethod("getTemplate")
        val type = template.getMethod("getTemplateType")
        val extra = template.getMethod("getExtraJSON")
        if (getTemplate.returnType != template || type.returnType != string ||
            extra.returnType != JSONObject::class.java) return@optionalGuide
        val dispatch = listOf("y90.n", "ia0.n").firstNotNullOfOrNull { name ->
            slimSignature {
                loader.loadClass(name).slimMethod("w", ArrayList::class.java, Context::class.java,
                    string, ArrayList::class.java, WeakReference::class.java, java.lang.Boolean.TYPE,
                    java.lang.Boolean.TYPE, string)
            }
        } ?: return@optionalGuide
        val channel = slimSignature {
            val data = loader.loadClass(HINT + "meta.HintData")
            val read = hint.slimMethod("getData", data)
            val json = data.slimMethod("getExtraJSON", JSONObject::class.java)
            fun(item: Any?): Any? = read.invoke(item)?.let { (json.invoke(it) as? JSONObject)?.opt("channelCode") }
        }
        // Filter before merging cached hints and creating views. Even an empty list must reach
        // the original dispatcher so its removal callbacks and per-scene state still run.
        gates.replaceArgs(dispatch) { _, args ->
            val source = args.getOrNull(2) as? ArrayList<*> ?: return@replaceArgs null
            var copy: ArrayList<Any?>? = null
            source.forEachIndexed { index, item ->
                val model = if (hint.isInstance(item)) getTemplate.invoke(item) else null
                val key = if (model != null && type.invoke(model) == "2") {
                    (extra.invoke(model) as? JSONObject)?.opt("viewType") as? String
                } else null
                if (key != null && gates.dropGuide(key) { channel?.invoke(item) }) {
                    if (copy == null) copy = ArrayList<Any?>(source.subList(0, index))
                } else copy?.add(item)
            }
            copy?.let { filtered -> args.toMutableList().apply { this[2] = filtered } }
        }
    }
    optionalGuide {
        val controller = loader.loadClass(HINT + "comment.PlayerCommentGuideController")
        val eligible = controller.getDeclaredMethod("w")
        if (eligible.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(eligible.modifiers)) {
            // l() checks w() before launching the request. Leave normal comment actions alone.
            gates.override(eligible) { _, _ ->
                if (gates.blocked("player.comment_guide", "播放页", "评论入口引导",
                        "PlayerCommentGuideController.w")) false else null
            }
        }
    }
    optionalGuide {
        // The spelling 'Manger' is the actual RN bridge class name in this host.
        val bind = loader.loadClass(SEARCH_AD + "Manger").getDeclaredMethod("setExtraParams",
            loader.loadClass(SEARCH_AD), string)
        if (bind.returnType == Void.TYPE) gates.before(bind) { _, args ->
            args.getOrNull(1) is String && (gates.blocked("search.start_ad", "搜索页", "搜索起始页广告",
                "RNSearchAdViewManger.setExtraParams") || gates.off(20))
        }
    }
    optionalGuide {
        // Despite refreshHotSearchDataFromApi's name this is the placeholder, not the RN chart.
        val bar = loader.loadClass(NCM + "ui.component.SearchBar")
        val meta = loader.loadClass(NCM + "ui.component.meta.SearchBarMeta")
        if (bar.getDeclaredMethod("refreshHotSearchDataFromApi").returnType != meta) return@optionalGuide
        val cache = bar.getDeclaredMethod("initSearchDataFromCacheByHost")
        val refresh = bar.getDeclaredMethod("checkIfRefresh", meta)
        if (cache.returnType != Void.TYPE || refresh.returnType != Void.TYPE) return@optionalGuide
        for (method in listOf(cache, refresh)) gates.before(method) { _, _ ->
            gates.off(21) || gates.blocked("search.bar_keyword", "搜索页", "搜索栏默认热词", "SearchBar · 缓存与热词刷新")
        }
    }
    optionalGuide {
        val array = loader.loadClass(NCM + "meta.SearchGuideArray")
        val ctor = array.getConstructor()
        val keywords = array.slimMethod("setKeywords", Void.TYPE, List::class.java)
        val request = listOf("gm1.b", "vm1.b").firstNotNullOfOrNull { owner ->
            slimSignature {
                loader.loadClass(owner).slimMethod("c", array, string, Int::class.javaObjectType,
                    string, string, static = true)
            }
        } ?: return@optionalGuide
        gates.override(request) { _, _ ->
            if (!gates.off(21) && !gates.blocked("search.keyword_list", "搜索页", "搜索框轮播推荐词请求",
                    "search/default/keyword/list")) null
            else ctor.newInstance().also { keywords.invoke(it, ArrayList<Any>()) }
        }
    }
}
