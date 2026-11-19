package com.musicplayer.lite

import java.util.function.Function
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The list of hearted songs: order, saving, and what happens to songs that are not there. */
class FavoritesTest {

    /** Keeps the saved text in memory, like the app keeps it in its preferences. */
    private class MemoryStore : Favorites.Store {
        var text = ""
        var saves = 0

        override fun load(): String = text

        override fun save(t: String) {
            text = t
            saves++
        }
    }

    private class CountingListener : Favorites.Listener {
        var calls = 0

        override fun onFavoritesChanged() {
            calls++
        }
    }

    @Test
    fun startsEmpty() {
        val f = Favorites(MemoryStore())
        assertEquals(0, f.size())
        assertFalse(f.contains(song(1, "A")))
        assertTrue(f.tracks(library(song(1, "A"))).isEmpty())
    }

    @Test
    fun toggleAddsAndThenRemoves() {
        val f = Favorites(MemoryStore())
        val a = song(1, "A")
        assertTrue("now a favorite", f.toggle(a))
        assertTrue(f.contains(a))
        assertFalse("no longer a favorite", f.toggle(a))
        assertFalse(f.contains(a))
        assertEquals(0, f.size())
    }

    @Test
    fun aSongIsKnownByItsPathNotByItsId() {
        val f = Favorites(MemoryStore())
        f.toggle(song(1, "A"))
        // The library was scanned again and the same file got another id: it is still a favorite.
        assertTrue(f.contains(song(99, "A")))
        // Another file with the same title is not.
        val other = Track(1, "A", "Artist", "Album", 1L, 1000, 1, "/storage/1234-ABCD/Songs", "A.mp3")
        assertFalse(f.contains(other))
    }

    @Test
    fun newestFirst() {
        val f = Favorites(MemoryStore())
        val a = song(1, "A")
        val b = song(2, "B")
        val c = song(3, "C")
        f.toggle(a)
        f.toggle(b)
        f.toggle(c)
        assertEquals(listOf("C", "B", "A"), titles(f.tracks(library(a, b, c))))
    }

    @Test
    fun severalSongsGoToTheTopTogetherAndKeepTheirOrder() {
        val f = Favorites(MemoryStore())
        val a = song(1, "A")
        val x = song(2, "X")
        val y = song(3, "Y")
        val z = song(4, "Z")
        f.add(listOf(a))
        assertEquals(3, f.add(listOf(x, y, z)))
        assertEquals(listOf("X", "Y", "Z", "A"), titles(f.tracks(library(a, x, y, z))))
    }

    @Test
    fun aSongThatIsAlreadyAFavoriteKeepsItsPlaceAndIsNotCountedAsNew() {
        val f = Favorites(MemoryStore())
        val a = song(1, "A")
        val b = song(2, "B")
        val c = song(3, "C")
        f.add(listOf(a))
        f.add(listOf(b))
        assertEquals("only C is new", 1, f.add(listOf(a, c)))
        assertEquals(listOf("C", "B", "A"), titles(f.tracks(library(a, b, c))))
        assertEquals("nothing new at all", 0, f.add(listOf(a, b)))
    }

    @Test
    fun removeTakesSongsOffAndCountsThem() {
        val f = Favorites(MemoryStore())
        val a = song(1, "A")
        val b = song(2, "B")
        val c = song(3, "C")
        f.add(listOf(a, b, c))
        assertEquals("C was never a favorite twice, A and B go", 2, f.remove(listOf(a, b, song(9, "Q"))))
        assertEquals(listOf("C"), titles(f.tracks(library(a, b, c))))
        assertEquals(1, f.size())
    }

    @Test
    fun containsAllNeedsEverySongAndAtLeastOne() {
        val f = Favorites(MemoryStore())
        val a = song(1, "A")
        val b = song(2, "B")
        f.toggle(a)
        assertTrue(f.containsAll(listOf(a)))
        assertFalse(f.containsAll(listOf(a, b)))
        assertFalse("an empty list is not 'all favorites'", f.containsAll(emptyList()))
        f.toggle(b)
        assertTrue(f.containsAll(listOf(a, b)))
    }

