// SPDX-License-Identifier: MIT · RedSTAR_LSPosed / kit v1
package com.redstar.settings

import android.graphics.Bitmap
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.redstar.adaptive.WindowHinge
import com.redstar.adaptive.windowHinges
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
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
    val view = LocalView.current
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val colors = remember(dark) {
        if (dark) darkColorScheme(
            onBackgroundVariant = Color(0xFFA5ABBD),
            onSurfaceVariantSummary = Color(0xFFA8A8AD),
            onSurfaceVariantActions = Color(0xFF99999F),
        ) else lightColorScheme(
            onBackgroundVariant = Color(0xFF646C80),
            onSurfaceVariantSummary = Color(0xFF676972),
            onSurfaceVariantActions = Color(0xFF737680),
        )
    }
    val activity = LocalActivity.current
    val hinge = if (activity == null) null else remember(activity) { windowHinges(activity) }
        .collectAsStateWithLifecycle(initialValue = null).value
    CompositionLocalProvider(LocalHinge provides hinge) { MiuixTheme(colors = colors, content = content) }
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
) {
    val actions = @Composable {
        val angle by animateFloatAsState(if (refreshing) 360f else 0f, tween(if (refreshing) 350 else 0))
        IconButton(onClick = refresh, modifier = Modifier.size(48.dp), enabled = !refreshing) {
            HeaderGlyph(true, Modifier.rotate(angle))
        }
        IconButton(onClick = guide, modifier = Modifier.size(48.dp)) { HeaderGlyph(false) }
    }
    Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background)) {
        DashboardViewport(split = true) { panes ->
            val dual = panes.second != null
            DashboardPane(panes.first, if (dual) start else single, dual, back, search, if (dual) null else actions)
            if (panes.second != null) DashboardPane(panes.second, end, true, null, null, actions)
        }
    }
}

@Composable
private fun DashboardPane(
    bounds: IntRect, page: DashboardPage, dual: Boolean, back: (() -> Unit)?,
    search: (@Composable () -> Unit)?, actions: (@Composable () -> Unit)?,
) {
    val density = LocalDensity.current
    val height = with(density) { bounds.height.toDp() }
    val compact = dual || height < 480.dp || density.fontScale > 1.5f
    // In tiny freeform windows and above a landscape IME, let the toolbar scroll away
    // instead of eating the entire list viewport. Keep the active text field in place.
    val scrollHeader = height < (if (search == null) 116.dp else 172.dp)
    val hideHeader = scrollHeader && WindowInsets.ime.getBottom(density) > 0
    val behavior = MiuixScrollBehavior()
    val navigation = @Composable {
        if (back != null) IconButton(onClick = back, modifier = Modifier.size(48.dp)) {
            Icon(MiuixIcons.Basic.ArrowRight, "返回", Modifier.size(15.dp, 23.dp).rotate(180f))
        }
    }
    Column(bounds.placement(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!scrollHeader) {
            if (compact) {
                // Only cap the fixed single-line bar; all settings respect the user's font scale.
                CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.2f))) {
                    SmallTopAppBar(title = page.title, scrollBehavior = behavior, defaultWindowInsetsPadding = false,
                        navigationIcon = navigation, actions = { actions?.invoke() })
                }
            } else TopAppBar(title = page.title, scrollBehavior = behavior, defaultWindowInsetsPadding = false,
                navigationIcon = navigation, actions = { actions?.invoke() })
        }
        if (search != null) {
            // Do not move the editor between a lazy item and the header on IME resize: that
            // would dispose its focus target mid-input. Always leave space for scrolling.
            Card(Modifier.widthIn(max = 600.dp).fillMaxWidth().heightIn(max = (height - 24.dp).coerceAtLeast(48.dp))
                .padding(horizontal = 12.dp)) { search() }
        }
        LazyColumn(modifier = Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth()
            .overScrollVertical().then(if (scrollHeader) Modifier else Modifier.nestedScroll(behavior.nestedScrollConnection)),
            state = page.list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            overscrollEffect = null) {
            if (scrollHeader && !hideHeader) item("toolbar") {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    navigation()
                    Text(page.title, Modifier.weight(1f).semantics { heading() }, style = MiuixTheme.textStyles.title2)
                    actions?.invoke()
                }
            }
            page.content(this)
        }
    }
}

