/*
 * Copyright (c) 2026 RedefineNCM KMP contributors.
 * SPDX-License-Identifier: AGPL-3.0-only
 * Source: RedSTARO/RedefineNCM_KMP@8c2cc52, shared/src/commonMain/kotlin/com/leejlredstar/redefinencm/kmp/ui/screen/LandscapeNowPlayingLayout.kt
 * Modified 2026-12-29 for LSPosed: fit square, book and tabletop playback windows.
 * Modified 2026-12-31: share the measured artwork and transport axes with the lyric pane.
 * Modified 2026-12-31: reduce the left stack independently of the lyric pane and touch targets.
 * Modified 2026-12-31: separate the lyric canvas from the safe controls and their hit areas.
 */
package com.leejlredstar.redefinencm.kmp.ui.screen

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leejlredstar.redefinencm.kmp.ui.adaptive.WindowFold
import com.leejlredstar.redefinencm.kmp.ui.component.ExpressiveLayout
import com.leejlredstar.redefinencm.kmp.ui.component.PlaybackFold
import com.leejlredstar.redefinencm.kmp.ui.component.hasExpandedPlaybackWidth
import com.leejlredstar.redefinencm.kmp.ui.component.placementIn
import kotlin.math.roundToInt

/** Classify the window before subtracting gesture/IME insets; measure each pane after them. */
internal fun canSpreadPlayback(width: Dp, height: Dp): Boolean =
    hasExpandedPlaybackWidth(width) || (width >= 520.dp && width > height)

internal data class LandscapePlayerPanes(
    val deck: IntRect,
    val lyrics: IntRect,
    val collapse: IntRect,
    val lyricCanvas: IntRect = lyrics,
)

/** Only the scrolling column can paint under transparent bars. Keep physical pane coordinates. */
internal fun LandscapePlayerPanes.inWindow(
    safe: IntRect,
    drawing: IntRect,
    fold: WindowFold?,
): LandscapePlayerPanes {
    val pane = lyrics.translate(safe.topLeft)
    var top = if (pane.top == safe.top) minOf(pane.top, drawing.top) else pane.top
    var bottom = if (pane.bottom == safe.bottom) maxOf(pane.bottom, drawing.bottom) else pane.bottom
    val hinge = fold?.bounds
    if (hinge != null && hinge.right > pane.left && hinge.left < pane.right) {
        if (hinge.bottom <= pane.top) top = maxOf(top, hinge.bottom)
        if (hinge.top >= pane.bottom) bottom = minOf(bottom, hinge.top)
    }
    return LandscapePlayerPanes(
        deck = deck.translate(safe.topLeft),
        lyrics = pane,
        collapse = collapse.translate(safe.topLeft),
        lyricCanvas = pane.copy(top = top, bottom = bottom),
    )
}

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

private const val LeftDeckFactor = 0.88f
internal val LandscapeActionGap = 8.dp

private val LandscapePlayerPanes.sideBySide get() = deck.right <= lyrics.left

internal data class LandscapeDeck(
    val bounds: IntRect,
    val scale: Float,
    val footerIconSize: Dp,
    val transportHeight: Dp,
    val thumbnail: Dp?,
    val gap: Int,
)

