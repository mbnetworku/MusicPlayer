package com.musicplayer.lite

import android.app.Application
import android.view.View
import android.widget.Switch
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What the equalizer screen tells you about the device's own equalizer. */
@RunWith(RobolectricTestRunner::class)
class EqualizerDeviceTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
    }

    @Test
    fun whenTheDeviceDoesNotAllowItTheScreenSaysSoPlainly() {
        TestMedia.install(app)
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        val c = Robolectric.buildActivity(EqualizerActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        val a = c.get()

        // This test runtime has no audio effect engine, which is what a device that refuses looks like.
        assertEquals(
            app.getString(R.string.eq_dev_unavailable),
            a.findViewById<TextView>(R.id.eq_dev_status).text.toString(),
        )
        val control = a.findViewById<View>(R.id.row_eq_device).findViewById<Switch>(R.id.set_switch)
        assertFalse("nothing to control", control.isEnabled)
        assertFalse(control.isChecked)
        assertFalse("nothing to read", a.findViewById<View>(R.id.eq_dev_read).isEnabled)
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.eq_device).visibility)
        c.pause().stop().destroy()
    }
}
