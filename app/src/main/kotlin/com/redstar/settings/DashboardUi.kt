// SPDX-License-Identifier: MIT · RedSTAR_LSPosed / kit v1
package com.redstar.settings

import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.redstar.adaptive.WindowHinge
import com.redstar.adaptive.windowHinges
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import kotlin.math.roundToInt

private val LocalHinge = compositionLocalOf<WindowHinge?> { null }

@Composable
internal fun DashboardTheme(window: Window, theme: String?, content: @Composable () -> Unit) {
    val dark = when (theme) {
        "LIGHT" -> false
        "DARK" -> true
        else -> isSystemInDarkTheme()
    }
    SettingsSystemBars(window, dark)
    val activity = LocalActivity.current
    val hinge = if (activity == null) null else remember(activity) { windowHinges(activity) }
        .collectAsStateWithLifecycle(initialValue = null).value
    CompositionLocalProvider(LocalHinge provides hinge) { SettingsAppearance(dark, content) }
}

/** Coordinates are physical pixels relative to the safe drawing area, not the display. */
internal data class DashboardFold(val start: Int, val end: Int, val vertical: Boolean)
internal data class DashboardPanes(val first: IntRect, val second: IntRect? = null)

internal fun dashboardPanes(
    width: Int, height: Int, density: Float, fontScale: Float, landscape: Boolean,
    fold: DashboardFold?, split: Boolean = true,
): DashboardPanes {
    val full = IntRect(0, 0, width, height)
    val scale = fontScale.coerceIn(1f, 1.6f)
    fun dp(value: Int) = (density * value).roundToInt()
    val minWidth = (dp(if (landscape) 260 else 300) * scale).roundToInt()
    if (fold != null) {
        val extent = if (fold.vertical) width else height
        if (fold.start <= fold.end && fold.end > 0 && fold.start < extent) {
            // Separating folds can be zero pixels wide. Keep touch targets away from the crease.
            val before = (fold.start - dp(8)).coerceAtLeast(0)
            val after = (fold.end + dp(8)).coerceAtMost(extent)
            val first = if (fold.vertical) full.copy(right = before) else full.copy(bottom = before)
            val second = if (fold.vertical) full.copy(left = after) else full.copy(top = after)
            val minimum = if (fold.vertical) minWidth else (dp(164) * scale).roundToInt()
            if (split && minOf(before, extent - after) >= minimum) return DashboardPanes(first, second)
            // An IME may cover most of a tabletop's lower pane. Keep the active page usable.
            return DashboardPanes(if (before >= extent - after) first else second)
        }
    }
    if (!split || width < minWidth * 2) return DashboardPanes(full)
    val margin = ((width - dp(1200)) / 2).coerceAtLeast(0)
    val boundary = margin + ((width - margin * 2) * 0.45f).roundToInt().coerceAtLeast(minWidth)
    return DashboardPanes(full.copy(left = margin, right = boundary), full.copy(left = boundary, right = width - margin))
}

/** Safe drawing consumes the union of system bars, cutouts, caption and IME exactly once. */
@Composable
private fun DashboardViewport(split: Boolean, content: @Composable BoxScope.(DashboardPanes) -> Unit) {
    val safe = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    val window = LocalWindowInfo.current.containerSize
    val hinge = LocalHinge.current
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(safe), contentAlignment = AbsoluteAlignment.TopLeft) {
        val density = LocalDensity.current
        val left = safe.getLeft(density, direction)
        val top = safe.getTop(density)
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val fold = hinge?.run {
            // A rotation may deliver the previous bounds one frame before the new posture.
            when {
                vertical && bounds.top <= top && bounds.bottom >= top + height ->
                    DashboardFold(bounds.left - left, bounds.right - left, true)
                !vertical && bounds.left <= left && bounds.right >= left + width ->
                    DashboardFold(bounds.top - top, bounds.bottom - top, false)
                else -> null
            }
        }
        val panes = dashboardPanes(width, height, density.density, density.fontScale,
            window.width > window.height, fold, split)
        if (panes.second != null && direction == LayoutDirection.Rtl && panes.second.left > 0) {
            content(DashboardPanes(panes.second, panes.first))
        } else content(panes)
    }
}

