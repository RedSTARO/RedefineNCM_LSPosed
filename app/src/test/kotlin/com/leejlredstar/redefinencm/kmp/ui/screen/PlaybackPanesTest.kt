// SPDX-License-Identifier: AGPL-3.0-only
package com.leejlredstar.redefinencm.kmp.ui.screen

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.leejlredstar.redefinencm.kmp.ui.adaptive.WindowFold
import com.leejlredstar.redefinencm.kmp.ui.amll.amllLyricViewport
import com.leejlredstar.redefinencm.kmp.ui.amll.inlineLyricVisuals
import com.leejlredstar.redefinencm.kmp.ui.amll.nativeAmllPanes
import com.leejlredstar.redefinencm.kmp.ui.amll.sharedControllerHeight
import com.leejlredstar.redefinencm.kmp.ui.component.PlaybackFold
import com.redstar.redefinencm.amll.calculateAmllLyricVisualParameters
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPanesTest {
    private val density = Density(1f, fontScale = 2f)

    @Test fun squareAndPortraitInnerScreensKeepLyricsNextToTheDeck() {
        for ((w, h) in listOf(600 to 600, 720 to 960, 960 to 720, 520 to 320, 1440 to 300)) {
            val full = IntRect(0, 0, w - 32, h - 64)
            val spread = canSpreadPlayback(w.dp, h.dp)
            val panes = checkNotNull(landscapePlayerPanes(full, density, null, spread))
            assertTrue(panes.deck.width >= 240 && panes.lyrics.width >= 200)
            assertTrue(panes.deck.right < panes.lyrics.left && panes.lyrics.right <= full.right)
            val (lyrics, console) = nativeAmllPanes(full, density, null, spread)
            assertEquals(lyrics.right, console.left)
            assertEquals(full.right, console.right)
        }
        assertFalse(canSpreadPlayback(412.dp, 892.dp))
        val narrow = IntRect(0, 0, 360, 492)
        assertNull(landscapePlayerPanes(narrow, density, null, false))
        assertEquals(narrow to narrow, nativeAmllPanes(narrow, density, null, false))
        val afterInsets = IntRect(0, 0, 460, 224)
        val short = checkNotNull(landscapePlayerPanes(afterInsets, density, null, true))
        assertTrue(short.deck.width >= 240 && short.lyrics.width >= 184)
    }

    @Test fun bookProjectsASeamAndAnOpaqueHingeInsideGestureInsets() {
        val full = IntRect(0, 0, 656, 720)
        for (gap in listOf(0, 16)) {
            val fold = PlaybackFold(WindowFold(IntRect(324, 0, 324 + gap, 800), true, gap > 0), IntOffset(24, 32))
            val panes = checkNotNull(landscapePlayerPanes(full, density, fold, true))
            assertTrue(panes.deck.right < 300 && panes.lyrics.left > 300 + gap)
            val (lyrics, console) = nativeAmllPanes(full, density, fold, true)
            assertEquals(300, lyrics.right)
            assertEquals(300 + gap, console.left)
        }
    }

    @Test fun tabletopPlacesLyricsAboveTheFoldAndAllDeckActionsBelow() {
        val full = IntRect(0, 0, 400, 624)
        val fold = PlaybackFold(WindowFold(IntRect(0, 312, 432, 332), false, true), IntOffset(16, 24))
        val panes = checkNotNull(landscapePlayerPanes(full, density, fold, false))
        assertEquals(288, panes.lyrics.bottom)
        assertEquals(308, panes.deck.top)
        assertTrue(panes.collapse.top >= panes.deck.top && panes.collapse.right <= panes.deck.left)
        val scene = panes.placeDeck(panes.deckLayout(density), 210, density)
        assertTrue(scene.controls.top >= 308 && scene.footer.bottom <= 288)
        assertEquals(288, scene.words.bottom)
        assertTrue(scene.words.contains(scene.footer.center))
        assertEquals(scene.footer.top / 2.0, scene.lyricAnchor * scene.words.height, 1.0)
        val window = panes.inWindow(IntRect(16, 24, 416, 648), IntRect(0, 0, 432, 680), null)
        assertEquals(0, window.lyricCanvas.top)
        assertEquals(312, window.lyricCanvas.bottom)
        assertEquals(332, window.deck.top)
        val (lyrics, console) = nativeAmllPanes(full, density, fold, false)
        assertEquals(288, lyrics.bottom)
        assertEquals(308, console.top)
        assertEquals(288, amllLyricViewport(lyrics, 24, fold).bottom)
        val (artwork, controls) = nowPlayingPanes(full, density, fold, false)
        assertEquals(lyrics, artwork)
        assertEquals(console, controls)
    }

    @Test fun clippedHingeDoesNotPutButtonsUnderAnObstruction() {
        val full = IntRect(0, 0, 632, 400)
        val fold = PlaybackFold(WindowFold(IntRect(-10, 0, 48, 400), true, true), IntOffset.Zero)
        assertNull(landscapePlayerPanes(full, density, fold, true))
        assertEquals(48, nowPlayingPanes(full, density, fold, true).second.left)
        assertEquals(48, nativeAmllPanes(full, density, fold, true).second.left)
    }

    @Test fun fractionalDensitiesKeepFiveSeparateTransportTargets() {
        for (dpi in listOf(1f, 1.4f, 2.625f, 2.8f, 3.5f)) with(Density(dpi)) {
            val full = IntRect(0, 0, 496.dp.roundToPx(), 256.dp.roundToPx())
            val panes = checkNotNull(landscapePlayerPanes(full, this, null, true))
            val width = panes.deckLayout(this).bounds.width
            assertTrue(width >= 5 * 48.dp.roundToPx())
            assertEquals(48.dp.roundToPx(), panes.collapse.width)
        }
    }

    @Test fun unfoldedPlayerKeepsOriginalLyricTypeBesideTheSmallerDeck() = with(Density(2.75f)) {
        val safe = IntRect(0, 140, 2364, 1672)
        val full = IntRect(0, 0, safe.width, safe.height)
        val panes = checkNotNull(landscapePlayerPanes(full, this, null, true))
            .inWindow(safe, IntRect(0, 0, 2364, 1672), null)
        val deck = panes.deckLayout(this)
        val controls = 2 * 48.dp.roundToPx() + deck.transportHeight.roundToPx()
        val scene = panes.placeDeck(deck, controls, this)
        val cover = checkNotNull(scene.cover)
        assertEquals(cover.width, cover.height)
        assertEquals(scene.controls.width, cover.width)
        assertTrue(cover.width in 720..740)
        assertTrue(deck.scale in 0.86f..0.89f)
        assertEquals(24f, deck.footerIconSize.value, 0.25f)
        assertTrue(cover.left >= panes.collapse.right + 8.dp.roundToPx())
        assertTrue(abs((cover.top - safe.top) - (safe.bottom - scene.controls.bottom)) <= 1)
        assertEquals(0, scene.words.top)
        assertEquals(1672, scene.words.bottom)
        assertEquals(140, panes.collapse.top)
        assertEquals(160.dp.roundToPx(), scene.footer.width)
        assertEquals(scene.words.right, scene.footer.right)
        assertEquals(scene.controls.bottom, scene.footer.bottom)
        val visuals = inlineLyricVisuals(scene.words.width.toDp(), scene.words.height.toDp(), scene.lyricAnchor, false)
        assertEquals(cover.center.y.toDouble(), scene.words.top + visuals.alignPosition * scene.words.height, 1.0)
        assertEquals(88.72f, visuals.baseFontSizeSp.dp.toPx(), 0.1f)
        val padding = visuals.lineVerticalPaddingDp + visuals.androidLineInsetEm * visuals.baseFontSizeSp
        assertEquals(0.18f * visuals.baseFontSizeSp, padding, 0.01f)
        assertEquals(0.2f, visuals.inactiveLineOpacity, 0f)
        assertEquals(0.8f, visuals.blurDistanceScale, 0f)
        assertEquals(400, visuals.transitionDurationMs)
        assertTrue(visuals.springEnabled)
        val standalone = calculateAmllLyricVisualParameters(400f, 600f, false)
        assertEquals(0.35, standalone.alignPosition, 0.0)
        assertEquals(32f, standalone.baseFontSizeSp, 0f)
        assertEquals(0.22f, standalone.androidLineInsetEm, 0f)
        assertEquals(0.2f, standalone.inactiveLineOpacity, 0f)
    }

    @Test fun transparentBarsExtendOnlyTheCanvasAndOpaqueChromeStillBoundsIt() {
        val full = IntRect(0, 0, 824, 512)
        val local = checkNotNull(landscapePlayerPanes(full, density, null, true))
        val safe = IntRect(16, 48, 840, 560)
        val window = IntRect(0, 0, 880, 592)
        val panes = local.inWindow(safe, window, null)
        assertEquals(local.lyrics.left + safe.left, panes.lyricCanvas.left)
        assertEquals(window.height, panes.lyricCanvas.height)
        val rtl = panes.placeDeck(panes.deckLayout(density), 160, density, LayoutDirection.Rtl)
        assertEquals(panes.lyricCanvas.left, rtl.footer.left)
        assertTrue(rtl.footer.bottom <= safe.bottom && rtl.controls.top >= safe.top)
        val ime = local.inWindow(safe, window.copy(top = 32, bottom = safe.bottom), null)
        assertEquals(32, ime.lyricCanvas.top)
        assertEquals(safe.bottom, ime.lyricCanvas.bottom)
        val hinge = WindowFold(IntRect(0, 20, 880, 40), isVertical = false, isOccluding = true)
        assertEquals(40, local.inWindow(safe, window, hinge).lyricCanvas.top)
        val lower = hinge.copy(bounds = IntRect(0, 568, 880, 580))
        assertEquals(568, local.inWindow(safe, window, lower).lyricCanvas.bottom)
    }

    @Test fun shortOuterDisplayKeepsRoomAroundTheCoverAndFiveFullButtons() = with(Density(2.75f)) {
        val safe = IntRect(0, 0, 1712, 1168 - 140)
        val panes = checkNotNull(landscapePlayerPanes(safe, this, null, true))
        val deck = panes.deckLayout(this)
        val controls = 2 * 48.dp.roundToPx() + deck.transportHeight.roundToPx()
        val scene = panes.placeDeck(deck, controls, this)
        val cover = checkNotNull(scene.cover)
        assertTrue(cover.width in 370..400)
        assertTrue(cover.top >= panes.collapse.bottom && cover.bottom < scene.controls.top)
        assertEquals(5 * 48.dp.roundToPx(), scene.controls.width)
        assertEquals(scene.controls.bottom, scene.footer.bottom)
    }

    @Test fun resizedDeckAndReadingAreaStayWithinTheirOwnPanes() {
        for (dpi in listOf(1f, 1.4f, 2.625f, 2.75f, 3.5f)) with(Density(dpi, fontScale = 2f)) {
            for ((w, h) in listOf(496 to 192, 520 to 240, 640 to 360, 740 to 920, 900 to 430, 1800 to 1000)) {
                val full = IntRect(0, 0, w.dp.roundToPx(), h.dp.roundToPx())
                val panes = checkNotNull(landscapePlayerPanes(full, this, null, true))
                val deck = panes.deckLayout(this)
                val controls = minOf(232.dp.roundToPx(), deck.bounds.height)
                val scene = panes.placeDeck(deck, controls, this)
                assertTrue(scene.controls.width >= 5 * 48.dp.roundToPx())
                assertTrue(scene.controls.left >= panes.deck.left && scene.controls.right <= panes.deck.right)
                assertTrue(!panes.collapse.overlaps(scene.controls))
                assertTrue(scene.controls.bottom <= full.bottom)
                scene.cover?.let {
                    assertTrue(!panes.collapse.overlaps(it) && it.top >= panes.deck.top)
                    assertTrue(it.bottom < scene.controls.top && it.right < scene.words.left)
                }
                assertEquals(panes.lyrics, scene.words)
                assertTrue(scene.footer.top - scene.words.top >= 96.dp.roundToPx())
                assertTrue(scene.words.contains(scene.footer.center))
                assertTrue(scene.footer.left >= scene.words.left && scene.footer.right <= scene.words.right)
                assertEquals(scene.controls.bottom, scene.footer.bottom)
                val visual = inlineLyricVisuals(scene.words.width.toDp(), scene.words.height.toDp(), scene.lyricAnchor, true)
                assertFalse(visual.springEnabled || visual.animatedScrollEnabled)
                val original = calculateAmllLyricVisualParameters(
                    scene.words.width.toDp().value, scene.words.height.toDp().value, reducedMotion = true,
                )
                assertEquals(original.baseFontSizeSp, visual.baseFontSizeSp, 0f)
                assertEquals(original.subLineFontSizeSp, visual.subLineFontSizeSp, 0f)
                assertEquals(original.inactiveLineOpacity, visual.inactiveLineOpacity, 0f)
                assertEquals(original.blurDistanceScale, visual.blurDistanceScale, 0f)
                assertEquals(original.transitionDurationMs, visual.transitionDurationMs)
                assertTrue(visual.lineVerticalPaddingDp < original.lineVerticalPaddingDp)
                assertTrue(visual.minGroupHeightDp >= 48f)
            }
        }
    }

    @Test fun compactOverlayNeverTakesTheCloseAndRetryRows() {
        for (height in listOf(152, 160, 200, 250, 360, 480, 720)) {
            val remaining = height.dp - sharedControllerHeight(height.dp)
            assertTrue(remaining >= 96.dp)
        }
        val (lyrics, controls) = nativeAmllPanes(IntRect(0, 0, 320, 128), density, null, false)
        assertEquals(lyrics.right, controls.left)
    }
}
