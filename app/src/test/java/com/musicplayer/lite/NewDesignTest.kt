package com.musicplayer.lite

import android.app.Activity
import android.app.Application
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.ImageView
import android.widget.ListView
import android.widget.RadioGroup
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
 * The New design (iOS Liquid Glass look) and the choice between it and Classic: the setting, the
 * four tabs, the slim bars, the blue accent, rounder shapes, and the playing screen that is
 * chosen on its own.
 */
@RunWith(RobolectricTestRunner::class)
class NewDesignTest {
    private lateinit var app: Application
    private lateinit var prefs: Prefs

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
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

    // ---- the setting -------------------------------------------------------------------------------

    @Test
    fun classicIsTheDefaultForTheAppAndForThePlayingScreen() {
        assertEquals(Design.CLASSIC, prefs.design())
        assertEquals(Design.CLASSIC, prefs.playerDesign())
        assertFalse(Design.isNew(app))
        assertFalse(Design.playerNew(app))
    }

    @Test
    fun settingsOffersBothDesignsAndSavesTheChoices() {
        val a = open(SettingsActivity::class.java).get()
        val app = a.findViewById<RadioGroup>(R.id.design_group)
        val player = a.findViewById<RadioGroup>(R.id.player_design_group)
        assertEquals(R.id.design_classic, app.checkedRadioButtonId)
        assertEquals(R.id.player_design_classic, player.checkedRadioButtonId)

        app.check(R.id.design_new)
        assertEquals(Design.NEW, prefs.design())
        assertEquals("the playing screen is chosen on its own", Design.CLASSIC, prefs.playerDesign())

        val b = open(SettingsActivity::class.java).get()
        b.findViewById<RadioGroup>(R.id.player_design_group).check(R.id.player_design_new)
        assertEquals(Design.NEW, prefs.playerDesign())
        assertEquals(Design.NEW, prefs.design())
    }

    @Test
    fun changingTheDesignRebuildsAnOpenScreen() {
        val c = open(LibraryActivity::class.java)
        assertNotNull(c.get().findViewById(R.id.tab_artists))
        val before = Appearance.signature(c.get())
        prefs.setDesign(Design.NEW)
        assertTrue("an open screen can tell that the look changed", Appearance.signature(c.get()) != before)
    }

    @Test
    fun theNewDesignIsAlwaysGlassEvenWithTheClassicSwitchOff() {
        prefs.setGlass(false)
        assertFalse(Appearance.glass(app))
        prefs.setDesign(Design.NEW)
        assertTrue(Appearance.glass(app))
    }

    // ---- the library ---------------------------------------------------------------------------------

    @Test
    fun classicKeepsAllFiveTabs() {
        val a = open(LibraryActivity::class.java).get()
        for (id in intArrayOf(R.id.tab_songs, R.id.tab_folders, R.id.tab_albums, R.id.tab_artists, R.id.tab_favorites)) {
            assertNotNull(a.findViewById(id))
        }
    }

    @Test
    fun theNewDesignHasFourTabsAndNoArtists() {
        prefs.setDesign(Design.NEW)
        val a = open(LibraryActivity::class.java).get()
        for (id in intArrayOf(R.id.tab_songs, R.id.tab_folders, R.id.tab_albums, R.id.tab_favorites)) {
            assertNotNull(a.findViewById(id))
        }
        assertNull(a.findViewById(R.id.tab_artists))
        assertNull("the search button is in the top pill, not next to the mini player", a.findViewById(R.id.btn_search_round))
    }

    @Test
    fun aSavedArtistsTabOpensSongsInTheNewDesign() {
        prefs.setLastTab(3)   // Artists
        prefs.setDesign(Design.NEW)
        val a = open(LibraryActivity::class.java).get()
        assertTrue(a.findViewById<View>(R.id.tab_songs).isSelected)
        assertEquals("Songs", a.findViewById<TextView>(R.id.title).text.toString())
    }

    @Test
    fun everyNewTabOpensItsList() {
        prefs.setDesign(Design.NEW)
        val a = open(LibraryActivity::class.java).get()
        for (id in intArrayOf(R.id.tab_folders, R.id.tab_albums, R.id.tab_favorites, R.id.tab_songs)) {
            a.findViewById<View>(id).performClick()
            TestMedia.idle()
            assertTrue(a.findViewById<View>(id).isSelected)
        }
    }

    @Test
    fun theNewTabBarIsASlimGlassCapsuleWithAPillOnTheChosenTab() {
        prefs.setDesign(Design.NEW)
        val a = open(LibraryActivity::class.java).get()
        val tabs = a.findViewById<View>(R.id.tabs)
        assertTrue(tabs.background is GlassDrawable)
        val songs = a.findViewById<View>(R.id.tab_songs)
        songs.isSelected = true
        assertTrue("the chosen tab is a rounded pill", songs.background.current is GradientDrawable)
        val dp = a.resources.displayMetrics.density
        assertEquals(46f * dp, songs.layoutParams.height.toFloat(), 0.5f)
    }

