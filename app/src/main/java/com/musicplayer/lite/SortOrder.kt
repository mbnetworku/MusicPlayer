package com.musicplayer.lite

import java.text.Collator
import java.util.Collections

/** How the song lists are ordered. The choice is kept in [Prefs]. */
object SortOrder {
    const val TITLE = 0
    const val ARTIST = 1
    const val ALBUM = 2
    const val RECENT = 3
    const val LENGTH = 4
    const val COUNT = 5

    /** A sorted copy of `tracks`. Title order, not reversed, is the library's own order. */
    @JvmStatic
    fun apply(tracks: List<Track>, key: Int, reverse: Boolean): List<Track> {
        if (key == TITLE && !reverse) return tracks
        val coll = Collator.getInstance()
        coll.strength = Collator.PRIMARY
        val byTitle = Comparator<Track> { a, b ->
            var r = coll.compare(a.title, b.title)
            if (r == 0) r = coll.compare(a.artist, b.artist)
            if (r != 0) r else a.id.compareTo(b.id)
        }
        var c: Comparator<Track> = when (key) {
            ARTIST -> Comparator { a, b ->
                val r = coll.compare(a.artist, b.artist)
                if (r != 0) r else byTitle.compare(a, b)
            }
            ALBUM -> Comparator { a, b ->
                var r = coll.compare(a.album, b.album)
                if (r == 0) r = a.trackNo.compareTo(b.trackNo)
                if (r != 0) r else byTitle.compare(a, b)
            }
            // files added later get larger ids: newest first
            RECENT -> Comparator { a, b -> b.id.compareTo(a.id) }
            // longest first
            LENGTH -> Comparator { a, b ->
                val r = b.durationMs.compareTo(a.durationMs)
                if (r != 0) r else byTitle.compare(a, b)
            }
            else -> byTitle
        }
        if (reverse) c = Collections.reverseOrder(c)
        val out = ArrayList(tracks)
        Collections.sort(out, c)
        return out
    }
}
