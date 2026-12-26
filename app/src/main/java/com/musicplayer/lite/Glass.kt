package com.musicplayer.lite

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider

/**
 * Turns the plain layouts into the liquid-glass look. Views opt in with a tag such as
 * `android:tag="glass:card,margin"`; when glass is off the tags do nothing.
 *
 *  - `card`: a rounded glass panel (children are clipped to it)
 *  - `pill`: a fully rounded glass capsule
 *  - `accent-pill`: a solid capsule for the main action
 *  - `tabs`: a glass capsule whose children become glass segments
 *  - `margin`: float the view away from the screen edges
 *  - `inset`: horizontal breathing room only
 *  - `lift`: a little space below, so a thin bar clears the rounded corners
 *  - `padded`: padding inside a panel
 *  - `clear`: remove the flat background
 *  - `hide`: not needed in the glass look
 */
object Glass {
    private const val PREFIX = "glass:"

    @JvmStatic
    fun decorate(root: View) {
        val tag = root.tag
        if (tag is String && tag.startsWith(PREFIX)) {
            apply(root, tag.substring(PREFIX.length).split(","))
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) decorate(root.getChildAt(i))
        }
    }

    private fun apply(v: View, tokens: List<String>) {
        val c = v.context
        val d = c.resources.displayMetrics.density
        for (raw in tokens) {
            when (raw.trim()) {
                "hide" -> v.visibility = View.GONE
                "clear" -> v.background = null
                "card" -> surface(v, GlassDrawable.CARD, false)
                "pill" -> surface(v, GlassDrawable.PILL, false)
                "accent-pill" -> surface(v, GlassDrawable.PILL, true)
                "tabs" -> {
                    surface(v, GlassDrawable.PILL, false)
                    val pad = Math.round(4 * d)
                    v.setPadding(pad, pad, pad, pad)
                    if (v is ViewGroup) {
                        for (i in 0 until v.childCount) v.getChildAt(i).background = segment(c)
                    }
                }
                "margin" -> addMargins(v, Math.round(12 * d), Math.round(6 * d))
                "inset" -> addMargins(v, Math.round(16 * d), 0)
                "lift" -> {
                    addMargins(v, 0, 0)
                    (v.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin += Math.round(8 * d)
                }
                "padded" -> {
                    val p = Math.round(12 * d)
                    v.setPadding(v.paddingLeft + p, v.paddingTop + p, v.paddingRight + p, v.paddingBottom + p)
                }
                else -> {}
            }
        }
    }

    private fun surface(v: View, shape: Int, accent: Boolean) {
        v.background = GlassDrawable.create(v.context, shape, accent, false)
        v.outlineProvider = ViewOutlineProvider.BACKGROUND
        v.clipToOutline = true
    }

    private fun addMargins(v: View, horizontal: Int, vertical: Int) {
        val m = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        m.leftMargin += horizontal
        m.rightMargin += horizontal
        m.topMargin += vertical
        m.bottomMargin += vertical
        v.layoutParams = m
    }

    // ---- backgrounds for views that are created in code --------------------------------------

    /** A glass capsule for buttons and the search field. */
    @JvmStatic
    fun pill(c: Context, accent: Boolean): Drawable = GlassDrawable.create(c, GlassDrawable.PILL, accent, false)

    /** The change from one state to the next is a soft one. */
    private fun fade(s: StateListDrawable) {
        s.setEnterFadeDuration(160)
        s.setExitFadeDuration(200)
    }

    /** A chip: clear glass, and solid while selected. */
    @JvmStatic
    fun chip(c: Context): Drawable {
        val s = StateListDrawable()
        fade(s)
        s.addState(intArrayOf(android.R.attr.state_selected), GlassDrawable.create(c, GlassDrawable.PILL, true, false))
        s.addState(intArrayOf(), GlassDrawable.create(c, GlassDrawable.PILL, false, false))
        return s
    }

    /** One segment of the tab bar: transparent, brighter glass when selected. */
    @JvmStatic
    fun segment(c: Context): Drawable {
        val s = StateListDrawable()
        fade(s)
        if (Design.isNew(c)) {
            // New design: the chosen tab sits in a rounded pill, darker than the bar on black, softer on white.
            val chosen = GradientDrawable()
            chosen.setColor(if (Appearance.isNight(c)) 0x66000000 else 0x14000000)
            chosen.cornerRadius = 200f * c.resources.displayMetrics.density
            s.addState(intArrayOf(android.R.attr.state_selected), chosen)
            s.addState(intArrayOf(android.R.attr.state_pressed), GlassDrawable.create(c, GlassDrawable.PILL, false, false))
            s.addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
            return s
        }
        s.addState(intArrayOf(android.R.attr.state_selected), GlassDrawable.create(c, GlassDrawable.PILL, false, true))
        s.addState(intArrayOf(android.R.attr.state_pressed), GlassDrawable.create(c, GlassDrawable.PILL, false, false))
        s.addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        return s
    }
}
