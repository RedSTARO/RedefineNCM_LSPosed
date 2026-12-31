// From RedefineNCM_KMP@8c2cc52, adapted for LSPosed on 2026-12-15. SPDX-License-Identifier: AGPL-3.0-only
// Modified 2026-12-29: retain the untimed lyric position across playback layouts.
// Modified 2026-12-31: size and align inline lyrics within the measured reading area.
package com.leejlredstar.redefinencm.kmp.ui.amll

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.redstar.redefinencm.amll.calculateAmllLyricVisualParameters
import com.leejlredstar.redefinencm.kmp.player.PlatformPlayer
import com.leejlredstar.redefinencm.kmp.ui.theme.ContentAccentPalette

/** Allow about 13 full-width characters after AMLL's side insets, and several groups on short panes. */
internal fun inlineLyricVisuals(width: Dp, height: Dp, anchor: Double, reducedMotion: Boolean) =
    calculateAmllLyricVisualParameters(
        viewportWidthDp = width.value,
        viewportHeightDp = height.value,
        reducedMotion = reducedMotion,
        maxBaseFontSizeDp = minOf(width.value / 15f, height.value / 16f).coerceIn(18f, 32f),
    ).copy(alignPosition = anchor, inactiveLineOpacity = 0.44f, maxBlurDp = 1.2f)

/** Host the full-lyric page's viewport in just the right pane, under no transport overlay. */
@Composable
internal fun LandscapeNowPlayingLyrics(
    player: PlatformPlayer,
    mediaId: String?,
    androidPresentation: Boolean,
    reducedMotion: Boolean,
    palette: ContentAccentPalette,
    anchor: Double,
    plainLyrics: LazyListState,
    modifier: Modifier = Modifier,
) {
    val (state, document, untimedLines) = rememberPlaybackLyrics(player, mediaId)
    BoxWithConstraints(modifier.fillMaxSize()) {
        when {
            untimedLines.isNotEmpty() -> key(mediaId, player.playbackOccurrence.value) {
                UntimedLyrics(
                    lines = untimedLines,
                    palette = palette,
                    state = plainLyrics,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxSize(),
                )
            }
            mediaId != null && document.groups.isNotEmpty() -> {
                val width = maxWidth
                val height = maxHeight
                val parameters = remember(width, height, anchor, reducedMotion) {
                    inlineLyricVisuals(width, height, anchor, reducedMotion)
                }
                PlaybackAmllViewport(
                    document = document,
                    mediaId = mediaId,
                    player = player,
                    parameters = parameters,
                    androidPresentation = androidPresentation,
                    modifier = Modifier.fillMaxSize().fadeLyricEdges(),
                )
            }
            else -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        LyricStateOverlay(
                            state = state,
                            selection = player.selection,
                            hasMedia = mediaId != null,
                            onRetry = {
                                if (mediaId != null && player.currentMedia.value?.id == mediaId) player.retry()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Fade only the moving text, never the artwork backdrop, footer or retry affordance. */
private fun Modifier.fadeLyricEdges(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val mask = Brush.verticalGradient(
            0f to Color.Transparent, 0.1f to Color.Black, 0.9f to Color.Black, 1f to Color.Transparent,
        )
        onDrawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }
