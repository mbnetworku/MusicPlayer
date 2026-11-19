package com.musicplayer.lite

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The ambient background drifts while the screen is in use and stands still otherwise. */
@RunWith(RobolectricTestRunner::class)
class AmbientDriftTest {
    @Test
    fun theBackdropDriftsOnlyWhileTheScreenIsResumed() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        Prefs.get(app).setGlass(true)
        Prefs.get(app).setGlassBackground(Appearance.BG_COVER)
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        val d = c.get().window.decorView.background
        assertTrue("the window shows the ambient backdrop", d is BackdropDrawable)
        assertTrue("it drifts while in use", (d as BackdropDrawable).isDrifting())
        c.pause()
        assertFalse("it stands still when the screen is paused", d.isDrifting())
        c.stop().destroy()
    }

    @Test
    fun aPlainBlackOrWhitePageHasNothingToDrift() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        Prefs.get(app).setGlass(true)
        Prefs.get(app).setGlassBackground(Appearance.BG_PLAIN)
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        assertFalse(c.get().window.decorView.background is BackdropDrawable)
        c.pause().stop().destroy()
    }
}
