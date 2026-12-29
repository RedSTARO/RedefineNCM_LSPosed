package com.redstar.redefinencm

import android.app.Activity
import android.os.Bundle
import android.util.Log
import com.redstar.adaptive.WindowPolicy
import com.redstar.adaptive.WindowSession

/** Covers native, React Native, Web and fragment hosts in the music application's UI process. */
internal class AdaptivePages {
    val policy = WindowPolicy()
    private val bindings = mutableMapOf<Activity, Binding>()

    private fun supports(page: Activity): Boolean {
        if (page.isDestroyed || page.isFinishing || page.window?.isFloating != false) return false
        val name = page.javaClass.name
        return name.startsWith("$HOST_CODE.") || name.startsWith("com.netease.play.")
    }

    fun orientation(page: Activity, requested: Int): Int = policy.orientation(page, requested) {
        if (supports(page)) Options.preferences(page).takeIf { it.getBoolean(Options.ADAPTIVE, true) } else null
    }

    fun created(page: Activity, state: Bundle?) = policy.created(page, state)
    fun save(page: Activity, state: Bundle) = guarded {
        if (supports(page) && Options.preferences(page).getBoolean(Options.ADAPTIVE, true)) policy.save(page, state)
    }

    fun resume(page: Activity, main: MainPages?) = guarded {
        if (!supports(page)) return@guarded
        val binding = bindings.getOrPut(page) { Binding(page) }
        binding.main = main
        binding.window.start()
    }

    fun stop(page: Activity) = guarded { bindings.remove(page)?.window?.stop() }

    private inner class Binding(page: Activity) {
        var main: MainPages? = null
        // The original player, its replacement and MV fullscreen own their media surfaces.
        private val player = page.javaClass.name == "$HOST_CODE.activity.PlayerActivity" ||
            page.javaClass.name == "$HOST_CODE.activity.PlayerLandscapeActivity"
        private val pages = if (player) null else BrowsePages(page)
        val window = WindowSession(page, policy, Options.preferences(page), Options.ADAPTIVE,
            browse = !player, observeHinge = !player) { frame, enabled ->
            val layout = frame?.takeIf { enabled && (it.statusVisible || it.captionTop > 0 || it.ime) }
            main?.windowChanged(layout)
            if (layout == null) pages?.restore() else pages?.update(layout)
        }
    }

    private inline fun guarded(action: () -> Unit) {
        try { action() } catch (error: Throwable) {
            if (error !is Exception && error !is LinkageError) throw error
            Log.w(TAG, "Window adaptation unavailable: ${error.javaClass.simpleName}")
        }
    }
}
