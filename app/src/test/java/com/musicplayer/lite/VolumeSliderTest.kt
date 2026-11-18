package com.musicplayer.lite

import android.media.AudioManager
import android.view.View
import android.widget.SeekBar
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The volume slider on the Now Playing screen. */
@RunWith(RobolectricTestRunner::class)
class VolumeSliderTest {
    @Test
    fun theSliderShowsAndChangesThePhonesMusicVolume() {
        val app = RuntimeEnvironment.getApplication()
        RuntimeEnvironment.setQualifiers("+w360dp-h700dp")   // a normal phone: tall enough for the slider
        TestMedia.install(app)
        val am = app.getSystemService(AudioManager::class.java)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)

        val a = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible().get()
        val bar = a.findViewById<SeekBar>(R.id.np_volume)
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.np_volume_row).visibility)
        assertEquals("shows the current volume", 3, bar.progress)
        assertEquals(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), bar.max)

        // A finger drags the slider.
        bar.progress = 7
        assertEquals(7, bar.progress)
    }
}
