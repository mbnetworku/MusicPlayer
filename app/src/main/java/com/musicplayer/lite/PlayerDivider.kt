package com.musicplayer.lite

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout

/**
 * The line between the player and the library on wide screens. Drag it with a finger (or a mouse) to
 * give the player any width. With a remote: press OK on it, move with left and right, press OK again.
 * The width is remembered, and the player's controls fit themselves to it.
 */
class PlayerDivider @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private val grip = Paint(Paint.ANTI_ALIAS_FLAG)

    /** True while a finger holds the line, or while the remote is moving it. */
    private var moving = false

    init {
        isFocusable = true
        contentDescription = context.getString(R.string.player_size)
    }

    /** Sets the saved width and keeps the controls fitted, once the columns are on the screen. */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        apply(Prefs.get(context).playerShare())
        player()?.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) post { fitControls(right - left) }
        }
    }

    /** Draws a short rounded handle in the middle; brighter while it is being moved. */
    override fun onDraw(canvas: Canvas) {
        grip.color = if (moving) 0xFFFFFFFF.toInt() else 0x66CFE3FF
        val x = width / 2f
        val y = height / 2f
        canvas.drawRoundRect(x - 2.5f * dp, y - 28 * dp, x + 2.5f * dp, y + 28 * dp, 3 * dp, 3 * dp, grip)
    }

    /** A drag moves the line to wherever the finger is. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val row = parent as View
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                setMoving(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val at = IntArray(2)
                row.getLocationOnScreen(at)
                var share = (event.rawX - at[0]) / row.width
                if (row.layoutDirection == LAYOUT_DIRECTION_RTL) share = 1f - share
                apply(share)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> setMoving(false)
        }
        return true
    }

    /** OK starts and ends moving with a remote; only then do left and right change the width. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            setMoving(!moving)
            return true
        }
        if (moving && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            var step = if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 0.03f else -0.03f
            if ((parent as View).layoutDirection == LAYOUT_DIRECTION_RTL) step = -step
            apply(Prefs.get(context).playerShare() + step)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /** Leaving the line ends a move made with the remote. */
    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (!gainFocus) setMoving(false)
    }

    private fun setMoving(on: Boolean) {
        moving = on
        invalidate()
    }

    /** The column before this line. */
    private fun player(): View? {
        val row = parent as? LinearLayout ?: return null
        return row.getChildAt(row.indexOfChild(this) - 1)
    }

    /** Gives the player this share of the width, kept inside sensible limits, and remembers it. */
    private fun apply(share: Float) {
        val row = parent as? LinearLayout ?: return
        val left = player() ?: return
        val right = row.getChildAt(row.indexOfChild(this) + 1) ?: return
        val kept = share.coerceIn(MIN_SHARE, MAX_SHARE)
        for ((view, weight) in listOf(left to kept, right to 1f - kept)) {
            val params = view.layoutParams as LinearLayout.LayoutParams
            params.weight = weight
            view.layoutParams = params
        }
        Prefs.get(context).setPlayerShare(kept)
    }

    /** Sizes the play button and the padding of the other controls to the player's width. */
    private fun fitControls(width: Int) {
        val row = parent as? View ?: return
        val play = row.findViewById<View>(R.id.np_play) ?: return
        val big = resources.getDimensionPixelSize(R.dimen.ctl_big)
        // The play button has 1.3 of the 5.3 parts of the control row, inside 40dp of margins.
        val side = minOf(big, ((width - 40 * dp) * 1.3f / 5.3f).toInt())
        val box = play.layoutParams
        if (box.width != side) {
            box.width = side
            box.height = side
            play.layoutParams = box
        }
        val column = (width - 40 * dp) / 5.3f
        for ((id, normal) in listOf(
            R.id.np_shuffle to R.dimen.ctl_small_pad, R.id.np_repeat to R.dimen.ctl_small_pad,
            R.id.np_prev to R.dimen.ctl_mid_pad, R.id.np_next to R.dimen.ctl_mid_pad,
        )) {
            val pad = minOf(resources.getDimensionPixelSize(normal), maxOf((6 * dp).toInt(), (column * 0.18f).toInt()))
            row.findViewById<View>(id)?.setPadding(pad, pad, pad, pad)
        }
    }

    private companion object {
        /** The narrowest and widest the player may be, as a share of the screen. */
        const val MIN_SHARE = 0.28f
        const val MAX_SHARE = 0.50f
    }
}