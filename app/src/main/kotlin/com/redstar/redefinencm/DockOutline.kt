package com.redstar.redefinencm

import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider

/** Clip the native drawing, without supplying a background or another touch target. */
internal class DockOutline(private val owner: View) : ViewOutlineProvider() {
    private data class Shape(val width: Int, val top: Int, val bottom: Int, val radius: Float)

    private var shape: Shape? = null
    private var previous: ViewOutlineProvider? = null

    fun clip(width: Int, top: Int, bottom: Int, radius: Float) {
        val next = Shape(width, top, bottom, radius)
        if (owner.outlineProvider !== this) {
            // A native skin with its own clipping still owns it.
            if (owner.clipToOutline) {
                shape = null
                previous = null
                return
            }
            previous = owner.outlineProvider
            shape = next
            owner.outlineProvider = this
            owner.clipToOutline = true
        } else if (shape != next) {
            shape = next
            owner.invalidateOutline()
        }
    }

    override fun getOutline(view: View, outline: Outline) {
        val current = shape ?: return outline.setEmpty()
        // A round rect is clip-capable on every supported Android release. Its
        // vertical bounds can extend outside this part to keep the shared seam straight.
        outline.setRoundRect(0, current.top, current.width, current.bottom, current.radius)
        outline.alpha = 0f // Do not cast a separate elevation shadow for each part.
    }

    fun restore() {
        if (owner.outlineProvider === this) {
            owner.clipToOutline = false
            owner.outlineProvider = previous
        }
        shape = null
        previous = null
    }
}
