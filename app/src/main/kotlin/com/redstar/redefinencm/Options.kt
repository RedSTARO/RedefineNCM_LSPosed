package com.redstar.redefinencm

import android.content.Context

internal data class Options(
    val player: Boolean = true,
    val lyrics: Boolean = true,
    val motion: Boolean = true,
    val netease: Boolean = true,
    val ttml: Boolean = false,
    val translations: Boolean = true,
    val roman: Boolean = false,
    val floatingDock: Boolean = false,
) {
    fun save(context: Context) {
        preferences(context).edit()
            .putBoolean("player", player).putBoolean("lyrics", lyrics)
            .putBoolean("motion", motion).putBoolean("netease", netease)
            .putBoolean("ttml", ttml).putBoolean("translations", translations)
            .putBoolean("roman", roman).putBoolean(FLOATING_DOCK, floatingDock).apply()
    }

    companion object {
        private const val FILE = "com.redstar.redefinencm.options"
        const val FLOATING_DOCK = "floatingDock"

        fun preferences(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

        fun load(context: Context): Options {
            val values = preferences(context).all
            fun flag(key: String, fallback: Boolean) = values[key] as? Boolean ?: fallback
            return Options().run {
                Options(flag("player", player),
                    flag("lyrics", lyrics), flag("motion", motion), flag("netease", netease),
                    flag("ttml", ttml), flag("translations", translations), flag("roman", roman),
                    flag(FLOATING_DOCK, floatingDock))
            }
        }
    }
}
