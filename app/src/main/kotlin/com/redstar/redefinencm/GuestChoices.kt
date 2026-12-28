package com.redstar.redefinencm

import android.content.Context
import java.lang.reflect.Modifier

private const val VIP_LOGIN_HINT = "home@global_popup@newUserLoginSendVipConvertChannel"

internal fun installGuestChoices(loader: ClassLoader, gates: SlimGates) {
    // The current-page predicate and both minibar singletons must be from the same build.
    for ((isMine, pkg) in listOf("cd" to "dg0", "yd" to "ng0")) {
        if (slimSignature { installGuestStrip(loader, gates, isMine, pkg) } != null) break
    }
    slimSignature {
        // classes18 ja0.a$a.g: the campaign is one element of a shared popup response.
        // Never suppress the entire response, especially account and privacy notices.
        val hint = loader.loadClass("$HOST_CODE.module.hint.meta.Hint")
        val code = hint.slimMethod("getCode", String::class.java)
        val hints = loader.loadClass("$HOST_CODE.module.hint.meta.HintResource").slimMethod("getHints", List::class.java)
        gates.filterResult(hints) { result ->
            if (!gates.off(14) || result !is List<*>) result
            else result.filterNot { hint.isInstance(it) && code.invoke(it) == VIP_LOGIN_HINT }
                .takeIf { it.size != result.size } ?: result
        }
    }
    // NewUserListenMusicLoginGuideHelper.tryShow schedules dialog type 13.
    // Do not intercept TransparentDialogActivity, the login bridge or explicit sign-in.
    val show = listOf("nh0.h", "zh0.h").firstNotNullOfOrNull { name ->
        slimSignature {
            val helper = loader.loadClass(name)
            helper.slimMethod("c", java.lang.Long.TYPE, static = true)
            helper.slimMethod("d", java.lang.Long.TYPE, static = true)
            helper.slimMethod("e", Void.TYPE, Context::class.java, static = true)
        }
    } ?: return
    gates.before(show) { _, _ -> gates.off(14) }
}

private fun installGuestStrip(loader: ClassLoader, gates: SlimGates, isMine: String, pkg: String) {
    // 13 and 35 use the SAME minibar resource. cd()/yd() check the position for the
    // "mine" route, so tab reordering and filtering need no hard-coded indices.
    val main = loader.loadClass("$HOST_CODE.activity.MainActivity")
    val mine = main.slimMethod(isMine, java.lang.Boolean.TYPE)
    val selected = main.slimMethod("onPageSelected", Void.TYPE, Integer.TYPE)
    val resume = main.getDeclaredMethod("onResume")
    require(resume.returnType == Void.TYPE && !Modifier.isStatic(resume.modifiers))
    val resource = loader.loadClass("$HOST_CODE.module.minibar.dsl.MinibarGuestGuideResource")
    val native = loader.loadClass("$pkg.y")
    val manager = loader.loadClass("$pkg.d")
    val add = native.slimMethod("d", Void.TYPE, resource)
    val clear = native.slimMethod("h", Void.TYPE)
    manager.slimMethod("b", resource, hidden = true)
    val refresh = manager.slimMethod("d", Void.TYPE, hidden = true).apply { isAccessible = true }
    fun singleton(owner: Class<*>) = owner.getDeclaredField("a").also {
        require(it.type == owner && Modifier.isStatic(it.modifiers) && Modifier.isPublic(it.modifiers))
    }
    val nativeInstance = singleton(native)
    val managerInstance = singleton(manager)
    val state = GuestStripState(gates)
    fun update(activity: Any?) {
        if (!main.isInstance(activity)) return
        val hidden = state.change(mine.invoke(activity) as Boolean) ?: return
        // h() only removes GuestGuide, never NetOff. d() rechecks login status and
        // delegates priority handling to the original manager when the strip is allowed.
        if (hidden) clear.invoke(nativeInstance.get(null)) else refresh.invoke(managerInstance.get(null))
    }
    gates.before(add) { _, _ -> state.hidden() }
    gates.after(selected) { activity, _ -> update(activity) }
    gates.after(resume) { activity, _ -> update(activity) }
}

internal class GuestStripState(private val gates: SlimGates) {
    @Volatile private var mine: Boolean? = null
    private var previous: Boolean? = null

    fun hidden(): Boolean = when (mine) {
        true -> gates.off(35)
        false -> gates.off(13)
        null -> gates.off(13) && gates.off(35)
    }

    fun change(isMine: Boolean): Boolean? {
        mine = isMine
        val next = hidden()
        val old = previous
        previous = next
        return next.takeIf { next != old && (next || old == true) }
    }
}
