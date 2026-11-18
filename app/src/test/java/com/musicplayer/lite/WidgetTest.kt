package com.musicplayer.lite

import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.FrameLayout
import android.widget.RadioGroup
import android.widget.RemoteViews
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

/** The home-screen widget and the screen where its style is chosen. */
@RunWith(RobolectricTestRunner::class)
class WidgetTest {
    private lateinit var app: Application
    private lateinit var prefs: Prefs

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
        prefs = Prefs.get(app)
    }

    private fun inflate(views: RemoteViews): View = views.apply(app, FrameLayout(app))

    @Test
    fun eachStyleHasItsOwnLayout() {
        assertEquals(R.layout.widget_player, PlayerWidget.layoutFor(Appearance.FOLLOW_DEVICE))
        assertEquals(R.layout.widget_player_light, PlayerWidget.layoutFor(Appearance.LIGHT))
        assertEquals(R.layout.widget_player_dark, PlayerWidget.layoutFor(Appearance.DARK))
    }

    @Test
    fun aWidgetShowsTheSongAndFollowsPlayPause() {
        val t = Track(1, "Midnight Drive", "Neon Harbor", "Afterglow", 10, 1000, 1, "/m", "a.mp3")
        PlayerWidget.publish(app, t, true, Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888))
        val v = inflate(PlayerWidget.build(app, 77))
        assertEquals("Midnight Drive", v.findViewById<TextView>(R.id.w_title).text.toString())
        assertEquals("Neon Harbor", v.findViewById<TextView>(R.id.w_artist).text.toString())
        assertEquals(
            "while playing the button offers to pause", app.getString(R.string.cd_pause),
            v.findViewById<View>(R.id.w_play).contentDescription.toString(),
        )

        PlayerWidget.publish(app, t, false, null)
        val paused = inflate(PlayerWidget.build(app, 77))
        assertEquals(app.getString(R.string.cd_play), paused.findViewById<View>(R.id.w_play).contentDescription.toString())
    }

    @Test
    fun withoutAnySongItInvitesYouToOpenTheApp() {
        prefs.setNowPlayingText("", "")
        val v = inflate(PlayerWidget.build(app, 78))
        assertEquals(app.getString(R.string.nothing_playing), v.findViewById<TextView>(R.id.w_title).text.toString())
        assertEquals(app.getString(R.string.widget_tap_to_open), v.findViewById<TextView>(R.id.w_artist).text.toString())
    }

    @Test
    fun everyButtonHasSomethingToDoWhenTapped() {
        val v = inflate(PlayerWidget.build(app, 79))
        for (id in intArrayOf(R.id.w_play, R.id.w_next, R.id.w_prev, R.id.w_root)) {
            assertTrue("button $id is wired", v.findViewById<View>(id).hasOnClickListeners())
        }
    }

    @Test
    fun everyWidgetOnTheHomeScreenIsRefreshedWhenPlaybackChanges() {
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        val id = manager.createWidget(PlayerWidget::class.java, R.layout.widget_player)
        val t = Track(2, "Glass Cities", "Neon Harbor", "Afterglow", 10, 1000, 2, "/m", "b.mp3")
        PlayerWidget.publish(app, t, true, null)
        val view = manager.getViewFor(id)
        assertNotNull(view)
        assertEquals("Glass Cities", view.findViewById<TextView>(R.id.w_title).text.toString())
    }

    @Test
    fun removingAWidgetForgetsItsStyle() {
        prefs.setWidgetStyle(5, Appearance.DARK)
        assertEquals(Appearance.DARK, prefs.widgetStyle(5))
        PlayerWidget().onDeleted(app, intArrayOf(5))
        assertEquals("back to the default", Appearance.FOLLOW_DEVICE, prefs.widgetStyle(5))
    }

    @Test
    fun thePlaybackServiceKeepsTheWidgetCurrent() {
        TestMedia.install(app)
        FakePlayback.register()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        service.playQueue(ArrayList(library.tracks()), 0, false)
        TestMedia.idle()
        assertEquals("Ember", prefs.nowPlayingTitle())
        assertEquals("Okoro", prefs.nowPlayingArtist())
    }

    @Test
    fun choosingAStyleSavesItAndAnswersOk() {
        val widget = shadowOf(AppWidgetManager.getInstance(app)).createWidget(PlayerWidget::class.java, R.layout.widget_player)
        val intent = Intent(app, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
        val c = Robolectric.buildActivity(WidgetConfigActivity::class.java, intent).create().start().resume().visible()
        val group = c.get().findViewById<RadioGroup>(R.id.widget_style)
        assertEquals("follows the device by default", R.id.widget_follow, group.checkedRadioButtonId)

        group.check(R.id.widget_dark)
        c.get().findViewById<View>(R.id.widget_save).performClick()
        assertEquals(Appearance.DARK, prefs.widgetStyle(widget))
        assertEquals(Activity.RESULT_OK, shadowOf(c.get()).resultCode)
        assertEquals(widget, shadowOf(c.get()).resultIntent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
        assertTrue(c.get().isFinishing)
    }

    @Test
    fun leavingWithoutSavingCancelsAddingTheWidget() {
        val intent = Intent(app, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 43)
        val c = Robolectric.buildActivity(WidgetConfigActivity::class.java, intent).create().start().resume().visible()
        assertEquals(Activity.RESULT_CANCELED, shadowOf(c.get()).resultCode)
        c.get().findViewById<View>(R.id.btn_back).performClick()
        assertTrue(c.get().isFinishing)
        assertEquals(Appearance.FOLLOW_DEVICE, prefs.widgetStyle(43))
    }

    @Test
    fun aLaunchWithoutAWidgetIdJustCloses() {
        val c = Robolectric.buildActivity(WidgetConfigActivity::class.java).create().start().resume()
        assertTrue(c.get().isFinishing)
    }
}
