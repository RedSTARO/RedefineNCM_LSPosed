// SPDX-License-Identifier: AGPL-3.0-only
package com.redstar.redefinencm.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.leejlredstar.redefinencm.kmp.ui.theme.RedefineNCMTheme
import com.redstar.redefinencm.lyrics.LyricsState
import com.redstar.redefinencm.playback.Action
import com.redstar.redefinencm.playback.ClockAnchor
import com.redstar.redefinencm.playback.Media
import com.redstar.redefinencm.playback.Sample
import com.redstar.redefinencm.playback.Selection
import com.redstar.redefinencm.playback.TrackSnapshot
import com.redstar.redefinencm.playback.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w608dp-h860dp-port-mdpi")
class PortraitLyricIslandTest {
    @get:Rule val compose = playerComposeTestRule()

    @Test fun widePortraitFloatsOverLyricsAndReopensAfterTimeout() {
        val track = TrackSnapshot(Selection(1, 1, "test"), Sample(
            Media("test", "Night Crossing", "Northbound", 60_000), 1,
            ClockAnchor(6_000, 123L, 1f, Transport.PLAYING), Action.entries.toSet(),
        ))
        val position = mutableStateOf<Long?>(6_000L)
        val actions = mutableListOf<Action>()
        compose.setContent {
            RedefineNCMTheme {
                PlayerScreen(track, null, LyricsState.Missing, position, fullLyrics = true, motion = false,
                    showLyrics = true, onFullLyrics = {}, onClose = {}, onRetry = {},
                    onAction = { _, action, _ -> actions += action })
            }
        }
        val play = compose.onNodeWithContentDescription("暂停")
        val queue = compose.onNodeWithContentDescription("播放队列")
        val chip = compose.onNodeWithContentDescription("Night Crossing，播放控制")
        val button = play.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val strip = queue.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(strip.top - button.bottom >= 18f)
        assertEquals(56f, strip.height, 1f)
        compose.mainClock.advanceTimeBy(3_800L)
        play.assertDoesNotExist()
        chip.assertIsDisplayed().performTouchInput { click() }
        // The original pill waits for a possible double tap (play/pause) before expanding.
        compose.mainClock.advanceTimeBy(500L)
        assertEquals(strip, queue.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        play.performClick()
        compose.onNodeWithContentDescription("收起播放控制").performClick()
        chip.assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(Action.PAUSE), actions) }
    }
}
