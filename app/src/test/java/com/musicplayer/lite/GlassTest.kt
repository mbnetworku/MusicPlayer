package com.musicplayer.lite

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class GlassTest {
    private lateinit var app: Application
    private lateinit var ctx: Context
    private var density = 0f

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
        ctx = ContextThemeWrapper(app, R.style.AppTheme)
        density = ctx.resources.displayMetrics.density
    }

    private fun tagged(parent: LinearLayout, tag: String): View {
        val v = View(ctx)
        v.tag = tag
        v.setBackgroundColor(0xFF123456.toInt())
        parent.addView(v, LinearLayout.LayoutParams(100, 100))
        return v
    }

    /** Java's Math.round for a float: halves round up. */
    private fun round(f: Float): Int = Math.round(f)

    @Test
    fun taggedViewsBecomeGlass() {
        val root = LinearLayout(ctx)
        val card = tagged(root, "glass:card,margin")
        val pill = tagged(root, "glass:pill")
        val accent = tagged(root, "glass:accent-pill")
        val hide = tagged(root, "glass:hide")
        val clear = tagged(root, "glass:clear")
        Glass.decorate(root)

        assertTrue(card.background is GlassDrawable)
        assertTrue(pill.background is GlassDrawable)
        assertTrue(accent.background is GlassDrawable)
        assertEquals(View.GONE, hide.visibility)
        assertNull(clear.background)
        assertTrue("glass panels clip their children to the rounded shape", card.clipToOutline)
    }

    @Test
    fun marginsAndPaddingAreAdded() {
        val root = LinearLayout(ctx)
        val margin = tagged(root, "glass:card,margin")
        val inset = tagged(root, "glass:inset,lift")
        val padded = tagged(root, "glass:card,padded")
        Glass.decorate(root)

        val m = margin.layoutParams as LinearLayout.LayoutParams
        assertEquals(round(12 * density), m.leftMargin)
        assertEquals(round(12 * density), m.rightMargin)
        assertEquals(round(6 * density), m.topMargin)
        val i = inset.layoutParams as LinearLayout.LayoutParams
        assertEquals(round(16 * density), i.leftMargin)
        assertEquals(round(8 * density), i.bottomMargin)
        assertEquals(round(12 * density), padded.paddingLeft)
    }

    @Test
    fun tabsBecomeASegmentedGlassControl() {
        val tabs = LinearLayout(ctx)
        tabs.tag = "glass:tabs"
        repeat(4) { tabs.addView(TextView(ctx)) }
        Glass.decorate(tabs)

        assertTrue(tabs.background is GlassDrawable)
        for (i in 0 until 4) assertTrue(tabs.getChildAt(i).background is StateListDrawable)
        tabs.getChildAt(1).isSelected = true
        tabs.getChildAt(1).background.setState(intArrayOf(android.R.attr.state_selected))
        val current = tabs.getChildAt(1).background.current
        assertTrue("the selected tab is a glass segment", current is GlassDrawable)
        val idle = tabs.getChildAt(2).background.current
        assertTrue("the others are see-through", idle is ColorDrawable)
    }

    @Test
    fun viewsWithoutAGlassTagAreLeftAlone() {
        val root = LinearLayout(ctx)
        val plain = View(ctx)
        plain.setBackgroundColor(0xFF654321.toInt())
        root.addView(plain, LinearLayout.LayoutParams(50, 50))
        val other = tagged(root, "something else")
        val before = plain.background
        val otherBefore = other.background
        Glass.decorate(root)
        assertSame(before, plain.background)
        assertSame(otherBefore, other.background)
    }

    @Test
    fun glassHasARoundedOutlineAndIsTranslucent() {
        val g = GlassDrawable.create(ctx, GlassDrawable.CARD, false, false)
        g.setBounds(0, 0, 400, 200)
        val outline = Outline()
        g.getOutline(outline)
        assertFalse(outline.isEmpty)
        @Suppress("DEPRECATION")
        assertEquals(PixelFormat.TRANSLUCENT, g.opacity)

        // Every variant draws without trouble, including at a tiny size and with an alpha.
        val canvas = Canvas(Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888))
        for (shape in intArrayOf(GlassDrawable.CARD, GlassDrawable.PILL)) {
            for (accent in booleanArrayOf(false, true)) {
                for (strong in booleanArrayOf(false, true)) {
                    val d = GlassDrawable.create(ctx, shape, accent, strong)
                    d.setBounds(0, 0, 3, 3)
                    d.draw(canvas)
                    d.setBounds(0, 0, 400, 200)
                    d.alpha = 128
                    d.draw(canvas)
                }
            }
        }
        assertNotNull(g.constantState!!.newDrawable())
    }

    @Test
    fun theBackdropBlursArtToATinyBitmapAndDraws() {
        val art = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val blurred = BackdropDrawable.blur(art)
        assertEquals(24, blurred.width)
        assertEquals(24, blurred.height)

        val backdrop = BackdropDrawable(ctx)
        backdrop.setBounds(0, 0, 1080, 2000)
        val canvas = Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888))
        backdrop.draw(canvas)                       // the aurora
        backdrop.setArt(art, "album-1", false)
        backdrop.draw(canvas)                       // blurred art
        backdrop.setArt(null, "album-2", false)
        backdrop.draw(canvas)                       // colours from a cover without art
        backdrop.setArt(null, "", false)
        backdrop.draw(canvas)                       // back to the aurora
        @Suppress("DEPRECATION")
        assertEquals(PixelFormat.OPAQUE, backdrop.opacity)
    }

    @Test
    fun aBrightCoverIsDarkenedAtNightButKeepsItsHue() {
        val sunny = 0xFFFFC46B.toInt()
        val toned = BackdropDrawable.toneColor(sunny, true)
        assertEquals(BackdropDrawable.NIGHT_MAX_LUMA, luma(toned), 0.01f)
        // Same colour, only darker: the channels keep their proportions.
        assertEquals(Color.green(sunny) / Color.red(sunny).toFloat(),
            Color.green(toned) / Color.red(toned).toFloat(), 0.02f)
        assertEquals(Color.blue(sunny) / Color.red(sunny).toFloat(),
            Color.blue(toned) / Color.red(toned).toFloat(), 0.03f)
    }

    @Test
    fun aDarkCoverIsLightenedByDayButStaysTinted() {
        val navy = 0xFF1B1446.toInt()
        val toned = BackdropDrawable.toneColor(navy, false)
        assertEquals(BackdropDrawable.DAY_MIN_LUMA, luma(toned), 0.01f)
        assertTrue("still tinted by the cover, not plain white", Color.red(toned) < Color.blue(toned))
    }

    @Test
    fun coversAlreadyInsideTheRangeAreLeftAlone() {
        assertEquals(0xFF281E3C.toInt(), BackdropDrawable.toneColor(0xFF281E3C.toInt(), true))
        assertEquals(0xFFF0E6FA.toInt(), BackdropDrawable.toneColor(0xFFF0E6FA.toInt(), false))
        assertEquals("black stays black at night", 0xFF000000.toInt(), BackdropDrawable.toneColor(0xFF000000.toInt(), true))
    }

    @Test
    fun everyPixelOfABlurredCoverIsToned() {
        val white = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        white.eraseColor(0xFFFFFFFF.toInt())
        val night = BackdropDrawable.tone(white, true)
        val day = BackdropDrawable.tone(white, false)
        assertEquals(BackdropDrawable.NIGHT_MAX_LUMA, luma(night.getPixel(0, 0)), 0.01f)
        assertEquals(BackdropDrawable.NIGHT_MAX_LUMA, luma(night.getPixel(23, 23)), 0.01f)
        assertEquals("white is already light enough by day", 0xFFFFFFFF.toInt(), day.getPixel(12, 12))
    }

    @Test
    @Config(qualifiers = "night")
    fun theNightBackdropShowsABrightCoverDarkened() {
        val sunny = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        sunny.eraseColor(0xFFFFD27A.toInt())
        val backdrop = BackdropDrawable(ctx)
        backdrop.setArt(sunny, "", false)
        assertNotNull(backdrop.shown())
        assertEquals(BackdropDrawable.NIGHT_MAX_LUMA, luma(backdrop.shown()!!.getPixel(12, 12)), 0.02f)
        backdrop.setArt(null, "", false)
        assertNull("no art and no key shows the aurora", backdrop.shown())
    }

    @Test
    fun theDayBackdropShowsADarkCoverLightened() {
        val navy = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        navy.eraseColor(0xFF1B1446.toInt())
        val backdrop = BackdropDrawable(ctx)
        backdrop.setArt(navy, "", false)
        assertNotNull(backdrop.shown())
        assertEquals(BackdropDrawable.DAY_MIN_LUMA, luma(backdrop.shown()!!.getPixel(12, 12)), 0.02f)
    }

    private companion object {
        fun luma(c: Int): Float =
            (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f
    }
}
