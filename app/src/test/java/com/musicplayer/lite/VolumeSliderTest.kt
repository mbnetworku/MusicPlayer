package com.musicplayer.lite

import android.app.Activity
import android.media.AudioManager
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.SeekBar
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper

/** The volume slider on the Now Playing screen, used with real touch events like a finger. */
@RunWith(RobolectricTestRunner::class)
class VolumeSliderTest {
    private lateinit var am: AudioManager

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        RuntimeEnvironment.setQualifiers("+w360dp-h700dp")   // a normal phone: tall enough for the slider
        TestMedia.install(app)
        am = app.getSystemService(AudioManager::class.java)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
    }

    private fun open(): Activity {
        val a = Robolectric.buildActivity(PlayerActivity::class.java).create().start().resume().visible().get()
        measure(a)
        return a
    }

    private fun music() = am.getStreamVolume(AudioManager.STREAM_MUSIC)

    @Test
    fun theSliderShowsThePhonesMusicVolume() {
        val a = open()
        val bar = a.findViewById<SeekBar>(R.id.np_volume)
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.np_volume_row).visibility)
        assertEquals("shows the current volume", 3, bar.progress)
        assertEquals(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), bar.max)
    }

    @Test
    fun theSliderFollowsAVolumeChangeMadeElsewhereEvenWithoutABroadcast() {
        val a = open()
        val bar = a.findViewById<SeekBar>(R.id.np_volume)
        // The car's knob changes the volume; this stereo sends no broadcast about it.
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 9, 0)
        ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS)
        assertEquals("the slider moved by itself", 9, bar.progress)
    }

    @Test
    fun oneDragWithAFingerSetsTheVolume() {
        val a = open()
        val bar = a.findViewById<SeekBar>(R.id.np_volume)
        val at = IntArray(2)
        bar.getLocationInWindow(at)
        val y = at[1] + bar.height / 2f
        val start = at[0] + bar.paddingLeft + 2f
        val end = at[0] + bar.width - bar.paddingRight.toFloat()
        drag(a, start, end, y)
        assertEquals("one drag to the end gives full volume", bar.max, music())
        assertEquals(bar.max, bar.progress)
    }

    @Test
    fun aLateVolumeReportDoesNotPullTheSliderAwayFromTheFinger() {
        val a = open()
        val bar = a.findViewById<SeekBar>(R.id.np_volume)
        val at = IntArray(2)
        bar.getLocationInWindow(at)
        val y = at[1] + bar.height / 2f
        val x = at[0] + bar.width - bar.paddingRight.toFloat()
        val t = SystemClock.uptimeMillis()
        val decor = a.window.decorView
        decor.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 16, MotionEvent.ACTION_MOVE, x, y, 0))
        assertEquals(bar.max, bar.progress)
        // An old volume arrives while the finger is still down.
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
        a.findViewById<NowPlayingView>(R.id.np).syncVolume()
        ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS)
        assertEquals("the slider stays under the finger", bar.max, bar.progress)
        decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 1600, MotionEvent.ACTION_UP, x, y, 0))
        assertEquals("lifting the finger sets the volume where the finger was", bar.max, music())
    }

    @Test
    fun aTouchNextToTheThinLineStillDragsIt() {
        val a = open()
        val bar = a.findViewById<SeekBar>(R.id.np_volume)
        val row = a.findViewById<View>(R.id.np_volume_row)
        val at = IntArray(2)
        bar.getLocationInWindow(at)
        val rowAt = IntArray(2)
        row.getLocationInWindow(rowAt)
        val y = rowAt[1] + row.height - 1f   // the bottom edge of the row, below the slider
        assertTrue("the row reaches below the slider", y > at[1] + bar.height)
        drag(a, at[0] + bar.paddingLeft + 2f, at[0] + bar.width - bar.paddingRight.toFloat(), y)
        assertEquals(bar.max, music())
    }

    @Test
    fun tappingTheSpeakersTurnsTheVolumeOneStep() {
        val a = open()
        val row = a.findViewById<View>(R.id.np_volume_row) as android.view.ViewGroup
        tapAt(a, row.getChildAt(2))
        assertEquals("the loud speaker turned it up one step", 4, music())
        tapAt(a, row.getChildAt(0))
        tapAt(a, row.getChildAt(0))
        assertEquals("the quiet speaker turned it down one step each time", 2, music())
        assertEquals(2, a.findViewById<SeekBar>(R.id.np_volume).progress)
    }

    private companion object {
        fun measure(a: Activity) {
            val content = a.window.decorView
            val w = a.resources.displayMetrics.widthPixels
            val h = a.resources.displayMetrics.heightPixels
            content.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            content.layout(0, 0, w, h)
        }

        fun drag(a: Activity, fromX: Float, toX: Float, y: Float) {
            val t = SystemClock.uptimeMillis()
            val decor = a.window.decorView
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, fromX, y, 0))
            for (i in 1..8) {
                ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
                decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 16L * i, MotionEvent.ACTION_MOVE,
                    fromX + (toX - fromX) * i / 8f, y, 0))
            }
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 140, MotionEvent.ACTION_UP, toX, y, 0))
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }

        fun tapAt(a: Activity, target: View) {
            val at = IntArray(2)
            target.getLocationInWindow(at)
            val x = at[0] + target.width / 2f
            val y = at[1] + target.height / 2f
            val t = SystemClock.uptimeMillis()
            val decor = a.window.decorView
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
            ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS)
            decor.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0))
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }
}
