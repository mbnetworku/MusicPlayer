package com.musicplayer.lite

import android.annotation.SuppressLint
import android.content.Context
import java.util.function.Function

/**
 * The songs the user marked with a heart, newest first.
 *
 * A song is remembered by its file path, not by its MediaStore id: ids can change when the
 * library is scanned again (a new SD card, a cleared media database), the path does not. If the
 * file is gone the heart is simply not shown, and it comes back if the file does. Songs the user
 * deletes through the app are forgotten right away.
 *
 * Used from the main thread only.
 */
class Favorites(private val store: Store) {

    /** Where the list is kept between runs. */
    interface Store {
        fun load(): String?

        fun save(text: String)
    }

    fun interface Listener {
        fun onFavoritesChanged()
    }

    private val order = ArrayList<String>()
    private val members = HashSet<String>()
    private val listeners = ArrayList<Listener>()

    init {
        for (key in decode(store.load())) {
            if (members.add(key)) order.add(key)
        }
    }

    // ---- reading ------------------------------------------------------------------------------

    fun contains(t: Track?): Boolean = t != null && members.contains(keyOf(t))

    /** True when every one of the songs is a favorite (and there is at least one). */
    fun containsAll(tracks: Collection<Track>): Boolean {
        if (tracks.isEmpty()) return false
        for (t in tracks) {
            if (!contains(t)) return false
        }
        return true
    }

    /** How many songs are remembered, including any whose file is not on the device right now. */
    fun size(): Int = order.size

    /** The favorites that exist in the library, newest first. */
    fun tracks(library: Library): List<Track> = tracks(Function { library.byPath(it) })

    /** The favorites that `byPath` can find (it gives null for a file that is not there), newest first. */
    fun tracks(byPath: Function<String, Track?>): List<Track> {
        val out = ArrayList<Track>(order.size)
        for (key in order) {
            val t = byPath.apply(key)
            if (t != null) out.add(t)
        }
        return out
    }

    // ---- changing -----------------------------------------------------------------------------

    /** Adds the song if it is not a favorite, removes it if it is. Returns true if it is one now. */
    fun toggle(t: Track): Boolean {
        if (contains(t)) {
            remove(listOf(t))
            return false
        }
        add(listOf(t))
        return true
    }

    /**
     * Puts the songs at the top of the list, in the order given (an album stays in album order).
     * Songs that are already favorites keep their place. Returns how many were new.
     */
    fun add(tracks: Collection<Track>): Int {
        val fresh = ArrayList<String>()
        for (t in tracks) {
            val key = keyOf(t)
            if (members.add(key)) fresh.add(key)
        }
        if (fresh.isEmpty()) return 0
        order.addAll(0, fresh)
        changed()
        return fresh.size
    }

    /** Takes the songs off the list. Returns how many were on it. */
    fun remove(tracks: Collection<Track>): Int {
        var gone = 0
        for (t in tracks) {
            val key = keyOf(t)
            if (members.remove(key)) {
                order.remove(key)
                gone++
            }
        }
        if (gone > 0) changed()
        return gone
    }

    fun addListener(l: Listener) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    private fun changed() {
        store.save(encode(order))
        for (l in ArrayList(listeners)) l.onFavoritesChanged()
    }

    companion object {
        // Holds the application context only (through Prefs), so it cannot leak an Activity.
        @SuppressLint("StaticFieldLeak")
        private var instance: Favorites? = null

        @JvmStatic
        @Synchronized
        fun get(c: Context): Favorites {
            var f = instance
            if (f == null) {
                val prefs = Prefs.get(c)
                f = Favorites(object : Store {
                    override fun load(): String? = prefs.favorites()

                    override fun save(text: String) {
                        prefs.setFavorites(text)
                    }
                })
                instance = f
            }
            return f
        }

        /** What identifies a song in the list. */
        @JvmStatic
        fun keyOf(t: Track): String = t.path()

        // ---- saving -------------------------------------------------------------------------------

        /** One path per line. A backslash or a line break inside a path is written as \\ or \n. */
        @JvmStatic
        fun encode(keys: List<String>): String {
            val sb = StringBuilder()
            for (key in keys) {
                if (sb.isNotEmpty()) sb.append('\n')
                for (ch in key) {
                    when (ch) {
                        '\\' -> sb.append("\\\\")
                        '\n' -> sb.append("\\n")
                        '\r' -> {}
                        else -> sb.append(ch)
                    }
                }
            }
            return sb.toString()
        }

        @JvmStatic
        fun decode(text: String?): List<String> {
            val out = ArrayList<String>()
            if (text.isNullOrEmpty()) return out
            val line = StringBuilder()
            var i = 0
            while (i <= text.length) {
                val ch = if (i < text.length) text[i] else '\n'
                if (ch == '\n') {
                    if (line.isNotEmpty()) out.add(line.toString())
                    line.setLength(0)
                } else if (ch == '\\' && i + 1 < text.length) {
                    val next = text[++i]
                    line.append(if (next == 'n') '\n' else next)
                } else {
                    line.append(ch)
                }
                i++
            }
            return out
        }
    }
}
