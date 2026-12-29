// RedefineNCM_KMP@8c2cc52 (ui/icon/LandscapePlayerIcons.kt) — LSPosed Android port, 2026-12-15. SPDX-License-Identifier: AGPL-3.0-only
// Modified 2026-12-29: reuse the same player vectors across orientation changes.
package com.leejlredstar.redefinencm.kmp.ui.icon

/** The wide deck controls sizing; it doesn't need a second set of glyphs. */
internal object LandscapePlayerIcons {
    val Next get() = AppIcons.SkipNext
    val Previous get() = AppIcons.SkipPrevious
    val Play get() = AppIcons.PlayArrow
    val Pause get() = AppIcons.Pause
    val Lyrics get() = AppIcons.FormatQuote
    val Queue get() = AppIcons.QueueMusic
}
