package com.musicplayer.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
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
    /** What a tap on the song's picture does. */
    private var pictureListener: Runnable? = null
    private var dragging = false
    private var shownArt = ""
    /** When Next or Previous was pressed (0: not lately), and which of the two. */
    private var turnedAt = 0L
    private var turnForward = true
    /** The new cover is being read and will slide in. */
    private var coverComing = false
    /** The song on screen: the heart belongs to it. */
    private var shown: Track? = null
    private val favoritesListener = Favorites.Listener { syncFavorite() }

    /** "12 / 1444 · ": the number of the playing song, the same as in the list; empty when nothing plays. */
    private var place = ""
    /** Gives the number and the count of the list beside the player, or null when the song is not in it. */
    private var placeSource: (() -> Pair<Int, Int>?)? = null

    // ---- swiping the cover -------------------------------------------------------------------------

    private var swipeDownX = 0f
    private var swipeDownY = 0f
    private var swiping = false
    private var swipeVelocity: VelocityTracker? = null

    // ---- volume ---------------------------------------------------------------------------------

    private var volume: SeekBar? = null
    private var audio: AudioManager? = null

    /** True while a finger is on the volume slider: the slider then follows the finger only. */
    private var volumeDragging = false
    private var listeningForVolume = false
    private val volumeHandler = Handler(Looper.getMainLooper())
    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            syncVolume()
        }
    }

    /** Some car stereos change the volume without the broadcast; the system setting still changes. */
    private val volumeObserver = object : ContentObserver(volumeHandler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            syncVolume()
        }
    }

    /** The last safety net: look at the volume now and then while the slider is on screen. */
    private val volumePoll = object : Runnable {
        override fun run() {
            syncVolume()
            volumeHandler.postDelayed(this, VOLUME_POLL_MS)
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
            Motion.nudge(v, 5f)
            turnTo(true)
            service?.next(true)
        }
        prev.setOnClickListener { v ->
            Haptics.tap(v)
            Motion.nudge(v, -5f)
            turnTo(false)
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
            Motion.spin(v)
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

    /** Next or Previous was pressed: the next cover comes in from that side. */
    private fun turnTo(forward: Boolean) {
        turnForward = forward
        turnedAt = SystemClock.uptimeMillis()
    }

    /** Reads the cover of a song and lets it slide in as soon as it is there. */
    private fun slideCoverIn(t: Track, forward: Boolean) {
        coverComing = true
        if (!Motion.on(art)) {
            ArtLoader.get(context).load(t, art, ART_PX)
            coverComing = false
            slideNewCoverIn(art.parent as View, forward)
            return
        }
        ArtLoader.get(context).loadSoftly(t, art, ART_PX) { cover ->
            if (coverComing) {
                coverComing = false
                art.setImageDrawable(cover)
                slideNewCoverIn(art.parent as View, forward)
            } else {
                CoverFade.show(art, cover)   // the plain picture came in first
            }
        }
    }

    fun setMoreListener(l: MoreListener?) {
        moreListener = l
    }

    /** Sets what a tap on the song's picture does (it opens the chooser for the moving bars). */
    fun setPictureListener(l: Runnable?) {
        pictureListener = l
    }

    /** Lets the list beside the player say which number the playing song has. */
    fun setPlaceSource(source: () -> Pair<Int, Int>?) {
        placeSource = source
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
        val (number, count) = placeSource?.invoke() ?: (q.number() to q.size())
        place = if (q.current() == null) "" else "$number / $count · "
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
        Motion.setText(title, if (t != null) t.title else c.getString(R.string.nothing_playing))
        Motion.setText(artist, if (t != null) place + t.artist + " · " + t.album else c.getString(R.string.nothing_playing_hint))
        seek.isEnabled = has
        seek.max = maxOf(1, durMs)
        if (!dragging) {
            seek.progress = minOf(posMs, maxOf(1, durMs))
            elapsed.text = Fmt.time(posMs.toLong())
        }
        duration.text = Fmt.time(durMs.toLong())

        PlayPauseDrawable.show(play, playing)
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
                val turned = coverComing || (turnedAt > 0 && SystemClock.uptimeMillis() - turnedAt < TURN_MS)
                turnedAt = 0
                if (turned) slideCoverIn(t, turnForward) else ArtLoader.get(c).loadSoftly(t, art, ART_PX)
            }
        } else if (shownArt.isNotEmpty() || art.drawable == null) {
            shownArt = ""
            art.setTag(R.id.tag_art, null)
            coverComing = false
            Motion.appear(art.parent as View)
            art.setImageDrawable(ArtLoader.get(c).placeholder("none"))
        }
    }

    /** Drag the cover left or right to change song; it follows the finger and slides away. */
    private fun bindCoverSwipe(cover: View) {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        cover.setOnClickListener { v ->
            Haptics.tap(v)
            pictureListener?.run()
        }
        cover.isFocusable = false   // with a remote, the equalizer button leads to the same choice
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
                    if (!swiping) {
                        val still = abs(e.x - swipeDownX) <= slop && abs(e.y - swipeDownY) <= slop
                        if (still && e.actionMasked == MotionEvent.ACTION_UP) v.performClick()   // only a tap
                        return@setOnTouchListener true
                    }
                    swiping = false
                    val dx = e.x - swipeDownX
                    val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL
                    val far = abs(dx) > v.width * 0.22f
                    val fast = abs(velocity) > 900f && sign(velocity) == sign(dx)
                    if (!cancelled && (far || fast)) {
                        Haptics.tap(v)
                        val forward = dx < 0
                        turnTo(forward)
                        if (forward) s.next(true) else s.previous()
                        if (turnedAt > 0) {   // the next song has the same cover, or there is none
                            turnedAt = 0
                            slideNewCoverIn(v, forward)
                        } else if (coverComing) {   // out of the way until the new one is there
                            v.animate().translationX(if (forward) -v.width.toFloat() else v.width.toFloat())
                                .alpha(0f).setInterpolator(Motion.SOFT).setDuration(160).start()
                        }
                    } else {
                        v.animate().translationX(0f).rotation(0f).alpha(1f).setInterpolator(Motion.SOFT).setDuration(240).start()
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
                if (fromUser) setMusicVolume(progress)
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                volumeDragging = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                volumeDragging = false
                setMusicVolume(bar.progress)
                syncVolume()
            }
        })
        bindVolumeRow(row, slider)
    }

    /**
     * The whole volume row takes the finger, not only the thin line: a touch above or below the
     * line drags it too, and a tap on the small speaker at either end turns the volume one step
     * down or up. On a car screen the line alone is hard to hit while driving.
     */
    private fun bindVolumeRow(row: View, slider: SeekBar) {
        var mode = 0   // 0: nothing, 2: dragging the slider, -1 / +1: a tap on the speaker at that end
        row.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    mode = when {
                        e.x < slider.left -> -1
                        e.x > slider.right -> 1
                        forwardToSlider(slider, e) -> 2
                        else -> 0
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (mode == 2) forwardToSlider(slider, e)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    when (mode) {
                        2 -> forwardToSlider(slider, e)
                        -1, 1 -> {
                            Haptics.tap(row)
                            val now = slider.progress + mode
                            slider.progress = now.coerceIn(0, slider.max)
                            setMusicVolume(slider.progress)
                        }
                    }
                    mode = 0
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (mode == 2) forwardToSlider(slider, e)
                    mode = 0
                    true
                }
                else -> false
            }
        }
    }

    /** Hands a touch on the row to the slider, at the same left-right place and on its middle line. */
    private fun forwardToSlider(slider: SeekBar, e: MotionEvent): Boolean {
        val copy = MotionEvent.obtain(e)
        copy.setLocation(e.x - slider.left, slider.height / 2f)
        val taken = slider.dispatchTouchEvent(copy)
        copy.recycle()
        return taken
    }

    private fun setMusicVolume(level: Int) {
        val am = audio ?: return
        try {
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != level) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
            }
        } catch (ignored: SecurityException) {
            // Do Not Disturb can refuse a change; the slider then goes back on the next sync.
        }
    }

    /**
     * The slider shows the music volume, also after the volume buttons, a car's knob or the
     * steering wheel changed it. While a finger is on the slider it is left alone, so that a late
     * report of an older volume does not pull it away from the finger.
     */
    fun syncVolume() {
        val v = volume ?: return
        val a = audio ?: return
        if (volumeDragging) return
        val max = maxOf(1, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        if (v.max != max) v.max = max
        val now = a.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (v.progress != now) v.setProgress(now, Motion.on(v))
    }

    private fun listenForVolume() {
        if (volume == null || listeningForVolume) return
        listeningForVolume = true
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        filter.addAction("android.media.STREAM_MUTE_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(volumeReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(volumeReceiver, filter)
        }
        try {
            context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volumeObserver)
        } catch (ignored: SecurityException) {
            // The poll below still keeps the slider right.
        }
        volumeHandler.removeCallbacks(volumePoll)
        volumeHandler.postDelayed(volumePoll, VOLUME_POLL_MS)
        syncVolume()
    }

    private fun stopListeningForVolume() {
        if (!listeningForVolume) return
        listeningForVolume = false
        volumeDragging = false
        volumeHandler.removeCallbacks(volumePoll)
        try {
            context.unregisterReceiver(volumeReceiver)
        } catch (ignored: IllegalArgumentException) {
            // Never registered.
        }
        context.contentResolver.unregisterContentObserver(volumeObserver)
    }

    private companion object {
        const val ART_PX = 640

        /** A cover that comes this long after Next or Previous was pressed belongs to that press. */
        const val TURN_MS = 1500L

        /** How often the volume slider looks at the volume by itself, in milliseconds. */
        const val VOLUME_POLL_MS = 1000L

        /** A little bounce for the heart when a song becomes a favorite. */
        fun pop(v: View) {
            v.animate().cancel()
            v.scaleX = 1f
            v.scaleY = 1f
            v.animate().scaleX(1.25f).scaleY(1.25f).setInterpolator(Motion.SOFT).setDuration(120)
                .withEndAction {
                    v.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(3f)).setDuration(280)
                }.start()
        }

        /** The old cover has gone; the next one arrives from the other side. */
        fun slideNewCoverIn(v: View, forward: Boolean) {
            val w = maxOf(1, v.width).toFloat()
            v.animate().cancel()
            v.translationX = if (forward) w * 0.5f else -w * 0.5f
            v.rotation = 0f
            v.alpha = 0f
            v.animate().translationX(0f).rotation(0f).alpha(1f).setInterpolator(Motion.SOFT).setDuration(320).withLayer().start()
        }
    }
}
