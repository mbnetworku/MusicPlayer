package com.musicplayer.lite

import android.app.Application
import android.widget.ListView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Choosing how the songs are ordered. */
@RunWith(RobolectricTestRunner::class)
class SortOrderTest {
    private val list = ArrayList<Track>()
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        Prefs.get(app).setSort(0, false)
        list.add(t(3, "Charlie", "Zed", "B-side", 100, 2))
        list.add(t(1, "Alpha", "Mia", "Z-album", 300, 1))
        list.add(t(2, "Bravo", "Abe", "A-album", 200, 1))
    }

    @Test
    fun everyOrder() {
        assertSame("title order is the library's own", list, SortOrder.apply(list, SortOrder.TITLE, false))
        assertEquals("CBA", titles(SortOrder.apply(list, SortOrder.TITLE, true)))
        assertEquals("BAC", titles(SortOrder.apply(list, SortOrder.ARTIST, false)))
        assertEquals("BCA", titles(SortOrder.apply(list, SortOrder.ALBUM, false)))
        assertEquals("CBA", titles(SortOrder.apply(list, SortOrder.RECENT, false)))
        assertEquals("ABC", titles(SortOrder.apply(list, SortOrder.LENGTH, false)))
        assertEquals("CBA", titles(SortOrder.apply(list, SortOrder.LENGTH, true)))
    }

    @Test
    fun theChoiceIsKeptAndBadValuesFallBack() {
        val p = Prefs.get(app)
        p.setSort(3, true)
        assertEquals(3, p.sortKey())
        assertTrue(p.sortReverse())
        p.setSort(42, false)
        assertEquals(0, p.sortKey())
    }

    @Test
    fun theSongsTabFollowsTheChoice() {
        Prefs.get(app).setSort(SortOrder.RECENT, false)
        val a = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible().get()
        TestMedia.awaitLibrary(Library.get(app))
        TestMedia.idle()
        val list = a.findViewById<ListView>(R.id.list)
        val first = list.adapter.getItem(TestMedia.songPos(list, 0)) as RowAdapter.Row
        val newest = Library.get(app).tracks().maxOf { it.id }
        assertEquals("newest file first", newest, first.track!!.id)
    }

    private companion object {
        fun t(id: Long, title: String, artist: String, album: String, ms: Int, no: Int): Track =
            Track(id, title, artist, album, 1, ms, no, "/m", "$title.mp3")

        fun titles(l: List<Track>): String = l.joinToString("") { it.title[0].toString() }
    }
}
