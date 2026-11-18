package com.musicplayer.lite;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class SameFileTest {
    @Test
    public void oneUsbFileUnderTwoMountPointsIsTheSameFile() {
        assertEquals(Library.sameFileKey("/storage/AB12-CD34/Music", "a.mp3", 1000),
                Library.sameFileKey("/mnt/media_rw/AB12-CD34/Music", "a.mp3", 1000));
    }

    @Test
    public void differentFilesStayDifferent() {
        assertNotEquals(Library.sameFileKey("/storage/AB12-CD34/Music", "a.mp3", 1000),
                Library.sameFileKey("/storage/AB12-CD34/Other", "a.mp3", 1000));
        assertNotEquals(Library.sameFileKey("/storage/AB12-CD34/Music", "a.mp3", 1000),
                Library.sameFileKey("/storage/AB12-CD34/Music", "a.mp3", 2000));
    }

    @Test
    public void aSongInTheLibraryThreeTimesShowsOnceInTheSongsList() {
        java.util.List<Track> in = new java.util.ArrayList<>();
        in.add(new Track(1, "Oe Oemani Qismata", "Sana", "Vol. 23", 1, 200000, 0, "/a", "x.mp3"));
        in.add(new Track(2, "Oe Oemani Qismata", "Sana", "Vol. 23", 1, 200400, 0, "/b", "x.mp3"));
        in.add(new Track(3, "Oe Oemani Qismata", "Sana", "Vol. 23", 1, 200900, 0, "/c", "y.mp3"));
        in.add(new Track(4, "Another", "Sana", "Vol. 23", 1, 200000, 0, "/a", "z.mp3"));
        java.util.List<Track> out = Library.withoutRepeats(in);
        assertEquals(2, out.size());
        assertEquals(1, out.get(0).id);
        assertEquals(4, out.get(1).id);
    }

    @Test
    public void aRowThatCannotBeOpenedIsSwappedForItsTwinInTheQueue() {
        Track a = new Track(1, "S", "A", "B", 1, 1000, 0, "/old", "s.mp3");
        Track twin = new Track(2, "S", "A", "B", 1, 1000, 0, "/new", "s.mp3");
        Track other = new Track(3, "T", "A", "B", 1, 1000, 0, "/new", "t.mp3");
        PlayQueue q = new PlayQueue();
        q.set(java.util.Arrays.asList(a, other), 0, false);
        q.replaceCurrent(twin);
        assertEquals(2, q.current().id);
        assertEquals(3, q.advance(true).id);
        assertEquals(2, q.tracks().get(0).id);
    }
}
