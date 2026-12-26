package com.musicplayer.lite

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.widget.ImageButton

/**
 * The picture on the play button. The play triangle is made of two halves, and when the music starts each
 * half flows into one of the two pause bars, and back again when it stops.
 */
class PlayPauseDrawable(density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val size = Math.round(VIEW * density)
    private var tint: ColorStateList? = null
    private var animator: ValueAnimator? = null

    /** 0 is the play triangle, 1 is the two pause bars. */
    private var progress = 0f
    private var playing = false

    init {
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL_AND_STROKE   // the stroke makes the corners round
        paint.strokeJoin = Paint.Join.ROUND
    }

    /** True when it shows pause, or is on its way there. */
    fun isPlaying(): Boolean = playing

    /** How far it is from the triangle (0) to the bars (1). */
    fun shape(): Float = progress

    /** Changes to pause (true) or play (false), flowing over when [smooth]. */
    fun setPlaying(on: Boolean, smooth: Boolean) {
        val target = if (on) 1f else 0f
        if (playing == on && (smooth || progress == target)) return
        playing = on
        animator?.cancel()
        animator = null
        if (!smooth) {
            progress = target
            invalidateSelf()
            return
        }
        val a = ValueAnimator.ofFloat(progress, target)
        a.duration = MORPH_MS
        a.interpolator = Motion.SOFT
        a.addUpdateListener {
            progress = it.animatedValue as Float
            invalidateSelf()
        }
        animator = a
        a.start()
    }

    /** Draws both halves as one shape, in a square of 24 units like the other icons. */
    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        path.rewind()
        addHalf(PLAY_LEFT, PAUSE_LEFT)
        addHalf(PLAY_RIGHT, PAUSE_RIGHT)
        paint.strokeWidth = 2f * (PLAY_ROUND + (PAUSE_ROUND - PLAY_ROUND) * progress)
        val saved = canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.scale(b.width() / VIEW, b.height() / VIEW)
        canvas.drawPath(path, paint)
        canvas.restoreToCount(saved)
    }

    /** Adds one half, somewhere between its place in the triangle and its place as a bar. */
    private fun addHalf(play: FloatArray, pause: FloatArray) {
        for (i in play.indices step 2) {
            val x = play[i] + (pause[i] - play[i]) * progress
            val y = play[i + 1] + (pause[i + 1] - play[i + 1]) * progress
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    /** As big as the other icons. */
    override fun getIntrinsicWidth(): Int = size

    /** As big as the other icons. */
    override fun getIntrinsicHeight(): Int = size

    /** The button gives the icon its colour. */
    override fun setTintList(tint: ColorStateList?) {
        this.tint = tint
        paint.color = tint?.getColorForState(state, tint.defaultColor) ?: Color.WHITE
        invalidateSelf()
    }

    /** True when the colour depends on the state of the button. */
    override fun isStateful(): Boolean = tint?.isStateful == true

    /** Takes the colour for the new state of the button. */
    override fun onStateChange(state: IntArray): Boolean {
        val t = tint ?: return false
        val color = t.getColorForState(state, t.defaultColor)
        if (color == paint.color) return false
        paint.color = color
        invalidateSelf()
        return true
    }

    /** See-through as asked for. */
    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    /** A colour filter is laid over the icon. */
    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private const val VIEW = 24f
        private const val MORPH_MS = 260L
        private const val PLAY_ROUND = 1.5f
        private const val PAUSE_ROUND = 1f

        /** The corners (x, y) of the two halves, clockwise from the top left one. */
        private val PLAY_LEFT = floatArrayOf(8.9f, 5.9f, 13.7f, 8.95f, 13.7f, 15.05f, 8.9f, 18.1f)
        private val PLAY_RIGHT = floatArrayOf(13.7f, 8.95f, 18.5f, 12f, 18.5f, 12f, 13.7f, 15.05f)
        private val PAUSE_LEFT = floatArrayOf(7.8f, 5.8f, 10f, 5.8f, 10f, 18.2f, 7.8f, 18.2f)
        private val PAUSE_RIGHT = floatArrayOf(14f, 5.8f, 16.2f, 5.8f, 16.2f, 18.2f, 14f, 18.2f)

        /** Shows pause (true) or play (false) on a play button. The first time it is there at once. */
        fun show(button: ImageButton, playing: Boolean) {
            val now = button.drawable as? PlayPauseDrawable
            if (now != null) {
                now.setPlaying(playing, Motion.on(button))
                return
            }
            val made = PlayPauseDrawable(button.resources.displayMetrics.density)
            made.setPlaying(playing, false)
            button.setImageDrawable(made)
        }
    }
}
