package com.musicplayer.lite

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Liquid-glass dialogs: a centred alert (used for permission questions and confirmations) and
 * a bottom action sheet (the "more" menus). They are always glass, whatever the look setting,
 * and on Android 12 and newer the screen behind them is blurred.
 */
class GlassDialog private constructor(private val context: Context, private val sheet: Boolean) {
    private class Item(
        val icon: Int,
        val label: CharSequence,
        val destructive: Boolean,
        val action: Runnable?,
        /** Something of its own instead of a row: a chooser, for one. */
        val view: View? = null,
        /** Only a small heading for the rows under it. */
        val heading: Boolean = false,
    )

    private var dialog: Dialog? = null
    private val items = ArrayList<Item>()
    private var icon = 0
    private var title: CharSequence? = null
    private var message: CharSequence? = null
    private var positiveLabel: CharSequence? = null
    private var negativeLabel: CharSequence? = null
    private var positive: Runnable? = null
    private var negative: Runnable? = null
    private var root: View? = null

    fun icon(drawable: Int): GlassDialog {
        icon = drawable
        return this
    }

    fun title(res: Int): GlassDialog = title(context.getString(res))

    fun title(text: CharSequence?): GlassDialog {
        title = text
        return this
    }

    fun message(res: Int): GlassDialog = message(context.getString(res))

    fun message(text: CharSequence?): GlassDialog {
        message = text
        return this
    }

    /** The main button. Runs `action` after the dialog closes. */
    fun positive(res: Int, action: Runnable?): GlassDialog {
        positiveLabel = context.getString(res)
        positive = action
        return this
    }

    /** The other button (an alert) or Cancel (a sheet). `action` may be null. */
    fun negative(res: Int, action: Runnable?): GlassDialog {
        negativeLabel = context.getString(res)
        negative = action
        return this
    }

    /** One row of a sheet. */
    fun item(iconRes: Int, labelRes: Int, action: Runnable?): GlassDialog {
        items.add(Item(iconRes, context.getString(labelRes), false, action))
        return this
    }

    /** A row with a ready-made label. */
    fun item(iconRes: Int, label: String, action: Runnable?): GlassDialog {
        items.add(Item(iconRes, label, false, action))
        return this
    }

    /** A row of a sheet for something that cannot be undone: shown in red. */
    fun destructiveItem(iconRes: Int, labelRes: Int, action: Runnable?): GlassDialog {
        items.add(Item(iconRes, context.getString(labelRes), true, action))
        return this
    }

    /** Puts `v` between the rows of a sheet (the chooser for the moving bars, for one). */
    fun view(v: View): GlassDialog {
        items.add(Item(0, "", false, null, v))
        return this
    }

    /** A small heading between the rows of a sheet. */
    fun label(res: Int): GlassDialog {
        items.add(Item(0, context.getString(res), false, null, null, true))
        return this
    }

    /** Builds the content without showing it, so it can also be drawn on its own. */
    fun build(): View {
        val r = LayoutInflater.from(context).inflate(if (sheet) R.layout.dialog_sheet else R.layout.dialog_glass, null)
        root = r
        val card = r.findViewById<View>(R.id.gd_card)
        card.background = GlassDrawable.dialog(context)
        card.outlineProvider = ViewOutlineProvider.BACKGROUND
        card.clipToOutline = true

        val titleView = r.findViewById<TextView>(R.id.gd_title)
        setText(titleView, title)
        val negativeView = r.findViewById<TextView>(R.id.gd_negative)
        if (sheet) {
            fillSheet(r)
            negativeView.background = GlassDrawable.dialog(context)
            negativeView.outlineProvider = ViewOutlineProvider.BACKGROUND
            negativeView.clipToOutline = true
            negativeView.text = negativeLabel ?: context.getString(R.string.dialog_cancel)
            negativeView.setOnClickListener { finish(negative) }
        } else {
            val iconView = r.findViewById<ImageView>(R.id.gd_icon)
            if (icon != 0) iconView.setImageResource(icon) else iconView.visibility = View.GONE
            setText(r.findViewById(R.id.gd_message), message)
            val positiveView = r.findViewById<TextView>(R.id.gd_positive)
            if (positiveLabel != null) {
                positiveView.background = Glass.pill(context, true)
                positiveView.text = positiveLabel
                positiveView.setOnClickListener { finish(positive) }
            } else {
                positiveView.visibility = View.GONE
            }
            if (negativeLabel != null) {
                negativeView.background = Glass.pill(context, false)
                negativeView.text = negativeLabel
                negativeView.setOnClickListener { finish(negative) }
            } else {
                negativeView.visibility = View.GONE
            }
        }

        if (sheet) {
            card.background = context.getDrawable(R.drawable.glass_menu)
            negativeView.background = context.getDrawable(R.drawable.glass_menu)
        }
        // A dropped-down menu closes with a tap beside it or with Back; it needs no Cancel button.
        if (fromTop) negativeView.visibility = View.GONE
        return r
    }

