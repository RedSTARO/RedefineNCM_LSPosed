package com.redstar.redefinencm

import java.lang.reflect.Method
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

@Suppress("unused", "UNUSED_PARAMETER")
class PreloadedRecommendationsTest {
    class Fragment(private val recommend: Boolean) {
        private fun isRecommendPage() = recommend
        private fun getMAdapter() = Adapter(this)
    }
    class Adapter(private val fragment: Fragment) { fun setItems(items: List<*>) {} }
    open class Block(val originServerData: JSONObject, val isCache: Boolean, val demote: Boolean,
                     val xHeaderTraceId: String) {
        val positionCode = originServerData.getString("positionCode")
    }
    class Dsl(source: JSONObject, cached: Boolean = true, demote: Boolean = true, trace: String = "trace") :
        Block(source, cached, demote, trace)
    class Parser(private val trace: String, f: Function2<*, *, *>?, g: Function1<*, *>?) {
        private fun c(json: JSONObject, cached: Boolean, demote: Boolean): Block = Dsl(json, cached, demote, trace)
    }
    private val loader = object : ClassLoader() {
        override fun loadClass(name: String): Class<*> = when (name) {
            "$HOST_CODE.dsl.container.MixContainerFragment" -> Fragment::class.java
            "$HOST_CODE.dsl.container.b" -> Adapter::class.java
            "com.netease.luna.cm.container.Block" -> Block::class.java
            "com.netease.luna.cm.container.DslBlock" -> Dsl::class.java
            "kotlin.jvm.functions.Function2" -> Function2::class.java
            "kotlin.jvm.functions.Function1" -> Function1::class.java
            else -> throw ClassNotFoundException(name)
        }
    }
    private var flags = setOf(8)
    private lateinit var intercept: (Any?, List<Any?>) -> List<Any?>?
    init {
        bindPreloadedRecommendations(loader, Parser::class.java, object : SlimGates {
            override fun off(number: Int) = number in flags
            override fun replaceArgs(method: Method, intercept: (Any?, List<Any?>) -> List<Any?>?) {
                assertEquals("setItems", method.name)
                this@PreloadedRecommendationsTest.intercept = intercept
            }
        })
    }

    private fun block(code: String) = JSONObject().put("positionCode", "PAGE_RECOMMEND_$code")
    private val group = JSONObject().put("title", "每日推荐").put("resources", JSONArray()
        .put(JSONObject().put("moduleType", "daily_song_rec")).put(JSONObject().put("moduleType", "fm")))
    private val daily = block("DAILY_RECOMMEND").put("crossPlatformConfig", JSONObject().put("containerType", "dsl"))
        .put("dslData", JSONObject().put("blockResource", group))
    private val main = Adapter(Fragment(true))

    @Test fun preloadedMixedSectionIsRebuiltOnceWithoutMutatingTheCache() {
        val source = listOf(Dsl(block("GREETING")), Dsl(daily), Dsl(block("RANK")))
        val args = listOf(source)
        flags = setOf(8, 9)
        val updated = checkNotNull(intercept(main, args))
        val rows = updated.single() as List<*>
        assertEquals(2, rows.size)
        assertSame(source.first(), rows.first())
        val card = rows[1] as Dsl
        assertTrue(card.isCache && card.demote)
        assertEquals("trace", card.xHeaderTraceId)
        val data = card.originServerData.getJSONObject("dslData").getJSONObject("blockResource")
        assertEquals("推荐", data.getString("title"))
        assertEquals(1, data.getJSONArray("resources").length())
        assertSame(group.getJSONArray("resources").get(1), data.getJSONArray("resources").get(0))
        assertNull(intercept(main, updated))
        assertEquals(3, source.size)
        assertEquals(2, group.getJSONArray("resources").length())
        assertEquals("每日推荐", group.getString("title"))
        flags = emptySet()
        assertNull(intercept(main, args))
    }

    @Test fun unrelatedPagesFreshRowsAndUnconfirmedTemplatesStayNative() {
        val args = listOf(listOf(Dsl(daily)))
        assertNull(intercept(Adapter(Fragment(false)), args))
        assertNull(intercept(main, listOf(listOf(Dsl(daily, cached = false)))))
        assertNull(intercept(main, listOf(listOf(Dsl(daily), Dsl(daily)))))
        daily.put("hasSubResource", true)
        assertNull(intercept(main, args))
        flags = setOf(9)
        assertNull(intercept(main, listOf(listOf(Dsl(block("RANK"))))))
    }
}
