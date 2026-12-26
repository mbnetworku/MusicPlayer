package com.musicplayer.lite

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.widget.AbsListView
import android.widget.ListView
import kotlin.math.abs

/**
 * Moves a song list softly to the playing song. The user always comes first: a finger on the list stops
 * the move, and [onBrowse] is told of every scroll that the user makes.
 */
class ListGlide(private val list: ListView, private val onBrowse: () -> Unit = {}) : AbsListView.OnScrollListener {
    private var animator: ValueAnimator? = null

    init {
        list.setOnScrollListener(this)
    }

    /** Goes to a row: near ones by scrolling, far ones at once with a soft fade. */
    fun to(position: Int) {
        stop()
        if (!Motion.on(list) || list.childCount == 0) {
            PlayingRow.show(list, position)
            return
        }
        if (abs(position - list.firstVisiblePosition) > NEAR_SCREENS * list.childCount) {
            PlayingRow.show(list, position)
            Motion.appear(list)
            return
        }
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = GLIDE_MS
        a.interpolator = Motion.SOFT
        var done = 0f
        a.addUpdateListener {
            // Each picture takes its share of what is still left, so the end is always right.
            val now = it.animatedValue as Float
            if (now > done && done < 1f) list.scrollListBy(Math.round(left(position) * (now - done) / (1f - done)))
            done = now
        }
        a.addListener(object : AnimatorListenerAdapter() {
            /** Arrived: exactly at its place, and the row is the chosen one for a remote. */
            override fun onAnimationEnd(animation: Animator) {
                if (animator !== animation) return   // stopped on the way
                animator = null
                if (position < list.count) PlayingRow.show(list, position)
            }
        })
        animator = a
        a.start()
    }

    /** How far the row still has to go up (or down when negative), in pixels. */
    private fun left(position: Int): Float {
        val first = list.firstVisiblePosition
        val rows = list.childCount
        if (rows == 0) return 0f
        val place = PlayingRow.place(list)
        val top = list.paddingTop
        list.getChildAt(position - first)?.let { return (it.top - top - place).toFloat() }
        // Not on the screen yet: guessed from the rows that are, and better with every picture.
        val firstRow = list.getChildAt(0)
        val each = (list.getChildAt(rows - 1).bottom - firstRow.top) / rows.toFloat()
        return firstRow.top + (position - first) * each - top - place
    }

    /** Leaves the list where it is now. */
    fun stop() {
        val a = animator ?: return
        animator = null
        a.cancel()
    }

    /** Reported for a finger and what follows from it, never for the moves the app makes itself. */
    override fun onScrollStateChanged(view: AbsListView, state: Int) {
        stop()
        onBrowse()
    }

    /** Nothing to do for the single steps. */
    override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {}

    private companion object {
        const val NEAR_SCREENS = 2
        const val GLIDE_MS = 420L
    }
}
