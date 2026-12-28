package com.redstar.redefinencm

import java.lang.reflect.Method
import org.json.JSONArray
import org.json.JSONObject

internal fun installHomeChoices(loader: ClassLoader, gates: SlimGates) {
    val framework = "$HOST_CODE.discovery.view.newframework"
    fun channels(sourceMethod: Method, model: String) {
        val tab = loader.loadClass("$framework.model.$model")
        val base = loader.loadClass("$HOST_CODE.module.strategy.meta.DiscoveryBaseTabInfo")
        require(tab.superclass == base)
        val code = base.slimMethod("getCode", String::class.java)
        val title = base.slimMethod("getTitle", String::class.java)
        val type = base.slimMethod("getUrlType", String::class.java)
        gates.filterResult(sourceMethod) { value ->
            val source = value as? List<*> ?: return@filterResult value
            filterDiscoveryTabs(source, gates) { item ->
                if (!tab.isInstance(item)) null else DiscoveryChoice(
                    code.invoke(item) as? String ?: "", title.invoke(item) as? String ?: "", type.invoke(item) as? String ?: "")
            }
        }
    }

    // V2 caches the loader result in mTabData *inside* getTabData. Filter before that
    // assignment so the tab bar, pager and selected index share the same list. The field
    // identifies the dedicated loader (pq.a in 9.6.43, hq.a in 9.6.48) in either build.
    slimSignature {
        val fragment = loader.loadClass("$framework.ArkFragmentV2")
        fragment.slimMethod("getTabData", List::class.java, hidden = true)
        fragment.slimMethod("getTabDataList", List::class.java)
        val delegate = fragment.getDeclaredField("mDataLoaderDelegate").type
        delegate.slimMethod("b", Integer.TYPE, List::class.java)
        delegate.slimMethod("c", List::class.java)
        channels(delegate.slimMethod("f", List::class.java, String::class.java), "DiscoveryTabInfo")
    }
    // Both V3 paths merge injected and server tabs before indexing the pager.
    slimSignature {
        val manager = loader.loadClass("$framework.model.InjectedTabManager")
        channels(manager.slimMethod("applyInjections", List::class.java, List::class.java), "DiscoveryTabInfoV3")
    }
    // Gate only the atmosphere hint. The same delegate dispatches unrelated second-floor hints.
    slimSignature {
        val hint = loader.loadClass("$HOST_CODE.module.hint.meta.Hint")
        val position = hint.slimMethod("getPosition", loader.loadClass("$HOST_CODE.module.hint.meta.HintPosition"))
        val code = position.returnType.slimMethod("getCode", String::class.java)
        for ((owner, names) in listOf(
            "$framework.delegate.ArkCommonDelegateV3" to listOf("j1", "o1"),
            "$framework.delegate.RecommendCommonDelegate" to listOf("V0", "U0"),
            "$HOST_CODE.fragment.QuickListenFragment" to listOf("Dh", "vi"),
        )) {
            val delegate = slimSignature { loader.loadClass(owner) } ?: continue
            val target = names.firstNotNullOfOrNull { name ->
                slimSignature { delegate.slimMethod(name, Void.TYPE, hint, String::class.java, hidden = true) }
            } ?: continue
            gates.before(target) { _, args ->
                val value = args.firstOrNull()
                gates.off(4) && hint.isInstance(value) &&
                    position.invoke(value)?.let { code.invoke(it) } == "HOME_ATMOSPHERE_POSITION"
            }
        }
    }
}

internal data class DiscoveryChoice(val code: String, val title: String, val type: String) {
    // TwoFlowTabInfoResult.Companion.getDefaultData specifies these five stable codes.
    val option get() = when (code) {
        "fastPlay" -> 1
        "rcmd" -> 2
        "music" -> 5
        "podcast" -> 6
        "vBook" -> 7
        else -> if (type == "h5" || title.startsWith("年报") || title == "年度音乐奖" || title == "年度听歌报告") 3 else null
    }
}

internal fun <T> filterDiscoveryTabs(source: List<T>, gates: SlimGates, read: (T) -> DiscoveryChoice?): List<T> {
    if (source.size !in 2..32) return source
    val kept = ArrayList<T>(source.size)
    var fallback = -1
    var hasPermanent = false
    for ((index, row) in source.withIndex()) {
        val choice = read(row) ?: return source
        if (choice.code.isBlank()) return source
        val option = choice.option
        if (option == 2 || (option == 5 && fallback < 0)) fallback = index
        if (option != null && gates.off(option)) continue
        if (option != null && option != 3) hasPermanent = true
        kept.add(row)
    }
    if (kept.size == source.size || fallback < 0) return source
    // Never leave an empty pager or only a temporary campaign as the launch destination.
    if (!hasPermanent) kept.add(0, source[fallback])
    return kept
}

internal fun JSONObject.copyReplacing(key: String, replacement: Any): JSONObject {
    val copy = JSONObject()
    for (name in keys()) copy.put(name, if (name == key) replacement else get(name))
    return copy
}

