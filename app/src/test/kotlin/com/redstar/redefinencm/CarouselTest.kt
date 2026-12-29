package com.redstar.redefinencm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarouselTest {
    @Test fun shortLandscapeFitsFiveCoversWithoutShrinkingCaptions() {
        val extra = 42 + 121 + 79
        val cover = requireNotNull(compactCoverSize(2274, 701, 2.625f, 864, extra))
        assertEquals(417, cover)
        assertTrue(cover * 5 + 4 * 26 + 2 * 42 <= 2274)
        assertEquals(659, cover + extra)
    }

    @Test fun overlaidMiniPlayerLeavesSpaceForCaptionAndControls() {
        assertEquals(346, cardHeight(417, 121, 701 - 292 - 42, 2.625f))
        assertEquals(538, cardHeight(417, 121, 701 - 42, 2.625f))
        assertEquals(538, cardHeight(417, 121, 120, 2.625f))
    }

    @Test fun heightCapsTheCoverButNeverCreatesTinyItems() {
        assertEquals(139, compactCoverSize(700, 239, 1f, 260, 92))
        assertNull(compactCoverSize(700, 210, 1f, 260, 92))
        assertNull(compactCoverSize(480, 320, 1f, 240, 92))
        assertNull(compactCoverSize(820, 400, 1f, 176, 92))
    }
}