/** Reserve the collapse row only if the actual stack, not its whole pane, intersects the button. */
internal fun LandscapePlayerPanes.deckLayout(density: Density): LandscapeDeck = with(density) {
    val height = deck.height.toDp()
    val short = height < 430.dp
    val baseScale = (height / 560.dp).coerceIn(0.875f, 1.1f)
    val factor = if (sideBySide) LeftDeckFactor else 1f
    val scale = (baseScale * factor).coerceAtLeast(0.8f)
    val transport = maxOf(ExpressiveLayout.MinimumTouchTarget, (if (short) 56.dp else 64.dp) * scale)
    val preferredWidth = minOf(height * 0.56f, deck.width.toDp() * 0.84f, 500.dp) * factor
    val width = preferredWidth.roundToPx().coerceIn(5 * ExpressiveLayout.MinimumTouchTarget.roundToPx(), deck.width)
    val rail = collapse.right + 8.dp.roundToPx()
    val left = maxOf(deck.left + (deck.width - width) / 2, rail).coerceAtMost(deck.right - width)
    val margin = if (short) 4.dp.roundToPx() else (height * 0.04f).roundToPx()
    val top = if (left < rail) collapse.bottom + 8.dp.roundToPx() else deck.top + margin
    val bounds = IntRect(left, top, left + width, deck.bottom - margin)
    val gap = (if (short) 12.dp * factor else 16.dp * scale).roundToPx()
    val title = maxOf(ExpressiveLayout.MinimumTouchTarget, (44f * scale).sp.toDp())
    val progress = ExpressiveLayout.MinimumTouchTarget + (16.sp.toDp() - 20.dp).coerceAtLeast(0.dp)
    val roomForCover = bounds.height - (title + progress + transport).roundToPx() - gap
    val thumbnail = when {
        roomForCover >= 88.dp.roundToPx() -> null
        bounds.height < 172.dp.roundToPx() -> ExpressiveLayout.MinimumTouchTarget
        else -> 68.dp * factor
    }
    LandscapeDeck(bounds, scale, 24.dp * baseScale, transport, thumbnail, gap)
}

internal data class LandscapePlacement(
    val cover: IntRect?,
    val controls: IntRect,
    val words: IntRect,
    val footer: IntRect,
    val lyricAnchor: Double,
)

/** Use the measured title, clock and controls, including font scaling and the native fallback. */
internal fun LandscapePlayerPanes.placeDeck(
    layout: LandscapeDeck,
    controlsHeight: Int,
    density: Density,
    direction: LayoutDirection = LayoutDirection.Ltr,
): LandscapePlacement = with(density) {
    val bounds = layout.bounds
    val coverSize = if (layout.thumbnail == null) {
        // A short phone is height-limited even when the five controls already use their minimum width.
        val room = (bounds.height - controlsHeight - layout.gap).coerceAtLeast(0)
        minOf(bounds.width, if (sideBySide) (room * LeftDeckFactor).roundToInt() else room)
    } else 0
    val stackHeight = controlsHeight + if (coverSize > 0) coverSize + layout.gap else 0
    val top = (deck.top + (deck.height - stackHeight) / 2).coerceIn(bounds.top, bounds.bottom - stackHeight)
    val cover = if (coverSize > 0) {
        val x = bounds.left + (bounds.width - coverSize) / 2
        IntRect(x, top, x + coverSize, top + coverSize)
    } else null
    val bottom = top + stackHeight
    val controls = IntRect(bounds.left, bottom - controlsHeight, bounds.right, bottom)

    // Tabletop panes have independent vertical axes. Never reach through the hinge.
    val footerBottom = if (sideBySide) bottom else lyrics.bottom - 4.dp.roundToPx()
    val footerWidth = 3 * ExpressiveLayout.MinimumTouchTarget.roundToPx() + 2 * LandscapeActionGap.roundToPx()
    val x = if (direction == LayoutDirection.Ltr) lyrics.right - footerWidth else lyrics.left
    val footer = IntRect(x, footerBottom - layout.transportHeight.roundToPx(), x + footerWidth, footerBottom)

    // Pin the active group in the unobstructed reading area, then map it into the *full* canvas.
    // Moving the window edge or adding a status bar must not move the group off the cover axis.
    val readingHeight = footer.top - lyrics.top
    val ideal = cover?.takeIf { sideBySide }?.center?.y ?: (lyrics.top + readingHeight / 2)
    val focusY = ideal.coerceIn(lyrics.top + readingHeight / 3, lyrics.top + readingHeight / 2)
    val anchor = (focusY - lyricCanvas.top).toDouble() / lyricCanvas.height
    LandscapePlacement(cover, controls, lyricCanvas, footer, anchor)
}
