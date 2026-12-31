// SPDX-License-Identifier: AGPL-3.0-only
package com.redstar.redefinencm.ui

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.leejlredstar.redefinencm.kmp.ui.theme.RedefineNCMTheme
import com.redstar.redefinencm.amll.buildAmllLyricDocument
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

/** Exercise the actual Compose layout even on ARM builders without native screenshot support. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w860dp-h608dp-land-mdpi")
class LandscapeAlignmentTest {
    @get:Rule val compose = playerComposeTestRule()
    private val position = mutableStateOf<Long?>(6_000L)
    private val actions = mutableListOf<Pair<Action, Long?>>()

    private fun render(fontScale: Float = 1f, onClose: () -> Unit = {}) {
        val selection = Selection(1, 1, "test")
        val track = TrackSnapshot(selection, Sample(
            Media("test", "Night Crossing", "Northbound", 60_000), 1,
            ClockAnchor(6_000, 123L, 1f, Transport.PLAYING), Action.entries.toSet(),
        ))
        val cover = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val words = LyricsState.Timed(buildAmllLyricDocument(
            emptyMap(), emptyList(), rawLrc = "[00:01]First\n[00:04]Second\n[00:07]Third\n[00:10]Fourth",
        ))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                RedefineNCMTheme {
                    PlayerScreen(track, cover, words, position, fullLyrics = false, motion = false,
                        showLyrics = true, onFullLyrics = {}, onClose = onClose, onRetry = {}, onOriginal = {},
                        onAction = { _, action, target -> actions += action to target })
                }
            }
        }
    }

    private fun bounds(label: String) = compose.onNodeWithContentDescription(label)
        .assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    @Test fun unfilledChevronKeepsItsFullTouchTargetAndOnlyClosesThePlayer() {
        var closes = 0
        render { closes++ }
        val button = bounds("收起播放页")
        assertEquals(48f, button.width, 1f)
        assertEquals(48f, button.height, 1f)
        assertTrue(button.right <= bounds("Night Crossing 的封面").left)
        compose.onNodeWithContentDescription("收起播放页").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, closes)
            assertTrue(actions.isEmpty())
        }
    }

    @Test fun artworkAndCurrentLineShareAnAxisAndAllActionsShareAnother() {
        render()
        val cover = bounds("Night Crossing 的封面")
        val lyrics = bounds("歌词")
        val play = bounds("暂停")
        assertEquals(cover.width, cover.height, 1f)
        assertTrue(cover.width in 260f..270f)
        assertEquals(cover.width, bounds("播放进度").width, 1f)
        assertEquals(cover.center.x, play.center.x, 1f)
        assertEquals(cover.center.x, bounds("播放进度").center.x, 1f)
        assertTrue(cover.right < lyrics.left)
        assertTrue(lyrics.bottom < bounds("播放队列").top)
        for (label in listOf("播放模式", "上一首", "暂停", "下一首", "喜欢", "打开歌词", "播放队列", "评论")) {
            val button = bounds(label)
            assertTrue(label, button.width >= 48f && button.height >= 48f)
            assertEquals(label, play.center.y, button.center.y, 1f)
        }
        assertEquals(cover.center.y, bounds("Second").center.y, 1f)
        compose.onNodeWithContentDescription("Third").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(listOf(Action.SEEK to 7_000L), actions)
            position.value = 8_000L
        }
        assertEquals(cover.center.y, bounds("Third").center.y, 1f)
    }

    @Test @Config(sdk = [35], qualifiers = "w524dp-h260dp-land-mdpi")
    fun shallowWindowKeepsLargeTypeScrollableAndFooterClear() {
        render(fontScale = 2f)
        val footer = bounds("播放队列")
        assertTrue(bounds("歌词").bottom < footer.top)
        compose.onNodeWithContentDescription("下一首").performScrollTo().performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(Action.NEXT to null), actions) }
        assertEquals(footer, bounds("播放队列"))
    }
}
