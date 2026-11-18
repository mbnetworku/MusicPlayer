package com.musicplayer.lite

import kotlin.math.exp
import kotlin.math.sqrt

/**
 * How heavy the bass of a song is, moment by moment. The song's sound is read from its own file
 * (never from the microphone), the low notes are kept, and the loudness of those low notes is
 * measured for every 50 milliseconds. The result goes from 0 (nothing) to 1 (the heaviest
 * moment of that song). Plain arithmetic: no Android classes, so it is tested with made-up sound.
 */
class BassEnvelope(sampleRate: Int, channels: Int) {
    private val sampleRate = maxOf(8000, sampleRate)
    private val channels = maxOf(1, channels)
    private val windowFrames = maxOf(1, this.sampleRate * WINDOW_MS / 1000)
    private val alpha = (1.0 - exp(-2.0 * Math.PI * CUTOFF_HZ / this.sampleRate)).toFloat()
    private val low = FloatArray(this.channels)
    private val lower = FloatArray(this.channels)
    private var values = FloatArray(256)
    private var count = 0
    private var sum = 0.0
    private var framesInWindow = 0

    /** Sound as 16 bit numbers, the way the player's decoder gives it: the channels take turns. */
    fun feed(pcm: ShortArray, length: Int) {
        val frames = length / channels
        for (f in 0 until frames) {
            var energy = 0.0
            for (c in 0 until channels) {
                val x = pcm[f * channels + c] / 32768f
                low[c] += alpha * (x - low[c])             // keeps the low notes ...
                lower[c] += alpha * (low[c] - lower[c])    // ... and a second time, so the mids are cut harder
                energy += lower[c] * lower[c]
            }
            sum += energy / channels
            if (++framesInWindow >= windowFrames) closeWindow()
        }
    }

    private fun closeWindow() {
        if (count == values.size) values = values.copyOf(count * 2)
        values[count++] = sqrt(sum / framesInWindow).toFloat()
        sum = 0.0
        framesInWindow = 0
    }

    /** The finished envelope, scaled so that the heavy moments of this song are near 1. Empty for no sound. */
    fun finish(): FloatArray {
        if (framesInWindow > windowFrames / 2) closeWindow()
        val out = values.copyOf(count)
        if (count == 0) return out
        val sorted = out.clone()
        sorted.sort()
        // The heavy moments of the song are near 1, but never from less than a real bass: a song with
        // hardly any low notes stays weak instead of being made to feel heavy.
        val reference = maxOf(MIN_REFERENCE, sorted[minOf(count - 1, (count * 0.95f).toInt())])
        for (i in 0 until count) out[i] = minOf(1f, out[i] / reference)
        return out
    }

    companion object {
        /** One value of the envelope covers this much of the song. */
        const val WINDOW_MS = 50
        /** Notes below this pitch count as bass, in Hz. Two filters in a row, so voices and guitars stay out. */
        const val CUTOFF_HZ = 200f
        /** The bass loudness that counts as fully heavy, at least (about what ordinary music has). */
        const val MIN_REFERENCE = 0.08f

        /** Bass lighter than this (0 to 1, compared with the heaviest moments of the song) gives no buzz. */
        const val FLOOR = 0.12f
        /** From this much bass up, the buzz is the strongest there is and has no gaps. */
        const val HEAVY = 0.8f
        /** The weakest and the strongest buzz, as Android amplitudes (1 to 255). */
        const val WEAKEST = 30
        const val STRONGEST = 255
        /** The strongest a buzz can be below [HEAVY]: the last step up is for heavy bass only. */
        private const val BELOW_HEAVY = 230
        /** How much of its strength a steady bass keeps, when it is not a new beat. */
        private const val STEADY = 0.55f
        /** The buzz starts this early, because a phone's motor needs a moment to get going. */
        const val LEAD_MS = 40

        /**
         * How strong the buzz at window `i` should be, from 0 (none) to 255. It follows the bass:
         * a light bass gives a gentle buzz, a medium bass a firmer one, and heavy bass the full buzz.
         * A new beat (the bass has just risen) gets the full strength for its level; a bass that only
         * stays where it was gets a softer buzz, so that a steady bass line does not drone.
         */
        @JvmStatic
        fun strengthAt(env: FloatArray?, i: Int): Int {
            if (env == null || i < 0 || i >= env.size) return 0
            val e = env[i]
            if (e < FLOOR) return 0
            if (e >= HEAVY) return STRONGEST
            val level = (e - FLOOR) / (HEAVY - FLOOR)
            var strength = WEAKEST + (BELOW_HEAVY - WEAKEST) * level
            var before = 0f
            var n = 0
            for (k in maxOf(0, i - 6) until i) {
                before += env[k]
                n++
            }
            val average = if (n == 0) 0f else before / n
            val beat = e > average * 1.2f + 0.03f
            if (!beat) strength *= STEADY
            return Math.round(maxOf(0f, minOf(STRONGEST.toFloat(), strength)))
        }

        /**
         * How long one buzz lasts: short for a gentle one, and longer than a window for the strongest,
         * so that heavy bass runs on without a gap, "complete".
         */
        @JvmStatic
        fun durationMs(strength: Int): Int = when {
            strength >= 230 -> WINDOW_MS + 30
            strength >= 150 -> 55
            strength >= 80 -> 40
            else -> 25
        }
    }
}
