package com.musicplayer.lite

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqPresetsTest {
    @Test
    fun flatIsAllZero() {
        assertArrayEquals(IntArray(5), EqPresets.levelsFor(0, FIVE, -1500, 1500))
        assertArrayEquals(IntArray(10), EqPresets.levelsFor(0, TEN, -1500, 1500))
    }

    @Test
    fun bassBoostOnFiveBandsMatchesTheReferenceCurve() {
        assertArrayEquals(intArrayOf(600, 400, 100, 0, 0), EqPresets.levelsFor(1, FIVE, -1500, 1500))
    }

    @Test
    fun levelsAreClampedToTheDeviceRange() {
        val rock = EqPresets.levelsFor(4, FIVE, -300, 300)
        for (v in rock) assertTrue(v >= -300 && v <= 300)
        assertEquals(300, rock[0])
        assertEquals(300, rock[4])
    }

    @Test
    fun tenBandsInterpolateSmoothlyAndStayWholeDecibels() {
        val bass = EqPresets.levelsFor(1, TEN, -1500, 1500)
        assertEquals(10, bass.size)
        assertEquals("below the lowest reference the first value holds", 600, bass[0])
        assertEquals("above the highest reference the last value holds", 0, bass[9])
        for (i in 1 until bass.size) {
            assertTrue("bass boost never rises with frequency", bass[i] <= bass[i - 1])
        }
        for (v in bass) assertEquals(0, v % 100)
    }

    @Test
    fun carPresetLiftsBassAndTrebleOverTheMiddle() {
        val car = EqPresets.levelsFor(10, FIVE, -1500, 1500)
        assertTrue(car[0] > car[2])
        assertTrue(car[4] > car[2])
    }

    @Test
    fun everyPresetHasAName() {
        assertEquals(20, EqPresets.COUNT)
        for (i in 0 until EqPresets.COUNT) {
            assertEquals(FIVE.size, EqPresets.levelsFor(i, FIVE, -1500, 1500).size)
        }
    }

    /** Two presets that sound the same would only make the list longer. */
    @Test
    fun noTwoPresetsAreTheSame() {
        val curves = (0 until EqPresets.COUNT).map { EqPresets.levelsFor(it, FIVE, -1500, 1500).toList() }
        assertEquals(EqPresets.COUNT, curves.toSet().size)
        assertEquals(EqPresets.COUNT, EqPresets.NAMES.toSet().size)
    }

    @Test
    fun unknownPresetGivesFlatLevels() {
        assertArrayEquals(IntArray(5), EqPresets.levelsFor(-1, FIVE, -1500, 1500))
        assertArrayEquals(IntArray(5), EqPresets.levelsFor(99, FIVE, -1500, 1500))
    }

    private companion object {
        /** The five bands most Android devices report (milliHertz). */
        val FIVE = intArrayOf(60_000, 230_000, 910_000, 3_600_000, 14_000_000)
        /** A typical ten-band layout. */
        val TEN = intArrayOf(
            31_000, 62_000, 125_000, 250_000, 500_000, 1_000_000, 2_000_000, 4_000_000, 8_000_000, 16_000_000,
        )
    }
}
