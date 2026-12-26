package com.musicplayer.lite

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.database.DataSetObserver
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.widget.AdapterView
import android.widget.EditText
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
            } else if (now != null && now !is ScrollView && now !is EditText) {   // no choice of its own, or has a cursor
                marked = now
                before = now.foreground
                now.foreground = now.context.getDrawable(R.drawable.glass_pill_focus)?.also { Motion.fadeIn(it) }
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
        chooseTitle(list, false)
        list.setOnKeyListener { _, code, event ->
            val down = event.action == KeyEvent.ACTION_DOWN
            when {
                // Up from the first song goes to the two buttons.
                code == KeyEvent.KEYCODE_DPAD_UP && isFirstSong(list) && hasButtons(list) -> {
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
                    if (list.hasFocus() && !list.isFocused) return@post   // Play all or Shuffle has the remote
                    chooseTitle(list, false)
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
        chooseTitle(list, false)
        val adapter = list.adapter
        val first = (list.firstVisiblePosition until adapter.count).firstOrNull { adapter.isEnabled(it) } ?: return
        list.requestFocus()
        // It stays where it is on the screen, so the title block above it stays in view too.
        list.setSelectionFromTop(first, list.getChildAt(first - list.firstVisiblePosition)?.top ?: 0)
    }

    /** Before the list moves to another song: takes the remote back from Play all or Shuffle, which scroll away. */
    fun backToList(list: ListView) {
        if (!isTv(list.context) || !list.hasFocus() || list.isFocused) return
        chooseTitle(list, false)
        list.requestFocus()
    }

    /** True when the list starts with a title block that has Play all and Shuffle. */
    private fun hasButtons(list: ListView): Boolean {
        val title = (list.adapter as? RowAdapter)?.takeIf { it.count > 0 }?.getItem(0) ?: return false
        return title.type == RowAdapter.HEADER && title.actions
    }

    /** Scrolls to the top and gives the remote to the Play all button. */
    private fun toButtons(list: ListView) {
        chooseTitle(list, true)
        list.setSelection(0)
        list.post {   // after the list has been laid out again, with the title block on the screen
            val title = list.getChildAt(0) ?: return@post
            val play = title.findViewById<View>(R.id.hdr_play) ?: return@post
            // Down from the two buttons goes to the first song under them.
            val down = View.OnKeyListener { _, code, event ->
                if (code == KeyEvent.KEYCODE_DPAD_DOWN && event.action == KeyEvent.ACTION_DOWN) toSongs(list)
                code == KeyEvent.KEYCODE_DPAD_DOWN
            }
            play.setOnKeyListener(down)
            play.nextFocusUpId = R.id.btn_search
            title.findViewById<View>(R.id.hdr_shuffle)?.let {
                it.setOnKeyListener(down)
                it.nextFocusUpId = R.id.btn_more
            }
            play.requestFocus()
        }
    }

    /**
     * Opens the title block of a list to the remote, or closes it again. While it is closed the
     * list keeps the remote to itself, so the "⋯" buttons in the rows are skipped.
     */
    private fun chooseTitle(list: ListView, on: Boolean) {
        (list.adapter as? RowAdapter)?.titleCanBeChosen = on
        list.itemsCanFocus = on
        // Turning itemsCanFocus off blocks the buttons, and turning it on again does not undo that.
        if (on) list.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    }

    /** Gives the remote to the song list as soon as the songs have been read, only the first time. */
    private fun focusOnceFilled(list: ListView) {
        list.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (list.count == 0 || list.childCount == 0) return
                list.viewTreeObserver.removeOnGlobalLayoutListener(this)
                list.post {
                    val chosen = list.selectedItemPosition
                    // The playing song may be chosen already; else the first song on the screen.
                    if (chosen > 0 && list.adapter.isEnabled(chosen)) list.requestFocus() else toSongs(list)
                }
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

    /**
     * On a wide screen each icon sits beside its name, so the bar needs much less height. On a small
     * car screen the icon, the gap and then the text get smaller together until every name fits.
     */
    private fun slimTabs(tabs: ViewGroup) {
        val density = tabs.resources.displayMetrics.density
        val names = ArrayList<TextView>()
        val icons = ArrayList<Drawable>()
        for (i in 0 until tabs.childCount) {
            val tab = tabs.getChildAt(i) as? TextView ?: continue
            val icon = tab.compoundDrawables[1] ?: continue   // the icon above the name
            tab.setPadding(0, 0, 0, 0)
            tab.gravity = Gravity.CENTER
            tab.compoundDrawablePadding = (8 * density).toInt()
            tab.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
            names.add(tab)
            icons.add(icon)
        }
        if (names.isEmpty()) return
        val normalText = names[0].textSize
        var fittedTo = 0
        tabs.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val width = names[0].width
            if (width == 0 || width == fittedTo) return@addOnLayoutChangeListener
            fittedTo = width
            tabs.post { fitNames(names, icons, width, normalText, density) }
        }
    }

    /** Gives all tabs one text size and icon size with which the longest name fits in [width] px. */
    private fun fitNames(names: List<TextView>, icons: List<Drawable>, width: Int, normalText: Float, density: Float) {
        val paint = TextPaint(names[0].paint)
        paint.textSize = normalText
        val longest = names.maxOf { paint.measureText(it.text.toString()) }
        var icon = icons[0].intrinsicWidth
        var gap = (8 * density).toInt()
        val edge = 2 * (3 * density).toInt()   // a little air at both sides
        if (longest + icon + gap + edge > width) {
            icon = minOf(icon, (18 * density).toInt())
            gap = (4 * density).toInt()
        }
        val room = width - icon - gap - edge
        val text = if (longest > room) normalText * maxOf(room / longest, 0.7f) else normalText
        paint.textSize = text
        for (i in names.indices) {
            val name = names[i]
            icons[i].setBounds(0, 0, icon, icon)
            name.setCompoundDrawablesRelative(icons[i], null, null, null)
            name.compoundDrawablePadding = gap
            name.setTextSize(TypedValue.COMPLEX_UNIT_PX, text)
            // The padding on both sides keeps icon and name together in the middle.
            val used = Math.ceil((paint.measureText(name.text.toString()) + icon + gap).toDouble()).toInt()
            val side = ((width - used) / 2).coerceAtLeast(0)
            name.setPadding(side, 0, side, 0)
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
