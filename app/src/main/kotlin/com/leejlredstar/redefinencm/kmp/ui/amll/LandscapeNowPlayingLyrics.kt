// From RedefineNCM_KMP@8c2cc52, adapted for LSPosed on 2026-12-15. SPDX-License-Identifier: AGPL-3.0-only
// Modified 2026-12-29: retain the untimed lyric position across playback layouts.
// Modified 2026-12-31: let the denser inline lyrics scroll behind the window chrome and footer.
package com.leejlredstar.redefinencm.kmp.ui.amll

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.redstar.redefinencm.amll.AmllLyricVisualParameters
import com.redstar.redefinencm.amll.calculateAmllLyricVisualParameters
import com.leejlredstar.redefinencm.kmp.player.PlatformPlayer
import com.leejlredstar.redefinencm.kmp.ui.theme.ContentAccentPalette

/** Keep the large AMLL type. Tighten only the space between groups, never the lines of a wrap. */
internal fun inlineLyricVisuals(width: Dp, height: Dp, anchor: Double, reducedMotion: Boolean): AmllLyricVisualParameters {
    val original = calculateAmllLyricVisualParameters(
        viewportWidthDp = width.value,
        viewportHeightDp = height.value,
        reducedMotion = reducedMotion,
    )
    return original.copy(
        alignPosition = anchor,
        lineVerticalPaddingDp = original.baseFontSizeSp * 0.10f,
        lineGapDp = original.baseFontSizeSp * 0.14f,
        androidLineInsetEm = 0.08f,
        minGroupHeightDp = 48f,
        inactiveLineOpacity = 0.56f,
        blurDistanceScale = 0.24f,
        coordinatedScroll = true,
    )
}

/** [safeTop] and [footer] are local pixels, not offsets relative to the screen. */
@Composable
internal fun LandscapeNowPlayingLyrics(
    player: PlatformPlayer,
    mediaId: String?,
    androidPresentation: Boolean,
    reducedMotion: Boolean,
    palette: ContentAccentPalette,
    anchor: Double,
    safeTop: Int,
    footer: IntRect,
    plainLyrics: LazyListState,
    modifier: Modifier = Modifier,
) {
    val (state, document, untimedLines) = rememberPlaybackLyrics(player, mediaId)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val top = with(density) { safeTop.toDp() }
        val bottom = with(density) { (constraints.maxHeight - footer.top).toDp() }
        when {
            untimedLines.isNotEmpty() -> key(mediaId, player.playbackOccurrence.value) {
                UntimedLyrics(
                    lines = untimedLines,
                    palette = palette,
                    state = plainLyrics,
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top + 12.dp, bottom = bottom + 12.dp),
                    modifier = Modifier.fillMaxSize().lyricFalloff(footer),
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
                    modifier = Modifier.fillMaxSize().lyricFalloff(footer),
                )
            }
            else -> {
                Box(Modifier.fillMaxSize().padding(top = top, bottom = bottom), contentAlignment = Alignment.Center) {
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

/** No transparent cut-off band: the last partial line still crosses the physical edge.
 * Feather only the actual button cluster, leaving short lines readable alongside it. */
private fun Modifier.lyricFalloff(footer: IntRect): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val mask = Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.24f),
            0.20f to Color.Black.copy(alpha = 0.86f),
            0.32f to Color.Black,
            0.64f to Color.Black,
            0.82f to Color.Black.copy(alpha = 0.76f),
            1f to Color.Black.copy(alpha = 0.28f),
        )
        val center = Offset(footer.center.x.toFloat(), footer.center.y.toFloat())
        val radius = footer.height * 0.5f + 24.dp.toPx()
        val width = footer.width * 0.5f + 32.dp.toPx()
        val clearButtons = Brush.radialGradient(
            0f to Color.Black, 0.68f to Color.Black, 1f to Color.Transparent,
            center = center, radius = radius,
        )
        onDrawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
            scale(scaleX = width / radius, scaleY = 1f, pivot = center) {
                drawCircle(clearButtons, radius, center, blendMode = BlendMode.DstOut)
            }
        }
    }
