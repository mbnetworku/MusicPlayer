package com.musicplayer.lite

import android.view.View
import android.widget.ListView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** Fixes from version 3.3.1. */
@RunWith(RobolectricTestRunner::class)
class ReloadFixesTest {

    @Test
    fun aSecondRowThatAppearsLaterIsKnownToThePlayer() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        val library = Library.get(app)
        library.ensureLoaded()
        TestMedia.awaitLibrary(library)
        val first = library.byId(1L)!!
        assertTrue(library.twinsOf(first).isEmpty())

        // The list of songs does not change (the second row is the same file), but the player must learn of it.
        TestMedia.EXTRA.add(SECOND_ROW)
        reload(library)
        assertEquals("the Songs list is the same", 5, library.tracks().size)
        val twins = library.twinsOf(library.byId(1L)!!)
        assertEquals(1, twins.size)
        assertEquals(50L, twins[0].id)
        assertNotNull("the second row is found by its id (a saved queue that plays it)", library.byId(50L))
    }

    @Test
    fun sameSongMeansSameTitleArtistAlbumAndLength() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        TestMedia.EXTRA.add(SECOND_ROW)
        val library = Library.get(app)
        library.ensureLoaded()
        TestMedia.awaitLibrary(library)
        assertTrue(Library.sameSong(library.byId(1L), library.byId(50L)))
        assertFalse(Library.sameSong(library.byId(1L), library.byId(2L)))
        assertFalse(Library.sameSong(library.byId(1L), null))
    }

    @Test
    fun aLookChangeKeepsTheOpenFolder() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        val a = c.get()
        TestMedia.awaitLibrary(Library.get(app))
        val list = a.findViewById<ListView>(R.id.list)
        a.findViewById<View>(R.id.tab_folders).performClick()
        var music = -1
        for (i in 0 until list.adapter.count) {
            if ("Internal storage › Music" == (list.adapter.getItem(i) as RowAdapter.Row).title) music = i
        }
        assertTrue(music > 0)
        list.performItemClick(null, music, 0)
        assertEquals("Internal storage › Music", (list.adapter.getItem(0) as RowAdapter.Row).path)

        a.restartSoft()
        val again = shadowOf(a).nextStartedActivity
        assertNotNull(again)
        val c2 = Robolectric.buildActivity(LibraryActivity::class.java, again).create().start().resume().visible()
        TestMedia.idle()
        val list2 = c2.get().findViewById<ListView>(R.id.list)
        assertEquals(
            "the same folder is open after the screen is drawn again",
            "Internal storage › Music", (list2.adapter.getItem(0) as RowAdapter.Row).path,
        )
        assertFalse("taken once", c2.get().intent.hasExtra(BoundActivity.EXTRA_RESTART_STATE))
        c2.pause().stop().destroy()
        c.pause().stop().destroy()
    }

    private companion object {
        /** Song 1 again, seen through another mount point of the same storage (a USB drive mounted again). */
        val SECOND_ROW: Array<Any> = arrayOf(
            50L, "Midnight Drive", "Neon Harbor", "Afterglow", 10L, 222000, 1,
            "/mnt/media_rw/emulated/0/Music/Afterglow/01 Midnight Drive.mp3",
        )

        fun reload(library: Library) {
            val before = Library.RELOADS.get()
            library.refresh()
            val deadline = System.currentTimeMillis() + 10_000
            while (Library.RELOADS.get() == before && System.currentTimeMillis() < deadline) {
                ShadowLooper.idleMainLooper()
                Thread.sleep(20)
            }
            ShadowLooper.idleMainLooper()
        }
    }
}
