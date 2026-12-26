package com.musicplayer.lite

import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView

/**
 * Knows what lies behind a glass panel. The page changes with nearly every picture (rows move,
 * covers arrive), but only a small part of it is behind the glass. The glass asks here if that
 * part looks different now.
 *
 * Everything seen there goes into one number: which views, where they are, how strongly they are
 * drawn. A view that wants to be drawn again counts as a change too.
 *
 * It also paints that part for the glass. The usual way only links to the parts of the page, and
 * then the glass is worked out again with every step that any of them moves.
 */
internal class BehindGlass {
    private val area = Rect()
    private val box = RectF()
    private val windowPlace = IntArray(2)
    private val shape = Path()
    private var lastLook = 0L
    private var newLook = 0L
    private var repainted = false

    /** Looks at the page and remembers it. True when this part of it (place in the window) has changed. */
    fun hasChanged(page: View, part: Rect): Boolean {
        area.set(part)
        newLook = 31L * area.hashCode() + 17
        repainted = false

        page.getLocationInWindow(windowPlace)
        look(page, windowPlace[0].toFloat(), windowPlace[1].toFloat())

        val changed = repainted || newLook != lastLook
        lastLook = newLook
        return changed
    }

    /** Adds one view and, if it is a group, everything in it. left and top: its place in the window. */
    private fun look(view: View, left: Float, top: Float) {
        val width = view.width.toFloat()
        val height = view.height.toFloat()

        if (!isStraight(view)) {   // zoomed or turned: taken as one piece
            box.set(0f, 0f, width, height)
            view.matrix.mapRect(box)
            box.offset(left, top)
            if (isInArea(box.left, box.top, box.right, box.bottom)) {
                add(System.identityHashCode(view))
                add(box.hashCode())
                add(strength(view).toBits())
                repainted = repainted || view.isDirty
            }
            return
        }

        if (!isInArea(left, top, left + width, top + height)) return

        val background = view.background
        val foreground = view.foreground
        val group = view as? ViewGroup

        // A group that paints nothing may move as it likes.
        if (group == null || isSeen(background) || isSeen(foreground)) {
            add(System.identityHashCode(view))
            add(left.toBits())
            add(top.toBits())
            add(width.toBits())
            add(height.toBits())
            addDrawable(background)
            addDrawable(foreground)
        }

        add(strength(view).toBits())

        if (group == null) {
            if (view is ImageView) add(System.identityHashCode(view.drawable))
            repainted = repainted || view.isDirty
            return
        }

        // A group is also marked when only something in it changed, so the mark counts only
        // for groups that paint something themselves.
        if (group.isDirty && !group.willNotDraw()) repainted = true

        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.visibility == View.VISIBLE && strength(child) > 0) {
                val straight = isStraight(child)
                look(
                    child,
                    left + child.left - group.scrollX + (if (straight) child.translationX else 0f),
                    top + child.top - group.scrollY + (if (straight) child.translationY else 0f),
                )
            }
        }
    }

    /** Paints this part of the page. Its upper left corner comes to the corner of the canvas. */
    fun paint(canvas: Canvas, page: View, part: Rect) {
        area.set(part)
        page.getLocationInWindow(windowPlace)
        canvas.translate((windowPlace[0] - part.left).toFloat(), (windowPlace[1] - part.top).toFloat())
        paintView(canvas, page, windowPlace[0].toFloat(), windowPlace[1].toFloat(), true)
    }

    /** Paints one view. left and top: its place in the window. */
    private fun paintView(canvas: Canvas, view: View, left: Float, top: Float, clipped: Boolean) {
        if (view is SurfaceView) return   // a video lies under the page; here it would only cut a hole

        if (clipped) canvas.clipRect(0, 0, view.width, view.height)
        clipToOutline(canvas, view)

        val group = view as? ViewGroup
        if (group == null || !isStraight(view) || !group.willNotDraw()) {
            canvas.translate(-view.scrollX.toFloat(), -view.scrollY.toFloat())
            view.draw(canvas)
            return
        }

        view.background?.draw(canvas)

        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.visibility == View.VISIBLE && strength(child) > 0) paintChild(canvas, group, child, left, top)
        }

        view.foreground?.draw(canvas)
    }

    /** Paints a child of a group at its place, if it can be seen in the area. left and top: the group's place. */
    private fun paintChild(canvas: Canvas, group: ViewGroup, child: View, left: Float, top: Float) {
        val x = (child.left - group.scrollX).toFloat()
        val y = (child.top - group.scrollY).toFloat()
        val childLeft = left + x + child.translationX
        val childTop = top + y + child.translationY

        if (isStraight(child) && !isInArea(childLeft, childTop, childLeft + child.width, childTop + child.height)) return

        val saved = canvas.save()
        canvas.translate(x, y)
        canvas.concat(child.matrix)
        if (strength(child) < 1) {
            canvas.saveLayerAlpha(0f, 0f, child.width.toFloat(), child.height.toFloat(), Math.round(strength(child) * 255))
        }
        paintView(canvas, child, childLeft, childTop, group.clipChildren)
        canvas.restoreToCount(saved)
    }

    /** Round corners belong to the view, not to what it paints. */
    private fun clipToOutline(canvas: Canvas, view: View) {
        val provider = view.outlineProvider
        if (!view.clipToOutline || provider == null) return

        val outline = Outline()
        provider.getOutline(view, outline)
        val rect = Rect()
        if (outline.getRect(rect)) {
            box.set(rect)
            shape.rewind()
            shape.addRoundRect(box, outline.radius, outline.radius, Path.Direction.CW)
            canvas.clipPath(shape)
        }
    }

    /** How strongly a view is drawn: its own setting, and that of a page fading in or out. */
    private fun strength(view: View): Float =
        if (Build.VERSION.SDK_INT >= 29) view.alpha * view.transitionAlpha else view.alpha

    /** False for no drawable, or a colour that is fully see-through. */
    private fun isSeen(drawable: Drawable?): Boolean =
        drawable != null && !(drawable is ColorDrawable && drawable.alpha == 0)

    /** True when the view is neither zoomed nor turned. */
    private fun isStraight(view: View): Boolean =
        view.scaleX == 1f && view.scaleY == 1f && view.rotation == 0f && view.rotationX == 0f && view.rotationY == 0f

    /** True when a box (place in the window) reaches into the area. */
    private fun isInArea(left: Float, top: Float, right: Float, bottom: Float): Boolean =
        right > area.left && left < area.right && bottom > area.top && top < area.bottom

    /** A colour counts by its value, any other drawable by which one it is and the state it is in. */
    private fun addDrawable(drawable: Drawable?) {
        when (drawable) {
            null -> add(0)
            is ColorDrawable -> add(drawable.color)
            else -> {
                add(System.identityHashCode(drawable))
                add(drawable.state.contentHashCode())
                add(drawable.level)
            }
        }
    }

    /** Adds one value to the number that stands for the look of the part. */
    private fun add(value: Int) {
        newLook = newLook * 31 + value
    }
}
