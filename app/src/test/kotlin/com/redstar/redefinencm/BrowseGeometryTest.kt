package com.redstar.redefinencm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseGeometryTest {
    @Test fun recommendationsUseActualFoldOrLeaveTheNativeCarouselsStacked() {
        assertEquals(PageFold(269, 269), recommendationColumns(608, 329, 190, 10, null))
        val offCentre = PageFold(311, 337)
        assertEquals(offCentre, recommendationColumns(780, 330, 190, 10, offCentre))
        assertNull(recommendationColumns(608, 330, 190, 10, offCentre))
        assertNull(recommendationColumns(900, 330, 190, 10, PageFold(168, 188)))
    }

    @Test fun touchDockStaysInUsablePanesWithAsymmetricCutouts() {
        val fold = PageFold(330, 354)
        val dock = requireNotNull(dockPlacement(820, 740, 1f, 1f, 5, 20, 12, 24, fold))
        assertTrue(dock.moves)
        assertEquals(32, dock.left)
        assertTrue(dock.left + dock.width <= fold.before)
        assertTrue(dock.right >= fold.after)
        assertEquals(796, dock.right + dock.width)
        assertEquals(32, dock.lift)
        val pinned = requireNotNull(dockPlacement(820, 740, 1f, 1.3f, 5, 20, 12, 24, fold))
        assertFalse(pinned.moves)
        assertTrue(pinned.left >= fold.after)
        assertNull(dockPlacement(820, 740, 1f, 2f, 5, 20, 12, 24, fold))
    }

    @Test fun gridAndReadingMeasureScaleWithAvailableWidthAndFont() {
        assertEquals(0, browseGutter(390, 1f, 760))
        assertEquals(16, browseGutter(528, 1f, 760))
        assertEquals(48, browseGutter(1200, 2f, 760))
        assertEquals(220, browseGutter(1200, 1f, 760))
        assertEquals(120, browseGutter(1200, 1f, 960))
        assertEquals(1, browseSpanCount(1, 900, 1f, 1f))
        assertEquals(5, browseSpanCount(3, 900, 1f, 1f))
        assertEquals(3, browseSpanCount(3, 900, 1f, 1.5f))
        assertEquals(5, browseSpanCount(3, 1800, 2f, 1f))
        assertEquals(8, browseSpanCount(3, 3000, 1f, 1f))
    }

    @Test fun imeAndNavigationBarAreCountedOnceAfterResize() {
        assertEquals(24, coveredTail(760, 760, 24, 0))
        assertEquals(0, coveredTail(710, 760, 24, 0))
        assertEquals(280, coveredTail(760, 760, 24, 280))
        assertEquals(0, coveredTail(480, 760, 24, 280))
        assertEquals(20, coveredTail(500, 760, 24, 280))
    }
}