// Native vectors keep the kit independent of the embedding application's R class.
@Composable
private fun HeaderGlyph(refresh: Boolean, modifier: Modifier = Modifier) {
    val ink = MiuixTheme.colorScheme.onSurface
    Canvas(modifier.size(24.dp).semantics { contentDescription = if (refresh) "刷新" else "使用说明" }) {
        val stroke = Stroke(1.9.dp.toPx(), cap = StrokeCap.Round)
        val unit = size.width / 24f
        fun p(x: Float, y: Float) = Offset(x * unit, y * unit)
        if (refresh) {
            drawArc(ink, 24f, 312f, false, p(3f, 3f), size * 0.75f, style = stroke)
            drawLine(ink, p(20.5f, 3.5f), p(20.5f, 9f), stroke.width, StrokeCap.Round)
            drawLine(ink, p(20.5f, 9f), p(15f, 9f), stroke.width, StrokeCap.Round)
        } else {
            drawCircle(ink, 9.5f * unit, style = stroke)
            drawArc(ink, 180f, 245f, false, p(9f, 6.6f), size * 0.25f, style = stroke)
            drawLine(ink, p(13.25f, 12.25f), p(12f, 13.6f), stroke.width, StrokeCap.Round)
            drawCircle(ink, unit, p(12f, 17.2f))
        }
    }
}

@Composable
internal fun StatusCard(title: String, summary: String, icon: Bitmap?, onClick: () -> Unit) {
    val dark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val start = if (dark) Color(0xFF144CB9) else Color(0xFF1052CE)
    val end = if (dark) Color(0xFF1468DB) else Color(0xFF126AEB)
    Card(modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        colors = CardDefaults.defaultColors(color = start, contentColor = Color.White),
        pressFeedbackType = PressFeedbackType.Sink, onClick = onClick) {
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 112.dp)
            .background(Brush.linearGradient(listOf(start, end))), contentAlignment = Alignment.CenterStart) {
            val mark = maxWidth >= 300.dp && LocalDensity.current.fontScale < 1.5f && icon != null
            if (mark) {
                Canvas(Modifier.matchParentSize()) {
                    val origin = Offset(size.width - 60.dp.toPx(), size.height / 2)
                    for (radius in listOf(46, 66, 89, 115)) {
                        drawCircle(Color.White.copy(alpha = 0.09f), radius.dp.toPx(), origin, style = Stroke(1.dp.toPx()))
                    }
                }
                Image(requireNotNull(icon).asImageBitmap(), null,
                    Modifier.align(Alignment.CenterEnd).padding(end = 24.dp).size(72.dp))
            }
            Column(Modifier.padding(start = 20.dp, end = if (mark) 104.dp else 20.dp, top = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(title, Modifier.weight(1f, fill = false), style = MiuixTheme.textStyles.title2,
                        fontWeight = FontWeight.SemiBold)
                    Icon(MiuixIcons.Basic.ArrowRight, null, Modifier.size(9.dp, 14.dp), tint = Color.White)
                }
                Text(summary, style = MiuixTheme.textStyles.body2)
            }
        }
    }
}

@Composable
internal fun Section(title: String, first: Boolean = false) {
    SmallTitle(text = title, modifier = Modifier.semantics { heading() },
        insideMargin = PaddingValues(start = 16.dp, top = if (first) 0.dp else 20.dp, bottom = 8.dp))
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
                Box(panes.first.placement().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Card(Modifier.widthIn(max = 520.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures {} }) {
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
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
