package com.musicplayer.lite

import android.media.MediaDataSource
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Lets the app read a song file itself and hand the bytes to the player. Some car radios let the
 * app open a file but not the player's own system process (or the other way round), so a song that
 * will not start any other way can still play like this.
 */
class FileDataSource private constructor(
    private val channel: FileChannel,
    private val owner: Closeable,
) : MediaDataSource() {

    @Throws(IOException::class)
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        if (position >= channel.size()) return -1
        val n = channel.read(ByteBuffer.wrap(buffer, offset, size), position)
        return if (n <= 0) -1 else n
    }

    @Throws(IOException::class)
    override fun getSize(): Long = channel.size()

    @Throws(IOException::class)
    override fun close() {
        owner.close()
    }

    companion object {
        /** Reads from a file descriptor, such as the one the music library gives for a song. */
        @JvmStatic
        fun of(pfd: ParcelFileDescriptor): FileDataSource {
            val input = FileInputStream(pfd.fileDescriptor)
            return FileDataSource(input.channel) {
                try {
                    input.close()
                } finally {
                    pfd.close()
                }
            }
        }

        /** Reads from a file by its path. */
        @JvmStatic
        @Throws(IOException::class)
        fun of(path: String): FileDataSource {
            val input = FileInputStream(path)
            return FileDataSource(input.channel, input)
        }
    }
}