    @Test
    fun everyChangeIsSavedAndASecondOpeningSeesIt() {
        val store = MemoryStore()
        val a = song(1, "A")
        val b = song(2, "B")
        val first = Favorites(store)
        first.toggle(a)
        first.toggle(b)
        assertEquals(2, store.saves)

        val second = Favorites(store) // the app was closed and opened again
        assertEquals(listOf("B", "A"), titles(second.tracks(library(a, b))))
        assertTrue(second.contains(a))
    }

    @Test
    fun nothingIsSavedWhenNothingChanged() {
        val store = MemoryStore()
        val f = Favorites(store)
        val a = song(1, "A")
        f.toggle(a)
        val saved = store.saves
        f.add(listOf(a))
        f.remove(listOf(song(7, "Q")))
        assertEquals(saved, store.saves)
    }

    @Test
    fun listenersHearAboutRealChangesOnly() {
        val f = Favorites(MemoryStore())
        val l = CountingListener()
        f.addListener(l)
        val a = song(1, "A")
        f.toggle(a)
        assertEquals(1, l.calls)
        f.add(listOf(a))
        f.remove(listOf(song(7, "Q")))
        assertEquals("no change, no call", 1, l.calls)
        f.toggle(a)
        assertEquals(2, l.calls)
        f.removeListener(l)
        f.toggle(a)
        assertEquals("a listener that left hears nothing", 2, l.calls)
    }

    @Test
    fun aSongWhoseFileIsGoneIsHiddenButComesBackWithTheFile() {
        val f = Favorites(MemoryStore())
        val a = song(1, "A")
        val b = song(2, "B")
        f.add(listOf(a, b))
        assertEquals("B's file is missing for now", listOf("A"), titles(f.tracks(library(a))))
        assertEquals("but it is still remembered", 2, f.size())
        assertEquals(listOf("A", "B"), titles(f.tracks(library(a, b))))
    }

    // ---- the saved text -------------------------------------------------------------------------

    @Test
    fun textRoundTripsThroughOddPaths() {
        val keys = listOf(
            "/storage/emulated/0/Music/Plain.mp3",
            "/storage/emulated/0/Music/back\\slash.mp3",
            "/storage/emulated/0/Music/line\nbreak.mp3",
            "/storage/emulated/0/Music/ends with backslash\\",
            "/storage/emulated/0/Music/Été — 音楽.mp3",
            "/storage/emulated/0/Music/\\n looks like a break but is not",
        )
        assertEquals(keys, Favorites.decode(Favorites.encode(keys)))
    }

    @Test
    fun encodedTextHasOnePathPerLine() {
        val text = Favorites.encode(listOf("/a.mp3", "/b\nc.mp3"))
        assertEquals(2, text.split("\n").size)
    }

    @Test
    fun badOrEmptyTextGivesAnEmptyList() {
        assertTrue(Favorites.decode(null).isEmpty())
        assertTrue(Favorites.decode("").isEmpty())
        assertTrue(Favorites.decode("\n\n").isEmpty())
        assertEquals(listOf("/a.mp3"), Favorites.decode("\n/a.mp3\n\n"))
    }

    @Test
    fun aRepeatedPathInTheSavedTextCountsOnce() {
        val store = MemoryStore()
        store.text = "/a.mp3\n/b.mp3\n/a.mp3"
        val f = Favorites(store)
        assertEquals(2, f.size())
    }

    private companion object {
        fun song(id: Long, name: String): Track =
            Track(id, name, "Artist", "Album", 1L, 1000, 1, "/storage/emulated/0/Music", "$name.mp3")

        fun titles(tracks: List<Track>): List<String> = tracks.map { it.title }

        fun library(vararg tracks: Track): Function<String, Track?> {
            val map = HashMap<String, Track>()
            for (t in tracks) map[t.path()] = t
            return Function { map[it] }
        }
    }
}
