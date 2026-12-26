package com.musicplayer.lite

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * The window background of the liquid-glass look. It can show:
 *  - the current cover art, shrunk to a few pixels (which blurs it), blown back up and
 *    toned for legibility; with nothing playing, a soft aurora;
 *  - a picture the user chose, or the device wallpaper, softened the same way but cropped
 *    to the screen instead of stretched;
 *  - a plain white or black page.
 * When what it shows changes, the new backdrop fades in.
 */
class BackdropDrawable(c: Context) : Drawable() {

    /** One thing the backdrop can show. */
    private class Layer(
        /** Null for the aurora and for the plain page. */
        val bitmap: Bitmap?,
        /** Pictures are cropped to the window; covers are stretched. */
        val crop: Boolean,
        val plain: Boolean,
    ) {
        /** The few pixels of a cover, for mixing two covers; null for everything else. */
        val pixels: IntArray? = if (bitmap == null || crop) null else {
            IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
        }
    }

    /** Two covers mixed while one changes into the other: drawing one picture is half the work of drawing two. */
    private var mixed: Bitmap? = null
    private var mixedPixels = IntArray(0)

    private val night: Boolean = Appearance.isNight(c)
    private val plainColor: Int = c.getColor(R.color.bg)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrimPaint = Paint()
    private val dst = RectF()
    private val src = Rect()

    private var base = Layer(null, false, false)
    private var incoming: Layer? = null
    private var fade = 0f
    private var animator: ValueAnimator? = null
    /** Where the slow drift of the ambient colours is, 0 to 1 around, and the animator that moves it. */
    private var drift = 0f
    private var drifter: ValueAnimator? = null
    private var lastDriftDraw = 0L

    private var auroraBase: Shader? = null
    private val glows = arrayOfNulls<Shader>(3)
    private val glowAt = arrayOf(floatArrayOf(0.86f, 0.10f), floatArrayOf(0.08f, 0.86f), floatArrayOf(0.22f, 0.34f))

    init {
        val vivid = ColorMatrix()
        vivid.setSaturation(1.5f)
        bitmapPaint.colorFilter = ColorMatrixColorFilter(vivid)
    }

    /**
     * Shows `art` (or, without art, colours derived from `fallbackKey`).
     * An empty key with no art shows the aurora.
     */
    fun setArt(art: Bitmap?, fallbackKey: String?, animate: Boolean) {
        val next: Bitmap? = if (art != null) {
            tone(blur(art), night)
        } else if (!fallbackKey.isNullOrEmpty()) {
            tone(blur(fromColors(ArtLoader.paletteFor(fallbackKey))), night)
        } else {
            null
        }
        show(Layer(next, false, false), animate)
    }

    /** Shows a picture (the user's own, or the wallpaper), softened and cropped to the window. */
    fun setPicture(picture: Bitmap?, animate: Boolean) {
        if (picture == null) {
            setPlain(animate)
            return
        }
        show(Layer(tone(soften(picture), night), true, false), animate)
    }

    /** A plain page in the theme's background colour: white, or black at night. */
    fun setPlain(animate: Boolean) {
        show(Layer(null, false, true), animate)
    }

    private fun show(layer: Layer, animate: Boolean) {
        animator?.cancel()
        if (!animate) {
            base = layer
            incoming = null
            fade = 0f
            invalidateSelf()
            return
        }
        incoming?.let { base = it }
        incoming = layer
        fade = 0f
        val a = ValueAnimator.ofFloat(0f, 1f)
        animator = a
        a.duration = FADE_MS.toLong()
        a.addUpdateListener { anim ->
            fade = anim.animatedValue as Float
            val inc = incoming
            if (fade >= 1f && inc != null) {
                base = inc
                incoming = null
            }
            invalidateSelf()
        }
        a.start()
    }

    /** The blurred, toned art on show, or null while the aurora or a plain page is. */
    fun shown(): Bitmap? = (incoming ?: base).bitmap

    // ---- drawing ---------------------------------------------------------------------

    override fun onBoundsChange(b: Rect) {
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        auroraBase = if (night) {
            LinearGradient(0f, 0f, 0f, h, 0xFF121A2E.toInt(), 0xFF0A0E14.toInt(), Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, 0f, 0f, h, 0xFFEAF2FF.toInt(), 0xFFFFF3E8.toInt(), Shader.TileMode.CLAMP)
        }
        val colors = if (night) {
            intArrayOf(0x38FFB020, 0x2E2BB5A7, 0x296A5BFF)
        } else {
            intArrayOf(0x40FFB020, 0x385AA9FF, 0x2EB08CFF)
        }
        for (i in 0 until 3) {
            val radius = maxOf(w, h) * (if (i == 1) 0.75f else 0.6f)
            glows[i] = RadialGradient(
                w * glowAt[i][0], h * glowAt[i][1], radius,
                colors[i], colors[i] and 0x00FFFFFF, Shader.TileMode.CLAMP,
            )
        }
        // The colours glow at the top and melt into the black or white page further down.
        val page = plainColor and 0x00FFFFFF
        scrimPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf((0x4D shl 24) or page, (0xC4 shl 24) or page, (0xF5 shl 24) or page),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val next = incoming
        val mix = if (next == null) null else mix(base, next)
        if (mix != null) {
            drawBitmap(canvas, b, mix, false, 255)
            return
        }
        drawLayer(canvas, b, base, 255)
        next?.let { drawLayer(canvas, b, it, Math.round(255 * fade)) }
    }

