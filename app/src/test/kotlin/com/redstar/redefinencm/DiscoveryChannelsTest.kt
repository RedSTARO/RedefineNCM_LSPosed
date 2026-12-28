package com.redstar.redefinencm

import java.lang.reflect.Method
import org.junit.Assert.*
import org.junit.Test

@Suppress("unused", "UNUSED_PARAMETER")
class DiscoveryChannelsTest {
    open class Base(val code: String, val title: String = code, val urlType: String = "native")
    class V2(code: String) : Base(code)
    class V3(code: String) : Base(code)
    class DataLoader {
        fun b(items: List<*>) = items.size
        fun c() = listOf(V2("music"), V2("podcast"), V2("vBook"))
        fun f(root: String) = c()
    }
    class Fragment {
        private val mDataLoaderDelegate = DataLoader()
        private fun getTabData() = mDataLoaderDelegate.f("explore")
        fun getTabDataList() = getTabData()
    }
    class Manager { fun applyInjections(items: List<V3>) = items }
    class Position(val code: String)
    class Hint(val position: Position?)
    class Current {
        private fun j1(hint: Hint, text: String) {}
        private fun V0(hint: Hint, text: String) {}
        private fun Dh(hint: Hint, text: String) {}
        fun o1(flag: Boolean) {}
    }
    class Legacy {
        private fun o1(hint: Hint, text: String) {}
        private fun U0(hint: Hint, text: String) {}
        private fun vi(hint: Hint, text: String) {}
        fun j1(text: String) {}
    }

    private class Capture : SlimGates {
        val disabled = mutableSetOf<Int>()
        val filters = mutableMapOf<String, (Any?) -> Any?>()
        val hints = mutableMapOf<String, (Any?, List<Any?>) -> Boolean>()
        override fun off(number: Int) = number in disabled
        override fun filterResult(method: Method, filter: (Any?) -> Any?) {
            assertNull(filters.put(method.name, filter))
        }
        override fun before(method: Method, intercept: (Any?, List<Any?>) -> Boolean) {
            assertNull(hints.put(method.name, intercept))
        }
    }

    private fun bind(v2: Class<*> = Fragment::class.java, v3: Class<*> = Manager::class.java,
                     delegate: Class<*> = Current::class.java): Capture {
        val framework = "$HOST_CODE.discovery.view.newframework"
        val loader = object : ClassLoader() {
            override fun loadClass(name: String) = when (name) {
                "$HOST_CODE.module.strategy.meta.DiscoveryBaseTabInfo" -> Base::class.java
                "$framework.ArkFragmentV2" -> v2
                "$framework.model.InjectedTabManager" -> v3
                "$framework.model.DiscoveryTabInfo" -> V2::class.java
                "$framework.model.DiscoveryTabInfoV3" -> V3::class.java
                "$HOST_CODE.module.hint.meta.Hint" -> Hint::class.java
                "$HOST_CODE.module.hint.meta.HintPosition" -> Position::class.java
                "$framework.delegate.ArkCommonDelegateV3", "$framework.delegate.RecommendCommonDelegate",
                "$HOST_CODE.fragment.QuickListenFragment" -> delegate
                else -> throw ClassNotFoundException(name)
            }
        }
        return Capture().also { installHomeChoices(loader, it) }
    }

    @Test fun v2FiltersBeforeFragmentCacheAndPreservesAtLeastOneChannel() {
        val capture = bind(v3 = Any::class.java)
        assertEquals(setOf("f"), capture.filters.keys)
        val filter = capture.filters.getValue("f")
        val source = DataLoader().f("explore")
        assertSame(source, filter(source))
        capture.disabled += 6
        assertEquals(listOf(source[0], source[2]), filter(source))
        capture.disabled += 7
        assertEquals(listOf(source[0]), filter(source))
        capture.disabled += 5
        assertEquals(listOf(source[0]), filter(source))
        val mixed = source + V3("music")
        assertSame(mixed, filter(mixed))
        capture.disabled.clear()
        assertSame(source, filter(source))
        assertEquals(3, source.size)
    }

    @Test fun v3StillBindsWhenV2IsAbsentAndNeverFiltersV2Models() {
        val capture = bind(v2 = Any::class.java)
        assertEquals(setOf("applyInjections"), capture.filters.keys)
        val filter = capture.filters.getValue("applyInjections")
        capture.disabled += 6
        val source = listOf(V3("rcmd"), V3("podcast"))
        assertEquals(listOf(source.first()), filter(source))
        val v2 = DataLoader().c()
        assertSame(v2, filter(v2))
    }

    @Test fun eachBuildGatesOnlyAtmosphereHintsAcrossAllThreeOwners() {
        for ((owner, names) in listOf(Current::class.java to setOf("j1", "V0", "Dh"),
            Legacy::class.java to setOf("o1", "U0", "vi"))) {
            val capture = bind(delegate = owner)
            assertEquals(names, capture.hints.keys)
            for (skip in capture.hints.values) {
                val atmosphere = listOf(Hint(Position("HOME_ATMOSPHERE_POSITION")), "")
                assertFalse(skip(null, atmosphere))
                capture.disabled += 4
                assertTrue(skip(null, atmosphere))
                assertFalse(skip(null, listOf(Hint(null), "")))
                assertFalse(skip(null, listOf(Hint(Position("OTHER")), "")))
                capture.disabled.clear()
            }
        }
    }
}
