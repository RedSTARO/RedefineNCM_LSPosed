package com.redstar.redefinencm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.lang.reflect.Method

/** Marketing shares netease_music with other notifications. Never mute that channel,
 * PushManager (including LOGIN_PROTECT_CHECK), the music service, or Android's alarm manager. */
internal fun installMarketingChoices(loader: ClassLoader, gates: SlimGates) {
    fun bind(vararg names: String, resolve: (Class<*>) -> Method) {
        val target = names.firstNotNullOfOrNull { name ->
            slimSignature { resolve(loader.loadClass(name)) }
        } ?: return
        gates.before(target) { _, _ -> gates.off(55) }
    }

    // LocalPushConfig.initRemoteLocalPush reads networkThrottle#localPush and
    // registers its config receiver. Leave reset, cancellation and ordinary clock alarms intact.
    val context = Context::class.java
    val local = "$HOST_CODE.module.alarmclock.localpush"
    bind("g50.b", "q50.b") { config ->
        config.slimMethod("b", java.lang.Boolean.TYPE)
        config.slimMethod("c", Void.TYPE)
        config.slimMethod("a", Void.TYPE, context)
    }
    // A config refresh may already be running. Stop scheduling, not c (which also
    // cancels stale alarms), and handle LocalPushForOnce alarms scheduled before the toggle.
    bind("g50.a", "q50.a") { scheduler ->
        scheduler.slimMethod("d", Void.TYPE, context, static = true)
        scheduler.slimMethod("g", Void.TYPE, context, loader.loadClass("$local.LocalPushMeta"), static = true)
    }
    bind("$local.LocalPushAlarmAlertBroadcastReceiver") { receiver ->
        require(BroadcastReceiver::class.java.isAssignableFrom(receiver))
        receiver.slimMethod("onReceive", Void.TYPE, context, Intent::class.java)
    }
    // In 9.6.48 o62.d still declares e()V, but no longer owns this experiment.
    bind("z52.d", "o62.d") { task ->
        val experiment = loader.loadClass("$HOST_CODE.notification.localpush.background.BackgroundPlaybackPushExperiment")
        task.slimMethod("c", experiment, hidden = true)
        task.slimMethod("e", Void.TYPE)
    }
}
