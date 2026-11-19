package com.musicplayer.lite

import android.app.Activity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.SeekBar
import kotlin.math.abs

/**
 * Drag the whole screen down to close it, like a sheet on an iPhone. The screen follows the
 * finger and slides away. Sliders keep their own drag, so a touch that starts on one is ignored.
 */
class SwipeDownToClose(private val activity: Activity) {
    private val slop = ViewConfiguration.get(activity).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var dragging = false
    private var velocity: VelocityTracker? = null
    private var injecting = false

    /** Call from dispatchTouchEvent. True when this gesture has taken the touch. */
    @Suppress("DEPRECATION")
    fun onTouch(e: MotionEvent): Boolean {
        if (injecting) return false   // the cancel that this class sends to the children itself
        val content = activity.findViewById<View>(android.R.id.content) ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                dragging = false
                tracking = !startsOnSlider(content, e.rawX, e.rawY)
                velocity?.recycle()
                velocity = VelocityTracker.obtain().also { it.addMovement(e) }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                velocity?.addMovement(e)
                val dx = e.rawX - downX
                val dy = e.rawY - downY
                if (!dragging && dy > slop * 2 && dy > abs(dx) * 1.5f) {
                    dragging = true
                    val cancel = MotionEvent.obtain(e)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    injecting = true
                    try {
                        activity.window.decorView.dispatchTouchEvent(cancel)   // children stop their own touch
                    } finally {
                        injecting = false
                    }
                    cancel.recycle()
                }
                if (dragging) {
                    content.translationY = maxOf(0f, dy)
                    return true
                }
                return false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                var vy = 0f
                val v = velocity
                if (v != null) {
                    v.addMovement(e)
                    v.computeCurrentVelocity(1000)
                    vy = v.yVelocity
                    v.recycle()
                    velocity = null
                }
                if (!dragging) return false
                dragging = false
                tracking = false
                val dy = e.rawY - downY
                val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL
                if (!cancelled && (dy > content.height * 0.18f || vy > 1200f)) {
                    activity.finish()
                    activity.overridePendingTransition(0, R.anim.slide_down)
                } else {
                    content.animate().translationY(0f).setDuration(200).start()
                }
                return true
            }
            else -> return dragging
        }
    }

    private companion object {
        fun startsOnSlider(root: View, rawX: Float, rawY: Float): Boolean = sliderAt(root, rawX, rawY)

        fun sliderAt(v: View, rawX: Float, rawY: Float): Boolean {
            val at = IntArray(2)
            v.getLocationOnScreen(at)
            if (rawX < at[0] || rawX > at[0] + v.width || rawY < at[1] || rawY > at[1] + v.height) return false
            if (v is SeekBar || v.id == R.id.np_volume_row) return true
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    if (v.getChildAt(i).visibility == View.VISIBLE && sliderAt(v.getChildAt(i), rawX, rawY)) return true
                }
            }
            return false
        }
    }
}