    @Test
    fun theNewMiniPlayerIsASlimerCapsule() {
        val classic = open(LibraryActivity::class.java)
        val classicProgress = classic.get().findViewById<View>(R.id.mini_progress)
        assertEquals(View.VISIBLE, classicProgress.visibility)
        classic.pause().stop().destroy()

        prefs.setDesign(Design.NEW)
        val a = open(LibraryActivity::class.java).get()
        val mini = a.findViewById<View>(R.id.mini)
        assertEquals(View.VISIBLE, mini.visibility)
        assertEquals(View.GONE, a.findViewById<View>(R.id.mini_progress).visibility)
        assertTrue(a.findViewById<View>(R.id.mini_body).background is GlassDrawable)
        assertFalse(a.findViewById<TextView>(R.id.mini_title).text.toString().isEmpty())
    }

    @Test
    fun theAccentIsBlueInTheNewDesignAndPlainInClassic() {
        val classic = open(LibraryActivity::class.java).get()
        assertEquals(classic.getColor(R.color.text_primary), Design.accent(classic))   // buttons are white or black
        prefs.setDesign(Design.NEW)
        val a = open(LibraryActivity::class.java).get()
        assertEquals(a.getColor(R.color.n_accent), Design.accent(a))
        val songsTab = a.findViewById<TextView>(R.id.tab_songs)
        assertEquals("the chosen tab is blue", a.getColor(R.color.n_accent),
            songsTab.textColors.getColorForState(intArrayOf(android.R.attr.state_selected), 0))
        assertEquals("the others are plain white or black", a.getColor(R.color.text_primary),
            songsTab.textColors.defaultColor)
    }

    @Test
    fun foldersGetTheTwoLayerIconInTheNewDesign() {
        prefs.setDesign(Design.NEW)
        val a = open(LibraryActivity::class.java).get()
        a.findViewById<View>(R.id.tab_folders).performClick()
        TestMedia.idle()
        val list = a.findViewById<ListView>(R.id.list)
        var sawFolder = false
        for (i in 0 until list.adapter.count) {
            val row = list.adapter.getItem(i) as RowAdapter.Row
            if (row.type != RowAdapter.FOLDER) continue
            val v = list.adapter.getView(i, null, list)
            val art = v.findViewById<ImageView>(R.id.row_art)
            assertNotNull(art.imageTintList)
            assertEquals("one plain colour, not the accent",
                a.getColor(R.color.text_primary), art.imageTintList!!.defaultColor)
            sawFolder = true
        }
        assertTrue(sawFolder)
    }

    @Test
    fun everyOtherScreenOpensInTheNewDesignInBothLooks() {
        for (mode in intArrayOf(Appearance.DARK, Appearance.LIGHT)) {
            prefs.setThemeMode(mode)
            prefs.setDesign(Design.NEW)
            prefs.setPlayerDesign(Design.NEW)
            val screens = arrayOf<Class<out Activity>>(LibraryActivity::class.java, PlayerActivity::class.java,
                QueueActivity::class.java, EqualizerActivity::class.java, SettingsActivity::class.java)
            for (screen in screens) {
                val c = open(screen)
                assertNotNull(c.get().findViewById(android.R.id.content))
                c.pause().stop().destroy()
            }
        }
    }

    // ---- the playing screen -----------------------------------------------------------------------------

