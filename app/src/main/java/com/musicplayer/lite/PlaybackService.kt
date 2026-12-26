package com.musicplayer.lite

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.audiofx.AudioEffect
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Plays the queue. Runs in the foreground while music is playing so the system
 * keeps it alive with the screen off, and owns the audio session that the
 * equalizer is attached to. Everything here runs on the main thread.
 */
class PlaybackService : Service() {

    fun interface Listener {
        /** Track, play state, queue or modes changed. */
        fun onPlaybackChanged()
    }

    inner class LocalBinder : Binder() {
        fun getService(): PlaybackService = this@PlaybackService
    }

    private val binder: IBinder = LocalBinder()
    private val main = Handler(Looper.getMainLooper())
    private var buzz: BeatBuzz? = null
    private val listeners = ArrayList<Listener>()
    private val queue = PlayQueue()

    private lateinit var prefs: Prefs
    private lateinit var library: Library
    private lateinit var audio: AudioManager
    private lateinit var notifications: NotificationManager
    private lateinit var session: MediaSession
    private lateinit var effects: EffectsController
    private lateinit var attrs: AudioAttributes
    private var focusRequest: AudioFocusRequest? = null
    private var audioSessionId = 0

    private var player: MediaPlayer? = null
    /** Bumped for every new player so late callbacks from an old one are ignored. */
    @Volatile
    private var generation = 0
    private var prepared = false
    private var playing = false
    /** What the user asked for; differs from [playing] while buffering or interrupted. */
    private var wantPlay = false
    private var pausedByFocus = false
    private var hasFocus = false
    private var noisyRegistered = false
    private var foreground = false
    /** A playback notification is on screen (so it must be kept up to date). */
    private var notificationShown = false
    private var restored = false
    /** Some songs of the saved queue were not in the library: their drive may still come. */
    private var partial = false
    private var pendingSeek = 0
    private var errorStreak = 0
    private var art: Bitmap? = null

