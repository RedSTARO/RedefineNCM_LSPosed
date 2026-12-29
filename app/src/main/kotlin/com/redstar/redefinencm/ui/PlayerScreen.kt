// PlaybackRoute from RedefineNCM_KMP@8c2cc52 App.kt:1282-1304, adapted 2026-12-15.
// Modified 2026-12-29: rebase window folds and retain presentation state across re-creation.
// SPDX-License-Identifier: AGPL-3.0-only
package com.redstar.redefinencm.ui

import android.graphics.Bitmap
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import com.leejlredstar.redefinencm.kmp.i18n.strings
import com.leejlredstar.redefinencm.kmp.player.rememberHostPlayer
import com.leejlredstar.redefinencm.kmp.ui.adaptive.LocalWindowFold
import com.leejlredstar.redefinencm.kmp.ui.amll.NativeAmllScreen
import com.leejlredstar.redefinencm.kmp.ui.screen.NowPlayingScreen
import com.leejlredstar.redefinencm.kmp.ui.theme.FollowArtworkTheme
import com.leejlredstar.redefinencm.kmp.ui.theme.LocalReducedMotion
import com.leejlredstar.redefinencm.kmp.ui.theme.PlaybackPresentationTheme
import com.redstar.redefinencm.PageAction
import com.redstar.redefinencm.PageButtons
import com.redstar.redefinencm.lyrics.LyricsState
import com.redstar.redefinencm.playback.Action
import com.redstar.redefinencm.playback.Selection
import com.redstar.redefinencm.playback.TrackSnapshot

@Composable
internal fun PlayerScreen(
    snapshot: TrackSnapshot,
    artwork: Bitmap?,
    lyrics: LyricsState,
    position: State<Long?>,
    fullLyrics: Boolean,
    motion: Boolean,
    showLyrics: Boolean,
    onFullLyrics: (Boolean) -> Unit,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onAction: (Selection, Action, Long?) -> Unit,
    modifier: Modifier = Modifier,
    onOriginal: (() -> Unit)? = null,
    buttons: PageButtons? = null,
    onPageAction: (PageAction) -> Unit = {},
) {
    // Keep the stale-command guard outside key(): it must see the latest occurrence even on A→B→A.
    val animate = motion && !LocalReducedMotion.current
    val player = rememberHostPlayer(snapshot, artwork, position, onAction, lyrics, animate, showLyrics,
        onOriginal, onRetry, buttons, onPageAction)
    val expanded = fullLyrics && showLyrics
    // The session/occurrence is replaced when the host reconnects after Activity recreation.
    // Save geometry outside the key that cancels stale presses. Within a running window a new
    // selection still resets these offsets, even when the same track returns later in the queue.
    val deckScroll = rememberSaveable(snapshot.selection, saver = ScrollState.Saver) { ScrollState(0) }
    val plainLyrics = rememberSaveable(snapshot.selection, saver = LazyListState.Saver) { LazyListState() }
    FollowArtworkTheme(player.artwork, snapshot.sample.media != null)
    // BackFrame already delivers local insets. Its origin isn't always the decor's origin,
    // especially when the host fits its own app bar or a desktop caption to the window.
    val fold = LocalWindowFold.current
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    Box(modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow().round() }
        .semantics { paneTitle = if (expanded) strings.lyrics else strings.nowPlaying }) {
        CompositionLocalProvider(
            LocalWindowFold provides fold?.copy(bounds = fold.bounds.translate(-origin)),
            LocalReducedMotion provides !animate,
        ) {
            PlaybackPresentationTheme {
                if (expanded) {
                    // Null is auto-hidden, distinct from a manual dismissal when a pane opens.
                    val islandVisible = rememberSaveable(snapshot.selection.session) { mutableStateOf<Boolean?>(true) }
                    val islandScroll = rememberScrollState()
                    // Keep the lyrics scene open, including the island's expanded/collapsed
                    // choice. Only the lyric content and its track-bound gestures are replaced.
                    key(snapshot.selection.session) {
                        NativeAmllScreen(onBack = { onFullLyrics(false) }, player = player,
                            plainLyrics = plainLyrics, islandVisible = islandVisible, islandScroll = islandScroll)
                    }
                } else {
                    key(snapshot.selection) {
                        NowPlayingScreen(onBack = onClose, onOpenLyrics = { onFullLyrics(true) }, player = player,
                            controlsScroll = deckScroll, plainLyrics = plainLyrics)
                    }
                }
            }
        }
    }
}
