// SPDX-License-Identifier: MIT · RedSTAR_LSPosed / kit v1
package com.redstar.settings

import android.view.Window
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

// Miuix uses surface for a Scaffold, not background (which can be the card colour).
internal fun settingsColors(dark: Boolean) = if (dark) darkColorScheme(
    onBackgroundVariant = Color(0xFF999999),
    onSurfaceVariantSummary = Color(0xFF999999),
    onSurfaceVariantActions = Color(0xFF999999),
) else lightColorScheme(
    onBackgroundVariant = Color(0xFF696969),
    onSurfaceVariantSummary = Color(0xFF696969),
    onSurfaceVariantActions = Color(0xFF696969),
)

@Composable
internal fun SettingsAppearance(dark: Boolean, content: @Composable () -> Unit) {
    MiuixTheme(colors = remember(dark) { settingsColors(dark) }, content = content)
}

@Composable
internal fun SettingsSystemBars(window: Window, dark: Boolean) {
    val view = LocalView.current
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

@Composable
internal fun SettingsHeader(
    title: String, refreshing: Boolean, onRefresh: () -> Unit, onGuide: () -> Unit,
    modifier: Modifier = Modifier, back: (() -> Unit)? = null, refreshLabel: String = "刷新",
    compact: Boolean = false, showActions: Boolean = true, scrollBehavior: ScrollBehavior? = null,
) {
    val navigation = @Composable {
        if (back != null) IconButton(onClick = back, modifier = Modifier.size(48.dp)) {
            Icon(MiuixIcons.Basic.ArrowRight, "返回", Modifier.size(15.dp, 23.dp).rotate(180f))
        }
    }
    val actions = @Composable {
        if (showActions) {
            val angle by animateFloatAsState(if (refreshing) 360f else 0f, tween(if (refreshing) 350 else 0))
            IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp), enabled = !refreshing) {
                HeaderGlyph(refreshLabel, Modifier.rotate(angle), refresh = true)
            }
            IconButton(onClick = onGuide, modifier = Modifier.size(48.dp)) { HeaderGlyph("使用说明") }
        }
    }
    val density = LocalDensity.current
    if (compact || density.fontScale > 1.5f) {
        // Only the fixed toolbar is single-line. Settings and status text keep the user's scale.
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.2f))) {
            SmallTopAppBar(title, modifier, defaultWindowInsetsPadding = false,
                navigationIcon = navigation, actions = { actions() })
        }
    } else {
        TopAppBar(title, modifier, defaultWindowInsetsPadding = false, scrollBehavior = scrollBehavior,
            navigationIcon = navigation, actions = { actions() })
    }
}

@Composable
private fun HeaderGlyph(label: String, modifier: Modifier = Modifier, refresh: Boolean = false) {
    val ink = MiuixTheme.colorScheme.onSurface
    Canvas(modifier.size(24.dp).semantics { contentDescription = label }) {
        val stroke = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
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
internal fun SettingsSection(title: String, first: Boolean = false) {
    SmallTitle(text = title, modifier = Modifier.semantics { heading() },
        insideMargin = PaddingValues(start = 16.dp, top = if (first) 0.dp else 14.dp, bottom = 7.dp))
}

@Composable
internal fun SettingsSymbol(painter: Painter, enabled: Boolean = true) {
    val colors = MiuixTheme.colorScheme
    Icon(painter, null, Modifier.padding(end = 6.dp).size(24.dp),
        tint = if (enabled) colors.onSurface else colors.disabledOnSecondaryVariant)
}

internal enum class StatusTone { NORMAL, MUTED, WARNING, ERROR }

// Visual reference: tiann/KernelSU v3.3.2, HomeMiuix. The check is decorative, not a switch.
internal fun workingCardColor(dark: Boolean) = if (dark) Color(0xFF1A3825) else Color(0xFFDFFAE4)

@Composable
internal fun SettingsStatus(
    title: String, summary: String, tone: StatusTone, footer: String? = null, onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val working = tone == StatusTone.NORMAL
    Card(modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        colors = if (working) CardDefaults.defaultColors(workingCardColor(dark), colors.onSurfaceContainer)
            else CardDefaults.defaultColors(),
        pressFeedbackType = PressFeedbackType.Tilt, onClick = onClick) {
        if (working) {
            BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 110.dp)) {
                // Reserve the visible part of the circle even for wrapped or enlarged text.
                val small = maxWidth < 270.dp || LocalDensity.current.fontScale >= 1.5f
                val scale = if (small) 0.64f else 1f
                Canvas(Modifier.align(Alignment.BottomEnd).offset(27.dp * scale, 31.dp * scale).size(110.dp * scale)) {
                    val ink = Color(0xFF36D167)
                    val unit = size.minDimension / 24f
                    val stroke = unit * 2
                    drawCircle(ink, 9 * unit, style = Stroke(stroke))
                    val joint = center + Offset(-2 * unit, 3.5f * unit)
                    drawLine(ink, joint - Offset(2.6f * unit, 2.6f * unit), joint, stroke, StrokeCap.Round)
                    drawLine(ink, joint, joint + Offset(6.6f * unit, -6.6f * unit), stroke, StrokeCap.Round)
                }
                Column(Modifier.fillMaxWidth().heightIn(min = 110.dp)
                    .padding(start = 16.dp, top = 14.dp, end = 84.dp * scale, bottom = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        if (summary.isNotBlank()) Text(summary, fontSize = 15.sp)
                    }
                    if (!footer.isNullOrBlank()) {
                        Text(footer, Modifier.padding(top = 6.dp), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        } else {
            val ink = when (tone) {
                StatusTone.ERROR -> colors.error
                StatusTone.WARNING -> if (dark) Color(0xFFFFB653) else Color(0xFF965100)
                else -> colors.onSurfaceVariantActions
            }
            BasicComponent(title = title, summary = summary.ifBlank { null }, startAction = {
                Canvas(Modifier.padding(end = 6.dp).size(24.dp)) {
                    val unit = size.minDimension / 24f
                    drawCircle(ink, 9 * unit, style = Stroke(2 * unit))
                    val direction = if (tone == StatusTone.MUTED) -1 else 1
                    drawLine(ink, center - Offset(0f, 4 * unit * direction), center + Offset(0f, unit * direction),
                        2 * unit, StrokeCap.Round)
                    drawCircle(ink, unit, center + Offset(0f, 4.5f * unit * direction))
                }
            })
        }
    }
}
