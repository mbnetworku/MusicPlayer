package com.musicplayer.lite

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.widget.ImageView

/** One cover changing softly into the next one. When it is done the view holds only the new cover. */
class CoverFade private constructor(private val old: Drawable, private val next: Drawable) : Drawable() {
    private val area = RectF()
    private var strength = 0

    /** The new cover fills the picture; the old one, which may have another shape, covers the same middle part. */
    override fun onBoundsChange(b: Rect) {
        next.bounds = b
        val w = old.intrinsicWidth
        val h = old.intrinsicHeight
        if (w <= 0 || h <= 0 || next.intrinsicWidth <= 0) {
            old.bounds = b
            return
        }
        val scale = minOf(b.width(), b.height()) / minOf(w, h).toFloat()
        val halfW = Math.round(w * scale / 2f)
        val halfH = Math.round(h * scale / 2f)
        old.setBounds(b.centerX() - halfW, b.centerY() - halfH, b.centerX() + halfW, b.centerY() + halfH)
    }

    /** The old cover with the new one over it, stronger and stronger. */
    override fun draw(canvas: Canvas) {
        old.draw(canvas)
        area.set(bounds)
        val saved = canvas.saveLayerAlpha(area, strength)
        next.draw(canvas)
        canvas.restoreToCount(saved)
    }

    /** The shape is that of the new cover. */
    override fun getIntrinsicWidth(): Int = next.intrinsicWidth

    /** The shape is that of the new cover. */
    override fun getIntrinsicHeight(): Int = next.intrinsicHeight

    /** Not needed for a change that takes a moment. */
    override fun setAlpha(alpha: Int) {}

    /** Not needed for a change that takes a moment. */
    override fun setColorFilter(filter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private const val FADE_MS = 280L

        /** Puts a cover into the view, fading over from the one that is there. */
        fun show(view: ImageView, cover: Drawable) {
            val now = view.drawable
            val old = if (now is CoverFade) now.next else now
            if (old == null || !Motion.on(view)) {
                view.setImageDrawable(cover)
                return
            }
            val fade = CoverFade(old, cover)
            view.setImageDrawable(fade)
            val a = ValueAnimator.ofInt(0, 255)
            a.duration = FADE_MS
            a.addUpdateListener {
                fade.strength = it.animatedValue as Int
                fade.invalidateSelf()
            }
            a.addListener(object : AnimatorListenerAdapter() {
                /** The old cover is not needed any more. */
                override fun onAnimationEnd(animation: Animator) {
                    if (view.drawable === fade) view.setImageDrawable(cover)
                }
            })
            a.start()
        }
    }
}
