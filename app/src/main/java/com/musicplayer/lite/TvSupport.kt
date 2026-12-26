package com.musicplayer.lite

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.database.DataSetObserver
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.widget.AdapterView
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView

/**
 * What a TV needs on top of the car and phone screens: a highlight that follows the remote,
 * short ways between the list, the tabs and the player, and the liquid-glass tab bar.
 */
object TvSupport {

    /** True on a TV or TV box, which is used with a remote instead of a finger. */
    fun isTv(c: Context): Boolean {
        val modes = c.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        return modes.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }

    /**
     * Puts a light piece of glass over whatever the remote has selected in this window.
     * A list is left out: it marks its selected row itself (see [setUpList]).
     */
    fun showFocus(window: Window) {
        if (!isTv(window.context)) return
        var marked: View? = null
        var before: Drawable? = null
        val listener = ViewTreeObserver.OnGlobalFocusChangeListener { _, now ->
            marked?.foreground = before
            marked = null
            if (now is ListView) {
                // Other lists (the queue, for one) mark their selected row the same way.
                now.selector = now.context.getDrawable(R.drawable.glass_pill_states)!!
            } else if (now != null && now !is ScrollView) {   // a scrolling box is no choice of its own
                marked = now
                before = now.foreground
                now.foreground = now.context.getDrawable(R.drawable.glass_pill_focus)
            }
        }
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener(listener)
    }

