package com.musicplayer.lite

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.FileOutputStream

/** The picture behind the glass: how it is stored, cropped and chosen. */
@RunWith(RobolectricTestRunner::class)
class BackgroundTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
        for (kind in intArrayOf(BackgroundStore.KIND_PICTURE, BackgroundStore.KIND_WALLPAPER)) {
            BackgroundStore.file(app, kind).delete()
        }
    }

    @Test
    fun thePictureAndTheWallpaperAreKeptSeparately() {
        assertNotEquals(
            BackgroundStore.file(app, BackgroundStore.KIND_PICTURE),
            BackgroundStore.file(app, BackgroundStore.KIND_WALLPAPER),
        )
        assertEquals(BackgroundStore.KIND_PICTURE, BackgroundStore.kindFor(Appearance.BG_PICTURE))
        assertEquals(BackgroundStore.KIND_WALLPAPER, BackgroundStore.kindFor(Appearance.BG_WALLPAPER))
        assertFalse(BackgroundStore.has(app, BackgroundStore.KIND_PICTURE))
        assertNull("nothing saved, nothing loaded", BackgroundStore.loadNow(app, BackgroundStore.KIND_PICTURE))
    }

    @Test
    fun bigPicturesAreReadAtAReducedSize() {
        assertEquals(1, BackgroundStore.sampleSize(1000, 1280))
        assertEquals(1, BackgroundStore.sampleSize(1500, 1280))
        assertEquals(2, BackgroundStore.sampleSize(2600, 1280))
        assertEquals(4, BackgroundStore.sampleSize(5200, 1280))
        assertEquals("never below what is needed", 8, BackgroundStore.sampleSize(10_240, 1280))
    }

    @Test
    fun aPictureThatCannotBeReadIsRefused() {
        assertFalse(BackgroundStore.savePicture(app, Uri.fromFile(File("/no/such/picture.jpg"))))
        assertFalse(BackgroundStore.has(app, BackgroundStore.KIND_PICTURE))
    }

    @Test
    fun aChosenPictureIsStoredAndLoaded() {
        val source = File.createTempFile("picked", ".png")
        val original = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        FileOutputStream(source).use { original.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(BackgroundStore.savePicture(app, Uri.fromFile(source)))
        assertTrue(BackgroundStore.has(app, BackgroundStore.KIND_PICTURE))
        assertNotNull(BackgroundStore.loadNow(app, BackgroundStore.KIND_PICTURE))
        assertFalse("the wallpaper slot is untouched", BackgroundStore.has(app, BackgroundStore.KIND_WALLPAPER))
    }

    @Test
    fun theWallpaperColoursMakeATallGradient() {
        val g = BackgroundStore.gradient(0xFF336699.toInt(), 0xFF99CC33.toInt(), 0xFFCC3366.toInt())
        assertTrue("taller than wide, like a phone screen", g.height > g.width)
    }

    @Test
    fun aPictureIsCroppedToTheWindowNotStretched() {
        val r = Rect()
        // A wide 4:2 picture into a tall 1:2 window keeps the middle and uses the full height.
        BackdropDrawable.cropTo(400, 200, 100f, 200f, r)
        assertEquals(100, r.width())
        assertEquals(200, r.height())
        assertEquals("centred", 150, r.left)
        // A tall picture into a wide window keeps the middle band.
        BackdropDrawable.cropTo(200, 400, 200f, 100f, r)
        assertEquals(200, r.width())
        assertEquals(100, r.height())
        assertEquals("centred", 150, r.top)
        // Same shape: the whole picture.
        BackdropDrawable.cropTo(300, 600, 150f, 300f, r)
        assertEquals(Rect(0, 0, 300, 600), r)
    }

    @Test
    fun thePlainPageIsTheThemeBackgroundAndAPictureIsSoftened() {
        val plain = BackdropDrawable(app)
        plain.setPlain(false)
        plain.setBounds(0, 0, 200, 400)
        plain.draw(Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)))
        assertNull("a plain page has no picture", plain.shown())

        val picture = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        picture.eraseColor(0xFF8899AA.toInt())
        val soft = BackdropDrawable.soften(picture)
        assertEquals("the short side becomes a few dozen pixels", 72, minOf(soft.width, soft.height))
        assertTrue("and the proportions are kept", soft.width > soft.height)

        val backdrop = BackdropDrawable(app)
        backdrop.setPicture(picture, false)
        assertNotNull(backdrop.shown())
        backdrop.setPicture(null, false)
        assertNull("no picture falls back to the plain page", backdrop.shown())
    }
}
