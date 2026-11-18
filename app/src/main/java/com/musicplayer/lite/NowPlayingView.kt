package com.musicplayer.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.media.AudioManager
import android.os.Build
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.sign

/** Album art, title, seek bar and transport controls. Used full screen and as the car panel. */
class NowPlayingView(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {

    /** The "more" button next to the title. */
    fun interface MoreListener {
        fun onMore(track: Track)
    }

    private var service: PlaybackService? = null
    private var moreListener: MoreListener? = null
    private var dragging = false
    private var shownArt = ""
    /** The song on screen: the heart belongs to it. */
    private var shown: Track? = null
    private val favoritesListener = Favorites.Listener { syncFavorite() }

    /** "12 / 1444 · ": which song of the queue is playing; empty when nothing is. */
    private var place = ""

    // ---- swiping the cover -------------------------------------------------------------------------

    private var swipeDownX = 0f
    private var swipeDownY = 0f
    private var swiping = false
    private var swipeVelocity: VelocityTracker? = null

    // ---- volume ---------------------------------------------------------------------------------

    private var volume: SeekBar? = null
    private var audio: AudioManager? = null
    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            syncVolume()
        }
    }

    private val art: ImageView
    private val title: TextView
    private val artist: TextView
    private val elapsed: TextView
    private val duration: TextView
    private val seek: SeekBar
    private val shuffle: ImageButton
    private val prev: ImageButton
    private val play: ImageButton
    private val next: ImageButton
    private val repeat: ImageButton
    private val more: ImageButton
    private val favorite: ImageButton
    private val bars: EqBarsView
    private val favorites: Favorites
    private val accent: ColorStateList
    private val dim: ColorStateList
    private val plain: ColorStateList

    /** The New playing screen: a rounder cover, glass buttons and the volume always shown. */
    private val newLook: Boolean

    init {
        orientation = VERTICAL
        LayoutInflater.from(context).inflate(R.layout.view_now_playing, this, true)
        art = findViewById(R.id.np_art)
        title = findViewById(R.id.np_title)
        artist = findViewById(R.id.np_artist)
        elapsed = findViewById(R.id.np_elapsed)
        duration = findViewById(R.id.np_duration)
        seek = findViewById(R.id.np_seek)
        shuffle = findViewById(R.id.np_shuffle)
        prev = findViewById(R.id.np_prev)
        play = findViewById(R.id.np_play)
        next = findViewById(R.id.np_next)
        repeat = findViewById(R.id.np_repeat)
        more = findViewById(R.id.np_more)
        favorite = findViewById(R.id.np_fav)
        bars = findViewById(R.id.np_bars)
        newLook = Design.playerNew(context)
        if (newLook) styleNew()
        bindVolume()
        favorites = Favorites.get(context)
        accent = ColorStateList.valueOf(context.getColor(R.color.accent_text))
        dim = ColorStateList.valueOf(context.getColor(R.color.icon_dim))
        plain = ColorStateList.valueOf(context.getColor(R.color.icon))

        more.setOnClickListener { v ->
            Haptics.tap(v)
            val t = service?.currentTrack()
            if (t != null) moreListener?.onMore(t)
        }
        favorite.setOnClickListener { v ->
            Haptics.tap(v)
            val t = service?.currentTrack() ?: return@setOnClickListener
            // The Favorites listener redraws the heart here and in every other view that shows it.
            if (favorites.toggle(t)) pop(favorite)
        }
        play.setOnClickListener { v ->
            Haptics.tap(v)
            service?.togglePlayPause()
        }
        next.setOnClickListener { v ->
            Haptics.tap(v)
            service?.next(true)
        }
        prev.setOnClickListener { v ->
            Haptics.tap(v)
            service?.previous()
        }
        bindCoverSwipe(art.parent as View)
        shuffle.setOnClickListener { v ->
            Haptics.tap(v)
            val s = service
            if (s != null) s.setShuffle(!s.queue().isShuffle())
        }
        repeat.setOnClickListener { v ->
            Haptics.tap(v)
            service?.cycleRepeat()
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) elapsed.text = Fmt.time(progress.toLong())
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                dragging = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                service?.seekTo(bar.progress)
            }
        })
        render(null, false, 0, 0, false, PlayQueue.REPEAT_OFF)
    }

    fun setMoreListener(l: MoreListener?) {
        moreListener = l
    }

    /** The shapes of the New playing screen: a rounder cover and glass round buttons. */
    private fun styleNew() {
        val c = context
        val cover = art.parent as View
        cover.setBackgroundResource(R.drawable.n_bg_art_big)
        art.setBackgroundResource(R.drawable.n_bg_art_big)
        if (Appearance.glass(c)) {
            favorite.background = Glass.pill(c, false)
            more.background = Glass.pill(c, false)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        favorites.addListener(favoritesListener)
        syncFavorite()   // it may have changed while this view was away
        listenForVolume()
    }

    override fun onDetachedFromWindow() {
        favorites.removeListener(favoritesListener)
        stopListeningForVolume()
        super.onDetachedFromWindow()
    }

    /** The favorites changed (here or elsewhere): show the heart as the song on screen now has it. */
    private fun syncFavorite() {
        val s = shown
        showFavorite(s != null && favorites.contains(s))
    }

    private fun showFavorite(on: Boolean) {
        favorite.setImageResource(if (on) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
        favorite.imageTintList = if (on) accent else plain
        favorite.contentDescription = context.getString(if (on) R.string.cd_favorite_remove else R.string.cd_favorite_add)
    }

    fun bind(s: PlaybackService?) {
        service = s
        refresh()
    }

    /** Re-reads everything from the service. */
    fun refresh() {
        val s = service
        if (s == null) {
            place = ""
            render(null, false, 0, 0, false, PlayQueue.REPEAT_OFF)
            return
        }
        val q = s.queue()
        place = if (q.current() == null) "" else (q.position() + 1).toString() + " / " + q.size() + " · "
        render(s.currentTrack(), s.isPlaying(), s.position(), s.duration(), q.isShuffle(), q.repeat())
    }

    /** Called about twice a second while visible: moves the seek bar. */
    fun tick() {
        val s = service
        if (s == null || dragging) return
        val pos = s.position()
        seek.progress = pos
        elapsed.text = Fmt.time(pos.toLong())
    }

    /** Pure view update from plain values, so it can also draw a sample state. */
    fun render(t: Track?, playing: Boolean, posMs: Int, durMs: Int, shuffleOn: Boolean, repeatMode: Int) {
        val has = t != null
        shown = t
        val c = context
        title.text = if (t != null) t.title else c.getString(R.string.nothing_playing)
        artist.text = if (t != null) place + t.artist + " · " + t.album else c.getString(R.string.nothing_playing_hint)
        seek.isEnabled = has
        seek.max = maxOf(1, durMs)
        if (!dragging) {
            seek.progress = minOf(posMs, maxOf(1, durMs))
            elapsed.text = Fmt.time(posMs.toLong())
        }
        duration.text = Fmt.time(durMs.toLong())

        play.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        play.contentDescription = c.getString(if (playing) R.string.cd_pause else R.string.cd_play)
        shuffle.imageTintList = if (shuffleOn) plain else dim
        repeat.setImageResource(if (repeatMode == PlayQueue.REPEAT_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat)
        repeat.imageTintList = if (repeatMode == PlayQueue.REPEAT_OFF) dim else plain
        more.visibility = if (has) VISIBLE else INVISIBLE
        favorite.visibility = if (has) VISIBLE else INVISIBLE
        showFavorite(has && favorites.contains(t))
        // Visible first, then told to move: the bars ease in from their resting height.
        bars.visibility = if (has) VISIBLE else GONE
        bars.setPlaying(has && playing)
        val alpha = if (has) 1f else 0.4f
        play.alpha = alpha
        prev.alpha = alpha
        next.alpha = alpha

        if (t != null) {
            val key = t.artKey()
            if (key != shownArt) {
                shownArt = key
                ArtLoader.get(c).load(t, art, ART_PX)
            }
        } else if (shownArt.isNotEmpty() || art.drawable == null) {
            shownArt = ""
            art.setTag(R.id.tag_art, null)
            art.setImageDrawable(ArtLoader.get(c).placeholder("none"))
        }
    }

    /** Drag the cover left or right to change song; it follows the finger and slides away. */
    private fun bindCoverSwipe(cover: View) {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        cover.setOnTouchListener { v, e ->
            val s = service
            if (!Prefs.get(context).coverSwipe() || s == null) return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    swipeDownX = e.x
                    swipeDownY = e.y
                    swiping = false
                    swipeVelocity?.recycle()
                    swipeVelocity = VelocityTracker.obtain().also { it.addMovement(e) }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    swipeVelocity?.addMovement(e)
                    val dx = e.x - swipeDownX
                    val dy = e.y - swipeDownY
                    if (!swiping && abs(dx) > slop && abs(dx) > abs(dy) * 1.2f) {
                        swiping = true
                        v.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if (swiping) {
                        v.translationX = dx
                        v.rotation = dx / maxOf(1, v.width) * 6f
                        v.alpha = 1f - minOf(0.5f, abs(dx) / maxOf(1, v.width))
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    var velocity = 0f
                    val vt = swipeVelocity
                    if (vt != null) {
                        vt.addMovement(e)
                        vt.computeCurrentVelocity(1000)
                        velocity = vt.xVelocity
                        vt.recycle()
                        swipeVelocity = null
                    }
                    if (!swiping) return@setOnTouchListener true
                    swiping = false
                    val dx = e.x - swipeDownX
                    val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL
                    val far = abs(dx) > v.width * 0.22f
                    val fast = abs(velocity) > 900f && sign(velocity) == sign(dx)
                    if (!cancelled && (far || fast)) {
                        Haptics.tap(v)
                        val forward = dx < 0
                        if (forward) s.next(true) else s.previous()
                        slideNewCoverIn(v, forward)
                    } else {
                        v.animate().translationX(0f).rotation(0f).alpha(1f).setDuration(180).start()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun bindVolume() {
        val row = findViewById<View>(R.id.np_volume_row) ?: return
        // The New playing screen shows the volume under the buttons everywhere, in a car too.
        if (!newLook && !resources.getBoolean(R.bool.np_show_volume)) {
            row.visibility = GONE
            return
        }
        val am = context.getSystemService(AudioManager::class.java)
        val slider = findViewById<SeekBar>(R.id.np_volume)
        audio = am
        volume = slider
        if (am == null || slider == null) {
            row.visibility = GONE
            return
        }
        slider.max = maxOf(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        syncVolume()
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                try {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
                } catch (ignored: SecurityException) {
                    // Do Not Disturb can refuse a change; the slider then goes back on the next sync.
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar) {}

            override fun onStopTrackingTouch(bar: SeekBar) {
                syncVolume()
            }
        })
    }

    /** The slider shows the phone's music volume, also after the volume buttons were pressed. */
    fun syncVolume() {
        val v = volume ?: return
        val a = audio ?: return
        v.progress = a.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun listenForVolume() {
        if (volume == null) return
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(volumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(volumeReceiver, filter)
        }
        syncVolume()
    }

    private fun stopListeningForVolume() {
        if (volume == null) return
        try {
            context.unregisterReceiver(volumeReceiver)
        } catch (ignored: IllegalArgumentException) {
            // Never registered.
        }
    }

    private companion object {
        const val ART_PX = 640

        /** A little bounce for the heart when a song becomes a favorite. */
        fun pop(v: View) {
            v.animate().cancel()
            v.scaleX = 1f
            v.scaleY = 1f
            v.animate().scaleX(1.3f).scaleY(1.3f).setDuration(120)
                .withEndAction { v.animate().scaleX(1f).scaleY(1f).setDuration(120) }.start()
        }

        /** The old cover has gone; the next one arrives from the other side. */
        fun slideNewCoverIn(v: View, forward: Boolean) {
            val w = maxOf(1, v.width).toFloat()
            v.animate().cancel()
            v.translationX = if (forward) w * 0.6f else -w * 0.6f
            v.rotation = 0f
            v.alpha = 0f
            v.animate().translationX(0f).alpha(1f).setDuration(220).start()
        }
    }
}
