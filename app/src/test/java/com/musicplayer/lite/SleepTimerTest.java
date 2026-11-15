package com.musicplayer.lite;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** The sleep timer: the music pauses by itself after a while, or when the song ends. */
@RunWith(RobolectricTestRunner.class)
public class SleepTimerTest {
    private Application app;
    private PlaybackService service;
    private List<Track> tracks;

    @Before
    public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        TestMedia.install(app);
        FakePlayback.register();
        Library library = Library.get(app);
        library.refresh();
        TestMedia.awaitLibrary(library);
        tracks = new ArrayList<>(library.tracks());
        service = Robolectric.buildService(PlaybackService.class).create().get();
        TestMedia.exposeService(app, service);
    }

    private static void pass(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static View sheetItem(String label) {
        LinearLayout items = ShadowDialog.getLatestDialog().findViewById(R.id.gd_items);
        for (int i = 0; i < items.getChildCount(); i++) {
            TextView text = items.getChildAt(i).findViewById(R.id.gd_item_label);
            if (label.contentEquals(text.getText())) return items.getChildAt(i);
        }
        return null;
    }

    @Test
    public void itIsOffAtTheStart() {
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode());
        assertEquals(0, service.sleepRemainingMs());
    }

    @Test
    public void theMusicPausesWhenTheTimeIsUp() {
        service.playQueue(tracks, 0, false);
        TestMedia.idle();
        service.setSleepTimer(15);
        assertEquals(PlaybackService.SLEEP_TIMED, service.sleepMode());
        assertEquals(15 * 60_000L, service.sleepRemainingMs());

        // Pause and play again early on, so the short test songs do not run out before the timer does.
        service.pause();
        pass(14 * 60_000L);
        service.play();
        TestMedia.idle();
        assertTrue("still playing a minute before the end", service.isPlaying());
        assertEquals(60_000L, service.sleepRemainingMs());
        assertEquals(PlaybackService.SLEEP_TIMED, service.sleepMode());

        pass(60_000L - PlaybackService.SLEEP_FADE_MS / 2);
        assertTrue("fading, not yet paused", service.isPlaying());
        pass(PlaybackService.SLEEP_FADE_MS);
        assertFalse("paused by the timer", service.isPlaying());
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode());
        assertNotNull("the song stays, ready to play again", service.currentTrack());

        service.play();
        TestMedia.idle();
        assertTrue("it plays again and stays on", service.isPlaying());
        pass(5000);
        assertTrue(service.isPlaying());
    }

    @Test
    public void turningItOffKeepsTheMusicPlaying() {
        service.playQueue(tracks, 0, false);
        TestMedia.idle();
        service.setSleepTimer(15);
        service.cancelSleepTimer();
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode());
        service.pause();
        pass(16 * 60_000L);
        service.play();
        TestMedia.idle();
        assertTrue(service.isPlaying());
    }

    @Test
    public void aNewTimeReplacesTheOldOne() {
        service.playQueue(tracks, 0, false);
        TestMedia.idle();
        service.setSleepTimer(15);
        service.setSleepTimer(60);
        assertEquals(60 * 60_000L, service.sleepRemainingMs());
        service.sleepAtEndOfSong();
        assertEquals(PlaybackService.SLEEP_END_OF_SONG, service.sleepMode());
        assertEquals(0, service.sleepRemainingMs());
    }

    @Test
    public void aTimerThatRanOutWhilePausedDoesNotStopTheNextPlay() {
        service.playQueue(tracks, 0, false);
        TestMedia.idle();
        service.setSleepTimer(15);
        service.pause();
        pass(20 * 60_000L);
        assertEquals("nothing was playing: the timer just ends", PlaybackService.SLEEP_OFF, service.sleepMode());
        service.play();
        TestMedia.idle();
        pass(PlaybackService.SLEEP_FADE_MS * 2);
        assertTrue(service.isPlaying());
    }

    @Test
    public void endOfSongStopsOnTheNextSongWithoutPlayingIt() {
        service.playQueue(tracks, 0, false);
        TestMedia.idle();
        service.sleepAtEndOfSong();
        pass(tracks.get(0).durationMs + 1000);
        assertFalse("paused when the song ended", service.isPlaying());
        assertEquals("the next song is ready", tracks.get(1), service.currentTrack());
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode());
        pass(tracks.get(1).durationMs + 1000);
        assertEquals("and it stays there", tracks.get(1), service.currentTrack());

        service.play();
        TestMedia.idle();
        assertTrue(service.isPlaying());
        pass(tracks.get(1).durationMs + 1000);
        assertEquals("after that the queue moves on as usual", tracks.get(2), service.currentTrack());
        assertTrue(service.isPlaying());
    }

    @Test
    public void withoutTheTimerTheNextSongPlays() {
        service.playQueue(tracks, 0, false);
        TestMedia.idle();
        pass(tracks.get(0).durationMs + 1000);
        assertEquals(tracks.get(1), service.currentTrack());
        assertTrue(service.isPlaying());
    }

    // ---- the menu --------------------------------------------------------------------------------

    private ActivityController<PlayerActivity> openPlayer() {
        ActivityController<PlayerActivity> c = Robolectric.buildActivity(PlayerActivity.class).setup();
        TestMedia.idle();
        return c;
    }

    @Test
    public void theMenuOfThePlayingSongSetsTheTimer() {
        service.playQueue(tracks, 0, false);
        TestMedia.idle();
        ActivityController<PlayerActivity> c = openPlayer();
        c.get().findViewById(R.id.np_more).performClick();
        View row = sheetItem("Sleep timer");
        assertNotNull("the menu has a Sleep timer row", row);
        row.performClick();

        assertEquals("Stop the music after",
                ((TextView) ShadowDialog.getLatestDialog().findViewById(R.id.gd_title)).getText().toString());
        assertNull("nothing to turn off yet", sheetItem("Turn the timer off"));
        assertNotNull(sheetItem("15 minutes"));
        assertNotNull(sheetItem("45 minutes"));
        assertNotNull(sheetItem("60 minutes"));
        assertNotNull(sheetItem("End of this song"));
        sheetItem("30 minutes").performClick();
        assertEquals(PlaybackService.SLEEP_TIMED, service.sleepMode());
        assertEquals(30 * 60_000L, service.sleepRemainingMs());

        // The menu now says how long is left, and the timer can be turned off.
        c.get().findViewById(R.id.np_more).performClick();
        assertNull(sheetItem("Sleep timer"));
        row = sheetItem("Sleep timer: 30 minutes left");
        assertNotNull(row);
        row.performClick();
        sheetItem("Turn the timer off").performClick();
        assertEquals(PlaybackService.SLEEP_OFF, service.sleepMode());
        c.pause().stop().destroy();
    }

    @Test
    public void theMenuCanStopAfterThisSong() {
        service.playQueue(tracks, 0, false);
        TestMedia.idle();
        ActivityController<PlayerActivity> c = openPlayer();
        c.get().findViewById(R.id.np_more).performClick();
        sheetItem("Sleep timer").performClick();
        sheetItem("End of this song").performClick();
        assertEquals(PlaybackService.SLEEP_END_OF_SONG, service.sleepMode());
        c.get().findViewById(R.id.np_more).performClick();
        assertNotNull(sheetItem("Sleep timer: end of this song"));
        c.pause().stop().destroy();
    }

    @Test
    public void theMenusOfOtherSongsHaveNoSleepTimer() {
        ActivityController<LibraryActivity> c = Robolectric.buildActivity(LibraryActivity.class).setup();
        TestMedia.idle();
        android.widget.ListView list = c.get().findViewById(R.id.list);
        list.getAdapter().getView(TestMedia.songPos(list, 0), null, list).findViewById(R.id.row_more).performClick();
        assertNotNull(sheetItem("Song info"));
        assertNull(sheetItem("Sleep timer"));
        c.pause().stop().destroy();
    }
}
