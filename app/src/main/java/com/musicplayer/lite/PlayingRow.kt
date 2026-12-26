package com.musicplayer.lite

import android.widget.ListView

/** Keeps the playing song in sight in a list. */
object PlayingRow {

    /** True when the whole row can be seen, not hidden above, below or under the bottom bar. */
    fun isOnScreen(list: ListView, position: Int): Boolean {
        val row = list.getChildAt(position - list.firstVisiblePosition) ?: return false
        return row.top >= list.paddingTop && row.bottom <= list.height - list.paddingBottom
    }

    /** Where the playing song stands: a third down the screen, with the next songs under it. */
    fun place(list: ListView): Int = maxOf(0, (list.height - list.paddingTop - list.paddingBottom) / 3)

    /** Moves the list at once so that the row stands at its place. */
    fun show(list: ListView, position: Int) {
        list.setSelectionFromTop(position, place(list))
    }
}
