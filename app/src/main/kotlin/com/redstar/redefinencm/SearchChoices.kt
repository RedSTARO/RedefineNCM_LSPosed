package com.redstar.redefinencm

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import org.json.JSONArray
import org.json.JSONObject

private const val SEARCH = "com.netease.cloudmusic.music.biz.search."
private const val DISCOVERY = "com.netease.cloudmusic.discovery.view."

// MixSearchFragment$i and assets/mix_search_first_cache.json. The Luna parser is shared with
// the music and recommendation pages; do not classify by generic DSL style or display text.
internal fun blockedMixSearchCard(block: JSONObject, gates: SlimGates): Boolean =
    when (block.opt("positionCode")) {
        "PAGE_RECOMMEND_SEARCH_TOP_BANNER" -> gates.off(20)
        "PAGE_RECOMMEND_DRAGON_BALL_SELECTED_RCMD", "PAGE_RECOMMEND_MORE_RCMD" -> gates.off(22)
        else -> false
    }

internal fun installSearchChoices(loader: ClassLoader, gates: SlimGates) {
    // DiscoverySearchBar is separate from the legacy SearchBar bound in GuideSlim. Let the
    // host's invalid-guide branch clear both the displayed hint and the on-click search target.
    slimSignature {
        val bar = loader.loadClass(DISCOVERY + "widget.DiscoverySearchBar")
        val guide = loader.loadClass("com.netease.cloudmusic.meta.SearchGuide")
        val empty = guide.getConstructor()
        val callback = loader.loadClass("kotlin.jvm.functions.Function0")
        val refresh = listOf("Y1", "b2").firstNotNullOfOrNull { name ->
            slimSignature { bar.slimMethod(name, Void.TYPE, guide, java.lang.Boolean.TYPE, java.lang.Boolean.TYPE, callback) }
        } ?: return@slimSignature
        gates.replaceArgs(refresh) { _, args ->
            if (!gates.off(21) || !guide.isInstance(args.firstOrNull())) null
            else args.toMutableList().apply { this[0] = empty.newInstance() }
        }
    }
    slimSignature { bindScan(loader, gates) }
    bindRecognition(loader, gates)
    slimSignature { bindHistory(loader, gates) }
    slimSignature { bindResultTabs(loader, gates) }
    slimSignature {
        val scroll = loader.loadClass("com.facebook.react.views.scroll.ReactHorizontalScrollView")
        val layout = scroll.getDeclaredMethod("onLayout", java.lang.Boolean.TYPE, Integer.TYPE,
            Integer.TYPE, Integer.TYPE, Integer.TYPE)
        val folded = WeakHashMap<View, Int>()
        gates.after(layout) { receiver, _ ->
            val view = receiver as? ViewGroup ?: return@after
            val off = gates.off(24)
            if (!off && folded.isEmpty()) return@after
            val row = view.getChildAt(0) as? ViewGroup ?: return@after
            if (row.javaClass.simpleName != "ReactHorizontalScrollContainerView") return@after
            filterHotRank(row, off, folded)
        }
    }
}

// V1 (9.6.43) / S1 (9.6.48) inserts the default scan icon. A real spot hint
// populates the same container separately. Keep the container and its listener;
// only suppress its empty click target until the host binds real content again.
private fun bindScan(loader: ClassLoader, gates: SlimGates) {
    val bar = loader.loadClass(DISCOVERY + "widget.DiscoverySearchBar")
    val scan = bar.slimMethod("defaultSpotAsScan", java.lang.Boolean.TYPE)
    val fallback = listOf("S1", "V1").firstNotNullOfOrNull { name ->
        slimSignature { bar.slimMethod(name, Void.TYPE) }
    } ?: return
    val spot = loader.loadClass(DISCOVERY + "widget.DiscoverySearchSpotHintContainer")
    val base = loader.loadClass("$HOST_CODE.ui.NeteaseSearchBarView")
    require(bar.superclass == base && ViewGroup::class.java.isAssignableFrom(spot))
    val container = base.getDeclaredMethod("getSpotLayout").apply {
        require(returnType == ViewGroup::class.java && !Modifier.isStatic(modifiers))
        isAccessible = true
    }
    val layout = spot.getMethod("getLayoutView")
    require(layout.returnType == ViewGroup::class.java && !Modifier.isStatic(layout.modifiers))
    val listener = loader.loadClass("${DISCOVERY}widget.DiscoverySearchSpotHintContainer\$a")
    val owner = listener.getDeclaredField("a").apply {
        require(type == spot && !Modifier.isStatic(modifiers))
        isAccessible = true
    }
    val added = listener.slimMethod("onAfterChildAdded", Void.TYPE, loader.loadClass("$HOST_CODE.module.hint.view.a"))
    val muted = WeakHashMap<View, Int>()
    fun restore(view: View) {
        val focusable = muted.remove(view) ?: return
        if (!view.isClickable) view.isClickable = true
        if (!view.isFocusable) view.focusable = focusable
    }
    gates.after(added) { receiver, _ -> (owner.get(receiver) as? View)?.let(::restore) }
    gates.override(scan) { _, _ -> if (gates.off(25)) false else null }
    gates.before(fallback) { receiver, _ ->
        val view = container.invoke(receiver) as? ViewGroup ?: return@before false
        if (!spot.isInstance(view)) return@before false
        val children = layout.invoke(view) as? ViewGroup ?: return@before false
        val block = gates.off(25)
        if (block && children.childCount == 0) {
            if (view.isClickable) {
                muted[view] = view.focusable
                view.isClickable = false
                view.isFocusable = false
            }
        } else restore(view)
        block
    }
}

