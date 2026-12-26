package com.musicplayer.lite

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * The slim bar behind the player's buttons. The big play button stands out above and below it, so the
 * bar is left open in the middle: its edges would shine through the glass of the button.
 */
class ControlBarView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val hole = Path()
    private val radius = resources.getDimension(R.dimen.ctl_big) * 0.49f

    /** The hole stays in the middle, where the play button is. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        hole.rewind()
        hole.addCircle(w / 2f, h / 2f, radius, Path.Direction.CW)
    }

    /** Draws the bar around the hole. */
    override fun draw(canvas: Canvas) {
        val saved = canvas.save()
        canvas.clipOutPath(hole)
        super.draw(canvas)
        canvas.restoreToCount(saved)
    }
}
