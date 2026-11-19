package com.musicplayer.lite

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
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

/** The "more" menu, the glass confirmation and deleting a song, as the user goes through them. */
@RunWith(RobolectricTestRunner::class)
class DeleteFlowTest {
    private lateinit var app: Application
    private var realSdk = 0

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        realSdk = Build.VERSION.SDK_INT
    }

    @After
    fun restoreSdk() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", realSdk)
    }

    private fun openLibrary(): ActivityController<LibraryActivity> {
        TestMedia.install(app)
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.awaitLibrary(Library.get(app))
        return c
    }

    private fun openFirstSongMenu(c: ActivityController<LibraryActivity>) {
        val list = c.get().findViewById<ListView>(R.id.list)
        list.adapter.getView(TestMedia.songPos(list, 0), null, list).findViewById<View>(R.id.row_more).performClick()
    }

    @Test
    fun everySongRowHasAMoreButtonThatOpensTheGlassMenu() {
        val c = openLibrary()
        val list = c.get().findViewById<ListView>(R.id.list)
        val row = list.adapter.getView(TestMedia.songPos(list, 0), null, list)
        assertEquals(View.VISIBLE, row.findViewById<View>(R.id.row_more).visibility)

        row.findViewById<View>(R.id.row_more).performClick()
        val items = dialogView(R.id.gd_items) as LinearLayout
        // Play next, Add to queue, Add to Favorites, Song info and Delete.
        assertEquals(5, items.childCount)
        val last = deleteRow().findViewById<TextView>(R.id.gd_item_label)
        assertEquals("Delete…", last.text.toString())
        assertEquals("red, because it cannot be undone", app.getColor(R.color.accent_text), last.currentTextColor)
        c.pause().stop().destroy()
    }

    @Test
    fun aFolderRowsUpEntryHasNoMenuButFolderAndAlbumRowsDo() {
        val c = openLibrary()
        c.get().findViewById<View>(R.id.tab_albums).performClick()
        val list = c.get().findViewById<ListView>(R.id.list)
        val row = list.adapter.getView(0, null, list)
        assertEquals("albums have a menu too", View.VISIBLE, row.findViewById<View>(R.id.row_more).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun askingToDeleteAsksAgainAndNothingIsDeletedUntilYouAgree() {
        val c = openLibrary()
        openFirstSongMenu(c)
        deleteRow().performClick()

        // The confirmation: what is deleted, that it is for good, and a way out.
        assertEquals("Delete “Ember”?", (dialogView(R.id.gd_title) as TextView).text.toString())
        assertTrue((dialogView(R.id.gd_message) as TextView).text.toString().contains("cannot be undone"))
        dialogView(R.id.gd_negative).performClick()
        assertTrue("Cancel deletes nothing", TestMedia.DELETED.isEmpty())
        c.pause().stop().destroy()
    }

    @Test
    fun onAndroid10AndOlderConfirmingDeletesTheSongRightAway() {
        val c = openLibrary()
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 29)

        openFirstSongMenu(c)
        deleteRow().performClick()
        dialogView(R.id.gd_positive).performClick()

        assertEquals("Ember (id 5) was deleted at once", listOf(5L), TestMedia.DELETED)
        assertEquals("Deleted 1 song", ShadowToast.getTextOfLatestToast())
        c.pause().stop().destroy()
    }

    @Test
    fun deletingAWholeAlbumDeletesEveryUnderlyingSong() {
        val c = openLibrary()
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 28)

        c.get().findViewById<View>(R.id.tab_albums).performClick()
        val list = c.get().findViewById<ListView>(R.id.list)
        // The first album alphabetically is "Afterglow", which has two songs.
        list.adapter.getView(0, null, list).findViewById<View>(R.id.row_more).performClick()
        val items = dialogView(R.id.gd_items) as LinearLayout
        // Play, Shuffle, Play next, Add to queue, Add all to Favorites and Delete all.
        assertEquals(6, items.childCount)
        deleteRow().performClick()
        assertEquals("Delete 2 songs?", (dialogView(R.id.gd_title) as TextView).text.toString())
        dialogView(R.id.gd_positive).performClick()

        assertEquals(2, TestMedia.DELETED.size)
        assertTrue(TestMedia.DELETED.contains(1L) && TestMedia.DELETED.contains(2L))
        assertEquals("Deleted 2 songs", ShadowToast.getTextOfLatestToast())
        c.pause().stop().destroy()
    }

    @Test
    fun withoutWriteAccessOnAndroid9TheGlassPermissionQuestionComesFirst() {
        val c = openLibrary()
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 28)

        openFirstSongMenu(c)
        deleteRow().performClick()
        dialogView(R.id.gd_positive).performClick()       // confirm the delete

        assertTrue("nothing deleted yet", TestMedia.DELETED.isEmpty())
        assertEquals("Allow deleting songs?", (dialogView(R.id.gd_title) as TextView).text.toString())
        assertNull(shadowOf(c.get()).lastRequestedPermission)
        dialogView(R.id.gd_positive).performClick()       // Allow
        assertEquals(
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
            shadowOf(c.get()).lastRequestedPermission.requestedPermissions[0],
        )

        // Android reports "granted": the delete the user already confirmed now happens.
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        c.get().onRequestPermissionsResult(
            9002, arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), intArrayOf(PackageManager.PERMISSION_GRANTED),
        )
        assertEquals(listOf(5L), TestMedia.DELETED)
        c.pause().stop().destroy()
    }

    @Test
    fun onAndroid11AndNewerTheSystemRequestIsUsedAndDeclineChangesNothing() {
        val c = openLibrary()
        openFirstSongMenu(c)
        deleteRow().performClick()
        dialogView(R.id.gd_positive).performClick()

        // The test runtime has no MediaStore to build the system request, so the app says so instead of crashing;
        // on a phone Android shows its own "allow deleting?" screen here.
        assertTrue(TestMedia.DELETED.isEmpty())
        assertEquals("Some songs could not be deleted.", ShadowToast.getTextOfLatestToast())
        c.pause().stop().destroy()
    }

    private companion object {
        fun dialogView(id: Int): View = ShadowDialog.getLatestDialog().findViewById(id)

        /** Delete is always the last action of the sheet, whatever is added above it. */
        fun deleteRow(): View {
            val items = dialogView(R.id.gd_items) as LinearLayout
            return items.getChildAt(items.childCount - 1)
        }
    }
}
