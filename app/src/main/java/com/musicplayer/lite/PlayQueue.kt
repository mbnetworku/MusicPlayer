package com.musicplayer.lite

import java.util.Collections
import java.util.Random

/**
 * The play order, shuffle and repeat rules. No Android dependencies besides
 * [Track], so it is unit-tested on the JVM.
 */
class PlayQueue @JvmOverloads constructor(private val rnd: Random = Random()) {
    /** The order the tracks were handed to us in; restored when shuffle goes off. */
    private val original = ArrayList<Track>()
    /** The order that will actually play. */
    private val order = ArrayList<Track>()
    private var pos = -1
    private var shuffle = false
    private var repeat = REPEAT_OFF
    private var version = 0

    /** Replaces the queue. With shuffle on, `start` still plays first. */
    fun set(tracks: List<Track>, start: Int, shuffleOn: Boolean) {
        version++
        original.clear()
        original.addAll(tracks)
        order.clear()
        shuffle = shuffleOn
        if (original.isEmpty()) {
            pos = -1
            return
        }
        val first = Fmt.clamp(start, 0, original.size - 1)
        if (shuffle) {
            buildShuffled(original[first])
            pos = 0
        } else {
            order.addAll(original)
            pos = first
        }
    }

    /** The playing track is swapped for another row of the same song (the first one could not be opened). */
    fun replaceCurrent(alt: Track) {
        if (pos < 0 || pos >= order.size) return
        val old = order[pos]
        order[pos] = alt
        val i = original.indexOf(old)
        if (i >= 0) original[i] = alt
        version++
    }

    /** Restores a saved queue: `tracks` is the order that was playing. */
    fun restore(tracks: List<Track>, index: Int, shuffleOn: Boolean, repeatMode: Int) {
        version++
        original.clear()
        original.addAll(tracks)
        order.clear()
        order.addAll(tracks)
        shuffle = shuffleOn
        repeat = repeatMode
        pos = if (tracks.isEmpty()) -1 else Fmt.clamp(index, 0, tracks.size - 1)
    }

    private fun buildShuffled(first: Track?) {
        val rest = ArrayList(original)
        if (first != null) rest.remove(first)
        Collections.shuffle(rest, rnd)
        order.clear()
        if (first != null) order.add(first)
        order.addAll(rest)
    }

    fun current(): Track? = if (pos >= 0 && pos < order.size) order[pos] else null

    fun size(): Int = order.size

    /** Changes whenever the list of tracks (not just the position) changes. */
    fun version(): Int = version

    fun position(): Int = pos

    /** The number of the playing song in the list it was started from, also while shuffle mixes the order. */
    fun number(): Int {
        val at = if (shuffle) indexOf(original, current()) else pos
        return (if (at >= 0) at else pos) + 1
    }

    fun tracks(): List<Track> = Collections.unmodifiableList(order)

    fun isShuffle(): Boolean = shuffle

    fun repeat(): Int = repeat

    fun setRepeat(mode: Int) {
        repeat = mode
    }

    fun cycleRepeat(): Int {
        repeat = (repeat + 1) % 3
        return repeat
    }

    /**
     * Moves to the next track. `user` is true for the Next button, false for
     * a track that finished by itself. Returns null when playback should stop.
     */
    fun advance(user: Boolean): Track? {
        if (order.isEmpty()) return null
        if (!user && repeat == REPEAT_ONE) return current()
        if (pos + 1 < order.size) {
            pos++
            return current()
        }
        if (repeat == REPEAT_ALL || user) {
            if (shuffle && order.size > 1) {
                version++
                reshuffle()
            }
            pos = 0
            return current()
        }
        return null
    }

    /** Moves to the previous track (or stays on the first one). */
    fun retreat(): Track? {
        if (order.isEmpty()) return null
        if (pos > 0) {
            pos--
        } else if (repeat == REPEAT_ALL) {
            pos = order.size - 1
        }
        return current()
    }

    private fun reshuffle() {
        val last = order[order.size - 1]
        Collections.shuffle(order, rnd)
        if (order[0] === last) {
            Collections.swap(order, 0, 1 + rnd.nextInt(order.size - 1))
        }
    }

    fun jumpTo(index: Int) {
        if (index >= 0 && index < order.size) pos = index
    }

    fun setShuffle(on: Boolean) {
        if (on == shuffle) return
        shuffle = on
        if (order.isEmpty()) return
        version++
        val cur = current()
        if (on) {
            buildShuffled(cur)
            pos = 0
        } else {
            order.clear()
            order.addAll(original)
            pos = maxOf(0, indexOf(order, cur))
        }
    }

    /** Inserts right after the current track. */
    fun playNext(t: Track) {
        if (order.isEmpty()) {
            set(listOf(t), 0, false)
            return
        }
        val cur = current()
        version++
        order.add(pos + 1, t)
        val oi = indexOf(original, cur)
        original.add(if (oi < 0) original.size else oi + 1, t)
    }

    fun add(t: Track) {
        if (order.isEmpty()) {
            set(listOf(t), 0, false)
            return
        }
        version++
        order.add(t)
        original.add(t)
    }

    /** Removes the entry at `index`. Returns true when it was the current track. */
    fun remove(index: Int): Boolean {
        if (index < 0 || index >= order.size) return false
        version++
        val t = order.removeAt(index)
        val oi = indexOf(original, t)
        if (oi >= 0) original.removeAt(oi)
        if (index < pos) {
            pos--
            return false
        }
        if (index == pos) {
            if (pos >= order.size) pos = order.size - 1
            return true
        }
        return false
    }

    companion object {
        const val REPEAT_OFF = 0
        const val REPEAT_ALL = 1
        const val REPEAT_ONE = 2

        private fun indexOf(list: List<Track>, t: Track?): Int {
            for (i in list.indices) {
                if (list[i] === t) return i
            }
            return -1
        }
    }
}