    private var fromTop = false

    /** A small menu under the buttons at the top right, instead of a sheet along the bottom. */
    fun atTop(): GlassDialog {
        fromTop = true
        return this
    }

    fun show(): GlassDialog {
        val content = build()
        val d = Dialog(context, R.style.GlassDialogTheme)
        dialog = d
        Design.apply(d.context)
        d.setContentView(content)
        style(d.window)
        d.show()
        d.window?.let { TvSupport.showFocus(it) }   // on a TV: show the selected choice
        return this
    }

    fun dismiss() {
        dialog?.dismiss()
    }

    fun isShowing(): Boolean = dialog?.isShowing == true

    /** The decor view of the open dialog, so tests can look at it. */
    fun contentView(): View? = root

    private fun fillSheet(r: View) {
        val list = r.findViewById<LinearLayout>(R.id.gd_items)
        val inflater = LayoutInflater.from(context)
        for (item in items) {
            if (item.view != null) {
                (item.view.parent as? ViewGroup)?.removeView(item.view)   // the sheet was built before
                list.addView(item.view)
                continue
            }
            if (item.heading) {
                val heading = inflater.inflate(R.layout.row_sheet_label, list, false) as TextView
                heading.text = item.label
                list.addView(heading)
                continue
            }
            val row = inflater.inflate(R.layout.row_sheet_item, list, false)
            val iconView = row.findViewById<ImageView>(R.id.gd_item_icon)
            val label = row.findViewById<TextView>(R.id.gd_item_label)
            label.text = item.label
            val color = context.getColor(if (item.destructive) R.color.accent_text else R.color.text_primary)
            label.setTextColor(color)
            if (item.icon != 0) {
                iconView.setImageResource(item.icon)
                iconView.setColorFilter(color)
            }
            val action = item.action
            row.setOnClickListener { finish(action) }
            list.addView(row)
        }
    }

    private fun finish(action: Runnable?) {
        dismiss()
        action?.run()
    }

    private fun style(window: Window?) {
        if (window == null) return
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setWindowAnimations(if (fromTop) R.style.MenuMove else if (sheet) R.style.SheetMove else R.style.AlertMove)
        val maxWidth = Math.round(context.resources.displayMetrics.density * (if (fromTop) 250 else if (sheet) 360 else 400))
        val available = context.resources.displayMetrics.widthPixels
        window.setLayout(minOf(available, maxWidth), ViewGroup.LayoutParams.WRAP_CONTENT)
        window.setGravity(if (fromTop) Gravity.TOP or Gravity.END else if (sheet) Gravity.BOTTOM else Gravity.CENTER)
        if (fromTop) {
            val params = window.attributes
            params.y = context.resources.getDimensionPixelSize(R.dimen.topbar_height)
            window.attributes = params
        }
        if (Build.VERSION.SDK_INT >= 31) {
            // Blur what is behind the dialog, where the device allows it.
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val params = window.attributes
            params.blurBehindRadius = Math.round(context.resources.displayMetrics.density * 16)
            window.attributes = params
        }
    }

    companion object {
        /** A centred alert: icon, title, message and up to two buttons. */
        @JvmStatic
        fun alert(c: Context): GlassDialog = GlassDialog(c, false)

        /** A list of actions at the bottom of the screen, with a Cancel button. */
        @JvmStatic
        fun sheet(c: Context): GlassDialog = GlassDialog(c, true)

        private fun setText(view: TextView, text: CharSequence?) {
            val has = !text.isNullOrEmpty()
            view.text = if (has) text else ""
            view.visibility = if (has) View.VISIBLE else View.GONE
        }
    }
}
