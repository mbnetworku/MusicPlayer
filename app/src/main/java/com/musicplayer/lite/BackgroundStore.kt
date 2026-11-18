package com.musicplayer.lite

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors

/**
 * The picture behind the glass panels when the user chose their own picture or the device
 * wallpaper. The picture is copied (and scaled down) into the app's private storage once, so the
 * app never needs to keep access to the user's gallery or wallpaper.
 */
@SuppressLint("ExifInterface")   // the platform class reads a stream from Android 7, which is enough here
object BackgroundStore {
    /** What [saveWallpaper] managed to read. */
    const val FAILED = 0
    const val PICTURE = 1
    const val COLORS = 2

    fun interface Callback {
        fun onBitmap(bitmap: Bitmap?)
    }

    /** Which of the two saved backgrounds: the user's own picture, or the device wallpaper. */
    const val KIND_PICTURE = 0
    const val KIND_WALLPAPER = 1

    private val FILES = arrayOf("glass_picture.jpg", "glass_wallpaper.jpg")
    /** Longest side of the stored picture, in pixels. More would only slow the blur down. */
    private const val MAX_SIDE = 1280
    private val IO = Executors.newSingleThreadExecutor()
    private val MAIN = Handler(Looper.getMainLooper())
    private val LOCK = Any()

    private val CACHE = arrayOfNulls<Bitmap>(2)
    private val CACHE_STAMP = LongArray(2)

    @JvmStatic
    fun file(c: Context, kind: Int): File = File(c.filesDir, FILES[kind])

    @JvmStatic
    fun has(c: Context, kind: Int): Boolean = file(c, kind).isFile

    /** The saved background that goes with a Settings choice (Appearance.BG_PICTURE or BG_WALLPAPER). */
    @JvmStatic
    fun kindFor(glassBackground: Int): Int =
        if (glassBackground == Appearance.BG_WALLPAPER) KIND_WALLPAPER else KIND_PICTURE

    // ---- saving ------------------------------------------------------------------------------

    /** Copies a picture the user picked. Run on a background thread. Returns false if it cannot be read. */
    @JvmStatic
    fun savePicture(c: Context, uri: Uri): Boolean {
        try {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            (c.contentResolver.openInputStream(uri) ?: return false).use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sampleSize(maxOf(bounds.outWidth, bounds.outHeight), MAX_SIDE)
            val decoded = (c.contentResolver.openInputStream(uri) ?: return false).use { input ->
                BitmapFactory.decodeStream(input, null, opts)
            } ?: return false
            var degrees = 0
            try {
                c.contentResolver.openInputStream(uri)?.use { input -> degrees = exifDegrees(ExifInterface(input)) }
            } catch (ignored: IOException) {
                // No usable orientation tag: show the picture as it is.
            } catch (ignored: RuntimeException) {
                // No usable orientation tag: show the picture as it is.
            }
            return write(c, KIND_PICTURE, fitAndRotate(decoded, degrees))
        } catch (e: IOException) {
            return false
        } catch (e: RuntimeException) {
            return false
        }
    }

    /**
     * Takes the device wallpaper. Android lets an app read the wallpaper picture only with some
     * permissions (and not at all on the newest versions); without that, the wallpaper's three main
     * colours are always available, so a soft gradient of them is saved instead.
     */
    @JvmStatic
    @SuppressLint("MissingPermission", "NewApi")   // the SecurityException below is the answer when it is missing
    fun saveWallpaper(c: Context): Int {
        val wm = WallpaperManager.getInstance(c)
        try {
            val d = wm.drawable
            if (d != null) {
                val b = fromDrawable(d)
                if (b != null && write(c, KIND_WALLPAPER, b)) return PICTURE
            }
        } catch (ignored: RuntimeException) {
            // The picture is off limits; the colours below are not.
        }
        if (Build.VERSION.SDK_INT >= 27) {
            try {
                val colors = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                if (colors != null) {
                    val primary = colors.primaryColor.toArgb()
                    val secondary = colors.secondaryColor?.toArgb() ?: primary
                    val tertiary = colors.tertiaryColor?.toArgb() ?: secondary
                    if (write(c, KIND_WALLPAPER, gradient(primary, secondary, tertiary))) return COLORS
                }
            } catch (ignored: RuntimeException) {
                // No wallpaper information on this device.
            }
        }
        return FAILED
    }

    private fun fromDrawable(d: Drawable): Bitmap? {
        val w = d.intrinsicWidth
        val h = d.intrinsicHeight
        if (w <= 0 || h <= 0) return null
        val scale = minOf(1f, MAX_SIDE / maxOf(w, h).toFloat())
        val tw = maxOf(1, Math.round(w * scale))
        val th = maxOf(1, Math.round(h * scale))
        val b = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        d.setBounds(0, 0, tw, th)
        d.draw(canvas)
        return b
    }

    /** A tall soft gradient from the wallpaper's colours, with a glow in the middle. */
    @JvmStatic
    fun gradient(primary: Int, secondary: Int, tertiary: Int): Bitmap {
        val w = 360
        val h = 720
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(), intArrayOf(primary, secondary, tertiary),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = RadialGradient(
            w * 0.75f, h * 0.3f, h * 0.45f, (secondary and 0x00FFFFFF) or 0x66000000,
            secondary and 0x00FFFFFF, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        return b
    }

    private fun write(c: Context, kind: Int, bitmap: Bitmap): Boolean {
        val f = file(c, kind)
        try {
            FileOutputStream(f).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)) return false
            }
        } catch (e: IOException) {
            f.delete()
            return false
        }
        synchronized(LOCK) {
            CACHE[kind] = null
        }
        return true
    }

    // ---- loading -----------------------------------------------------------------------------

    /** Loads the saved picture on a background thread and calls back on the main thread (null if none). */
    @JvmStatic
    fun load(c: Context, kind: Int, callback: Callback) {
        val app = c.applicationContext
        IO.execute {
            val b = loadNow(app, kind)
            MAIN.post { callback.onBitmap(b) }
        }
    }

    @JvmStatic
    fun loadNow(c: Context, kind: Int): Bitmap? = synchronized(LOCK) {
        val f = file(c, kind)
        if (!f.isFile) return null
        val cached = CACHE[kind]
        if (cached != null && CACHE_STAMP[kind] == f.lastModified()) return cached
        val opts = BitmapFactory.Options()
        opts.inSampleSize = 2   // the backdrop is blurred anyway
        val b = BitmapFactory.decodeFile(f.absolutePath, opts)
        CACHE[kind] = b
        CACHE_STAMP[kind] = f.lastModified()
        b
    }

    // ---- helpers -----------------------------------------------------------------------------

    @JvmStatic
    fun sampleSize(longest: Int, target: Int): Int {
        var s = 1
        while (longest / (s * 2) >= target) s *= 2
        return s
    }

    private fun exifDegrees(exif: ExifInterface): Int =
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    private fun fitAndRotate(src: Bitmap, degrees: Int): Bitmap {
        val scale = minOf(1f, MAX_SIDE / maxOf(src.width, src.height).toFloat())
        if (degrees == 0 && scale == 1f) return src
        val m = Matrix()
        if (scale != 1f) m.postScale(scale, scale)
        if (degrees != 0) m.postRotate(degrees.toFloat())
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }
}
