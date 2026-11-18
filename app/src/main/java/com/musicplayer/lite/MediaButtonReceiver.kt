package com.musicplayer.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.KeyEvent

/**
 * Receives headset, Bluetooth and steering-wheel media keys while the player is not
 * running, and starts it. While the player runs, its MediaSession gets the keys directly.
 */
class MediaButtonReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null || Intent.ACTION_MEDIA_BUTTON != intent.action) return
        val key = keyEventOf(intent)
        if (key == null || key.action != KeyEvent.ACTION_DOWN) return
        val start = Intent(context, PlaybackService::class.java)
            .setAction(PlaybackService.ACTION_MEDIA_BUTTON)
            .putExtra(Intent.EXTRA_KEY_EVENT, key)
        try {
            context.startForegroundService(start)
        } catch (ignored: RuntimeException) {
            // The system refused a background start; nothing sensible to do.
        }
    }

    companion object {
        @JvmStatic
        @Suppress("DEPRECATION")
        fun keyEventOf(intent: Intent): KeyEvent? =
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            else intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
    }
}
