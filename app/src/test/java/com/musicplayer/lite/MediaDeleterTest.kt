package com.musicplayer.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.nio.file.Files

/** Deleting songs for good, for each way Android allows it. */
@RunWith(RobolectricTestRunner::class)
class MediaDeleterTest {

    @Test
    fun theMethodDependsOnTheAndroidVersion() {
        assertEquals("Android 11 and newer: the system asks", MediaDeleter.SYSTEM, MediaDeleter.planFor(30, false))
        assertEquals(MediaDeleter.SYSTEM, MediaDeleter.planFor(35, true))
        assertEquals("Android 10 with write access: direct", MediaDeleter.DIRECT, MediaDeleter.planFor(29, true))
        assertEquals("Android 8 with write access: direct", MediaDeleter.DIRECT, MediaDeleter.planFor(26, true))
        assertEquals(
            "without write access, ask for it first", MediaDeleter.NEEDS_PERMISSION, MediaDeleter.planFor(28, false),
        )
    }

    @Test
    fun urisAndIdsDescribeTheSongs() {
        val tracks = listOf(
            Track(5, "a", "x", "y", 1, 1, 1, "/m", "a.mp3"),
            Track(9, "b", "x", "y", 1, 1, 1, "/m", "b.mp3"),
        )
        assertEquals(2, MediaDeleter.uris(tracks).size)
        assertTrue(MediaDeleter.uris(tracks)[0].toString().endsWith("/5"))
        assertEquals(hashSetOf(5L, 9L), MediaDeleter.ids(tracks))
    }

    @Test
    fun directDeleteRemovesTheEntryAndTheFile() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        val dir = Files.createTempDirectory("songs").toFile()
        val file = File(dir, "Ember.mp3")
        assertTrue(file.createNewFile())

        // Song 5 is in the fake MediaStore, which reports the entry as removed (as the real one does,
        // together with the file); the helper also removes the file if it is still there.
        val gone = MediaDeleter.deleteDirect(app, listOf(track(5, file)))
        assertEquals(setOf(5L), gone)
        assertEquals(listOf(5L), TestMedia.DELETED)
        assertFalse("the file is gone too", file.exists())
    }

    @Test
    fun aFileMediaStoreDoesNotKnowIsStillDeleted() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        val dir = Files.createTempDirectory("songs").toFile()
        val file = File(dir, "Not in the library.mp3")
        assertTrue(file.createNewFile())

        val gone = MediaDeleter.deleteDirect(app, listOf(track(999, file)))
        assertEquals("the file was deleted, so the song is gone", setOf(999L), gone)
        assertFalse(file.exists())
    }

    @Test
    fun whenNothingCanBeDeletedTheSongStays() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        // Unknown to MediaStore and no such file on disk: nothing was deleted.
        val missing = Track(777, "x", "y", "z", 1, 1, 1, "/no/such/folder", "none.mp3")
        assertTrue(MediaDeleter.deleteDirect(app, arrayListOf(missing)).isEmpty())
    }

    private companion object {
        fun track(id: Long, file: File): Track =
            Track(id, "Song $id", "Artist", "Album", 1, 1000, 1, file.parent!!, file.name)
    }
}