private data class Recognition(val create: Method, val icon: Method, val animate: Method, val cancel: Method?)

private fun bindRecognition(loader: ClassLoader, gates: SlimGates) {
    // Method names overlap across releases: c0 is cancel on 9.6.43 but starts the
    // animation on 9.6.48. Resolve each delegate's complete family before binding it.
    fun bind(delegate: String, resolve: Class<*>.(Class<*>) -> Recognition) = slimSignature {
        val owner = loader.loadClass(DISCOVERY + "newframework.delegate." + delegate)
        val icon = loader.loadClass("$HOST_CODE.theme.ui.CommonBarIconView")
        require(View::class.java.isAssignableFrom(icon))
        val api = owner.resolve(icon)
        val hidden = WeakHashMap<View, Int>()
        for (method in listOfNotNull(api.create, api.cancel)) gates.after(method) { receiver, _ ->
            val view = api.icon.invoke(receiver) as? View ?: return@after
            if (gates.off(26)) {
                if (view.visibility != View.GONE) {
                    hidden[view] = view.visibility
                    view.visibility = View.GONE
                }
            } else hidden.remove(view)?.let { if (view.visibility == View.GONE) view.visibility = it }
        }
        gates.before(api.animate) { _, _ -> gates.off(26) }
    }
    fun Class<*>.family(type: Class<*>, create: String, getter: String, animate: String, cancel: String? = null) =
        Recognition(slimMethod(create, Void.TYPE, Context::class.java, hidden = true), slimMethod(getter, type),
            slimMethod(animate, Void.TYPE, hidden = true), cancel?.let { slimMethod(it, Void.TYPE) })
    bind("MixSearchCommonDelegate") { type ->
        slimSignature { family(type, "t0", "m0", "c0", "Z") } ?: family(type, "v0", "o0", "f0", "c0")
    }
    bind("ArkCommonDelegateV3") { type ->
        slimSignature { family(type, "T0", "K0", "y0") } ?: family(type, "R0", "K0", "A0")
    }
    bind("RecommendCommonDelegate") { type ->
        slimSignature { family(type, "A0", "t0", "l0") } ?: family(type, "C0", "v0", "n0")
    }
}

private fun bindHistory(loader: ClassLoader, gates: SlimGates) {
    // Native search and the legacy RN bridge use this projection. Newer JS search
    // has a separate history; do not replace a shared cache or clear existing data.
    val activity = loader.loadClass(SEARCH + "activity.SearchActivity")
    val history = loader.loadClass(SEARCH + "meta.SearchHistory")
    for ((name, owner) in listOf("I9" to "jo1.e", "H9" to "yo1.e")) {
        val (read, save) = slimSignature {
            val read = activity.slimMethod(name, List::class.java, static = true)
            val manager = loader.loadClass(owner)
            manager.slimMethod("r", List::class.java, static = true)
            read to manager.slimMethod("g", Void.TYPE, history)
        } ?: continue
        gates.override(read) { _, _ -> if (gates.off(23)) ArrayList<Any>() else null }
        gates.before(save) { _, _ -> gates.off(23) }
        return
    }
}

