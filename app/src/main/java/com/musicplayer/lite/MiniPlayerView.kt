package com.musicplayer.lite

import android.content.Context
import android.content.Intent
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/** The strip at the bottom of the library: current song, play/pause, next. Tap to open the player. */
class MiniPlayerView(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {

    private val progress: ProgressBar
    private val art: ImageView
    private val title: TextView
    private val artist: TextView
    private val play: ImageButton
    private val bars: EqBarsView

    private var service: PlaybackService? = null
    private var shownArt = ""

    init {
        orientation = VERTICAL
        LayoutInflater.from(context).inflate(
            if (Design.isNew(context)) R.layout.view_mini_player_new else R.layout.view_mini_player, this, true,
        )
        progress = findViewById(R.id.mini_progress)
        art = findViewById(R.id.mini_art)
        title = findViewById(R.id.mini_title)
        artist = findViewById(R.id.mini_artist)
        play = findViewById(R.id.mini_play)
        bars = findViewById(R.id.mini_bars)

        findViewById<View>(R.id.mini_body).setOnClickListener {
            context.startActivity(Intent(context, PlayerActivity::class.java))
        }
        play.setOnClickListener { v ->
            Haptics.tap(v)
            service?.togglePlayPause()
        }
        findViewById<View>(R.id.mini_next).setOnClickListener { v ->
            Haptics.tap(v)
            Motion.nudge(v, 4f)
            service?.next(true)
        }
        visibility = GONE
    }

    fun bind(s: PlaybackService?) {
        service = s
        refresh()
    }

    fun refresh() {
        val s = service
        if (s == null) {
            visibility = GONE
            return
        }
        render(s.currentTrack(), s.isPlaying(), s.position(), s.duration())
    }

    fun tick() {
        val s = service
        if (s == null || visibility != VISIBLE) return
        setProgress(s.position(), s.duration())
    }

    /** Pure view update from plain values, so it can also draw a sample state. */
    fun render(t: Track?, playing: Boolean, posMs: Int, durMs: Int) {
        if (t == null) {
            visibility = GONE
            return
        }
        Motion.setShown(this, true, 24f)
        Motion.setText(title, t.title)
        Motion.setText(artist, t.artist)
        PlayPauseDrawable.show(play, playing)
        play.contentDescription = context.getString(if (playing) R.string.cd_pause else R.string.cd_play)
        // The bars are there only while the music plays: a paused mini player stays quiet.
        bars.visibility = if (playing) View.VISIBLE else View.GONE
        bars.setPlaying(playing)
        setProgress(posMs, durMs)
        val key = t.artKey()
        if (key != shownArt) {
            shownArt = key
            ArtLoader.get(context).loadSoftly(t, art, ART_PX)
        }
    }

    private fun setProgress(posMs: Int, durMs: Int) {
        progress.progress = if (durMs > 0) (1000L * minOf(posMs, durMs) / durMs).toInt() else 0
    }

    private companion object {
        const val ART_PX = 96
    }
}
