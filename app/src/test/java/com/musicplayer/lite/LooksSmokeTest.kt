package com.musicplayer.lite

import android.app.Activity
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Opens every screen in every look: follow device, light and dark, each flat and as liquid glass over every background. */
@RunWith(RobolectricTestRunner::class)
class LooksSmokeTest {

    @Test
    fun everyScreenOpensInEveryLook() {
        val app = RuntimeEnvironment.getApplication()
        val screens: List<Class<out Activity>> = listOf(
            LibraryActivity::class.java,
            PlayerActivity::class.java,
            QueueActivity::class.java,
            EqualizerActivity::class.java,
            SettingsActivity::class.java,
        )

        var opened = 0
        for (mode in intArrayOf(Appearance.FOLLOW_DEVICE, Appearance.LIGHT, Appearance.DARK)) {
            // Flat, then liquid glass over each kind of background.
            for (background in -1..Appearance.BG_WALLPAPER) {
                val glass = background >= 0
                TestMedia.install(app) // resets the singletons, grants the permission, fakes MediaStore
                FakePlayback.register()
                val prefs = Prefs.get(app)
                prefs.setThemeMode(mode)
                prefs.setGlass(glass)
                if (glass) prefs.setGlassBackground(background)

                val library = Library.get(app)
                library.refresh()
                TestMedia.awaitLibrary(library)
                val service = Robolectric.buildService(PlaybackService::class.java).create().get()
                TestMedia.exposeService(app, service)
                service.playQueue(ArrayList(library.tracks()), 1, false)
                TestMedia.idle()

                for (screen in screens) {
                    val look = "mode=$mode glass=$glass background=$background ${screen.simpleName}"
                    val c = Robolectric.buildActivity(screen).create().start().resume().visible()
                    TestMedia.idle()
                    val a = c.get()
                    assertNotNull(look, a.findViewById(android.R.id.content))

                    // Only the cover backdrop is a window background of its own: a plain page is the theme's
                    // colour, and a picture needs a saved file (there is none in this test).
                    val window = a.window.decorView.background
                    assertEquals(look, background == Appearance.BG_COVER, window is BackdropDrawable)
                    if (screen == LibraryActivity::class.java) {
                        val tabs = a.findViewById<View>(R.id.tabs)
                        assertEquals(look, glass, tabs.background is GlassDrawable)
                    }
                    if (mode == Appearance.LIGHT) assertFalse(look, Appearance.isNight(a))
                    if (mode == Appearance.DARK) assertTrue(look, Appearance.isNight(a))
                    c.pause().stop().destroy()
                    opened++
                }
            }
        }
        assertEquals(75, opened)
    }
}
