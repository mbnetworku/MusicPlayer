package com.musicplayer.lite

import android.Manifest
import android.app.Application
import android.os.Build
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

/** The heart, the Favorites tab and the moving bars, as the user meets them on the real screens. */
@RunWith(RobolectricTestRunner::class)
class FavoritesUiTest {
    private lateinit var app: Application
    private var realSdk = 0

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
        realSdk = Build.VERSION.SDK_INT
    }

    @After
    fun restoreSdk() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", realSdk)
    }

    // ---- helpers --------------------------------------------------------------------------------------

    private fun openLibrary(): ActivityController<LibraryActivity> {
        TestMedia.install(app)
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.awaitLibrary(Library.get(app))
        return c
    }

    private fun startService(): PlaybackService {
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        FakePlayback.register()
        return service
    }

    private fun songNamed(title: String): Track {
        for (t in Library.get(app).tracks()) {
            if (t.title == title) return t
        }
        throw AssertionError("no song $title")
    }

    // ---- the Favorites tab ----------------------------------------------------------------------------

    @Test
    fun theTabBarHasAFavoritesTab() {
        val c = openLibrary()
        val a = c.get()
        val tab = a.findViewById<TextView>(R.id.tab_favorites)
        assertEquals("Favorites", tab.text.toString())
        assertEquals("right after Artists", 4, a.findViewById<LinearLayout>(R.id.tabs).indexOfChild(tab))
        assertEquals(5, a.findViewById<LinearLayout>(R.id.tabs).childCount)
        c.pause().stop().destroy()
    }

    @Test
    fun withNoFavoritesTheTabSaysHowToAddOne() {
        val c = openLibrary()
        val a = c.get()
        a.findViewById<View>(R.id.tab_favorites).performClick()

        assertEquals("Favorites", a.findViewById<TextView>(R.id.title).text.toString())
        assertTrue(a.findViewById<View>(R.id.tab_favorites).isSelected)
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.empty).visibility)
        assertEquals(View.GONE, list(a).visibility)
        assertEquals(app.getString(R.string.empty_fav_title),
            a.findViewById<TextView>(R.id.empty_title).text.toString())
        assertEquals(app.getString(R.string.empty_fav_body),
            a.findViewById<TextView>(R.id.empty_body).text.toString())
        assertEquals("nothing to press: it is explained, not a button", View.GONE,
            a.findViewById<View>(R.id.empty_action).visibility)
        assertEquals("", a.findViewById<TextView>(R.id.subtitle).text.toString())

        // Back on Songs, the usual empty screen logic is untouched.
        a.findViewById<View>(R.id.tab_songs).performClick()
        assertEquals(View.VISIBLE, list(a).visibility)
        assertEquals(View.GONE, a.findViewById<View>(R.id.empty).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun theMenuAddsASongToFavoritesAndTheTabShowsItNewestFirst() {
        val c = openLibrary()
        val a = c.get()
        val list = list(a)

        openMenu(list, TestMedia.songPos(list, 0))                                   // Ember
        val add = sheetItem("Add to Favorites")
        assertNotNull(add)
        add!!.performClick()
        assertEquals("Added to Favorites", ShadowToast.getTextOfLatestToast())
        assertTrue(Favorites.get(app).contains(songNamed("Ember")))

        openMenu(list, TestMedia.songPos(list, 1))                                   // Glass Cities
        sheetItem("Add to Favorites")!!.performClick()

        a.findViewById<View>(R.id.tab_favorites).performClick()
        assertEquals(View.VISIBLE, list.visibility)
        assertEquals(View.GONE, a.findViewById<View>(R.id.empty).visibility)
        assertEquals("a header and two songs", 3, list.adapter.count)
        assertEquals(RowAdapter.HEADER, row(list, 0).type)
        assertTrue("Play and Shuffle are offered", row(list, 0).actions)
        assertEquals("2 songs", row(list, 0).sub)
        assertEquals("the one added last is on top", "Glass Cities", row(list, 1).title)
        assertEquals("Ember", row(list, 2).title)
        assertEquals("the header row says how many, so there is no second count up here", "",
            a.findViewById<TextView>(R.id.subtitle).text.toString())
        assertEquals("no alphabet bubble: the order is not alphabetical", 0, (list.adapter as RowAdapter).getSections().size)
        c.pause().stop().destroy()
    }

    @Test
    fun theMenuOffersRemoveForASongThatIsAlreadyAFavorite() {
        val c = openLibrary()
        val a = c.get()
        val list = list(a)
        Favorites.get(app).toggle(songNamed("Ember"))

        openMenu(list, TestMedia.songPos(list, 0))
        assertNull("it is already one", sheetItem("Add to Favorites"))
        sheetItem("Remove from Favorites")!!.performClick()
        assertEquals("Removed from Favorites", ShadowToast.getTextOfLatestToast())
        assertFalse(Favorites.get(app).contains(songNamed("Ember")))
        c.pause().stop().destroy()
    }

    @Test
    fun takingTheLastFavoriteOffTheTabShowsTheEmptyMessageAgain() {
        val c = openLibrary()
        val a = c.get()
        Favorites.get(app).toggle(songNamed("Ember"))
        a.findViewById<View>(R.id.tab_favorites).performClick()
        assertEquals(View.VISIBLE, list(a).visibility)

        openMenu(list(a), 1)                                 // row 0 is the header; row 1 is Ember
        sheetItem("Remove from Favorites")!!.performClick()
        assertEquals(View.GONE, list(a).visibility)
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.empty).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun anAlbumMenuCanAddAllItsSongsAtOnce() {
        val c = openLibrary()
        val a = c.get()
        a.findViewById<View>(R.id.tab_albums).performClick()
        val list = list(a)
        openMenu(list, 0)                                    // Afterglow: two songs
        sheetItem("Add all to Favorites")!!.performClick()
        assertEquals("Added 2 songs to Favorites", ShadowToast.getTextOfLatestToast())
        assertEquals(2, Favorites.get(app).size())

        openMenu(list, 0)
        assertNull(sheetItem("Add all to Favorites"))
        sheetItem("Remove all from Favorites")!!.performClick()
        assertEquals("Removed 2 songs from Favorites", ShadowToast.getTextOfLatestToast())
        assertEquals(0, Favorites.get(app).size())
        c.pause().stop().destroy()
    }

    @Test
    fun aSongThatIsOnlyPartlyFavoriteStillOffersToAddTheRest() {
        val c = openLibrary()
        val a = c.get()
        Favorites.get(app).toggle(songNamed("Midnight Drive"))
        a.findViewById<View>(R.id.tab_albums).performClick()
        openMenu(list(a), 0)                                 // Afterglow has Midnight Drive and Glass Cities
        sheetItem("Add all to Favorites")!!.performClick()
        assertEquals("one was already there", "Added 1 song to Favorites", ShadowToast.getTextOfLatestToast())
        assertEquals(2, Favorites.get(app).size())
        c.pause().stop().destroy()
    }

    @Test
    fun favoriteSongsHaveASmallHeartInEveryList() {
        val c = openLibrary()
        val a = c.get()
        val list = list(a)
        Favorites.get(app).toggle(songNamed("Ember"))

        val ember = list.adapter.getView(TestMedia.songPos(list, 0), null, list)
        val glass = list.adapter.getView(TestMedia.songPos(list, 1), null, list)
        assertEquals(View.VISIBLE, ember.findViewById<View>(R.id.row_fav).visibility)
        assertEquals(View.GONE, glass.findViewById<View>(R.id.row_fav).visibility)

        Favorites.get(app).toggle(songNamed("Ember"))
        assertEquals("the heart goes with the favorite", View.GONE,
            list.adapter.getView(TestMedia.songPos(list, 0), null, list).findViewById<View>(R.id.row_fav).visibility)

        // Folder, album and artist rows are not songs: no heart.
        a.findViewById<View>(R.id.tab_albums).performClick()
        assertEquals(View.GONE, list.adapter.getView(0, null, list).findViewById<View>(R.id.row_fav).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun tappingAFavoritePlaysTheFavoritesInOrder() {
        val service = startService()
        val c = openLibrary()
        val a = c.get()
        val f = Favorites.get(app)
        f.add(listOf(songNamed("Highway Hymn"), songNamed("Ember"), songNamed("Sunday Static")))
        a.findViewById<View>(R.id.tab_favorites).performClick()
        val list = list(a)
        assertEquals(4, list.adapter.count)

        list.performItemClick(null, 2, 0)                    // the second favorite: Ember
        TestMedia.idle()
        assertEquals("Ember", service.currentTrack()!!.title)
        assertEquals("the queue is the favorites, not the whole library", 3, service.queue().size())
        assertEquals(listOf("Highway Hymn", "Ember", "Sunday Static"), titles(service.queue().tracks()))
        c.pause().stop().destroy()
    }

    @Test
    fun thePlayAndShuffleButtonsOfTheFavoritesStartThem() {
        val service = startService()
        val c = openLibrary()
        val a = c.get()
        Favorites.get(app).add(listOf(songNamed("Sunday Static"), songNamed("Ember")))
        a.findViewById<View>(R.id.tab_favorites).performClick()
        val list = list(a)

        val header = list.adapter.getView(0, null, list)
        header.findViewById<View>(R.id.hdr_play).performClick()
        TestMedia.idle()
        assertEquals("Sunday Static", service.currentTrack()!!.title)
        assertEquals(2, service.queue().size())
        assertFalse(service.queue().isShuffle())

        header.findViewById<View>(R.id.hdr_shuffle).performClick()
        TestMedia.idle()
        assertTrue(service.queue().isShuffle())
        assertEquals(2, service.queue().size())
        c.pause().stop().destroy()
    }

    @Test
    fun theLastOpenTabIsRememberedAndOutOfRangeValuesAreClamped() {
        TestMedia.install(app)
        Prefs.get(app).setLastTab(4)
        var c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.awaitLibrary(Library.get(app))
        assertEquals("Favorites", c.get().findViewById<TextView>(R.id.title).text.toString())
        c.pause().stop().destroy()

        Prefs.get(app).setLastTab(9)                          // from some later version of the app
        c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        assertEquals("Favorites", c.get().findViewById<TextView>(R.id.title).text.toString())
        c.pause().stop().destroy()
    }

    @Test
    fun favoritesSurviveClosingTheApp() {
        TestMedia.install(app)
        Library.get(app).refresh()
        TestMedia.awaitLibrary(Library.get(app))
        Favorites.get(app).toggle(songNamed("Ember"))
        Favorites.get(app).toggle(songNamed("Sunday Static"))

        // A new process: every singleton starts again, only the saved preferences remain.
        try {
            var f = Favorites::class.java.getDeclaredField("instance")
            f.isAccessible = true
            f.set(null, null)
            f = Prefs::class.java.getDeclaredField("instance")
            f.isAccessible = true
            f.set(null, null)
        } catch (e: ReflectiveOperationException) {
            throw AssertionError(e)
        }
        val again = Favorites.get(app)
        assertEquals(2, again.size())
        assertTrue(again.contains(songNamed("Ember")))
        assertEquals("Sunday Static", again.tracks(Library.get(app))[0].title)
    }

    @Test
    fun aDeletedSongIsNoLongerAFavorite() {
        val c = openLibrary()
        val a = c.get()
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 29)
        Favorites.get(app).add(listOf(songNamed("Ember"), songNamed("Sunday Static")))

        openMenu(list(a), TestMedia.songPos(list(a), 0))                                 // Ember
        val items = ShadowDialog.getLatestDialog().findViewById<LinearLayout>(R.id.gd_items)
        items.getChildAt(items.childCount - 1).performClick()   // Delete…
        ShadowDialog.getLatestDialog().findViewById<View>(R.id.gd_positive).performClick()

        assertEquals(listOf(5L), TestMedia.DELETED)
        assertFalse(Favorites.get(app).contains(songNamed("Ember")))
        assertEquals("only the deleted one left the list", 1, Favorites.get(app).size())
        c.pause().stop().destroy()
    }

    @Test
    fun theFavoritesTabAlsoWorksInTheGlassLook() {
        TestMedia.install(app)
        Prefs.get(app).setGlass(true)
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.awaitLibrary(Library.get(app))
        val a = c.get()
        a.findViewById<View>(R.id.tab_favorites).performClick()
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.empty).visibility)
        Favorites.get(app).toggle(songNamed("Ember"))
        assertEquals(2, list(a).adapter.count)
        c.pause().stop().destroy()
    }

    // ---- the heart on Now Playing ---------------------------------------------------------------------

    private fun openPlayer(service: PlaybackService): ActivityController<PlayerActivity> {
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        service.playQueue(library.tracks(), 0, false)
        TestMedia.idle()
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        return c
    }

    @Test
    fun theHeartOnNowPlayingMarksTheSongThatIsPlaying() {
        TestMedia.install(app)
        val service = startService()
        val c = openPlayer(service)
        val a = c.get()
        val heart = a.findViewById<ImageButton>(R.id.np_fav)

        assertEquals(View.VISIBLE, heart.visibility)
        assertEquals(app.getString(R.string.cd_favorite_add), heart.contentDescription.toString())
        assertEquals("an empty heart is plain, not red", app.getColor(R.color.icon), heart.imageTintList!!.defaultColor)

        heart.performClick()
        val playing = service.currentTrack()!!
        assertTrue(Favorites.get(app).contains(playing))
        assertEquals(app.getString(R.string.cd_favorite_remove), heart.contentDescription.toString())
        assertEquals("a filled heart is red", app.getColor(R.color.accent_text), heart.imageTintList!!.defaultColor)

        heart.performClick()
        assertFalse(Favorites.get(app).contains(playing))
        assertEquals(app.getString(R.string.cd_favorite_add), heart.contentDescription.toString())
        c.pause().stop().destroy()
    }

    @Test
    fun theHeartFollowsChangesMadeElsewhere() {
        TestMedia.install(app)
        val service = startService()
        val c = openPlayer(service)
        val heart = c.get().findViewById<ImageButton>(R.id.np_fav)

        Favorites.get(app).toggle(service.currentTrack()!!)     // from a menu on another screen
        assertEquals(app.getString(R.string.cd_favorite_remove), heart.contentDescription.toString())

        service.next(true)                                     // another song: not a favorite
        TestMedia.idle()
        assertEquals(app.getString(R.string.cd_favorite_add), heart.contentDescription.toString())
        c.pause().stop().destroy()
    }

    @Test
    fun withNothingPlayingThereIsNoHeartToPress() {
        TestMedia.install(app)
        startService()
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        val a = c.get()
        assertEquals(View.INVISIBLE, a.findViewById<View>(R.id.np_fav).visibility)
        a.findViewById<View>(R.id.np_fav).performClick()
        assertEquals(0, Favorites.get(app).size())
        assertEquals("no bars over a cover that is not there", View.GONE, a.findViewById<View>(R.id.np_bars).visibility)
        c.pause().stop().destroy()
    }

    // ---- the moving bars ------------------------------------------------------------------------------

    @Test
    fun barsOverTheCoverMoveWithThePlayButton() {
        TestMedia.install(app)
        val service = startService()
        val c = openPlayer(service)
        val a = c.get()
        val over = a.findViewById<EqBarsView>(R.id.np_bars)
        val top = a.findViewById<EqBarsView>(R.id.btn_eq)

        assertTrue(service.isPlaying())
        assertEquals(View.VISIBLE, over.visibility)
        assertTrue(over.isPlaying())
        assertTrue("the shared clock is moving them", over.isRunning())
        assertTrue(top.isPlaying())

        service.togglePlayPause()                              // pause
        TestMedia.idle()
        assertFalse(over.isPlaying())
        assertFalse(top.isPlaying())

        service.togglePlayPause()                              // play again
        TestMedia.idle()
        assertTrue(over.isPlaying())
        assertTrue(over.isRunning())
        c.pause().stop().destroy()
    }

    @Test
    fun theEqualizerButtonOfThePlayerIsTheMovingBarsAndOpensTheEqualizer() {
        TestMedia.install(app)
        val service = startService()
        val c = openPlayer(service)
        val a = c.get()
        val button = a.findViewById<View>(R.id.btn_eq)
        assertTrue(button is EqBarsView)
        assertEquals(app.getString(R.string.cd_equalizer), button.contentDescription.toString())
        assertTrue("big enough to press", button.layoutParams.width >= (48 * app.resources.displayMetrics.density).toInt())

        button.performClick()
        val started = shadowOf(a).nextStartedActivity
        assertEquals(EqualizerActivity::class.java.name, started.component!!.className)
        c.pause().stop().destroy()
    }

    @Test
    fun theLibraryShowsTheBarsOnThePlayingRowTheMiniPlayerAndTheTopButton() {
        val service = startService()
        val c = openLibrary()
        val a = c.get()
        val list = list(a)
        val top = a.findViewById<EqBarsView>(R.id.btn_eq)
        val mini = a.findViewById<EqBarsView>(R.id.mini_bars)
        assertFalse("nothing plays yet", top.isPlaying())
        assertEquals(View.GONE, mini.visibility)

        list.performItemClick(null, TestMedia.songPos(list, 0), 0)   // Ember
        TestMedia.idle()
        assertTrue(top.isPlaying())
        assertEquals(View.VISIBLE, mini.visibility)
        assertTrue(mini.isPlaying())

        var playingRow = list.adapter.getView(TestMedia.songPos(list, 0), null, list)
        val bars = playingRow.findViewById<EqBarsView>(R.id.row_playing)
        assertEquals(View.VISIBLE, bars.visibility)
        assertTrue(bars.isPlaying())
        val otherRow = list.adapter.getView(TestMedia.songPos(list, 1), null, list)
        assertEquals("only the current song", View.GONE, otherRow.findViewById<View>(R.id.row_playing).visibility)

        service.togglePlayPause()                              // pause
        TestMedia.idle()
        assertFalse(top.isPlaying())
        assertEquals("the mini player keeps quiet while paused", View.GONE, mini.visibility)
        playingRow = list.adapter.getView(TestMedia.songPos(list, 0), null, list)
        assertEquals("the current song is still marked", View.VISIBLE, playingRow.findViewById<View>(R.id.row_playing).visibility)
        assertFalse("but its bars rest", playingRow.findViewById<EqBarsView>(R.id.row_playing).isPlaying())
        c.pause().stop().destroy()
    }

    @Test
    fun theQueueMarksThePlayingSongWithBarsToo() {
        TestMedia.install(app)
        val service = startService()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        service.playQueue(library.tracks(), 1, false)
        TestMedia.idle()
        val c = Robolectric.buildActivity(QueueActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        val list = c.get().findViewById<ListView>(R.id.list)
        val row = list.adapter.getView(1, null, list)
        assertEquals(View.VISIBLE, row.findViewById<View>(R.id.row_playing).visibility)
        assertTrue(row.findViewById<EqBarsView>(R.id.row_playing).isPlaying())

        Favorites.get(app).toggle(library.tracks()[0])
        assertEquals("hearts show in the queue too", View.VISIBLE,
            list.adapter.getView(0, null, list).findViewById<View>(R.id.row_fav).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun theEqualizerScreenHasLiveBarsThatFollowTheMusic() {
        TestMedia.install(app)
        val service = startService()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        service.playQueue(library.tracks(), 0, false)
        TestMedia.idle()

        val c = Robolectric.buildActivity(EqualizerActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        val bars = c.get().findViewById<EqBarsView>(R.id.eq_bars)
        assertTrue(bars.isPlaying())
        service.togglePlayPause()
        TestMedia.idle()
        assertFalse(bars.isPlaying())
        c.pause().stop().destroy()
    }

    private companion object {
        fun list(a: LibraryActivity): ListView = a.findViewById(R.id.list)

        fun row(list: ListView, position: Int): RowAdapter.Row = list.adapter.getItem(position) as RowAdapter.Row

        fun sheetItem(label: String): View? {
            val items = ShadowDialog.getLatestDialog().findViewById<LinearLayout>(R.id.gd_items)
            for (i in 0 until items.childCount) {
                val text = items.getChildAt(i).findViewById<TextView>(R.id.gd_item_label)
                if (label.contentEquals(text.text)) return items.getChildAt(i)
            }
            return null
        }

        /** Opens the "…" menu of the song in this row of the Songs list. */
        fun openMenu(list: ListView, position: Int) {
            list.adapter.getView(position, null, list).findViewById<View>(R.id.row_more).performClick()
        }

        fun titles(tracks: List<Track>): List<String> = tracks.map { it.title }
    }
}
