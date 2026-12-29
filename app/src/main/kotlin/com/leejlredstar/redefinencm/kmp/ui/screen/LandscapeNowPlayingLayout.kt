/*
 * Copyright (c) 2026 RedefineNCM KMP contributors.
 * SPDX-License-Identifier: AGPL-3.0-only
 * Source: RedSTARO/RedefineNCM_KMP@8c2cc52, shared/src/commonMain/kotlin/com/leejlredstar/redefinencm/kmp/ui/screen/LandscapeNowPlayingLayout.kt
 * Modified 2026-12-29 for LSPosed: fit square, book and tabletop playback windows.
 */
package com.leejlredstar.redefinencm.kmp.ui.screen

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.leejlredstar.redefinencm.kmp.ui.component.ExpressiveLayout
import com.leejlredstar.redefinencm.kmp.ui.component.PlaybackFold
import com.leejlredstar.redefinencm.kmp.ui.component.hasExpandedPlaybackWidth
import com.leejlredstar.redefinencm.kmp.ui.component.placementIn
import kotlin.math.roundToInt

/** Classify the window before subtracting gesture/IME insets; measure each pane after them. */
internal fun canSpreadPlayback(width: Dp, height: Dp): Boolean =
    hasExpandedPlaybackWidth(width) || (width >= 520.dp && width > height)

internal data class LandscapePlayerPanes(val deck: IntRect, val lyrics: IntRect, val collapse: IntRect)

/**
 * The deck requires five independent 48dp controls. A book keeps the hinge between columns;
 * on a tabletop keep text upright at the top and put the transport below, within reach.
 */
internal fun landscapePlayerPanes(
    full: IntRect,
    density: Density,
    fold: PlaybackFold?,
    wideWindow: Boolean,
): LandscapePlayerPanes? = with(density) {
    val minDeck = ExpressiveLayout.MinimumTouchTarget.roundToPx() * 5
    val minLyrics = 184.dp.roundToPx()
    val minHeight = 192.dp.roundToPx()
    val gutter = 12.dp.roundToPx()
    if (full.height < minHeight) return null
    val placement = fold?.placementIn(full)
    if (placement != null) {
        val (first, second) = placement.split ?: return null
        if (first.right <= second.left) {
            if (first.width < minDeck + 2 * gutter || second.width < minLyrics + 2 * gutter) return null
            LandscapePlayerPanes(
                deck = first.copy(left = first.left + gutter, right = first.right - gutter),
                lyrics = second.copy(left = second.left + gutter, right = second.right - gutter),
                collapse = collapseButtonBounds(first),
            )
        } else {
            if (first.height < minHeight || second.height < minHeight || second.width < minDeck + 2 * gutter) return null
            val collapse = collapseButtonBounds(second)
            // On wider tables reserve a side rail instead of charging the deck another 48dp of height.
            val start = if (second.right - collapse.right >= minDeck + 2 * gutter) collapse.right else second.left
            val side = maxOf(gutter, (first.width - 760.dp.roundToPx()) / 2)
            LandscapePlayerPanes(
                deck = second.copy(left = start + gutter, right = second.right - gutter),
                lyrics = first.copy(left = first.left + side, right = first.right - side),
                collapse = collapse,
            )
        }
    } else {
        if (!wideWindow || full.width.toDp() < 460.dp) return null
        // Limit the canvas on very wide desktops; the two columns should not drift apart as
        // the window becomes wider without gaining any height.
        val canvasWidth = minOf(full.width, maxOf((full.height * 2.4f).roundToInt(), 760.dp.roundToPx()), 1520.dp.roundToPx())
        val start = full.left + (full.width - canvasWidth) / 2
        // Keep five 48dp targets in the left column, even when height limits the cover.
        val compact = canvasWidth.toDp() < 540.dp
        val side = if (compact) 8.dp.roundToPx() else (canvasWidth * 0.048f).roundToInt()
        val deckStart = start + side
        val gap = (if (compact) 12.dp else 16.dp).roundToPx()
        val lyricStart = maxOf(start + (canvasWidth * 0.483f).roundToInt(), deckStart + minDeck + gap)
        val lyricEnd = start + canvasWidth - side
        if (lyricEnd - lyricStart < minLyrics) return null
        LandscapePlayerPanes(
            deck = IntRect(deckStart, full.top, lyricStart - gap, full.bottom),
            lyrics = IntRect(lyricStart, full.top, lyricEnd, full.bottom),
            collapse = collapseButtonBounds(full),
        )
    }
}

private fun Density.collapseButtonBounds(pane: IntRect): IntRect {
    val left = pane.left + ExpressiveLayout.PageHorizontalPadding.roundToPx()
    val size = ExpressiveLayout.MinimumTouchTarget.roundToPx()
    return IntRect(left, pane.top, left + size, pane.top + size)
}

internal fun landscapeDeckWidth(available: Dp, height: Dp): Dp =
    maxOf(height * 0.47f, available * 0.9f).coerceIn(244.dp, 500.dp).coerceAtMost(available)

internal fun landscapeCoverSize(width: Int, height: Int, deckHeight: Int, gap: Int): Int =
    minOf(width, height - deckHeight - gap).coerceAtLeast(0)
