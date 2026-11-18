package com.musicplayer.lite

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reads a song's own file and measures how heavy its bass is (see [BassEnvelope]). It decodes
 * the whole file once, on a background thread, at low priority. Nothing is recorded or kept: only
 * about twenty numbers for each second of the song.
 */
object EnvelopeDecoder {
    /** A song longer than this is not read: the whole file would have to be decoded, which takes too long. */
    const val MAX_DURATION_MS = 40L * 60 * 1000

    /** The envelope of `track`, or null when the file cannot be read or `cancel` was set. */
    @JvmStatic
    fun decode(context: Context, track: Track, cancel: AtomicBoolean): FloatArray? {
        if (cancel.get()) return null   // cancelled while it waited: do not even open the file
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, track.uri(), null)
            var audio = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/")) {
                    audio = i
                    format = f
                    break
                }
            }
            if (audio < 0 || format == null) return null
            extractor.selectTrack(audio)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()

            var rate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var envelope = BassEnvelope(rate, channels)
            val pcm = ShortArray(8192)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (cancel.get()) return null
                if (!inputDone) {
                    val input = c.dequeueInputBuffer(5000)
                    if (input >= 0) {
                        val buf = c.getInputBuffer(input)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            c.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val out = c.dequeueOutputBuffer(info, 5000)
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val now = c.outputFormat
                    if (now.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = now.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (now.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = now.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    envelope = BassEnvelope(rate, channels)
                } else if (out >= 0) {
                    val buf = c.getOutputBuffer(out)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val shorts = buf.order(ByteOrder.nativeOrder()).asShortBuffer()
                        while (shorts.hasRemaining()) {
                            val n = minOf(pcm.size, shorts.remaining())
                            shorts.get(pcm, 0, n)
                            envelope.feed(pcm, n)
                        }
                    }
                    c.releaseOutputBuffer(out, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }
            val result = envelope.finish()
            return if (result.isEmpty()) null else result
        } catch (e: Exception) {
            return null   // a file this phone cannot decode: no buzz for this song
        } finally {
            try {
                codec?.let {
                    it.stop()
                    it.release()
                }
            } catch (ignored: Exception) {
                // Already gone.
            }
            extractor.release()
        }
    }
}
