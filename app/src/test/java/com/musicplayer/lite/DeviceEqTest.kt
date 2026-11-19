package com.musicplayer.lite

import android.app.Application
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The equalizer of the whole device: reading it, adopting it and controlling it. */
@RunWith(RobolectricTestRunner::class)
class DeviceEqTest {

    /** A pretend device equalizer with five bands. */
    class FakeEq : DeviceEq.Backend {
        @JvmField var enabled = false
        @JvmField var control = true
        @JvmField var preset = -1
        var levels = IntArray(5)
        var released = false
        var writes = 0

        override fun bands(): Int = levels.size
        override fun range(): IntArray = intArrayOf(-1500, 1500)
        override fun center(band: Int): Int = 60_000 * (band + 1)
        override fun enabled(): Boolean = enabled
        override fun level(band: Int): Int = levels[band]
        override fun preset(): Int = preset
        override fun presetName(index: Int): String = if (index == 4) "Rock" else "Preset $index"
        override fun hasControl(): Boolean = control
        override fun setEnabled(on: Boolean) {
            enabled = on
            writes++
        }
        override fun setLevel(band: Int, millibels: Int) {
            levels[band] = millibels
            writes++
        }
        override fun release() {
            released = true
        }
    }

    private lateinit var app: Application
    private lateinit var prefs: Prefs

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
        prefs = Prefs.get(app)
    }

    /** The controller's own (player) equalizer needs a real audio session, so these tests run without one. */
    private fun controller(eq: FakeEq): EffectsController = EffectsController(app, 0) { eq }

    @Test
    fun readsWhatTheDeviceSays() {
        val eq = FakeEq()
        eq.enabled = true
        eq.preset = 4
        eq.levels = intArrayOf(500, 300, 0, -200, 100)
        val s = DeviceEq.open { eq }!!.read()
        assertNotNull(s)
        assertTrue(s!!.enabled)
        assertEquals("Rock", s.presetName)
        assertArrayEquals(intArrayOf(500, 300, 0, -200, 100), s.levels)
        assertTrue(s.control)
    }

    @Test
    fun aDeviceThatRefusesIsNotAvailable() {
        assertNull(DeviceEq.open { throw UnsupportedOperationException("no global effects here") })
        assertNull("no equalizer at all", DeviceEq.open { null })
        assertNull(
            "an effect with no bands is useless",
            DeviceEq.open {
                val none = FakeEq()
                none.levels = IntArray(0)
                none
            },
        )
    }

    @Test
    fun aMissingNativeLibraryIsNotACrash() {
        assertNull(DeviceEq.open { throw UnsatisfiedLinkError("libaudioeffect_jni.so") })
    }

    @Test
    fun writingNeedsControl() {
        val eq = FakeEq()
        eq.control = false
        val d = DeviceEq.open { eq }!!
        assertFalse(d.write(true, intArrayOf(1, 2, 3, 4, 5)))
        assertFalse("another app holds control, so nothing was written", eq.enabled)
        assertEquals(0, eq.writes)
        assertFalse(d.read()!!.control)
    }

    @Test
    fun theControllerReportsTheDeviceStateWithoutChangingAnything() {
        val eq = FakeEq()
        eq.enabled = true
        eq.preset = 4
        val fx = controller(eq)
        val s = fx.deviceState()
        assertNotNull(s)
        assertTrue(s!!.enabled)
        assertEquals("Rock", s.presetName)
        assertFalse("looking is not controlling", fx.isDeviceMode())
        assertTrue("the probe was closed again", eq.released)
        assertEquals(0, eq.writes)
    }

    @Test
    fun whenTheDeviceDoesNotAllowItThereIsNoState() {
        val fx = EffectsController(app, 0) { throw RuntimeException("nope") }
        assertNull(fx.deviceState())
        assertFalse("and it cannot be controlled", fx.setDeviceMode(true))
        assertFalse(prefs.eqDevice())
    }

    @Test
    fun controllingTheDeviceIsRememberedAndCanBeStopped() {
        val eq = FakeEq()
        val fx = controller(eq)
        assertTrue(fx.setDeviceMode(true))
        assertTrue(fx.isDeviceMode())
        assertTrue(prefs.eqDevice())
        assertTrue(fx.setDeviceMode(false))
        assertFalse(fx.isDeviceMode())
        assertFalse(prefs.eqDevice())
        assertTrue("the device equalizer is let go", eq.released)
    }

    @Test
    fun aDeviceHeldByAnotherAppCannotBeControlled() {
        val eq = FakeEq()
        eq.control = false
        val fx = controller(eq)
        assertFalse(fx.setDeviceMode(true))
        assertFalse(fx.isDeviceMode())
        assertTrue(eq.released)
    }
}
