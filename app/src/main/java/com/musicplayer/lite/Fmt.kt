package com.musicplayer.lite

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** Small text-formatting helpers. */
object Fmt {
    /** 3:41 or 1:02:09. */
    @JvmStatic
    fun time(ms: Long): String {
        val s = maxOf(0L, ms) / 1000L
        val h = s / 3600L
        val m = (s % 3600L) / 60L
        val sec = s % 60L
        val sb = StringBuilder(8)
        if (h > 0) {
            sb.append(h).append(':')
            if (m < 10) sb.append('0')
        }
        sb.append(m).append(':')
        if (sec < 10) sb.append('0')
        return sb.append(sec).toString()
    }

    /** "+3 dB", "-1.5 dB", "0 dB". Input in millibels. */
    @JvmStatic
    fun db(millibels: Int): String {
        val d = millibels / 100f
        val whole = Math.round(d)
        if (abs(d - whole) < 0.05f) return (if (whole > 0) "+" else "") + whole + " dB"
        return String.format(Locale.US, "%+.1f dB", d)
    }

    /** "60 Hz", "3.6 kHz", "14 kHz". Input in milliHertz, as the platform reports it. */
    @JvmStatic
    fun freq(milliHz: Int): String {
        val hz = milliHz / 1000f
        if (hz < 1000f) return Math.round(hz).toString() + " Hz"
        val k = hz / 1000f
        if (k >= 10f || abs(k - Math.round(k)) < 0.05f) return Math.round(k).toString() + " kHz"
        return String.format(Locale.US, "%.1f kHz", k)
    }

    /** Alphabet-bar section for a title: first letter upper-cased, '#' for digits and symbols. */
    @JvmStatic
    fun section(title: String?): String {
        if (title.isNullOrEmpty()) return "#"
        // "Éclair" belongs under E: use the first letter without its accent.
        val first = title.substring(0, Character.charCount(title.codePointAt(0)))
        val cp = Normalizer.normalize(first, Normalizer.Form.NFD).codePointAt(0)
        if (!Character.isLetter(cp)) return "#"
        return String(Character.toChars(Character.toUpperCase(cp)))
    }

    /** Case-insensitive contains. `needle` may be in any case. */
    @JvmStatic
    fun containsIgnoreCase(hay: String?, needle: String): Boolean {
        if (hay == null) return false
        val n = needle.length
        val max = hay.length - n
        for (i in 0..max) {
            if (hay.regionMatches(i, needle, 0, n, ignoreCase = true)) return true
        }
        return false
    }

    /** "850 KB", "2.1 MB". */
    @JvmStatic
    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024L * 1024L) return Math.round(bytes / 1024f).toString() + " KB"
        return String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }

    @JvmStatic
    fun clamp(v: Int, lo: Int, hi: Int): Int = if (v < lo) lo else if (v > hi) hi else v
}
