package com.musicplayer.lite

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import java.lang.ref.WeakReference

/**
 * The home-screen widget: cover, title, artist and previous / play / next. The playback service
 * pushes every change here. Each widget has its own style (follow the device, light or dark),
 * chosen when it is added and editable by tapping the widget's settings.
 */
class PlayerWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, build(context, id))
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val prefs = Prefs.get(context)
        for (id in ids) prefs.removeWidget(id)
    }

    companion object {
        private const val ART_PX = 200
        private val LOCK = PlayerWidget::class.java

        // The last state the service reported, so a widget added later still shows it.
        private var lastArt: Bitmap? = null
        private var lastPlaying = false
        // What was last published, so the same state is not drawn twice.
        private var publishedTrack = -2L
        private var publishedPlaying = false
        private var publishedArt = WeakReference<Bitmap>(null)

        /** Makes the next [publish] draw even if the state is the same (for the tests). */
        @JvmStatic
        fun forgetPublished() {
            synchronized(LOCK) {
                publishedTrack = -2
                publishedArt = WeakReference<Bitmap>(null)
            }
        }

        /** Called by the playback service when the song, the play state or the cover changes. */
        @JvmStatic
        fun publish(context: Context, track: Track?, playing: Boolean, art: Bitmap?) {
            val id = track?.id ?: -1L
            synchronized(LOCK) {
                if (id == publishedTrack && playing == publishedPlaying && art === publishedArt.get()) return   // nothing new
                publishedTrack = id
                publishedPlaying = playing
                if (art !== publishedArt.get()) {
                    publishedArt = WeakReference(art)
                    lastArt = if (art == null) null else Bitmap.createScaledBitmap(art, ART_PX, ART_PX, true)   // only for a new cover
                }
                lastPlaying = playing
            }
            if (track != null) Prefs.get(context).setNowPlayingText(track.title, track.artist)
            refreshAll(context)
        }

        /** Redraws every widget that is on a home screen. Cheap when there is none. */
        @JvmStatic
        fun refreshAll(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, PlayerWidget::class.java))
            for (id in ids) manager.updateAppWidget(id, build(app, id))
        }

        @JvmStatic
        fun layoutFor(style: Int): Int = when (style) {
            Appearance.LIGHT -> R.layout.widget_player_light
            Appearance.DARK -> R.layout.widget_player_dark
            else -> R.layout.widget_player
        }

        @JvmStatic
        fun build(context: Context, widgetId: Int): RemoteViews {
            val prefs = Prefs.get(context)
            val views = RemoteViews(context.packageName, layoutFor(prefs.widgetStyle(widgetId)))
            val art: Bitmap?
            val playing: Boolean
            synchronized(LOCK) {
                art = lastArt
                playing = lastPlaying
            }
            val title = prefs.nowPlayingTitle()
            val artist = prefs.nowPlayingArtist()
            views.setTextViewText(R.id.w_title, if (title.isEmpty()) context.getString(R.string.nothing_playing) else title)
            views.setTextViewText(R.id.w_artist, if (title.isEmpty()) context.getString(R.string.widget_tap_to_open) else artist)
            if (art != null) views.setImageViewBitmap(R.id.w_art, art)
            else views.setImageViewResource(R.id.w_art, R.drawable.ic_music_note)
            views.setImageViewResource(R.id.w_play, if (playing) R.drawable.ic_pause else R.drawable.ic_play)
            views.setContentDescription(R.id.w_play, context.getString(if (playing) R.string.cd_pause else R.string.cd_play))

            views.setOnClickPendingIntent(R.id.w_play, service(context, PlaybackService.ACTION_PLAY_PAUSE, 11))
            views.setOnClickPendingIntent(R.id.w_next, service(context, PlaybackService.ACTION_NEXT, 12))
            views.setOnClickPendingIntent(R.id.w_prev, service(context, PlaybackService.ACTION_PREVIOUS, 13))
            val open = Intent(context, LibraryActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            views.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(context, 10, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
            return views
        }

        private fun service(context: Context, action: String, code: Int): PendingIntent {
            val i = Intent(context, PlaybackService::class.java).setAction(action)
            return PendingIntent.getService(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
