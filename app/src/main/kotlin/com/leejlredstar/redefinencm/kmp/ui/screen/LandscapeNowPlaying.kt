/*
 * Copyright (c) 2026 RedefineNCM KMP contributors.
 * SPDX-License-Identifier: AGPL-3.0-only
 * Source: RedSTARO/RedefineNCM_KMP@8c2cc52, shared/src/commonMain/kotlin/com/leejlredstar/redefinencm/kmp/ui/screen/LandscapeNowPlaying.kt
 * Modified 2026-12-15 for LSPosed: bind session controls and omit unsupported service and volume actions.
 * Modified 2026-12-16: expose native playback actions on the deck and lyric footer.
 * Modified 2026-12-26: expose the native player directly, without a settings menu.
 * Modified 2026-12-29: center the deck and fit low, folded and large-font windows.
 * Modified 2026-12-31: align lyrics and actions to the measured deck within the safe area.
 * Modified 2026-12-31: show the collapse chevron directly on the artwork backdrop.
 * Modified 2026-12-31: put only the three footer controls above the scrolling lyric surface.
 */
package com.leejlredstar.redefinencm.kmp.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leejlredstar.redefinencm.kmp.i18n.strings
import com.leejlredstar.redefinencm.kmp.player.PlatformPlayer
import com.leejlredstar.redefinencm.kmp.ui.component.ExpressiveLayout
import com.leejlredstar.redefinencm.kmp.ui.component.NowPlayingUiState
import com.leejlredstar.redefinencm.kmp.ui.component.PlayModeButton
import com.leejlredstar.redefinencm.kmp.ui.component.formatPlaybackClock
import com.leejlredstar.redefinencm.kmp.ui.component.rememberSeekDragState
import com.leejlredstar.redefinencm.kmp.ui.icon.AppIcons
import com.leejlredstar.redefinencm.kmp.ui.icon.LandscapePlayerIcons

private val PlayerWhite = Color.White
private val SecondaryWhite = Color.White.copy(alpha = 0.78f)
private val PlayerButtonSize = ExpressiveLayout.MinimumTouchTarget
private enum class DeckSlot { Controls, Cover, Lyrics, Footer, Collapse }

