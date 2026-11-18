package com.musicplayer.lite

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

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

    fun uri(): Uri {
        var u = uri
        if (u == null) {
            u = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
            uri = u
        }
        return u!!
    }

    /** Tracks of one album share artwork, so cache by album when we know it. */
    fun artKey(): String = if (albumId > 0) "a$albumId" else "t$id"
}