    @Test
    fun theNewPlayingScreenShowsTheVolumeEvenWhereClassicHidesIt() {
        val classic = open(PlayerActivity::class.java).get()
        assertEquals("a small phone: Classic hides the volume", View.GONE,
            classic.findViewById<View>(R.id.np_volume_row).visibility)

        prefs.setPlayerDesign(Design.NEW)
        val a = open(PlayerActivity::class.java).get()
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.np_volume_row).visibility)
        assertNotNull(a.findViewById(R.id.np_volume))
    }

    @Test
    fun thePlayingScreenIsChosenOnItsOwn() {
        prefs.setDesign(Design.NEW)   // the app is New, the playing screen stays Classic
        val a = open(PlayerActivity::class.java).get()
        assertEquals(View.GONE, a.findViewById<View>(R.id.np_volume_row).visibility)

        prefs.setDesign(Design.CLASSIC)
        prefs.setPlayerDesign(Design.NEW)   // the other way round
        val b = open(PlayerActivity::class.java).get()
        assertEquals(View.VISIBLE, b.findViewById<View>(R.id.np_volume_row).visibility)
        val lib = open(LibraryActivity::class.java).get()
        assertNotNull("the library is still Classic", lib.findViewById(R.id.tab_artists))
    }

    @Test
    fun theNewPlayingScreenHasGlassHeartAndMoreButtons() {
        prefs.setPlayerDesign(Design.NEW)
        val a = open(PlayerActivity::class.java).get()
        assertTrue(a.findViewById<View>(R.id.np_fav).background is GlassDrawable)
        assertTrue(a.findViewById<View>(R.id.np_more).background is GlassDrawable)
        a.findViewById<View>(R.id.np_fav).performClick()   // still the same heart
        assertFalse("tapping the heart still saves the favorite", prefs.favorites().isEmpty())
    }

    // ---- the car ----------------------------------------------------------------------------------------------

    @Test
    @Config(qualifiers = "w900dp-h500dp-land")
    fun theNewCarScreenHasARoundedPlayerPanelFourTabsAndTheVolume() {
        prefs.setDesign(Design.NEW)
        prefs.setPlayerDesign(Design.NEW)
        val a = open(LibraryActivity::class.java).get()
        assertNull("the player is always on screen", a.findViewById(R.id.mini))
        assertNotNull(a.findViewById(R.id.np))
        assertNull(a.findViewById(R.id.tab_artists))
        assertNotNull(a.findViewById(R.id.tab_favorites))
        assertEquals("the volume is shown in a car in the New playing screen", View.VISIBLE,
            a.findViewById<View>(R.id.np_volume_row).visibility)
        val panel = a.findViewById<View>(R.id.np).parent as View
        assertTrue("a rounded glass card", panel.background is GlassDrawable)
    }

    @Test
    @Config(qualifiers = "w900dp-h500dp-land")
    fun theClassicCarScreenIsUnchanged() {
        val a = open(LibraryActivity::class.java).get()
        assertNotNull(a.findViewById(R.id.tab_artists))
        assertEquals("a car has its own volume knob in Classic", View.GONE,
            a.findViewById<View>(R.id.np_volume_row).visibility)
    }

    // ---- the redesigned Settings ----------------------------------------------------------------------------

    @Test
    fun theNewSettingsHasEveryChoiceOfTheClassicOneExceptTheGlassSwitch() {
        val classic = open(SettingsActivity::class.java).get()
        assertNotNull(classic.findViewById(R.id.row_glass))
        prefs.setDesign(Design.NEW)
        val a = open(SettingsActivity::class.java).get()
        assertNull("the New design is always glass, so there is no switch for it", a.findViewById(R.id.row_glass))
        for (id in intArrayOf(R.id.design_group, R.id.player_design_group, R.id.theme_group, R.id.clarity_group,
            R.id.row_ambient, R.id.bg_group, R.id.bar_style_group, R.id.row_vibrate, R.id.row_vibrate_playing,
            R.id.row_cover_tap, R.id.row_show_all, R.id.row_scan, R.id.row_version, R.id.row_auto,
            R.id.upd_action, R.id.about_text, R.id.about_source, R.id.settings_scroll)) {
            assertNotNull("missing in the New settings: " + a.resources.getResourceEntryName(id), a.findViewById(id))
        }
    }

    @Test
    fun theNewSettingsChoicesStillWork() {
        prefs.setDesign(Design.NEW)
        val a = open(SettingsActivity::class.java).get()
        a.findViewById<RadioGroup>(R.id.clarity_group).check(R.id.clarity_frosted)
        assertEquals(2, prefs.glassClarity())
        val b = open(SettingsActivity::class.java).get()
        b.findViewById<RadioGroup>(R.id.theme_group).check(R.id.theme_dark)
        assertEquals(Appearance.DARK, prefs.themeMode())
        val c = open(SettingsActivity::class.java).get()
        c.findViewById<BarStylePicker>(R.id.bar_style_group).tile(EqBarsView.STYLE_NONE).performClick()
        assertEquals(EqBarsView.STYLE_NONE, prefs.barStyle())
        val d = open(SettingsActivity::class.java).get()
        d.findViewById<View>(R.id.row_vibrate).performClick()   // a whole row is a switch
        assertFalse(prefs.vibrate())
    }

    @Test
    fun theNewSettingsOpensInBothLooksAndBothSizes() {
        prefs.setDesign(Design.NEW)
        for (mode in intArrayOf(Appearance.DARK, Appearance.LIGHT)) {
            prefs.setThemeMode(mode)
            val c = open(SettingsActivity::class.java)
            assertNotNull(c.get().findViewById(R.id.settings_scroll))
            c.pause().stop().destroy()
        }
    }
}
