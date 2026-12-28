package com.redstar.redefinencm

import java.lang.reflect.Modifier
import org.json.JSONObject

/** The attach-stage preload can finish before callApplicationOnCreate. In that case the
 * first frame takes already parsed blocks straight from the memory cache. Project only
 * the recommendation adapter's input, never the shared cache, fragment or response. */
internal fun bindPreloadedRecommendations(loader: ClassLoader, parser: Class<*>, gates: SlimGates) {
    val container = "$HOST_CODE.dsl.container"
    val fragment = loader.loadClass("$container.MixContainerFragment")
    val adapter = loader.loadClass("$container.b")
    fragment.slimMethod("getMAdapter", adapter, hidden = true)
    val owner = adapter.declaredFields.singleOrNull { it.type == fragment && !Modifier.isStatic(it.modifiers) }
        ?.apply { isAccessible = true } ?: return
    val flag = java.lang.Boolean.TYPE
    val recommend = fragment.slimMethod("isRecommendPage", flag, hidden = true).apply { isAccessible = true }
    val setItems = adapter.slimMethod("setItems", Void.TYPE, List::class.java)
    val block = loader.loadClass("com.netease.luna.cm.container.Block")
    val dsl = loader.loadClass("com.netease.luna.cm.container.DslBlock")
    require(dsl.superclass == block)
    val cached = block.slimMethod("isCache", flag)
    val position = block.slimMethod("getPositionCode", String::class.java)
    val original = block.slimMethod("getOriginServerData", JSONObject::class.java)
    val trace = block.slimMethod("getXHeaderTraceId", String::class.java)
    val demote = block.slimMethod("getDemote", flag)
    val construct = parser.getConstructor(String::class.java, loader.loadClass("kotlin.jvm.functions.Function2"),
        loader.loadClass("kotlin.jvm.functions.Function1"))
    val parse = parser.slimMethod("c", block, JSONObject::class.java, flag, flag, hidden = true).apply { isAccessible = true }
    gates.replaceArgs(setItems) { receiver, args ->
        val items = args.singleOrNull() as? List<*> ?: return@replaceArgs null
        if (items.size !in 1..48 || ((8..12).none(gates::off) && !gates.off(54))) return@replaceArgs null
        if (recommend.invoke(owner.get(receiver)) != true) return@replaceArgs null
        var copy: ArrayList<Any?>? = null
        var rebuilt = false
        for ((i, item) in items.withIndex()) {
            var next = item
            if (item?.javaClass == dsl && cached.invoke(item) == true) {
                val code = position.invoke(item) as? String
                val raw = if (code in cachedSections) original.invoke(item) as? JSONObject else null
                if (raw != null && code == raw.opt("positionCode")) {
                    val filtered = raw.filteredMixBlock(gates)
                    if (filtered == null) next = null
                    else if (filtered !== raw && code == "PAGE_RECOMMEND_DAILY_RECOMMEND") {
                        // The non-flow DSL branch has no native/RN callbacks. Never reparse
                        // a whole page or pass it through the public, non-cached a(json).
                        if (rebuilt || raw.optJSONObject("crossPlatformConfig")?.opt("containerType") != "dsl" ||
                            raw.optBoolean("isFlow") || raw.optBoolean("hasSubResource")) return@replaceArgs null
                        val reader = construct.newInstance(trace.invoke(item) ?: "", null, null)
                        next = parse.invoke(reader, filtered, true, demote.invoke(item))
                        if (next?.javaClass != dsl || position.invoke(next) != code) return@replaceArgs null
                        rebuilt = true
                    }
                }
            }
            if (next !== item && copy == null) copy = ArrayList(items.subList(0, i))
            if (next != null || item == null) copy?.add(next)
        }
        copy?.takeIf { it.isNotEmpty() }?.let { listOf(it) }
    }
}

private val cachedSections = setOf("PAGE_RECOMMEND_DAILY_RECOMMEND", "PAGE_RECOMMEND_RANK",
    "PAGE_RECOMMEND_SPECIAL_CLOUD_VILLAGE_PLAYLIST", "PAGE_RECOMMEND_ALL_LISTEN", "PAGE_RECOMMEND_PODCAST_AUDIO_BOOK")
