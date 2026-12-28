package com.redstar.redefinencm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.lang.reflect.Method
import org.junit.Assert.*
import org.junit.Test

@Suppress("UNUSED_PARAMETER", "unused")
class MarketingChoicesTest {
    class Config {
        fun a(context: Context) {}
        fun b() = false
        fun c() {}
    }
    class Meta
    class Scheduler {
        companion object {
            @JvmStatic fun g(context: Context, meta: Meta) {}
            @JvmStatic fun d(context: Context) {}
        }
    }
    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {}
    }
    class Experiment
    class Task {
        private fun c() = Experiment()
        fun e() {}
    }
    class ChangedTask {
        private fun c() = "other"
        fun e() {}
    }
    class UnrelatedConfig {
        fun a(context: Context) {}
        fun b() = false
        fun c() = 0
    }
    class UnrelatedScheduler {
        fun g(context: Context, meta: Meta) {}
        companion object { @JvmStatic fun d(context: Context) {} }
    }

    private class Capture : SlimGates {
        var disabled = 0
        val hooks = mutableMapOf<Method, (Any?, List<Any?>) -> Boolean>()
        override fun before(method: Method, intercept: (Any?, List<Any?>) -> Boolean) {
            assertNull(hooks.put(method, intercept))
        }
        override fun off(number: Int) = number == disabled
    }

    private fun loader(changed: Boolean, newer: Boolean = false) = object : ClassLoader() {
        override fun loadClass(name: String) = when (name) {
            "g50.b" -> if (newer) Config::class.java else UnrelatedConfig::class.java
            "g50.a" -> if (newer) Scheduler::class.java else UnrelatedScheduler::class.java
            "z52.d" -> if (newer) Task::class.java else ChangedTask::class.java
            "q50.b" -> if (changed || newer) throw NoClassDefFoundError() else Config::class.java
            "q50.a" -> if (newer) throw ClassNotFoundException(name) else Scheduler::class.java
            "$HOST_CODE.module.alarmclock.localpush.LocalPushMeta" -> Meta::class.java
            "$HOST_CODE.module.alarmclock.localpush.LocalPushAlarmAlertBroadcastReceiver" -> Receiver::class.java
            "o62.d" -> if (changed || newer) ChangedTask::class.java else Task::class.java
            "$HOST_CODE.notification.localpush.background.BackgroundPlaybackPushExperiment" -> Experiment::class.java
            else -> error("Unexpected shared notification or playback hook: $name")
        }
    }

    @Test fun onlyLocalCampaignsFollowChoice55AtDispatch() {
        for (newer in listOf(false, true)) {
            val gates = Capture()
            installMarketingChoices(loader(false, newer), gates)
            assertEquals(setOf("a", "g", "onReceive", "e"), gates.hooks.keys.map { it.name }.toSet())
            assertEquals(setOf(Config::class.java, Scheduler::class.java, Receiver::class.java, Task::class.java),
                gates.hooks.keys.map { it.declaringClass }.toSet())
            for (disabled in listOf(0, 45, 55, 0)) {
                gates.disabled = disabled
                gates.hooks.values.forEach { assertEquals(disabled == 55, it(null, emptyList())) }
            }
        }
    }

    @Test fun missingConfigOrChangedExperimentDoesNotDisableKnownAlarmPaths() {
        val gates = Capture()
        installMarketingChoices(loader(true), gates)
        assertEquals(setOf("g", "onReceive"), gates.hooks.keys.map { it.name }.toSet())
    }
}
