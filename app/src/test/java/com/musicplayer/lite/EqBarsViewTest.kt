package com.musicplayer.lite

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

/** The moving equalizer bars: the motion, when the shared clock runs, and what gets drawn. */
@RunWith(RobolectricTestRunner::class)
class EqBarsViewTest {

    /** Remembers the bars that were drawn (the test runtime does not draw real pixels). */
    private class Recorder : Canvas() {
        val bars = ArrayList<RectF>()

        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            bars.add(RectF(rect))
        }
    }

    private lateinit var controller: ActivityController<Activity>
    private lateinit var activity: Activity
    private lateinit var root: FrameLayout

    @Before
    fun setUp() {
        EqBarsView.resetClock()
        controller = Robolectric.buildActivity(Activity::class.java).create().start().resume().visible()
        activity = controller.get()
        root = FrameLayout(activity)
        activity.setContentView(root)
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        EqBarsView.resetClock()
    }

    private fun add(): EqBarsView {
        val v = EqBarsView(activity, null)
        root.addView(v, ViewGroup.LayoutParams(W, H))
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
        return v
    }

    // ---- the motion -----------------------------------------------------------------------------

    @Test
    fun everyBarMovesAlotButStaysInsideTheView() {
        for (bar in 0 until 24) {
            var low = 1f
            var high = 0f
            var t = 0L
            while (t < 6000) {
                val w = EqBarsView.wave(bar, t)
                assertTrue("wave $w", w >= 0f && w <= 1f)
                low = min(low, w)
                high = max(high, w)
                t += 11
            }
            assertTrue("bar " + bar + " swings " + (high - low), high - low > 0.5f)
        }
    }

    @Test
    fun neighbouringBarsDoNotMoveInStep() {
        var apart = 0f
        var samples = 0
        var t = 0L
        while (t < 5000) {
            apart += abs(EqBarsView.wave(0, t) - EqBarsView.wave(1, t))
            samples++
            t += 13
        }
        assertTrue("average gap " + apart / samples, apart / samples > 0.1f)
    }

    @Test
    fun restingBarsStandStillAtDifferentHeights() {
        val first = FloatArray(4)
        for (bar in 0 until 4) {
            first[bar] = EqBarsView.height(bar, 0L, 0f)
            assertEquals("rest does not depend on the time", first[bar], EqBarsView.height(bar, 7777L, 0f), 0f)
            assertTrue(first[bar] > 0.1f && first[bar] < 0.6f)
        }
        assertTrue("not all the same height", first[0] != first[1] && first[1] != first[2])
    }

    @Test
    fun movingBarsStayBetweenTheLowestAndTheTop() {
        for (bar in 0 until 24) {
            var t = 0L
            while (t < 4000) {
                val h = EqBarsView.height(bar, t, 1f)
                assertTrue("height $h", h >= 0.18f - 1e-6f && h <= 1f + 1e-6f)
                t += 17
            }
        }
    }

    @Test
    fun inBetweenIsHalfwayFromRestToMoving() {
        for (bar in 0 until 8) {
            val rest = EqBarsView.height(bar, 1234L, 0f)
            val moving = EqBarsView.height(bar, 1234L, 1f)
            assertEquals((rest + moving) / 2f, EqBarsView.height(bar, 1234L, 0.5f), 1e-5f)
        }
    }

    @Test
    fun anEnvelopeIsStretchedAcrossTheBars() {
        assertEquals("no envelope: nothing held back", 1f, EqBarsView.envelopeAt(null, 3, 8), 0f)
        val e = floatArrayOf(0.2f, 1f)
        val expected = floatArrayOf(0.2f, 0.4f, 0.6f, 0.8f, 1f)
        for (i in 0 until 5) assertEquals(expected[i], EqBarsView.envelopeAt(e, i, 5), 1e-5f)
        assertEquals("one value holds for every bar", 0.5f, EqBarsView.envelopeAt(floatArrayOf(0.5f), 2, 6), 0f)
        assertEquals("a single bar takes the first value", 0.3f, EqBarsView.envelopeAt(floatArrayOf(0.3f, 0.9f), 0, 1), 0f)
        val three = floatArrayOf(0f, 1f, 0f)
        assertEquals(1f, EqBarsView.envelopeAt(three, 2, 5), 1e-5f)
    }

    @Test
    fun equalizerLevelsBecomeBarLimits() {
        // Five bands from -1500 to +1500 millibels: a cut, flat, flat, a small boost, the top boost.
        val env = EqBarsView.envelopeFromLevels(intArrayOf(-1500, 0, 0, 750, 1500), -1500, 1500)
        assertEquals(EqBarsView.ENVELOPE_MIN, env[0], 1e-5f)
        assertEquals("flat sits halfway", EqBarsView.ENVELOPE_MIN + (1f - EqBarsView.ENVELOPE_MIN) * 0.5f, env[1], 1e-5f)
        assertEquals(env[1], env[2], 0f)
        assertTrue(env[3] > env[2])
        assertEquals(1f, env[4], 1e-5f)
        // Out-of-range levels are held at the ends.
        val clamped = EqBarsView.envelopeFromLevels(intArrayOf(-9000, 9000), -1500, 1500)
        assertEquals(EqBarsView.ENVELOPE_MIN, clamped[0], 1e-5f)
        assertEquals(1f, clamped[1], 1e-5f)
        assertEquals(0, EqBarsView.envelopeFromLevels(IntArray(0), -1500, 1500).size)
    }

    // ---- the shared clock -----------------------------------------------------------------------------

    @Test
    fun aNewViewIsAtRestAndCostsNothing() {
        val v = add()
        assertFalse(v.isPlaying())
        assertFalse(v.isRunning())
        assertEquals(0, EqBarsView.runningCount())
    }

    @Test
    fun playingStartsTheClockAndPausingEasesOutThenStopsIt() {
        val v = add()
        v.setPlaying(true)
        assertTrue(v.isRunning())
        assertEquals(1, EqBarsView.runningCount())
        EqBarsView.tickAll(9_000)
        EqBarsView.tickAll(9_300)                 // long enough to be fully moving

        v.setPlaying(false)
        assertTrue("still easing down", v.isRunning())
        EqBarsView.tickAll(9_400)                 // 100 ms after the last frame
        EqBarsView.tickAll(9_500)
        assertTrue("200 ms is not long enough to settle", v.isRunning())
        EqBarsView.tickAll(9_700)
        assertFalse("settled: no more frames needed", v.isRunning())
        assertEquals(0, EqBarsView.runningCount())
    }

    @Test
    fun aMovingViewKeepsTheClockGoing() {
        val v = add()
        v.setPlaying(true)
        var t = 0L
        while (t < 3000) {
            EqBarsView.tickAll(5_000 + t)
            t += 33
        }
        assertTrue(v.isRunning())
    }

    @Test
    fun severalViewsShareOneClock() {
        val a = add()
        val b = add()
        a.setPlaying(true)
        b.setPlaying(true)
        assertEquals(2, EqBarsView.runningCount())
        a.setPlaying(false)
        EqBarsView.tickAll(1_000)
        EqBarsView.tickAll(1_500)
        assertFalse(a.isRunning())
        assertTrue("the other one is still playing", b.isRunning())
    }

    @Test
    fun aHiddenViewDoesNotRunAndRunsAgainWhenShown() {
        val v = add()
        v.setPlaying(true)
        v.visibility = View.GONE
        assertFalse(v.isRunning())
        v.visibility = View.VISIBLE
        assertTrue(v.isRunning())
    }

    @Test
    fun aViewInsideAHiddenParentDoesNotRun() {
        val holder = FrameLayout(activity)
        root.addView(holder)
        val v = EqBarsView(activity, null)
        holder.addView(v, ViewGroup.LayoutParams(W, H))
        v.setPlaying(true)
        assertTrue(v.isRunning())
        holder.visibility = View.GONE
        assertFalse("its parent is hidden, so nobody sees it", v.isRunning())
        holder.visibility = View.VISIBLE
        assertTrue(v.isRunning())
    }

    @Test
    fun aViewThatLeavesTheScreenLeavesTheClock() {
        val v = add()
        v.setPlaying(true)
        root.removeView(v)
        assertFalse(v.isRunning())
        assertEquals("nothing is kept alive by the clock", 0, EqBarsView.runningCount())
        root.addView(v)
        assertTrue(v.isRunning())
    }

    @Test
    fun whenTheSystemAnimationsAreOffTheBarsStandStill() {
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val v = add()
        v.setPlaying(true)
        assertFalse("no clock at all", v.isRunning())
        // A fixed, lively picture instead of motion.
        val bars = draw(v)
        assertEquals(4, bars.size)
        for (i in 0 until 4) {
            val expected = H * EqBarsView.height(i, EqBarsView.STILL_MS, 1f)
            assertEquals(expected, bars[i].height(), 0.5f)
        }
        v.setPlaying(false)
        val rest = H * EqBarsView.height(0, 0L, 0f)
        assertEquals("paused bars rest", rest, draw(v)[0].height(), 0.5f)
    }

    // ---- what is drawn --------------------------------------------------------------------------------

    @Test
    fun restingBarsAreDrawnAtTheirRestingHeightsOnTheBottomLine() {
        val v = add()
        val bars = draw(v)
        assertEquals(4, bars.size)
        for (i in 0 until 4) {
            assertEquals("bars stand on the bottom", H.toFloat(), bars[i].bottom, 0.01f)
            assertEquals(H * EqBarsView.height(i, 0L, 0f), bars[i].height(), 0.5f)
        }
        assertTrue("left to right, without overlap", bars[1].left >= bars[0].right)
        assertTrue(bars[3].right <= W + 0.01f)
        assertEquals("all the same width", bars[0].width(), bars[3].width(), 0.01f)
    }

    @Test
    fun aPlayingFrameIsDrawnAtTheGivenMoment() {
        val v = add()
        v.setPlaying(true)
        v.setFrameTime(1234)
        assertFalse("a still frame does not use the clock", v.isRunning())
        val bars = draw(v)
        for (i in 0 until 4) {
            assertEquals(H * EqBarsView.height(i, 1234L, 1f), bars[i].height(), 0.5f)
        }
        v.setFrameTime(1900)
        val later = draw(v)
        var changed = false
        for (i in 0 until 4) changed = changed or (abs(later[i].height() - bars[i].height()) > 0.5f)
        assertTrue("another moment, another picture", changed)
    }

    @Test
    fun aPinnedMomentIsDrawnByEveryViewWithoutTheClock() {
        val a = add()
        val b = add()
        a.setPlaying(true)
        assertTrue(a.isRunning())
        EqBarsView.pinTime(900)
        assertFalse("pinned views do not use the clock", a.isRunning())
        assertEquals(0, EqBarsView.runningCount())
        b.setPlaying(true)
        assertFalse("and neither do views that start playing later", b.isRunning())
        for (v in arrayOf(a, b)) {
            val bars = draw(v)
            for (i in 0 until 4) assertEquals(H * EqBarsView.height(i, 900L, 1f), bars[i].height(), 0.5f)
        }
        EqBarsView.pinTime(-1)
        val c = add()
        c.setPlaying(true)
        assertTrue("a new view is back on the clock", c.isRunning())
        a.setPlaying(false)
        a.setPlaying(true)
        assertTrue("and so is one that is started again", a.isRunning())
    }

    @Test
    fun anEnvelopeLimitsTheBars() {
        val v = add()
        v.setPlaying(true)
        v.setFrameTime(500)
        val full = draw(v)
        v.setEnvelope(floatArrayOf(0.5f))
        val half = draw(v)
        for (i in 0 until 4) {
            assertEquals(full[i].height() / 2f, half[i].height(), 0.6f)
        }
        assertArrayEquals(floatArrayOf(0.5f), v.envelope(), 0f)
        v.setEnvelope(null)
        assertNull(v.envelope())
    }

    @Test
    fun aBarIsNeverThinnerThanItIsWide() {
        val v = add()
        v.setPlaying(false)
        v.setEnvelope(floatArrayOf(0f))
        for (bar in draw(v)) assertTrue(bar.height() >= bar.width() - 0.01f)
    }

    @Test
    fun paddingKeepsTheBarsInside() {
        val v = add()
        v.setPadding(6, 8, 6, 4)
        for (bar in draw(v)) {
            assertTrue(bar.left >= 6f - 0.01f && bar.right <= W - 6f + 0.01f)
            assertEquals("the bottom padding is respected", H - 4f, bar.bottom, 0.01f)
            assertTrue(bar.top >= 8f - 0.01f)
        }
    }

    @Test
    fun wrappingTheBarsDoesNotTakeAllTheRoomOffered() {
        val v = EqBarsView(activity, null)
        v.measure(View.MeasureSpec.makeMeasureSpec(5000, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(5000, View.MeasureSpec.AT_MOST))
        assertTrue("width " + v.measuredWidth, v.measuredWidth > 0 && v.measuredWidth < 200)
        assertTrue("height " + v.measuredHeight, v.measuredHeight > 0 && v.measuredHeight < 200)
        v.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(70, View.MeasureSpec.EXACTLY))
        assertEquals("an exact size is obeyed", 300, v.measuredWidth)
        assertEquals(70, v.measuredHeight)
        v.setPadding(10, 5, 10, 5)
        v.measure(View.MeasureSpec.makeMeasureSpec(30, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(5000, View.MeasureSpec.AT_MOST))
        assertEquals("never more than offered", 30, v.measuredWidth)
    }

    @Test
    fun anEmptyViewDrawsNothing() {
        val v = EqBarsView(activity, null)
        assertTrue(draw(v).isEmpty())
    }

    private companion object {
        // Narrow and tall, so that the bars are taller than they are wide even when resting.
        const val W = 40
        const val H = 100

        fun draw(v: EqBarsView): List<RectF> {
            val canvas = Recorder()
            v.draw(canvas)
            return canvas.bars
        }
    }
}
