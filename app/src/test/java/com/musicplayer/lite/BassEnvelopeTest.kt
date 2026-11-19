package com.musicplayer.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** The bass measurement and the buzz strength, with made-up sound. */
class BassEnvelopeTest {

    @Test
    fun deepBassCountsAndHighNotesDoNot() {
        val bass = BassEnvelope(RATE, 1)
        val low = tone(60.0, 0.8, 2.0)
        bass.feed(low, low.size)
        val a = bass.finish()
        assertEquals("twenty windows for each second", 40.0, a.size.toDouble(), 1.0)
        assertTrue("a deep note is strong: " + mean(a, 5, 35), mean(a, 5, 35) > 0.9f)

        val treble = BassEnvelope(RATE, 1)
        val high = tone(5000.0, 0.8, 2.0)
        treble.feed(high, high.size)
        val unscaled = treble.finish()
        // Only a silent song is all zeros: a high note has almost no bass, so it is scaled up from nothing.
        // What matters is the buzz made from it: none.
        val buzzes = unscaled.indices.count { BassEnvelope.strengthAt(unscaled, it) > 0 }
        assertEquals("a high whine does not buzz the phone", 0, buzzes)
    }

    @Test
    fun heavyPartsAreStrongerThanQuietParts() {
        val e = BassEnvelope(RATE, 1)
        val quiet = tone(60.0, 0.05, 1.0)
        val loud = tone(60.0, 0.9, 1.0)
        e.feed(quiet, quiet.size)
        e.feed(loud, loud.size)
        val env = e.finish()
        val quietPart = mean(env, 2, 18)
        val loudPart = mean(env, 22, 38)
        assertTrue("loud $loudPart against quiet $quietPart", loudPart > quietPart * 5)
        assertEquals("quiet parts give no buzz", 0, BassEnvelope.strengthAt(env, 10))
        assertTrue("heavy parts give a strong buzz", BassEnvelope.strengthAt(env, 30) > 200)
    }

    @Test
    fun aSilentSongGivesNothing() {
        val e = BassEnvelope(RATE, 2)
        val silence = ShortArray(RATE * 2)
        e.feed(silence, silence.size)
        val env = e.finish()
        for (v in env) assertEquals(0f, v, 0f)
        assertEquals(0, BassEnvelope.strengthAt(env, 5))
    }

    @Test
    fun aDrumHitBuzzesAndTheQuietAroundItDoesNot() {
        val env = FloatArray(40) { 0.1f }
        env[20] = 0.9f      // a kick drum
        env[21] = 0.7f
        assertEquals(0, BassEnvelope.strengthAt(env, 10))
        assertTrue("the hit buzzes", BassEnvelope.strengthAt(env, 20) > 100)
        assertEquals("outside the song nothing buzzes", 0, BassEnvelope.strengthAt(env, 400))
    }

    @Test
    fun lightBassGivesAGentleBuzz() {
        val s = BassEnvelope.strengthAt(beatAt(0.2f), 20)
        assertTrue("a light bass is felt: $s", s >= BassEnvelope.WEAKEST)
        assertTrue("but it is gentle: $s", s < 90)
    }

    @Test
    fun mediumBassGivesAFirmerBuzz() {
        val s = BassEnvelope.strengthAt(beatAt(0.5f), 20)
        assertTrue("firmer than gentle: $s", s > 100)
        assertTrue("not yet the full buzz: $s", s < 200)
    }

    @Test
    fun heavyBassGivesTheFullBuzzWithoutGaps() {
        for (level in floatArrayOf(0.8f, 0.9f, 1f)) {
            val s = BassEnvelope.strengthAt(beatAt(level), 20)
            assertEquals("heavy bass is the strongest buzz", BassEnvelope.STRONGEST, s)
            assertTrue(
                "and it lasts longer than a window, so the next buzz joins it",
                BassEnvelope.durationMs(s) > BassEnvelope.WINDOW_MS,
            )
        }
        val steadyHeavy = FloatArray(40) { 0.95f }
        for (i in steadyHeavy.indices) {
            assertEquals(
                "every window of a heavy section buzzes fully", BassEnvelope.STRONGEST,
                BassEnvelope.strengthAt(steadyHeavy, i),
            )
        }
    }

    @Test
    fun aHeavierBassNeverBuzzesWeaker() {
        var last = 0
        for (step in 0..100) {
            val level = step / 100f
            val s = BassEnvelope.strengthAt(beatAt(level), 20)
            assertTrue("level $level gave $s after $last", s >= last)
            last = s
        }
    }

    @Test
    fun aGentleBuzzIsShorterThanAFullOne() {
        assertTrue(BassEnvelope.durationMs(40) < BassEnvelope.durationMs(120))
        assertTrue(BassEnvelope.durationMs(120) < BassEnvelope.durationMs(200))
        assertTrue(BassEnvelope.durationMs(200) < BassEnvelope.durationMs(255))
    }

    @Test
    fun aSteadyBassIsSofterThanANewBeatAtTheSameLevel() {
        val steady = FloatArray(40) { 0.5f }
        val steadyStrength = BassEnvelope.strengthAt(steady, 20)
        val beatStrength = BassEnvelope.strengthAt(beatAt(0.5f), 20)
        assertTrue("steady $steadyStrength against beat $beatStrength", steadyStrength < beatStrength)
        assertTrue("a steady bass still gives some buzz", steadyStrength > 0)
    }

    @Test
    fun theBuzzStartsABitBeforeTheSound() {
        assertTrue(BassEnvelope.LEAD_MS > 0 && BassEnvelope.LEAD_MS < BassEnvelope.WINDOW_MS * 2)
    }

    private companion object {
        const val RATE = 44100

        /** [seconds] of a sine wave with this pitch and loudness (0 to 1), mono. */
        fun tone(hz: Double, loudness: Double, seconds: Double): ShortArray =
            ShortArray((RATE * seconds).toInt()) { i -> (sin(2 * PI * hz * i / RATE) * loudness * 32767).toInt().toShort() }

        fun mean(v: FloatArray, from: Int, to: Int): Float {
            var sum = 0f
            for (i in from until to) sum += v[i]
            return sum / (to - from)
        }

        /** A song that is quiet, then has one moment of bass at this level (a new beat). */
        fun beatAt(level: Float): FloatArray {
            val env = FloatArray(40) { 0.02f }
            env[20] = level
            return env
        }
    }
}
