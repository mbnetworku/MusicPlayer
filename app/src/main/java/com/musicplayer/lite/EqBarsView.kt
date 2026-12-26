package com.musicplayer.lite

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.provider.Settings
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/**
 * Bars that jump up and down while music plays and settle low when it is paused, like the
 * equalizer of a music app.
 *
 * All bar views share one clock (about 30 frames a second). The clock only runs while at least
 * one view is on screen and moving, so a paused, hidden or stopped player costs nothing. With the
 * system's animations switched off the bars stand still instead of moving.
 */
class EqBarsView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    // ---- the view ---------------------------------------------------------------------------------

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val bars: Int
    private val gap: Float
    /** How high the bars stand when paused, compared with the usual. */
    private val restScale: Float
    /** How round a bar's ends are, as a fraction of its width. */
    private val roundness: Float
    /** The shape the bars' own motion takes (null: no particular shape). */
    private val ownShape: FloatArray?

    private var playing = false
    /** 0 = resting, 1 = moving. Eases between them while the clock runs. */
    private var moving = 0f
    private var clock = 0L
    private var motion = true
    /** Draw this moment of the wave and ignore the clock (for pictures and tests). */
    private var frozen = false
    private var frozenAt = 0L
    private var envelope: FloatArray? = null

    /** -1 reads the setting; the tests and pictures set it. */
    private var style = -1
    private var frames = FloatArray(0)
    /** Where the floating caps are, for the designs that have them. */
    private var caps = FloatArray(0)
    private val wavePath = Path()
    /** The same colour as [paint], but fainter: the soft parts of a design. */
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG)
    /** The thin line of the Line design. */
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG)
    /** The light of the Glow design, bright at the floor and fading upwards; made again when the size changes. */
    private val beam = Paint(Paint.ANTI_ALIAS_FLAG)
    private var beamFor = 0L

    /** A view that is only decoration (the cover bars, the mini player, a row) goes away for None. */
    private val hideWhenNone: Boolean
    /** What the screen asked for, so the bars can come back when None is left again. */
    private var wanted = VISIBLE

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.EqBarsView)
        bars = maxOf(1, a.getInt(R.styleable.EqBarsView_bars, 4))
        paint.color = a.getColor(R.styleable.EqBarsView_barColor, context.getColor(R.color.accent))
        gap = maxOf(0f, a.getFloat(R.styleable.EqBarsView_barGap, GAP))
        restScale = maxOf(0f, a.getFloat(R.styleable.EqBarsView_barRest, 1f))
        roundness = maxOf(0f, minOf(0.5f, a.getFloat(R.styleable.EqBarsView_barRadius, 0.5f)))
        ownShape = if (a.getBoolean(R.styleable.EqBarsView_spectrum, false)) spectrumEnvelope(bars) else null
        hideWhenNone = a.getBoolean(R.styleable.EqBarsView_hideWhenNone, false)
        a.recycle()
        paint.style = Paint.Style.FILL
        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeJoin = Paint.Join.ROUND
        wanted = visibility
    }

    /** Gives this view a design of its own, whatever the setting says (the previews in the chooser). */
    fun setStyle(s: Int) {
        style = s
        if (hideWhenNone && isNone()) super.setVisibility(GONE)
        update()
        invalidate()
    }

    /** True when the equalizer design is None: no moving bars anywhere. */
    private fun isNone(): Boolean = (if (style >= 0) style else Prefs.get(context).barStyle()) == STYLE_NONE

    override fun setVisibility(visibility: Int) {
        wanted = visibility
        super.setVisibility(if (hideWhenNone && isNone()) GONE else visibility)
    }

    /** The design was changed in the chooser: show it at once, playing or paused. */
    private fun takeNewStyle() {
        super.setVisibility(if (hideWhenNone && isNone()) GONE else wanted)
        update()
        invalidate()
    }

    /**
     * A plain View takes all the room it is offered when it is asked to wrap its content. The bars
     * ask for just what a few bars need, so that a wrap_content parent (the cover on the Now Playing
     * screen) is sized by its other children and not stretched by these.
     */
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val density = resources.displayMetrics.density
        val wantedWidth = Math.round(density * 3f * (bars + gap * (bars - 1))) + paddingLeft + paddingRight
        val wantedHeight = Math.round(density * 24f) + paddingTop + paddingBottom
        setMeasuredDimension(
            resolveSize(maxOf(wantedWidth, suggestedMinimumWidth), widthSpec),
            resolveSize(maxOf(wantedHeight, suggestedMinimumHeight), heightSpec),
        )
    }

    /** True while the music plays: the bars move. False: they settle. */
    fun setPlaying(on: Boolean) {
        if (playing == on) return
        playing = on
        update()
    }

    fun isPlaying(): Boolean = playing

    /** True while the shared clock is moving this view. */
    fun isRunning(): Boolean = RUNNING.contains(this)

    /**
     * Stretches `levels` (each 0 to 1) across the bars as the most the bars may reach, so the
     * bars can follow an equalizer curve. Null: every bar may reach the top.
     */
    fun setEnvelope(levels: FloatArray?) {
        envelope = levels?.clone()
        invalidate()
    }

    /** The envelope last set (a copy), or null. */
    fun envelope(): FloatArray? = envelope?.clone()

    /** Draws the wave as it is at `timeMs` and stops following the clock. */
    fun setFrameTime(timeMs: Long) {
        frozen = true
        frozenAt = timeMs
        update()
    }

    fun setBarColor(color: Int) {
        paint.color = color
        invalidate()
    }

    /**
     * Attached and not hidden by itself or by any parent. A screen that goes to the background hides
     * its whole window content, so this is also false for the bars of a stopped screen.
     */
    private fun onScreen(): Boolean = isAttachedToWindow && isShown

    private fun update() {
        if (isNone()) {   // the Equalizer button stays as a still picture; nothing moves
            moving = 0f
            leaveClock()
            invalidate()
            return
        }
        if (!onScreen() || frozen || pinned >= 0) {
            moving = if (playing) 1f else 0f   // nobody is looking: no easing, no clock
            leaveClock()
            invalidate()
            return
        }
        if (!motion) {
            moving = if (playing) 1f else 0f   // animations are off: a still picture
            leaveClock()
            invalidate()
            return
        }
        if (playing || moving > 0f) joinClock() else leaveClock()
        invalidate()
    }

    private fun joinClock() {
        if (!RUNNING.contains(this)) RUNNING.add(this)
        schedule()
    }

    private fun leaveClock() {
        RUNNING.remove(this)
    }

    private fun step(nowMs: Long, dt: Long) {
        clock = nowMs
        val target = if (playing) 1f else 0f
        if (moving != target) {
            val delta = dt / EASE_MS
            moving = if (target > moving) minOf(target, moving + delta) else maxOf(target, moving - delta)
        }
        invalidate()
        if (!playing && moving == 0f) leaveClock()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        SHOWN.add(this)
        if (hideWhenNone && isNone()) super.setVisibility(GONE)
        motion = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
        update()
    }

    override fun onDetachedFromWindow() {
        SHOWN.remove(this)
        leaveClock()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        update()
    }

    override fun onDraw(canvas: Canvas) {
        val chosen = if (style >= 0) style else Prefs.get(context).barStyle()
        val look = if (chosen == STYLE_NONE) STYLE_BARS else chosen   // None: the button's still bars
        val n = countFor(look, bars)
        val w = (width - paddingLeft - paddingRight).toFloat()
        val h = (height - paddingTop - paddingBottom).toFloat()
        if (w <= 0 || h <= 0) return
        val barWidth = w / (n + gap * (n - 1))
        val step = barWidth * (1f + gap)
        val t = if (frozen) frozenAt else if (pinned >= 0) pinned else if (motion) clock else STILL_MS
        val bottom = paddingTop + h
        val shape = envelope ?: ownShape
        if (frames.size != n) frames = FloatArray(n)
        val fr = frames
        for (i in 0 until n) {
            val base = height(i, t, moving, restScale)
            fr[i] = maxOf(0f, minOf(1f, base * envelopeAt(shape, i, n)))
        }
        when (look) {
            STYLE_WAVE -> drawWave(canvas, fr, w, h, bottom)
            STYLE_LINE -> drawLine(canvas, fr, w, h, bottom)
            STYLE_FLOATING, STYLE_BUBBLES -> {
                if (caps.size != n) caps = FloatArray(n)
                for (i in 0 until n) {
                    caps[i] = maxOf(0f, minOf(1f, capHeight(i, t, moving, restScale) * envelopeAt(shape, i, n)))
                }
                if (look == STYLE_FLOATING) drawFloating(canvas, fr, barWidth, step, h, bottom)
                else drawBubbles(canvas, fr, barWidth, step, h, bottom)
            }
            STYLE_GLOW -> drawGlow(canvas, fr, barWidth, step, h, bottom)
            STYLE_REFLECT -> drawReflect(canvas, fr, barWidth, step, h)
            else -> drawPlain(canvas, look, fr, barWidth, step, h, bottom)
        }
    }

    /** The first designs: plain bars, stacked dots, and bars that grow from the middle. */
    private fun drawPlain(canvas: Canvas, look: Int, fr: FloatArray, barWidth: Float, step: Float, h: Float, bottom: Float) {
        val shortest = minOf(h, barWidth)   // a bar is never thinner than a dot is wide
        val radius = barWidth * roundness
        for (i in fr.indices) {
            val x = paddingLeft + i * step
            if (look == STYLE_DOTS) {
                val dot = maxOf(1f, minOf(barWidth, h / 12f))
                val cells = maxOf(1, (h / (dot * 1.5f)).toInt())
                val lit = maxOf(1, Math.round(fr[i] * cells))
                for (k in 0 until lit) {
                    val y = bottom - k * dot * 1.5f
                    rect.set(x, y - dot, x + barWidth, y)
                    canvas.drawRoundRect(rect, dot / 2f, dot / 2f, paint)
                }
            } else if (look == STYLE_MIRROR) {
                val half = maxOf(shortest / 2f, h * fr[i] / 2f)
                val mid = paddingTop + h / 2f
                rect.set(x, mid - half, x + barWidth, mid + half)
                canvas.drawRoundRect(rect, radius, radius, paint)
            } else {
                val barHeight = maxOf(shortest, h * fr[i])
                rect.set(x, bottom - barHeight, x + barWidth, bottom)
                canvas.drawRoundRect(rect, radius, radius, paint)
            }
        }
    }

    /** Makes [soft] the bars' colour at a part of its strength (0 to 1). */
    private fun soften(part: Float): Paint {
        val c = paint.color
        soft.color = Color.argb(Math.round(Color.alpha(c) * part), Color.red(c), Color.green(c), Color.blue(c))
        return soft
    }

    /** Bars with a small cap that floats above each of them: a jump throws it up, then it sinks slowly. */
    private fun drawFloating(canvas: Canvas, fr: FloatArray, barWidth: Float, step: Float, h: Float, bottom: Float) {
        val cap = maxOf(1f, minOf(barWidth * 0.62f, h / 9f))
        val room = h - cap * 2f   // the cap and the air under it always fit
        val radius = barWidth * roundness
        val body = soften(0.72f)
        for (i in fr.indices) {
            val x = paddingLeft + i * step
            val tall = maxOf(cap, room * fr[i])
            rect.set(x, bottom - tall, x + barWidth, bottom)
            canvas.drawRoundRect(rect, radius, radius, body)
            val y = bottom - maxOf(tall, room * caps[i]) - cap
            rect.set(x, y - cap, x + barWidth, y)
            canvas.drawRoundRect(rect, cap / 2f, cap / 2f, paint)
        }
    }

    /** Round bubbles that ride on the music, each with a fainter one that floats above it. */
    private fun drawBubbles(canvas: Canvas, fr: FloatArray, barWidth: Float, step: Float, h: Float, bottom: Float) {
        val r = minOf(minOf(barWidth * 0.66f, step / 2f), h / 5f)
        val small = r * 0.7f
        val room = h - r * 2f - small * 2f   // both bubbles always fit
        val faint = soften(0.5f)
        for (i in fr.indices) {
            val x = paddingLeft + i * step + barWidth / 2f
            canvas.drawCircle(x, bottom - r - room * fr[i], r, paint)
            canvas.drawCircle(x, bottom - r * 2f - small - room * caps[i], small, faint)
        }
    }

    /** Beams of light: bright at the floor, fading upwards, with a soft shine around each. */
    private fun drawGlow(canvas: Canvas, fr: FloatArray, barWidth: Float, step: Float, h: Float, bottom: Float) {
        val c = paint.color
        val now = (height.toLong() shl 32) xor (c.toLong() and 0xFFFFFFFFL)
        if (beamFor != now) {
            beamFor = now
            beam.shader = LinearGradient(
                0f, bottom - h, 0f, bottom, Color.argb(Color.alpha(c) / 5, Color.red(c), Color.green(c), Color.blue(c)),
                c, Shader.TileMode.CLAMP,
            )
        }
        val shine = barWidth * minOf(0.45f, gap * 0.6f)
        val around = barWidth / 2f + shine
        for (i in fr.indices) {
            val x = paddingLeft + i * step
            val top = bottom - maxOf(minOf(h, barWidth), h * fr[i])
            beam.alpha = 70
            rect.set(x - shine, maxOf(bottom - h, top - shine), x + barWidth + shine, bottom)
            canvas.drawRoundRect(rect, around, around, beam)
            beam.alpha = 255
            rect.set(x, top, x + barWidth, bottom)
            canvas.drawRoundRect(rect, barWidth / 2f, barWidth / 2f, beam)
        }
    }

    /** Bars that stand on water: a short, faint picture of each hangs under the waterline. */
    private fun drawReflect(canvas: Canvas, fr: FloatArray, barWidth: Float, step: Float, h: Float) {
        val water = paddingTop + h * 0.68f
        val above = h * 0.68f
        val below = h * 0.32f
        val air = minOf(barWidth * 0.35f, h / 30f)
        val radius = barWidth * roundness
        val shortest = minOf(below - air, barWidth)
        val faint = soften(0.32f)
        for (i in fr.indices) {
            val x = paddingLeft + i * step
            rect.set(x, water - maxOf(shortest, above * fr[i]), x + barWidth, water)
            canvas.drawRoundRect(rect, radius, radius, paint)
            rect.set(x, water + air, x + barWidth, water + air + maxOf(shortest * 0.6f, (below - air) * fr[i]))
            canvas.drawRoundRect(rect, radius, radius, faint)
        }
    }

    /** A thin smooth line that dances with the music, over a faint veil. */
    private fun drawLine(canvas: Canvas, fr: FloatArray, w: Float, h: Float, bottom: Float) {
        val thick = maxOf(2f, minOf(resources.displayMetrics.density * 2.4f, h / 9f))
        val room = h - thick   // the line is never cut off at the top or the bottom
        val floor = bottom - thick / 2f
        trace(fr, w, room, floor)
        wavePath.lineTo(paddingLeft + w, bottom)
        wavePath.lineTo(paddingLeft.toFloat(), bottom)
        wavePath.close()
        canvas.drawPath(wavePath, soften(0.2f))
        trace(fr, w, room, floor)
        stroke.color = paint.color
        stroke.strokeWidth = thick
        canvas.drawPath(wavePath, stroke)
    }

    /** Puts one smooth line through the levels into [wavePath], open at both ends. */
    private fun trace(fr: FloatArray, w: Float, h: Float, floor: Float) {
        val left = paddingLeft.toFloat()
        val dx = if (fr.size > 1) w / (fr.size - 1) else w
        wavePath.reset()
        wavePath.moveTo(left, floor - h * fr[0])
        for (i in 1 until fr.size) {
            val x0 = left + (i - 1) * dx
            val x1 = left + i * dx
            wavePath.cubicTo((x0 + x1) / 2f, floor - h * fr[i - 1], (x0 + x1) / 2f, floor - h * fr[i], x1, floor - h * fr[i])
        }
    }

    /** A filled smooth line through the levels. */
    private fun drawWave(canvas: Canvas, fr: FloatArray, w: Float, h: Float, bottom: Float) {
        val n = fr.size
        val left = paddingLeft.toFloat()
        val dx = if (n > 1) w / (n - 1) else w
        wavePath.reset()
        wavePath.moveTo(left, bottom)
        wavePath.lineTo(left, bottom - maxOf(1f, h * fr[0]))
        for (i in 1 until n) {
            val x0 = left + (i - 1) * dx
            val x1 = left + i * dx
            val y0 = bottom - maxOf(1f, h * fr[i - 1])
            val y1 = bottom - maxOf(1f, h * fr[i])
            wavePath.cubicTo((x0 + x1) / 2f, y0, (x0 + x1) / 2f, y1, x1, y1)
        }
        wavePath.lineTo(left + (n - 1) * dx, bottom)
        wavePath.close()
        canvas.drawPath(wavePath, paint)
    }

    companion object {
        /** The lowest a bar falls while playing, as a fraction of the view's height. */
        private const val PLAYING_MIN = 0.18f
        /** How high the bars stand when paused (repeated over the bars). */
        private val REST = floatArrayOf(0.30f, 0.52f, 0.38f, 0.24f)
        /** The clock reading drawn when animations are off: a lively-looking moment of the wave. */
        const val STILL_MS = 640L
        /** Time to go from moving to resting, and back. */
        private const val EASE_MS = 280f
        /** Gap between bars, as a fraction of a bar's width. */
        private const val GAP = 0.55f
        /** The delay between frames: a little under 1000 / 30, because frames are aligned to the screen. */
        private const val FRAME_DELAY_MS = 24L

        const val STYLE_BARS = 0
        const val STYLE_DOTS = 1
        const val STYLE_MIRROR = 2
        const val STYLE_WAVE = 3
        const val STYLE_NONE = 4
        const val STYLE_FLOATING = 5
        const val STYLE_BUBBLES = 6
        const val STYLE_GLOW = 7
        const val STYLE_REFLECT = 8
        const val STYLE_LINE = 9

        /**
         * Every design, in the order the chooser shows them. The numbers are what is saved, so a
         * new design gets the next free number and only its place in this list is free.
         */
        @JvmField
        val STYLES = intArrayOf(
            STYLE_BARS, STYLE_FLOATING, STYLE_BUBBLES, STYLE_DOTS, STYLE_GLOW,
            STYLE_MIRROR, STYLE_REFLECT, STYLE_WAVE, STYLE_LINE, STYLE_NONE,
        )

        /** A floating cap looks this far back for the last jump, in steps of [CAP_STEP_MS]. */
        private const val CAP_STEPS = 16
        private const val CAP_STEP_MS = 45L
        /** How fast a cap falls: this part of the view's height in the first second, and faster and faster. */
        private const val CAP_FALL = 1.1f

        /** The lowest an equalizer's deepest cut lets the bars reach, as a fraction of the view. */
        const val ENVELOPE_MIN = 0.35f

        // ---- the shared clock ------------------------------------------------------------------------

        private val RUNNING = ArrayList<EqBarsView>()
        /** Every bar view that is part of a screen right now, moving or not. */
        private val SHOWN = ArrayList<EqBarsView>()
        private var scheduled = false
        private var lastFrame = 0L
        /** When not negative: every bar view stands still, drawn at this moment of the wave (for pictures and tests). */
        private var pinned = -1L
        private val FRAME = Choreographer.FrameCallback { nanos ->
            scheduled = false
            tickAll(nanos / 1_000_000L)
        }

        /** Moves every running view to the clock reading `nowMs`; asks for another frame if any still run. */
        @JvmStatic
        fun tickAll(nowMs: Long) {
            val dt = if (lastFrame == 0L) 0L else nowMs - lastFrame
            lastFrame = nowMs
            // Backwards, because a view that has settled removes itself while it is stepped.
            for (i in RUNNING.size - 1 downTo 0) {
                if (i < RUNNING.size) RUNNING[i].step(nowMs, dt)
            }
            if (RUNNING.isEmpty()) lastFrame = 0 else schedule()
        }

        private fun schedule() {
            if (scheduled) return
            scheduled = true
            Choreographer.getInstance().postFrameCallbackDelayed(FRAME, FRAME_DELAY_MS)
        }

        /** Another design was chosen: every bar view on the screen takes it at once. */
        @JvmStatic
        fun styleChanged() {
            for (v in SHOWN.toTypedArray()) v.takeNewStyle()
        }

        /** How many bar views the clock is moving right now. */
        @JvmStatic
        fun runningCount(): Int = RUNNING.size

        /**
         * Makes every bar view stand still and draw the wave as it is at `timeMs` (playing views
         * at full height, paused ones resting). A negative value goes back to the normal clock; views
         * that were standing still pick that up the next time they change (play, pause, hide, show).
         * Used to draw pictures of the bars, and by tests; the app itself never calls it.
         */
        @JvmStatic
        fun pinTime(timeMs: Long) {
            pinned = timeMs
            for (i in RUNNING.size - 1 downTo 0) RUNNING[i].update()
        }

        /** Forgets every running view and the pending frame (the tests start each case from nothing). */
        @JvmStatic
        fun resetClock() {
            RUNNING.clear()
            scheduled = false
            lastFrame = 0
            pinned = -1
        }

        /**
         * How many bars a design really draws where `bars` are asked for. On the big picture, caps,
         * bubbles and light need wider bars to be seen from a car seat, and a calm line needs fewer
         * points; the small bars of a row or a button stay as they are.
         */
        @JvmStatic
        fun countFor(look: Int, bars: Int): Int = when {
            bars <= 16 -> bars
            look == STYLE_LINE -> bars / 3
            look == STYLE_FLOATING || look == STYLE_BUBBLES || look == STYLE_GLOW -> bars / 2
            else -> bars
        }

        // ---- the motion itself (pure, so it can be tested) --------------------------------------------

        /** How far up bar `bar` is at `timeMs` while playing: 0 to 1. */
        @JvmStatic
        fun wave(bar: Int, timeMs: Long): Float {
            val t = timeMs / 1000.0
            val a = sin(t * (6.0 + 1.3 * (bar % 5)) + bar * 1.7)
            val b = sin(t * (11.0 + 1.9 * (bar % 3)) + bar * 0.9 + 1.3)
            val v = 0.5 + 0.30 * a + 0.20 * b
            return maxOf(0.0, minOf(1.0, v)).toFloat()
        }

        /**
         * The height of a bar as a fraction of the view. `moving` runs from 0 (resting) to 1
         * (playing); in between, the bar is on its way from one to the other.
         */
        @JvmStatic
        fun height(bar: Int, timeMs: Long, moving: Float): Float = height(bar, timeMs, moving, 1f)

        /** Like [height], with the resting height scaled by `restScale`. */
        @JvmStatic
        fun height(bar: Int, timeMs: Long, moving: Float, restScale: Float): Float {
            val rest = REST[bar % REST.size] * restScale
            val playing = PLAYING_MIN + (1f - PLAYING_MIN) * wave(bar, timeMs)
            return rest + (playing - rest) * moving
        }

        /**
         * Where the cap of a bar floats: it is thrown up by the bar's last jump and falls from there,
         * slowly at first. It is worked out from the wave alone, so nothing has to be remembered
         * between two pictures. Never lower than the bar itself.
         */
        @JvmStatic
        fun capHeight(bar: Int, timeMs: Long, moving: Float, restScale: Float): Float {
            var highest = 0f
            for (k in 0 until CAP_STEPS) {
                val ago = k * CAP_STEP_MS
                val fallen = CAP_FALL * (ago / 1000f) * (ago / 1000f) * moving
                highest = maxOf(highest, height(bar, timeMs - ago, moving, restScale) - fallen)
            }
            return highest
        }

        /**
         * An envelope for equalizer band levels (in millibels, between `min` and `max`):
         * the deepest cut keeps the bars low, the highest boost lets them reach the top, and a flat
         * equalizer (0 dB) sits in between.
         */
        @JvmStatic
        fun envelopeFromLevels(levels: IntArray, min: Int, max: Int): FloatArray {
            val span = maxOf(1, max - min).toFloat()
            val out = FloatArray(levels.size)
            for (i in out.indices) {
                val position = maxOf(0f, minOf(1f, (levels[i] - min) / span))
                out[i] = ENVELOPE_MIN + (1f - ENVELOPE_MIN) * position
            }
            return out
        }

        /**
         * The shape of a music spectrum for `n` bars: low at the far left, tallest a little way in
         * (the bass), then falling away to the right (the treble). Used while the bars move on their own.
         */
        @JvmStatic
        fun spectrumEnvelope(n: Int): FloatArray {
            val peakAt = 0.16f
            val out = FloatArray(maxOf(0, n))
            for (i in out.indices) {
                val x = if (out.size == 1) 0f else i / (out.size - 1).toFloat()
                out[i] = if (x <= peakAt) {
                    0.40f + 0.60f * sin(Math.PI / 2 * x / peakAt).toFloat()
                } else {
                    0.12f + 0.88f * exp(-3.4 * (x - peakAt)).toFloat()
                }
            }
            return out
        }

        /** The envelope's value at bar `i` of `n`: the envelope is stretched across the bars. */
        @JvmStatic
        fun envelopeAt(envelope: FloatArray?, i: Int, n: Int): Float {
            if (envelope == null || envelope.isEmpty()) return 1f
            if (envelope.size == 1 || n < 2) return envelope[0]
            val position = (envelope.size - 1) * (i / (n - 1).toFloat())
            val low = floor(position.toDouble()).toInt()
            val high = minOf(envelope.size - 1, low + 1)
            val f = position - low
            return envelope[low] + (envelope[high] - envelope[low]) * f
        }
    }
}
