package com.musicplayer.lite

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The chooser for the moving bars: one tile for each design, with the bars themselves as its
 * picture. In the player's menu the pictures move ([moves]); in Settings they stand still, so
 * that the long page scrolls lightly. A tap saves the design and every screen shows it at once.
 */
class BarStylePicker(context: Context, attrs: AttributeSet?, private val moves: Boolean) : LinearLayout(context, attrs) {

    /** Hears which design was tapped. */
    fun interface Listener {
        fun onChosen(style: Int)
    }

    private val tiles = ArrayList<View>()
    private var listener: Listener? = null

    /** From a layout file (Settings): the pictures stand still. */
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, false)

    init {
        orientation = VERTICAL
        val inflater = LayoutInflater.from(context)
        for (first in EqBarsView.STYLES.indices step PER_ROW) {
            val row = LinearLayout(context)
            for (i in first until minOf(first + PER_ROW, EqBarsView.STYLES.size)) {
                val tile = inflater.inflate(R.layout.tile_bar_style, row, false)
                fill(tile, EqBarsView.STYLES[i])
                row.addView(tile)
                tiles.add(tile)
            }
            addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        mark(Prefs.get(context).barStyle())
    }

    /** Tells `l` about every tap on a tile (the menu closes itself then). */
    fun setListener(l: Listener?) {
        listener = l
    }

    /** The tile of a design, so tests can press it. */
    fun tile(style: Int): View = tiles[EqBarsView.STYLES.indexOf(style)]

    /** Gives a tile its name, its picture and what a tap on it does. */
    private fun fill(tile: View, style: Int) {
        tile.findViewById<TextView>(R.id.tile_name).setText(nameOf(style))
        val bars = tile.findViewById<EqBarsView>(R.id.tile_bars)
        if (style == EqBarsView.STYLE_NONE) {   // nothing to show: a crossed-out circle
            bars.visibility = View.GONE
            tile.findViewById<View>(R.id.tile_none).visibility = View.VISIBLE
        } else {
            bars.setStyle(style)
            bars.setPlaying(true)
            if (!moves) bars.setFrameTime(EqBarsView.STILL_MS)
        }
        tile.setOnClickListener { v ->
            Haptics.tap(v)
            choose(style)
        }
        // A screen reader says which tile is the chosen one.
        tile.accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.isCheckable = true
                info.isChecked = host.isActivated
            }
        }
    }

    /** Saves the design and shows it everywhere, on the song's picture first of all. */
    private fun choose(style: Int) {
        Prefs.get(context).setBarStyle(style)
        mark(style)
        EqBarsView.styleChanged()
        listener?.onChosen(style)
    }

    /** Puts the ring around the chosen tile; on a TV the remote starts there. */
    private fun mark(style: Int) {
        for (i in tiles.indices) {
            val chosen = EqBarsView.STYLES[i] == style
            tiles[i].isActivated = chosen
            tiles[i].isFocusedByDefault = chosen
        }
    }

    companion object {
        /** Two rows of five fit a phone, a car screen and a TV. */
        private const val PER_ROW = 5

        /** The name of a design (a string resource). */
        @JvmStatic
        fun nameOf(style: Int): Int = when (style) {
            EqBarsView.STYLE_FLOATING -> R.string.bar_style_floating
            EqBarsView.STYLE_BUBBLES -> R.string.bar_style_bubbles
            EqBarsView.STYLE_DOTS -> R.string.bar_style_dots
            EqBarsView.STYLE_GLOW -> R.string.bar_style_glow
            EqBarsView.STYLE_MIRROR -> R.string.bar_style_mirror
            EqBarsView.STYLE_REFLECT -> R.string.bar_style_reflect
            EqBarsView.STYLE_WAVE -> R.string.bar_style_wave
            EqBarsView.STYLE_LINE -> R.string.bar_style_line
            EqBarsView.STYLE_NONE -> R.string.bar_style_none
            else -> R.string.bar_style_bars
        }
    }
}