// Only section / navigation labels, never text buried in a song, artist or playlist resource.
private fun JSONObject.choice(): Int? {
    val heading = optJSONObject("uiElement")?.optJSONObject("mainTitle")?.opt("title")
    return when (heading ?: opt("blockName") ?: opt("blockTitle") ?: opt("title")) {
        "每日推荐" -> 8
        "榜单推荐" -> 9
        "相似艺人漫游" -> 10
        "云村推荐歌单", "推荐歌单" -> 11
        "新村民都爱听" -> 12
        else -> null
    }
}

internal fun JSONObject.blockedHomeSection(gates: SlimGates): Boolean {
    val option = when (opt("blockCode") ?: opt("blockId")) {
        "HOMEPAGE_BLOCK_TOPLIST" -> 9
        "HOMEPAGE_BLOCK_PLAYLIST_RCMD" -> 11
        else -> choice() ?: return false
    }
    return gates.off(option)
}

internal fun JSONObject.filteredMixBlock(gates: SlimGates): JSONObject? {
    if (blockedMixSearchCard(this, gates)) return null
    // RecommendFragment$a, MixSearchFragment$h and FeatureFragment$g ultimately use n8.
    // Match Banner.isAdBanner; music and editorial slides share the same arrays.
    when (optJSONObject("nativeConfig")?.opt("showType")) {
        "RECOMMEND_BANNER", "RECOMMEND_OPERATE_BANNER", "RECOMMEND_NEW_USER_BANNER", "DISCOVERY_BANNER" -> {
            val data = optJSONObject("nativeData") ?: return this
            val banners = data.optJSONArray("banners") ?: return this
            val kept = banners.withoutRows { row ->
                val id = row.opt("adid")
                val ad = id is Number || (id is String && id.isNotEmpty() && id != "null")
                ad && gates.promo("home_banner", "推荐与搜索轮播广告", "nativeData.banners · Banner.isAdBanner")
            } ?: return this
            if (kept.length() == 0) return null
            return copyReplacing("nativeData", data.copyReplacing("banners", kept))
        }
    }
    val position = opt("positionCode") as? String ?: return this
    if (!position.startsWith("PAGE_RECOMMEND_") || position.startsWith("PAGE_RECOMMEND_SEARCH_")) return this
    val dsl = optJSONObject("dslData")
    val group = dsl?.optJSONObject("blockResource")
    when (position) {
        "PAGE_RECOMMEND_SPECIAL_CLOUD_VILLAGE_PLAYLIST" -> if (gates.off(11)) return null
        "PAGE_RECOMMEND_ALL_LISTEN" -> if (gates.off(12)) return null
        "PAGE_RECOMMEND_RANK" -> if (gates.off(9)) return null
        "PAGE_RECOMMEND_PODCAST_AUDIO_BOOK" -> if (gates.off(54)) return null
    }
    if (position != "PAGE_RECOMMEND_DAILY_RECOMMEND" || dsl == null || group == null) {
        val section = choice() ?: dsl?.choice() ?: group?.choice()
        return if (section != null && gates.off(section)) null else this
    }
    // us.e.o -> us.e.n: the daily carousel is a mixed block; remove individual tiles only.
    val tiles = group.optJSONArray("resources") ?: return this
    if (tiles.length() !in 1..48) return this
    val kept = JSONArray()
    var removedDaily = false
    for (i in 0 until tiles.length()) {
        val tile = tiles.optJSONObject(i)
        val option = when (tile?.opt("moduleType")) {
            "hot_song_board" -> 9
            "daily_song_rec" -> 8
            "artist_fm" -> 10
            else -> tile?.choice()
        } ?: when (tile?.opt("singleLineTitle")) {
            "每日推荐" -> 8
            "榜单推荐" -> 9
            "相似艺人漫游" -> 10
            else -> null
        }
        if (option == null || option !in 8..10 || !gates.off(option)) kept.put(tiles.opt(i))
        else if (option == 8) removedDaily = true
    }
    if (kept.length() == tiles.length()) return this
    if (kept.length() == 0) return null
    val projected = group.copyReplacing("resources", kept)
    // This is the shared section heading, not the separate title on the daily tile.
    if (removedDaily && group.opt("title") == "每日推荐") projected.put("title", "推荐")
    return copyReplacing("dslData", dsl.copyReplacing("blockResource", projected))
}

internal fun filteredMixArgs(args: List<Any?>, gates: SlimGates): List<Any?>? {
    if (args.size != 2 || args[1] !is Boolean) return null
    val page = args[0] as? JSONObject ?: return null
    val blocks = page.optJSONArray("blocks") ?: return null
    var kept: JSONArray? = null
    for (i in 0 until blocks.length()) {
        val item = blocks.opt(i)
        val filtered = if (item is JSONObject) item.filteredMixBlock(gates) else item
        if (item !== filtered && kept == null) kept = JSONArray().also { copy ->
            for (j in 0 until i) copy.put(blocks.opt(j))
        }
        if (filtered != null) kept?.put(filtered)
    }
    return kept?.let { listOf(page.copyReplacing("blocks", it), args[1]) }
}