@Composable
private fun IntRect.placement() = with(LocalDensity.current) {
    Modifier.absoluteOffset { topLeft }.size(width.toDp(), height.toDp())
}

internal class DashboardPage(val title: String, val list: LazyListState, val content: LazyListScope.() -> Unit)

@Composable
internal fun Dashboard(
    single: DashboardPage, start: DashboardPage, end: DashboardPage,
    refreshing: Boolean, refresh: () -> Unit, guide: () -> Unit,
    back: (() -> Unit)? = null, search: (@Composable () -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null, backdrop: Modifier = Modifier,
) {
    Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
        DashboardViewport(split = true) { panes ->
            val dual = panes.second != null
            DashboardPane(panes.first, if (dual) start else single, dual, back, search,
                refreshing, refresh, guide, showActions = !dual, bottomBar = if (dual) null else bottomBar,
                backdrop = if (dual) Modifier else backdrop)
            if (panes.second != null) DashboardPane(panes.second, end, true, null, null,
                refreshing, refresh, guide, showActions = true)
        }
    }
}

@Composable
private fun DashboardPane(
    bounds: IntRect, page: DashboardPage, dual: Boolean, back: (() -> Unit)?,
    search: (@Composable () -> Unit)?, refreshing: Boolean, refresh: () -> Unit, guide: () -> Unit,
    showActions: Boolean, bottomBar: (@Composable () -> Unit)? = null, backdrop: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val height = with(density) { bounds.height.toDp() }
    val compact = dual || height < 480.dp || density.fontScale > 1.5f
    // In tiny freeform windows and above a landscape IME, let the toolbar scroll away
    // instead of eating the entire list viewport. Keep the active text field in place.
    val scrollHeader = height < (if (search == null) 116.dp else 172.dp)
    val hideHeader = scrollHeader && WindowInsets.ime.getBottom(density) > 0
    val searchGap = if (search != null && !scrollHeader) 8.dp else 0.dp
    val behavior = key(page.list) { MiuixScrollBehavior() }
    val header = @Composable {
        SettingsHeader(page.title, refreshing, refresh, guide, back = back, compact = compact,
            showActions = showActions, scrollBehavior = behavior)
    }
    Box(bounds.placement(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize().then(backdrop)) {
            if (!scrollHeader) header()
            if (search != null) {
                // Keep the same focus target when the IME makes the header scroll away.
                Box(Modifier.fillMaxWidth().heightIn(max = (height - 24.dp).coerceAtLeast(48.dp))
                    .padding(start = 12.dp, end = 12.dp, bottom = searchGap)) { search() }
            }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth().overScrollVertical()
                .then(if (compact) Modifier else Modifier.nestedScroll(behavior.nestedScrollConnection)),
                state = page.list, overscrollEffect = null,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp - searchGap,
                    bottom = if (bottomBar != null) 108.dp else 24.dp)) {
                if (scrollHeader && !hideHeader) item("toolbar") { header() }
                page.content(this)
            }
        }
        if (bottomBar != null) Box(Modifier.align(Alignment.BottomCenter)) { bottomBar() }
    }
}

@Composable
internal fun Guide(show: Boolean, title: String, text: String, dismiss: () -> Unit) {
    if (show) SettingsDialog(title, dismiss) { Text(text, style = MiuixTheme.textStyles.body1) }
}

/** A platform modal with one scroll range including its title, body and actions. */
@Composable
internal fun SettingsDialog(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().pointerInput(dismiss) { detectTapGestures { dismiss() } })
            DashboardViewport(split = false) { panes ->
                Box(panes.first.placement().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Card(Modifier.widthIn(max = 460.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures {} },
                        cornerRadius = 28.dp) {
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(title, Modifier.weight(1f).semantics { heading() }, style = MiuixTheme.textStyles.title2)
                                IconButton(onClick = dismiss, modifier = Modifier.size(48.dp)) {
                                    Icon(MiuixIcons.Basic.Close, "关闭$title", Modifier.size(22.dp))
                                }
                            }
                            content()
                        }
                    }
                }
            }
        }
    }
}
