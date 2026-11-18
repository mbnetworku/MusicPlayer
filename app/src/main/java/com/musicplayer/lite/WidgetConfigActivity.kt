package com.musicplayer.lite

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RadioGroup

/**
 * Shown when a widget is added, and again from the widget's settings: the widget's look is
 * Follow my device, Light or Dark. Leaving without saving cancels adding the widget.
 */
class WidgetConfigActivity : BoundActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setResult(RESULT_CANCELED)
        val extras = intent?.extras
        if (extras != null) {
            widgetId = extras.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        }
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContentView(R.layout.activity_widget_config)
        prepareWindow()
        val prefs = Prefs.get(this)
        val group = findViewById<RadioGroup>(R.id.widget_style)
        val style = prefs.widgetStyle(widgetId)
        group.check(
            when (style) {
                Appearance.LIGHT -> R.id.widget_light
                Appearance.DARK -> R.id.widget_dark
                else -> R.id.widget_follow
            }
        )
        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<View>(R.id.widget_save).setOnClickListener {
            val id = group.checkedRadioButtonId
            prefs.setWidgetStyle(
                widgetId,
                when (id) {
                    R.id.widget_light -> Appearance.LIGHT
                    R.id.widget_dark -> Appearance.DARK
                    else -> Appearance.FOLLOW_DEVICE
                }
            )
            AppWidgetManager.getInstance(this).updateAppWidget(widgetId, PlayerWidget.build(this, widgetId))
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            finish()
        }
    }
}
