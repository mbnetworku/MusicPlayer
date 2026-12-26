package com.musicplayer.lite

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The ambient background drifts while the screen is in use and music plays, and stands still otherwise. */
@RunWith(RobolectricTestRunner::class)
class AmbientDriftTest {
    @Test
    fun theBackdropDriftsOnlyWhileTheScreenIsInUseAndMusicPlays() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        Prefs.get(app).setGlass(true)
        Prefs.get(app).setGlassBackground(Appearance.BG_COVER)
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        service.playQueue(library.tracks(), 0, false)
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        val d = c.get().window.decorView.background
        assertTrue("the window shows the ambient backdrop", d is BackdropDrawable)
        assertTrue("it drifts while the music plays", (d as BackdropDrawable).isDrifting())
        service.togglePlayPause()
        TestMedia.idle()
        assertFalse("it stands still while the music is paused", d.isDrifting())
        service.togglePlayPause()
        TestMedia.idle()
        assertTrue("it drifts again", d.isDrifting())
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
