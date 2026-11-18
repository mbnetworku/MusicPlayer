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
}
