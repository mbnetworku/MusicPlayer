package com.musicplayer.lite

import android.app.Application
import android.view.View
import android.widget.Switch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** The vibration option. */
@RunWith(RobolectricTestRunner::class)
class HapticsTest {
    /** Counts the touch feedback a view was asked for. */
    private class Counting(a: Application) : View(a) {
        var count = 0

        override fun performHapticFeedback(feedbackConstant: Int): Boolean {
            count++
            return true
        }
    }

    @Test
    fun tapsVibrateOnlyWhenTheOptionIsOn() {
        val app = RuntimeEnvironment.getApplication()
        val p = Prefs.get(app)
        val v = Counting(app)
        assertTrue("on by default", p.vibrate())
        Haptics.tap(v)
        assertEquals(1, v.count)
        p.setVibrate(false)
        Haptics.tap(v)
        assertEquals("off: no buzz", 1, v.count)
        p.setVibrate(true)
    }

    @Test
    fun settingsHasTheSwitch() {
        val app = RuntimeEnvironment.getApplication()
        Prefs.get(app).setVibrate(true)
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        val s = a.findViewById<View>(R.id.row_vibrate).findViewById<Switch>(R.id.set_switch)
        assertTrue(s.isChecked)
        s.isChecked = false
        assertFalse(Prefs.get(app).vibrate())
        Prefs.get(app).setVibrate(true)
    }

    @Test
    fun theBuzzFollowsTheEnvelopeOnlyWhenOnAndPlaying() {
        val app = RuntimeEnvironment.getApplication()
        val p = Prefs.get(app)
        val position = 0
        val heavy = FloatArray(100) { 1f }
        p.setVibratePlaying(false)
        val off = BeatBuzz(app) { position }
        off.setPlaying(true)
        off.useEnvelope(heavy)
        ShadowLooper.idleMainLooper(1000, TimeUnit.MILLISECONDS)
        assertEquals("off: no buzz", 0, off.buzzes())

        p.setVibratePlaying(true)
        val on = BeatBuzz(app) { position }
        on.setPlaying(true)
        on.useEnvelope(heavy)
        ShadowLooper.idleMainLooper(1000, TimeUnit.MILLISECONDS)
        assertTrue("heavy music buzzes", on.buzzes() > 10)
        assertTrue("and strongly", on.lastStrength() > 200)
        val before = on.buzzes()
        on.setPlaying(false)
        ShadowLooper.idleMainLooper(1000, TimeUnit.MILLISECONDS)
        assertEquals("paused: it stops", before, on.buzzes())
        p.setVibratePlaying(false)
    }

    @Test
    fun settingsHasBothVibrationSwitches() {
        val app = RuntimeEnvironment.getApplication()
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        val s = a.findViewById<View>(R.id.row_vibrate_playing).findViewById<Switch>(R.id.set_switch)
        assertFalse("off until turned on", s.isChecked)
        s.isChecked = true
        assertTrue(Prefs.get(app).vibratePlaying())
        Prefs.get(app).setVibratePlaying(false)
    }
}
