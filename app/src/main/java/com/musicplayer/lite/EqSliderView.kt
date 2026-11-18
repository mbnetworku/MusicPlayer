package com.musicplayer.lite

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * A vertical slider for one equalizer band. The centre line is 0 dB; the bar is
 * drawn from there to the thumb, so boosts and cuts read at a glance.
 */
class EqSliderView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    interface Listener {
        fun onLevelChanged(slider: EqSliderView, millibels: Int)

        fun onDragEnd(slider: EqSliderView)
    }

    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbRadius: Float
    private val inset: Float
    private val tickHalf: Float
    private val accent: Int
    private val dim: Int

    private var min = -1500
    private var max = 1500
    private var level = 0
    private var listener: Listener? = null

    init {
        val d = resources.displayMetrics.density
        thumbRadius = 11 * d
        inset = thumbRadius + 2 * d
        tickHalf = 9 * d
        accent = if (Design.isNew(context)) Design.accent(context) else context.getColor(R.color.accent)
        dim = context.getColor(R.color.icon_dim)
        ring.style = Paint.Style.STROKE
        ring.strokeWidth = 2 * d
        ring.color = Design.accent(context)

        track.color = context.getColor(R.color.eq_track)
        track.strokeWidth = 6 * d
        track.strokeCap = Paint.Cap.ROUND
        fill.strokeWidth = 6 * d
        fill.strokeCap = Paint.Cap.ROUND
        tick.color = context.getColor(R.color.text_tertiary)
        tick.strokeWidth = 1.5f * d
    }

    fun setListener(l: Listener?) {
        listener = l
    }

    fun setRange(minMb: Int, maxMb: Int) {
        min = minMb
        max = maxOf(maxMb, minMb + 1)
        level = Fmt.clamp(level, min, max)
        invalidate()
    }

    fun setLevel(millibels: Int) {
        level = Fmt.clamp(millibels, min, max)
        invalidate()
    }

    fun getLevel(): Int = level

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        invalidate()
    }

    private fun top(): Float = paddingTop + inset

    private fun bottom(): Float = height - paddingBottom - inset

    private fun yFor(mb: Int): Float {
        val t = (mb - min) / (max - min).toFloat()
        return bottom() - t * (bottom() - top())
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val y0 = yFor(0)
        val y = yFor(level)
        val on = isEnabled

        c.drawLine(cx, top(), cx, bottom(), track)
        fill.color = if (on) accent else dim
        c.drawLine(cx, y0, cx, y, fill)
        c.drawLine(cx - tickHalf, y0, cx + tickHalf, y0, tick)
        thumb.color = if (on) accent else dim
        c.drawCircle(cx, y, thumbRadius, thumb)
        if (on) c.drawCircle(cx, y, thumbRadius - ring.strokeWidth / 2f, ring)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return false
        return when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                update(e.y)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                update(e.y)
                true
            }
            MotionEvent.ACTION_UP -> {
                update(e.y)
                performClick()
                listener?.onDragEnd(this)
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                listener?.onDragEnd(this)
                true
            }
            else -> super.onTouchEvent(e)
        }
    }

    override fun performClick(): Boolean = super.performClick()

    private fun update(y: Float) {
        val span = bottom() - top()
        if (span <= 0) return
        val t = (bottom() - y) / span
        val raw = Math.round(min + t * (max - min))
        val snapped = Fmt.clamp(Math.round(raw / STEP.toFloat()) * STEP, min, max)
        if (snapped != level) {
            level = snapped
            invalidate()
            listener?.onLevelChanged(this, level)
        }
    }

    private companion object {
        const val STEP = 100 // whole dB
    }
}
