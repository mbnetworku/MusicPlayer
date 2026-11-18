package com.musicplayer.lite

import android.content.Context
import android.util.AttributeSet

/** An ImageView that is as large a square as its parent allows. */
class SquareImageView(context: Context, attrs: AttributeSet?) : RoundedImageView(context, attrs) {

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        val wFree = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
        val hFree = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
        val size = when {
            wFree && hFree -> 0
            wFree -> h
            hFree -> w
            else -> minOf(w, h)
        }
        setMeasuredDimension(size, size)
    }
}
