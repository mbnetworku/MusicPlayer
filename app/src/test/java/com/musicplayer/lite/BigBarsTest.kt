package com.musicplayer.lite

import android.app.Application
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The big bars over the cover on the Now Playing screen: thin, many, and shaped like a music spectrum. */
@RunWith(RobolectricTestRunner::class)
class BigBarsTest {
    private lateinit var app: Application
    private lateinit var track: Track

    private class Recorder : Canvas() {
        val bars = ArrayList<RectF>()

        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            bars.add(RectF(rect))
        }
    }

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        Prefs.get(app).setGlass(false)   // these sizes were worked out for the flat look: the glass look is shorter
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        track = library.tracks()[0]
    }

    /** Opens the screen, shows the song as playing and lays the screen out at [w] x [h] pixels. */
    private fun bigBarsOnPlayer(w: Int, h: Int, frame: Long, playing: Boolean): List<RectF> {
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible()
        val a = c.get()
        val np = a.findViewById<NowPlayingView>(R.id.np)
        np.render(track, playing, 0, 1000, false, PlayQueue.REPEAT_OFF)
        val bars = a.findViewById<EqBarsView>(R.id.np_bars)
        bars.setFrameTime(frame)
        layOut(a.findViewById(android.R.id.content), w, h)
        val canvas = Recorder()
        bars.draw(canvas)
        c.pause().stop().destroy()
        return canvas.bars
    }

    @Test
    fun manyThinBarsStandOnTheCoverLikeASpectrum() {
        val bars = bigBarsOnPlayer(360, 640, 500, true)
        val wanted = app.resources.getInteger(R.integer.np_bars)
        assertEquals("one bar for each of the $wanted", wanted, bars.size)
        assertEquals(48, bars.size)

        val first = bars[0]
        val second = bars[1]
        assertEquals(
            "bars and gaps are about as wide as each other: the pitch is " + (second.left - first.left),
            1.9f, (second.left - first.left) / first.width(), 0.02f,
        )
        assertTrue("thin: " + first.width(), first.width() < 6f)
        val spread = bars[47].right - first.left
        assertTrue("across the whole cover: $spread", spread > 180 && spread < 360)
    }

    @Test
    fun theOwnMotionIsTallAtTheBassEndAndShortAtTheTrebleEnd() {
        val bars = bigBarsOnPlayer(360, 640, 500, true)
        var bass = 0f
        var treble = 0f
        for (i in 0 until 16) bass += bars[i].height()
        for (i in 32 until 48) treble += bars[i].height()
        assertTrue("bass $bass against treble $treble", bass > treble * 1.8f)
        val tallest = bars.maxOf { it.height() }
        assertTrue("tall: $tallest", tallest > 60f)
    }

    /** Floating draws half as many bars, twice as wide, so that the caps can be seen from a car seat. */
    @Test
    fun theFloatingBarsAreWiderSoTheirCapsCanBeSeen() {
        val thin = bigBarsOnPlayer(360, 640, 500, true)
        Prefs.get(app).setBarStyle(EqBarsView.STYLE_FLOATING)
        val shapes = bigBarsOnPlayer(360, 640, 500, true)
        assertEquals("a bar and a cap for each of 24", 48, shapes.size)
        assertTrue("wider: " + shapes[0].width(), shapes[0].width() > thin[0].width() * 1.9f)
        assertEquals("as far to the right as before", thin.last().right, shapes.last().right, 0.5f)
        assertEquals("a small view keeps its bars", 4, EqBarsView.countFor(EqBarsView.STYLE_FLOATING, 4))
    }

    @Test
    fun pausedTheBarsRestLow() {
        val bars = bigBarsOnPlayer(360, 640, 500, false)
        for (bar in bars) assertTrue("resting bar " + bar.height(), bar.height() < 40f)
    }

    @Test
    @Config(qualifiers = "w900dp-h500dp-land")
    fun aCarScreenHasEvenMoreBars() {
        val bars = bigBarsOnPlayerInSplit(1280, 720)
        assertEquals(56, bars.size)
    }

    /** In the car layout the player is part of the library screen. */
    private fun bigBarsOnPlayerInSplit(w: Int, h: Int): List<RectF> {
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        val a = c.get()
        val np = a.findViewById<NowPlayingView>(R.id.np)
        np.render(track, true, 0, 1000, false, PlayQueue.REPEAT_OFF)
        val bars = a.findViewById<EqBarsView>(R.id.np_bars)
        bars.setFrameTime(500)
        layOut(a.findViewById(android.R.id.content), w, h)
        val canvas = Recorder()
        bars.draw(canvas)
        c.pause().stop().destroy()
        return canvas.bars
    }

    @Test
    fun theFadeBehindTheBarsIsTallEnoughForThem() {
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible()
        val bars = c.get().findViewById<View>(R.id.np_bars)
        val res = c.get().resources
        assertEquals(res.getDimension(R.dimen.np_bars_height).toInt(), (160 * res.displayMetrics.density).toInt())
        assertNotNull("a real backdrop", bars.background)
        c.pause().stop().destroy()
    }

    private companion object {
        fun layOut(content: View, w: Int, h: Int) {
            content.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            content.layout(0, 0, w, h)
        }
    }
}
