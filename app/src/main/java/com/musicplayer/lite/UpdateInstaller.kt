package com.musicplayer.lite

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** Hands a verified APK to Android's package installer. Android then asks the user to confirm. */
object UpdateInstaller {
    const val ACTION_RESULT = "com.musicplayer.lite.INSTALL_RESULT"

    /** Copies `apk` into an install session for this app and commits it. */
    @JvmStatic
    @Throws(IOException::class)
    fun commit(c: Context, apk: File) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(c.packageName) // this session can only update this app
        params.setSize(apk.length())
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                FileInputStream(apk).use { input ->
                    session.openWrite("music-player.apk", 0, apk.length()).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                        session.fsync(out)
                    }
                }
                val result = Intent(c, InstallReceiver::class.java).setAction(ACTION_RESULT)
                // Android adds the install status to this intent, so it has to be mutable.
                var flags = PendingIntent.FLAG_UPDATE_CURRENT
                if (Build.VERSION.SDK_INT >= 31) flags = flags or PendingIntent.FLAG_MUTABLE
                session.commit(PendingIntent.getBroadcast(c, id, result, flags).intentSender)
            }
        } catch (e: IOException) {
            installer.abandonSession(id)
            throw e
        } catch (e: RuntimeException) {
            installer.abandonSession(id)
            throw IOException(e)
        }
    }
}
