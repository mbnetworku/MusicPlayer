package com.musicplayer.lite;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioGroup;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;

import java.util.ArrayList;
import java.util.List;

/** The one design of the app: Material. The accent is the phone's own colour. */
@RunWith(RobolectricTestRunner.class)
public class MaterialDesignTest {
    private Application app;
    private Prefs prefs;

    @Before
    public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        TestMedia.install(app);
        prefs = Prefs.get(app);
    }

    private static <T extends android.app.Activity> ActivityController<T> open(Class<T> type) {
        ActivityController<T> c = Robolectric.buildActivity(type).setup();
        TestMedia.idle();
        return c;
    }

    @Test
    public void theAccentComesFromTheAccentColour() {
        LibraryActivity a = open(LibraryActivity.class).get();
        assertEquals(a.getColor(R.color.accent), Design.accent(a));
    }

    // ---- Settings -----------------------------------------------------------------------------------------

    private static void collectTiles(View v, List<ImageView> out) {
        if (v instanceof ImageView
                && (v.getId() == R.id.set_icon || v.getBackgroundTintList() != null)
                && v.getVisibility() == View.VISIBLE) {
            out.add((ImageView) v);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTiles(g.getChildAt(i), out);
        }
    }

    @Test
    public void settingsAreGroupedWithAnIconInFrontOfEachOption() {
        SettingsActivity a = open(SettingsActivity.class).get();
        List<ImageView> tiles = new ArrayList<>();
        collectTiles(a.findViewById(android.R.id.content), tiles);
        assertTrue("every group has icons", tiles.size() >= 8);
    }

    @Test
    public void everyIconTileHasTheAccentColour() {
        SettingsActivity a = open(SettingsActivity.class).get();
        final int accent = Design.accent(a);
        List<ImageView> tiles = new ArrayList<>();
        collectTiles(a.findViewById(android.R.id.content), tiles);
        assertFalse(tiles.isEmpty());
        for (ImageView tile : tiles) {
            assertEquals("a tile is not a colour of its own", accent, tile.getBackgroundTintList().getDefaultColor());
        }
    }

    @Test
    public void settingsKeepEveryChoice() {
        SettingsActivity a = open(SettingsActivity.class).get();
        for (int id : new int[]{R.id.theme_group, R.id.row_glass, R.id.clarity_group, R.id.row_ambient, R.id.bg_group,
                R.id.bar_style_group, R.id.row_vibrate, R.id.row_vibrate_playing, R.id.row_cover_tap,
                R.id.row_show_all, R.id.row_scan, R.id.row_version, R.id.row_auto}) {
            assertNotNull("missing " + a.getResources().getResourceEntryName(id), a.findViewById(id));
        }
        assertEquals(View.VISIBLE, a.findViewById(R.id.row_glass).getVisibility());
    }

    @Test
    public void changingTheLookInSettingsShowsANewScreenInsteadOfBlinkingAndKeepsTheScrollPlace() {
        SettingsActivity a = open(SettingsActivity.class).get();
        View scroll = a.findViewById(R.id.settings_scroll);
        ((RadioGroup) a.findViewById(R.id.theme_group)).check(R.id.theme_dark);
        Intent next = shadowOf(a).getNextStartedActivity();
        assertTrue("a new Settings screen is shown", next != null
                && SettingsActivity.class.getName().equals(next.getComponent().getClassName()));
        assertTrue("and the old one goes away", a.isFinishing());
        assertEquals(scroll.getScrollY(), next.getIntExtra("scroll", -1));
    }

    // ---- the menu of the three dots -------------------------------------------------------------------------

    @Test
    public void theMenuSheetIsSolidWithAHandleAndRoundedRows() {
        LibraryActivity a = open(LibraryActivity.class).get();
        ListView list = a.findViewById(R.id.list);
        list.getAdapter().getView(TestMedia.songPos(list, 0), null, list).findViewById(R.id.row_more).performClick();
        android.app.Dialog d = ShadowDialog.getLatestDialog();
        assertFalse("a solid card, not glass", d.findViewById(R.id.gd_card).getBackground() instanceof GlassDrawable);
        LinearLayout items = d.findViewById(R.id.gd_items);
        assertTrue(items.getChildCount() > 0);
        assertTrue("each row's icon sits on a tile",
                items.getChildAt(0).findViewById(R.id.gd_item_icon).getParent() instanceof android.widget.FrameLayout);
    }

    @Test
    public void deleteStaysRedWhateverTheAccentIs() {
        LibraryActivity a = open(LibraryActivity.class).get();
        ListView list = a.findViewById(R.id.list);
        list.getAdapter().getView(TestMedia.songPos(list, 0), null, list).findViewById(R.id.row_more).performClick();
        LinearLayout items = ShadowDialog.getLatestDialog().findViewById(R.id.gd_items);
        android.widget.TextView last = items.getChildAt(items.getChildCount() - 1).findViewById(R.id.gd_item_label);
        assertEquals(a.getColor(R.color.danger), last.getCurrentTextColor());
    }
}
