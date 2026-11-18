package com.musicplayer.lite

import android.app.Activity
import android.app.Application
import android.view.View
import android.widget.ListView
import android.widget.RadioGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController

/** "None" for the equalizer design: no moving bars anywhere, and the Equalizer button stays. */
@RunWith(RobolectricTestRunner::class)
class NoEqualizerTest {
    private lateinit var app: Application
    private lateinit var prefs: Prefs

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        EqBarsView.resetClock()
        prefs = Prefs.get(app)
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        service.playQueue(ArrayList(library.tracks()), 1, false)
        TestMedia.idle()
    }

    private fun <T : Activity> open(cls: Class<T>): ActivityController<T> {
        val c = Robolectric.buildActivity(cls).create().start().resume().visible()
        TestMedia.idle()
        return c
    }

    @Test
    fun noneIsAFifthChoiceThatIsSaved() {
        prefs.setBarStyle(EqBarsView.STYLE_NONE)
        assertEquals(EqBarsView.STYLE_NONE, prefs.barStyle())
        prefs.setBarStyle(5)
        assertEquals("a bad value still falls back to bars", 0, prefs.barStyle())
    }

    @Test
    fun settingsOffersNoneInBothDesigns() {
        for (design in intArrayOf(Design.CLASSIC, Design.NEW)) {
            prefs.setDesign(design)
            prefs.setBarStyle(0)
            val a = open(SettingsActivity::class.java).get()
            val g = a.findViewById<RadioGroup>(R.id.bar_style_group)
            assertEquals(5, g.childCount)
            g.check(R.id.bar_style_none)
            assertEquals(EqBarsView.STYLE_NONE, prefs.barStyle())
            g.check(R.id.bar_style_wave)
            assertEquals(EqBarsView.STYLE_WAVE, prefs.barStyle())
        }
    }

    @Test
    fun theCoverBarsStayAwayWhilePlaying() {
        prefs.setBarStyle(EqBarsView.STYLE_NONE)
        val a = open(PlayerActivity::class.java).get()
        assertEquals(View.GONE, a.findViewById<View>(R.id.np_bars).visibility)
        a.findViewById<View>(R.id.np_play).performClick()   // pause, then play: still nothing
        TestMedia.idle()
        assertEquals(View.GONE, a.findViewById<View>(R.id.np_bars).visibility)
    }

    @Test
    fun theCoverBarsComeBackWhenTheChoiceIsBars() {
        prefs.setBarStyle(0)
        val a = open(PlayerActivity::class.java).get()
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.np_bars).visibility)
    }

    @Test
    fun theMiniPlayerAndTheCurrentRowHaveNoBars() {
        prefs.setBarStyle(EqBarsView.STYLE_NONE)
        val a = open(LibraryActivity::class.java).get()
        assertEquals(View.GONE, a.findViewById<View>(R.id.mini_bars).visibility)

        val list = a.findViewById<ListView>(R.id.list)
        var sawCurrent = false
        for (i in 0 until list.adapter.count) {
            val row = list.adapter.getItem(i) as RowAdapter.Row
            if (row.type != RowAdapter.TRACK) continue
            val v = list.adapter.getView(i, null, list)
            assertEquals("no bars over any cover", View.GONE, v.findViewById<View>(R.id.row_playing).visibility)
            sawCurrent = true
        }
        assertTrue(sawCurrent)
    }

    @Test
    fun theMiniPlayerAndTheCurrentRowShowBarsWhenTheChoiceIsBars() {
        prefs.setBarStyle(0)
        val a = open(LibraryActivity::class.java).get()
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.mini_bars).visibility)
    }

    @Test
    fun theNewMiniPlayerHasNoBarsEither() {
        prefs.setDesign(Design.NEW)
        prefs.setBarStyle(EqBarsView.STYLE_NONE)
        val a = open(LibraryActivity::class.java).get()
        assertEquals(View.GONE, a.findViewById<View>(R.id.mini_bars).visibility)
    }

    @Test
    fun theEqualizerButtonStaysAndStandsStill() {
        prefs.setBarStyle(EqBarsView.STYLE_NONE)
        val a = open(LibraryActivity::class.java).get()
        val button = a.findViewById<EqBarsView>(R.id.btn_eq)
        assertEquals("the button is still there to open the equalizer", View.VISIBLE, button.visibility)
        button.setPlaying(true)
        assertFalse("it does not move", button.isRunning())
        assertNotNull(a.findViewById(R.id.btn_eq))
    }

    @Test
    fun theEqualizerScreenHidesItsMovingBarsButKeepsTheSliders() {
        prefs.setBarStyle(EqBarsView.STYLE_NONE)
        val a = open(EqualizerActivity::class.java).get()
        assertEquals(View.GONE, a.findViewById<View>(R.id.eq_bars).visibility)
        assertNotNull(a.findViewById(R.id.eq_switch))
    }

    @Test
    fun changingTheChoiceAtRunTimeHidesAndShowsTheBars() {
        prefs.setBarStyle(0)
        val a = open(LibraryActivity::class.java).get()
        val mini = a.findViewById<EqBarsView>(R.id.mini_bars)
        assertEquals(View.VISIBLE, mini.visibility)
        mini.setStyle(EqBarsView.STYLE_NONE)
        assertEquals(View.GONE, mini.visibility)
        mini.visibility = View.VISIBLE
        assertEquals("asking to show it does not help while the choice is None", View.GONE, mini.visibility)
    }
}
