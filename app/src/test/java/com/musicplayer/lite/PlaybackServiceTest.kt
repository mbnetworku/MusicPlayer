package com.musicplayer.lite

import android.media.AudioManager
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

@RunWith(RobolectricTestRunner::class)
class PlaybackServiceTest {
    private lateinit var service: PlaybackService
    private lateinit var tracks: List<Track>
    private var notifications = 0

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        tracks = ArrayList(library.tracks())
        service = Robolectric.buildService(PlaybackService::class.java).create().get()
        service.addListener { notifications++ }
    }

    @Test
    fun playsTheQueueAndMovesThroughIt() {
        service.playQueue(tracks, 1, false)
        TestMedia.idle()
        assertTrue(service.isPlaying())
        assertEquals(tracks[1], service.currentTrack())

        service.next(true)
        TestMedia.idle()
        assertEquals(tracks[2], service.currentTrack())
        assertTrue(service.isPlaying())

        service.previous()
        TestMedia.idle()
        assertEquals(tracks[1], service.currentTrack())
    }

    @Test
    fun pauseAndResume() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        assertTrue(service.isPlaying())
        service.pause()
        assertFalse(service.isPlaying())
        service.play()
        TestMedia.idle()
        assertTrue(service.isPlaying())
        service.togglePlayPause()
        assertFalse(service.isPlaying())
    }

    @Test
    fun shuffleAndRepeatChangeTheQueueModes() {
        service.playQueue(tracks, 2, false)
        TestMedia.idle()
        val playing = service.currentTrack()
        service.setShuffle(true)
        assertTrue(service.queue().isShuffle())
        assertEquals("shuffling keeps the current song", playing, service.currentTrack())
        service.cycleRepeat()
        assertEquals(PlayQueue.REPEAT_ALL, service.queue().repeat())
    }

    @Test
    fun queueEditing() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        val before = service.queue().size()
        service.enqueue(listOf(tracks[4]))
        assertEquals(before + 1, service.queue().size())
        service.removeFromQueue(before)
        assertEquals(before, service.queue().size())
        service.skipToQueueItem(3)
        TestMedia.idle()
        assertEquals(tracks[3], service.currentTrack())
    }

    @Test
    fun listenersAreToldAboutChanges() {
        val start = notifications
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        assertTrue(notifications > start)
    }

    @Test
    fun exposesEqualizerControlsWithoutCrashing() {
        val fx = service.effects()
        assertNotNull(fx)
        // The fake audio stack may not provide an equalizer; the controller must cope either way.
        fx.setEnabled(true)
        fx.setBass(500)
        fx.setLoudness(300)
        fx.reset()
        assertEquals(0, fx.bass())
        assertTrue(service.audioSession() >= 0)
    }

    @Test
    fun emptyServiceHasNothingToPlay() {
        TestMedia.resetSingletons()
        service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.idle()
        assertNull(service.currentTrack())
        assertFalse(service.isPlaying())
        service.play()
        service.next(true)
        service.previous()
        assertNull(service.currentTrack())
    }

    // ---- the sound being refused or delayed ---------------------------------------------------------

    private fun audio(): AudioManager = RuntimeEnvironment.getApplication().getSystemService(AudioManager::class.java)

    @Test
    fun playsEvenWhenAndroidRefusesTheSound() {
        // Some car stereos refuse every request for the sound, even when nothing else is playing.
        shadowOf(audio()).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        assertTrue("the user pressed play, so the song plays", service.isPlaying())
    }

    @Test
    fun whenAPhoneCallHasTheSoundItWaitsAndPlaysWhenAndroidGivesItBack() {
        shadowOf(audio()).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        assertFalse("not while the call has the sound", service.isPlaying())
        assertNotNull("but the song is chosen and waiting", service.currentTrack())

        val f = PlaybackService::class.java.getDeclaredField("focusListener")
        f.isAccessible = true
        (f.get(service) as AudioManager.OnAudioFocusChangeListener).onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        TestMedia.idle()
        assertTrue("the call ended: the song starts by itself", service.isPlaying())
    }

    @Test
    fun theRequestForTheSoundAcceptsToWait() {
        service.playQueue(tracks, 0, false)
        TestMedia.idle()
        val request = shadowOf(audio()).lastAudioFocusRequest.audioFocusRequest
        assertNotNull(request)
        assertTrue(request.acceptsDelayedFocusGain())
    }
}