// RN renders multiple charts in one scroller. Only collapse the named chart, not adjacent
// music charts. Use the verified title path, never a song name or a search-history string.
internal fun filterHotRank(row: ViewGroup, off: Boolean, folded: MutableMap<View, Int>) {
    if (row.childCount !in 1..32) return
    for (index in 0 until row.childCount) {
        val chart = row.getChildAt(index) as? ViewGroup ?: continue
        val header = chart.getChildAt(0) as? ViewGroup
        val title = (header?.getChildAt(0) as? ViewGroup)?.getChildAt(0) as? TextView
        if (off && header?.isClickable == true && title?.text?.toString() == "热搜榜") {
            if (chart.visibility != View.GONE) {
                folded[chart] = chart.visibility
                chart.visibility = View.GONE
            }
        } else folded.remove(chart)?.let { if (chart.visibility == View.GONE) chart.visibility = it }
    }
}

// One binding for 27, 28 and ads. wm1.c also exists in 9.6.43 but is a follow control.
internal fun installSearchResults(loader: ClassLoader, gates: SlimGates) {
    val string = String::class.java
    val parse = listOf("wm1.c", "ln1.c").firstNotNullOfOrNull { name ->
        slimSignature {
            val parser = loader.loadClass(name)
            val response = loader.loadClass(SEARCH + "complex.data.SearchComplexResponse")
            parser.slimMethod("a", response, JSONObject::class.java, string)
            parser.slimMethod("b", List::class.java, JSONArray::class.java, string, string, string)
        }
    } ?: return
    gates.replaceArgs(parse) { _, args -> filteredSearchResults(args, gates) }
}

// Do not inspect the query, trace IDs or nested resources.
internal fun filteredSearchResults(args: List<Any?>, gates: SlimGates): List<Any?>? {
    if (args.size != 4) return null
    val source = args[0] as? JSONArray ?: return null
    val media = gates.off(27)
    val music = gates.off(28)
    val output = source.withoutRows { row ->
        when (row.opt("blockCode")) {
            "search_block_ad" -> gates.promo("search_result", "搜索综合结果广告", "blockCode · search_block_ad")
            "search_block_video", "search_block_live", "search_block_mlog", "search_block_note" -> media
            "search_block_song", "search_block_song_rec", "search_block_hot_result_related_resources_song",
            "search_block_album", "search_block_artist", "search_block_artist_card", "search_block_artist_rec",
            "search_block_playlist", "search_block_local_song", "search_block_local_album", "search_block_local_playlist" -> music
            else -> false
        }
    }
    return output?.let { kept -> args.toMutableList().apply { this[0] = kept } }
}

private fun bindResultTabs(loader: ClassLoader, gates: SlimGates) {
    val path = SEARCH + "result.home.SearchResultPageTab"
    val page = loader.loadClass(path)
    val tab = loader.loadClass("$path\$TabType")
    val group = loader.loadClass("$path\$c")
    val type = tab.slimMethod("getTabType", Integer.TYPE)
    val title = tab.slimMethod("getTabName", String::class.java)
    val all = page.slimMethod("f", List::class.java)
    // f() returns the same private ArrayList used for labels, indices and pager fragments.
    // Filter after local, explicit and remote writers, before the pager observes the new model.
    val remote = listOf("v", "x").firstNotNullOfOrNull { name ->
        slimSignature { page.slimMethod(name, Void.TYPE, List::class.java, Integer.TYPE) }
    }
    for (writer in listOfNotNull(
        slimSignature { page.slimMethod("j", Void.TYPE, group, Integer.TYPE, IntArray::class.java) },
        slimSignature { page.slimMethod("p", Void.TYPE, group, Integer.TYPE) }, remote)) {
        gates.after(writer) { receiver, _ ->
            val media = gates.off(27)
            val music = gates.off(28)
            if (!media && !music) return@after
            val tabs = all.invoke(receiver) as? ArrayList<*> ?: return@after
            if (tabs.size !in 2..64) return@after
            val drop = ArrayList<Int>()
            for ((index, item) in tabs.withIndex()) {
                if (!tab.isInstance(item)) return@after
                val hide = when (type.invoke(item)) {
                    1014 -> media
                    1, 1019, 10, 100, 1000 -> music
                    1018 -> false // 综合
                    else -> media && when (title.invoke(item)) {
                        "短视频", "视频", "直播", "笔记", "Mlog" -> true
                        else -> false
                    }
                }
                if (hide) drop.add(index)
            }
            // A dedicated, single-purpose search must never be left without a page.
            if (drop.size < tabs.size) for (i in drop.indices.reversed()) tabs.removeAt(drop[i])
        }
    }
}
