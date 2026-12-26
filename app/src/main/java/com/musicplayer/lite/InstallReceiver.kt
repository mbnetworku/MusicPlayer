package com.musicplayer.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/** Receives the result of an install (an update, or one of the More apps): shows Android's question, or passes the result on. */
class InstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = confirmIntent(intent)
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(confirm)
                } catch (ignored: RuntimeException) {
                    report(context, intent, PackageInstaller.STATUS_FAILURE, "could not open the installer")
                }
            }
            return
        }
        report(context, intent, status, message)
    }

    /** Tells the part of the app that started the install. */
    private fun report(context: Context, intent: Intent, status: Int, message: String?) {
        if (intent.action == UpdateInstaller.ACTION_MORE_APP) MoreApps.onInstallResult(context.applicationContext, status)
        else Updater.get(context).onInstallResult(status, message)
    }

    private companion object {
        @Suppress("DEPRECATION")
        fun confirmIntent(intent: Intent): Intent? =
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else intent.getParcelableExtra(Intent.EXTRA_INTENT)
    }
}
