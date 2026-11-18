package com.musicplayer.lite

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * The equalizer response as a smooth curve. Points sit over the centres of the
 * band sliders below, so the two line up.
 */
class EqCurveView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zero = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = Paint(Paint.ANTI_ALIAS_FLAG)
    private val curve = Path()
    private val shade = Path()
    private val pad: Float
    private val accent: Int
    private val dim: Int

    private var levels = IntArray(0)
    private var xs = FloatArray(2)
    private var ys = FloatArray(2)
    /** The curve shows +/- this many millibels; levels beyond it flatten against the edge. */
    private var span = 1000
    private var active = true

    init {
        val d = resources.displayMetrics.density
        pad = 10 * d
        accent = Design.accent(context)
        dim = context.getColor(R.color.icon_dim)

        grid.color = context.getColor(R.color.divider)
        grid.strokeWidth = 1 * d
        zero.color = context.getColor(R.color.outline)
        zero.strokeWidth = 1.5f * d
        line.style = Paint.Style.STROKE
        line.strokeWidth = 2.5f * d
        line.strokeCap = Paint.Cap.ROUND
        line.strokeJoin = Paint.Join.ROUND
        area.style = Paint.Style.FILL
    }

    fun setData(levelsMb: IntArray, minMb: Int, maxMb: Int) {
        levels = levelsMb.clone()
        if (xs.size != levels.size + 2) {
            xs = FloatArray(levels.size + 2)
            ys = FloatArray(levels.size + 2)
        }
        span = maxOf(100, minOf(1000, maxOf(Math.abs(minMb), Math.abs(maxMb))))
        invalidate()
    }

    fun setActive(on: Boolean) {
        active = on
        invalidate()
    }

    private fun yFor(mb: Int): Float {
        val t = (Fmt.clamp(mb, -span, span) + span) / (2f * span)
        return height - pad - t * (height - 2 * pad)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val top = yFor(span)
        val bottom = yFor(-span)
        c.drawLine(0f, top, w, top, grid)
        c.drawLine(0f, bottom, w, bottom, grid)
        val y0 = yFor(0)
        c.drawLine(0f, y0, w, y0, zero)

        val n = levels.size
        if (n == 0) return

        // Points over the band centres, plus flat extensions to both edges.
        val colW = w / n
        for (i in 0 until n) {
            xs[i + 1] = colW * (i + 0.5f)
            ys[i + 1] = yFor(levels[i])
        }
        xs[0] = 0f
        ys[0] = ys[1]
        xs[n + 1] = w
        ys[n + 1] = ys[n]

        curve.reset()
        curve.moveTo(xs[0], ys[0])
        val last = n + 1
        for (i in 0 until last) {
            val p0 = maxOf(i - 1, 0)
            val p3 = minOf(i + 2, last)
            val c1x = xs[i] + (xs[i + 1] - xs[p0]) / 6f
            val c1y = ys[i] + (ys[i + 1] - ys[p0]) / 6f
            val c2x = xs[i + 1] - (xs[p3] - xs[i]) / 6f
            val c2y = ys[i + 1] - (ys[p3] - ys[i]) / 6f
            curve.cubicTo(c1x, c1y, c2x, c2y, xs[i + 1], ys[i + 1])
        }

        val color = if (active) accent else dim
        shade.set(curve)
        shade.lineTo(w, y0)
        shade.lineTo(0f, y0)
        shade.close()
        area.color = color
        area.alpha = if (active) 48 else 28
        c.drawPath(shade, area)

        line.color = color
        c.drawPath(curve, line)
    }
}
