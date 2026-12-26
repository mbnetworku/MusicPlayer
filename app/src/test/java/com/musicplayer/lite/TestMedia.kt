package com.musicplayer.lite

import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
import android.widget.ListView
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** A fake MediaStore with five songs in three folders, for the Robolectric smoke tests. */
object TestMedia {
    /** id, title, artist, album, albumId, durationMs, track, path */
    @JvmField
    val SONGS: Array<Array<Any>> = arrayOf(
        arrayOf(1L, "Midnight Drive", "Neon Harbor", "Afterglow", 10L, 222000, 1, "/storage/emulated/0/Music/Afterglow/01 Midnight Drive.mp3"),
        arrayOf(2L, "Glass Cities", "Neon Harbor", "Afterglow", 10L, 245000, 2, "/storage/emulated/0/Music/Afterglow/02 Glass Cities.mp3"),
        arrayOf(3L, "Highway Hymn", "The Gravel Kings", "Open Road", 11L, 271000, 1, "/storage/emulated/0/Music/Open Road/01 Highway Hymn.mp3"),
        arrayOf(4L, "Sunday Static", "Lumen", "Quiet Signals", 12L, 312000, 1, "/storage/emulated/0/Music/Quiet Signals/01 Sunday Static.mp3"),
        arrayOf(5L, "Ember", "Okoro", "Fieldwork", 13L, 361000, 1, "/storage/1234-ABCD/Songs/Ember.mp3"),
    )

    /** More rows, in the same form as [SONGS], that a test adds (cleared by [resetSingletons]). */
    @JvmField
    val EXTRA: MutableList<Array<Any>> = ArrayList()

    /** True while the fake MediaStore lists nothing at all (cleared by [resetSingletons]). */
    @JvmField
    var HIDDEN = false

    /** The ids of the songs the fake MediaStore was asked to delete. */
    @JvmField
    val DELETED: MutableList<Long> = ArrayList()

    class Provider : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?,
        ): Cursor {
            val columns = projection!!
            val c = MatrixCursor(columns)
            for (s in if (HIDDEN) emptyList() else SONGS.toList() + EXTRA) {
                c.addRow(Array(columns.size) { value(columns[it], s) })
            }
            return c
        }

        override fun getType(uri: Uri): String = "audio/mpeg"

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int {
            // Deleting a known song succeeds and is recorded; anything else deletes nothing.
            val id = uri.lastPathSegment?.toLongOrNull() ?: return 0
            if (SONGS.any { it[0] as Long == id }) {
                DELETED.add(id)
                return 1
            }
            return 0
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

        private companion object {
            fun value(column: String, s: Array<Any>): Any? {
                val path = s[7] as String
                return when (column) {
                    MediaStore.Audio.Media._ID -> s[0]
                    MediaStore.Audio.Media.TITLE -> s[1]
                    MediaStore.Audio.Media.ARTIST -> s[2]
                    MediaStore.Audio.Media.ALBUM -> s[3]
                    MediaStore.Audio.Media.ALBUM_ID -> s[4]
                    MediaStore.Audio.Media.DURATION -> s[5]
                    MediaStore.Audio.Media.TRACK -> s[6]
                    MediaStore.Audio.Media.DATA -> path
                    MediaStore.Audio.Media.DISPLAY_NAME -> path.substring(path.lastIndexOf('/') + 1)
                    MediaStore.Audio.Media.VOLUME_NAME -> "external_primary"
                    else -> null
                }
            }
        }
    }

    /** The app keeps one Library, Prefs and ArtLoader per process; tests need fresh ones. */
    @JvmStatic
    fun resetSingletons() {
        DELETED.clear()
        EXTRA.clear()
        HIDDEN = false
        EqBarsView.resetClock()
        Diag.reset()
        PlayerWidget.forgetPublished()
        for (c in arrayOf(Library::class.java, Prefs::class.java, ArtLoader::class.java, Updater::class.java, Favorites::class.java)) {
            try {
                val f = c.getDeclaredField("instance")
                f.isAccessible = true
                f.set(null, null)
            } catch (e: ReflectiveOperationException) {
                throw AssertionError(e)
            }
        }
    }

    /** Grants the audio permission and installs the fake provider. */
    @JvmStatic
    fun install(app: Application) {
        PlaybackService.worker = java.util.concurrent.Executor { it.run() }   // at once, so that nothing runs on after a test
        resetSingletons()
        shadowOf(app).grantPermissions(Library.audioPermission())
        Robolectric.setupContentProvider(Provider::class.java, MediaStore.AUTHORITY)
    }

    /** Waits for the library's background load and lets the main thread deliver the result. */
    @JvmStatic
    fun awaitLibrary(library: Library) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!library.isLoaded() && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        ShadowLooper.idleMainLooper()
        if (!library.isLoaded()) throw AssertionError("library did not load")
    }

    /** Makes [service] what the activities bind to. */
    @JvmStatic
    fun exposeService(app: Application, service: PlaybackService) {
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, PlaybackService::class.java), service.onBind(null),
        )
    }

    @JvmStatic
    fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** The position, in a list, of the n-th song row (the list also holds a Play row and letter rows). */
    @JvmStatic
    fun songPos(list: ListView, n: Int): Int {
        var seen = 0
        for (i in 0 until list.adapter.count) {
            val r = list.adapter.getItem(i) as RowAdapter.Row
            if (r.type == RowAdapter.TRACK && seen++ == n) return i
        }
        throw AssertionError("no song row number $n")
    }
}
