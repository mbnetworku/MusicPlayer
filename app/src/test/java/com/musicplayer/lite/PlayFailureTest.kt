package com.musicplayer.lite

import android.app.Application
import android.media.MediaPlayer
import android.os.Vibrator
import android.provider.Settings
import android.view.View
import android.widget.TextView
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.function.IntSupplier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowToast
import org.robolectric.shadows.util.DataSource

/** Songs that do not start: the second way in, the reason that is shown, and no bass reading where nothing can buzz. */
@RunWith(RobolectricTestRunner::class)
class PlayFailureTest {
    private lateinit var app: Application
    private lateinit var prefs: Prefs
    private lateinit var library: Library

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        Diag.reset()
        prefs = Prefs.get(app)
        library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
    }

    @After
    fun tearDown() {
        Permissions.allFilesForTests = null
        Diag.reset()
    }

    private fun service(): PlaybackService {
        val s = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, s)
        return s
    }

    /** Opening this song by its content address fails; by its file path it works. */
    private fun breakTheContentAddress(t: Track) {
        ShadowMediaPlayer.addException(DataSource.toDataSource(app, t.uri()), IOException("no access"))
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(t.path()),
            ShadowMediaPlayer.MediaInfo(t.durationMs, 0))
    }

    @Test
    fun aSongThatCannotBeOpenedByItsAddressPlaysByItsFilePath() {
        val t = library.tracks()[0]
        breakTheContentAddress(t)
        val s = service()
        s.playQueue(arrayListOf(t), 0, false)
        TestMedia.idle()
        assertTrue("it plays", s.isPlaying())
        assertSame("the same song, not the next one", t, s.currentTrack())
        assertEquals("nothing counts as a failure", 0, Diag.get(Diag.PLAY_FAILED))
        assertNotNull(player(s))
    }

    @Test
    fun theWayThatWorkedGoesFirstFromThenOn() {
        val first = library.tracks()[0]
        breakTheContentAddress(first)
        val s = service()
        s.playQueue(arrayListOf(first), 0, false)
        TestMedia.idle()
        val way = PlaybackService::class.java.getDeclaredField("preferredWay")
        way.isAccessible = true
        assertEquals("the file path worked after the address failed, so it is preferred now",
            PlaybackService.WAY_PATH, way.getInt(s))

        // The next song is registered both ways; it is opened by the way that worked, with no failure on the way.
        val second = library.tracks()[1]
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(second.path()),
            ShadowMediaPlayer.MediaInfo(second.durationMs, 0))
        s.playQueue(arrayListOf(second), 0, false)
        TestMedia.idle()
        assertTrue(s.isPlaying())
        assertEquals(0, Diag.get(Diag.PLAY_FAILED))
    }

    @Test
    fun whenEveryWayFailsTheMessageSaysWhy() {
        failEverything()
        val s = service()
        s.playQueue(ArrayList(library.tracks()), 0, false)
        TestMedia.idle()
        assertFalse("it gave up", s.isPlaying())
        assertTrue(Diag.get(Diag.PLAY_FAILED) >= 1)
        val message = ShadowToast.getTextOfLatestToast()
        assertNotNull(message)
        assertTrue(message, message.contains("Can't play this file"))
        assertTrue("it says why: $message", message.contains("could not be opened"))
        assertTrue(Diag.lastPlayProblem().contains("could not be opened"))
    }

    @Test
    fun anErrorFromThePlayerIsExplained() {
        val s = service()
        s.playQueue(ArrayList(library.tracks()), 0, false)
        TestMedia.idle()
        assertTrue(s.isPlaying())
        shadowOf(player(s)).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, MediaPlayer.MEDIA_ERROR_IO)
        TestMedia.idle()
        assertTrue(Diag.lastPlayProblem(), Diag.lastPlayProblem().contains("could not be read"))
    }

    @Test
    fun anUnsupportedFormatIsExplained() {
        val s = service()
        s.playQueue(ArrayList(library.tracks()), 0, false)
        TestMedia.idle()
        shadowOf(player(s)).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, MediaPlayer.MEDIA_ERROR_UNSUPPORTED)
        TestMedia.idle()
        assertTrue(Diag.lastPlayProblem(), Diag.lastPlayProblem().contains("not supported"))
    }

    @Test
    fun settingsShowsTheLastSongThatDidNotPlay() {
        Diag.playFailed("Some song: the file could not be read")
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        val t = a.findViewById<TextView>(R.id.diag_text)
        assertEquals(View.VISIBLE, t.visibility)
        assertTrue(t.text.toString(), t.text.toString().contains("Some song: the file could not be read"))
        assertTrue(t.text.toString().contains("1 songs could not be played"))
    }

    @Test
    fun aDeviceWithoutAVibratorNeverReadsTheSongFiles() {
        prefs.setVibratePlaying(true)
        val v = app.getSystemService(Vibrator::class.java)
        shadowOf(v).setHasVibrator(false)
        val buzz = BeatBuzz(app, IntSupplier { 0 })
        buzz.setTrack(library.tracks()[0])
        val worker = BeatBuzz::class.java.getDeclaredField("worker")
        worker.isAccessible = true
        assertNull("no background reader was even started", worker.get(buzz))
        buzz.stop()

        shadowOf(v).setHasVibrator(true)
        val withVibrator = BeatBuzz(app, IntSupplier { 0 })
        withVibrator.setTrack(library.tracks()[1])
        assertNotNull("a phone that can buzz does read the song", worker.get(withVibrator))
        withVibrator.stop()
        prefs.setVibratePlaying(false)
    }

    // ---- the third way: the app reads the file itself ------------------------------------------------------

    @Test
    fun everyWayIsTriedOnceBeforeASongIsGivenUp() {
        failEverything()
        val s = service()
        val one = arrayListOf(library.tracks()[0])
        s.playQueue(one, 0, false)
        TestMedia.idle()
        assertTrue("address, file path and the app's own reading were all tried: " + Diag.lastPlayProblem(),
            Diag.lastPlayProblem().contains("3 ways tried"))
        assertEquals("the failure is counted once, not once for each way", 1, Diag.get(Diag.PLAY_FAILED))
        assertFalse(s.isPlaying())
        // A later try of the same song starts again with the first way.
        s.playQueue(one, 0, false)
        TestMedia.idle()
        assertEquals(2, Diag.get(Diag.PLAY_FAILED))
        assertTrue(Diag.lastPlayProblem(), Diag.lastPlayProblem().contains("3 ways tried"))
    }

    @Test
    fun theWayThatWorkedIsKeptForNextTime() {
        val t = library.tracks()[0]
        breakTheContentAddress(t)
        val s = service()
        s.playQueue(arrayListOf(t), 0, false)
        TestMedia.idle()
        assertEquals("saved on the device", PlaybackService.WAY_PATH, prefs.playWay())
        val later = service()
        val f = PlaybackService::class.java.getDeclaredField("preferredWay")
        f.isAccessible = true
        assertEquals("a new player starts with it", PlaybackService.WAY_PATH, f.getInt(later))
    }

    @Test
    fun aBadSavedWayFallsBackToTheAddress() {
        Prefs.get(app).setPlayWay(77)
        assertEquals(PlaybackService.WAY_URI, Prefs.get(app).playWay())
    }

    @Test
    fun theFileReaderGivesTheBytesOfAFile() {
        val f = File.createTempFile("song", ".bin")
        val data = ByteArray(5000) { (it * 7).toByte() }
        Files.write(f.toPath(), data)
        FileDataSource.of(f.absolutePath).use { src ->
            assertEquals(5000L, src.getSize())
            val buf = ByteArray(100)
            assertEquals(100, src.readAt(1000, buf, 0, 100))
            for (i in 0 until 100) assertEquals(data[1000 + i], buf[i])
            assertEquals("a read at the end gives what is left", 50, src.readAt(4950, buf, 0, 100))
            assertEquals("past the end: nothing", -1, src.readAt(5000, buf, 0, 100))
            assertEquals(-1, src.readAt(6000, buf, 0, 100))
            assertEquals(0, src.readAt(10, buf, 0, 0))
        }
        assertTrue(f.delete())
    }

    @Test
    fun aMissingFileGivesAnError() {
        try {
            FileDataSource.of("/no/such/file.mp3")
            fail("it should not open")
        } catch (expected: IOException) {
            // good
        }
    }

    // ---- All files access ------------------------------------------------------------------------------------

    private fun failEverything() {
        for (t in library.tracks()) {
            ShadowMediaPlayer.addException(DataSource.toDataSource(app, t.uri()), IOException("no access"))
            ShadowMediaPlayer.addException(DataSource.toDataSource(t.path()), IOException("no access"))
        }
    }

    @Test
    fun whenNoWayWorksTheServiceAsksForAllFilesAccessOnce() {
        failEverything()
        val s = service()
        s.playQueue(ArrayList(library.tracks()), 0, false)
        TestMedia.idle()
        assertTrue("the radio is offered the permission", s.takeAllFilesHint())
        assertFalse("only once", s.takeAllFilesHint())
    }

    @Test
    fun noOfferWhenTheAccessIsAlreadyAllowed() {
        Permissions.allFilesForTests = true
        failEverything()
        val s = service()
        s.playQueue(ArrayList(library.tracks()), 0, false)
        TestMedia.idle()
        assertFalse(s.takeAllFilesHint())
        Permissions.allFilesForTests = null
    }

    @Test
    fun noOfferWhenItWasAskedBefore() {
        prefs.setAskedAllFiles(true)
        failEverything()
        val s = service()
        s.playQueue(ArrayList(library.tracks()), 0, false)
        TestMedia.idle()
        assertFalse(s.takeAllFilesHint())
    }

    @Test
    fun theLibraryScreenShowsTheOfferOnce() {
        failEverything()
        val s = service()
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        s.playQueue(ArrayList(library.tracks()), 0, false)
        TestMedia.idle()
        assertTrue(prefs.askedAllFiles())
        c.pause().stop().destroy()
    }

    @Test
    fun settingsHasARowThatOpensAndroidsPage() {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        val row = a.findViewById<View>(R.id.row_all_files)
        assertEquals(View.VISIBLE, row.visibility)
        val sub = row.findViewById<TextView>(R.id.set_sub)
        assertTrue(sub.text.toString().contains("car radios"))
        row.performClick()
        val started = shadowOf(a).nextStartedActivity
        assertNotNull(started)
        assertEquals(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, started.action)
    }

    @Test
    fun settingsSaysWhenTheAccessIsOn() {
        Permissions.allFilesForTests = true
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        val sub = a.findViewById<View>(R.id.row_all_files).findViewById<TextView>(R.id.set_sub)
        assertTrue(sub.text.toString(), sub.text.toString().startsWith("Allowed"))
        Permissions.allFilesForTests = null
    }

    @Test
    fun theNewSettingsHasTheRowToo() {
        prefs.setDesign(Design.NEW)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        assertNotNull(a.findViewById(R.id.row_all_files))
    }

    private companion object {
        fun player(s: PlaybackService): MediaPlayer? {
            val f = PlaybackService::class.java.getDeclaredField("player")
            f.isAccessible = true
            return f.get(s) as MediaPlayer?
        }
    }
}