    // ---- lifecycle ----------------------------------------------------------------

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs.get(this)
        preferredWay = prefs.playWay()   // the way that worked last time on this device
        library = Library.get(this)
        audio = getSystemService(AudioManager::class.java)
        notifications = getSystemService(NotificationManager::class.java)
        attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val id = audio.generateAudioSessionId()
        audioSessionId = if (id > 0) id else 0

        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_playback), NotificationManager.IMPORTANCE_LOW),
        )

        session = MediaSession(this, "MusicPlayer")
        session.setCallback(sessionCallback)
        session.setSessionActivity(openAppIntent())
        val receiver = ComponentName(this, MediaButtonReceiver::class.java)
        if (Build.VERSION.SDK_INT >= 31) {
            session.setMediaButtonBroadcastReceiver(receiver)
        } else {
            @Suppress("DEPRECATION")
            session.setMediaButtonReceiver(
                PendingIntent.getBroadcast(
                    this, 0, Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(receiver), PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        }

        effects = EffectsController(this, audioSessionId)
        broadcastEffectSession(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)

        // Bring back the last queue (paused, at the saved position) once the library is known.
        library.whenLoaded { restoreQueue() }
        library.addListener(libraryListener)
        library.drives().addListener(driveListener)
    }

    /** Songs came back, for example with a USB drive: the last queue may be complete only now. */
    private val libraryListener = Library.Listener {
        if (player == null && !queueSavePending && (queue.size() == 0 || partial)) {
            restored = false
            restoreQueue()
        }
    }

    /** The drive with the playing song goes away: let go of the file, or Android cannot bring the drive back. */
    private val driveListener = Drives.Listener { path ->
        val t = queue.current()
        if (t != null && player != null && Drives.isOn(t.dir, File(path))) waitForDrive(t, position())
    }

    /** Stops at this place of the song, paused. Play goes on from here when the drive is back. */
    private fun waitForDrive(t: Track, at: Int) {
        releasePlayer()
        wantPlay = false
        playing = false
        pausedByFocus = false
        pendingSeek = at
        prefs.saveProgress(t.id, at)
        main.removeCallbacks(saveTick)
        unregisterNoisy()
        abandonFocus()
        updateSession()
        postNotification()
        notifyChanged()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_MEDIA_BUTTON -> {
                // Started with startForegroundService(): must call startForeground() promptly.
                enterForeground(buildNotification())
                val key = MediaButtonReceiver.keyEventOf(intent)
                runWhenReady {
                    if (key != null) handleKey(key.keyCode)
                    if (!playing && !wantPlay) postNotification()
                    stopIfIdle()
                }
            }
            ACTION_PLAY_PAUSE -> runWhenReady { togglePlayPause() }
            ACTION_NEXT -> runWhenReady { next(true) }
            ACTION_PREVIOUS -> runWhenReady { previous() }
            ACTION_STOP -> stopAndRelease()
        }
        return Service.START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        saveQueueNow()
        if (!playing && !wantPlay) stopAndRelease()
    }

    override fun onDestroy() {
        saveQueueNow()   // before the timers are cleared: a change that waits must not be lost
        library.removeListener(libraryListener)
        library.drives().removeListener(driveListener)
        main.removeCallbacksAndMessages(null)
        saveProgress()
        releasePlayer()
        abandonFocus()
        unregisterNoisy()
        buzz?.stop()
        broadcastEffectSession(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        effects.release()
        session.release()
        listeners.clear()
        super.onDestroy()
    }

    // ---- public API (main thread) -------------------------------------------------

    fun addListener(l: Listener) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    fun queue(): PlayQueue = queue

    fun effects(): EffectsController = effects

    fun currentTrack(): Track? = queue.current()

    /** True while sound is coming out, or about to (buffering after a play request). */
    fun isPlaying(): Boolean = playing || (wantPlay && !prepared && !pausedByFocus)

    fun position(): Int {
        val p = player
        if (p != null && prepared) {
            return try {
                p.currentPosition
            } catch (e: IllegalStateException) {
                pendingSeek
            }
        }
        return pendingSeek
    }

    fun duration(): Int {
        val p = player
        if (p != null && prepared) {
            try {
                val d = p.duration
                if (d > 0) return d
            } catch (ignored: IllegalStateException) {
                // fall through to the indexed duration
            }
        }
        return queue.current()?.durationMs ?: 0
    }

    fun playQueue(tracks: List<Track>, index: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        queue.set(tracks, index, shuffle)
        queueChanged()
        queueProgressChanged()   // or the old song's position would be kept for the new one
        startCurrent(true, 0)
    }

    fun play() {
        if (queue.current() == null) return
        if (player == null) {
            startCurrent(true, pendingSeek)
            return
        }
        wantPlay = true
        if (prepared) startPlayback() else postNotification()
    }

    fun pause() {
        wantPlay = false
        pausedByFocus = false
        val p = player
        if (p != null && prepared && playing) {
            try {
                p.pause()
            } catch (ignored: IllegalStateException) {
                // already stopped
            }
        }
        playing = false
        main.removeCallbacks(saveTick)
        unregisterNoisy()
        abandonFocus()
        saveProgress()
        updateSession()
        postNotification()
        notifyChanged()
    }

    fun togglePlayPause() {
        if (isPlaying()) pause() else play()
    }

    fun next(byUser: Boolean) {
        if (queue.advance(byUser) == null) {
            endOfQueue()
            return
        }
        queueProgressChanged()
        startCurrent(true, 0)
    }

    fun previous() {
        if (queue.current() == null) return
        if (position() > RESTART_MS) {
            seekTo(0)
            return
        }
        queue.retreat()
        queueProgressChanged()
        startCurrent(true, 0)
    }

    fun seekTo(ms: Int) {
        val to = maxOf(0, ms)
        val p = player
        if (p != null && prepared) {
            try {
                p.seekTo(to.toLong(), MediaPlayer.SEEK_CLOSEST)
            } catch (ignored: IllegalStateException) {
                // player is being replaced
            }
        } else {
            pendingSeek = to
        }
        updateSession()
    }

    fun skipToQueueItem(index: Int) {
        queue.jumpTo(index)
        queueProgressChanged()
        startCurrent(true, 0)
    }

    fun playNext(tracks: List<Track>) {
        val wasEmpty = queue.size() == 0
        for (i in tracks.indices.reversed()) queue.playNext(tracks[i])
        queueChanged()
        if (wasEmpty) showQueuedTrack()
    }

    fun enqueue(tracks: List<Track>) {
        val wasEmpty = queue.size() == 0
        for (t in tracks) queue.add(t)
        queueChanged()
        if (wasEmpty) showQueuedTrack()
    }

    /** The first track was added to an empty queue: it becomes current, paused. */
    private fun showQueuedTrack() {
        art = null
        queue.current()?.let { loadArt(it, generation) }
        updateMetadata()
        updateSession()
    }

    fun removeFromQueue(index: Int) {
        val wasCurrent = queue.remove(index)
        queueChanged()
        if (!wasCurrent) return
        if (queue.size() == 0) {
            stopAndRelease()
        } else {
            startCurrent(playing || wantPlay, 0)
        }
    }

    /** Drops deleted songs from the queue. Playback moves on if the current song was one of them. */
    fun removeTracks(ids: Set<Long>) {
        val list = queue.tracks()
        for (i in list.indices.reversed()) {
            if (ids.contains(list[i].id)) removeFromQueue(i)
        }
    }

    fun setShuffle(on: Boolean) {
        queue.setShuffle(on)
        queueChanged()
    }

    fun cycleRepeat() {
        queue.cycleRepeat()
        queueChanged()
    }

    // ---- sleep timer ----------------------------------------------------------------

    private var sleepMode = SLEEP_OFF
    /** When the music stops, on the clock that also runs while the device sleeps. */
    private var sleepAt = 0L
    /** When the fade began (0: not fading). */
    private var sleepFadeStart = 0L

    private val sleepFire: Runnable = object : Runnable {
        override fun run() {
            if (sleepMode != SLEEP_TIMED) return
            if (!playing) {
                // Nothing to stop. A song that is still loading is stopped too.
                val loading = wantPlay
                clearSleep()
                if (loading) pause() else notifyChanged()
                return
            }
            val now = SystemClock.elapsedRealtime()
            if (sleepFadeStart == 0L) sleepFadeStart = now
            val left = 1f - (now - sleepFadeStart) / SLEEP_FADE_MS.toFloat()
            if (left <= 0f) {
                clearSleep()
                pause()
                return
            }
            setPlayerVolume(left * left)   // squared: it sounds like an even fade
            main.postDelayed(this, SLEEP_FADE_STEP_MS.toLong())
        }
    }

    /** Pauses the music after this many minutes, with a short fade. Replaces a timer that is running. */
    fun setSleepTimer(minutes: Int) {
        clearSleep()
        if (minutes <= 0) {
            notifyChanged()
            return
        }
        val ms = minutes * 60_000L
        sleepMode = SLEEP_TIMED
        sleepAt = SystemClock.elapsedRealtime() + ms
        main.postDelayed(sleepFire, maxOf(0L, ms - SLEEP_FADE_MS))
        notifyChanged()
    }

    /** Pauses the music when the song that is playing ends. */
    fun sleepAtEndOfSong() {
        clearSleep()
        sleepMode = SLEEP_END_OF_SONG
        notifyChanged()
    }

    fun cancelSleepTimer() {
        setSleepTimer(0)
    }

    fun sleepMode(): Int = sleepMode

    /** How long until the timed sleep timer pauses the music; 0 when it is not running. */
    fun sleepRemainingMs(): Long {
        if (sleepMode != SLEEP_TIMED) return 0
        return maxOf(0L, sleepAt - SystemClock.elapsedRealtime())
    }

    /** Forgets the timer and brings the volume back if a fade had begun. */
    private fun clearSleep() {
        main.removeCallbacks(sleepFire)
        sleepMode = SLEEP_OFF
        sleepAt = 0
        if (sleepFadeStart != 0L) {
            sleepFadeStart = 0
            setPlayerVolume(1f)
        }
    }

    private fun setPlayerVolume(v: Float) {
        val p = player ?: return
        try {
            p.setVolume(v, v)
        } catch (ignored: IllegalStateException) {
            // the player is gone; the next one starts at full volume
        }
    }

    // ---- starting a track -----------------------------------------------------------

    /** The way the next start must use (0: the one that worked last time, or the content address). */
    private var nextWay = 0
    /** The way the song that is loading was opened with. */
    private var wayNow = WAY_URI
    /** The ways already tried for [triedFor], so that each is tried once. */
    private var triedMask = 0
    private var triedFor = -1L
    /** The way that worked after another had failed: it goes first from then on (this radio needs it). */
    private var preferredWay = WAY_URI
    /** The file that the app itself reads for the player (only one of the ways to open a song needs it). */
    private class SongFile {
        @Volatile
        var source: MediaDataSource? = null
    }

    private var songFile: SongFile? = null
    /** A message to show the user that "All files access" may fix this. Taken once by the library screen. */
    private var allFilesHint = false

    private fun startCurrent(autoPlay: Boolean, startMs: Int) {
        val t = queue.current()
        releasePlayer()
        pendingSeek = maxOf(0, startMs)
        prepared = false
        playing = false
        wantPlay = autoPlay
        pausedByFocus = false
        art = null
        updateMetadata()
        if (t == null) {
            updateSession()
            notifyChanged()
            return
        }
        val gen = ++generation
        // The cover for the notification can wait until the player's own movements are done.
        main.postDelayed({ if (gen == generation) loadArt(t, gen) }, ART_PAUSE_MS)
        val way = chooseWay(t)
        nextWay = 0
        wayNow = way
        if (triedFor != t.id) {
            triedFor = t.id
            triedMask = 0
        }
        triedMask = triedMask or way

        val mp = MediaPlayer()
        player = mp
        try {
            if (audioSessionId > 0) mp.audioSessionId = audioSessionId
            mp.setAudioAttributes(attrs)
            mp.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setOnPreparedListener { onPrepared(gen) }
            mp.setOnCompletionListener { onCompleted(gen) }
            mp.setOnErrorListener { _, what, extra ->
                onError(gen, what, extra)
                true
            }
        } catch (e: Exception) {
            onError(gen, WHY_OPEN, 0)
            return
        }
        val file = SongFile()
        songFile = file
        timeoutGeneration = gen
        main.removeCallbacks(prepareTimeout)
        main.postDelayed(prepareTimeout, PREPARE_TIMEOUT_MS.toLong())
        worker.execute { open(mp, file, t, way, gen) }
        updateSession()
        postNotification()
        notifyChanged()
    }

    /**
     * Opens the song for its player. A USB drive or a slow card can take a while, so this is done beside the
     * main thread; [close] waits for its turn on the same thread, so a player is never closed while it opens.
     */
    private fun open(mp: MediaPlayer, file: SongFile, t: Track, way: Int, gen: Int) {
        if (gen != generation) return   // another song was chosen already
        try {
            when (way) {
                WAY_PATH -> mp.setDataSource(t.path())
                WAY_STREAM -> mp.setDataSource(openStream(t).also { file.source = it })
                else -> mp.setDataSource(applicationContext, t.uri())
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            main.post { onError(gen, WHY_OPEN, 0) }
        }
    }

    private fun onPrepared(gen: Int) {
        val p = player
        if (gen != generation || p == null) return
        main.removeCallbacks(prepareTimeout)
        prepared = true
        errorStreak = 0
        twinsTried.clear()
        queue.current()?.let { Library.get(this).markPlayable(it.id) }
        if (Integer.bitCount(triedMask) > 1 && preferredWay != wayNow) {
            preferredWay = wayNow   // another way failed for this song and this one worked: use it first from now on
            prefs.setPlayWay(wayNow)
        }
        triedFor = -1
        triedMask = 0
        if (pendingSeek > 0) {
            try {
                p.seekTo(pendingSeek.toLong(), MediaPlayer.SEEK_CLOSEST)
            } catch (ignored: IllegalStateException) {
                // start from the beginning instead
            }
            pendingSeek = 0
        }
        if (wantPlay) {
            startPlayback()
        } else {
            updateSession()
            notifyChanged()
        }
    }

    private fun startPlayback() {
        val p = player
        if (p == null || !prepared) {
            wantPlay = true
            return
        }
        val focus = requestFocus()
        if (focus == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) {
            // Something else (a phone call) has the sound for now. Android tells us when it is free,
            // and playback then starts by itself (see the GAIN case of the focus listener).
            wantPlay = true
            pausedByFocus = true
            playing = false
            updateSession()
            postNotification()
            notifyChanged()
            return
        }
        // Granted, or refused outright. Some car stereos refuse every request, even when nothing else
        // is playing. The user pressed play, so the song plays; Android still tells us if we lose the sound.
        if (sleepMode == SLEEP_TIMED && sleepFadeStart == 0L && sleepRemainingMs() == 0L) {
            clearSleep()   // its time passed while the music was paused: the user wants music again
        }
        try {
            p.start()
        } catch (e: IllegalStateException) {
            onError(generation)
            return
        }
        playing = true
        wantPlay = true
        pausedByFocus = false
        registerNoisy()
        if (!session.isActive) session.isActive = true
        updateSession()
        postNotification()
        notifyChanged()
        main.removeCallbacks(saveTick)
        main.postDelayed(saveTick, SAVE_EVERY_MS.toLong())
    }

    private fun onCompleted(gen: Int) {
        if (gen != generation) return
        playing = false
        if (sleepMode == SLEEP_END_OF_SONG) {
            // The sleep timer: the next song is made ready, but it does not play.
            clearSleep()
            if (queue.repeat() != PlayQueue.REPEAT_ONE && queue.advance(false) == null) {
                endOfQueue()
                return
            }
            main.removeCallbacks(saveTick)
            unregisterNoisy()
            abandonFocus()
            queueProgressChanged()
            startCurrent(false, 0)
            return
        }
        val p = player
        if (queue.repeat() == PlayQueue.REPEAT_ONE && p != null) {
            try {
                p.seekTo(0)
                p.start()
                playing = true
                updateSession()
                notifyChanged()
                return
            } catch (ignored: IllegalStateException) {
                // fall back to loading the track again
            }
        }
        if (queue.advance(false) == null) {
            endOfQueue()
        } else {
            queueProgressChanged()
            startCurrent(true, 0)
        }
    }

    /** The words for an error code, so that the message says why a song did not play. */
    private fun reasonFor(what: Int, extra: Int): String = when {
        what == WHY_TIMEOUT || extra == MediaPlayer.MEDIA_ERROR_TIMED_OUT -> getString(R.string.reason_timeout)
        what == WHY_OPEN -> getString(R.string.reason_open)
        extra == MediaPlayer.MEDIA_ERROR_IO -> getString(R.string.reason_io)
        extra == MediaPlayer.MEDIA_ERROR_UNSUPPORTED -> getString(R.string.reason_unsupported)
        extra == MediaPlayer.MEDIA_ERROR_MALFORMED -> getString(R.string.reason_malformed)
        else -> getString(R.string.reason_unknown, what, extra)
    }

    /** Rows of one song that were tried after the first one failed; cleared when a song starts or all fail. */
    private val twinsTried = HashSet<Long>()

    private fun onError(gen: Int, what: Int = 0, extra: Int = 0) {
        if (gen != generation) return
        main.removeCallbacks(prepareTimeout)
        val wasLoading = !prepared
        val failed = queue.current()
        if (failed != null && library.drives().isGone(failed)) {
            // Not the song's fault: its drive is away (the car was switched off). Stay at this song.
            if (wantPlay && wasLoading) Toast.makeText(this, R.string.toast_drive_gone, Toast.LENGTH_SHORT).show()
            waitForDrive(failed, if (pendingSeek > 0) pendingSeek else prefs.queuePosition())
            return
        }
        releasePlayer()
        playing = false
        prepared = false
        // A song that could not be opened one way is tried the other ways, each once. Some car radios open a
        // USB drive only one way: by address, by file path, or only when the app reads the file itself.
        if (wasLoading && failed != null && what != WHY_TIMEOUT) {
            val next = nextUntriedWay(failed)
            if (next != 0) {
                nextWay = next
                startCurrent(wantPlay, pendingSeek)
                return
            }
        }
        // Every way failed. The music library may list this song twice (old row from an earlier mount of the
        // USB drive): try the other row of the same song before giving up.
        if (wasLoading && failed != null && what != WHY_TIMEOUT) {
            val lib = Library.get(this)
            lib.markUnplayable(failed.id)
            for (alt in lib.twinsOf(failed)) {
                if (twinsTried.add(alt.id)) {
                    twinsTried.add(failed.id)
                    queue.replaceCurrent(alt)
                    triedFor = -1
                    triedMask = 0
                    queueChanged()
                    startCurrent(wantPlay, pendingSeek)
                    return
                }
            }
        }
        twinsTried.clear()
        val reason = reasonFor(what, extra)
        val ways = if (failed != null && triedFor == failed.id) Integer.bitCount(triedMask) else 0
        Diag.playFailed(
            (if (failed == null) "" else failed.title + ": ") + reason +
                (if (ways > 1) getString(R.string.diag_ways_tried, ways) else ""),
        )
        triedFor = -1   // a later try of this song starts again with the first way
        triedMask = 0
        if ((what == WHY_OPEN || extra == MediaPlayer.MEDIA_ERROR_IO) && Permissions.allFilesNeeded() &&
            !Permissions.hasAllFiles() && !prefs.askedAllFiles()
        ) {
            allFilesHint = true   // the library screen offers "All files access" once
        }
        errorStreak++
        // After the last try of the only song there is nothing to skip to; with more songs the usual limit applies.
        if (errorStreak > minOf(queue.size(), 5) || queue.size() <= 1) {
            errorStreak = 0
            wantPlay = false
            Toast.makeText(this, getString(R.string.toast_cant_play_reason, reason), Toast.LENGTH_LONG).show()
            updateSession()
            postNotification()
            notifyChanged()
            return
        }
        if (errorStreak == 1) Toast.makeText(this, R.string.toast_skipped, Toast.LENGTH_SHORT).show()
        if (queue.advance(true) == null) {
            endOfQueue()
        } else {
            queueProgressChanged()
            startCurrent(true, 0)
        }
    }

    /** Last track finished: park on the first track, paused, ready to play again. */
    private fun endOfQueue() {
        releasePlayer()
        playing = false
        prepared = false
        wantPlay = false
        pausedByFocus = false
        pendingSeek = 0
        queue.jumpTo(0)
        art = null
        queue.current()?.let { loadArt(it, ++generation) }
        main.removeCallbacks(saveTick)
        unregisterNoisy()
        abandonFocus()
        queueProgressChanged()
        updateMetadata()
        updateSession()
        postNotification()
        notifyChanged()
    }

    /** The song of this generation has been waiting to start; if it still is, it counts as an error. */
    private var timeoutGeneration = -1
    private val prepareTimeout = Runnable {
        if (timeoutGeneration == generation && player != null && !prepared) {
            Diag.count(Diag.PREPARE_TIMEOUT)
            onError(generation, WHY_TIMEOUT, 0)
        }
    }

    /** The way to open this song first: the one that worked before, if this song can use it. */
    private fun chooseWay(t: Track): Int = when {
        nextWay != 0 -> nextWay
        preferredWay == WAY_PATH && t.dir.isNotEmpty() -> WAY_PATH
        preferredWay == WAY_STREAM -> WAY_STREAM
        else -> WAY_URI
    }

    /** A way that was not tried yet for this song, or 0 when all were. */
    private fun nextUntriedWay(t: Track): Int {
        val mask = if (triedFor == t.id) triedMask else 0
        return when {
            mask and WAY_URI == 0 -> WAY_URI
            mask and WAY_PATH == 0 && t.dir.isNotEmpty() -> WAY_PATH
            mask and WAY_STREAM == 0 -> WAY_STREAM
            else -> 0
        }
    }

    /** Opens the song file in the app: through the music library first, then by its path. */
    @Throws(IOException::class)
    private fun openStream(t: Track): MediaDataSource {
        try {
            val pfd = contentResolver.openFileDescriptor(t.uri(), "r")
            if (pfd != null) return FileDataSource.of(pfd)
        } catch (e: IOException) {
            // not through the library: try the path below
        } catch (e: RuntimeException) {
            // not through the library: try the path below
        }
        if (t.dir.isNotEmpty()) return FileDataSource.of(t.path())
        throw IOException("the file cannot be read")
    }

    /** True once if "All files access" may fix the songs that did not play. The library screen shows the offer. */
    fun takeAllFilesHint(): Boolean {
        val hint = allFilesHint
        allFilesHint = false
        return hint
    }

    private fun releasePlayer() {
        main.removeCallbacks(prepareTimeout)
        generation++
        val old = player
        val file = songFile
        player = null
        songFile = null
        prepared = false
        if (old != null) {
            old.setOnPreparedListener(null)
            old.setOnCompletionListener(null)
            old.setOnErrorListener(null)
            try {
                old.setVolume(0f, 0f)   // silent at once; closing it can take a moment
            } catch (ignored: IllegalStateException) {
                // it was not playing
            }
        }
        if (old != null || file != null) worker.execute { close(old, file) }
    }

    /** Closes a finished player and the file it read from. Slow on some devices, so not on the main thread. */
    private fun close(old: MediaPlayer?, file: SongFile?) {
        try {
            old?.reset()
        } catch (ignored: IllegalStateException) {
            // nothing to reset
        }
        old?.release()
        try {
            file?.source?.close()
        } catch (ignored: IOException) {
            // already closed
        }
    }

    private fun stopAndRelease() {
        saveQueueNow()
        clearSleep()
        wantPlay = false
        playing = false
        pausedByFocus = false
        main.removeCallbacks(saveTick)
        saveProgress()
        releasePlayer()
        abandonFocus()
        unregisterNoisy()
        if (session.isActive) session.isActive = false
        updateSession()
        stopForeground(Service.STOP_FOREGROUND_REMOVE)
        foreground = false
        notificationShown = false
        notifications.cancel(NOTIFICATION_ID)
        notifyChanged()
        stopSelf()
    }

    private fun stopIfIdle() {
        if (!playing && !wantPlay && queue.current() == null) {
            stopForeground(Service.STOP_FOREGROUND_REMOVE)
            foreground = false
            stopSelf()
        }
    }

    // ---- audio focus and headphone unplugging ------------------------------------

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasFocus = false
                if (playing || wantPlay) pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                val p = player
                if (playing && p != null) {
                    pausedByFocus = true
                    try {
                        p.pause()
                    } catch (ignored: IllegalStateException) {
                        // already paused
                    }
                    playing = false
                    main.removeCallbacks(saveTick)
                    unregisterNoisy()
                    updateSession()
                    postNotification()
                    notifyChanged()
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                if (pausedByFocus) {
                    pausedByFocus = false
                    if (wantPlay) startPlayback()
                }
            }
            else -> {
                // LOSS_TRANSIENT_CAN_DUCK: Android lowers our volume by itself.
            }
        }
    }

    /** What Android said to our request for the sound: granted, delayed until it is free, or refused. */
    private fun requestFocus(): Int {
        if (hasFocus) return AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(focusListener, main)
            .build()
            .also { focusRequest = it }
        val result = audio.requestAudioFocus(req)
        hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return result
    }

    private fun abandonFocus() {
        val req = focusRequest
        if (req != null && hasFocus) audio.abandonAudioFocusRequest(req)
        hasFocus = false
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (playing) pause()
        }
    }

    private fun registerNoisy() {
        if (noisyRegistered) return
        val f = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(noisyReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(noisyReceiver, f)
        }
        noisyRegistered = true
    }

    private fun unregisterNoisy() {
        if (!noisyRegistered) return
        unregisterReceiver(noisyReceiver)
        noisyRegistered = false
    }

    // ---- media session -------------------------------------------------------------

    private val sessionCallback = object : MediaSession.Callback() {
        override fun onPlay() = play()

        override fun onPause() = pause()

        override fun onSkipToNext() = next(true)

        override fun onSkipToPrevious() = previous()

        override fun onSeekTo(pos: Long) = seekTo(pos.toInt())

        override fun onStop() = stopAndRelease()
    }

    private fun handleKey(keyCode: Int) {
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> play()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> pause()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> togglePlayPause()
            KeyEvent.KEYCODE_MEDIA_NEXT -> next(true)
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> previous()
            KeyEvent.KEYCODE_MEDIA_STOP -> stopAndRelease()
        }
    }

    private fun updateSession() {
        val b = buzz ?: BeatBuzz(this) { position() }.also { buzz = it }
        b.setTrack(queue.current())
        b.setPlaying(playing)
        val t = queue.current()
        val state = when {
            t == null -> PlaybackState.STATE_NONE
            playing -> PlaybackState.STATE_PLAYING
            wantPlay && !prepared -> PlaybackState.STATE_BUFFERING
            else -> PlaybackState.STATE_PAUSED
        }
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, position().toLong(), if (playing) 1f else 0f, SystemClock.elapsedRealtime())
                .build(),
        )
    }

    private fun updateMetadata() {
        val t = queue.current()
        val b = MediaMetadata.Builder()
        if (t != null) {
            b.putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration().toLong())
            art?.let { b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
        }
        session.setMetadata(b.build())
    }

    private fun loadArt(t: Track, gen: Int) {
        ArtLoader.get(this).loadAsync(t, ART_PX, { bitmap ->
            if (gen != generation || bitmap == null) return@loadAsync
            art = bitmap
            updateMetadata()
            if (queue.current() != null) postNotification()
            PlayerWidget.publish(this@PlaybackService, queue.current(), playing, art)
        }, { gen == generation })
    }

    private fun broadcastEffectSession(action: String) {
        if (audioSessionId <= 0) return
        sendBroadcast(
            Intent(action)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
        )
    }

    fun audioSession(): Int = audioSessionId

    // ---- notification --------------------------------------------------------------

    private fun openAppIntent(): PendingIntent {
        val i = Intent(this, LibraryActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent {
        val i = Intent(this, PlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this, requestCode, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun action(icon: Int, title: Int, action: String, code: Int): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(this, icon), getString(title), actionIntent(action, code))
            .build()

    private fun buildNotification(): Notification {
        val t = queue.current()
        val showPause = isPlaying()
        val b = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle(t?.title ?: getString(R.string.app_name))
            .setContentText(t?.artist ?: getString(R.string.notif_starting))
            .setContentIntent(openAppIntent())
            .setDeleteIntent(actionIntent(ACTION_STOP, 4))
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(action(R.drawable.ic_skip_previous, R.string.cd_previous, ACTION_PREVIOUS, 1))
            .addAction(
                if (showPause) action(R.drawable.ic_pause, R.string.cd_pause, ACTION_PLAY_PAUSE, 2)
                else action(R.drawable.ic_play, R.string.cd_play, ACTION_PLAY_PAUSE, 2),
            )
            .addAction(action(R.drawable.ic_skip_next, R.string.cd_next, ACTION_NEXT, 3))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
        art?.let { b.setLargeIcon(it) }
        return b.build()
    }

    private fun enterForeground(n: Notification) {
        notificationShown = true
        try {
            startService(Intent(this, PlaybackService::class.java))
        } catch (ignored: RuntimeException) {
            // Already started, or the system will not let a background app start itself.
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, n)
            }
            foreground = true
        } catch (e: RuntimeException) {
            notifications.notify(NOTIFICATION_ID, n)
        }
    }

    /** Foreground with a live notification while playing; a dismissible one while paused. */
    private fun postNotification() {
        val wantForeground = playing || wantPlay
        if (wantForeground) {
            val n = buildNotification()
            notificationShown = true
            if (foreground) notifications.notify(NOTIFICATION_ID, n) else enterForeground(n)
        } else if (notificationShown) {
            // Paused: keep the notification (so Play works from it) but let the user swipe it away.
            if (foreground) {
                stopForeground(Service.STOP_FOREGROUND_DETACH)
                foreground = false
            }
            if (queue.current() != null) {
                notifications.notify(NOTIFICATION_ID, buildNotification())
            } else {
                notifications.cancel(NOTIFICATION_ID)
            }
        }
    }

    // ---- saved state ---------------------------------------------------------------

    private val saveTick: Runnable = object : Runnable {
        override fun run() {
            saveProgress()
            if (playing) main.postDelayed(this, SAVE_EVERY_MS.toLong())
        }
    }

    private var queueSavePending = false
    private val queueSave = Runnable { saveQueueNow() }

    private fun queueChanged() {
        partial = false   // from here on it is the queue the user made
        // Many changes in a row (dragging songs, adding a few albums) are written once, a moment later.
        queueSavePending = true
        main.removeCallbacks(queueSave)
        main.postDelayed(queueSave, QUEUE_SAVE_DELAY_MS.toLong())
        notifyChanged()
    }

    /** Writes the queue now if a change is waiting to be written. */
    private fun saveQueueNow() {
        main.removeCallbacks(queueSave)
        if (!queueSavePending) return
        queueSavePending = false
        val t = queue.current()
        prefs.saveQueue(queue.tracks(), t?.id ?: -1, queue.isShuffle(), queue.repeat())
        prefs.setQueuePath(t?.path())
    }

    /** A different track became current: remember it at 0:00 without rewriting the id list. */
    private fun queueProgressChanged() {
        queue.current()?.let {
            prefs.saveProgress(it.id, 0)
            prefs.setQueuePath(it.path())
        }
    }

    private fun saveProgress() {
        queue.current()?.let { prefs.saveProgress(it.id, position()) }
    }

    private fun runWhenReady(r: Runnable) {
        library.whenLoaded {
            restoreQueue()
            r.run()
        }
    }

    private fun restoreQueue() {
        if (restored) return
        restored = true
        if (queue.size() > 0 && !partial) return
        partial = false
        val ids = prefs.queueIds()
        if (ids.isEmpty()) return
        val currentId = prefs.queueCurrent()
        val list = ArrayList<Track>(ids.size)
        var current = -1
        for (id in ids) {
            val t = library.byId(id) ?: continue
            if (id == currentId && current < 0) current = list.size
            list.add(t)
        }
        if (list.isEmpty()) {
            // The drive was read again and its songs have new ids: go on in the folder of the last song.
            val last = library.byPath(prefs.queuePath()) ?: return
            FolderTree.find(library.folderRoot(), last.dir)?.let { list.addAll(it.tracks) }
            current = list.indexOf(last)
            if (current < 0) return
        } else {
            partial = list.size < ids.size
        }
        queue.restore(list, maxOf(0, current), prefs.queueShuffle(), prefs.queueRepeat())
        pendingSeek = if (current >= 0) prefs.queuePosition() else 0
        queue.current()?.let { loadArt(it, generation) }
        updateMetadata()
        updateSession()
        notifyChanged()
    }

    private fun notifyChanged() {
        for (l in ArrayList(listeners)) l.onPlaybackChanged()
        PlayerWidget.publish(this, queue.current(), playing, art)
    }

    companion object {
        /** Opens and closes the songs one after the other, beside the work of the screen. */
        @JvmStatic
        var worker: Executor = Executors.newSingleThreadExecutor()

        /** How long after a new song its cover is given to the notification, the lock screen and the widget. */
        private const val ART_PAUSE_MS = 400L

        const val ACTION_PLAY_PAUSE = "com.musicplayer.lite.PLAY_PAUSE"
        const val ACTION_NEXT = "com.musicplayer.lite.NEXT"
        const val ACTION_PREVIOUS = "com.musicplayer.lite.PREVIOUS"
        const val ACTION_STOP = "com.musicplayer.lite.STOP"
        const val ACTION_MEDIA_BUTTON = "com.musicplayer.lite.MEDIA_BUTTON"

        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 1
        /** "Previous" restarts the song when it is further in than this. */
        private const val RESTART_MS = 3000
        private const val SAVE_EVERY_MS = 15000
        /** A song that has not started after this long is treated as one that cannot be played. */
        const val PREPARE_TIMEOUT_MS = 30000
        /** Queue changes that come close together are written once. */
        const val QUEUE_SAVE_DELAY_MS = 400
        private const val ART_PX = 512

        /** The sleep timer: off, stop at a set time, or stop when the song that is playing ends. */
        const val SLEEP_OFF = 0
        const val SLEEP_TIMED = 1
        const val SLEEP_END_OF_SONG = 2
        /** The music gets quieter over this long before the sleep timer pauses it. */
        const val SLEEP_FADE_MS = 6000
        private const val SLEEP_FADE_STEP_MS = 250

        /**
         * The ways to open a song. The content address from the music library is the default. If it does
         * not work the file path is tried, then the app reads the file itself and gives the bytes to the player.
         */
        const val WAY_URI = 1
        const val WAY_PATH = 2
        const val WAY_STREAM = 4

        /** Why the last song could not be played: a MediaPlayer error code, or one of the values below. */
        private const val WHY_OPEN = -9001
        private const val WHY_TIMEOUT = -9002
    }
}
