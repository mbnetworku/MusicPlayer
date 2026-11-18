package com.musicplayer.lite

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * A short vibration when a button or row is tapped, if the user has it switched on in Settings.
 * It uses the view's own touch feedback, so it needs no permission and also follows Android's
 * "Touch feedback" setting.
 */
object Haptics {
    @JvmStatic
    fun tap(v: View?) {
        if (v == null || !Prefs.get(v.context).vibrate()) return
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
}