    /** The two covers as one picture, as far as the change has come; null when they cannot be mixed. */
    private fun mix(from: Layer, to: Layer): Bitmap? {
        val a = from.pixels ?: return null
        val b = to.pixels ?: return null
        val size = to.bitmap!!
        if (a.size != b.size || from.bitmap!!.width != size.width) return null
        if (mixedPixels.size != b.size) mixedPixels = IntArray(b.size)
        val part = Math.round(256 * fade)
        for (i in b.indices) mixedPixels[i] = mixColor(a[i], b[i], part)
        val m = mixed?.takeIf { it.width == size.width && it.height == size.height }
            ?: Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888).also { mixed = it }
        m.setPixels(mixedPixels, 0, size.width, 0, 0, size.width, size.height)
        return m
    }

    private fun drawLayer(canvas: Canvas, b: Rect, layer: Layer, alpha: Int) {
        if (alpha <= 0) return
        if (layer.plain) {
            fillPaint.shader = null
            fillPaint.color = plainColor
            fillPaint.alpha = alpha
            canvas.drawRect(b, fillPaint)
            return
        }
        val bitmap = layer.bitmap
        if (bitmap == null) {
            fillPaint.alpha = alpha
            fillPaint.shader = auroraBase
            canvas.drawRect(b, fillPaint)
            for (glow in glows) {
                fillPaint.shader = glow
                canvas.drawRect(b, fillPaint)
            }
            return
        }
        drawBitmap(canvas, b, bitmap, layer.crop, alpha)
    }

    /** Draws a blurred picture over the whole window, with the dark (or light) veil that keeps text readable. */
    private fun drawBitmap(canvas: Canvas, b: Rect, bitmap: Bitmap, crop: Boolean, alpha: Int) {
        // A little larger than the window, so the blurred edge never shows.
        val growX = b.width() * 0.08f
        val growY = b.height() * 0.08f
        dst.set(b.left - growX, b.top - growY, b.right + growX, b.bottom + growY)
        if (!crop) {
            // The ambient colours drift slowly, a few percent in each direction, and never show an edge.
            val a = drift * 2 * Math.PI
            dst.offset(sin(a).toFloat() * b.width() * 0.035f, cos(a).toFloat() * b.height() * 0.025f)
        }
        bitmapPaint.alpha = alpha
        if (crop) {
            cropTo(bitmap.width, bitmap.height, dst.width(), dst.height(), src)
            canvas.drawBitmap(bitmap, src, dst, bitmapPaint)
        } else {
            canvas.drawBitmap(bitmap, null, dst, bitmapPaint)
        }
        scrimPaint.alpha = alpha
        canvas.drawRect(b, scrimPaint)
    }

    /** Start or stop the slow drift of the colours (the ambient look). It stops by itself when animations are off. */
    fun setDrifting(on: Boolean) {
        val d = drifter
        if (on && d == null && ValueAnimator.areAnimatorsEnabled()) {
            val anim = ValueAnimator.ofFloat(0f, 1f)
            drifter = anim
            anim.duration = 26000
            anim.interpolator = LinearInterpolator()
            anim.repeatCount = ValueAnimator.INFINITE
            anim.addUpdateListener { a ->
                // About 20 frames a second is plenty for a slow drift, and keeps the battery cost low.
                val now = SystemClock.uptimeMillis()
                if (now - lastDriftDraw < 50) return@addUpdateListener
                lastDriftDraw = now
                drift = a.animatedValue as Float
                invalidateSelf()
            }
            anim.setCurrentFraction(drift)   // go on from where it stood still, without a jump
            anim.start()
        } else if (!on && d != null) {
            d.cancel()
            drifter = null
        }
    }

    fun isDrifting(): Boolean = drifter != null

    override fun setAlpha(alpha: Int) {
        // The backdrop is always opaque.
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        // Not supported.
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    companion object {
        private const val SIZE = 24
        /** The short side of a softened picture, in pixels. */
        private const val PICTURE_SIDE = 72
        private const val FADE_MS = 500

        /** The brightest the backdrop gets at night, so light text stays readable on top of it. */
        const val NIGHT_MAX_LUMA = 0.26f
        /** The darkest the backdrop gets by day, so dark text stays readable on top of it. */
        const val DAY_MIN_LUMA = 0.80f

        /** The part of a `bw` x `bh` bitmap that fills a `dw` x `dh` area without stretching. */
        @JvmStatic
        fun cropTo(bw: Int, bh: Int, dw: Float, dh: Float, out: Rect) {
            val scale = maxOf(dw / bw, dh / bh)
            val w = minOf(bw, Math.round(dw / scale))
            val h = minOf(bh, Math.round(dh / scale))
            val left = (bw - w) / 2
            val top = (bh - h) / 2
            out.set(left, top, left + w, top + h)
        }

        /** A colour between two solid colours: [part] of 256 is the second one. */
        @JvmStatic
        fun mixColor(a: Int, b: Int, part: Int): Int {
            val rest = 256 - part
            val redBlue = ((a and 0xFF00FF) * rest + (b and 0xFF00FF) * part) ushr 8 and 0xFF00FF
            val green = ((a and 0xFF00) * rest + (b and 0xFF00) * part) ushr 8 and 0xFF00
            return -0x1000000 or redBlue or green
        }

        // ---- blur ---------------------------------------------------------------------------

        private fun fromColors(pair: IntArray): Bitmap {
            val mid = blend(pair[0], pair[1])
            val bmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
            bmp.setPixel(0, 0, pair[1])
            bmp.setPixel(1, 0, mid)
            bmp.setPixel(0, 1, mid)
            bmp.setPixel(1, 1, pair[0])
            return bmp
        }

        private fun blend(a: Int, b: Int): Int = Color.argb(
            255, (Color.red(a) + Color.red(b)) / 2,
            (Color.green(a) + Color.green(b)) / 2, (Color.blue(a) + Color.blue(b)) / 2,
        )

        /** Shrinks to SIZE x SIZE and softens with a few box-blur passes. Cheap enough for the UI thread. */
        @JvmStatic
        fun blur(src: Bitmap): Bitmap = blur(src, SIZE, SIZE)

        /** A picture softened to a few dozen pixels on its short side, keeping its proportions. */
        @JvmStatic
        fun soften(src: Bitmap): Bitmap {
            val sw = src.width
            val sh = src.height
            val scale = PICTURE_SIDE / minOf(sw, sh).toFloat()
            return blur(src, maxOf(1, Math.round(sw * scale)), maxOf(1, Math.round(sh * scale)))
        }

        private fun blur(src: Bitmap, w: Int, h: Int): Bitmap {
            val small = Bitmap.createScaledBitmap(src, w, h, true)
            val px = IntArray(w * h)
            small.getPixels(px, 0, w, 0, 0, w, h)
            for (pass in 0 until 3) {
                boxBlur(px, w, h, true)
                boxBlur(px, w, h, false)
            }
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }

        /**
         * Keeps a blurred cover inside a brightness range where the text on top of it is readable,
         * whatever the cover looks like: bright covers are darkened at night and dark covers are
         * lightened by day. The hue stays, so the backdrop still takes its colour from the cover.
         */
        @JvmStatic
        fun tone(blurred: Bitmap, night: Boolean): Bitmap {
            val w = blurred.width
            val h = blurred.height
            val px = IntArray(w * h)
            blurred.getPixels(px, 0, w, 0, 0, w, h)
            for (i in px.indices) px[i] = toneColor(px[i], night)
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }

        @JvmStatic
        fun toneColor(c: Int, night: Boolean): Int {
            var r = Color.red(c) / 255f
            var g = Color.green(c) / 255f
            var b = Color.blue(c) / 255f
            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
            if (night && luma > NIGHT_MAX_LUMA) {
                val k = NIGHT_MAX_LUMA / luma          // scale towards black
                r *= k
                g *= k
                b *= k
            } else if (!night && luma < DAY_MIN_LUMA) {
                val k = (DAY_MIN_LUMA - luma) / (1f - luma)   // mix towards white
                r += (1f - r) * k
                g += (1f - g) * k
                b += (1f - b) * k
            }
            return Color.rgb(Math.round(r * 255f), Math.round(g * 255f), Math.round(b * 255f))
        }

        private fun boxBlur(px: IntArray, w: Int, h: Int, horizontal: Boolean) {
            val radius = 2
            val window = radius * 2 + 1
            val lines = if (horizontal) h else w
            val length = if (horizontal) w else h
            val line = IntArray(length)
            for (row in 0 until lines) {
                for (i in 0 until length) {
                    line[i] = px[if (horizontal) row * w + i else i * w + row]
                }
                for (i in 0 until length) {
                    var a = 0
                    var r = 0
                    var g = 0
                    var b = 0
                    for (k in -radius..radius) {
                        val c = line[minOf(length - 1, maxOf(0, i + k))]
                        a += c ushr 24
                        r += (c shr 16) and 0xFF
                        g += (c shr 8) and 0xFF
                        b += c and 0xFF
                    }
                    px[if (horizontal) row * w + i else i * w + row] =
                        ((a / window) shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
                }
            }
        }
    }
}
