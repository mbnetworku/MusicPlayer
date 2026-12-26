package com.musicplayer.lite

import android.content.Context
import android.util.TypedValue

/**
 * The two designs of the app. Classic is the look the app has always had. New is the iOS-style
 * Liquid Glass look: a small glass tab bar and mini player, rounded shapes everywhere, a blue
 * accent and a Now Playing screen with the volume under the buttons.
 *
 * The app design and the playing screen are chosen separately, so the playing screen can stay
 * Classic while the rest of the app is New (and the other way round). Classic is the default.
 *
 * Colours and shapes that differ are read through theme attributes (`appAccent`,
 * `appArt` ...). The New design is a theme overlay (`R.style.NewDesign`) laid over the
 * normal theme, so a layout only says `?attr/appAccent` and gets the right colour.
 */
object Design {
    const val CLASSIC = 0
    const val NEW = 1

    /** True when the app (lists, bars, settings) uses the New design. */
    @JvmStatic
    fun isNew(c: Context): Boolean = Prefs.get(c).design() == NEW

    /** True when the Now Playing screen (full screen on a phone, the left panel in a car) is New. */
    @JvmStatic
    fun playerNew(c: Context): Boolean = Prefs.get(c).playerDesign() == NEW

    /** Lays the New design's colours and shapes over a context's theme. Does nothing for Classic. */
    @JvmStatic
    fun apply(c: Context) {
        if (isNew(c)) c.theme.applyStyle(R.style.NewDesign, true)
    }

    /** The colour of buttons and tabs: plain white or black in Classic, blue in New. */
    @JvmStatic
    fun accent(c: Context): Int {
        val v = TypedValue()
        if (c.theme.resolveAttribute(R.attr.appAccent, v, true)) {
            return if (v.resourceId != 0) c.getColor(v.resourceId) else v.data
        }
        return c.getColor(R.color.accent_text)
    }

    /** A drawable that differs between the designs, such as the rounded corners of a cover. */
    @JvmStatic
    fun drawableRes(c: Context, attr: Int, fallback: Int): Int {
        val v = TypedValue()
        if (c.theme.resolveAttribute(attr, v, true) && v.resourceId != 0) return v.resourceId
        return fallback
    }

    /** Changes whenever either choice changes, so an open screen notices and rebuilds. */
    @JvmStatic
    fun signature(c: Context): Int {
        val p = Prefs.get(c)
        return p.design() * 2 + p.playerDesign()
    }
}
