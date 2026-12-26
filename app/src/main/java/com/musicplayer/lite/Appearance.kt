package com.musicplayer.lite

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.WindowInsetsController

/**
 * Light, dark or "follow the device", plus the optional liquid-glass style.
 *
 * Light and dark are plain resource qualifiers (values-notnight holds the light colours).
 * "Follow the device" leaves the system's night mode alone, so the app switches the moment
 * the device does. Light or Dark forces the qualifier for this app only.
 */
object Appearance {
    const val FOLLOW_DEVICE = 0
    const val LIGHT = 1
    const val DARK = 2

    /** What the glass look draws behind its panels. */
    const val BG_PLAIN = 0
    const val BG_COVER = 1
    const val BG_PICTURE = 2
    const val BG_WALLPAPER = 3

    /** Returns a context whose resources use the chosen light or dark mode and the chosen text size. */
    @JvmStatic
    fun wrap(base: Context): Context {
        val prefs = Prefs.get(base)
        val mode = prefs.themeMode()
        val config = Configuration(base.resources.configuration)
        val sized = TextSize.apply(config, TvSupport.isTv(base), prefs.textSize())
        if (mode == FOLLOW_DEVICE) return if (sized) base.createConfigurationContext(config) else base
        val night = if (mode == DARK) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        return base.createConfigurationContext(config)
    }

    @JvmStatic
    fun isNight(c: Context): Boolean {
        val night = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return night == Configuration.UI_MODE_NIGHT_YES
    }

    /** The New design is always glass; Classic has the switch in Settings. */
    @JvmStatic
    fun glass(c: Context): Boolean = Design.isNew(c) || Prefs.get(c).glass()

    @JvmStatic
    fun glassBackground(c: Context): Int = Prefs.get(c).glassBackground()

    /** Glass panels over a plain white or black page, where they need a visible fill of their own. */
    @JvmStatic
    fun glassPlain(c: Context): Boolean = glass(c) && glassBackground(c) == BG_PLAIN

    /** Changes whenever the chosen look changes, so an open screen can notice and rebuild itself. */
    @JvmStatic
    fun signature(c: Context): Int {
        val p = Prefs.get(c)
        val look = ((p.themeMode() * 8 + p.glassBackground()) * 2 + (if (p.glass()) 1 else 0)) * 4 + p.glassClarity()
        return (look * 4 + p.textSize()) * 4 + Design.signature(c)
    }

    /** Dark icons on light backgrounds and light icons on dark ones; clear bars for glass. */
    @JvmStatic
    @Suppress("DEPRECATION")
    fun styleSystemBars(a: Activity, transparentBars: Boolean) {
        val w = a.window
        if (transparentBars) {
            w.statusBarColor = Color.TRANSPARENT
            w.navigationBarColor = Color.TRANSPARENT
        }
        val lightBackground = !isNight(a)
        if (Build.VERSION.SDK_INT >= 30) {
            val controller = w.insetsController
            if (controller != null) {
                val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                controller.setSystemBarsAppearance(if (lightBackground) mask else 0, mask)
            }
        } else {
            val decor = w.decorView
            val bits = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val flags = decor.systemUiVisibility
            decor.systemUiVisibility = if (lightBackground) (flags or bits) else (flags and bits.inv())
        }
    }
}
