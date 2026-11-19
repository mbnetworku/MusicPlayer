package com.musicplayer.lite

import android.app.Application
import android.view.View
import android.widget.ListView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Opens each secondary screen against a running service to catch wiring mistakes. */
@RunWith(RobolectricTestRunner::class)
class ScreensSmokeTest {

    private fun startService(app: Application): PlaybackService {
        TestMedia.install(app)
        FakePlayback.register()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        service.playQueue(ArrayList(library.tracks()), 1, false)
        TestMedia.idle()
        return service
    }

    @Test
    fun playerScreenShowsTheCurrentSong() {
        val app = RuntimeEnvironment.getApplication()
        val service = startService(app)
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible()
        val a = c.get()
        TestMedia.idle()
        assertEquals(service.currentTrack()!!.title, a.findViewById<TextView>(R.id.np_title).text.toString())
        a.findViewById<View>(R.id.np_play).performClick() // pauses
        assertFalse(service.isPlaying())
        a.findViewById<View>(R.id.np_next).performClick()
        TestMedia.idle()
        assertTrue(service.isPlaying())
        c.pause().stop().destroy()
    }

    @Test
    fun queueScreenListsTheQueue() {
        val app = RuntimeEnvironment.getApplication()
        val service = startService(app)
        val c = Robolectric.buildActivity(QueueActivity::class.java).create().start().resume().visible()
        val a = c.get()
        TestMedia.idle()
        val list = a.findViewById<ListView>(R.id.list)
        assertEquals(service.queue().size(), list.adapter.count)
        list.performItemClick(null, 3, 0)
        TestMedia.idle()
        assertEquals(service.queue().tracks()[3], service.currentTrack())
        c.pause().stop().destroy()
    }

    @Test
    fun equalizerScreenOpensAndRespondsToTheSwitch() {
        val app = RuntimeEnvironment.getApplication()
        val service = startService(app)
        val c = Robolectric.buildActivity(EqualizerActivity::class.java).create().start().resume().visible()
        val a = c.get()
        TestMedia.idle()
        assertNotNull(a.findViewById(R.id.eq_switch))
        // Whatever the fake audio stack offers, one of the two states must be shown.
        val unavailable = a.findViewById<View>(R.id.eq_unavailable)
        val content = a.findViewById<View>(R.id.eq_content)
        assertTrue(unavailable.visibility == View.VISIBLE || content.visibility == View.VISIBLE)
        if (service.effects().hasEq()) {
            a.findViewById<View>(R.id.eq_reset).performClick()
        }
        c.pause().stop().destroy()
    }

    @Test
    fun playerScreenWithNothingPlayingIsUsable() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.resetSingletons()
        TestMedia.exposeService(app, Robolectric.buildService(PlaybackService::class.java).create().get())
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible()
        val a = c.get()
        TestMedia.idle()
        assertEquals(a.getString(R.string.nothing_playing), a.findViewById<TextView>(R.id.np_title).text.toString())
        c.pause().stop().destroy()
    }
}
