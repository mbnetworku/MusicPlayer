package com.musicplayer.lite

import android.widget.RadioGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The Glass transparency setting. */
@RunWith(RobolectricTestRunner::class)
class GlassClarityTest {
    @Test
    fun clearGlassShowsLessFillThanFrostedGlass() {
        assertTrue(GlassDrawable.scaleFor(0) < GlassDrawable.scaleFor(1))
        assertTrue(GlassDrawable.scaleFor(1) < GlassDrawable.scaleFor(2))
        assertEquals(1f, GlassDrawable.scaleFor(2), 0f)
    }

    @Test
    fun clearIsTheDefaultAndBadValuesFallBack() {
        val app = RuntimeEnvironment.getApplication()
        val p = Prefs.get(app)
        assertEquals(0, p.glassClarity())
        p.setGlassClarity(2)
        assertEquals(2, p.glassClarity())
        p.setGlassClarity(9)
        assertEquals(0, p.glassClarity())
    }

    @Test
    fun theLookChangesWhenTheTransparencyChanges() {
        val app = RuntimeEnvironment.getApplication()
        val p = Prefs.get(app)
        p.setGlassClarity(0)
        val before = Appearance.signature(app)
        p.setGlassClarity(1)
        assertTrue("open screens notice and rebuild", before != Appearance.signature(app))
        p.setGlassClarity(0)
    }

    @Test
    fun settingsHasTheThreeLevelsAndSavesTheChoice() {
        val app = RuntimeEnvironment.getApplication()
        Prefs.get(app).setGlassClarity(0)
        val c = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().visible()
        val g = c.get().findViewById<RadioGroup>(R.id.clarity_group)
        assertEquals(3, g.childCount)
        assertEquals(R.id.clarity_clear, g.checkedRadioButtonId)
        g.check(R.id.clarity_frosted)
        assertEquals(2, Prefs.get(app).glassClarity())
        c.pause().stop().destroy()
        Prefs.get(app).setGlassClarity(0)
    }
}
