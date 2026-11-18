package com.musicplayer.lite

import android.content.Context
import android.util.Log
import java.util.concurrent.atomic.AtomicIntegerArray
import java.util.concurrent.atomic.AtomicLong

/**
 * A few counters for the unusual things the background work has to deal with: cover requests that
 * were skipped, a song that took too long to start, a scan or a download that was stopped. They
 * are shown in Settings under About, and each kind is also written to the system log the first time
 * it happens and then on every tenth, hundredth ... time. Nothing is recorded about the user's music.
 */
object Diag {
    const val ART_SKIPPED = 0
    const val PREPARE_TIMEOUT = 1
    const val SCAN_STOPPED = 2
    const val BASS_TOO_LONG = 3
    const val DOWNLOAD_STOPPED = 4
    const val ART_TOO_BIG = 5
    const val PLAY_FAILED = 6
    private const val KINDS = 7
    private const val TAG = "MusicPlayer"
    private val NAMES = arrayOf(
        "cover request skipped", "song took too long to start", "scan stopped after waiting too long",
        "song too long for the bass buzz", "download stopped", "cover picture too big", "song could not be played",
    )

    private val COUNTS = AtomicIntegerArray(KINDS)
    private val RELOAD_MS = AtomicLong(-1)
    private val RELOAD_SONGS = AtomicLong(0)
    @Volatile
    private var lastProblem = ""

    /** Counts one event of this kind. Safe from any thread. */
    @JvmStatic
    fun count(kind: Int) {
        val n = COUNTS.incrementAndGet(kind)
        if (isPowerOfTen(n)) Log.w(TAG, NAMES[kind] + " (" + n + " so far)")
    }

    @JvmStatic
    fun get(kind: Int): Int = COUNTS.get(kind)

    /** A song could not be played: counted, and its name and the reason kept for Settings. */
    @JvmStatic
    fun playFailed(description: String?) {
        lastProblem = description ?: ""
        count(PLAY_FAILED)
    }

    @JvmStatic
    fun lastPlayProblem(): String = lastProblem

    /** How long the last reload of the song list took, and how many songs it found. */
    @JvmStatic
    fun reloaded(millis: Long, songs: Int) {
        RELOAD_MS.set(millis)
        RELOAD_SONGS.set(songs.toLong())
    }

    @JvmStatic
    fun lastReloadMs(): Long = RELOAD_MS.get()

    /** For the tests. */
    @JvmStatic
    fun reset() {
        for (i in 0 until KINDS) COUNTS.set(i, 0)
        RELOAD_MS.set(-1)
        RELOAD_SONGS.set(0)
        lastProblem = ""
    }

    /** The lines shown in Settings, one per kind of event that happened. Empty when nothing did. */
    @JvmStatic
    fun summary(c: Context): String {
        val strings = intArrayOf(
            R.string.diag_art_skipped, R.string.diag_prepare_timeout, R.string.diag_scan_stopped,
            R.string.diag_bass_too_long, R.string.diag_download_stopped, R.string.diag_art_too_big,
            R.string.diag_play_failed,
        )
        val sb = StringBuilder()
        for (i in 0 until KINDS) {
            val n = COUNTS.get(i)
            if (n > 0) sb.append(c.getString(strings[i], n)).append('\n')
        }
        if (lastProblem.isNotEmpty()) sb.append(c.getString(R.string.diag_play_last, lastProblem)).append('\n')
        if (RELOAD_MS.get() >= 0) {
            sb.append(c.getString(R.string.diag_reload, RELOAD_MS.get(), RELOAD_SONGS.get())).append('\n')
        }
        return sb.toString().trim()
    }

    private fun isPowerOfTen(value: Int): Boolean {
        var n = value
        while (n >= 10 && n % 10 == 0) n /= 10
        return n == 1
    }
}
