package com.musicplayer.lite

import android.content.Context
import android.media.MediaMetadataRetriever
import java.io.File

/** Makes songs out of files on a drive that Android's music library does not list. */
object DriveReader {

    /** The song as its file name tells it. Quick: the file is not opened. */
    @JvmStatic
    fun byName(c: Context, f: File): Track = make(c, f, null, null, null, 0, 0)

    /** The songs with the title, artist, album and length from inside the files. Stops when [go] says no. */
    @JvmStatic
    fun withTitles(c: Context, paths: List<String>, go: () -> Boolean): List<Track> {
        val r = MediaMetadataRetriever()
        try {
            return paths.mapIndexed { i, path ->
                val f = File(path)
                if (i % 20 == 0 && !go()) return paths.map { byName(c, File(it)) }
                try {
                    r.setDataSource(path)
                    make(
                        c, f, r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                        number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)),
                        number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                    )
                } catch (e: RuntimeException) {
                    byName(c, f)   // a file without readable titles still has its name
                }
            }
        } finally {
            try {
                r.release()
            } catch (ignored: Exception) {
                // nothing left to free
            }
        }
    }

    /** Puts one song together; what the file does not say is taken from its name and folder. */
    private fun make(c: Context, f: File, title: String?, artist: String?, album: String?, ms: Int, no: Int): Track = Track(
        Track.idOf(f.path),
        title?.trim().takeUnless { it.isNullOrEmpty() } ?: f.nameWithoutExtension,
        artist?.trim().takeUnless { it.isNullOrEmpty() } ?: c.getString(R.string.unknown_artist),
        album?.trim().takeUnless { it.isNullOrEmpty() } ?: f.parentFile?.name ?: c.getString(R.string.unknown_album),
        0, ms, no, f.parent ?: "", f.name,
    )

    /** The number at the start of a text like "3/12"; 0 when there is none. */
    private fun number(s: String?): Int = s?.trim()?.takeWhile { it in '0'..'9' }?.toIntOrNull() ?: 0
}
