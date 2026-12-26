package com.musicplayer.lite

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.widget.RadioGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The text and the buttons take their size from the device: bigger in a car, normal on a TV and a phone. */
@RunWith(RobolectricTestRunner::class)
class TextSizeTest {
    private lateinit var app: Application

    /** A few songs to show, and no choice made yet. */
    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        TestMedia.idle()
    }

    /** The configuration of a screen after the app's own size was put in. */
    private fun sized(): Configuration = Appearance.wrap(app).resources.configuration

    /** Opens the song screen and hands it over laid out at the real size of the screen. */
    private fun openLibrary(check: (LibraryActivity) -> Unit) {
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        check(c.get())
        c.pause().stop().destroy()
    }

    @Test
    fun everyScreenGetsItsOwnAutomaticSize() {
        assertEquals("a 7 inch car radio", 1.4f, TextSize.fit(1024, 600, false, TextSize.AUTOMATIC).zoom, 0.01f)
        assertEquals("a small car radio grows as far as it has room", 1.2f, TextSize.fit(800, 480, false, TextSize.AUTOMATIC).zoom, 0.01f)
        assertEquals("no room to grow", 1f, TextSize.fit(682, 400, false, TextSize.AUTOMATIC).zoom, 0.01f)
        assertEquals("an upright car screen", 1.4f, TextSize.fit(600, 1024, false, TextSize.AUTOMATIC).zoom, 0.01f)
        assertEquals("a TV", TextSize.Fit(1f, 1f), TextSize.fit(960, 540, true, TextSize.AUTOMATIC))
        assertEquals("a phone", TextSize.Fit(1f, 1f), TextSize.fit(411, 891, false, TextSize.AUTOMATIC))
        assertEquals("a phone on its side", TextSize.Fit(1f, 1f), TextSize.fit(891, 380, false, TextSize.AUTOMATIC))
    }

    @Test
    fun eachChoiceIsBiggerThanTheOneBefore() {
        for (screen in listOf(1024 to 600, 800 to 480, 682 to 400, 960 to 540, 411 to 891, 891 to 380)) {
            val sizes = listOf(TextSize.NORMAL, TextSize.LARGE, TextSize.LARGEST).map {
                val f = TextSize.fit(screen.first, screen.second, false, it)
                f.zoom * f.font
            }
            assertEquals("$screen", 1f, sizes[0], 0.01f)
            assertTrue("$screen: Large is bigger than Normal", sizes[1] > sizes[0])
            assertTrue("$screen: Largest is not smaller than Large", sizes[2] >= sizes[1])
        }
    }

    @Test
    @Config(qualifiers = "w1024dp-h600dp-land-mdpi")
    fun aCarScreenShowsBiggerTextAndKeepsTheTwoPanels() {
        assertEquals(1.4f * app.resources.configuration.densityDpi, sized().densityDpi.toFloat(), 1f)
        openLibrary { a ->
            assertNotNull("the player is beside the songs", a.findViewById<View>(R.id.btn_front_eq))
            val title = a.resources.getDimension(R.dimen.text_row_title)
            assertEquals("song titles are 1.4 times as big", 1.4f * 13f, title, 0.6f)
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun aTvKeepsTheNormalSizeUnlessAnotherIsChosen() {
        val modes = app.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        shadowOf(modes).setCurrentModeType(Configuration.UI_MODE_TYPE_TELEVISION)
        val before = app.resources.configuration.densityDpi
        assertEquals(before, sized().densityDpi)
        Prefs.get(app).setTextSize(TextSize.LARGE)
        assertTrue(sized().densityDpi > before)
        assertTrue("the wide layout still fits", sized().screenWidthDp >= 640 && sized().screenHeightDp >= 400)
    }

    @Test
    fun aPhoneFollowsItsOwnTextSize() {
        RuntimeEnvironment.setFontScale(1.15f)
        assertEquals(1.15f, sized().fontScale, 0.001f)
        Prefs.get(app).setTextSize(TextSize.LARGE)
        assertEquals("the choice comes on top of the phone's own size", 1.15f * 1.15f, sized().fontScale, 0.001f)
        RuntimeEnvironment.setFontScale(1.8f)
        assertEquals("very big text from the phone is never made smaller", 1.8f, sized().fontScale, 0.001f)
    }

    @Test
    fun choosingASizeInSettingsIsKept() {
        val c = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().visible()
        val group = c.get().findViewById<RadioGroup>(R.id.text_size_group)
        assertEquals(R.id.text_auto, group.checkedRadioButtonId)
        val before = Appearance.signature(app)
        group.check(R.id.text_largest)
        assertEquals(TextSize.LARGEST, Prefs.get(app).textSize())
        assertTrue("open screens notice the change", Appearance.signature(app) != before)
        assertTrue("the screen is drawn again", c.get().isFinishing)
    }

    /** On a small car radio the player's buttons keep icons that can be seen, and the round play button is whole. */
    @Test
    @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    fun thePlayerButtonsAreNotTinyOnASmallCarScreen() {
        openLibrary { a ->
            val density = a.resources.displayMetrics.density
            for (id in intArrayOf(R.id.np_shuffle, R.id.np_prev, R.id.np_next, R.id.np_repeat)) {
                val b = a.findViewById<View>(id)
                val icon = (b.width - b.paddingLeft - b.paddingRight) / density
                assertTrue("${a.resources.getResourceEntryName(id)}: its icon is $icon dp wide", icon >= 18)
            }
            val play = a.findViewById<View>(R.id.np_play)
            assertTrue("the play button is not cut", play.left >= 0 && play.right <= (play.parent as View).width)
        }
    }

    /** On the smallest car radio, in the largest size, no name in the tab bar is cut off. */
    @Test
    @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    fun theTabNamesFitInTheLargestSize() {
        Prefs.get(app).setTextSize(TextSize.LARGEST)
        openLibrary { a ->
            for (id in intArrayOf(R.id.tab_songs, R.id.tab_folders, R.id.tab_albums, R.id.tab_favorites)) {
                val tab = a.findViewById<TextView>(id)
                assertEquals("${tab.text} is on one line", 1, tab.lineCount)
                assertEquals("${tab.text} is not cut", 0, tab.layout.getEllipsisCount(0))
                val name = tab.layout.getLineWidth(0)
                val room = tab.width - tab.compoundPaddingLeft - tab.compoundPaddingRight
                assertTrue("${tab.text}: needs $name px, has $room px", name <= room + 1)
                assertTrue("${tab.text}: the name is ${tab.layout.height} px tall in ${tab.height} px", tab.layout.height <= tab.height)
            }
        }
    }
}
