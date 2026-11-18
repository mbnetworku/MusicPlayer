package com.musicplayer.lite

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayQueueTest {

    @Test
    fun startsAtRequestedTrackAndPlaysInOrder() {
        val q = queue(5, 2)
        assertEquals(2L, q.current()!!.id)
        assertEquals(3L, q.advance(false)!!.id)
        assertEquals(4L, q.advance(false)!!.id)
        assertNull("end of queue with repeat off stops", q.advance(false))
        assertEquals("position is unchanged when stopping", 4L, q.current()!!.id)
    }

    @Test
    fun emptyQueueHasNoCurrent() {
        val q = PlayQueue()
        assertNull(q.current())
        assertNull(q.advance(true))
        assertNull(q.retreat())
        assertEquals(0, q.size())
    }

    @Test
    fun repeatAllWrapsAround() {
        val q = queue(3, 2)
        q.setRepeat(PlayQueue.REPEAT_ALL)
        assertEquals(0L, q.advance(false)!!.id)
    }

    @Test
    fun repeatOneStaysOnAutoAdvanceButNextButtonMoves() {
        val q = queue(3, 1)
        q.setRepeat(PlayQueue.REPEAT_ONE)
        assertEquals(1L, q.advance(false)!!.id)
        assertEquals(2L, q.advance(true)!!.id)
    }

    @Test
    fun nextButtonWrapsEvenWithRepeatOff() {
        val q = queue(3, 2)
        assertEquals(0L, q.advance(true)!!.id)
    }

    @Test
    fun previousStopsAtFirstUnlessRepeatAll() {
        val q = queue(3, 0)
        assertEquals(0L, q.retreat()!!.id)
        q.setRepeat(PlayQueue.REPEAT_ALL)
        assertEquals(2L, q.retreat()!!.id)
        assertEquals(1L, q.retreat()!!.id)
    }

    @Test
    fun repeatCyclesOffAllOne() {
        val q = queue(2, 0)
        assertEquals(PlayQueue.REPEAT_ALL, q.cycleRepeat())
        assertEquals(PlayQueue.REPEAT_ONE, q.cycleRepeat())
        assertEquals(PlayQueue.REPEAT_OFF, q.cycleRepeat())
    }

    @Test
    fun shuffleKeepsEveryTrackOnceAndStartTrackFirst() {
        val q = PlayQueue(Random(7))
        q.set(tracks(20), 13, true)
        assertEquals(13L, q.current()!!.id)
        assertEquals(0, q.position())
        val seen = HashSet<Long>()
        for (t in q.tracks()) seen.add(t.id)
        assertEquals(20, seen.size)
        assertEquals(20, q.size())
    }

    @Test
    fun turningShuffleOffRestoresOriginalOrderAtCurrentTrack() {
        val q = PlayQueue(Random(7))
        q.set(tracks(10), 4, true)
        q.advance(false)
        q.advance(false)
        val playing = q.current()!!
        q.setShuffle(false)
        assertFalse(q.isShuffle())
        assertSame(playing, q.current())
        assertEquals(playing.id, q.position().toLong())
        for (i in 0 until q.size()) assertEquals(i.toLong(), q.tracks()[i].id)
    }

    @Test
    fun turningShuffleOnKeepsCurrentTrackPlaying() {
        val q = queue(10, 6)
        q.setShuffle(true)
        assertEquals(6L, q.current()!!.id)
        assertEquals(0, q.position())
    }

    @Test
    fun reshuffleOnWrapDoesNotRepeatTheLastTrackFirst() {
        for (seed in 0 until 50) {
            val q = PlayQueue(Random(seed.toLong()))
            q.set(tracks(4), 0, true)
            q.setRepeat(PlayQueue.REPEAT_ALL)
            repeat(3) { q.advance(false) } // play through to the last track
            val last = q.current()!!
            val first = q.advance(false)!! // wraps and reshuffles
            assertNotEquals("seed $seed", last.id, first.id)
        }
    }

    @Test
    fun playNextInsertsRightAfterCurrent() {
        val q = queue(3, 1)
        val extra = track(99)
        q.playNext(extra)
        assertEquals(99L, q.advance(false)!!.id)
        assertEquals(2L, q.advance(false)!!.id)
        q.setShuffle(true)
        q.setShuffle(false)
        assertTrue("still in the unshuffled list", q.tracks().contains(extra))
    }

    @Test
    fun addAppendsToTheEnd() {
        val q = queue(2, 0)
        q.add(track(50))
        assertEquals(3, q.size())
        assertEquals(50L, q.tracks()[2].id)
    }

    @Test
    fun addToEmptyQueueMakesItCurrent() {
        val q = PlayQueue()
        q.add(track(5))
        assertEquals(5L, q.current()!!.id)
    }

    @Test
    fun removeBeforeCurrentKeepsCurrentTrack() {
        val q = queue(5, 3)
        assertFalse(q.remove(0))
        assertEquals(3L, q.current()!!.id)
        assertEquals(2, q.position())
    }

    @Test
    fun removeCurrentReportsItAndMovesToNext() {
        val q = queue(5, 2)
        assertTrue(q.remove(2))
        assertEquals(3L, q.current()!!.id)
    }

    @Test
    fun removeCurrentAtEndMovesToNewLastTrack() {
        val q = queue(3, 2)
        assertTrue(q.remove(2))
        assertEquals(1L, q.current()!!.id)
    }

    @Test
    fun removingEverythingLeavesNoCurrent() {
        val q = queue(1, 0)
        assertTrue(q.remove(0))
        assertNull(q.current())
        assertEquals(0, q.size())
    }

    @Test
    fun removeAfterCurrentDoesNotMoveIt() {
        val q = queue(5, 1)
        assertFalse(q.remove(4))
        assertEquals(1L, q.current()!!.id)
    }

    @Test
    fun versionChangesWhenTheListChangesButNotWhenMoving() {
        val q = queue(5, 0)
        val v = q.version()
        q.advance(false)
        q.jumpTo(3)
        assertEquals(v, q.version())
        q.add(track(9))
        assertNotEquals(v, q.version())
        val v2 = q.version()
        q.remove(0)
        assertNotEquals(v2, q.version())
    }

    @Test
    fun restoreRebuildsTheQueueAtTheSavedTrack() {
        val q = PlayQueue()
        q.restore(tracks(6), 4, true, PlayQueue.REPEAT_ALL)
        assertEquals(4L, q.current()!!.id)
        assertTrue(q.isShuffle())
        assertEquals(PlayQueue.REPEAT_ALL, q.repeat())
    }

    @Test
    fun startIndexIsClamped() {
        val q = PlayQueue()
        q.set(tracks(3), 99, false)
        assertEquals(2L, q.current()!!.id)
        q.set(tracks(3), -4, false)
        assertEquals(0L, q.current()!!.id)
    }

    private companion object {
        fun track(id: Int): Track =
            Track(id.toLong(), "T$id", "Artist", "Album", 1, 1000, id, "/music", "f$id.mp3")

        fun tracks(n: Int): MutableList<Track> {
            val out = ArrayList<Track>()
            for (i in 0 until n) out.add(track(i))
            return out
        }

        fun queue(n: Int, start: Int): PlayQueue {
            val q = PlayQueue(Random(42))
            q.set(tracks(n), start, false)
            return q
        }
    }
}
