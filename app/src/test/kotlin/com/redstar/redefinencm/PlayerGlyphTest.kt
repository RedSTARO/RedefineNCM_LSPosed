package com.redstar.redefinencm

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import com.leejlredstar.redefinencm.kmp.ui.component.playModeIcon
import com.leejlredstar.redefinencm.kmp.ui.icon.AppIcons
import com.leejlredstar.redefinencm.kmp.ui.icon.LandscapePlayerIcons
import com.leejlredstar.redefinencm.kmp.ui.icon.PortraitIslandIcons
import org.junit.Assert.*
import org.junit.Test

class PlayerGlyphTest {
    private fun ImageVector.drawing() = root[0] as VectorGroup

    @Test fun portraitIslandRetainsItsOriginalSymbolsAndModeMapping() {
        with(PortraitIslandIcons) {
            for (icon in listOf(KeyboardArrowDown, PlayArrow, Pause, Favorite, FavoriteBorder, QueueMusic, Comment)) {
                assertEquals(960f, icon.viewportWidth, 0f)
                assertEquals(960f, icon.drawing().translationY, 0f)
            }
            assertTrue(SkipPrevious.root[0] is VectorPath && SkipNext.root[0] is VectorPath)
            for (mode in PlayMode.entries) {
                assertEquals(playModeIcon(mode).name, playMode(mode).name)
                assertNotSame(playModeIcon(mode), playMode(mode))
            }
        }
    }

    @Test fun sharedPlayerControlsUseOneGridAndRoundedStrokes() {
        val controls = with(AppIcons) {
            listOf(PlayArrow, Pause, SkipPrevious, SkipNext, Favorite, FavoriteBorder,
                QueueMusic, Comment, FormatQuote, KeyboardArrowDown, Refresh)
        } + PlayMode.entries.map(::playModeIcon)
        for (icon in controls) {
            assertEquals(24.dp, icon.defaultWidth)
            assertEquals(24.dp, icon.defaultHeight)
            assertEquals(24f, icon.viewportWidth, 0f)
            assertEquals(24f, icon.viewportHeight, 0f)
            assertTrue(icon.name, icon.drawing().size > 0)
            for (node in icon.drawing()) {
                val path = node as VectorPath
                assertTrue(icon.name, path.pathData.isNotEmpty())
                if (path.stroke != null) {
                    assertEquals(StrokeCap.Round, path.strokeLineCap)
                    assertEquals(StrokeJoin.Round, path.strokeLineJoin)
                }
            }
        }
    }

    @Test fun controlsKeepTheirGeometryWhenSwitchingStateOrOrientation() {
        val previous = AppIcons.SkipPrevious.drawing()
        val next = AppIcons.SkipNext.drawing()
        assertEquals(-next.scaleX, previous.scaleX, 0f)
        assertEquals(next[0], previous[0])
        assertEquals(AppIcons.FavoriteBorder.drawing()[0], AppIcons.Favorite.drawing()[1])
        assertNotNull((AppIcons.Favorite.drawing()[0] as VectorPath).fill)
        assertSame(AppIcons.PlayArrow, LandscapePlayerIcons.Play)
        assertSame(AppIcons.Pause, LandscapePlayerIcons.Pause)
        assertSame(AppIcons.QueueMusic, LandscapePlayerIcons.Queue)
        assertSame(AppIcons.FormatQuote, LandscapePlayerIcons.Lyrics)
    }
}
