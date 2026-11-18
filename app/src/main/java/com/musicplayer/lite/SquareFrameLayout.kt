package com.musicplayer.lite

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * A frame that is as large a square as its parent allows. Everything inside it is as wide as the
 * square, and as tall too unless it has a height of its own. The cover and the moving bars over it
 * are therefore always exactly as wide as each other.
 */
class SquareFrameLayout(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        // Measure as a plain frame first, then make it the largest square that fits, and give that
        // square to every child.
        super.onMeasure(widthSpec, heightSpec)
        val size = minOf(measuredWidth, measuredHeight)
        val exact = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val fixedHeight = child.layoutParams.height   // the bars have a height of their own
            child.measure(exact, if (fixedHeight > 0) MeasureSpec.makeMeasureSpec(fixedHeight, MeasureSpec.EXACTLY) else exact)
        }
        setMeasuredDimension(size, size)
    }
}
