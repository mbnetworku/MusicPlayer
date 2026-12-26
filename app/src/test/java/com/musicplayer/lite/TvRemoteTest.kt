package com.musicplayer.lite

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.view.KeyEvent
import android.view.View
import android.widget.ListView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowInstrumentation

/** Moving through the song list with the remote of a TV. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land")
class TvRemoteTest {
    private lateinit var activity: LibraryActivity
    private lateinit var list: ListView

    /** Opens the library on a TV, with the songs of the fake library. */
    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        val modes = app.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        shadowOf(modes).currentModeType = Configuration.UI_MODE_TYPE_TELEVISION
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false)
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        activity = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible().get()
        TestMedia.idle()
        list = activity.findViewById(R.id.list)
    }

    /** Presses and lets go of a button of the remote. */
    private fun press(code: Int) {
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        TestMedia.idle()
    }

    @Test
    fun upFromTheFirstSongReachesPlayAllAndDownGoesBack() {
        assertTrue("the list has the remote", list.isFocused)
        val first = list.selectedItemPosition
        assertTrue("a song is chosen, not the title block", first > 0)

        press(KeyEvent.KEYCODE_DPAD_UP)
        val play = activity.findViewById<View>(R.id.hdr_play)
        assertTrue("Play all has the remote", play.isFocused)

        // Laying the screen out again must not take the remote away from the button.
        list.requestLayout()
        TestMedia.idle()
        assertTrue("and keeps it", play.isFocused)

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertFalse(play.isFocused)
        assertTrue("the list has the remote again", list.isFocused)
        assertEquals("on the first song", first, list.selectedItemPosition)
    }
}
