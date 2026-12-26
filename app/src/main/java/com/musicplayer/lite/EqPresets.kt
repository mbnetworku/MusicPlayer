package com.musicplayer.lite

import kotlin.math.ln
import kotlin.math.max

/**
 * Equalizer presets. Each preset is a gain curve at five reference frequencies;
 * it is interpolated (on a log-frequency axis) onto whatever bands the device
 * equalizer offers, so presets work on 5-band and 10-band hardware alike.
 */
object EqPresets {
    @JvmField
    val NAMES = intArrayOf(
        R.string.preset_flat,
        R.string.preset_bass,
        R.string.preset_treble,
        R.string.preset_vocal,
        R.string.preset_rock,
        R.string.preset_pop,
        R.string.preset_jazz,
        R.string.preset_classical,
        R.string.preset_dance,
        R.string.preset_hiphop,
        R.string.preset_car,
        R.string.preset_acoustic,
        R.string.preset_electronic,
        R.string.preset_rnb,
        R.string.preset_latin,
        R.string.preset_deep_bass,
        R.string.preset_party,
        R.string.preset_piano,
        R.string.preset_podcast,
        R.string.preset_night,
    )

    @JvmField
    val COUNT = NAMES.size

    private val REF_HZ = doubleArrayOf(60.0, 230.0, 910.0, 3600.0, 14000.0)

    /** dB at 60 Hz, 230 Hz, 910 Hz, 3.6 kHz and 14 kHz. */
    private val GAINS = arrayOf(
        floatArrayOf(0f, 0f, 0f, 0f, 0f),     // flat
        floatArrayOf(6f, 4f, 1f, 0f, 0f),     // bass boost
        floatArrayOf(0f, 0f, 0f, 4f, 6f),     // treble boost
        floatArrayOf(-2f, 0f, 3f, 4f, 1f),    // vocal
        floatArrayOf(5f, 3f, -1f, 3f, 5f),    // rock
        floatArrayOf(-1f, 2f, 4f, 2f, -1f),   // pop
        floatArrayOf(3f, 2f, -1f, 1f, 3f),    // jazz
        floatArrayOf(3f, 2f, -1f, 2f, 3f),    // classical
        floatArrayOf(6f, 3f, 0f, 2f, 4f),     // dance
        floatArrayOf(5f, 4f, 0f, 1f, 3f),     // hip-hop
        floatArrayOf(5f, 2f, -1f, 2f, 5f),    // car: lifts bass and treble over road noise
        floatArrayOf(4f, 2f, 1f, 3f, 2f),     // acoustic
        floatArrayOf(5f, 2f, -2f, 2f, 5f),    // electronic
        floatArrayOf(3f, 6f, 1f, 2f, 3f),     // R&B
        floatArrayOf(4f, 1f, -1f, 2f, 5f),    // Latin
        floatArrayOf(9f, 6f, 1f, 0f, 0f),     // deep bass
        floatArrayOf(7f, 4f, 0f, 3f, 6f),     // party
        floatArrayOf(2f, 0f, 1f, 4f, 2f),     // piano
        floatArrayOf(-4f, -1f, 4f, 3f, -1f),  // podcast: speech forward
        floatArrayOf(-4f, -1f, 2f, 1f, -3f),  // night: softer lows and highs
    )

    /**
     * @param centerMilliHz band centres as reported by the platform equalizer
     * @return one level in millibels per band, whole-dB steps, clamped to the range
     */
    @JvmStatic
    fun levelsFor(preset: Int, centerMilliHz: IntArray, minMb: Int, maxMb: Int): IntArray {
        val out = IntArray(centerMilliHz.size)
        if (preset < 0 || preset >= GAINS.size) return out
        for (b in out.indices) {
            val hz = max(20.0, centerMilliHz[b] / 1000.0)
            val db = Math.round(interpolate(hz, GAINS[preset]))
            out[b] = Fmt.clamp((db * 100).toInt(), minMb, maxMb)
        }
        return out
    }

    private fun interpolate(hz: Double, g: FloatArray): Double {
        if (hz <= REF_HZ[0]) return g[0].toDouble()
        val last = REF_HZ.size - 1
        if (hz >= REF_HZ[last]) return g[last].toDouble()
        for (i in 0 until last) {
            if (hz <= REF_HZ[i + 1]) {
                val t = (ln(hz) - ln(REF_HZ[i])) / (ln(REF_HZ[i + 1]) - ln(REF_HZ[i]))
                return g[i] + t * (g[i + 1] - g[i])
            }
        }
        return 0.0
    }
}
