package com.musicplayer.lite

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The designs of the moving bars, the chooser in Settings and the one in the player. */
@RunWith(RobolectricTestRunner::class)
class BarStyleTest {
    private class Recorder : Canvas() {
        val shapes = ArrayList<RectF>()
        /** The strength (alpha) each of the shapes was drawn with. */
        val strengths = ArrayList<Int>()
        /** Circles as the boxes around them. */
        val circles = ArrayList<RectF>()
        var paths = 0

        override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) {
            circles.add(RectF(cx - radius, cy - radius, cx + radius, cy + radius))
        }

        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            shapes.add(RectF(rect))
            strengths.add(maxOf(paint.alpha, Color.alpha(paint.color)))   // the simulated Paint keeps the two apart, the unset one is 0
        }

        override fun drawPath(path: Path, paint: Paint) {
            paths++
        }
    }

    /** Draws one design on a view of 200 x 100, at one moment of the music when `time` is given. */
    private fun draw(style: Int, time: Long = -1L): Recorder {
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
        if (time >= 0) {
            v.setPlaying(true)
            v.setFrameTime(time)
        }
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

    /** Every bar has a cap above it that never touches it, and everything stays inside the view. */
    @Test
    fun floatingBarsHaveACapAboveEachOfThem() {
        for (time in 0L..2000L step 130L) {
            val r = draw(EqBarsView.STYLE_FLOATING, time)
            assertEquals("a bar and a cap for each of the four", 8, r.shapes.size)
            for (i in 0 until 4) {
                val bar = r.shapes[i * 2]
                val cap = r.shapes[i * 2 + 1]
                assertEquals("the bar stands on the floor", 100f, bar.bottom, 0.01f)
                assertTrue("air between them at $time: " + cap.bottom + " and " + bar.top, cap.bottom < bar.top - 1f)
                assertTrue("inside the view", cap.top >= -0.01f)
                assertTrue("the cap is brighter than the bar", r.strengths[i * 2 + 1] > r.strengths[i * 2])
            }
        }
    }

    /** A cap goes up with a jump at once, but comes down slower than the bar under it. */
    @Test
    fun aCapSinksSlowerThanItsBar() {
        var above = 0
        for (time in 1000L..6000L step 20L) {
            val bar = EqBarsView.height(0, time, 1f, 1f)
            val cap = EqBarsView.capHeight(0, time, 1f, 1f)
            assertTrue("never lower than its bar", cap >= bar - 0.0001f)
            if (cap > bar + 0.05f) above++
            val before = EqBarsView.capHeight(0, time - 20, 1f, 1f)
            assertTrue("no sudden drop at $time: $before to $cap", before - cap < 0.06f)
        }
        assertTrue("it floats a good part of the time: $above of 251", above > 80)
        assertEquals("paused, it rests on its bar", EqBarsView.height(0, 0, 0f, 1f), EqBarsView.capHeight(0, 0, 0f, 1f), 0.0001f)
    }

    @Test
    fun bubblesComeInPairsAndStayInside() {
        for (time in 0L..2000L step 130L) {
            val r = draw(EqBarsView.STYLE_BUBBLES, time)
            assertEquals(8, r.circles.size)
            for (c in r.circles) assertTrue("inside: $c", c.top >= -0.01f && c.bottom <= 100.01f)
            for (i in 0 until 4) assertTrue("the small one is above", r.circles[i * 2 + 1].bottom <= r.circles[i * 2].top + 0.01f)
        }
    }

    @Test
    fun glowDrawsAShineAroundEachBeam() {
        val r = draw(EqBarsView.STYLE_GLOW, 640)
        assertEquals(8, r.shapes.size)
        for (i in 0 until 4) {
            assertTrue("the shine is wider", r.shapes[i * 2].width() > r.shapes[i * 2 + 1].width())
            assertTrue("and fainter", r.strengths[i * 2] < r.strengths[i * 2 + 1])
        }
    }

    @Test
    fun reflectShowsAFaintPictureUnderTheWater() {
        val r = draw(EqBarsView.STYLE_REFLECT, 640)
        assertEquals(8, r.shapes.size)
        for (i in 0 until 4) {
            val bar = r.shapes[i * 2]
            val picture = r.shapes[i * 2 + 1]
            assertEquals("all stand on the same waterline", 68f, bar.bottom, 0.01f)
            assertTrue("under it", picture.top > bar.bottom && picture.bottom <= 100.01f)
            assertTrue("shorter and fainter", picture.height() < bar.height() && r.strengths[i * 2 + 1] < r.strengths[i * 2])
        }
    }

    @Test
    fun theLineIsALineOverAVeil() {
        val r = draw(EqBarsView.STYLE_LINE, 640)
        assertEquals(2, r.paths)
        assertEquals(0, r.shapes.size)
    }

    /** The saved numbers must keep their meaning when a design is added. */
    @Test
    fun everyDesignHasItsOwnNumberAndName() {
        assertEquals(10, EqBarsView.STYLES.toSet().size)
        assertEquals((0..9).toList(), EqBarsView.STYLES.sorted())
        assertEquals("None is still 4", 4, EqBarsView.STYLE_NONE)
        assertEquals(10, EqBarsView.STYLES.map { BarStylePicker.nameOf(it) }.toSet().size)
    }

    @Test
    fun defaultIsBarsAndTheChoiceIsKept() {
        val p = Prefs.get(RuntimeEnvironment.getApplication())
        assertEquals(0, p.barStyle())
        p.setBarStyle(2)
        assertEquals(2, p.barStyle())
        for (s in EqBarsView.STYLES) {
            p.setBarStyle(s)
            assertEquals(s, p.barStyle())
        }
        p.setBarStyle(99)
        assertEquals("a bad value falls back to bars", 0, p.barStyle())
    }

    @Test
    fun settingsOffersTheDesignsAndSavesTheChoice() {
        val p = Prefs.get(RuntimeEnvironment.getApplication())
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().get()
        val g = a.findViewById<BarStylePicker>(R.id.bar_style_group)
        assertTrue("the saved one has the ring", g.tile(EqBarsView.STYLE_BARS).isActivated)
        for (s in EqBarsView.STYLES) {
            g.tile(s).performClick()
            assertEquals(s, p.barStyle())
            assertEquals("only one ring", listOf(s), EqBarsView.STYLES.filter { g.tile(it).isActivated })
        }
        val picture = g.tile(EqBarsView.STYLE_FLOATING).findViewById<EqBarsView>(R.id.tile_bars)
        assertFalse("the pictures in Settings stand still", picture.isRunning())
    }
}
