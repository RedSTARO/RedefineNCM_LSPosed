package com.redstar.redefinencm

import android.content.Context
import com.redstar.adaptive.WindowSession

internal data class Options(
    val player: Boolean = true,
    val lyrics: Boolean = true,
    val motion: Boolean = true,
    val netease: Boolean = true,
    val ttml: Boolean = false,
    val translations: Boolean = true,
    val roman: Boolean = false,
    val floatingDock: Boolean = false,
    val blockLyricSwipe: Boolean = true,
    val adaptive: Boolean = true,
    val landscape: Boolean = false,
) {
    fun values() = mapOf("player" to player, "lyrics" to lyrics, "motion" to motion,
        "netease" to netease, "ttml" to ttml, "translations" to translations, "roman" to roman,
        FLOATING_DOCK to floatingDock, BLOCK_LYRIC_SWIPE to blockLyricSwipe, ADAPTIVE to adaptive,
        WindowSession.LANDSCAPE to landscape)

    fun save(context: Context) = preferences(context).edit().also { editor ->
        values().forEach { (key, value) -> editor.putBoolean(key, value) }
    }.apply()

    companion object {
        private const val FILE = "com.redstar.redefinencm.options"
        const val FLOATING_DOCK = "floatingDock"
        const val ADAPTIVE = "adaptiveWindow"
        const val BLOCK_LYRIC_SWIPE = "blockLyricSwipe"

        fun preferences(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

        fun load(context: Context): Options {
            val values = preferences(context).all
            fun flag(key: String, fallback: Boolean) = values[key] as? Boolean ?: fallback
            return Options().run {
                Options(flag("player", player),
                    flag("lyrics", lyrics), flag("motion", motion), flag("netease", netease),
                    flag("ttml", ttml), flag("translations", translations), flag("roman", roman),
                    flag(FLOATING_DOCK, floatingDock),
                    flag(BLOCK_LYRIC_SWIPE, blockLyricSwipe), flag(ADAPTIVE, adaptive),
                    flag(WindowSession.LANDSCAPE, landscape))
            }
        }
    }
}
