package com.musicplayer.lite;

import android.content.Context;
import android.util.TypedValue;

/**
 * The one design of the app (Material). Its accent colour is the phone's own colour on Android 12 and
 * newer, and a fixed blue before that (see {@code @color/accent}). Cards, tiles and covers are large and
 * rounded.
 *
 * <p>Colours and shapes are read through theme attributes ({@code appAccent}, {@code appArt} ...), which
 * {@code R.style.MaterialDesign} sets over the normal theme, so a layout only says {@code ?attr/appAccent}.
 */
final class Design {
    private Design() {}

    /** Lays the design's colours and shapes over a context's theme. */
    static void apply(Context c) {
        c.getTheme().applyStyle(R.style.MaterialDesign, true);
    }

    /** The accent colour. */
    static int accent(Context c) {
        TypedValue v = new TypedValue();
        if (c.getTheme().resolveAttribute(R.attr.appAccent, v, true)) {
            return v.resourceId != 0 ? c.getColor(v.resourceId) : v.data;
        }
        return c.getColor(R.color.accent);
    }

    /** A drawable that the theme sets, such as the rounded corners of a cover. */
    static int drawableRes(Context c, int attr, int fallback) {
        TypedValue v = new TypedValue();
        if (c.getTheme().resolveAttribute(attr, v, true) && v.resourceId != 0) return v.resourceId;
        return fallback;
    }
}
