package com.musicplayer.lite

import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.ListView
import android.widget.TextView
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowInstrumentation

/** The song list beside the player always shows the playing song, with the same number as the player. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land")
class FollowPlayingTest {
    private lateinit var app: Application
    private lateinit var library: Library
    private lateinit var service: PlaybackService

    /** Forty songs in the folder "Long" and three in the folder "Next", with a player that is ready. */
    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        for (i in 1..40) add(100L + i, "Long", "Song %02d".format(i))
        for (i in 1..3) add(200L + i, "Next", "Tune %02d".format(i))
        FakePlayback.register()
        library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
    }

    /** Adds one song to the fake library. */
    private fun add(id: Long, folder: String, title: String) {
        TestMedia.EXTRA.add(arrayOf(id, title, "Someone", folder, id, 200000, 1, "/storage/emulated/0/Music/$folder/$title.mp3"))
    }

    /** The folder with this name in the fake library. */
    private fun folder(name: String) = FolderTree.find(library.folderRoot(), "/storage/emulated/0/Music/$name")!!

    /** Opens the library in the folder with this name. */
    private fun open(name: String): LibraryActivity {
        Prefs.get(app).setLastTab(1)
        Prefs.get(app).setLastPlace(1, folder(name).path, null)
        val a = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible().get()
        TestMedia.idle()
        return a
    }

    /** The song list of the screen. */
    private fun list(a: LibraryActivity): ListView = a.findViewById(R.id.list)

    /** True when the row of the playing song can be seen. */
    private fun seesPlaying(a: LibraryActivity): Boolean {
        val at = (list(a).adapter as RowAdapter).currentRow()
        return at >= 0 && PlayingRow.isOnScreen(list(a), at)
    }

    /** Waits until the list has glided to its new place. */
    private fun settle() {
        TestMedia.idle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
        TestMedia.idle()
    }

    /** The line under the song title in the player. */
    private fun playerLine(a: LibraryActivity): String = a.findViewById<TextView>(R.id.np_artist).text.toString()

    @Test
    fun theListGoesAlongWithEveryNewSong() {
        service.playQueue(folder("Long").tracks, 0, false)
        val a = open("Long")
        assertTrue(seesPlaying(a))
        repeat(39) {
            service.next(true)
            settle()
            assertTrue("song ${it + 2} is on the screen", seesPlaying(a))
            assertTrue(playerLine(a), playerLine(a).startsWith("${it + 2} / 40 "))
        }
    }

    @Test
    fun withShuffleThePlayerShowsTheNumberOfTheList() {
        service.playQueue(folder("Long").tracks, 24, true)
        val a = open("Long")
        assertTrue("opens at the playing song", seesPlaying(a))
        assertTrue(playerLine(a), playerLine(a).startsWith("25 / 40 "))
        repeat(5) {
            service.next(true)
            settle()
            val number = service.currentTrack()!!.title.takeLast(2).toInt()
            assertTrue(playerLine(a), playerLine(a).startsWith("$number / 40 "))
            assertTrue("song $number is on the screen", seesPlaying(a))
        }
    }

    @Test
    fun theListWaitsWhileTheUserIsLookingThroughIt() {
        service.playQueue(folder("Long").tracks, 0, false)
        val a = open("Long")
        val list = list(a)
        browse(a)
        list.setSelection(30)
        TestMedia.idle()
        val before = list.firstVisiblePosition
        service.next(true)
        TestMedia.idle()
        assertEquals("the list stays where the user is looking", before, list.firstVisiblePosition)
        assertFalse(seesPlaying(a))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LibraryActivity.BROWSE_PAUSE_MS + 200))
        settle()
        assertTrue("then it goes to the playing song", seesPlaying(a))
    }

    @Test
    fun theListGoesOnIntoTheNextFolder() {
        val both = folder("Long").tracks + folder("Next").tracks
        service.playQueue(both, 39, false)
        val a = open("Long")
        service.next(true)
        TestMedia.idle()
        assertTrue("the folder Next is open", playerLine(a).startsWith("1 / 3 "))
        assertTrue(seesPlaying(a))
    }

    @Test
    fun openingATabLandsOnThePlayingSongAndItsFolderIsMarked() {
        service.playQueue(folder("Long").tracks, 35, false)
        val a = open("Next")
        assertFalse("another folder is not left by itself", seesPlaying(a))
        a.findViewById<View>(R.id.tab_songs).performClick()
        TestMedia.idle()
        assertTrue("the Songs tab opens at the playing song", seesPlaying(a))
        val adapter = list(a).adapter as RowAdapter
        assertEquals("Song 36", adapter.getItem(adapter.currentRow()).title)

        a.findViewById<View>(R.id.tab_albums).performClick()
        TestMedia.idle()
        assertEquals("the album of the playing song is marked", "Long", adapter.getItem(adapter.currentRow()).title)
    }

    /** Goes down one row with a remote. (Robolectric does not report scrolling with a finger; that was tried on a TV.) */
    private fun browse(a: LibraryActivity) {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false)
        list(a).requestFocus()
        a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN))
        a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN))
        TestMedia.idle()
    }
}
