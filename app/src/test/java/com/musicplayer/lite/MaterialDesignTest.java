package com.musicplayer.lite;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.widget.RadioGroup;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;

/** The Material design: the default look since 2.0.0. Classic and New stay available. */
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
    public void aFreshInstallUsesMaterialForTheAppAndThePlayingScreen() {
        assertTrue(Design.isMaterial(app));
        assertFalse("Material uses the Classic layouts", Design.isNew(app));
        assertFalse(Design.playerNew(app));
    }

    @Test
    public void aChoiceMadeBeforeIsKept() {
        prefs.setDesign(Design.CLASSIC);
        prefs.setPlayerDesign(Design.NEW);
        assertEquals(Design.CLASSIC, prefs.design());
        assertEquals(Design.NEW, prefs.playerDesign());
    }

    @Test
    public void anUnknownStoredValueFallsBackToMaterial() {
        app.getSharedPreferences("player", android.content.Context.MODE_PRIVATE).edit().putInt("design", 17).commit();
        assertEquals(Design.MATERIAL, Prefs.get(app).design());
    }

    @Test
    public void theMaterialAccentComesFromTheSystemAndNotTheRedOfClassic() {
        LibraryActivity a = open(LibraryActivity.class).get();
        assertEquals(a.getColor(R.color.m_accent), Design.accent(a));
    }

    @Test
    public void theSettingsScreenOffersThreeChoicesAndSavesEachOne() {
        RadioGroup app = open(SettingsActivity.class).get().findViewById(R.id.design_group);
        assertEquals(3, app.getChildCount());
        app.check(R.id.design_classic);
        assertEquals(Design.CLASSIC, prefs.design());

        // The screen is rebuilt after each change, so each choice is made on a fresh screen.
        app = open(SettingsActivity.class).get().findViewById(R.id.design_group);
        app.check(R.id.design_material);
        assertEquals(Design.MATERIAL, prefs.design());

        RadioGroup player = open(SettingsActivity.class).get().findViewById(R.id.player_design_group);
        assertEquals(3, player.getChildCount());
        player.check(R.id.player_design_new);
        assertEquals(Design.NEW, prefs.playerDesign());

        player = open(SettingsActivity.class).get().findViewById(R.id.player_design_group);
        player.check(R.id.player_design_material);
        assertEquals(Design.MATERIAL, prefs.playerDesign());
    }

    @Test
    public void theMenuSheetIsSolidWithAHandleAndRoundedRowsInMaterial() {
        LibraryActivity a = open(LibraryActivity.class).get();
        android.widget.ListView list = a.findViewById(R.id.list);
        list.getAdapter().getView(TestMedia.songPos(list, 0), null, list).findViewById(R.id.row_more).performClick();
        android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        android.view.View card = d.findViewById(R.id.gd_card);
        assertFalse("a solid card, not glass", card.getBackground() instanceof GlassDrawable);
        android.widget.LinearLayout items = d.findViewById(R.id.gd_items);
        assertTrue(items.getChildCount() > 0);
        assertTrue("each row's icon sits on a tile", items.getChildAt(0).findViewById(R.id.gd_item_icon).getParent() instanceof android.widget.FrameLayout);
    }

    @Test
    public void changingTheLookInSettingsShowsANewScreenInsteadOfBlinkingAndKeepsTheScrollPlace() {
        SettingsActivity a = open(SettingsActivity.class).get();
        android.view.View scroll = a.findViewById(R.id.settings_scroll);
        ((RadioGroup) a.findViewById(R.id.theme_group)).check(R.id.theme_dark);
        android.content.Intent next = org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();
        assertTrue("a new Settings screen is shown", next != null
                && SettingsActivity.class.getName().equals(next.getComponent().getClassName()));
        assertTrue("and the old one goes away", a.isFinishing());
        assertTrue("it remembers where the list was", next.hasExtra("scroll"));
        assertEquals(scroll.getScrollY(), next.getIntExtra("scroll", -1));
    }

    @Test
    public void everyCombinationOfDesignsHasItsOwnSignature() {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int mode = 0; mode < 3; mode++) {
            for (int d = 0; d < 3; d++) {
                for (int p = 0; p < 3; p++) {
                    prefs.setThemeMode(mode);
                    prefs.setDesign(d);
                    prefs.setPlayerDesign(p);
                    assertTrue("each look has its own number", seen.add(Appearance.signature(app)));
                }
            }
        }
    }

    // ---- the Material Settings ------------------------------------------------------------------------------

    private static void collectTiles(android.view.View v, java.util.List<android.widget.ImageView> out) {
        if (v instanceof android.widget.ImageView
                && (v.getId() == R.id.set_icon || v.getBackgroundTintList() != null)
                && v.getVisibility() == android.view.View.VISIBLE) {
            out.add((android.widget.ImageView) v);
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTiles(g.getChildAt(i), out);
        }
    }

    @Test
    public void materialSettingsAreGroupedWithAnIconInFrontOfEachOption() {
        SettingsActivity a = open(SettingsActivity.class).get();
        java.util.List<android.widget.ImageView> tiles = new java.util.ArrayList<>();
        collectTiles(a.findViewById(android.R.id.content), tiles);
        assertTrue("every group has icons", tiles.size() >= 8);
    }

    @Test
    public void everyIconTileHasTheAccentColourAndNoneIsPurpleOrPink() {
        SettingsActivity a = open(SettingsActivity.class).get();
        final int accent = Design.accent(a);
        java.util.List<android.widget.ImageView> tiles = new java.util.ArrayList<>();
        collectTiles(a.findViewById(android.R.id.content), tiles);
        assertFalse(tiles.isEmpty());
        for (android.widget.ImageView tile : tiles) {
            assertEquals("a tile is not a colour of its own", accent, tile.getBackgroundTintList().getDefaultColor());
        }
    }

    @Test
    public void materialKeepsTheGlassSwitchAndTheOtherChoices() {
        SettingsActivity a = open(SettingsActivity.class).get();
        assertEquals(android.view.View.VISIBLE, a.findViewById(R.id.row_glass).getVisibility());
        for (int id : new int[]{R.id.design_group, R.id.player_design_group, R.id.theme_group, R.id.clarity_group,
                R.id.row_ambient, R.id.bg_group, R.id.bar_style_group, R.id.row_vibrate, R.id.row_vibrate_playing,
                R.id.row_cover_tap, R.id.row_show_all, R.id.row_scan, R.id.row_version, R.id.row_auto}) {
            assertTrue("missing " + a.getResources().getResourceEntryName(id), a.findViewById(id) != null);
        }
    }

    @Test
    public void classicKeepsItsOwnSettingsLayout() {
        prefs.setDesign(Design.CLASSIC);
        SettingsActivity a = open(SettingsActivity.class).get();
        assertEquals(android.view.View.VISIBLE, a.findViewById(R.id.row_glass).getVisibility());
        assertTrue("Classic has the plain layout, without the grouped one's extra divider",
                a.findViewById(R.id.row_glass_divider) == null);
    }
}
