package com.musicplayer.lite

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.Interpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView

/**
 * The small movements of the app, all with the same feel. With the device's animations switched off, or
 * while a view is not on the screen, everything jumps to its end at once.
 */
object Motion {
    /** Starts quickly and comes to rest softly. */
    val SOFT: Interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    private const val APPEAR_MS = 240L
    private const val FADE_MS = 200L

    /** True when this view is on the screen and the device lets things move. */
    fun on(v: View): Boolean = ValueAnimator.areAnimatorsEnabled() && v.isAttachedToWindow && v.isShown

    /** Fades a view in while it moves to its place from [dx], [dy] (in dp) beside it. */
    fun appear(v: View, dx: Float = 0f, dy: Float = 0f) {
        v.animate().cancel()
        if (!on(v)) {
            v.alpha = 1f
            v.translationX = 0f
            v.translationY = 0f
            return
        }
        val density = v.resources.displayMetrics.density
        v.alpha = 0f
        v.translationX = dx * density
        v.translationY = dy * density
        v.animate().alpha(1f).translationX(0f).translationY(0f)
            .setInterpolator(SOFT).setDuration(APPEAR_MS).withLayer().start()
    }

    /** Shows a view softly, or takes it away at once. */
    fun setShown(v: View, shown: Boolean, dy: Float) {
        val was = v.visibility == View.VISIBLE
        v.visibility = if (shown) View.VISIBLE else View.GONE
        if (shown && !was) appear(v, 0f, dy)
    }

    /** Moves the transparency of a view to [alpha]. */
    fun fadeTo(v: View, alpha: Float) {
        v.animate().cancel()
        if (on(v)) v.animate().alpha(alpha).setInterpolator(SOFT).setDuration(FADE_MS).start() else v.alpha = alpha
    }

    /** Fades a drawable in, for example the light glass over the button that the remote has chosen. */
    fun fadeIn(d: Drawable) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        ObjectAnimator.ofInt(d, "alpha", 0, 255).setDuration(FADE_MS).start()
    }

    /** Writes a new text; when it is different from the old one it comes up softly. */
    fun setText(v: TextView, text: CharSequence) {
        if (v.text.toString() == text.toString()) return
        v.text = text
        appear(v, 0f, 5f)
    }

    /** A button gives a little push in its own direction ([dp] to the right, or to the left when negative). */
    fun nudge(v: View, dp: Float) {
        v.animate().cancel()
        v.translationX = 0f
        if (!on(v)) return
        v.animate().translationX(dp * v.resources.displayMetrics.density).setInterpolator(SOFT).setDuration(90)
            .withEndAction {
                v.animate().translationX(0f).setInterpolator(OvershootInterpolator(2f)).setDuration(240).start()
            }.start()
    }

    /** Turns a button once around, ending as it was. */
    fun spin(v: View) {
        v.animate().cancel()
        v.rotation = 0f
        if (!on(v)) return
        v.rotation = -180f
        v.animate().rotation(0f).setInterpolator(SOFT).setDuration(360).start()
    }
}
