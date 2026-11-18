package com.musicplayer.lite;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.widget.ListView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;

import java.util.List;

/** Fixes from version 3.3.1. */
@RunWith(RobolectricTestRunner.class)
public class ReloadFixesTest {

    /** Song 1 again, seen through another mount point of the same storage (a USB drive mounted again). */
    private static final Object[] SECOND_ROW = {50L, "Midnight Drive", "Neon Harbor", "Afterglow", 10L, 222000, 1,
            "/mnt/media_rw/emulated/0/Music/Afterglow/01 Midnight Drive.mp3"};

    private static void reload(Library library) throws InterruptedException {
        final int before = Library.RELOADS.get();
        library.refresh();
        final long deadline = System.currentTimeMillis() + 10_000;
        while (Library.RELOADS.get() == before && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper();
            Thread.sleep(20);
        }
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void aSecondRowThatAppearsLaterIsKnownToThePlayer() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        TestMedia.install(app);
        Library library = Library.get(app);
        library.ensureLoaded();
        TestMedia.awaitLibrary(library);
        final Track first = library.byId(1L);
        assertTrue(library.twinsOf(first).isEmpty());

        // The list of songs does not change (the second row is the same file), but the player must learn of it.
        TestMedia.EXTRA.add(SECOND_ROW);
        reload(library);
        assertEquals("the Songs list is the same", 5, library.tracks().size());
        final List<Track> twins = library.twinsOf(library.byId(1L));
        assertEquals(1, twins.size());
        assertEquals(50L, twins.get(0).id);
        assertNotNull("the second row is found by its id (a saved queue that plays it)", library.byId(50L));
    }

    @Test
    public void sameSongMeansSameTitleArtistAlbumAndLength() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        TestMedia.install(app);
        TestMedia.EXTRA.add(SECOND_ROW);
        Library library = Library.get(app);
        library.ensureLoaded();
        TestMedia.awaitLibrary(library);
        assertTrue(Library.sameSong(library.byId(1L), library.byId(50L)));
        assertFalse(Library.sameSong(library.byId(1L), library.byId(2L)));
        assertFalse(Library.sameSong(library.byId(1L), null));
    }

    @Test
    public void aLookChangeKeepsTheOpenFolder() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        TestMedia.install(app);
        ActivityController<LibraryActivity> c =
                Robolectric.buildActivity(LibraryActivity.class).create().start().resume().visible();
        LibraryActivity a = c.get();
        TestMedia.awaitLibrary(Library.get(app));
        ListView list = a.findViewById(R.id.list);
        a.findViewById(R.id.tab_folders).performClick();
        int music = -1;
        for (int i = 0; i < list.getAdapter().getCount(); i++) {
            if ("Internal storage › Music".equals(((RowAdapter.Row) list.getAdapter().getItem(i)).title)) music = i;
        }
        assertTrue(music > 0);
        list.performItemClick(null, music, 0);
        assertEquals("Internal storage › Music", ((RowAdapter.Row) list.getAdapter().getItem(0)).path);

        a.restartSoft();
        Intent again = shadowOf(a).getNextStartedActivity();
        assertNotNull(again);
        ActivityController<LibraryActivity> c2 =
                Robolectric.buildActivity(LibraryActivity.class, again).create().start().resume().visible();
        TestMedia.idle();
        ListView list2 = c2.get().findViewById(R.id.list);
        assertEquals("the same folder is open after the screen is drawn again",
                "Internal storage › Music", ((RowAdapter.Row) list2.getAdapter().getItem(0)).path);
        assertFalse("taken once", c2.get().getIntent().hasExtra(BoundActivity.EXTRA_RESTART_STATE));
        c2.pause().stop().destroy();
        c.pause().stop().destroy();
    }
}
