// SPDX-License-Identifier: MIT · RedSTAR_LSPosed / kit
package com.redstar.adaptive

import android.app.Activity
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/** The host still owns its status/navigation bar treatment, scroll hierarchy and IME mode. */
internal class ContentEdges(private val activity: Activity) {
    private var owner: FrameLayout? = null
    private val position = IntArray(2)
    private val base = Rect()
    private val written = Rect()
    private var focused: View? = null
    private var keyboardEdge = 0

    fun apply(frame: WindowFrame) {
        val window = activity.window
        if (window.isFloating || !frame.statusVisible && frame.captionTop == 0 && !frame.ime &&
            frame.hinge?.occluding != true) return restore()
        if (frame.ime) revealEditor(frame) else focused = null
        // No walkthrough of the host hierarchy on ordinary phones.
        if (frame.left == 0 && frame.right == 0 && frame.captionTop == 0 && frame.hinge?.occluding != true) {
            return releasePadding()
        }
        val content = owner?.takeIf { it.isAttachedToWindow } ?: run {
            releasePadding()
            activity.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        }
        if (content.childCount == 0 || !content.isShown || !content.isLaidOut || content.isLayoutRequested) return
        val root = content.getChildAt(0)
        val params = root.layoutParams as? FrameLayout.LayoutParams ?: return releasePadding()
        if (params.width != ViewGroup.LayoutParams.MATCH_PARENT || params.height != ViewGroup.LayoutParams.MATCH_PARENT ||
            !root.isShown || !root.matrix.isIdentity || !content.matrix.isIdentity) return releasePadding()
        readBaseline(content)
        content.getLocationInWindow(position)
        val x = position[0]
        val y = position[1]
        // Only reserve the part missing after the host's own frame, margins and root padding.
        var left = maxOf(base.left, frame.left - x - params.leftMargin - root.paddingLeft)
        var right = maxOf(base.right, frame.right - (frame.width - x - content.width) - params.rightMargin - root.paddingRight)
        var top = maxOf(base.top, frame.captionTop - y - params.topMargin - root.paddingTop)
        var bottom = base.bottom
        // A physical gap must never bisect an unsplittable list or its input row. A mere
        // crease stays full width; page-specific adapters can then use both logical panes.
        frame.hinge?.takeIf { it.occluding }?.let { hinge ->
            val gap = hinge.bounds
            if (hinge.vertical) {
                val before = gap.left - x - left
                val after = x + content.width - right - gap.right
                if (before >= after) right = maxOf(right, x + content.width - gap.left)
                else left = maxOf(left, gap.right - x)
            } else {
                val before = gap.top - y - top
                val after = y + content.height - bottom - gap.bottom
                if (before >= after) bottom = maxOf(bottom, y + content.height - gap.top)
                else top = maxOf(top, gap.bottom - y)
            }
        }
        if (content.width - left - right < 160 * frame.density || content.height - top - bottom < 96 * frame.density) {
            return releasePadding()
        }
        owner = content
        written.set(left, top, right, bottom)
        write(content, written)
    }

    private fun revealEditor(frame: WindowFrame) {
        val target = activity.currentFocus ?: return
        val limit = frame.height - frame.imeBottom
        if (frame.imeBottom == 0 || !target.hasWindowFocus() || !target.onCheckIsTextEditor() ||
            (target === focused && keyboardEdge == limit)) return
        focused = target
        keyboardEdge = limit
        target.getLocationInWindow(position)
        if (position[1] + target.height > limit) {
            // Request a native scroll, not a second resize on top of adjustResize/adjustPan.
            val cursor = Rect()
            target.getFocusedRect(cursor)
            target.requestRectangleOnScreen(cursor, true)
        }
    }

    /** Rebase each edge separately: a later host Insets dispatch can take back just one. */
    private fun readBaseline(view: FrameLayout) {
        if (owner == null || view.paddingLeft != written.left) base.left = view.paddingLeft
        if (owner == null || view.paddingRight != written.right) base.right = view.paddingRight
        if (owner == null || view.paddingTop != written.top) base.top = view.paddingTop
        if (owner == null || view.paddingBottom != written.bottom) base.bottom = view.paddingBottom
    }

    private fun write(view: FrameLayout, padding: Rect) = with(view) {
        if (paddingLeft == padding.left && paddingRight == padding.right && paddingTop == padding.top &&
            paddingBottom == padding.bottom) return@with
        if (!isPaddingRelative) setPadding(padding.left, padding.top, padding.right, padding.bottom)
        else if (layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            setPaddingRelative(padding.right, padding.top, padding.left, padding.bottom)
        } else setPaddingRelative(padding.left, padding.top, padding.right, padding.bottom)
    }

    private fun releasePadding() {
        val content = owner ?: return
        readBaseline(content)
        owner = null
        write(content, base)
    }

    fun restore() {
        focused = null
        releasePadding()
    }
}
