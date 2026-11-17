package com.musicplayer.lite;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.List;

/** One file is one song, even when the phone's music library lists it twice. */
@RunWith(RobolectricTestRunner.class)
public class LibraryDuplicatesTest {
    @Test
    public void aFileListedTwiceIsShownOnce() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        TestMedia.install(app);
        TestMedia.listFirstSongTwice = true;
        Library lib = Library.get(app);
        lib.refresh();
        TestMedia.awaitLibrary(lib);
        assertEquals("the library had one extra row", TestMedia.SONGS.length, lib.tracks().size());
        int count = 0;
        for (Track t : lib.tracks()) if (t.title.equals("Midnight Drive")) count++;
        assertEquals(1, count);
    }

    @Test
    public void onlyTheSamePathCountsAsTheSameFile() {
        List<Track> list = new ArrayList<>();
        list.add(new Track(1, "A", "x", "y", 1, 1000, 1, "/m/one", "a.mp3"));
        list.add(new Track(2, "A", "x", "y", 1, 1000, 1, "/m/two", "a.mp3"));   // same name, other folder
        list.add(new Track(3, "A", "x", "y", 1, 1000, 1, "/m/one", "a.mp3"));   // the same file again
        list.add(new Track(4, "B", "x", "y", 1, 1000, 1, "", "b.mp3"));          // folder unknown: kept
        list.add(new Track(5, "B", "x", "y", 1, 1000, 1, "", "b.mp3"));
        Library.removeDuplicateFiles(list);
        List<Long> ids = new ArrayList<>();
        for (Track t : list) ids.add(t.id);
        assertEquals(java.util.Arrays.asList(1L, 2L, 4L, 5L), ids);
    }
}
