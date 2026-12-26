package com.musicplayer.lite

import android.content.Context
import android.content.SharedPreferences

/** Settings, equalizer state and the saved play queue. */
class Prefs private constructor(c: Context) {
    private val sp: SharedPreferences = c.getSharedPreferences("player", Context.MODE_PRIVATE)

    // ---- library view -------------------------------------------------------

    fun showAllAudio(): Boolean = sp.getBoolean("show_all", false)

    fun setShowAllAudio(v: Boolean) {
        sp.edit().putBoolean("show_all", v).apply()
    }

    fun lastTab(): Int = sp.getInt("tab", 0)

    fun setLastTab(tab: Int) {
        sp.edit().putInt("tab", tab).apply()
    }

    /** The folder that was open when the app was last left; null for the top of the folders. */
    fun lastFolder(): String? = sp.getString("folder", null)

    /** The album or artist that was open when the app was last left; null for none. */
    fun lastGroup(): String? = sp.getString("group", null)

    /** Keeps the place in the library for the next start. */
    fun setLastPlace(tab: Int, folder: String?, group: String?) {
        sp.edit().putInt("tab", tab).putString("folder", folder).putString("group", group).apply()
    }

    // ---- favourites ------------------------------------------------------------

    /** The favourite songs' paths, as written by [Favorites.encode]. */
    fun favorites(): String = sp.getString("favorites", "") ?: ""

    fun setFavorites(text: String) {
        sp.edit().putString("favorites", text).apply()
    }

    /** A short vibration on taps. */
    fun vibrate(): Boolean = sp.getBoolean("vibrate", true)

    fun setVibrate(on: Boolean) {
        sp.edit().putBoolean("vibrate", on).apply()
    }

    /** A soft pulse while music plays. */
    fun vibratePlaying(): Boolean = sp.getBoolean("vibrate_playing", false)

    fun setVibratePlaying(on: Boolean) {
        sp.edit().putBoolean("vibrate_playing", on).apply()
    }

    /** Swiping the big cover to the left or right goes to the next or previous song. */
    fun coverSwipe(): Boolean = sp.getBoolean("cover_swipe", true)

    fun setCoverSwipe(on: Boolean) {
        sp.edit().putBoolean("cover_swipe", on).apply()
    }

    /** How song lists are sorted: see [SortOrder]. */
    fun sortKey(): Int {
        val v = sp.getInt("sort_key", 0)
        return if (v < 0 || v >= SortOrder.COUNT) 0 else v
    }

    fun sortReverse(): Boolean = sp.getBoolean("sort_reverse", false)

    fun setSort(key: Int, reverse: Boolean) {
        sp.edit().putInt("sort_key", key).putBoolean("sort_reverse", reverse).apply()
    }

    // ---- how songs are opened -----------------------------------------------------

    /** The way that worked after another failed (PlaybackService.WAY_*), so it goes first next time too. */
    fun playWay(): Int {
        val v = sp.getInt("play_way", PlaybackService.WAY_URI)
        return if (v == PlaybackService.WAY_PATH || v == PlaybackService.WAY_STREAM) v else PlaybackService.WAY_URI
    }

    fun setPlayWay(way: Int) {
        sp.edit().putInt("play_way", way).apply()
    }

    // ---- all files access ---------------------------------------------------------

    /** The pop-up that offers "All files access" was shown once already. */
    fun askedAllFiles(): Boolean = sp.getBoolean("asked_all_files", false)

    fun setAskedAllFiles(asked: Boolean) {
        sp.edit().putBoolean("asked_all_files", asked).apply()
    }

    // ---- moving bars --------------------------------------------------------------

    /** How the moving bars look: one of the designs in [EqBarsView.STYLES]. Anything unknown means plain bars. */
    fun barStyle(): Int {
        val v = sp.getInt("bar_style", EqBarsView.STYLE_BARS)
        return if (v in EqBarsView.STYLES) v else EqBarsView.STYLE_BARS
    }

    /** Saves the design of the moving bars. */
    fun setBarStyle(style: Int) {
        sp.edit().putInt("bar_style", style).apply()
    }

    // ---- appearance ----------------------------------------------------------

    /** One of [Appearance.FOLLOW_DEVICE], [Appearance.LIGHT], [Appearance.DARK]. */
    fun themeMode(): Int = sp.getInt("theme_mode", Appearance.FOLLOW_DEVICE)

    fun setThemeMode(mode: Int) {
        sp.edit().putInt("theme_mode", mode).apply()
    }

    /** How big the text and buttons are: one of the choices in [TextSize]. */
    fun textSize(): Int = sp.getInt("text_size", TextSize.AUTOMATIC).coerceIn(TextSize.AUTOMATIC, TextSize.LARGEST)

