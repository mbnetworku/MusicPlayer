package com.musicplayer.lite

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RadioGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The four equalizer designs and the setting that chooses between them. */
@RunWith(RobolectricTestRunner::class)
class BarStyleTest {
    private class Recorder : Canvas() {
        val shapes = ArrayList<RectF>()
        var paths = 0

        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            shapes.add(RectF(rect))
        }

        override fun drawPath(path: Path, paint: Paint) {
            paths++
        }
    }

    private fun draw(style: Int): Recorder {
        val a = Robolectric.buildActivity(Activity::class.java).create().start().resume().visible().get()
        val root = FrameLayout(a)
        a.setContentView(root)
        val v = EqBarsView(a, null)
        root.addView(v, ViewGroup.LayoutParams(200, 100))
        v.measure(
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
        )
        v.layout(0, 0, 200, 100)
        v.setStyle(style)
        val r = Recorder()
        v.draw(r)
        return r
    }

    @Before
    fun setUp() {
        EqBarsView.resetClock()
        Prefs.get(RuntimeEnvironment.getApplication()).setBarStyle(0)
    }

    @Test
    fun barsStandOnTheFloor() {
        val r = draw(EqBarsView.STYLE_BARS)
        assertTrue(r.shapes.size > 3)
        for (s in r.shapes) assertEquals(100f, s.bottom, 0.01f)
    }

    @Test
    fun dotsAreStackedSmallCells() {
        val r = draw(EqBarsView.STYLE_DOTS)
        assertTrue("more shapes than bars: " + r.shapes.size, r.shapes.size > draw(EqBarsView.STYLE_BARS).shapes.size)
        for (s in r.shapes) assertTrue("each dot is small", s.height() < 15f)
    }

    @Test
    fun mirrorBarsGrowFromTheMiddle() {
        val r = draw(EqBarsView.STYLE_MIRROR)
        assertTrue(r.shapes.size > 3)
        for (s in r.shapes) assertEquals(50f, (s.top + s.bottom) / 2f, 0.01f)
    }

    @Test
    fun theWaveIsOneFilledShape() {
        val r = draw(EqBarsView.STYLE_WAVE)
        assertEquals(1, r.paths)
        assertEquals(0, r.shapes.size)
    }

    @Test
    fun defaultIsBarsAndTheChoiceIsKept() {
        val p = Prefs.get(RuntimeEnvironment.getApplication())
        assertEquals(0, p.barStyle())
        p.setBarStyle(2)
        assertEquals(2, p.barStyle())
        p.setBarStyle(99)
        assertEquals("a bad value falls back to bars", 0, p.barStyle())
    }

    @Test
    fun settingsOffersTheDesignsAndSavesTheChoice() {
        val p = Prefs.get(RuntimeEnvironment.getApplication())
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        val g = a.findViewById<RadioGroup>(R.id.bar_style_group)
        assertEquals(5, g.childCount)   // bars, dots, mirror, wave and none
        assertEquals(R.id.bar_style_bars, g.checkedRadioButtonId)
        g.check(R.id.bar_style_dots)
        assertEquals(1, p.barStyle())
        g.check(R.id.bar_style_wave)
        assertEquals(3, p.barStyle())
    }
}
