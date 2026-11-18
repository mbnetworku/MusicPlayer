package com.musicplayer.lite

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer

/**
 * The equalizer and sound effects, attached to the player's audio session so they
 * only affect this app's audio and survive track changes. Every effect is optional:
 * devices that lack one simply report it as unavailable.
 */
class EffectsController @JvmOverloads constructor(
    ctx: Context,
    audioSession: Int,
    private val deviceOpener: DeviceEq.Opener = DeviceEq.PLATFORM,
) {
    private val prefs: Prefs = Prefs.get(ctx)
    /** The equalizer of the whole device, held open only while we control it. */
    private var device: DeviceEq? = null
    private var eq: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudness: LoudnessEnhancer? = null

    private var bands = 0
    private var minLevel = 0
    private var maxLevel = 0
    private var centers = IntArray(0)
    private var levels = IntArray(0)
    private var preset: Int = prefs.eqPreset()
    private var enabled: Boolean = prefs.eqEnabled()
    private var bass: Int = prefs.bass()
    private var virt: Int = prefs.virtualizer()
    private var loud: Int = prefs.loudness()

    init {
        if (audioSession > 0) create(audioSession)
        initLevels()
        if (prefs.eqDevice()) device = openDevice()
        applyAll()
    }

    /** The device equalizer, if it can be changed and has the same bands as this player's. */
    private fun openDevice(): DeviceEq? {
        val d = DeviceEq.open(deviceOpener) ?: return null
        if (!d.hasControl() || (bands > 0 && d.bandCount() != bands)) {
            d.release()
            return null
        }
        return d
    }

    private fun create(session: Int) {
        var e: Equalizer? = null
        try {
            val made = Equalizer(0, session)
            e = made
            val n = made.numberOfBands.toInt()
            val range = made.bandLevelRange
            val c = IntArray(n)
            for (i in 0 until n) c[i] = made.getCenterFreq(i.toShort())
            bands = n
            minLevel = range[0].toInt()
            maxLevel = range[1].toInt()
            centers = c
            eq = made
        } catch (ex: RuntimeException) {
            e?.release()
            eq = null
            bands = 0
        }
        try {
            val b = BassBoost(0, session)
            if (b.strengthSupported) bassBoost = b else b.release()
        } catch (ignored: RuntimeException) {
            bassBoost = null
        }
        try {
            val v = Virtualizer(0, session)
            if (v.strengthSupported) virtualizer = v else v.release()
        } catch (ignored: RuntimeException) {
            virtualizer = null
        }
        loudness = try {
            LoudnessEnhancer(session)
        } catch (ignored: RuntimeException) {
            null
        }
    }

    private fun initLevels() {
        levels = IntArray(bands)
        if (bands == 0) return
        val saved = prefs.eqLevels()
        if (saved != null && saved.size == bands) {
            for (i in 0 until bands) levels[i] = Fmt.clamp(saved[i], minLevel, maxLevel)
        } else {
            if (preset < 0) preset = 0
            levels = EqPresets.levelsFor(preset, centers, minLevel, maxLevel)
        }
    }

    // ---- state for the UI ------------------------------------------------------

    fun hasEq(): Boolean = eq != null && bands > 0

    fun bandCount(): Int = bands

    fun minLevel(): Int = minLevel

    fun maxLevel(): Int = maxLevel

    fun centerFreq(band: Int): Int = centers[band]

    fun level(band: Int): Int = levels[band]

    /** Index into [EqPresets], or -1 when the curve was edited by hand. */
    fun preset(): Int = preset

    fun isEnabled(): Boolean = enabled

    fun hasBass(): Boolean = bassBoost != null

    fun hasVirtualizer(): Boolean = virtualizer != null

    fun hasLoudness(): Boolean = loudness != null

    fun bass(): Int = bass

    fun virtualizer(): Int = virt

    fun loudness(): Int = loud

    // ---- the equalizer of the whole device --------------------------------------

    /** True while the sliders change the whole device's equalizer instead of this player's. */
    fun isDeviceMode(): Boolean = device != null

    /**
     * What the device's own equalizer says right now (on or off, which preset, the band levels),
     * or null when the device does not let this app look. Does not change anything.
     */
    fun deviceState(): DeviceEq.State? {
        device?.let { return it.read() }
        val probe = DeviceEq.open(deviceOpener) ?: return null
        try {
            return probe.read()
        } finally {
            probe.release()
        }
    }

    /**
     * Starts or stops controlling the whole device's equalizer. Returns false if the device does
     * not allow it, in which case nothing changes.
     */
    fun setDeviceMode(on: Boolean): Boolean {
        if (on == (device != null)) return true
        if (on) {
            val d = openDevice() ?: return false
            device = d
            prefs.setEqDevice(true)
        } else {
            device?.release()
            device = null
            prefs.setEqDevice(false)
        }
        applyEq()
        return true
    }

    /** Copies the device equalizer's on/off state and curve into this player's equalizer. */
    fun adoptDevice(): Boolean {
        val s = deviceState()
        if (s == null || s.levels.size != bands || bands == 0) return false
        for (i in 0 until bands) levels[i] = Fmt.clamp(s.levels[i], minLevel, maxLevel)
        preset = -1
        enabled = s.enabled
        prefs.setEqEnabled(enabled)
        applyEq()
        commit()
        return true
    }

    // ---- changes -----------------------------------------------------------------

    fun setEnabled(on: Boolean) {
        enabled = on
        prefs.setEqEnabled(on)
        applyAll()
    }

    /** Live change while a slider is dragged. Call [commit] when it is released. */
    fun setBand(band: Int, level: Int) {
        if (band < 0 || band >= bands) return
        levels[band] = Fmt.clamp(level, minLevel, maxLevel)
        preset = -1
        val d = device
        val e = eq
        if (d != null) {
            d.setLevel(band, levels[band])
        } else if (e != null) {
            try {
                e.setBandLevel(band.toShort(), levels[band].toShort())
            } catch (ignored: RuntimeException) {
                // The audio server may have restarted; the next applyAll() recovers.
            }
        }
    }

    fun usePreset(index: Int) {
        if (bands == 0) return
        preset = index
        levels = EqPresets.levelsFor(index, centers, minLevel, maxLevel)
        applyEq()
        commit()
    }

    fun setBass(strength: Int) {
        bass = Fmt.clamp(strength, 0, STRENGTH_MAX)
        applyBass()
    }

    fun setVirtualizer(strength: Int) {
        virt = Fmt.clamp(strength, 0, STRENGTH_MAX)
        applyVirtualizer()
    }

    fun setLoudness(millibels: Int) {
        loud = Fmt.clamp(millibels, 0, LOUDNESS_MAX)
        applyLoudness()
    }

    fun reset() {
        bass = 0
        virt = 0
        loud = 0
        if (bands > 0) {
            preset = 0
            levels = EqPresets.levelsFor(0, centers, minLevel, maxLevel)
        }
        applyAll()
        commit()
    }

    fun commit() {
        if (bands > 0) prefs.setEq(preset, levels)
        prefs.setEffects(bass, virt, loud)
    }

    fun release() {
        commit()
        device?.release()
        device = null
        eq?.release()
        bassBoost?.release()
        virtualizer?.release()
        loudness?.release()
        eq = null
        bassBoost = null
        virtualizer = null
        loudness = null
    }

    // ---- applying to the audio session -----------------------------------------

    private fun applyAll() {
        applyEq()
        applyBass()
        applyVirtualizer()
        applyLoudness()
    }

    private fun applyEq() {
        val d = device
        val e = eq
        if (d != null) {
            // The whole device's equalizer is in charge; this player's own one stays out of the way
            // so the sound is not shaped twice.
            d.write(enabled, levels)
            if (e != null) {
                try {
                    e.enabled = false
                } catch (ignored: RuntimeException) {
                    // Effect engine unavailable right now.
                }
            }
            return
        }
        if (e == null) return
        try {
            for (i in 0 until bands) e.setBandLevel(i.toShort(), levels[i].toShort())
            e.enabled = enabled
        } catch (ignored: RuntimeException) {
            // Effect engine unavailable right now.
        }
    }

    private fun applyBass() {
        val b = bassBoost ?: return
        try {
            b.setStrength(bass.toShort())
            b.enabled = enabled && bass > 0
        } catch (ignored: RuntimeException) {
            // Ignore: not supported on this device.
        }
    }

    private fun applyVirtualizer() {
        val v = virtualizer ?: return
        try {
            v.setStrength(virt.toShort())
            v.enabled = enabled && virt > 0
        } catch (ignored: RuntimeException) {
            // Ignore: not supported on this device.
        }
    }

    private fun applyLoudness() {
        val l = loudness ?: return
        try {
            l.setTargetGain(loud)
            l.enabled = enabled && loud > 0
        } catch (ignored: RuntimeException) {
            // Ignore: not supported on this device.
        }
    }

    companion object {
        const val STRENGTH_MAX = 1000
        /** Volume boost range in millibels (0 to 12 dB). */
        const val LOUDNESS_MAX = 1200
    }
}
