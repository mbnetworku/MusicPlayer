package com.musicplayer.lite

import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

/**
 * Deletes songs for good. How that works depends on the Android version:
 *  - Android 11 and newer: the system deletes the files after the user confirms its own
 *    dialog (apps may not delete other apps' media silently).
 *  - Android 10 and older: the app deletes them itself, once it has write access.
 * Either way the files are gone at once; nothing goes to a recycle bin.
 */
object MediaDeleter {
    /** Android 10 and older, with write access: delete directly. */
    const val DIRECT = 0
    /** Android 10 and older, without write access: ask for it first. */
    const val NEEDS_PERMISSION = 1
    /** Android 11 and newer: hand the list to the system's delete request. */
    const val SYSTEM = 2

    @JvmStatic
    fun planFor(sdk: Int, hasWriteAccess: Boolean): Int {
        if (sdk >= 30) return SYSTEM
        return if (hasWriteAccess) DIRECT else NEEDS_PERMISSION
    }

    @JvmStatic
    fun uris(tracks: List<Track>): List<Uri> = tracks.map { it.uri() }

    @JvmStatic
    fun ids(tracks: List<Track>): Set<Long> {
        val out = HashSet<Long>()
        for (t in tracks) out.add(t.id)
        return out
    }

    /** Android 11 and newer: the system's "delete these files?" request. Throws if it cannot be made. */
    @JvmStatic
    fun systemRequest(resolver: ContentResolver, tracks: List<Track>): IntentSender {
        if (Build.VERSION.SDK_INT < 30) throw UnsupportedOperationException("needs Android 11")
        return MediaStore.createDeleteRequest(resolver, uris(tracks)).intentSender
    }

    /**
     * Android 10 and older: deletes each file and its MediaStore entry. Returns the ids of the
     * songs that are really gone.
     */
    @JvmStatic
    fun deleteDirect(c: Context, tracks: List<Track>): Set<Long> {
        val resolver = c.contentResolver
        val gone = HashSet<Long>()
        for (t in tracks) {
            // MediaStore removes the file together with its entry when it is allowed to.
            val entryRemoved = tryDelete(resolver, t.uri())
            val file = File(t.path())
            val fileDeleted = file.exists() && file.delete()
            if (entryRemoved) {
                gone.add(t.id)
            } else if (fileDeleted) {
                tryDelete(resolver, t.uri())   // drop the now stale entry; a media scan would too
                gone.add(t.id)
            }
        }
        return gone
    }

    private fun tryDelete(resolver: ContentResolver, uri: Uri): Boolean =
        try {
            resolver.delete(uri, null, null) > 0
        } catch (e: RuntimeException) {
            false   // not allowed to touch this entry
        }
}
