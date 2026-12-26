package com.musicplayer.lite

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** The soft movements: they always end where they should, and nothing moves when the device says so. */
@RunWith(RobolectricTestRunner::class)
class MotionTest {
    private lateinit var activity: Activity
    private lateinit var room: FrameLayout

    /** An open screen with room for the views. */
    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        room = FrameLayout(activity)
        activity.setContentView(room)
        after(50)
    }

    /** Switches the device's animations on again. */
    @After
    fun tearDown() {
        speed(1f)
    }

    /** Sets the animation speed of the device; 0 is off. (Android has no public way to do it.) */
    private fun speed(scale: Float) {
        ReflectionHelpers.callStaticMethod<Any?>(
            ValueAnimator::class.java, "setDurationScale", ClassParameter.from(Float::class.javaPrimitiveType!!, scale),
        )
    }

    /** Lets this much time go by. */
    private fun after(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** Puts a view on the screen. */
    private fun <T : View> shown(v: T): T {
        room.addView(v, 100, 100)
        after(50)
        return v
    }

    @Test
    fun thePlayButtonFlowsIntoPauseAndBack() {
        val button = shown(ImageButton(activity))
        PlayPauseDrawable.show(button, false)
        val icon = button.drawable as PlayPauseDrawable
        assertEquals("a triangle", 0f, icon.shape(), 0f)
        val shapes = ArrayList<Float>()
        icon.callback = object : Drawable.Callback {
            override fun invalidateDrawable(who: Drawable) { shapes.add(icon.shape()) }
            override fun scheduleDrawable(who: Drawable, what: Runnable, at: Long) = Unit
            override fun unscheduleDrawable(who: Drawable, what: Runnable) = Unit
        }
        PlayPauseDrawable.show(button, true)
        assertSame("the same picture changes", icon, button.drawable)
        assertTrue(icon.isPlaying())
        after(500)
        assertTrue("on the way: $shapes", shapes.count { it > 0f && it < 1f } > 5)
        assertEquals("it never goes back", shapes.sorted(), shapes)
        assertEquals("two bars", 1f, icon.shape(), 0f)
        PlayPauseDrawable.show(button, false)
        PlayPauseDrawable.show(button, true)
        PlayPauseDrawable.show(button, false)
        after(400)
        assertEquals("fast presses end right too", 0f, icon.shape(), 0f)
        assertFalse(icon.isPlaying())
    }

    @Test
    fun aViewThatAppearsEndsAtItsPlace() {
        val v = shown(TextView(activity))
        Motion.appear(v, 28f, 10f)
        assertEquals(0f, v.alpha, 0f)
        after(100)
        Motion.appear(v, -28f)   // again before it was done
        after(400)
        assertEquals(1f, v.alpha, 0f)
        assertEquals(0f, v.translationX, 0f)
        assertEquals(0f, v.translationY, 0f)
    }

    @Test
    fun aPushedAndATurnedButtonComeBack() {
        val v = shown(ImageButton(activity))
        Motion.nudge(v, 5f)
        after(40)
        Motion.nudge(v, 5f)
        after(600)
        assertEquals(0f, v.translationX, 0f)
        Motion.spin(v)
        after(600)
        assertEquals(0f, v.rotation, 0f)
    }

    @Test
    fun aNewTextIsThereAtOnceAndEndsFullyVisible() {
        val v = shown(TextView(activity))
        Motion.setText(v, "One")
        assertEquals("One", v.text.toString())
        after(100)
        Motion.setText(v, "Two")
        after(400)
        assertEquals("Two", v.text.toString())
        assertEquals(1f, v.alpha, 0f)
    }

    @Test
    fun aCoverFadesOverAndOnlyTheNewOneStays() {
        val v = shown(ImageView(activity))
        v.setImageDrawable(ColorDrawable(Color.RED))
        val second = BitmapDrawable(activity.resources, Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888))
        val third = BitmapDrawable(activity.resources, Bitmap.createBitmap(40, 80, Bitmap.Config.ARGB_8888))
        CoverFade.show(v, second)
        after(100)
        CoverFade.show(v, third)   // the next song came before the first change was done
        after(600)
        assertSame(third, v.drawable)
    }

    @Test
    fun nothingMovesWhenTheDeviceHasItsAnimationsOff() {
        speed(0f)
        assertFalse(ValueAnimator.areAnimatorsEnabled())
        val v = shown(TextView(activity))
        Motion.appear(v, 28f)
        assertEquals(1f, v.alpha, 0f)
        assertEquals(0f, v.translationX, 0f)
        Motion.nudge(v, 5f)
        assertEquals(0f, v.translationX, 0f)
        val button = shown(ImageButton(activity))
        PlayPauseDrawable.show(button, false)
        PlayPauseDrawable.show(button, true)
        assertEquals(1f, (button.drawable as PlayPauseDrawable).shape(), 0f)
        val picture = shown(ImageView(activity))
        picture.setImageDrawable(ColorDrawable(Color.RED))
        val next = ColorDrawable(Color.BLUE)
        CoverFade.show(picture, next)
        assertSame(next, picture.drawable)
    }
}