    /** Remembers the chosen text size. */
    fun setTextSize(size: Int) {
        sp.edit().putInt("text_size", size).apply()
    }

    fun glass(): Boolean = sp.getBoolean("glass", true)

    /** How see-through the glass is: 0 clear, 1 soft, 2 frosted. */
    fun glassClarity(): Int {
        val v = sp.getInt("glass_clarity", 0)
        return if (v < 0 || v > 2) 0 else v
    }

    fun setGlassClarity(level: Int) {
        sp.edit().putInt("glass_clarity", level).apply()
    }

    /** [Design.CLASSIC] (the default) or [Design.NEW]: the look of the lists, bars and settings. */
    fun design(): Int = if (sp.getInt("design", Design.CLASSIC) == Design.NEW) Design.NEW else Design.CLASSIC

    fun setDesign(design: Int) {
        sp.edit().putInt("design", design).apply()
    }

    /** The look of the Now Playing screen, chosen on its own: [Design.CLASSIC] (the default) or [Design.NEW]. */
    fun playerDesign(): Int = if (sp.getInt("player_design", Design.CLASSIC) == Design.NEW) Design.NEW else Design.CLASSIC

    fun setPlayerDesign(design: Int) {
        sp.edit().putInt("player_design", design).apply()
    }

    /** What the glass look shows behind its panels: one of the Appearance.BG_* values; the ambient glow unless another is chosen. */
    fun glassBackground(): Int = sp.getInt("glass_bg", Appearance.BG_COVER)

    fun setGlassBackground(background: Int) {
        sp.edit().putInt("glass_bg", background).apply()
    }

    /** True when the saved wallpaper background is only a gradient of the wallpaper's colours. */
    fun wallpaperIsColors(): Boolean = sp.getBoolean("wallpaper_colors", false)

    fun setWallpaperIsColors(colors: Boolean) {
        sp.edit().putBoolean("wallpaper_colors", colors).apply()
    }

    /** Whether the equalizer screen controls the whole device's equalizer instead of this player's. */
    fun eqDevice(): Boolean = sp.getBoolean("eq_device", false)

    fun setEqDevice(on: Boolean) {
        sp.edit().putBoolean("eq_device", on).apply()
    }

    /** The look of one home-screen widget: Appearance.FOLLOW_DEVICE, LIGHT or DARK. */
    fun widgetStyle(widgetId: Int): Int = sp.getInt("widget_style_$widgetId", Appearance.FOLLOW_DEVICE)

    fun setWidgetStyle(widgetId: Int, style: Int) {
        sp.edit().putInt("widget_style_$widgetId", style).apply()
    }

    /** The last song title and artist the widgets showed, so they are not blank after a restart. */
    fun nowPlayingTitle(): String = sp.getString("np_title", "") ?: ""

    fun nowPlayingArtist(): String = sp.getString("np_artist", "") ?: ""

    fun setNowPlayingText(title: String?, artist: String?) {
        sp.edit().putString("np_title", title).putString("np_artist", artist).apply()
    }

    fun removeWidget(widgetId: Int) {
        sp.edit().remove("widget_style_$widgetId").apply()
    }

    fun setGlass(on: Boolean) {
        sp.edit().putBoolean("glass", on).apply()
    }

    // ---- updates --------------------------------------------------------------

    /** Look for a newer version once a day when the app opens. */
    fun autoUpdateCheck(): Boolean = sp.getBoolean("upd_auto", true)

    fun setAutoUpdateCheck(on: Boolean) {
        sp.edit().putBoolean("upd_auto", on).apply()
    }

    /** When a check last succeeded, in milliseconds since 1970 (0 = never). */
    fun lastUpdateCheck(): Long = sp.getLong("upd_checked", 0)

    /** When the last automatic check was tried, so a failing one is not repeated at every launch. */
    fun lastUpdateAttempt(): Long = sp.getLong("upd_attempt", 0)

    fun saveUpdateAttempt(time: Long) {
        sp.edit().putLong("upd_attempt", time).apply()
    }

    /** Remembers the newest release (the raw GitHub answer) so "update available" survives a restart. */
    fun saveUpdateCheck(time: Long, releaseJson: String?) {
        sp.edit().putLong("upd_checked", time).putLong("upd_attempt", time)
            .putString("upd_json", releaseJson).apply()
    }

    fun cachedReleaseJson(): String? = sp.getString("upd_json", null)

    /** The version whose banner the user closed. */
    fun dismissedUpdate(): String = sp.getString("upd_dismissed", "") ?: ""

