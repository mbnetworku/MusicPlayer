package com.musicplayer.lite

import android.content.res.Configuration

/**
 * How big the text and the buttons are. "Automatic" takes the size from the device itself, so nothing is fixed:
 *  - a car screen is small and is read from farther away, so everything grows as far as the screen has room;
 *  - a TV is big, so it keeps the normal size;
 *  - a phone follows its own text size, the one chosen in the phone's settings.
 * The device's own text size always counts, also with the other choices.
 *
 * On a big screen the whole layout grows (text, rows and buttons together), as far as the two-panel
 * layout still fits. What is left of the wish, and everything on a phone, goes to the text alone.
 */
object TextSize {
    const val AUTOMATIC = 0
    const val NORMAL = 1
    const val LARGE = 2
    const val LARGEST = 3

    /** The smallest screen the wide layout is made for (the folder names say w640dp-h400dp-land). */
    private const val WIDE_W = 640
    private const val WIDE_H = 400

    /** A tall screen this wide is a tablet or an upright car screen; it may shrink to the width of a phone. */
    private const val TALL_W = 600
    private const val PHONE_W = 411

    /** The most the text alone may grow; more would not fit in the rows. Rows are taller on a phone. */
    private const val MAX_FONT = 1.3f
    private const val MAX_FONT_PHONE = 1.6f

    /** How much bigger the whole layout gets, and how much bigger the text gets on top of that. */
    data class Fit(val zoom: Float, val font: Float)

    /** Works out the sizes for a screen of [w] x [h] dp. On a TV "Automatic" is the normal size. */
    fun fit(w: Int, h: Int, tv: Boolean, choice: Int): Fit {
        val wide = w > h && w >= WIDE_W && h >= WIDE_H
        val tall = h > w && w >= TALL_W
        val big = wide || tall
        val wanted = when (choice) {
            LARGE -> if (big) 1.4f else 1.15f
            LARGEST -> if (big) 1.7f else MAX_FONT
            NORMAL -> 1f
            else -> if (big && !tv) 1.4f else 1f
        }
        if (!big) return Fit(1f, wanted)
        val room = if (wide) minOf(w / WIDE_W.toFloat(), h / WIDE_H.toFloat()) else w / PHONE_W.toFloat()
        val zoom = minOf(wanted, maxOf(room, 1f))
        // Automatic only uses the room there is: a screen without any already shows big text.
        val font = if (choice == LARGE || choice == LARGEST) minOf(wanted / zoom, MAX_FONT) else 1f
        return Fit(zoom, font)
    }

    /** Puts the chosen size into a screen's configuration. Returns false when nothing had to change. */
    fun apply(config: Configuration, tv: Boolean, choice: Int): Boolean {
        val w = config.screenWidthDp
        val h = config.screenHeightDp
        val fit = fit(w, h, tv, choice)
        if (fit.zoom == 1f && fit.font == 1f) return false
        // The device may already ask for bigger text; together they stay within what fits in a row.
        val most = if (w > h) MAX_FONT else MAX_FONT_PHONE
        config.fontScale = maxOf(config.fontScale, minOf(config.fontScale * fit.font, most))
        if (fit.zoom > 1f) {
            config.densityDpi = Math.round(config.densityDpi * fit.zoom)
            // Bigger dots mean that fewer of them fit; never so few that the wide layout is lost.
            val wide = w > h
            config.screenWidthDp = maxOf((w / fit.zoom).toInt(), if (wide) WIDE_W else PHONE_W)
            config.screenHeightDp = maxOf((h / fit.zoom).toInt(), if (wide) WIDE_H else 0)
            config.smallestScreenWidthDp = (config.smallestScreenWidthDp / fit.zoom).toInt()
        }
        return true
    }
}
