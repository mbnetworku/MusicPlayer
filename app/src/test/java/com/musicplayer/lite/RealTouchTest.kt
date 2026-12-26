package com.musicplayer.lite

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/**
 * Taps made the way a finger makes them: touch events sent to the whole screen, not a click
 * method called on one view. A view that covers the list, or one that swallows touches, would
 * not be noticed by a test that calls the click listener directly.
 */
@RunWith(RobolectricTestRunner::class)
class RealTouchTest {
    private lateinit var app: Application
    private lateinit var service: PlaybackService

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
    }

    /** The songs are known (the queue tests need them before any screen has asked for them). */
    private fun loadLibrary() {
        Library.get(app).refresh()
        TestMedia.awaitLibrary(Library.get(app))
    }

    private fun openLibrary(): ActivityController<LibraryActivity> {
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        c.windowFocusChanged(true)   // a list only answers a tap while its window has the focus
        TestMedia.awaitLibrary(Library.get(app))
        TestMedia.idle()
        measure(c.get())
        return c
    }

    @Test
    fun tappingASongWithAFingerPlaysItOnAPhone() {
        val c = openLibrary()
        val a = c.get()
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, firstRow(list))
        assertNotNull("the tap started a song", service.currentTrack())
        assertEquals("Ember", service.currentTrack()!!.title)
        assertTrue(service.isPlaying())
        c.pause().stop().destroy()
    }

    private fun tapPartOfFirstRow(part: Int) {
        val c = openLibrary()
        val a = c.get()
        val list = a.findViewById<ListView>(R.id.list)
        val row = firstRow(list)
        val target = when (part) {
            0 -> row.findViewById<View>(R.id.row_art)
            1 -> row.findViewById<View>(R.id.row_title)
            else -> row.findViewById<View>(R.id.row_sub)
        }
        tap(a, target)
        assertNotNull("tapping part $part of the row played nothing", service.currentTrack())
        assertTrue(service.isPlaying())
        c.pause().stop().destroy()
    }

    @Test
    fun tappingOnTheCoverOfARowPlaysIt() {
        tapPartOfFirstRow(0)
    }

    @Test
    fun tappingOnTheTitleOfARowPlaysIt() {
        tapPartOfFirstRow(1)
    }

    @Test
    fun tappingOnTheSecondLineOfARowPlaysIt() {
        tapPartOfFirstRow(2)
    }

    @Test
    fun tappingASecondSongSwitchesToItWhileOneIsPlaying() {
        val c = openLibrary()
        val a = c.get()
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, firstRow(list))
        assertEquals("Ember", service.currentTrack()!!.title)
        measure(a)
        list.setSelection(TestMedia.songPos(list, 1))   // bring the second song to the top of the list
        measure(a)
        tap(a, firstRow(list))
        assertEquals("Glass Cities", service.currentTrack()!!.title)
        c.pause().stop().destroy()
    }

    @Test
    fun theTabsAndTheButtonsAnswerAFinger() {
        val c = openLibrary()
        val a = c.get()
        tap(a, a.findViewById(R.id.tab_albums))
        assertTrue("the Albums tab was chosen by touch", a.findViewById<View>(R.id.tab_albums).isSelected)
        tap(a, a.findViewById(R.id.tab_favorites))
        assertTrue(a.findViewById<View>(R.id.tab_favorites).isSelected)
        tap(a, a.findViewById(R.id.tab_songs))
        assertTrue(a.findViewById<View>(R.id.tab_songs).isSelected)
        c.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "w900dp-h500dp-land")
    fun tappingASongWithAFingerPlaysItOnACarScreen() {
        val c = openLibrary()
        val a = c.get()
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, firstRow(list))
        assertNotNull("the tap started a song in the car layout", service.currentTrack())
        assertTrue(service.isPlaying())
        c.pause().stop().destroy()
    }

    @Test
    @Config(qualifiers = "land")
    fun tappingASongWithAFingerPlaysItOnAPhoneTurnedSideways() {
        val c = openLibrary()
        val a = c.get()
        val list = a.findViewById<ListView>(R.id.list)
        list.setSelection(TestMedia.songPos(list, 0))   // the short screen first shows the Play row and a letter
        measure(a)
        tap(a, firstRow(list))
        assertNotNull(service.currentTrack())
        c.pause().stop().destroy()
    }

    @Test
    fun tappingTheMoreButtonOpensTheMenuAndDoesNotPlay() {
        val c = openLibrary()
        val a = c.get()
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, firstRow(list).findViewById(R.id.row_more))
        assertNotNull("the glass menu is open", openDialog())
        assertNull(service.currentTrack())
        c.pause().stop().destroy()
    }

    @Test
    fun holdingAFingerOnARowOpensTheMenu() {
        val c = openLibrary()
        val a = c.get()
        val list = a.findViewById<ListView>(R.id.list)
        longPress(a, firstRow(list))
        assertNotNull("a long press opens the menu", openDialog())
        c.pause().stop().destroy()
    }

    @Test
    fun tappingAnAlbumOpensIt() {
        val c = openLibrary()
        val a = c.get()
        tap(a, a.findViewById(R.id.tab_albums))
        measure(a)
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, firstRow(list))
        assertEquals("the album is open: its header comes first", RowAdapter.HEADER, row(list, 0).type)
        assertEquals("Afterglow", row(list, 0).title)
        c.pause().stop().destroy()
    }

    @Test
    fun tappingAnArtistOpensThem() {
        val c = openLibrary()
        val a = c.get()
        tap(a, a.findViewById(R.id.tab_artists))
        measure(a)
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, firstRow(list))
        assertEquals(RowAdapter.HEADER, row(list, 0).type)
        c.pause().stop().destroy()
    }

    @Test
    fun tappingASongInsideAFolderPlaysIt() {
        val c = openLibrary()
        val a = c.get()
        tap(a, a.findViewById(R.id.tab_folders))
        measure(a)
        val list = a.findViewById<ListView>(R.id.list)
        repeat(6) {
            var r: RowAdapter.Row? = null
            var at = -1
            for (i in 0 until list.adapter.count) {
                val x = row(list, i)
                if (x.type == RowAdapter.TRACK) {
                    r = x
                    at = i
                    break
                }
            }
            if (r != null) {
                list.setSelection(at)   // bring the song onto the visible part of the list
                measure(a)
                tap(a, list.getChildAt(at - list.firstVisiblePosition))
                assertNotNull("the tap on a song in a folder started it", service.currentTrack())
                assertEquals(r!!.track!!.title, service.currentTrack()!!.title)
                c.pause().stop().destroy()
                return
            }
            var f = -1
            for (i in 0 until list.adapter.count) {
                val x = row(list, i)
                if (x.type == RowAdapter.FOLDER && x.tag != null) {
                    f = i
                    break
                }
            }
            assertTrue("a folder to open", f >= 0)
            tap(a, list.getChildAt(f))
            measure(a)
        }
        throw AssertionError("no song found in any folder")
    }

    @Test
    fun thePlayAllButtonOfAFolderAnswersAFinger() {
        val c = openLibrary()
        val a = c.get()
        tap(a, a.findViewById(R.id.tab_folders))
        measure(a)
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, list.getChildAt(0).findViewById(R.id.hdr_play))
        assertNotNull("Play all at the top of the folders started music", service.currentTrack())
        val all = service.queue().size()
        assertEquals(5, all)
        tap(a, list.getChildAt(1))
        measure(a)
        tap(a, list.getChildAt(0).findViewById(R.id.hdr_play))
        assertTrue("Play all inside a folder started it", service.queue().size() < all)
        c.pause().stop().destroy()
    }

    /** Every tab, upright and sideways, phone and wide screen: a finger on a song plays it. */
    @Test
    fun everyTabPlaysInEveryOrientation() {
        val screens = arrayOf("w360dp-h640dp-port", "w640dp-h360dp-land", "w1024dp-h600dp-land-night")
        val tabs = intArrayOf(R.id.tab_songs, R.id.tab_folders, R.id.tab_albums, R.id.tab_artists, R.id.tab_favorites)
        loadLibrary()
        Favorites.get(app).toggle(Library.get(app).tracks()[0])
        for (q in screens) {
            RuntimeEnvironment.setQualifiers("+$q")
            for (tabId in tabs) {
                val c = openLibrary()
                val a = c.get()
                tap(a, a.findViewById(tabId))
                measure(a)
                val list = a.findViewById<ListView>(R.id.list)
                // Open folders, albums and artists until a song row shows; then tap it.
                for (depth in 0 until 6) {
                    var songAt = -1
                    var openAt = -1
                    for (i in 0 until list.childCount) {
                        val r = row(list, list.firstVisiblePosition + i)
                        if (r.type == RowAdapter.TRACK && songAt < 0) songAt = i
                        if ((r.type == RowAdapter.GROUP || (r.type == RowAdapter.FOLDER && r.tag != null)) &&
                            openAt < 0
                        ) openAt = i
                    }
                    if (songAt >= 0) {
                        tap(a, list.getChildAt(songAt))
                        assertNotNull("$q tab $tabId: the tap started a song", service.currentTrack())
                        break
                    }
                    if (openAt < 0) break               // an empty tab (no favorites yet) has nothing to tap
                    tap(a, list.getChildAt(openAt))
                    measure(a)
                }
                c.pause().stop().destroy()
            }
        }
    }

    @Test
    fun sortingFromTheMenuReordersTheSongs() {
        Prefs.get(app).setSort(SortOrder.TITLE, false)
        val c = openLibrary()
        val a = c.get()
        val list = a.findViewById<ListView>(R.id.list)
        val before = row(list, TestMedia.songPos(list, 0)).track!!.id
        tap(a, a.findViewById(R.id.btn_more))
        var d = openDialog()
        assertNotNull("the menu opened", d)
        val sort = findText(d!!.window!!.decorView, "Sort songs")
        assertNotNull("the menu has Sort songs", sort)
        d.window!!.decorView.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
        d.window!!.decorView.layout(0, 0, 1080, 1920)
        clickRowOf(sort!!)
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS)
        TestMedia.idle()
        d = ShadowDialog.getLatestDialog()
        assertNotNull("the sort choices opened", d)
        val recent = findText(d!!.window!!.decorView, "Artist")
        assertNotNull(recent)
        clickRowOf(recent!!)
        TestMedia.idle()
        val after = row(list, TestMedia.songPos(list, 0)).track!!.id
        assertEquals(SortOrder.ARTIST, Prefs.get(app).sortKey())
        assertTrue("the first song changed", before != after)
        c.pause().stop().destroy()
    }

    @Test
    fun swipingTheCoverChangesTheSongAndTappingChoosesTheMovingBars() {
        loadLibrary()
        service.playQueue(Library.get(app).tracks(), 1, false)
        TestMedia.idle()
        Prefs.get(app).setCoverSwipe(true)
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible()
        c.windowFocusChanged(true)
        TestMedia.idle()
        val a = c.get()
        measure(a)
        val art = a.findViewById<View>(R.id.np_art).parent as View   // the cover frame the finger lands on
        val at = IntArray(2)
        art.getLocationInWindow(at)
        val y = at[1] + art.height / 2f
        val before = service.currentTrack()!!.id

        for (swiping in booleanArrayOf(true, false)) {   // a tap works with the swipe switched off, too
            Prefs.get(app).setCoverSwipe(swiping)
            Prefs.get(app).setBarStyle(EqBarsView.STYLE_BARS)
            tapAt(a, at[0] + art.width * 0.85f, y)
            assertEquals("a tap on the cover does not change the song", before, service.currentTrack()!!.id)
            val menu = openDialog()
            assertNotNull("it opens the chooser for the moving bars", menu)
            clickRowOf(findText(menu!!.window!!.decorView, app.getString(R.string.bar_style_floating))!!)
            TestMedia.idle()
            assertEquals(EqBarsView.STYLE_FLOATING, Prefs.get(app).barStyle())
            assertNull("a choice closes it", openDialog())
        }
        Prefs.get(app).setCoverSwipe(true)

        val mid = at[0] + art.width / 2f
        swipe(a, mid, mid - 300f, y)
        val afterNext = service.currentTrack()!!.id
        assertTrue("swiping left went to the next song", afterNext != before)

        swipe(a, mid, mid + 300f, y)
        assertEquals("swiping right went back", before, service.currentTrack()!!.id)

        Prefs.get(app).setCoverSwipe(false)
        swipe(a, mid, mid - 300f, y)
        assertEquals("nothing happens when the option is off", before, service.currentTrack()!!.id)
        c.pause().stop().destroy()
    }

    @Test
    fun draggingThePlayerDownClosesIt() {
        loadLibrary()
        service.playQueue(Library.get(app).tracks(), 0, false)
        TestMedia.idle()
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible()
        c.windowFocusChanged(true)
        TestMedia.idle()
        val a = c.get()
        measure(a)
        val h = a.resources.displayMetrics.heightPixels
        val w = a.resources.displayMetrics.widthPixels
        val t = SystemClock.uptimeMillis()
        val decor = a.window.decorView
        val x = w / 2f
        decor.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, h * 0.12f, 0))
        for (i in 1..8) {
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 16L * i, MotionEvent.ACTION_MOVE, x, h * 0.12f + h * 0.05f * i, 0))
        }
        decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 150, MotionEvent.ACTION_UP, x, h * 0.52f, 0))
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS)
        assertTrue("a long drag down closed the player", a.isFinishing)
        c.pause().stop().destroy()
    }

    @Test
    fun tappingAFolderOpensIt() {
        val c = openLibrary()
        val a = c.get()
        tap(a, a.findViewById(R.id.tab_folders))
        measure(a)
        val list = a.findViewById<ListView>(R.id.list)
        val before = row(list, 0).path
        tap(a, list.getChildAt(1))                        // the row after the header: a folder
        val after = row(list, 0).path
        assertTrue("the folder was opened: '$before' became '$after'", before != after)
        c.pause().stop().destroy()
    }

    @Test
    fun tappingAFavoritePlaysIt() {
        val c = openLibrary()
        val a = c.get()
        Favorites.get(app).toggle(Library.get(app).tracks()[2])
        tap(a, a.findViewById(R.id.tab_favorites))
        measure(a)
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, list.getChildAt(1))                        // row 0 is the header with Play all and Shuffle
        assertNotNull(service.currentTrack())
        assertEquals(Library.get(app).tracks()[2].title, service.currentTrack()!!.title)
        c.pause().stop().destroy()
    }

    @Test
    fun thePlayAllButtonOfAnAlbumAnswersAFinger() {
        val c = openLibrary()
        val a = c.get()
        tap(a, a.findViewById(R.id.tab_albums))
        measure(a)
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, firstRow(list))                            // open Afterglow
        measure(a)
        tap(a, list.getChildAt(0).findViewById(R.id.hdr_play))
        assertNotNull("Play all started the album", service.currentTrack())
        assertEquals(2, service.queue().size())
        c.pause().stop().destroy()
    }

    @Test
    fun theUpNextListAnswersAFinger() {
        loadLibrary()
        service.playQueue(Library.get(app).tracks(), 0, false)
        TestMedia.idle()
        val c = Robolectric.buildActivity(QueueActivity::class.java).create().start().resume().visible()
        c.windowFocusChanged(true)
        TestMedia.idle()
        val a = c.get()
        measure(a)
        val list = a.findViewById<ListView>(R.id.list)
        tap(a, list.getChildAt(3))
        assertEquals("tapping the fourth song jumped to it", 3, service.queue().position())
        c.pause().stop().destroy()
    }

    @Test
    fun thePlayerControlsAnswerAFinger() {
        loadLibrary()
        service.playQueue(Library.get(app).tracks(), 0, false)
        TestMedia.idle()
        val c = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible()
        c.windowFocusChanged(true)
        TestMedia.idle()
        val a = c.get()
        measure(a)
        assertTrue(service.isPlaying())
        tap(a, a.findViewById(R.id.np_play))
        assertTrue("the play button paused it", !service.isPlaying())
        tap(a, a.findViewById(R.id.np_next))
        assertEquals("next moved on", 1, service.queue().position())
        c.pause().stop().destroy()
    }

    private companion object {
        fun row(list: ListView, position: Int): RowAdapter.Row = list.adapter.getItem(position) as RowAdapter.Row

        /** The screen as a phone or head unit would have laid it out. */
        fun measure(a: Activity) {
            val content = a.window.decorView
            val w = a.resources.displayMetrics.widthPixels
            val h = a.resources.displayMetrics.heightPixels
            content.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            content.layout(0, 0, w, h)
        }

        /** A finger touching the middle of `target` and lifting again, sent to the whole window. */
        fun tap(a: Activity, target: View) {
            val at = IntArray(2)
            target.getLocationInWindow(at)
            val x = at[0] + target.width / 2f
            val y = at[1] + target.height / 2f
            val t = SystemClock.uptimeMillis()
            val decor = a.window.decorView
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
            ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS)
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0))
            ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS)
            TestMedia.idle()
        }

        /** A finger resting on `target` until the list treats it as a long press. */
        fun longPress(a: Activity, target: View) {
            val at = IntArray(2)
            target.getLocationInWindow(at)
            val x = at[0] + target.width / 2f
            val y = at[1] + target.height / 2f
            val t = SystemClock.uptimeMillis()
            val decor = a.window.decorView
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
            ShadowLooper.idleMainLooper(900, TimeUnit.MILLISECONDS)
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 900, MotionEvent.ACTION_UP, x, y, 0))
            ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS)
            TestMedia.idle()
        }

        fun openDialog(): Dialog? {
            val d: Dialog? = ShadowDialog.getLatestDialog()
            return if (d != null && d.isShowing) d else null
        }

        fun firstRow(list: ListView): View {
            assertTrue("the list is laid out and has rows", list.childCount > 0)
            for (i in 0 until list.childCount) {   // skip the Play row and the letters
                val r = row(list, list.firstVisiblePosition + i)
                if (r.type != RowAdapter.HEADER && r.type != RowAdapter.SECTION) return list.getChildAt(i)
            }
            throw AssertionError("no song row on screen")
        }

        fun clickRowOf(label: View) {
            var v: View? = label
            while (v != null && !v.hasOnClickListeners()) {
                v = v.parent as? View
            }
            assertNotNull("the label sits in a tappable row", v)
            v!!.performClick()
        }

        fun findText(v: View, text: String): View? {
            if (v is TextView && v.text.toString().contains(text)) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    val f = findText(v.getChildAt(i), text)
                    if (f != null) return f
                }
            }
            return null
        }

        /** A finger dragging across in several steps. */
        fun swipe(a: Activity, fromX: Float, toX: Float, y: Float) {
            val t = SystemClock.uptimeMillis()
            val decor = a.window.decorView
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, fromX, y, 0))
            for (i in 1..8) {
                ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
                decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 16L * i, MotionEvent.ACTION_MOVE,
                    fromX + (toX - fromX) * i / 8f, y, 0))
            }
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 140, MotionEvent.ACTION_UP, toX, y, 0))
            ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS)
            TestMedia.idle()
        }

        fun tapAt(a: Activity, x: Float, y: Float) {
            val t = SystemClock.uptimeMillis()
            val decor = a.window.decorView
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
            ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS)
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0))
            ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS)
            TestMedia.idle()
        }
    }
}
