package com.musicplayer.lite

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

/** Choosing what shows behind the liquid-glass panels. */
@RunWith(RobolectricTestRunner::class)
class BackgroundSettingsTest {
    private lateinit var app: Application
    private lateinit var prefs: Prefs

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
        prefs = Prefs.get(app)
        for (kind in intArrayOf(BackgroundStore.KIND_PICTURE, BackgroundStore.KIND_WALLPAPER)) {
            BackgroundStore.file(app, kind).delete()
        }
    }

    private fun open(fromWhitePage: Boolean = true): ActivityController<SettingsActivity> {
        if (fromWhitePage) prefs.setGlassBackground(Appearance.BG_PLAIN)
        return Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().visible()
    }

    @Test
    fun aPureWhiteOrBlackPageIsTheDefault() {
        val c = open(false)
        val group = c.get().findViewById<RadioGroup>(R.id.bg_group)
        assertEquals(R.id.bg_plain, group.checkedRadioButtonId)
        assertEquals(Appearance.BG_PLAIN, prefs.glassBackground())
        assertEquals(
            "pick a picture from your gallery",
            c.get().findViewById<TextView>(R.id.bg_picture_sub).text.toString(),
            app.getString(R.string.set_bg_picture_none),
        )
        assertEquals("nothing to refresh yet", View.GONE, c.get().findViewById<View>(R.id.bg_wallpaper_update).visibility)
        c.pause().stop().destroy()
    }

    @Test
    fun coverArtIsChosenAndRememberedAtOnce() {
        val c = open()
        c.get().findViewById<RadioGroup>(R.id.bg_group).check(R.id.bg_cover)
        assertEquals(Appearance.BG_COVER, prefs.glassBackground())
        assertTrue("the screen rebuilds itself to show it", c.get().isFinishing)
        val next = shadowOf(c.get()).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, next.component!!.className)
        c.pause().stop().destroy()
    }

    @Test
    fun myPictureOpensTheGalleryFirstAndOnlyAppliesOnceOneIsPicked() {
        val c = open()
        val a = c.get()
        a.findViewById<RadioGroup>(R.id.bg_group).check(R.id.bg_picture)

        val started = shadowOf(a).nextStartedActivityForResult
        assertNotNull("the system picker was opened", started)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, started.intent.action)
        assertEquals("image/*", started.intent.type)
        assertEquals("nothing applies before a picture exists", Appearance.BG_PLAIN, prefs.glassBackground())
        assertEquals(
            "the choice goes back to what it was", R.id.bg_plain,
            a.findViewById<RadioGroup>(R.id.bg_group).checkedRadioButtonId,
        )

        // The user picks a picture.
        val picture = File.createTempFile("wallpaper", ".png")
        FileOutputStream(picture).use {
            Bitmap.createBitmap(120, 240, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        shadowOf(a).receiveResult(started.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(picture)))
        // The copy happens on a background thread; give it a moment, then let the main thread apply it.
        var i = 0
        while (i < 100 && !BackgroundStore.has(app, BackgroundStore.KIND_PICTURE)) {
            Thread.sleep(30)
            i++
        }
        assertTrue("the picture is stored in the app", BackgroundStore.has(app, BackgroundStore.KIND_PICTURE))
        i = 0
        while (i < 100 && prefs.glassBackground() != Appearance.BG_PICTURE) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(30)
            i++
        }
        assertEquals(Appearance.BG_PICTURE, prefs.glassBackground())
        c.pause().stop().destroy()
    }

    @Test
    fun cancellingThePickerChangesNothing() {
        val c = open()
        val a = c.get()
        a.findViewById<View>(R.id.bg_pick).performClick()
        val started = shadowOf(a).nextStartedActivityForResult
        shadowOf(a).receiveResult(started.intent, Activity.RESULT_CANCELED, null)
        assertEquals(Appearance.BG_PLAIN, prefs.glassBackground())
        assertFalse(BackgroundStore.has(app, BackgroundStore.KIND_PICTURE))
        c.pause().stop().destroy()
    }

    @Test
    fun theWallpaperIsAskedForInAGlassPopUp() {
        val c = open()
        c.get().findViewById<RadioGroup>(R.id.bg_group).check(R.id.bg_wallpaper)
        val dialog = ShadowDialog.getLatestDialog()
        assertEquals("Use your wallpaper?", dialog.findViewById<TextView>(R.id.gd_title).text.toString())
        assertEquals("Allow", dialog.findViewById<TextView>(R.id.gd_positive).text.toString())
        assertEquals("not applied until Android has handed it over", Appearance.BG_PLAIN, prefs.glassBackground())
        dialog.findViewById<View>(R.id.gd_negative).performClick()
        assertEquals(Appearance.BG_PLAIN, prefs.glassBackground())
        c.pause().stop().destroy()
    }

    @Test
    fun savedBackgroundsAreDescribedHonestly() {
        // A picture is saved, and the wallpaper could only give its colours.
        BackgroundStore.savePicture(app, Uri.fromFile(File("/no/such")))   // refused, nothing saved
        assertFalse(BackgroundStore.has(app, BackgroundStore.KIND_PICTURE))
        prefs.setWallpaperIsColors(true)
        val saved = BackgroundStore.file(app, BackgroundStore.KIND_WALLPAPER)
        assertTrue(saved.createNewFile() || saved.exists())
        val c = open()
        assertEquals(
            app.getString(R.string.set_bg_wallpaper_colors),
            c.get().findViewById<TextView>(R.id.bg_wallpaper_sub).text.toString(),
        )
        assertEquals(
            "and it can be refreshed", View.VISIBLE, c.get().findViewById<View>(R.id.bg_wallpaper_update).visibility,
        )
        c.pause().stop().destroy()
    }

    @Test
    fun theLookSignatureChangesWithTheBackgroundSoOpenScreensRebuild() {
        prefs.setGlass(true)
        prefs.setGlassBackground(Appearance.BG_PLAIN)
        val plain = Appearance.signature(app)
        prefs.setGlassBackground(Appearance.BG_COVER)
        val cover = Appearance.signature(app)
        assertNotEquals(plain, cover)
        assertFalse("plain glass gets its own fills", Appearance.glassPlain(app))
        prefs.setGlassBackground(Appearance.BG_PLAIN)
        assertTrue(Appearance.glassPlain(app))
        prefs.setGlass(false)
        assertFalse("flat looks are never glass", Appearance.glassPlain(app))
    }

    @Test
    fun theAmbientSwitchIsOffByDefaultAndTurnsTheCoverColoursOn() {
        prefs.setGlassBackground(Appearance.BG_PLAIN)
        val c = open(false)
        val ambient = c.get().findViewById<View>(R.id.row_ambient).findViewById<Switch>(R.id.set_switch)
        assertFalse("off by default: a pure black or white page", ambient.isChecked)
        ambient.isChecked = true
        assertEquals(Appearance.BG_COVER, prefs.glassBackground())
        c.pause().stop().destroy()
    }

    @Test
    fun theAmbientSwitchShowsTheSavedChoiceAndTurnsOff() {
        prefs.setGlassBackground(Appearance.BG_COVER)
        val c = open(false)
        val ambient = c.get().findViewById<View>(R.id.row_ambient).findViewById<Switch>(R.id.set_switch)
        assertTrue("it shows the saved choice", ambient.isChecked)
        ambient.isChecked = false
        assertEquals(Appearance.BG_PLAIN, prefs.glassBackground())
        c.pause().stop().destroy()
    }
}
