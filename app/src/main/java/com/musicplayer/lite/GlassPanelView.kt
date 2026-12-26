package com.musicplayer.lite

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.ActivityManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A rounded panel that looks like dark liquid glass. What lies behind it shines through blurred and
 * a little stronger in colour, the middle is darkened so that white icons stay easy to read, and a
 * thin light line runs along the edge.
 *
 * The blur is made by the graphics chip (Android 12 and newer), in a small copy of the picture, so it
 * costs little. Older or very small devices get the same panel without the blur, less see-through.
 */
class GlassPanelView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val panel = RectF()
    private val density = resources.displayMetrics.density
    private var baseColor = context.getColor(R.color.glass_base)
    private val backdrop: Backdrop?
    private var behind: View? = null

    private val behindGlass = BehindGlass()
    /** The same for the part below a wide glass that its light comes from, and whether that light is old now. */
    private val belowGlass = BehindGlass()
    private val lit = Rect()
    private var lightIsOld = false
    private val place = IntArray(2)
    /** The part of the page (place in the window) that the glass shows now, and the one it has a painting of. */
    private val seen = Rect()
    private val painted = Rect()
    private val watched = Rect()
    private var paintingIsOld = true
    private var drawnAtMs = 0L
    private var planned = false
    private var pageMovedAtMs = 0L
    private var lastLookAskedMs = 0L
    private var lastLookPlanned = false

    /** The page has changed: if that can be seen through the glass, the glass is drawn again too. */
    private val onPreDraw = ViewTreeObserver.OnPreDrawListener {
        if (backdrop != null && behind?.isDirty == true && isShown) followPage()
        true
    }

    /** Draws the glass in one of the next pictures. */
    private val drawLater = Runnable {
        planned = false
        drawAgain()
    }

    /** Draws once more when the page has come to rest, waiting a little longer while it still moves. */
    private val lastLook = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            if (now - pageMovedAtMs < REST_MS && now - lastLookAskedMs < LAST_LOOK_MS) {
                postDelayed(this, REST_MS)
            } else {
                lastLookPlanned = false
                drawAgain()
            }
        }
    }

    init {
        rim.style = Paint.Style.STROKE
        rim.strokeWidth = RIM_DP * density
        backdrop = if (canBlur(context)) createBackdrop() else null
        outlineProvider = object : ViewOutlineProvider() {
            /** The panel is a rounded rectangle. */
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerRadius())
            }
        }
        clipToOutline = true
    }

    /** True when the graphics chip can blur (Android 12) and the device is not a very small one. */
    private fun canBlur(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager?
        return manager == null || !manager.isLowRamDevice
    }

    /** Only called where [canBlur] says the blur exists, which the code check cannot see by itself. */
    @SuppressLint("NewApi")
    private fun createBackdrop() = Backdrop(density)

    /** The view whose content shines through. It has to be drawn before the glass, and must not contain it. */
    fun setBehind(view: View?) {
        behind = view
        paintingIsOld = true
        invalidate()
    }

    /** The colour of the page, where nothing else lies behind the glass. */
    fun setBaseColor(color: Int) {
        baseColor = color or -0x1000000
        invalidate()
    }

    /** Finds the part of the page that is seen in a panel of this width. */
    private fun findSeen(width: Int) {
        getLocationInWindow(place)
        val around = (AROUND_DP * density).roundToInt()
        seen.set(place[0] - around, place[1] - around, place[0] + width + around, place[1] + height + around)
    }

    /** True when the panel lies flat, like a bar at the bottom. */
    private fun isWide() = width > height

    /** All of the page that the glass needs: what is seen in it and, for a wide one, where its light comes from. */
    private fun setNeeded(part: Rect) {
        part.set(seen)
        if (isWide()) part.bottom = place[1] + height + (LIGHT_TO_DP * density).roundToInt()
    }

    /**
     * Draws the glass again if something behind it looks different, in every second picture at most:
     * a blurred page needs no more. A wide glass waits longer, as it is more work.
     */
    private fun followPage() {
        val page = behind ?: return
        findSeen(width)
        watched.set(seen)
        val glow = (GLOW_DP * density).roundToInt()
        watched.inset(glow, glow)
        val changed = behindGlass.hasChanged(page, watched)
        if (isWide()) {
            val bottom = place[1] + height
            lit.set(seen.left, bottom + (LIGHT_FROM_DP * density).roundToInt(), seen.right, bottom + (LIGHT_TO_DP * density).roundToInt())
            lightIsOld = belowGlass.hasChanged(page, lit) || lightIsOld
        }
        paintingIsOld = paintingIsOld || changed || lightIsOld
        pageMovedAtMs = SystemClock.uptimeMillis()

        if (isDirty) return   // it is drawn in this picture anyway

        val now = AnimationUtils.currentAnimationTimeMillis()
        if (isWide() && (changed || lightIsOld)) {
            if (!planned) {
                planned = true
                postDelayed(drawLater, WIDE_MS)
            }
        } else if (!changed) {
            if (!lastLookPlanned) {
                lastLookPlanned = true
                lastLookAskedMs = pageMovedAtMs
                postDelayed(lastLook, REST_MS)
            }
        } else if (now - drawnAtMs < TWO_PICTURES_MS) {
            if (!planned) {
                planned = true
                postOnAnimation(drawLater)
            }
        } else {
            drawAgain()
        }
    }

    /** Paints the page behind the glass anew, in the next picture. */
    private fun drawAgain() {
        paintingIsOld = true
        drawnAtMs = AnimationUtils.currentAnimationTimeMillis()
        lightIsOld = false
        invalidate()
    }

    /** Starts watching the page for changes. */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(onPreDraw)
    }

    /** Stops watching the page and drops what was still planned. */
    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(onPreDraw)
        removeCallbacks(drawLater)
        removeCallbacks(lastLook)
        planned = false
        lastLookPlanned = false
        super.onDetachedFromWindow()
    }

    /** While the panel was hidden nobody looked for changes behind it, so it is painted again. */
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) {
            paintingIsOld = true
            invalidate()
        }
    }

    /** Round ends, never more than the guide's 29 dp. */
    private fun cornerRadius(): Float = min(RADIUS_DP * density, min(width, height) / 2f)

    /**
     * The colours run over the whole panel, so they are made again for a new size. The clearer edges
     * and the bright line are on the two long sides: above and below in a bar.
     */
    @SuppressLint("DrawAllocation")
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val edge = context.getColor(if (backdrop != null) R.color.glass_edge else R.color.glass_plain)
        val middle = context.getColor(if (backdrop != null) R.color.glass_middle else R.color.glass_plain)
        val wide = w > h
        // The finished glass is kept as one picture and only put together again when it changes.
        setLayerType(if (backdrop != null) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE, null)
        val band = min(if (wide) 0.35f else 0.5f, 16 * density / (if (wide) h else w))
        tint.shader = LinearGradient(
            0f, 0f, if (wide) 0f else w.toFloat(), if (wide) h.toFloat() else 0f,
            intArrayOf(edge, middle, middle, edge), floatArrayOf(0f, band, 1 - band, 1f), Shader.TileMode.CLAMP,
        )

        // A soft shine at the top and, weaker, at the bottom.
        val light = context.getColor(R.color.glass_sheen)
        val none = light and 0x00FFFFFF
        val reach = min(0.5f, 90 * density / h)
        sheen.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(light, none, none, half(light)), floatArrayOf(0f, reach, 1 - reach, 1f), Shader.TileMode.CLAMP,
        )

        val bright = context.getColor(R.color.glass_rim_bright)
        val soft = context.getColor(R.color.glass_rim_soft)
        val end = min(if (wide) 0.35f else 0.5f, 40 * density / h)   // the light line fades at both ends
        rim.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            if (wide) intArrayOf(bright, soft, soft, bright) else intArrayOf(soft, bright, bright, soft),
            floatArrayOf(0f, end, 1 - end, 1f), Shader.TileMode.CLAMP,
        )
    }

    /** The same colour, half as strong. */
    private fun half(color: Int): Int = (color and 0x00FFFFFF) or (((color ushr 24) / 2) shl 24)

    /** From back to front: the blurred page, the dark tint, the shine and the light line. */
    @SuppressLint("NewApi")
    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        val glass = backdrop
        val page = behind
        if (glass != null && page != null && canvas.isHardwareAccelerated) {
            findSeen(w)
            if (paintingIsOld || !painted.contains(seen)) {
                setNeeded(painted)
                glass.paintPage(page, behindGlass, painted)
                paintingIsOld = false
            }
            panel.set(0f, 0f, w.toFloat(), h.toFloat())
            glass.draw(canvas, panel, seen, painted, baseColor, cornerRadius(), isWide())
        }

        val radius = cornerRadius()
        panel.set(0f, 0f, w.toFloat(), h.toFloat())
        canvas.drawRoundRect(panel, radius, radius, tint)
        canvas.drawRoundRect(panel, radius, radius, sheen)

        val inset = rim.strokeWidth / 2
        panel.inset(inset, inset)
        canvas.drawRoundRect(panel, radius - inset, radius - inset, rim)
    }

    /** The blurred picture of what is behind the glass, kept at a sixth of its size. */
    @TargetApi(31)
    private class Backdrop(private val density: Float) {
        /** The light of what lies below a wide glass. */
        private val light = RenderNode("glass_light")
        /** The part of the page behind the glass, at its own size. */
        private val page = RenderNode("glass_page")
        private val small = RenderNode("glass")
        /** The same picture with the blur done: it is shown four times, and the blur is worked out once. */
        private val finished = RenderNode("glass_done")
        private val step = Path()
        private var blurDp = 0f

        init {
            setBlur(BLUR_DP)
            finished.setUseCompositingLayer(true, null)
            light.alpha = LIGHT_STRENGTH
            light.setHasOverlappingRendering(false)
        }

        /** How soft the page is seen; its colours get stronger and a little darker too. */
        private fun setBlur(dp: Float) {
            if (blurDp == dp) return
            blurDp = dp
            val colours = ColorMatrix()
            colours.setSaturation(STRONGER_COLOURS)
            val dim = ColorMatrix()
            dim.setScale(LIGHT, LIGHT, LIGHT, 1f)
            colours.postConcat(dim)
            val radius = dp * density / SMALLER
            small.setRenderEffect(
                RenderEffect.createColorFilterEffect(
                    ColorMatrixColorFilter(colours),
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP),
                ),
            )
        }

        /** Paints this part of the page anew. */
        fun paintPage(behind: View, painter: BehindGlass, part: Rect) {
            page.setPosition(0, 0, part.width(), part.height())
            val canvas = page.beginRecording(part.width(), part.height())
            try {
                painter.paint(canvas, behind, part)
            } finally {
                page.endRecording()
            }
        }

        /** Draws what is seen of the painted part, small and blurred, stretched to the panel's size. */
        fun draw(canvas: Canvas, glass: RectF, seen: Rect, painted: Rect, baseColor: Int, radius: Float, isLit: Boolean) {
            val around = (AROUND_DP * density).roundToInt()
            val smallW = ceil(seen.width() / SMALLER).toInt()
            val smallH = ceil(seen.height() / SMALLER).toInt()

            if (isLit) {
                setBlur(LIT_BLUR_DP)
                catchLight(seen, painted)
            }

            small.setPosition(0, 0, smallW, smallH)
            val first = small.beginRecording(smallW, smallH)
            try {
                first.drawColor(baseColor)   // the page itself has no background of its own
                first.save()
                if (isLit) {
                    first.scale(1f, smallH.toFloat() / light.height)
                    first.drawRenderNode(light)
                    first.restore()
                    first.save()
                }
                first.scale(1 / SMALLER, 1 / SMALLER)
                first.translate((painted.left - seen.left).toFloat(), (painted.top - seen.top).toFloat())
                first.drawRenderNode(page)
                first.restore()
            } finally {
                small.endRecording()
            }

            finished.setPosition(0, 0, smallW, smallH)
            val done = finished.beginRecording(smallW, smallH)
            try {
                done.drawRenderNode(small)
            } finally {
                finished.endRecording()
            }

            for (i in STEP_INSIDE_DP.indices) {
                drawStep(canvas, glass, STEP_INSIDE_DP[i] * density, STEP_BEND_DP[i] * density, around.toFloat(), radius)
            }
        }

        /** The top of what lies below the glass, faint and upside down, as in a mirror. */
        private fun catchLight(seen: Rect, painted: Rect) {
            val around = (AROUND_DP * density).roundToInt()
            val from = seen.bottom - around + LIGHT_FROM_DP * density
            val tall = (LIGHT_TO_DP - LIGHT_FROM_DP) * density
            val w = ceil(seen.width() / SMALLER).toInt()
            val h = ceil(tall / SMALLER).toInt()

            light.setPosition(0, 0, w, h)
            val canvas = light.beginRecording(w, h)
            try {
                canvas.translate(0f, h.toFloat())
                canvas.scale(1 / SMALLER, -1 / SMALLER)
                canvas.translate((painted.left - seen.left).toFloat(), painted.top - from)
                canvas.drawRenderNode(page)
            } finally {
                light.endRecording()
            }
        }

        /** One step of the bent edge (the last is the flat middle): the page, pressed towards the centre. */
        private fun drawStep(canvas: Canvas, glass: RectF, inside: Float, bend: Float, around: Float, radius: Float) {
            val halfW = glass.width() / 2
            val halfH = glass.height() / 2
            if (inside >= halfW || inside >= halfH) return

            val saved = canvas.save()
            if (inside > 0) {
                val corner = max(0f, radius - inside)
                step.rewind()
                step.addRoundRect(
                    glass.left + inside, glass.top + inside, glass.right - inside, glass.bottom - inside,
                    corner, corner, Path.Direction.CW,
                )
                canvas.clipPath(step)
            }
            canvas.scale(halfW / (halfW + bend), halfH / (halfH + bend), glass.centerX(), glass.centerY())
            canvas.translate(-around, -around)
            canvas.scale(SMALLER, SMALLER)
            canvas.drawRenderNode(finished)
            canvas.restoreToCount(saved)
        }
    }

    private companion object {
        const val RADIUS_DP = 29f
        const val RIM_DP = 1f
        /** So much of the page around the panel is painted too: the bent edge of the glass shows it. */
        const val AROUND_DP = 20f
        /** The outermost part of that is only a faint glow on the edge. */
        const val GLOW_DP = 3f
        /** A flat, wide glass catches the light of what lies this far below it. */
        const val LIGHT_FROM_DP = 40f
        const val LIGHT_TO_DP = 90f
        const val TWO_PICTURES_MS = 25L
        /** A wide glass follows the page in about every seventh picture: it is soft, so that is hardly seen. */
        const val WIDE_MS = 110L
        const val REST_MS = 120L
        const val LAST_LOOK_MS = 700L

        const val SMALLER = 6f
        const val BLUR_DP = 6.5f
        const val LIT_BLUR_DP = 13f
        const val STRONGER_COLOURS = 1.7f
        const val LIGHT = 0.85f
        const val LIGHT_STRENGTH = 0.45f
        /** The edge bends the light in steps: from this far inside, the page is seen from so far outside. */
        val STEP_INSIDE_DP = floatArrayOf(0f, 2.5f, 5f, 8f)
        val STEP_BEND_DP = floatArrayOf(17f, 10f, 4.5f, 0f)
    }
}
