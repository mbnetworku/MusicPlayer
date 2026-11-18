package com.musicplayer.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SameFileTest {
    @Test
    fun oneUsbFileUnderTwoMountPointsIsTheSameFile() {
        assertEquals(
            Library.sameFileKey("/storage/AB12-CD34/Music", "a.mp3", 1000),
            Library.sameFileKey("/mnt/media_rw/AB12-CD34/Music", "a.mp3", 1000),
        )
    }

    @Test
    fun differentFilesStayDifferent() {
        assertNotEquals(
            Library.sameFileKey("/storage/AB12-CD34/Music", "a.mp3", 1000),
            Library.sameFileKey("/storage/AB12-CD34/Other", "a.mp3", 1000),
        )
        assertNotEquals(
            Library.sameFileKey("/storage/AB12-CD34/Music", "a.mp3", 1000),
            Library.sameFileKey("/storage/AB12-CD34/Music", "a.mp3", 2000),
        )
    }

    @Test
    fun aSongInTheLibraryThreeTimesShowsOnceInTheSongsList() {
        val input = listOf(
            Track(1, "Oe Oemani Qismata", "Sana", "Vol. 23", 1, 200000, 0, "/a", "x.mp3"),
            Track(2, "Oe Oemani Qismata", "Sana", "Vol. 23", 1, 200400, 0, "/b", "x.mp3"),
            Track(3, "Oe Oemani Qismata", "Sana", "Vol. 23", 1, 200900, 0, "/c", "y.mp3"),
            Track(4, "Another", "Sana", "Vol. 23", 1, 200000, 0, "/a", "z.mp3"),
        )
        val out = Library.withoutRepeats(input)
        assertEquals(2, out.size)
        assertEquals(1L, out[0].id)
        assertEquals(4L, out[1].id)
    }

    @Test
    fun aRowThatCannotBeOpenedIsSwappedForItsTwinInTheQueue() {
        val a = Track(1, "S", "A", "B", 1, 1000, 0, "/old", "s.mp3")
        val twin = Track(2, "S", "A", "B", 1, 1000, 0, "/new", "s.mp3")
        val other = Track(3, "T", "A", "B", 1, 1000, 0, "/new", "t.mp3")
        val q = PlayQueue()
        q.set(listOf(a, other), 0, false)
        q.replaceCurrent(twin)
        assertEquals(2L, q.current()!!.id)
        assertEquals(3L, q.advance(true)!!.id)
        assertEquals(2L, q.tracks()[0].id)
    }
}
