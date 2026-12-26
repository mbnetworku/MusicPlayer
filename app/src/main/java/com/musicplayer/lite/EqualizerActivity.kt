package com.musicplayer.lite

import android.animation.AnimatorInflater
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.function.IntConsumer
import java.util.function.IntFunction

/** Equalizer: presets, a band slider per frequency, bass boost, surround and volume boost. */
class EqualizerActivity : BoundActivity(), EqSliderView.Listener {

    /** A label, a slider and a value readout for one sound effect. */
    private inner class EffectRow(rowId: Int, labelRes: Int, max: Int, onChange: IntConsumer, val format: IntFunction<String>) {
        val root: View = findViewById(rowId)
        val seek: SeekBar = root.findViewById(R.id.fx_seek)
        val value: TextView = root.findViewById(R.id.fx_value)

        init {
            root.findViewById<TextView>(R.id.fx_label).setText(labelRes)
            seek.max = max
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    value.text = format.apply(progress)
                    if (fromUser) {
                        ensureOn()
                        onChange.accept(progress)
                    }
                }

                override fun onStartTrackingTouch(bar: SeekBar) {}

                override fun onStopTrackingTouch(bar: SeekBar) {
                    fx?.commit()
                }
            })
        }

        fun set(v: Int) {
            seek.setProgress(v, Motion.on(seek))
            value.text = format.apply(v)
        }
    }

    private var fx: EffectsController? = null
    private var built = false
    private var syncing = false

    private lateinit var toggle: Switch
    private lateinit var content: View
    private lateinit var unavailable: TextView
    private lateinit var presetRow: ViewGroup
    private lateinit var bandRow: LinearLayout
    private lateinit var curve: EqCurveView
    private var bars: EqBarsView? = null
    private val sliders = ArrayList<EqSliderView>()
    private val bandValues = ArrayList<TextView>()
    private val chips = ArrayList<TextView>()
    private lateinit var bassRow: EffectRow
    private lateinit var virtRow: EffectRow
    private lateinit var loudRow: EffectRow
    private var deviceStatus: TextView? = null
    private lateinit var deviceControl: Switch
    private lateinit var deviceRead: View

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_equalizer)
        prepareWindow()
        toggle = findViewById(R.id.eq_switch)
        content = findViewById(R.id.eq_content)
        unavailable = findViewById(R.id.eq_unavailable)
        presetRow = findViewById(R.id.eq_presets)
        bandRow = findViewById(R.id.eq_bands)
        curve = findViewById(R.id.eq_curve)
        bars = findViewById(R.id.eq_bars)
        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }
    }

    override fun onServiceReady() {
        if (built) return
        built = true
        fx = service!!.effects()
        build()
    }

    override fun onStop() {
        fx?.commit()
        super.onStop()
    }

    override fun onPlaybackUpdated() {
        val s = service
        if (s != null) bars?.setPlaying(s.isPlaying())
    }

    /**
     * The moving bars may reach as high as the sliders say: a flat equalizer keeps them a little
     * below the top, a boosted band lets its bars reach it, a cut band keeps them low. An equalizer
     * that is off changes nothing, so its bars are flat.
     */
    private fun updateBars() {
        val b = bars ?: return
        val f = fx ?: return
        if (!f.hasEq()) {
            b.setEnvelope(null)
            return
        }
        val levels = IntArray(f.bandCount())
        if (f.isEnabled()) {
            for (i in levels.indices) levels[i] = f.level(i)
        }
        b.setEnvelope(EqBarsView.envelopeFromLevels(levels, f.minLevel(), f.maxLevel()))
    }

    private fun build() {
        val fx = this.fx!!
        val hasEq = fx.hasEq()
        val anything = hasEq || fx.hasBass() || fx.hasVirtualizer() || fx.hasLoudness()
        unavailable.visibility = if (hasEq) View.GONE else View.VISIBLE
        content.visibility = if (anything) View.VISIBLE else View.GONE
        toggle.isEnabled = anything

        // Presets, curve and bands only exist when the device has an equalizer.
        val presetHolder: View = presetRow.parent as? HorizontalScrollView ?: presetRow
        presetHolder.visibility = if (hasEq) View.VISIBLE else View.GONE
        curve.visibility = if (hasEq) View.VISIBLE else View.GONE
        bandRow.visibility = if (hasEq) View.VISIBLE else View.GONE

        if (hasEq) {
            for (i in 0 until EqPresets.COUNT) {
                val preset = i
                chips.add(addChip(getString(EqPresets.NAMES[i])) {
                    ensureOn()
                    fx.usePreset(preset)
                    syncFromFx()
                })
            }
            chips.add(addChip(getString(R.string.eq_custom), null))

            val inflater = LayoutInflater.from(this)
            for (b in 0 until fx.bandCount()) {
                val col = inflater.inflate(R.layout.item_eq_band, bandRow, false)
                val slider = col.findViewById<EqSliderView>(R.id.band_slider)
                val value = col.findViewById<TextView>(R.id.band_value)
                val freq = col.findViewById<TextView>(R.id.band_freq)
                freq.text = Fmt.freq(fx.centerFreq(b))
                slider.setRange(fx.minLevel(), fx.maxLevel())
                slider.tag = b
                slider.contentDescription = freq.text
                slider.setListener(this)
                bandRow.addView(col)
                sliders.add(slider)
                bandValues.add(value)
            }
        }

        bassRow = EffectRow(R.id.fx_bass, R.string.eq_bass, EffectsController.STRENGTH_MAX,
            { v -> fx.setBass(v) }, { v -> (v / 10).toString() + "%" })
        virtRow = EffectRow(R.id.fx_virt, R.string.eq_virtualizer, EffectsController.STRENGTH_MAX,
            { v -> fx.setVirtualizer(v) }, { v -> (v / 10).toString() + "%" })
        loudRow = EffectRow(R.id.fx_loud, R.string.eq_loudness, EffectsController.LOUDNESS_MAX,
            { v -> fx.setLoudness(v) }, { v -> Fmt.db(v) })
        bassRow.root.visibility = if (fx.hasBass()) View.VISIBLE else View.GONE
        virtRow.root.visibility = if (fx.hasVirtualizer()) View.VISIBLE else View.GONE
        loudRow.root.visibility = if (fx.hasLoudness()) View.VISIBLE else View.GONE

        toggle.setOnCheckedChangeListener { _, on ->
            if (syncing) return@setOnCheckedChangeListener
            fx.setEnabled(on)
            applyEnabledState()
        }
        findViewById<View>(R.id.eq_reset).setOnClickListener {
            fx.reset()
            syncFromFx()
        }

        val panel = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, service!!.audioSession())
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        val system = findViewById<View>(R.id.eq_system)
        if (panel.resolveActivity(packageManager) != null) {
            system.setOnClickListener { startActivity(panel) }
        } else {
            system.visibility = View.GONE
        }
        bindDevice()
        syncFromFx()
    }

    // ---- the equalizer of the whole device ----------------------------------------------------------

    private fun bindDevice() {
        val fx = this.fx!!
        deviceStatus = findViewById(R.id.eq_dev_status)
        deviceRead = findViewById(R.id.eq_dev_read)
        deviceControl = SettingsActivity.setupRow(
            findViewById(R.id.eq_device), R.id.row_eq_device,
            R.string.eq_dev_control, R.string.eq_dev_control_sub, true,
        )
        deviceControl.setOnCheckedChangeListener { b, on ->
            if (syncing) return@setOnCheckedChangeListener
            if (!fx.setDeviceMode(on)) {
                syncing = true
                b.isChecked = !on
                syncing = false
                toast(R.string.eq_dev_refused)
            }
            syncFromFx()
            refreshDevice()
        }
        deviceRead.setOnClickListener {
            if (fx.adoptDevice()) {
                toast(R.string.eq_dev_copied)
                syncFromFx()
            } else {
                toast(R.string.eq_dev_read_failed)
            }
            refreshDevice()
        }
        refreshDevice()
    }

    /** Shows what the device's own equalizer says and what can be done about it. */
    private fun refreshDevice() {
        val fx = this.fx ?: return
        val status = deviceStatus ?: return
        val s = fx.deviceState()
        val text: String = if (fx.isDeviceMode()) {
            getString(R.string.eq_dev_controlling)
        } else if (s == null) {
            getString(R.string.eq_dev_unavailable)
        } else {
            val named = s.presetName.isNotEmpty()
            val base = if (s.enabled) {
                if (named) getString(R.string.eq_dev_on_preset, s.presetName) else getString(R.string.eq_dev_on)
            } else {
                if (named) getString(R.string.eq_dev_off_preset, s.presetName) else getString(R.string.eq_dev_off)
            }
            if (s.control) base else base + " " + getString(R.string.eq_dev_read_only)
        }
        status.text = text
        syncing = true
        deviceControl.isChecked = fx.isDeviceMode()
        syncing = false
        deviceControl.isEnabled = fx.isDeviceMode() || (s != null && s.control)
        deviceRead.isEnabled = s != null && fx.hasEq()
        deviceRead.alpha = if (deviceRead.isEnabled) 1f else 0.5f
    }

    override fun onResume() {
        super.onResume()
        // Back from the system's own sound settings: the device equalizer may have changed.
        refreshDevice()
    }

    private fun addChip(text: String, onClick: View.OnClickListener?): TextView {
        val chip = TextView(this)
        chip.text = text
        chip.setTextColor(getColorStateList(R.color.chip_text))
        chip.textSize = 14f
        chip.gravity = Gravity.CENTER
        chip.background = if (Appearance.glass(this)) Glass.chip(this) else getDrawable(R.drawable.bg_chip)
        chip.setPadding(dp(14), 0, dp(14), 0)
        chip.stateListAnimator = AnimatorInflater.loadStateListAnimator(this, R.animator.press)
        if (onClick != null) chip.setOnClickListener(onClick)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            resources.getDimensionPixelSize(R.dimen.eq_chip_height),
        )
        lp.marginEnd = dp(8)
        lp.bottomMargin = dp(8)
        presetRow.addView(chip, lp)
        return chip
    }

    private fun dp(v: Int): Int = Math.round(v * resources.displayMetrics.density)

    /** Touching a preset or an effect turns the equalizer on. */
    private fun ensureOn() {
        val fx = this.fx ?: return
        if (!fx.isEnabled()) {
            fx.setEnabled(true)
            syncing = true
            toggle.isChecked = true
            syncing = false
            applyEnabledState()
        }
    }

    private fun syncFromFx() {
        val fx = this.fx ?: return
        syncing = true
        toggle.isChecked = fx.isEnabled()
        syncing = false
        if (fx.hasEq()) {
            val levels = IntArray(fx.bandCount())
            for (b in levels.indices) {
                levels[b] = fx.level(b)
                sliders[b].setLevel(levels[b], true)
                bandValues[b].text = Fmt.db(levels[b])
            }
            curve.setData(levels, fx.minLevel(), fx.maxLevel(), true)
            val selected = if (fx.preset() >= 0) fx.preset() else EqPresets.COUNT
            for (i in chips.indices) chips[i].isSelected = i == selected
            revealChip(chips[selected])
        }
        bassRow.set(fx.bass())
        virtRow.set(fx.virtualizer())
        loudRow.set(fx.loudness())
        applyEnabledState()
    }

    /** Scrolls the preset row (phone layout) so the chosen preset is not hidden off-screen. */
    private fun revealChip(chip: TextView) {
        val scroller = presetRow.parent as? HorizontalScrollView ?: return
        scroller.post {
            if (chip.left < scroller.scrollX || chip.right > scroller.scrollX + scroller.width) {
                scroller.smoothScrollTo(maxOf(0, chip.left - dp(24)), 0)
            }
        }
    }

    private fun applyEnabledState() {
        val on = fx?.isEnabled() ?: return
        for (s in sliders) s.isEnabled = on
        curve.setActive(on)
        Motion.fadeTo(bandRow, if (on) 1f else 0.5f)
        Motion.fadeTo(curve, if (on) 1f else 0.7f)
        updateBars()
    }

    // ---- EqSliderView.Listener ------------------------------------------------------------------------

    override fun onLevelChanged(slider: EqSliderView, millibels: Int) {
        val fx = this.fx ?: return
        val band = slider.tag as Int
        fx.setBand(band, millibels)
        bandValues[band].text = Fmt.db(millibels)
        val levels = IntArray(fx.bandCount())
        for (b in levels.indices) levels[b] = fx.level(b)
        curve.setData(levels, fx.minLevel(), fx.maxLevel())
        for (i in chips.indices) chips[i].isSelected = i == EqPresets.COUNT
        updateBars()
    }

    override fun onDragEnd(slider: EqSliderView) {
        fx?.commit()
    }
}
