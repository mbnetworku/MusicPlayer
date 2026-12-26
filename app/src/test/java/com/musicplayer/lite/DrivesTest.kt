package com.musicplayer.lite

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.ListView
import android.widget.TextView
import java.io.File
import java.nio.file.Files
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** USB drives that come late, go away, or that Android says nothing about: a car radio that slept. */
@RunWith(RobolectricTestRunner::class)
class DrivesTest {
    private lateinit var app: Application
    private lateinit var library: Library
    private lateinit var drive: File

    /** A device with the five test songs, and a folder on this computer that plays the USB drive. */
    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        drive = File(Files.createTempDirectory("drives").toFile(), "5C1E-90AF")
        File(drive, "Arabic").mkdirs()
        StorageScanner.drivesForTests = emptyList()
        Permissions.allFilesForTests = true
        library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
    }

    /** Takes the pretended drive away again. */
    @After
    fun tearDown() {
        StorageScanner.drivesForTests = null
        Permissions.allFilesForTests = null
        drive.parentFile!!.deleteRecursively()
    }

    /** Puts a song file on the drive. */
    private fun file(name: String): File = File(drive, "Arabic/$name").apply { writeText("not real music") }

    /** The same file as an entry of Android's music library. */
    private fun entry(id: Long, f: File): Array<Any> =
        arrayOf(id, f.nameWithoutExtension, "Singer", "Album", 40L, 200000, 1, "/storage/5C1E-90AF/Arabic/" + f.name)

    /** Lets the time go by until [done], half a second at a time. */
    private fun waitFor(what: String, done: () -> Boolean) {
        val limit = System.currentTimeMillis() + 10_000
        while (!done()) {
            assertTrue("never happened: $what", System.currentTimeMillis() < limit)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            Thread.sleep(15)
        }
    }

    /** What Android sends when a drive comes or goes. */
    private fun send(action: String) {
        app.sendBroadcast(Intent(action, Uri.parse("file:///storage/5C1E-90AF")))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aDriveThatComesBackWithoutAnyNewsIsFound() {
        TestMedia.EXTRA.add(entry(60L, file("a.mp3")))   // Android has it, and tells nobody
        StorageScanner.drivesForTests = listOf(drive)
        library.drives().look()
        waitFor("the song of the drive is listed") { library.byId(60L) != null }
        assertTrue(library.hasSongsOn(drive))
    }

    @Test
    fun aDriveThatComesHalfAMinuteLaterIsFoundToo() {
        library.drives().look()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        assertNull(library.byId(60L))
        TestMedia.EXTRA.add(entry(60L, file("a.mp3")))
        StorageScanner.drivesForTests = listOf(drive)
        waitFor("a later look finds it") { library.byId(60L) != null }
    }

    @Test
    fun theMessageThatADriveIsThereStartsALook() {
        TestMedia.EXTRA.add(entry(60L, file("a.mp3")))
        StorageScanner.drivesForTests = listOf(drive)
        send(Intent.ACTION_MEDIA_MOUNTED)
        waitFor("the song of the drive is listed") { library.byId(60L) != null }
    }

    @Test
    fun songsAndroidDoesNotListAreFoundByTheApp() {
        val a = file("One.mp3")
        file("Two.flac")
        file("notes.txt")
        StorageScanner.drivesForTests = listOf(drive)
        library.drives().look()
        waitFor("the app lists the files") { library.tracks().size == 7 }
        val one = library.tracks().first { it.title == "One" }
        assertTrue(one.isFile())
        assertEquals("the folder stands in for the album", "Arabic", one.album)
        assertEquals("file", one.uri().scheme)
        assertEquals("one drive, two songs", 1, library.drives().summary().lines().size)
        assertTrue(library.drives().summary().contains("5C1E-90AF"))
        assertFalse("Android may still take them up", library.knownPaths().contains(one.path()))

        // Later Android lists one of them after all: it is shown once, with Android's entry.
        TestMedia.EXTRA.add(entry(60L, a))
        library.refresh()
        waitFor("Android's entry is taken") { library.byId(60L) != null }
        assertEquals(7, library.tracks().size)
        assertEquals(1, library.tracks().count { it.title == "One" })
    }

    @Test
    fun aSavedQueueKnowsTheAppsOwnSongsAgain() {
        val id = Track.idOf("/storage/5C1E-90AF/Arabic/One.mp3")
        assertEquals("always the same", id, Track.idOf("/storage/5C1E-90AF/Arabic/One.mp3"))
        assertNotEquals(id, Track.idOf("/storage/5C1E-90AF/Arabic/Two.mp3"))
        val t = Track(id, "One", "", "", 0, 0, 0, "/storage/5C1E-90AF/Arabic", "One.mp3")
        assertTrue(t.isFile())
        Prefs.get(app).saveQueue(listOf(t), id, false, 0)
        assertEquals(id, Prefs.get(app).queueIds().single())
    }

    @Test
    fun theSameDriveIsKnownUnderEveryPath() {
        val root = File("/storage/5C1E-90AF")
        assertTrue(Drives.isOn("/storage/5C1E-90AF/Arabic", root))
        assertTrue(Drives.isOn("/mnt/media_rw/5c1e-90af", root))
        assertFalse(Drives.isOn("/storage/emulated/0/Music", root))
        assertFalse(Drives.isOn("/storage/1234-ABCD/5C1E-90AF", root))
    }

    @Test
    fun musicOnADriveThatIsTakenOutWaitsAtItsPlace() {
        val s = Robolectric.buildService(PlaybackService::class.java).create().get()
        val songs = listOf(library.byId(5L)!!, library.byId(1L)!!)   // number 5 is on the drive 1234-ABCD
        s.playQueue(songs, 0, false)
        TestMedia.idle()
        assertTrue(s.isPlaying())
        s.seekTo(42_000)
        TestMedia.idle()
        app.sendBroadcast(Intent(Intent.ACTION_MEDIA_EJECT, Uri.parse("file:///storage/1234-ABCD")))
        TestMedia.idle()
        assertFalse("it stops", s.isPlaying())
        assertEquals("at the same song", 5L, s.currentTrack()!!.id)
        assertTrue("and the same place: ${s.position()}", s.position() >= 42_000)
        s.play()
        TestMedia.idle()
        assertTrue("Play goes on when the drive is back", s.isPlaying())
        assertEquals(5L, s.currentTrack()!!.id)
        assertEquals(0, Diag.get(Diag.PLAY_FAILED))
    }

    @Test
    fun theLastSongComesBackWithALateDrive() {
        val song = entry(60L, file("a.mp3"))
        val other = entry(61L, file("b.mp3"))
        val saved = listOf(60L, 61L).map { Track(it, "x", "", "", 0, 0, 0, drive.path, "x") }
        Prefs.get(app).saveQueue(saved, 61L, false, 0)
        Prefs.get(app).saveProgress(61L, 33_000)
        val s = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.idle()
        assertNull("the drive is not there yet", s.currentTrack())
        TestMedia.EXTRA.add(song)
        TestMedia.EXTRA.add(other)
        library.refresh()
        waitFor("the song is back") { s.currentTrack()?.id == 61L }
        assertEquals(2, s.queue().size())
        assertEquals(33_000, s.position())
        assertFalse("and it waits for Play", s.isPlaying())
    }

    @Test
    fun aDriveWithNewIdsOpensTheFolderOfTheLastSong() {
        val a = entry(70L, file("a.mp3"))
        val b = entry(71L, file("b.mp3"))
        Prefs.get(app).saveQueue(listOf(Track(9L, "b", "", "", 0, 0, 0, "", "")), 9L, false, 0)
        Prefs.get(app).setQueuePath(b[7] as String)
        val s = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.idle()
        TestMedia.EXTRA.add(a)
        TestMedia.EXTRA.add(b)
        library.refresh()
        waitFor("the song is found by its path") { s.currentTrack()?.id == 71L }
        assertEquals("with the folder around it", 2, s.queue().size())
    }

    @Test
    fun theOpenFolderComesBackWithALateDrive() {
        val path = "/storage/5C1E-90AF/Arabic"
        val prefs = Prefs.get(app)
        prefs.setLastPlace(1, path, null)
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        assertEquals("the place is kept while the drive is away", path, prefs.lastFolder())
        TestMedia.EXTRA.add(entry(60L, file("a.mp3")))
        library.refresh()
        val list = c.get().findViewById<ListView>(R.id.list)
        waitFor("the folder is open again") {
            (0 until list.adapter.count).any { (list.adapter.getItem(it) as RowAdapter.Row).track?.id == 60L }
        }
        assertEquals("only this folder", 1, (0 until list.adapter.count).count { (list.adapter.getItem(it) as RowAdapter.Row).track != null })
        c.pause().stop().destroy()
    }

    @Test
    fun anEmptyListSaysThatItIsStillLooking() {
        TestMedia.HIDDEN = true
        Prefs.get(app).setHadDrive()
        library.refresh()
        waitFor("nothing is listed") { library.songs().isEmpty() }
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        val title = c.get().findViewById<TextView>(R.id.empty_title)
        assertEquals(View.VISIBLE, c.get().findViewById<View>(R.id.empty).visibility)
        assertEquals(app.getString(R.string.empty_looking_title), title.text.toString())
        waitFor("after a minute it says so") { title.text.toString() == app.getString(R.string.empty_none_title) }
        c.pause().stop().destroy()
    }
}
