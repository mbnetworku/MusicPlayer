package com.musicplayer.lite

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.VibrationEffect
import android.os.Vibrator
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.IntSupplier

/**
 * The phone buzzes with the music, if the user switched it on in Settings: a buzz on the strong low
 * notes of the song (the drums and the bass), stronger for heavier music and none for quiet parts.
 * The bass is measured from the song's own file (see [EnvelopeDecoder]), not from the
 * microphone. Used from the main thread.
 */
class BeatBuzz(private val context: Context, private val positionMs: IntSupplier) {
    private val handler = Handler(Looper.getMainLooper())
    private val tick = Runnable { step() }
    private val cache = object : LinkedHashMap<Long, FloatArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, FloatArray>?): Boolean = size > KEEP
    }
    private var worker: ExecutorService? = null
    private var cancel = AtomicBoolean()

    private var playing = false
    private var ticking = false
    private var trackId = -1L
    private var envelope: FloatArray? = null
    private var buzzes = 0
    private var lastStrength = 0

    /** The song that is current now. The bass of a new song is measured in the background. */
    fun setTrack(track: Track?) {
        val id = track?.id ?: -1L
        if (id == trackId) return
        trackId = id
        envelope = null
        cancel.set(true)
        cancel = AtomicBoolean()
        if (track == null || !Prefs.get(context).vibratePlaying()) return
        if (!hasVibrator()) return   // nothing could buzz, so the file is not read at all
        if (track.durationMs > EnvelopeDecoder.MAX_DURATION_MS) {
            Diag.count(Diag.BASS_TOO_LONG)   // a very long recording: reading all of it would take too long
            return
        }
        val known = cache[id]
        if (known != null) {
            envelope = known
            return
        }
        val mine = cancel
        val w = worker ?: Executors.newSingleThreadExecutor { r ->
            val t = Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                r.run()
            }, "bass-reader")
            t.isDaemon = true
            t
        }.also { worker = it }
        w.execute {
            if (mine.get()) return@execute   // the song changed while this waited its turn
            val result = EnvelopeDecoder.decode(context, track, mine)
            handler.post {
                if (mine.get() || result == null) return@post
                cache[id] = result
                if (id == trackId) {
                    envelope = result
                    startTicking()
                }
            }
        }
    }

    private fun hasVibrator(): Boolean {
        val v = context.getSystemService(Vibrator::class.java)
        return v != null && v.hasVibrator()
    }

    /** Tell it whether music is playing now. */
    fun setPlaying(playing: Boolean) {
        this.playing = playing
        if (playing) startTicking() else stopTicking()
    }

    fun stop() {
        stopTicking()
        cancel.set(true)
        worker?.shutdownNow()
        worker = null
    }

    /** How many buzzes were made (for the tests). */
    fun buzzes(): Int = buzzes

    /** For the tests: use this envelope for the current song. */
    fun useEnvelope(values: FloatArray?) {
        envelope = values
        startTicking()
    }

    private fun startTicking() {
        if (ticking || !playing || envelope == null || !Prefs.get(context).vibratePlaying()) return
        ticking = true
        handler.postDelayed(tick, STEP_MS)
    }

    private fun stopTicking() {
        ticking = false
        handler.removeCallbacks(tick)
    }

    private fun step() {
        if (!ticking) return
        val env = envelope
        if (!playing || env == null || !Prefs.get(context).vibratePlaying()) {
            stopTicking()
            return
        }
        // A little ahead of the sound: the motor needs a moment before the buzz is felt.
        val strength = BassEnvelope.strengthAt(env, (positionMs.asInt + BassEnvelope.LEAD_MS) / STEP_MS.toInt())
        if (strength > 0) buzz(strength)
        handler.postDelayed(tick, STEP_MS)
    }

    private fun buzz(strength: Int) {
        buzzes++
        lastStrength = strength
        val v = context.getSystemService(Vibrator::class.java)
        if (v == null || !v.hasVibrator()) return
        val amplitude = if (v.hasAmplitudeControl()) strength else VibrationEffect.DEFAULT_AMPLITUDE
        v.vibrate(VibrationEffect.createOneShot(BassEnvelope.durationMs(strength).toLong(), amplitude))
    }

    fun lastStrength(): Int = lastStrength

    private companion object {
        const val STEP_MS: Long = BassEnvelope.WINDOW_MS.toLong()
        /** The envelopes of the last few songs, so that a song that comes back needs no new reading. */
        const val KEEP = 6
    }
}
