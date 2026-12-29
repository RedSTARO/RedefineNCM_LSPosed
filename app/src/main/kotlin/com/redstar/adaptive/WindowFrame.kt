// SPDX-License-Identifier: MIT · RedSTAR_LSPosed / kit
@file:Suppress("DEPRECATION")

package com.redstar.adaptive

import android.app.Activity
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Physical coordinates relative to this window, never to the entire display. */
internal data class WindowHinge(val bounds: Rect, val vertical: Boolean, val occluding: Boolean)

internal fun windowHinges(activity: Activity): Flow<WindowHinge?> = flow {
    // Some injected processes do not have access to the OEM Window Extensions provider.
    // Include tracker construction in the protected upstream; never swallow downstream errors.
    emitAll(WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).map { info ->
        val partitions = info.displayFeatures.filterIsInstance<FoldingFeature>().filter { it.isSeparating }
        val fold = partitions.firstOrNull { it.occlusionType == FoldingFeature.OcclusionType.FULL }
            ?: partitions.firstOrNull()
        fold?.let {
            WindowHinge(Rect(it.bounds), it.orientation == FoldingFeature.Orientation.VERTICAL,
                it.occlusionType == FoldingFeature.OcclusionType.FULL)
        }
    })
}.catch { error ->
    if (error !is Exception && error !is LinkageError) throw error
    emit(null)
}.distinctUntilChanged()

internal data class WindowFrame(
    val width: Int, val height: Int, val density: Float,
    val left: Int, val top: Int, val right: Int, val bottom: Int,
    val statusVisible: Boolean, val ime: Boolean, val imeBottom: Int,
    val captionTop: Int, val hinge: WindowHinge?,
) {
    val wide: Boolean get() {
        val available = width - left - right
        return available >= 600 * density || (width > height && available >= 520 * density)
    }
}

internal fun Activity.windowFrame(fold: WindowHinge?): WindowFrame? {
    val decor = window.decorView
    val width = decor.width
    val height = decor.height
    if (width <= 0 || height <= 0 || isFinishing || isDestroyed || isInPictureInPictureMode) return null
    val insets = decor.rootWindowInsets ?: return null
    val density = decor.resources.displayMetrics.density
    val cut = insets.displayCutout
    val hinge = fold?.takeIf {
        // The previous orientation's fold can arrive one layout before the new report.
        val b = it.bounds
        if (it.vertical) b.top <= 0 && b.bottom >= height && b.left > 0 && b.right < width
        else b.left <= 0 && b.right >= width && b.top > 0 && b.bottom < height
    }
    if (Build.VERSION.SDK_INT >= 30) {
        val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.mandatorySystemGestures())
        val ime = insets.isVisible(WindowInsets.Type.ime())
        return WindowFrame(width, height, density,
            maxOf(bars.left, cut?.safeInsetLeft ?: 0), maxOf(bars.top, cut?.safeInsetTop ?: 0),
            maxOf(bars.right, cut?.safeInsetRight ?: 0), maxOf(bars.bottom, cut?.safeInsetBottom ?: 0),
            insets.isVisible(WindowInsets.Type.statusBars()), ime,
            if (ime) insets.getInsets(WindowInsets.Type.ime()).bottom else 0,
            insets.getInsets(WindowInsets.Type.captionBar()).top, hinge)
    }
    val hidden = decor.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0 ||
        window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN != 0
    val ime = insets.systemWindowInsetBottom > insets.stableInsetBottom + 80 * density
    return WindowFrame(width, height, density,
        maxOf(insets.stableInsetLeft, cut?.safeInsetLeft ?: 0), maxOf(insets.stableInsetTop, cut?.safeInsetTop ?: 0),
        maxOf(insets.stableInsetRight, cut?.safeInsetRight ?: 0), maxOf(insets.stableInsetBottom, cut?.safeInsetBottom ?: 0),
        !hidden, ime, if (ime) insets.systemWindowInsetBottom else 0, 0, hinge)
}
