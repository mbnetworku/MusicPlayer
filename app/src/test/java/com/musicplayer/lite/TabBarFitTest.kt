package com.musicplayer.lite

import android.app.Application
import android.view.View
import android.widget.TextView
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * On a car head unit the bottom tab bar cut off the bottom of its labels (Songs, Folders, ...):
 * the bar had a fixed height that was smaller than its icon plus its label. Each tab must be at
 * least as tall as its icon and label need, also with larger text.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w900dp-h500dp-land")
class TabBarFitTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.install(app)
        FakePlayback.register()
        val library = Library.get(app)
        library.refresh()
        TestMedia.awaitLibrary(library)
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        service.playQueue(ArrayList(library.tracks()), 0, false)
        TestMedia.idle()
    }

    private fun checkTabsFit() {
        val c = Robolectric.buildActivity(LibraryActivity::class.java).create().start().resume().visible()
        TestMedia.idle()
        val a = c.get()
        val content = a.findViewById<View>(android.R.id.content)
        content.measure(
            View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
        )
        content.layout(0, 0, 1280, 720)
        val ids = intArrayOf(R.id.tab_songs, R.id.tab_folders, R.id.tab_albums, R.id.tab_favorites)
        for (id in ids) {
            val tab = a.findViewById<TextView>(id)
            // The icon sits above the name, or beside it in the slim bar of a wide screen.
            val above = tab.compoundDrawables[1]
            val beside = tab.compoundDrawablesRelative[0]
            val label = tab.layout.height
            val inside = if (above != null) above.bounds.height() + tab.compoundDrawablePadding + label
                else maxOf(beside!!.bounds.height(), label)
            val needed = tab.paddingTop + inside + tab.paddingBottom
            assertTrue("${tab.text}: the name is on one line", tab.lineCount == 1)
            assertTrue(
                "${tab.text}: tab is ${tab.height}px but needs $needed px for its icon and label",
                tab.height >= needed,
            )
            val bar = tab.parent as View
            assertTrue("${tab.text}: the bar shows the whole tab", tab.bottom <= bar.height)
            assertTrue("${tab.text}: the bar is on screen", bar.bottom <= (bar.parent as View).height)
        }
        c.pause().stop().destroy()
    }

    @Test
    fun theNewDesignTabsShowTheirWholeLabels() {
        Prefs.get(app).setDesign(Design.NEW)
        checkTabsFit()
    }

    @Test
    @Config(fontScale = 1.3f)
    fun theNewDesignTabsFitWithLargerText() {
        Prefs.get(app).setDesign(Design.NEW)
        checkTabsFit()
    }

    @Test
    @Config(fontScale = 1.3f)
    fun theClassicTabsFitWithLargerText() {
        checkTabsFit()
    }
}
