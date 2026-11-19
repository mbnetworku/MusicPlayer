package com.musicplayer.lite

import android.app.Activity
import android.app.Application
import android.view.View
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * The car head unit and tablet landscape layouts are separate files from the phone ones, so they
 * need their own look: the player next to the list, with the heart and the moving bars.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w900dp-h500dp-land")
class CarLayoutTest {
    private lateinit var app: Application
    private lateinit var service: PlaybackService

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        service.playQueue(library.tracks(), 0, false)
        TestMedia.idle()
    }

    private fun openLibrary(): ActivityController<LibraryActivity> {
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        return c
    }

    @Test
    fun theListIsCompactOnACarScreenButStillEasyToTap() {
        // The owner asked for smaller icons and rows on the car screen so more of the list fits.
        val r = app.resources
        val dp = r.displayMetrics.density
        assertTrue("rows are short", r.getDimension(R.dimen.row_height) <= 60 * dp)
        assertTrue("the folder and cover pictures are small", r.getDimension(R.dimen.row_art) <= 44 * dp)
        assertTrue("Play all and Shuffle are slim", r.getDimension(R.dimen.pill_height) <= 40 * dp)
        assertTrue("the title bar is slim", r.getDimension(R.dimen.topbar_height) <= 52 * dp)
        assertTrue("buttons stay big enough for a finger", r.getDimension(R.dimen.pill_height) >= 40 * dp)
        assertTrue(r.getDimension(R.dimen.icon_btn) >= 48 * dp)
        assertTrue(r.getDimension(R.dimen.row_height) >= 48 * dp)
    }

    @Test
    fun theFoldersTabCountsEveryFileLikeItsList() {
        val c = openLibrary()
        val a = c.get()
        a.findViewById<View>(R.id.tab_folders).performClick()
        TestMedia.idle()
        val files = Library.get(app).tracks().size
        val sub = a.findViewById<TextView>(R.id.subtitle).text.toString()
        assertTrue(sub, sub.startsWith("$files songs"))
        c.pause().stop().destroy()
    }

    @Test
    fun thePlayerSitsNextToTheListWithTheHeartAndTheBars() {
        val c = openLibrary()
        val a = c.get()
        assertNull("the car layout has no mini player: the player is always on screen", a.findViewById(R.id.mini))
        assertNotNull(a.findViewById(R.id.np))

        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.np_fav).visibility)
        val over = a.findViewById<EqBarsView>(R.id.np_bars)
        assertEquals(View.VISIBLE, over.visibility)
        assertTrue(over.isPlaying())
        assertTrue("moving on a car screen too", over.isRunning())
        assertTrue(a.findViewById<EqBarsView>(R.id.btn_eq).isPlaying())
        c.pause().stop().destroy()
    }

    @Test
    fun theBarsOverTheCoverAreExactlyAsWideAsTheCover() {
        val c = openLibrary()
        val a = c.get()
        // A landscape panel is wider than the square cover that fits it: the bars must not make the
        // cover's box wider than the cover.
        val content = a.findViewById<View>(android.R.id.content)
        content.measure(
            View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, 1280, 720)
        val art = a.findViewById<View>(R.id.np_art)
        val bars = a.findViewById<View>(R.id.np_bars)
        assertTrue("the cover is laid out", art.width > 0)
        assertEquals(art.width, bars.width)
        assertEquals("and it is a square", art.width, art.height)
        c.pause().stop().destroy()
    }

    @Test
    fun allFiveTabsAreThere() {
        val c = openLibrary()
        val a = c.get()
        assertEquals(5, a.findViewById<LinearLayout>(R.id.tabs).childCount)
        a.findViewById<View>(R.id.tab_favorites).performClick()
        assertEquals("Favorites", a.findViewById<TextView>(R.id.title).text.toString())
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.empty).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun theHeartInThePlayerPanelFillsTheFavoritesTab() {
        val c = openLibrary()
        val a = c.get()
        a.findViewById<View>(R.id.tab_favorites).performClick()
        a.findViewById<View>(R.id.np_fav).performClick()
        assertTrue(Favorites.get(app).contains(service.currentTrack()))

        val list = a.findViewById<ListView>(R.id.list)
        assertEquals("the tab updates by itself", 2, list.adapter.count)
        assertEquals(service.currentTrack()!!.title, (list.adapter.getItem(1) as RowAdapter.Row).title)

        a.findViewById<View>(R.id.np_fav).performClick()
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.empty).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun pausingStopsTheBarsOnTheCarScreen() {
        val c = openLibrary()
        val a = c.get()
        val over = a.findViewById<EqBarsView>(R.id.np_bars)
        service.togglePlayPause()
        TestMedia.idle()
        assertFalse(over.isPlaying())
        c.pause().stop().destroy()
    }

    @Test
    fun theEqualizerScreenHasItsBarsInTheCarLayoutToo() {
        val c = Robolectric.buildActivity(EqualizerActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        val bars = c.get().findViewById<EqBarsView?>(R.id.eq_bars)
        assertNotNull("this layout is a separate file", bars)
        assertTrue(bars!!.isPlaying())
        c.pause().stop().destroy()
    }

    @Test
    fun everyOtherScreenOpensInTheCarLayout() {
        val screens: List<Class<out Activity>> = listOf(QueueActivity::class.java, SettingsActivity::class.java)
        for (screen in screens) {
            val c = Robolectric.buildActivity(screen).create().start().resume().visible()
            TestMedia.idle()
            assertNotNull(screen.simpleName, c.get().findViewById(android.R.id.content))
            c.pause().stop().destroy()
        }
    }
}
