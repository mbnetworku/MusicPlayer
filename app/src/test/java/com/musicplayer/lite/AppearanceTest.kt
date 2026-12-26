package com.musicplayer.lite

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@RunWith(RobolectricTestRunner::class)
class AppearanceTest {
    private lateinit var app: Application
    private lateinit var prefs: Prefs

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
        prefs = Prefs.get(app)
    }

    @Test
    fun darkUsesTheDarkPalette() {
        prefs.setThemeMode(Appearance.DARK)
        val c = Appearance.wrap(app)
        assertTrue(Appearance.isNight(c))
        assertEquals("the soft black of the YouTube app", 0xFF0F0F0F.toInt(), c.getColor(R.color.bg))
        assertEquals(0xFFF1F1F1.toInt(), c.getColor(R.color.text_primary))
        assertEquals("red text stays bright on black", 0xFFFF453A.toInt(), c.getColor(R.color.accent_text))
    }

    @Test
    fun lightUsesTheLightPalette() {
        prefs.setThemeMode(Appearance.LIGHT)
        val c = Appearance.wrap(app)
        assertFalse(Appearance.isNight(c))
        assertEquals(0xFFFFFFFF.toInt(), c.getColor(R.color.bg))
        assertEquals(0xFF0F0F0F.toInt(), c.getColor(R.color.text_primary))
        assertEquals(
            "red text turns darker on white so it stays readable", 0xFFD70015.toInt(), c.getColor(R.color.accent_text),
        )
        assertEquals("button and progress fills keep the brighter red", 0xFFE5202B.toInt(), c.getColor(R.color.accent))
    }

    @Test
    fun lightAndDarkTextHaveReadableContrast() {
        prefs.setThemeMode(Appearance.LIGHT)
        val light = Appearance.wrap(app)
        prefs.setThemeMode(Appearance.DARK)
        val dark = Appearance.wrap(app)
        val tokens = intArrayOf(R.color.text_primary, R.color.text_secondary, R.color.text_tertiary, R.color.accent_text)
        for (token in tokens) {
            assertTrue("light $token", contrast(light.getColor(token), light.getColor(R.color.bg)) >= 4.5)
            assertTrue("dark $token", contrast(dark.getColor(token), dark.getColor(R.color.bg)) >= 4.5)
        }
    }

    @Test
    fun followingTheDeviceLeavesTheSystemModeAlone() {
        prefs.setThemeMode(Appearance.FOLLOW_DEVICE)
        RuntimeEnvironment.setQualifiers("+night")
        assertSame(app, Appearance.wrap(app))
        assertTrue(Appearance.isNight(Appearance.wrap(app)))
        RuntimeEnvironment.setQualifiers("+notnight")
        assertFalse(Appearance.isNight(Appearance.wrap(app)))
    }

    @Test
    fun forcingAModeIgnoresTheDevice() {
        RuntimeEnvironment.setQualifiers("+night")
        prefs.setThemeMode(Appearance.LIGHT)
        assertFalse("device is dark but the app was set to light", Appearance.isNight(Appearance.wrap(app)))
        RuntimeEnvironment.setQualifiers("+notnight")
        prefs.setThemeMode(Appearance.DARK)
        assertTrue(Appearance.isNight(Appearance.wrap(app)))
    }

    @Test
    fun everyLookHasItsOwnSignature() {
        val seen = HashSet<Int>()
        for (mode in intArrayOf(Appearance.FOLLOW_DEVICE, Appearance.LIGHT, Appearance.DARK)) {
            for (glass in booleanArrayOf(false, true)) {
                prefs.setThemeMode(mode)
                prefs.setGlass(glass)
                assertTrue(seen.add(Appearance.signature(app)))
            }
        }
        assertEquals(6, seen.size)
        assertNotEquals(0, Appearance.signature(app))
    }

    private companion object {
        // WCAG contrast ratio between two opaque colours.
        fun contrast(a: Int, b: Int): Double {
            val la = luminance(a)
            val lb = luminance(b)
            return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
        }

        fun luminance(c: Int): Double {
            val r = channel((c shr 16) and 0xFF)
            val g = channel((c shr 8) and 0xFF)
            val b = channel(c and 0xFF)
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        fun channel(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
    }
}
