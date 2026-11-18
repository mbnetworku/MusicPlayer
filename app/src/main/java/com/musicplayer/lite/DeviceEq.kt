package com.musicplayer.lite

import android.media.audiofx.Equalizer

/**
 * The Android equalizer of the whole device (the "output mix", audio session 0), as far as the
 * device lets an app see and change it. Many devices and Android versions block it, and an
 * effect like this only lives while the app that created it keeps it open, so everything here
 * is best effort: [open] returns null when the device says no.
 */
class DeviceEq private constructor(private val backend: Backend) {
    /** The few things we need from an equalizer, so tests can supply a fake one. */
    interface Backend {
        fun bands(): Int

        /** {minimum, maximum} band level in millibels. */
        fun range(): IntArray

        fun center(band: Int): Int

        fun enabled(): Boolean

        fun level(band: Int): Int

        /** Index of the device's current preset, or -1. */
        fun preset(): Int

        fun presetName(index: Int): String?

        /** Whether this app may change the equalizer (another app may hold control). */
        fun hasControl(): Boolean

        fun setEnabled(on: Boolean)

        fun setLevel(band: Int, millibels: Int)

        fun release()
    }

    fun interface Opener {
        /** Returns the equalizer, or null when the device does not offer it. May throw on devices that refuse. */
        fun open(): Backend?
    }

    /** What was read from the device. */
    class State(
        @JvmField val enabled: Boolean,
        @JvmField val levels: IntArray,
        @JvmField val preset: Int,
        @JvmField val presetName: String,
        @JvmField val control: Boolean,
    )

    fun bandCount(): Int = backend.bands()

    fun hasControl(): Boolean =
        try {
            backend.hasControl()
        } catch (e: RuntimeException) {
            false
        }

    /** Reads the live state, or null if the engine does not answer. */
    fun read(): State? =
        try {
            val n = backend.bands()
            val levels = IntArray(n)
            for (i in 0 until n) levels[i] = backend.level(i)
            val preset = backend.preset()
            val name = if (preset >= 0) backend.presetName(preset) else ""
            State(backend.enabled(), levels, preset, name ?: "", backend.hasControl())
        } catch (e: RuntimeException) {
            null
        }

    /** Applies an on/off state and band levels. Returns false if the device did not accept them. */
    fun write(enabled: Boolean, levels: IntArray): Boolean =
        try {
            if (!backend.hasControl()) {
                false
            } else {
                val n = minOf(levels.size, backend.bands())
                for (i in 0 until n) backend.setLevel(i, levels[i])
                backend.setEnabled(enabled)
                true
            }
        } catch (e: RuntimeException) {
            false
        }

    fun setLevel(band: Int, millibels: Int): Boolean =
        try {
            if (!backend.hasControl()) {
                false
            } else {
                backend.setLevel(band, millibels)
                true
            }
        } catch (e: RuntimeException) {
            false
        }

    fun release() {
        try {
            backend.release()
        } catch (ignored: RuntimeException) {
            // Already gone.
        }
    }

    companion object {
        /** Opens the platform's equalizer on the output mix. */
        @JvmField
        val PLATFORM = Opener {
            object : Backend {
                private val eq = Equalizer(0, 0)

                override fun bands(): Int = eq.numberOfBands.toInt()

                override fun range(): IntArray {
                    val r = eq.bandLevelRange
                    return intArrayOf(r[0].toInt(), r[1].toInt())
                }

                override fun center(band: Int): Int = eq.getCenterFreq(band.toShort())

                override fun enabled(): Boolean = eq.enabled

                override fun level(band: Int): Int = eq.getBandLevel(band.toShort()).toInt()

                override fun preset(): Int = eq.currentPreset.toInt()

                override fun presetName(index: Int): String? = eq.getPresetName(index.toShort())

                override fun hasControl(): Boolean = eq.hasControl()

                override fun setEnabled(on: Boolean) {
                    eq.enabled = on
                }

                override fun setLevel(band: Int, millibels: Int) {
                    eq.setBandLevel(band.toShort(), millibels.toShort())
                }

                override fun release() {
                    eq.release()
                }
            }
        }

        /** Opens the device equalizer, or returns null if there is none or the device refuses. */
        @JvmStatic
        fun open(opener: Opener): DeviceEq? =
            try {
                val b = opener.open()
                if (b == null || b.bands() <= 0) {
                    b?.release()
                    null
                } else {
                    DeviceEq(b)
                }
            } catch (e: RuntimeException) {
                null
            } catch (e: LinkageError) {
                null
            }
    }
}
