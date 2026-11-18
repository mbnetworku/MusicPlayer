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
}
