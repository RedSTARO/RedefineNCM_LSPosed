// SPDX-License-Identifier: AGPL-3.0-only
package com.leejlredstar.redefinencm.kmp.ui.screen

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.leejlredstar.redefinencm.kmp.ui.adaptive.WindowFold
import com.leejlredstar.redefinencm.kmp.ui.amll.amllLyricViewport
import com.leejlredstar.redefinencm.kmp.ui.amll.nativeAmllPanes
import com.leejlredstar.redefinencm.kmp.ui.amll.sharedControllerHeight
import com.leejlredstar.redefinencm.kmp.ui.component.PlaybackFold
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
            val width = landscapeDeckWidth(panes.deck.width.toDp(), panes.deck.height.toDp())
            assertTrue(width.roundToPx() >= 5 * 48.dp.roundToPx())
            assertEquals(48.dp.roundToPx(), panes.collapse.width)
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
