package com.musicplayer.lite

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import java.util.concurrent.atomic.AtomicInteger

/** The liquid-glass pop-ups: permission questions, confirmations and action sheets. */
@RunWith(RobolectricTestRunner::class)
class GlassDialogTest {
    private lateinit var activity: Activity

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        activity = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().visible().get()
    }

    @Test
    fun anAlertShowsItsTextAndRunsTheChosenButton() {
        val allowed = AtomicInteger()
        val denied = AtomicInteger()
        val d = GlassDialog.alert(activity).icon(R.drawable.ic_music_note)
            .title(R.string.perm_music_title).message(R.string.perm_music_body)
            .positive(R.string.perm_allow) { allowed.incrementAndGet() }
            .negative(R.string.perm_deny) { denied.incrementAndGet() }.show()
        assertTrue(d.isShowing())
        assertTrue(ShadowDialog.getLatestDialog().isShowing)

        val root = d.contentView()!!
        assertEquals("Allow access to your music?", root.findViewById<TextView>(R.id.gd_title).text.toString())
        assertEquals("Allow", root.findViewById<TextView>(R.id.gd_positive).text.toString())
        assertEquals("Not allowed", root.findViewById<TextView>(R.id.gd_negative).text.toString())
        assertTrue("the card is glass", root.findViewById<View>(R.id.gd_card).background is GlassDrawable)

        root.findViewById<View>(R.id.gd_negative).performClick()
        assertEquals(1, denied.get())
        assertEquals(0, allowed.get())
        assertFalse("the dialog closes", d.isShowing())
    }

    @Test
    fun allowRunsTheAllowAction() {
        val allowed = AtomicInteger()
        val d = GlassDialog.alert(activity).title(R.string.perm_music_title)
            .positive(R.string.perm_allow) { allowed.incrementAndGet() }
            .negative(R.string.perm_deny, null).show()
        d.contentView()!!.findViewById<View>(R.id.gd_positive).performClick()
        assertEquals(1, allowed.get())
        assertFalse(d.isShowing())
    }

    @Test
    fun anAlertWithoutAMessageOrIconHidesThem() {
        val d = GlassDialog.alert(activity).title("Only a title").positive(R.string.perm_allow, null).show()
        val root = d.contentView()!!
        assertEquals(View.GONE, root.findViewById<View>(R.id.gd_message).visibility)
        assertEquals(View.GONE, root.findViewById<View>(R.id.gd_icon).visibility)
        assertEquals("one button only", View.GONE, root.findViewById<View>(R.id.gd_negative).visibility)
    }

    @Test
    fun aSheetListsItsActionsAndRedMarksTheDestructiveOne() {
        val deleted = AtomicInteger()
        val queued = AtomicInteger()
        val d = GlassDialog.sheet(activity).title("Glass Cities")
            .item(R.drawable.ic_playlist_add, R.string.action_add_queue) { queued.incrementAndGet() }
            .destructiveItem(R.drawable.ic_delete, R.string.action_delete) { deleted.incrementAndGet() }.show()
        val items = d.contentView()!!.findViewById<LinearLayout>(R.id.gd_items)
        assertEquals(2, items.childCount)
        val normal = items.getChildAt(0).findViewById<TextView>(R.id.gd_item_label)
        val danger = items.getChildAt(1).findViewById<TextView>(R.id.gd_item_label)
        assertEquals(activity.getColor(R.color.text_primary), normal.currentTextColor)
        assertEquals("destructive rows are red", activity.getColor(R.color.accent_text), danger.currentTextColor)

        items.getChildAt(1).performClick()
        assertEquals(1, deleted.get())
        assertEquals(0, queued.get())
        assertFalse(d.isShowing())
    }

    @Test
    fun aSheetHasACancelButtonThatJustCloses() {
        val d = GlassDialog.sheet(activity).item(R.drawable.ic_info, R.string.action_info, null).show()
        val cancel = d.contentView()!!.findViewById<TextView>(R.id.gd_negative)
        assertEquals("Cancel", cancel.text.toString())
        cancel.performClick()
        assertFalse(d.isShowing())
    }

    @Test
    fun theViewCanBeBuiltWithoutShowingIt() {
        val d = GlassDialog.alert(activity).title("t").positive(R.string.perm_allow, null)
        val content = d.build() as ViewGroup
        assertFalse(d.isShowing())
        assertEquals("t", content.findViewById<TextView>(R.id.gd_title).text.toString())
    }
}
