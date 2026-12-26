package com.musicplayer.lite

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import java.io.File

/** One audio file known to MediaStore. Immutable. */
class Track(
    @JvmField val id: Long,
    @JvmField val title: String,
    @JvmField val artist: String,
    @JvmField val album: String,
    @JvmField val albumId: Long,
    @JvmField val durationMs: Int,
    /** Disc*1000 + track number, as MediaStore stores it. 0 when unknown. */
    @JvmField val trackNo: Int,
    /** Absolute parent directory, no trailing slash ("" when unknown). */
    @JvmField val dir: String,
    @JvmField val fileName: String,
) {
    private var uri: Uri? = null

    fun path(): String = "$dir/$fileName"

    /** True for a song the app found on a drive by itself: Android's music library has no entry for it. */
    fun isFile(): Boolean = id >= FILE_IDS

    fun uri(): Uri {
        var u = uri
        if (u == null) {
            u = if (isFile()) Uri.fromFile(File(path()))
            else ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
            uri = u
        }
        return u!!
    }

    /** Tracks of one album share artwork, so cache by album when we know it. */
    fun artKey(): String = if (albumId > 0) "a$albumId" else "t$id"

    companion object {
        /** Ids from here on belong to songs without an entry in Android's music library, which counts from 1. */
        const val FILE_IDS = 1L shl 62

        /** The id of such a song: always the same for the same path, so a saved queue finds it again. */
        @JvmStatic
        fun idOf(path: String): Long {
            var h = -0x340d631b7bdddcdbL   // the FNV-1a hash
            for (ch in path) h = (h xor ch.code.toLong()) * 0x100000001b3L
            return FILE_IDS or (h and (FILE_IDS - 1))
        }
    }
}
