package com.musicplayer.lite

import android.app.Application
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import java.io.File
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.BooleanSupplier
import java.util.function.IntSupplier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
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
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

/** The limits and deadlines added after the queue and overload audit (QUEUE-BACKPRESSURE.md). */
@RunWith(RobolectricTestRunner::class)
class AuditFixesTest {
    private lateinit var app: Application
    private lateinit var prefs: Prefs

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        prefs = Prefs.get(app)
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
    }

    @After
    fun tearDown() {
        Diag.reset()
    }

    private fun song(id: Long, durationMs: Int): Track =
        Track(id, "Song $id", "Artist", "Album", 1, durationMs, 1, "/music", "song$id.mp3")

    // ---- QBP-01: the cover queue is bounded and drops the oldest ---------------------------------------

    @Test
    fun theCoverQueueKeepsTheNewestAndDropsTheOldest() {
        val queueClass = Class.forName("com.musicplayer.lite.ArtLoader\$LifoQueue")
        val c = queueClass.getDeclaredConstructor()
        c.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val queue = c.newInstance() as LinkedBlockingDeque<Runnable>
        val ran = ArrayList<Int>()
        for (i in 0 until 200) {
            queue.offer(Runnable { ran.add(i) })
        }
        assertEquals("no more than 96 wait", 96, queue.size)
        assertEquals("the oldest were dropped and counted", 104, Diag.get(Diag.ART_SKIPPED))
        queue.pollFirst()!!.run()
        queue.pollLast()!!.run()
        assertEquals("the newest runs first", 199, ran[0])
        assertEquals("the oldest that is left runs last", 104, ran[1])
    }

    // ---- P-04: the list of covers that were not found is bounded --------------------------------------

    @Test
    fun theListOfMissingCoversIsBounded() {
        val loader = ArtLoader.get(app)
        val f = ArtLoader::class.java.getDeclaredField("missing")
        f.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val missing = f.get(loader) as MutableSet<String>
        for (i in 0 until 6000) missing.add("key$i")
        assertTrue("bounded: " + missing.size, missing.size <= 4096)
        assertTrue("the newest are kept", missing.contains("key5999"))
        assertFalse("the oldest are forgotten", missing.contains("key0"))
    }

    // ---- QBP-02: a cover request that is no longer wanted is not decoded -------------------------------

    @Test
    fun aCoverRequestThatIsNoLongerWantedIsSkipped() {
        val answers = AtomicInteger()
        val t = song(9001, 1000)
        ArtLoader.get(app).loadAsync(t, 96, { answers.incrementAndGet() }, { false })
        repeat(30) {
            TestMedia.idle()
            Thread.sleep(10)
        }
        assertEquals("nobody wanted it: no answer", 0, answers.get())

        val u = song(9002, 1000)
        ArtLoader.get(app).loadAsync(u, 96, { answers.incrementAndGet() }, { true })
        waitFor { answers.get() > 0 }
        assertEquals("a wanted request is answered", 1, answers.get())
    }

    // ---- QBP-03: a cancelled bass reading never opens the file; a very long song is skipped ------------

    @Test
    fun aCancelledBassReadingDoesNotOpenTheFile() {
        val result = EnvelopeDecoder.decode(app, song(1, 1000), AtomicBoolean(true))
        assertNull(result)
    }

    @Test
    fun aVeryLongSongGetsNoBassReading() {
        prefs.setVibratePlaying(true)
        val buzz = BeatBuzz(app, IntSupplier { 0 })
        buzz.setTrack(song(5, (EnvelopeDecoder.MAX_DURATION_MS + 60_000).toInt()))
        assertEquals(1, Diag.get(Diag.BASS_TOO_LONG))
        buzz.setTrack(song(6, 3 * 60 * 1000))
        assertEquals("an ordinary song is not counted", 1, Diag.get(Diag.BASS_TOO_LONG))
        buzz.stop()
        prefs.setVibratePlaying(false)
    }

    // ---- QBP-04: a song that never starts is given up after the deadline -------------------------------

    @Test
    fun aSongThatNeverStartsIsGivenUp() {
        val slow = Library.get(app).tracks()[0]
        val uri = slow.uri()
        // The player takes far longer than the deadline to get ready.
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(app, uri),
            ShadowMediaPlayer.MediaInfo(60_000, PlaybackService.PREPARE_TIMEOUT_MS * 4))
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        service.playQueue(arrayListOf(slow), 0, false)
        TestMedia.idle()
        assertEquals(0, Diag.get(Diag.PREPARE_TIMEOUT))
        ShadowLooper.idleMainLooper(PlaybackService.PREPARE_TIMEOUT_MS + 1000L, TimeUnit.MILLISECONDS)
        assertEquals("the deadline passed: it counts as an error", 1, Diag.get(Diag.PREPARE_TIMEOUT))
        // It was the only song, so there is nothing to skip to: the player gives up and does not wait for ever.
        assertFalse("and it stops trying", service.isPlaying())
        ShadowLooper.idleMainLooper(PlaybackService.PREPARE_TIMEOUT_MS + 1000L, TimeUnit.MILLISECONDS)
        assertEquals("no second wait", 1, Diag.get(Diag.PREPARE_TIMEOUT))
    }

    @Test
    fun aSongThatStartsInTimeNeverTriggersTheDeadline() {
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        service.playQueue(ArrayList(Library.get(app).tracks()), 0, false)
        TestMedia.idle()
        ShadowLooper.idleMainLooper(PlaybackService.PREPARE_TIMEOUT_MS + 1000L, TimeUnit.MILLISECONDS)
        assertEquals(0, Diag.get(Diag.PREPARE_TIMEOUT))
    }

    // ---- QBP-05: queue changes are written once, and never lost -----------------------------------------

    @Test
    fun queueChangesAreWrittenOnceAMomentLater() {
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        service.playQueue(ArrayList(Library.get(app).tracks()), 0, false)
        service.enqueue(ArrayList(Library.get(app).tracks()))
        assertEquals("nothing is written for every change", 0, prefs.queueIds().size)
        ShadowLooper.idleMainLooper(PlaybackService.QUEUE_SAVE_DELAY_MS + 50L, TimeUnit.MILLISECONDS)
        assertEquals("one write holds the whole queue", Library.get(app).tracks().size * 2, prefs.queueIds().size)
    }

    @Test
    fun aWaitingQueueChangeIsWrittenWhenTheServiceEnds() {
        val sc = Robolectric.buildService(PlaybackService::class.java).create()
        val service = sc.get()
        TestMedia.exposeService(app, service)
        service.playQueue(ArrayList(Library.get(app).tracks()), 0, false)
        assertEquals(0, prefs.queueIds().size)
        sc.destroy()
        assertEquals("not lost", Library.get(app).tracks().size, prefs.queueIds().size)
    }

    // ---- QBP-06: the search waits for a pause in the typing ------------------------------------------------

    @Test
    fun theSearchRunsWhenTheTypingPauses() {
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        val a = c.get()
        val list = a.findViewById<ListView>(R.id.list)
        val all = list.adapter.count
        a.findViewById<View>(R.id.btn_search).performClick()
        val input = a.findViewById<EditText>(R.id.search_input)
        input.setText("g")
        input.setText("gl")
        input.setText("glass")
        assertEquals("while typing, the list is not rebuilt for every letter", all, list.adapter.count)
        ShadowLooper.idleMainLooper(LibraryActivity.SEARCH_PAUSE_MS + 20L, TimeUnit.MILLISECONDS)
        assertEquals(1, list.adapter.count)
        a.findViewById<View>(R.id.search_close).performClick()
        assertEquals("leaving the search is instant", all, list.adapter.count)
        c.pause().stop().destroy()
    }

    // ---- QBP-07: the scan is reported once, and the time limit exists ------------------------------------

    @Test
    fun aScanIsReportedOnlyOnce() {
        val finish = StorageScanner::class.java.getDeclaredMethod("finish",
            AtomicBoolean::class.java, Handler::class.java, StorageScanner.Callback::class.java, Int::class.javaPrimitiveType)
        finish.isAccessible = true
        val told = AtomicInteger()
        val done = AtomicBoolean()
        val main = Handler(Looper.getMainLooper())
        val cb = StorageScanner.Callback { told.incrementAndGet() }
        finish.invoke(null, done, main, cb, 3)
        finish.invoke(null, done, main, cb, 3)   // the timeout comes after the real answer
        TestMedia.idle()
        assertEquals(1, told.get())
        assertTrue("there is a time limit", StorageScanner.SCAN_TIMEOUT_MS > 0 && StorageScanner.SCAN_TIMEOUT_MS <= 300_000)
    }

    // ---- QBP-08: a download stops at the announced size ----------------------------------------------------

    @Test
    fun aDownloadLargerThanAnnouncedIsStopped() {
        TestServer().use { server ->
            server.bytes("/big.apk", ByteArray(200_000))
            val dir = Files.createTempDirectory("dl").toFile()
            val part = File(dir, "download.part")
            try {
                ReleaseApi.download(server.base() + "/big.apk", part, 1000, null, AtomicBoolean(),
                    "test", true)
                fail("it should have stopped")
            } catch (e: ReleaseApi.ApiException) {
                assertEquals(ReleaseApi.ApiException.CHECKSUM, e.kind)
            }
            assertEquals(1, Diag.get(Diag.DOWNLOAD_STOPPED))
            assertTrue("it did not write the whole file", part.length() < 200_000)
        }
    }

    @Test
    fun aDownloadOfTheAnnouncedSizeStillWorks() {
        TestServer().use { server ->
            server.bytes("/ok.apk", ByteArray(50_000))
            val dir = Files.createTempDirectory("dl2").toFile()
            val part = File(dir, "download.part")
            val sha = ReleaseApi.download(server.base() + "/ok.apk", part, 50_000, null, AtomicBoolean(),
                "test", true)
            assertEquals(64, sha.length)
            assertEquals(50_000L, part.length())
            assertEquals(0, Diag.get(Diag.DOWNLOAD_STOPPED))
        }
        assertTrue(ReleaseApi.MAX_APK_BYTES > 10L * 1024 * 1024 && ReleaseApi.MAX_DOWNLOAD_MS >= 60_000)
    }

    // ---- QBP-09: the counters, the log and the lines in Settings -------------------------------------------

    @Test
    fun countsAreLoggedOnTheFirstAndEveryTenthTime() {
        ShadowLog.clear()
        repeat(12) { Diag.count(Diag.SCAN_STOPPED) }
        assertEquals(12, Diag.get(Diag.SCAN_STOPPED))
        var logged = 0
        for (item in ShadowLog.getLogs()) if ("MusicPlayer" == item.tag) logged++
        assertEquals("the 1st and the 10th", 2, logged)
    }

    @Test
    fun settingsShowsWhatHappenedInTheBackground() {
        Diag.reset()
        val quiet = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        assertEquals("nothing to tell", View.GONE, quiet.findViewById<View>(R.id.diag_text).visibility)

        Diag.count(Diag.PREPARE_TIMEOUT)
        Diag.reloaded(42, 7)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        val t = a.findViewById<TextView>(R.id.diag_text)
        assertEquals(View.VISIBLE, t.visibility)
        val text = t.text.toString()
        assertTrue(text, text.contains("1 songs took too long to start"))
        assertTrue(text, text.contains("42 ms for 7 songs"))
    }

    @Test
    fun theNewSettingsShowsThemToo() {
        prefs.setDesign(Design.NEW)
        Diag.count(Diag.ART_SKIPPED)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.diag_text).visibility)
    }

    @Test
    fun aReloadIsTimed() {
        Diag.reset()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        waitFor { Diag.lastReloadMs() >= 0 }
        assertTrue(Diag.lastReloadMs() >= 0)
    }

    // ---- QBP-10: the widget is not drawn again for the same state -------------------------------------------

    @Test
    fun theWidgetIsNotRedrawnForTheSameState() {
        PlayerWidget.forgetPublished()
        val t = song(77, 1000)
        val a = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        val f = PlayerWidget::class.java.getDeclaredField("lastArt")
        f.isAccessible = true
        PlayerWidget.publish(app, t, true, a)
        val scaled = f.get(null)
        assertNotNull(scaled)
        PlayerWidget.publish(app, t, true, a)
        assertSame("the same state: the cover is not scaled again", scaled, f.get(null))
        PlayerWidget.publish(app, t, false, a)
        assertSame("a new play state does not need a new cover", scaled, f.get(null))
        val b = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
        PlayerWidget.publish(app, t, false, b)
        assertNotSame("a new cover is scaled", scaled, f.get(null))
    }

    // ---- QBP-12: continuous changes still lead to a reload ---------------------------------------------------

    @Test
    fun aNeverEndingStreamOfChangesStillReloadsTheList() {
        Library.get(app)
        val before = Library.RELOADS.get()
        val reloads = IntSupplier { Library.RELOADS.get() - before }
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val observers = shadowOf(app.contentResolver).getContentObservers(uri)
        assertFalse(observers.isEmpty())
        // A change every second for 15 seconds: the quiet time of 1.5 s is never reached.
        repeat(15) {
            for (o in observers) o.dispatchChange(false, uri)
            ShadowLooper.idleMainLooper(1000, TimeUnit.MILLISECONDS)
            TestMedia.idle()
        }
        waitFor { reloads.asInt > 0 }
        assertTrue("it reloaded although the changes never stopped", reloads.asInt >= 1)
    }

    @Test
    fun aQuietPeriodStillReloadsAfterTheShortWait() {
        Library.get(app)
        val before = Library.RELOADS.get()
        val reloads = IntSupplier { Library.RELOADS.get() - before }
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        for (o in shadowOf(app.contentResolver).getContentObservers(uri)) {
            o.dispatchChange(false, uri)
        }
        ShadowLooper.idleMainLooper(1600, TimeUnit.MILLISECONDS)
        waitFor { reloads.asInt > 0 }
        assertEquals(1, reloads.asInt)
    }

    private companion object {
        fun waitFor(done: BooleanSupplier) {
            var i = 0
            while (i < 200 && !done.asBoolean) {
                TestMedia.idle()
                Thread.sleep(10)
                i++
            }
        }
    }
}
