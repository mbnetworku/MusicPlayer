package com.musicplayer.lite

import android.app.Application
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog

/** The sleep timer: the music pauses by itself after a while, or when the song ends. */
@RunWith(RobolectricTestRunner::class)
class SleepTimerTest {
    private lateinit var app: Application
    private lateinit var service: PlaybackService
    private lateinit var tracks: List<Track>

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        tracks = ArrayList(library.tracks())
        service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
    }

    @Test
    fun itIsOffAtTheStart() {
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode())
        assertEquals(0L, service.sleepRemainingMs())
    }

    @Test
    fun theMusicPausesWhenTheTimeIsUp() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        service.setSleepTimer(15)
        assertEquals(PlaybackService.SLEEP_TIMED, service.sleepMode())
        assertEquals(15 * 60_000L, service.sleepRemainingMs())

        // Pause and play again early on, so the short test songs do not run out before the timer does.
        service.pause()
        pass(14 * 60_000L)
        service.play()
        TestMedia.idle()
        assertTrue("still playing a minute before the end", service.isPlaying())
        assertEquals(60_000L, service.sleepRemainingMs())
        assertEquals(PlaybackService.SLEEP_TIMED, service.sleepMode())

        pass(60_000L - PlaybackService.SLEEP_FADE_MS / 2)
        assertTrue("fading, not yet paused", service.isPlaying())
        pass(PlaybackService.SLEEP_FADE_MS.toLong())
        assertFalse("paused by the timer", service.isPlaying())
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode())
        assertNotNull("the song stays, ready to play again", service.currentTrack())

        service.play()
        TestMedia.idle()
        assertTrue("it plays again and stays on", service.isPlaying())
        pass(5000)
        assertTrue(service.isPlaying())
    }

    @Test
    fun turningItOffKeepsTheMusicPlaying() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        service.setSleepTimer(15)
        service.cancelSleepTimer()
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode())
        service.pause()
        pass(16 * 60_000L)
        service.play()
        TestMedia.idle()
        assertTrue(service.isPlaying())
    }

    @Test
    fun aNewTimeReplacesTheOldOne() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        service.setSleepTimer(15)
        service.setSleepTimer(60)
        assertEquals(60 * 60_000L, service.sleepRemainingMs())
        service.sleepAtEndOfSong()
        assertEquals(PlaybackService.SLEEP_END_OF_SONG, service.sleepMode())
        assertEquals(0L, service.sleepRemainingMs())
    }

    @Test
    fun aTimerThatRanOutWhilePausedDoesNotStopTheNextPlay() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        service.setSleepTimer(15)
        service.pause()
        pass(20 * 60_000L)
        assertEquals("nothing was playing: the timer just ends", PlaybackService.SLEEP_OFF, service.sleepMode())
        service.play()
        TestMedia.idle()
        pass(PlaybackService.SLEEP_FADE_MS * 2L)
        assertTrue(service.isPlaying())
    }

    @Test
    fun endOfSongStopsOnTheNextSongWithoutPlayingIt() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        service.sleepAtEndOfSong()
        pass(tracks[0].durationMs + 1000L)
        assertFalse("paused when the song ended", service.isPlaying())
        assertEquals("the next song is ready", tracks[1], service.currentTrack())
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode())
        pass(tracks[1].durationMs + 1000L)
        assertEquals("and it stays there", tracks[1], service.currentTrack())

        service.play()
        TestMedia.idle()
        assertTrue(service.isPlaying())
        pass(tracks[1].durationMs + 1000L)
        assertEquals("after that the queue moves on as usual", tracks[2], service.currentTrack())
        assertTrue(service.isPlaying())
    }

    @Test
    fun withoutTheTimerTheNextSongPlays() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        pass(tracks[0].durationMs + 1000L)
        assertEquals(tracks[1], service.currentTrack())
        assertTrue(service.isPlaying())
    }

    // ---- the menu --------------------------------------------------------------------------------

    private fun openPlayer(): ActivityController<PlayerActivity> {
        val c = Robolectric.buildActivity(PlayerActivity::class.java).setup()
        TestMedia.idle()
        return c
    }

    @Test
    fun theMenuOfThePlayingSongSetsTheTimer() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        val c = openPlayer()
        c.get().findViewById<View>(R.id.np_more).performClick()
        var row = sheetItem("Sleep timer")
        assertNotNull("the menu has a Sleep timer row", row)
        row!!.performClick()

        assertEquals("Stop the music after",
            ShadowDialog.getLatestDialog().findViewById<TextView>(R.id.gd_title).text.toString())
        assertNull("nothing to turn off yet", sheetItem("Turn the timer off"))
        assertNotNull(sheetItem("15 minutes"))
        assertNotNull(sheetItem("45 minutes"))
        assertNotNull(sheetItem("60 minutes"))
        assertNotNull(sheetItem("End of this song"))
        sheetItem("30 minutes")!!.performClick()
        assertEquals(PlaybackService.SLEEP_TIMED, service.sleepMode())
        assertEquals(30 * 60_000L, service.sleepRemainingMs())

        // The menu now says how long is left, and the timer can be turned off.
        c.get().findViewById<View>(R.id.np_more).performClick()
        assertNull(sheetItem("Sleep timer"))
        row = sheetItem("Sleep timer: 30 minutes left")
        assertNotNull(row)
        row!!.performClick()
        sheetItem("Turn the timer off")!!.performClick()
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode())
        c.pause().stop().destroy()
    }

    @Test
    fun theMenuCanStopAfterThisSong() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        val c = openPlayer()
        c.get().findViewById<View>(R.id.np_more).performClick()
        sheetItem("Sleep timer")!!.performClick()
        sheetItem("End of this song")!!.performClick()
        assertEquals(PlaybackService.SLEEP_END_OF_SONG, service.sleepMode())
        c.get().findViewById<View>(R.id.np_more).performClick()
        assertNotNull(sheetItem("Sleep timer: end of this song"))
        c.pause().stop().destroy()
    }

    @Test
    fun theMenusOfOtherSongsHaveNoSleepTimer() {
        val c = Robolectric.buildActivity(LibraryActivity::class.java).setup()
        TestMedia.idle()
        val list = c.get().findViewById<ListView>(R.id.list)
        list.adapter.getView(TestMedia.songPos(list, 0), null, list).findViewById<View>(R.id.row_more).performClick()
        assertNotNull(sheetItem("Song info"))
        assertNull(sheetItem("Sleep timer"))
        c.pause().stop().destroy()
    }

    private companion object {
        fun pass(ms: Long) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        }

        fun sheetItem(label: String): View? {
            val items = ShadowDialog.getLatestDialog().findViewById<LinearLayout>(R.id.gd_items)
            for (i in 0 until items.childCount) {
                val text = items.getChildAt(i).findViewById<TextView>(R.id.gd_item_label)
                if (label.contentEquals(text.text)) return items.getChildAt(i)
            }
            return null
        }
    }
}