    /**
     * Makes a song list usable with a remote: the selected row is marked, the Play all and
     * Shuffle buttons can be reached, right goes to the tabs and left goes to the player.
     */
    fun setUpList(list: ListView, tab: () -> View?, player: () -> View?) {
        if (!isTv(list.context)) return
        // Lit only while the list itself has the remote.
        list.selector = list.context.getDrawable(R.drawable.glass_pill_states)!!
        list.itemsCanFocus = false
        list.setOnKeyListener { _, code, event ->
            val down = event.action == KeyEvent.ACTION_DOWN
            val focused = list.findFocus()
            val onButton = focused != null && focused !== list   // Play all or Shuffle
            when {
                // Down from the two buttons goes to the first song under them.
                onButton && code == KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (down) toSongs(list)
                    true
                }
                // Left and right move between the two buttons.
                onButton -> false
                // Up from the first song goes to the two buttons.
                code == KeyEvent.KEYCODE_DPAD_UP && isFirstSong(list) -> {
                    if (down) toButtons(list)
                    true
                }
                else -> {
                    val target = when (code) {
                        KeyEvent.KEYCODE_DPAD_RIGHT -> tab()
                        KeyEvent.KEYCODE_DPAD_LEFT -> player()
                        else -> null
                    }
                    if (down) target?.requestFocus()
                    target != null
                }
            }
        }
        skipLetterRows(list)
        skipTitleAfterRefill(list)
        focusOnceFilled(list)
        // From the player on the left, right leads back to the songs.
        list.rootView.findViewById<View>(R.id.btn_queue)?.nextFocusRightId = list.id
        list.rootView.findViewById<View>(R.id.np_play)?.nextFocusRightId = list.id
        // From the bottom bar, up leads back to the songs.
        val bar = tab()?.parent as? ViewGroup ?: return
        for (i in 0 until bar.childCount) bar.getChildAt(i).nextFocusUpId = list.id
    }

    /**
     * A letter between the songs cannot be chosen. When the list comes to rest on one (after it
     * was filled again, say), the highlight moves on to the song under it.
     */
    private fun skipLetterRows(list: ListView) {
        list.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val adapter = list.adapter
                if (position < 0 || adapter.isEnabled(position)) return
                if (list.hasFocus() && !list.isFocused) return   // Play all or Shuffle has the remote
                val next = (position + 1 until adapter.count).firstOrNull { adapter.isEnabled(it) } ?: return
                list.post { list.setSelection(next) }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    /**
     * Opening an album leaves the highlight where it was, which may now be the title block at the
     * top. It moves to the first song, keeping the title and its buttons on the screen.
     */
    private fun skipTitleAfterRefill(list: ListView) {
        list.adapter?.registerDataSetObserver(object : DataSetObserver() {
            override fun onChanged() {
                list.post {
                    val adapter = list.adapter
                    val at = list.selectedItemPosition
                    if (list.isInTouchMode || at < 0 || at >= adapter.count || adapter.isEnabled(at)) return@post
                    val next = (at + 1 until adapter.count).firstOrNull { adapter.isEnabled(it) } ?: return@post
                    list.setSelectionFromTop(next, if (at == 0) list.getChildAt(0)?.height ?: 0 else 0)
                }
            }
        })
    }

    /** True when no row that can be chosen lies above the selected one, and the list starts with buttons. */
    private fun isFirstSong(list: ListView): Boolean {
        val selected = list.selectedItemPosition
        if (selected < 0) return false
        val adapter = list.adapter
        if (selected == 0 && adapter.isEnabled(0)) return false   // a folder or album at the very top
        return (0 until selected).none { adapter.isEnabled(it) }
    }

    /** Selects the first song that is on the screen and gives the list the remote. */
    private fun toSongs(list: ListView) {
        val adapter = list.adapter
        val first = (list.firstVisiblePosition until adapter.count).firstOrNull { adapter.isEnabled(it) } ?: return
        list.findFocus()?.takeIf { it !== list }?.clearFocus()
        list.itemsCanFocus = false
        list.requestFocus()
        list.setSelection(first)
    }

    /** Scrolls to the top and gives the remote to the Play all button, where the screen has one. */
    private fun toButtons(list: ListView) {
        if (focusPlayAll(list)) return
        list.setSelection(0)
        list.postDelayed({ focusPlayAll(list) }, 100)   // after the list has been laid out again
    }

    /** True if the title block is on the screen and its Play all button now has the remote. */
    private fun focusPlayAll(list: ListView): Boolean {
        if (list.firstVisiblePosition != 0) return false
        val title = list.getChildAt(0) ?: return false
        val play = title.findViewById<View>(R.id.hdr_play) ?: return false
        if (!play.isShown) return false
        list.itemsCanFocus = true
        // Turning itemsCanFocus off blocks the buttons, and turning it on again does not undo that.
        list.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (!play.requestFocus()) return false
        if (title.top < 0) list.scrollListBy(title.top)   // show all of the title block
        return true
    }

    /** Gives the remote to the song list as soon as the songs have been read, only the first time. */
    private fun focusOnceFilled(list: ListView) {
        list.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (list.count == 0 || list.childCount == 0) return
                list.viewTreeObserver.removeOnGlobalLayoutListener(this)
                list.post { toSongs(list) }
            }
        })
    }

    /**
     * Turns the tab bar into moving liquid glass: the songs scroll under it and shine through,
     * blurred. Does nothing when the screen has no glass layer or the glass look is off.
     */
    fun glassTabs(root: View, list: ListView) {
        val glass = root.findViewById<GlassPanelView>(R.id.tabs_glass) ?: return
        val tabs = root.findViewById<ViewGroup>(R.id.tabs) ?: return
        if (!Appearance.glass(root.context)) {
            glass.visibility = View.GONE
        } else {
            tabs.background = null   // the glass behind the tabs is the bar now
            for (i in 0 until tabs.childCount) {
                tabs.getChildAt(i).setBackgroundResource(R.drawable.glass_pill_states)
            }
            glass.setBehind(root.findViewById(R.id.library_page))
            glass.setBaseColor(root.context.getColor(R.color.bg))
        }
        slimTabs(tabs)
        keepUnderTabs(tabs, glass, list)
    }

    /** On a wide screen each icon sits beside its name, so the bar needs much less height. */
    private fun slimTabs(tabs: ViewGroup) {
        val gap = (8 * tabs.resources.displayMetrics.density).toInt()
        for (i in 0 until tabs.childCount) {
            val tab = tabs.getChildAt(i) as? TextView ?: continue
            val icon = tab.compoundDrawables[1] ?: continue   // the icon above the name
            // The padding on both sides keeps icon and name together in the middle.
            tab.setPadding(0, 0, 0, 0)
            tab.compoundDrawablePadding = gap
            tab.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
            tab.gravity = Gravity.CENTER
            tab.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                val name = v as TextView
                val wide = name.paint.measureText(name.text.toString()) + icon.intrinsicWidth + gap
                val side = ((name.width - wide) / 2).toInt().coerceAtLeast(0)
                if (name.paddingLeft != side) name.post { name.setPadding(side, 0, side, 0) }
            }
        }
    }

    /**
     * Keeps the glass exactly as big as the tab bar, and gives the list enough room at its end
     * so that the last song can be scrolled above the bar.
     */
    private fun keepUnderTabs(tabs: View, glass: View, list: ListView) {
        tabs.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val at = tabs.layoutParams as ViewGroup.MarginLayoutParams
            val behind = glass.layoutParams as ViewGroup.MarginLayoutParams
            val room = tabs.height + at.topMargin + at.bottomMargin
            if (behind.height != tabs.height || behind.bottomMargin != at.bottomMargin ||
                behind.leftMargin != at.leftMargin) {
                behind.height = tabs.height
                behind.setMargins(at.leftMargin, 0, at.rightMargin, at.bottomMargin)
                glass.post { glass.layoutParams = behind }
            }
            if (list.paddingBottom != room) {
                list.post { list.setPadding(list.paddingLeft, list.paddingTop, list.paddingRight, room) }
            }
        }
    }
}
