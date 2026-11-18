package com.musicplayer.lite

import android.content.Context
import android.util.AttributeSet
import android.view.ViewOutlineProvider
import android.widget.ImageView

/** An ImageView clipped to the rounded corners of its background (works from Android 5). */
open class RoundedImageView(context: Context, attrs: AttributeSet?) : ImageView(context, attrs) {
    init {
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
    }
}