/** Measure controls first so long text and window changes need no second frame to align lyrics. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LandscapeNowPlayingLayout(
    panes: LandscapePlayerPanes,
    player: PlatformPlayer,
    onBack: () -> Unit,
    onOpenLyrics: () -> Unit,
    scroll: ScrollState,
    hasMedia: Boolean,
    artwork: @Composable (Modifier) -> Unit,
    controls: @Composable (scale: Float, transportHeight: Dp, thumbnail: (@Composable () -> Unit)?) -> Unit,
    lyrics: @Composable (anchor: Double, safeTop: Int, footer: IntRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    SubcomposeLayout(modifier.fillMaxSize()) { constraints ->
        val deck = panes.deckLayout(this)
        val panel = subcompose(DeckSlot.Controls) {
            Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                val size = deck.thumbnail
                if (size == null) controls(deck.scale, deck.transportHeight, null)
                else controls(deck.scale, deck.transportHeight) { artwork(Modifier.size(size)) }
            }
        }.single().measure(Constraints(maxWidth = deck.bounds.width, maxHeight = deck.bounds.height))
        val scene = panes.placeDeck(deck, panel.height, this, layoutDirection)
        val cover = scene.cover?.let { rect ->
            subcompose(DeckSlot.Cover) {
                Box { artwork(Modifier.fillMaxSize()) }
            }.single().measure(Constraints.fixed(rect.width, rect.height))
        }
        val words = subcompose(DeckSlot.Lyrics) {
            lyrics(scene.lyricAnchor, panes.lyrics.top - scene.words.top, scene.footer.translate(-scene.words.topLeft))
        }.single().measure(Constraints.fixed(scene.words.width, scene.words.height))
        val footer = subcompose(DeckSlot.Footer) {
            Row(
                // Claim gaps and disabled buttons too: tapping them must never seek the line behind.
                modifier = Modifier.pointerInput(Unit) { detectTapGestures(onTap = {}) },
                horizontalArrangement = Arrangement.spacedBy(LandscapeActionGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LandscapeIconButton(
                    icon = LandscapePlayerIcons.Lyrics,
                    label = strings.openLyrics,
                    onClick = onOpenLyrics,
                    enabled = hasMedia,
                    size = deck.footerIconSize,
                    tint = PlayerWhite.copy(alpha = 0.9f),
                )
                LandscapeIconButton(
                    icon = LandscapePlayerIcons.Queue,
                    label = strings.queue,
                    onClick = player::openQueue,
                    enabled = player.canOpenQueue,
                    size = deck.footerIconSize,
                    tint = SecondaryWhite,
                )
                LandscapeIconButton(
                    icon = AppIcons.Comment,
                    label = strings.comments,
                    onClick = player::openComments,
                    enabled = player.canComment,
                    size = deck.footerIconSize,
                    tint = SecondaryWhite,
                )
            }
        }.single().measure(Constraints.fixed(scene.footer.width, scene.footer.height))
        val collapse = subcompose(DeckSlot.Collapse) {
            LandscapeIconButton(
                icon = AppIcons.KeyboardArrowDown,
                label = strings.collapsePlayer,
                onClick = onBack,
                enabled = true,
                size = IconButtonDefaults.mediumIconSize,
            )
        }.single().measure(Constraints.fixed(panes.collapse.width, panes.collapse.height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            scene.cover?.let { cover?.place(it.topLeft) }
            panel.place(scene.controls.topLeft)
            words.place(scene.words.topLeft)
            footer.place(scene.footer.topLeft)
            collapse.place(panes.collapse.topLeft)
        }
    }
}

@Composable
internal fun LandscapeTrackControls(
    player: PlatformPlayer,
    state: NowPlayingUiState,
    scale: Float,
    transportHeight: Dp,
    onSeek: (Long) -> Unit,
    onOpenOriginal: (() -> Unit)?,
    thumbnail: (@Composable () -> Unit)? = null,
    title: @Composable (scale: Float, modifier: Modifier) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (thumbnail != null) Box(Modifier.padding(end = 12.dp)) { thumbnail() }
        title(scale, Modifier.weight(1f))
        if (onOpenOriginal != null) {
            LandscapeIconButton(AppIcons.OpenInNew, strings.openOriginal, onOpenOriginal, true, 24.dp * scale, SecondaryWhite)
        }
    }
    key(state.media?.id) { LandscapePlaybackProgress(state, onSeek) }
    LandscapeTransport(state, scale, transportHeight, player, onOpenOriginal.takeIf { player.waitingForSession })
}

@Composable
private fun LandscapeTransport(
    state: NowPlayingUiState,
    scale: Float,
    transportHeight: Dp,
    player: PlatformPlayer,
    waitingFallback: (() -> Unit)?,
) {
    val small = 24.dp * scale
    if (waitingFallback != null) {
        Text(strings.waitingForSession, Modifier.fillMaxWidth(), color = PlayerWhite,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = transportHeight),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayModeButton(
            player = player,
            modifier = Modifier.size(PlayerButtonSize),
            colors = landscapeToggleColors(),
            iconSize = small,
        )
        // Waiting replaces only transport. Mode and favorite are player-page actions, not
        // MediaController commands, and must keep their slots even on the narrowest deck.
        if (waitingFallback != null) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                FilledTonalButton(onClick = waitingFallback,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                    Text(strings.openOriginal, textAlign = TextAlign.Center)
                }
            }
        } else {
            LandscapeIconButton(LandscapePlayerIcons.Previous, strings.previous, player::seekToPrevious, state.canPrevious, 34.dp * scale)
            LandscapeIconButton(
                if (state.isPlaying) LandscapePlayerIcons.Pause else LandscapePlayerIcons.Play,
                if (state.isPlaying) strings.pause else strings.play,
                player::togglePlayPause,
                state.canToggle,
                46.dp * scale,
            )
            LandscapeIconButton(LandscapePlayerIcons.Next, strings.next, player::seekToNext, state.canNext, 34.dp * scale)
        }
        LandscapeToggle(
            if (player.isFavorite) AppIcons.Favorite else AppIcons.FavoriteBorder,
            if (player.isFavorite) strings.liked else strings.like,
            player.isFavorite, player.canFavorite, small, { player.favorite() },
        )
    }
}

@Composable
private fun LandscapeToggle(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    size: Dp,
    onCheckedChange: (Boolean) -> Unit,
) {
    IconToggleButton(
        checked = selected,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = Modifier.size(PlayerButtonSize),
        colors = landscapeToggleColors(),
    ) { Icon(icon, label, Modifier.size(size)) }
}

@Composable
private fun landscapeToggleColors() = IconButtonDefaults.iconToggleButtonColors(
    contentColor = SecondaryWhite,
    checkedContentColor = PlayerWhite,
    checkedContainerColor = PlayerWhite.copy(alpha = 0.15f),
    disabledContentColor = PlayerWhite.copy(alpha = 0.28f),
)

@Composable
private fun LandscapeIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
    size: Dp,
    tint: Color = PlayerWhite,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(PlayerButtonSize),
        colors = landscapeButtonColors(tint),
    ) { Icon(icon, label, Modifier.size(size)) }
}

@Composable
private fun landscapeButtonColors(tint: Color) = IconButtonDefaults.iconButtonColors(
    contentColor = tint,
    disabledContentColor = PlayerWhite.copy(alpha = 0.28f),
)

@Composable
private fun LandscapePlaybackProgress(state: NowPlayingUiState, onSeek: (Long) -> Unit) {
    val seek = rememberSeekDragState(state.media?.id)
    val duration = state.totalDuration
    val elapsed = seek.positionFor(state.safePosition, duration)
    val clockClearance = with(LocalDensity.current) { (16.sp.toDp() - 20.dp).coerceAtLeast(0.dp) }
    Box(Modifier.fillMaxWidth()) {
        LandscapeSlider(
            value = seek.progressFor(state.progress),
            label = strings.playbackPosition,
            enabled = state.canSeek && duration > 0L,
            onValueChange = seek::preview,
            onValueChangeFinished = { if (seek.isDragging) seek.commit(duration)?.let(onSeek) },
            modifier = Modifier.fillMaxWidth().padding(bottom = clockClearance),
            trackBias = -6.dp,
        )
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val timeStyle = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum", letterSpacing = 0.sp)
            Text(formatPlaybackClock(elapsed), Modifier.weight(1f, fill = false), color = SecondaryWhite,
                style = timeStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatPlaybackClock(duration), Modifier.weight(1f, fill = false), color = SecondaryWhite,
                style = timeStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Keep Material's slider input, arrows and accessibility, while drawing the reference's slim rails. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LandscapeSlider(
    value: Float,
    label: String,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    trackBias: Dp = 0.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val dragged by interaction.collectIsDraggedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Slider(
        value = value.coerceIn(0f, 1f),
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.height(PlayerButtonSize).semantics { contentDescription = label },
        thumb = {},
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(PlayerButtonSize)) {
                val thickness = if (dragged || focused) 6.dp.toPx() else 4.dp.toPx()
                val y = (size.height - thickness) / 2f + trackBias.toPx()
                val corner = CornerRadius(thickness / 2f)
                drawRoundRect(PlayerWhite.copy(alpha = if (enabled) 0.24f else 0.12f),
                    topLeft = Offset(0f, y), size = Size(size.width, thickness), cornerRadius = corner)
                val fill = size.width * state.value.coerceIn(0f, 1f)
                if (fill > 0f) {
                    val start = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - fill
                    drawRoundRect(PlayerWhite.copy(alpha = if (dragged || focused) 0.99f else 0.76f),
                        topLeft = Offset(start, y), size = Size(fill, thickness), cornerRadius = corner)
                }
            }
        },
    )
}
