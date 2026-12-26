package com.musicplayer.lite

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * A frosted-glass panel: a translucent fill, a bright highlight along the top, a soft shade
 * along the bottom and a gradient rim that is brightest at the top left. It is drawn over the
 * blurred backdrop, so the frosting comes from what is behind it.
 */
class GlassDrawable private constructor(
    private val density: Float,
    private val night: Boolean,
    private val shape: Int,
    private val accent: Boolean,
    private val strong: Boolean,
    private val style: Int,
    private val scale: Float,
    /** The accent glass is blue in the New design, and plain white (black on a white page) in Classic. */
    private val accentFill: Int,
) : Drawable() {
    private val k: Float = if (accent || style == STYLE_DIALOG) 1f else scale
    private val cardRadius: Float = (if (style == STYLE_DIALOG) 28 else 26) * density
    private val stroke: Float = 1.2f * density
    private val fillColor: Int
    private val highlight: Int
    private val shade: Int
    private val rimBright: Int
    private val rimFaint: Int
    private val hairline: Int

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val top = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bottom = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hair = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowColor: Int
    private val rect = RectF()
    private val rectGlow = RectF()
    private var alphaValue = 255

    init {
        if (accent) {
            fillColor = accentFill
            highlight = 0x4DFFFFFF
            shade = 0x26000000
            rimBright = 0xA6FFFFFF.toInt()
            rimFaint = 0x33FFFFFF
            hairline = 0
        } else if (style == STYLE_DIALOG) {
            if (night) {
                fillColor = 0xF5212121.toInt()
                highlight = 0x1AFFFFFF
                shade = 0x33000000
                rimBright = 0x4DFFFFFF
                rimFaint = 0x0FFFFFFF
                hairline = 0
            } else {
                fillColor = 0xF5FFFFFF.toInt()
                highlight = 0xCCFFFFFF.toInt()
                shade = 0x14000000
                rimBright = 0xFFFFFFFF.toInt()
                rimFaint = 0x80FFFFFF.toInt()
                hairline = 0x1F000000
            }
        } else if (style == STYLE_PLAIN) {
            if (night) {
                fillColor = if (strong) 0xFF3F3F3F.toInt() else 0xE6272727.toInt()
                highlight = 0x14FFFFFF
                shade = 0x33000000
                rimBright = 0xA6CFE3FF.toInt()   // the bottom bar's edge: glass_rim_bright
                rimFaint = 0x40FFFFFF             // and glass_rim_soft
                hairline = 0
            } else {
                fillColor = if (strong) 0xFFFFFFFF.toInt() else 0xE6F2F2F2.toInt()
                highlight = 0x99FFFFFF.toInt()
                shade = 0x0F000000
                rimBright = 0x4D000000            // the bottom bar's edge on white: glass_rim_bright
                rimFaint = 0x24000000             // and glass_rim_soft
                hairline = 0
            }
        } else if (night) {
            fillColor = if (strong) 0x30FFFFFF else 0x0AFFFFFF
            highlight = if (strong) 0x2EFFFFFF else 0x1FFFFFFF
            shade = 0x24000000
            rimBright = 0xA6CFE3FF.toInt()   // the bottom bar's edge: glass_rim_bright
            rimFaint = 0x40FFFFFF             // and glass_rim_soft
            hairline = 0
        } else {
            fillColor = if (strong) 0xB3FFFFFF.toInt() else 0x66FFFFFF
            highlight = 0x99FFFFFF.toInt()
            shade = 0x1A7A8CA0
            rimBright = 0x4D000000            // the bottom bar's edge on white: glass_rim_bright
            rimFaint = 0x24000000             // and glass_rim_soft
            hairline = 0
        }
        glowColor = if (style == STYLE_GLASS) fade(if (night) 0x22FFFFFF else 0x66FFFFFF, k) else 0
        glow.style = Paint.Style.STROKE
        glow.strokeWidth = 3.2f * density
        fill.color = fade(fillColor, k)
        rim.style = Paint.Style.STROKE
        rim.strokeWidth = stroke
        hair.style = Paint.Style.STROKE
        hair.strokeWidth = density
        hair.color = hairline
    }

    override fun onBoundsChange(b: Rect) {
        if (b.isEmpty) return
        val hi = fade(highlight, k)
        val sh = fade(shade, (1f + k) / 2f)
        top.shader = LinearGradient(
            0f, b.top.toFloat(), 0f, b.top + b.height() * 0.55f,
            hi, transparent(hi), Shader.TileMode.CLAMP,
        )
        bottom.shader = LinearGradient(
            0f, b.bottom.toFloat(), 0f, b.bottom - b.height() * 0.35f,
            sh, transparent(sh), Shader.TileMode.CLAMP,
        )
        // Light catches two opposite edges, top left and bottom right, like a thick pane of glass.
        val rimEnd = (((rimBright ushr 24) * 3 / 4) shl 24) or transparent(rimBright)
        rim.shader = LinearGradient(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            intArrayOf(rimBright, rimFaint, rimFaint, rimEnd), floatArrayOf(0f, 0.32f, 0.68f, 1f),
            Shader.TileMode.CLAMP,
        )
        // A soft inner glow just inside the rim, strongest at the top.
        glow.shader = LinearGradient(
            0f, b.top.toFloat(), 0f, b.top + b.height() * 0.35f,
            glowColor, transparent(glowColor), Shader.TileMode.CLAMP,
        )
    }

    private fun radiusFor(b: Rect): Float {
        val half = minOf(b.width(), b.height()) / 2f
        return if (shape == PILL) half else minOf(cardRadius, half)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        var saved = -1
        if (alphaValue < 255) saved = canvas.saveLayerAlpha(RectF(b), alphaValue)
        rect.set(b)
        rect.inset(stroke / 2f, stroke / 2f)
        val r = maxOf(0f, radiusFor(b) - stroke / 2f)
        canvas.drawRoundRect(rect, r, r, fill)
        canvas.drawRoundRect(rect, r, r, top)
        canvas.drawRoundRect(rect, r, r, bottom)
        if (glowColor != 0) {
            rectGlow.set(rect)
            rectGlow.inset(2.2f * density, 2.2f * density)
            val rg = maxOf(0f, r - 2.2f * density)
            canvas.drawRoundRect(rectGlow, rg, rg, glow)
        }
        canvas.drawRoundRect(rect, r, r, rim)
        if (hairline != 0) canvas.drawRoundRect(rect, r, r, hair)
        if (saved >= 0) canvas.restoreToCount(saved)
    }

    override fun getOutline(outline: Outline) {
        val b = bounds
        outline.setRoundRect(b, radiusFor(b))
    }

    override fun setAlpha(a: Int) {
        alphaValue = a
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        // The glass colours are fixed; tinting is not supported.
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getConstantState(): ConstantState {
        val d = density
        val n = night
        val s = shape
        val a = accent
        val st = strong
        val sty = style
        val sc = scale
        val af = accentFill
        return object : ConstantState() {
            override fun newDrawable(): Drawable = GlassDrawable(d, n, s, a, st, sty, sc, af)

            override fun getChangingConfigurations(): Int = 0
        }
    }

    companion object {
        const val CARD = 0
        const val PILL = 1

        /** Glass over a cover or a picture: mostly see-through. */
        private const val STYLE_GLASS = 0
        /** Glass over a plain white or black page: needs a fill of its own to be seen. */
        private const val STYLE_PLAIN = 1
        /** The card of a dialog, over dimmed content: nearly opaque. */
        private const val STYLE_DIALOG = 2

        /**
         * @param accent solid glass for the main action
         * @param strong brighter glass, used for the selected segment of a control
         */
        @JvmStatic
        fun create(c: Context, shape: Int, accent: Boolean, strong: Boolean): GlassDrawable =
            GlassDrawable(
                c.resources.displayMetrics.density,
                Appearance.isNight(c), shape, accent, strong,
                if (Appearance.glassPlain(c)) STYLE_PLAIN else STYLE_GLASS, scaleFor(Prefs.get(c).glassClarity()),
                accentFillFor(c),
            )

        /** The card of a glass dialog or action sheet. */
        @JvmStatic
        fun dialog(c: Context): GlassDrawable =
            GlassDrawable(
                c.resources.displayMetrics.density,
                Appearance.isNight(c), CARD, false, false, STYLE_DIALOG, 1f, 0xF2E5202B.toInt(),
            )

        private fun accentFillFor(c: Context): Int {
            if (!Design.isNew(c)) return if (Appearance.isNight(c)) 0xF2F1F1F1.toInt() else 0xF20F0F0F.toInt()
            return if (Appearance.isNight(c)) 0xF23B9BFF.toInt() else 0xF20A7AFF.toInt()
        }

        /** How much of the glass fill shows: clear glass is mostly see-through, frosted glass is the full fill. */
        @JvmStatic
        fun scaleFor(clarity: Int): Float = if (clarity == 0) 0.3f else if (clarity == 1) 0.65f else 1f

        private fun fade(color: Int, f: Float): Int = (Math.round((color ushr 24) * f) shl 24) or (color and 0x00FFFFFF)

        private fun transparent(color: Int): Int = color and 0x00FFFFFF
    }
}
