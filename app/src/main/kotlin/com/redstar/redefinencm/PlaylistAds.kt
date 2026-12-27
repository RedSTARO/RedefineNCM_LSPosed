package com.redstar.redefinencm

import android.view.View
import androidx.core.view.isGone
import java.util.WeakHashMap
import org.json.JSONException
import org.json.JSONObject

private const val GUIDE = "$HOST_CODE.module.playlist.component.playlist.PLResourceGuideUIController"

internal fun installPlaylistAds(loader: ClassLoader, gates: SlimGates) {
    // The normal Link path has separate AD and non-AD widgets. The AD widget already
    // inflates its children in init(), before onBindData sets the cover and title links.
    slimSignature {
        val widget = loader.loadClass("$HOST_CODE.luna.LunaPlaylistDSLAdLinkView")
        val json = loader.loadClass("com.alibaba.fastjson.JSONObject")
        require(View::class.java.isAssignableFrom(widget) && Map::class.java.isAssignableFrom(json))
        val bind = widget.slimMethod("onBindData", Void.TYPE, json)
        val hidden = WeakHashMap<View, Int>()
        gates.before(bind) { receiver, args ->
            val view = receiver as? View ?: return@before false
            val value = (args.singleOrNull() as? Map<*, *>)?.get("value")
            val block = isPlaylistAd(value) && gates.promo("playlist_link", "歌单顶部广告",
                "LunaPlaylistDSLAdLinkView · showType=AD")
            if (block) {
                if (!view.isGone) {
                    hidden[view] = view.visibility
                    view.isGone = true
                }
            } else hidden.remove(view)?.let { if (view.isGone) view.visibility = it }
            block
        }
    }

    // RN and the legacy native path use a non-null but invalid config for an empty
    // slot. A null config could trigger a second request; clearing just ad leaves isValid true.
    slimSignature {
        val model = loader.loadClass("$HOST_CODE.module.playlist.meta.ResAndAdExposureConfig")
        val empty = model.getConstructor()
        val ad = model.slimMethod("isAd", java.lang.Boolean.TYPE)
        val valid = model.slimMethod("isValid", java.lang.Boolean.TYPE)
        val load = loader.loadClass("$GUIDE\$a").slimMethod("b", model, java.lang.Long.TYPE, Integer.TYPE)
        gates.filterResult(load) { item ->
            if (model.isInstance(item) && ad.invoke(item) == true &&
                gates.promo("playlist_guide", "歌单资源位广告", "ResAndAdExposureConfig.isAd")) {
                empty.newInstance().takeIf { valid.invoke(it) == false } ?: item
            } else item
        }
    }

    // Only f(long)'s official_ranking_top_banner parser routes through g. Do not
    // change the shared Link response parser, or clear the ordinary resource carousel.
    slimSignature {
        val owner = loader.loadClass(GUIDE)
        owner.slimMethod("f", Void.TYPE, java.lang.Long.TYPE, hidden = true)
        val parse = owner.slimMethod("g", JSONObject::class.java, JSONObject::class.java, static = true, hidden = true)
        gates.filterResult(parse) { if (it is JSONObject) filterRankingAds(it, gates) else it }
    }
}

private fun isPlaylistAd(value: Any?): Boolean = when (value) {
    is Map<*, *> -> value["showType"] == "AD"
    is String -> value.length in 1..131072 && try {
        JSONObject(value).opt("showType") == "AD"
    } catch (_: JSONException) { false }
    else -> false
}

internal fun filterRankingAds(response: JSONObject, gates: SlimGates): JSONObject {
    if (response.optInt("code") != 200) return response
    val data = response.optJSONObject("data") ?: return response
    fun blocked() = gates.promo("ranking_header", "官方榜单顶部广告", "official_ranking_top_banner · 70")
    val ad = data.optJSONObject("adResource") != null && blocked()
    val kept = data.optJSONArray("commonResourceList")?.withoutRows { it.opt("showType") == "AD" && blocked() }
    if (!ad && kept == null) return response
    val filtered = JSONObject()
    for (key in data.keys()) {
        if (ad && key == "adResource") continue
        filtered.put(key, if (kept != null && key == "commonResourceList") kept else data.get(key))
    }
    return response.copyReplacing("data", filtered)
}