    /** The version the automatic update pop-up was last shown for, so it appears once per version. */
    fun promptedUpdate(): String = sp.getString("upd_prompted", "") ?: ""

    fun setPromptedUpdate(version: String?) {
        sp.edit().putString("upd_prompted", version).apply()
    }

    fun dismissUpdate(version: String?) {
        sp.edit().putString("upd_dismissed", version).apply()
    }

    // ---- saved queue --------------------------------------------------------

    fun saveQueue(order: List<Track>, currentId: Long, shuffle: Boolean, repeat: Int) {
        val sb = StringBuilder(order.size * 8)
        for (i in order.indices) {
            if (i > 0) sb.append(',')
            sb.append(order[i].id)
        }
        sp.edit()
            .putString("q_ids", sb.toString())
            .putLong("q_cur", currentId)
            .putBoolean("q_shuffle", shuffle)
            .putInt("q_repeat", repeat)
            .apply()
    }

    fun saveProgress(currentId: Long, positionMs: Int) {
        sp.edit().putLong("q_cur", currentId).putInt("q_pos", positionMs).apply()
    }

    fun queueIds(): LongArray {
        val s = sp.getString("q_ids", "")
        if (s.isNullOrEmpty()) return LongArray(0)
        var n = 1
        for (ch in s) if (ch == ',') n++
        val out = LongArray(n)
        var k = 0
        var cur = 0L
        var any = false
        for (ch in s) {
            if (ch == ',') {
                if (any) out[k++] = cur
                cur = 0
                any = false
            } else if (ch in '0'..'9') {
                cur = cur * 10 + (ch - '0')
                any = true
            }
        }
        if (any) out[k++] = cur
        if (k == n) return out
        return out.copyOf(k)
    }

    fun queueCurrent(): Long = sp.getLong("q_cur", -1)

    fun queuePosition(): Int = sp.getInt("q_pos", 0)

    /** The file of the song the queue was at. Its id can change when a USB drive is read again; the path does not. */
    fun queuePath(): String? = sp.getString("q_path", null)

    /** Remembers the file of the song the queue is at. */
    fun setQueuePath(path: String?) {
        if (path != queuePath()) sp.edit().putString("q_path", path).apply()
    }

    /** True when an SD card or a USB drive was ever seen on this device: then it is worth waiting for one. */
    fun hadDrive(): Boolean = sp.getBoolean("had_drive", false)

    /** Remembers that this device uses drives. */
    fun setHadDrive() {
        if (!hadDrive()) sp.edit().putBoolean("had_drive", true).apply()
    }

    fun queueShuffle(): Boolean = sp.getBoolean("q_shuffle", false)

    fun queueRepeat(): Int = sp.getInt("q_repeat", PlayQueue.REPEAT_OFF)

    // ---- equalizer ----------------------------------------------------------

    fun eqEnabled(): Boolean = sp.getBoolean("eq_on", false)

    fun setEqEnabled(on: Boolean) {
        sp.edit().putBoolean("eq_on", on).apply()
    }

    /** Index into [EqPresets], or -1 for custom. */
    fun eqPreset(): Int = sp.getInt("eq_preset", 0)

    fun eqLevels(): IntArray? {
        val s = sp.getString("eq_levels", null)
        if (s.isNullOrEmpty()) return null
        // Like Java's String.split: empty parts at the end are dropped.
        val parts = s.split(",").dropLastWhile { it.isEmpty() }
        val out = IntArray(parts.size)
        try {
            for (i in parts.indices) out[i] = parts[i].trim().toInt()
        } catch (e: NumberFormatException) {
            return null
        }
        return out
    }

    fun setEq(preset: Int, levels: IntArray) {
        val sb = StringBuilder()
        for (i in levels.indices) {
            if (i > 0) sb.append(',')
            sb.append(levels[i])
        }
        sp.edit().putInt("eq_preset", preset).putString("eq_levels", sb.toString()).apply()
    }

    fun bass(): Int = sp.getInt("fx_bass", 0)

    fun virtualizer(): Int = sp.getInt("fx_virt", 0)

    fun loudness(): Int = sp.getInt("fx_loud", 0)

    fun setEffects(bass: Int, virtualizer: Int, loudness: Int) {
        sp.edit().putInt("fx_bass", bass).putInt("fx_virt", virtualizer).putInt("fx_loud", loudness).apply()
    }

    companion object {
        private var instance: Prefs? = null

        @JvmStatic
        @Synchronized
        fun get(c: Context): Prefs {
            var p = instance
            if (p == null) {
                // Activities ask during attachBaseContext, before getApplicationContext() is reliable.
                val app: Context? = c.applicationContext
                p = Prefs(app ?: c)
                instance = p
            }
            return p
        }
    }
}
