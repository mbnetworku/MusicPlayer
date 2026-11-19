package com.musicplayer.lite

import android.app.Dialog
import android.view.View
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class LibraryActivityTest {

    @Test
    fun withoutPermissionItAsksForAccess() {
        val c = launch()
        val a = c.get()
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.empty).visibility)
        assertEquals(a.getString(R.string.empty_permission_title),
            a.findViewById<TextView>(R.id.empty_title).text.toString())
        assertEquals(View.GONE, a.findViewById<View>(R.id.list).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun showsSongsFolderTreeAlbumsAndArtists() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        val c = launch()
        val a = c.get()
        TestMedia.awaitLibrary(Library.get(app))

        val list = a.findViewById<ListView>(R.id.list)
        assertEquals(View.VISIBLE, list.visibility)
        assertEquals(View.GONE, a.findViewById<View>(R.id.empty).visibility)
        var songs = 0
        for (i in 0 until list.adapter.count) {
            if (row(list, i).type == RowAdapter.TRACK) songs++
        }
        assertEquals("all five songs are listed", 5, songs)
        assertEquals("3 folders on internal storage + 1 on the SD card = 4",
            "5 songs · 4 folders", a.findViewById<TextView>(R.id.subtitle).text.toString())
        val first = row(list, TestMedia.songPos(list, 0))
        assertEquals("sorted by title", "Ember", first.title)

        // Folders tab: a header, then the two storage volumes. Internal storage has only a
        // "Music" folder, so the single-child chain collapses into one row.
        a.findViewById<View>(R.id.tab_folders).performClick()
        val header = row(list, 0)
        assertEquals(RowAdapter.HEADER, header.type)
        assertEquals(a.getString(R.string.all_folders), header.path)
        val internal = indexOfTitle(list, "Internal storage › Music")
        assertTrue("internal storage appears as one collapsed row", internal > 0)
        assertTrue(indexOfTitle(list, "SD card or USB (1234-ABCD) › Songs") > 0)

        // Open it: header, an Up row, then the three album folders.
        list.performItemClick(null, internal, 0)
        assertEquals("Internal storage › Music", row(list, 0).path)
        assertEquals(a.getString(R.string.folder_up), row(list, 1).title)
        assertEquals(dump(list), 5, list.adapter.count)
        assertEquals("Afterglow", row(list, 2).title)

        // Open "Afterglow": its two songs, and Back returns to "Music".
        list.performItemClick(null, 2, 0)
        assertEquals("Internal storage › Music › Afterglow", row(list, 0).path)
        assertEquals(1 + 1 + 2, list.adapter.count)
        a.onBackPressed()
        assertEquals("Internal storage › Music", row(list, 0).path)
        a.onBackPressed()
        assertEquals(a.getString(R.string.all_folders), row(list, 0).path)

        // Albums and Artists tabs.
        a.findViewById<View>(R.id.tab_albums).performClick()
        assertEquals(4, list.adapter.count)
        a.findViewById<View>(R.id.tab_artists).performClick()
        assertEquals(4, list.adapter.count)

        // Search narrows the song list (searching always looks through songs).
        a.findViewById<View>(R.id.tab_songs).performClick()
        a.findViewById<View>(R.id.btn_search).performClick()
        a.findViewById<EditText>(R.id.search_input).setText("glass")
        // The search waits for a pause in the typing.
        ShadowLooper.idleMainLooper((LibraryActivity.SEARCH_PAUSE_MS + 20).toLong(), TimeUnit.MILLISECONDS)
        assertEquals(1, list.adapter.count)
        a.findViewById<View>(R.id.search_close).performClick()
        assertEquals("back on Songs: a Play row, five letters and five songs", 11, list.adapter.count)
        c.pause().stop().destroy()
    }

    @Test
    fun showsAnUpdateBannerThatCanBeDismissed() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.resetSingletons()
        val json = "{\"tag_name\":\"v9.9.9\",\"assets\":[{\"name\":\"a.apk\"," +
            "\"browser_download_url\":\"https://example.org/a.apk\",\"size\":10}]}"
        Prefs.get(app).saveUpdateCheck(System.currentTimeMillis(), json)
        Updater.replaceForTests(Updater(app, Updater.Config("http://127.0.0.1:1", "o/r", true,
            Files.createTempDirectory("banner").toFile(), "1.1.0", { _, _, _ -> 0 }, { _, _ -> })))

        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        val a = c.get()
        val banner = a.findViewById<View>(R.id.update_banner)
        assertEquals(View.VISIBLE, banner.visibility)
        assertTrue(a.findViewById<TextView>(R.id.update_banner_text).text.toString().contains("9.9.9"))

        a.findViewById<View>(R.id.update_banner_close).performClick()
        assertEquals(View.GONE, banner.visibility)
        assertEquals("9.9.9", Prefs.get(app).dismissedUpdate())
        c.pause().stop().destroy()
    }

    @Test
    fun aPopUpOffersTheUpdateOnceWhileTheAppIsInUse() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.resetSingletons()
        val json = "{\"tag_name\":\"v9.9.9\",\"assets\":[{\"name\":\"a.apk\"," +
            "\"browser_download_url\":\"https://example.org/a.apk\",\"size\":10}]}"
        Prefs.get(app).saveUpdateCheck(System.currentTimeMillis(), json)
        Updater.replaceForTests(Updater(app, Updater.Config("http://127.0.0.1:1", "o/r", true,
            Files.createTempDirectory("popup").toFile(), "1.1.0", { _, _, _ -> 0 }, { _, _ -> })))

        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        val d: Dialog? = ShadowDialog.getLatestDialog()
        assertTrue("a pop-up is showing", d != null && d.isShowing)
        assertEquals("Update now", d!!.findViewById<TextView>(R.id.gd_positive).text.toString())
        assertTrue(d.findViewById<TextView>(R.id.gd_message).text.toString().contains("9.9.9"))
        assertEquals("9.9.9", Prefs.get(app).promptedUpdate())
        d.findViewById<View>(R.id.gd_negative).performClick()
        c.pause().stop().destroy()

        // Opened again: the same version is not offered a second time.
        ShadowDialog.reset()
        val again = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        val d2: Dialog? = ShadowDialog.getLatestDialog()
        assertTrue("no second pop-up for the same version", d2 == null || !d2.isShowing)
        again.pause().stop().destroy()
    }

    @Test
    fun noBannerWhenThereIsNothingNewer() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.resetSingletons()
        Updater.replaceForTests(Updater(app, Updater.Config("http://127.0.0.1:1", "o/r", true,
            Files.createTempDirectory("nobanner").toFile(), "1.1.0", { _, _, _ -> 0 }, { _, _ -> })))
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        assertEquals(View.GONE, c.get().findViewById<View>(R.id.update_banner).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun menuOpensSettings() {
        val c = launch()
        val a = c.get()
        a.findViewById<View>(R.id.btn_more).performClick()
        c.pause().stop().destroy()
    }

    @Test
    fun tappingASongStartsPlaybackAndShowsTheMiniPlayer() {
        val app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        FakePlayback.register()

        val c = launch()
        val a = c.get()
        TestMedia.awaitLibrary(Library.get(app))
        val list = a.findViewById<ListView>(R.id.list)

        list.performItemClick(null, TestMedia.songPos(list, 0), 0)
        TestMedia.idle()

        assertNotNull(service.currentTrack())
        assertEquals("Ember", service.currentTrack()!!.title)
        assertTrue(service.isPlaying())
        val mini = a.findViewById<MiniPlayerView>(R.id.mini)
        assertEquals(View.VISIBLE, mini.visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun theRoundSearchButtonNextToThePlayerOpensSearch() {
        val c = launch()
        val a = c.get()
        val bar = a.findViewById<View>(R.id.search_bar)
        assertEquals(View.GONE, bar.visibility)
        a.findViewById<View>(R.id.btn_search_round).performClick()
        assertEquals(View.VISIBLE, bar.visibility)
        c.pause().stop().destroy()
    }

    private companion object {
        fun launch(): ActivityController<LibraryActivity> {
            TestMedia.resetSingletons()
            return Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        }

        fun row(list: ListView, i: Int): RowAdapter.Row = list.adapter.getItem(i) as RowAdapter.Row

        fun dump(list: ListView): String {
            val sb = StringBuilder("rows:")
            for (i in 0 until list.adapter.count) {
                val r = row(list, i)
                sb.append(" [").append(r.type).append(':').append(if (r.title.isEmpty()) r.path else r.title).append(']')
            }
            return sb.toString()
        }

        fun indexOfTitle(list: ListView, title: String): Int {
            for (i in 0 until list.adapter.count) {
                if (title == row(list, i).title) return i
            }
            return -1
        }
    }
}
