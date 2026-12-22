package com.redstar.redefinencm

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewOutlineProvider
import kotlin.math.roundToInt

/** Clip the native drawing, without supplying a background or another touch target. */
internal class DockOutline(private val owner: View) : ViewOutlineProvider() {
    private data class Shape(val width: Int, val top: Int, val bottom: Int, val radius: Float)

    private var shape: Shape? = null
    private var previous: ViewOutlineProvider? = null
    private var rim: Rim? = null

    val canDrawRim: Boolean get() = (owner.foreground == null || owner.foreground === rim) &&
        (!owner.clipToOutline || owner.outlineProvider === this)

    fun clip(width: Int, top: Int, bottom: Int, radius: Float, drawRim: Boolean = false) {
        val next = Shape(width, top, bottom, radius)
        if (owner.outlineProvider !== this) {
            // A native skin with its own clipping still owns it.
            if (owner.clipToOutline) return restore()
            previous = owner.outlineProvider
            shape = next
            owner.outlineProvider = this
            owner.clipToOutline = true
        } else if (shape != next) {
            shape = next
            owner.invalidateOutline()
            rim?.invalidateSelf()
        }
        if (!drawRim) {
            removeRim()
        } else if (owner.foreground == null) {
            rim = Rim()
            owner.foreground = rim
        }
    }

    override fun getOutline(view: View, outline: Outline) {
        val current = shape ?: return outline.setEmpty()
        // A round rect is clip-capable on every supported Android release. Its
        // vertical bounds can extend outside this part to keep the shared seam straight.
        outline.setRoundRect(0, current.top, current.width, current.bottom, current.radius)
        outline.alpha = 0f // Do not cast a separate elevation shadow for each part.
    }

    private fun removeRim() {
        val ours = rim ?: return
        if (owner.foreground === ours) owner.foreground = null
        rim = null
    }

    fun restore() {
        removeRim()
        if (owner.outlineProvider === this) {
            owner.clipToOutline = false
            owner.outlineProvider = previous
        }
        shape = null
        previous = null
    }

    /** A dark edge and a light lip stay visible even over an image or a transparent theme. */
    private inner class Rim : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private var rimAlpha = 255

        override fun draw(canvas: Canvas) {
            val rect = shape ?: return
            val lineWidth = (owner.resources.displayMetrics.density * 0.8f).roundToInt().coerceAtLeast(1).toFloat()
            if (rect.radius < lineWidth * 2) return
            // The host allows drawing outside child bounds. Each row must paint only its
            // slice of the shared outline, even during the native player's Y translation.
            val save = canvas.save()
            canvas.clipRect(0, 0, rect.width, owner.height)
            paint.strokeWidth = lineWidth
            // Adjacent strokes give >3:1 contrast on uniform light and dark surfaces.
            paint.color = Color.argb((rimAlpha * 0.44f).roundToInt(), 0, 0, 0)
            stroke(canvas, rect, lineWidth * 0.5f)
            paint.color = Color.argb((rimAlpha * 0.37f).roundToInt(), 255, 255, 255)
            stroke(canvas, rect, lineWidth * 1.5f)
            canvas.restoreToCount(save)
        }

        private fun stroke(canvas: Canvas, rect: Shape, inset: Float) {
            val radius = rect.radius - inset
            canvas.drawRoundRect(inset, rect.top + inset, rect.width - inset, rect.bottom - inset, radius, radius, paint)
        }

        override fun setAlpha(alpha: Int) {
            if (alpha == rimAlpha) return
            rimAlpha = alpha
            invalidateSelf()
        }

        override fun getAlpha() = rimAlpha

        override fun setColorFilter(filter: ColorFilter?) {
            paint.colorFilter = filter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Android")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
