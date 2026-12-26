package com.musicplayer.lite

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The other free apps by the same maker, listed in Settings.
 *
 * Nothing is downloaded by itself: the user taps an app, its newest file comes from that app's public GitHub page,
 * the file's name and signing certificate are checked, and Android asks before anything is installed.
 *
 * The state is read and changed on the main thread only; the network work runs on a thread of its own.
 */
object MoreApps {
    private const val OWNER = "https://github.com/mbnetworku/"
    private const val USER_AGENT = "MusicPlayer"
    private const val HOME_APP = "com.mb.appletvlauncher"
    private const val AIRPLAY_APP = "com.mb.airplayreceiver"
    private const val HOME_CERT = "af66ad5a3d3efe4f1d5d34395295569be49ff049ef2b89d3bf006935b9db3318"
    private const val CHECK_EVERY_MS = 5L * 60 * 1000
    private const val CANCEL_AFTER_MS = 800L   // a double tap must not start and stop a download at once

    /** One app. `cert` is the SHA-256 of the certificate its public files are signed with, `file` names the file for this device. */
    class App(
        val pkg: String, val name: String, val about: Int, val picture: Int, val repo: String, val cert: String,
        val file: () -> String,
    )

    /** What a tap on an app does now. */
    enum class State { GET, UPDATE, OPEN, LOADING, INSTALLING, PART_OF_HOME }

    /** Told on the main thread when the rows should show something new. */
    fun interface Listener {
        fun onMoreAppsChanged()
    }

    @JvmField
    val ALL: List<App> = listOf(
        App("com.younew.tv", "YouTV Plus", R.string.apps_youtv, R.drawable.more_youtv, "YouNew",
            "f1a8be92252fa84d70671b85b8c2ccb93998bdce7bed821a7801604eb11e9ebe") { youTvFile() },
        App("com.mbclone.tvfilemanager", "File Manager Plus", R.string.apps_files, R.drawable.more_files, "FileManagerPlus",
            "e10b89209f1c2271701dc03053597c35d7101502b43f201a780dd9ae437bca81") { "MBFileManagerTV.apk" },
        App(HOME_APP, "Apple TV Home", R.string.apps_home, R.drawable.more_home, "Apple-TV-launcher", HOME_CERT) {
            if (Build.VERSION.SDK_INT >= 29) "AppleTVHome.apk" else "AppleTVHome-Legacy.apk"
        },
        App(AIRPLAY_APP, "AirPlay TV", R.string.apps_airplay, R.drawable.more_airplay, "Apple-TV-launcher", HOME_CERT) { "AirPlayTV.apk" },
    )

    private val main = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<Listener>()
    private val latest = ConcurrentHashMap<String, String>()   // newest public version of each app, see refresh()
    private var checkedAt = 0L

    // The one download that can run at a time.
    private var loading: App? = null
    private var installing = false
    private var percent = 0
    private var startedAt = 0L
    private var cancel = AtomicBoolean()

    fun addListener(l: Listener) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    private fun changed() {
        for (l in ArrayList(listeners)) l.onMoreAppsChanged()
    }

    /** Picks the YouTV Plus file for this processor: about half the size of the file for all processors. */
    private fun youTvFile(): String = when (Build.SUPPORTED_ABIS.firstOrNull()) {
        "arm64-v8a" -> "YouTvPlus-arm64-v8a.apk"
        "armeabi-v7a" -> "YouTvPlus-armeabi-v7a.apk"
        else -> "YouTvPlus.apk"
    }

    // ---- what a row shows --------------------------------------------------------------------------

    fun state(c: Context, app: App): State {
        if (loading === app) return if (installing) State.INSTALLING else State.LOADING
        val have = version(c, app.pkg)
        if (have == null) {
            // The home screen app has AirPlay inside. Two receivers on one TV would show up twice on the phone.
            val inside = app.pkg == AIRPLAY_APP && version(c, HOME_APP) != null
            return if (inside) State.PART_OF_HOME else State.GET
        }
        val update = Release.isNewer(latest[app.pkg], have) && hasPublicKey(c, app)
        return if (update) State.UPDATE else State.OPEN
    }

    /** The text of the button at the end of a row. */
    fun action(c: Context, app: App): String = when (state(c, app)) {
        State.GET -> c.getString(R.string.apps_download)
        State.UPDATE -> c.getString(R.string.apps_update)
        State.OPEN -> c.getString(R.string.apps_have)
        State.LOADING -> c.getString(R.string.apps_percent, percent)
        State.INSTALLING -> "…"
        State.PART_OF_HOME -> c.getString(R.string.apps_inside)
    }

    /** The small text under the name: what the app does, or what is happening with it now. */
    fun line(c: Context, app: App): String = when (state(c, app)) {
        State.LOADING -> c.getString(R.string.apps_loading)
        State.INSTALLING -> c.getString(R.string.apps_installing)
        State.UPDATE -> c.getString(R.string.apps_new_version, latest[app.pkg], version(c, app.pkg))
        else -> c.getString(app.about)
    }

    /** Version of an installed app without endings like "-legacy", or null when it is not installed. */
    private fun version(c: Context, pkg: String): String? = try {
        (c.packageManager.getPackageInfo(pkg, 0).versionName ?: "").substringBefore('-')
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    /** False for a private test copy: Android would refuse the public file over it, so no update is offered. */
    private fun hasPublicKey(c: Context, app: App): Boolean = try {
        ApkVerifier.signers(c.packageManager.getPackageInfo(app.pkg, ApkVerifier.signerFlags())).contains(app.cert)
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    // ---- newest versions ---------------------------------------------------------------------------

    /**
     * Looks up the newest public version of the installed apps, at most every five minutes. Does nothing when
     * the user switched automatic update checks off.
     */
    fun refresh(c: Context) {
        val now = SystemClock.elapsedRealtime()
        if (!Prefs.get(c).autoUpdateCheck() || (checkedAt > 0 && now - checkedAt < CHECK_EVERY_MS)) return
        val installed = ALL.filter { version(c, it.pkg) != null }
        if (installed.isEmpty()) return
        checkedAt = now
        Thread {
            for (app in installed) newestVersion(app)?.let { latest[app.pkg] = it }
            main.post { changed() }
        }.start()
    }

    /** ".../releases/latest" answers with a redirect to ".../releases/tag/v1.2.3": this address holds the version. */
    private fun newestVersion(app: App): String? {
        var c: HttpURLConnection? = null
        try {
            c = URL("$OWNER${app.repo}/releases/latest").openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.requestMethod = "HEAD"
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            val target = c.getHeaderField("Location") ?: return null
            return target.substringAfter("/tag/", "").trimStart('v', 'V').ifBlank { null }
        } catch (ignored: IOException) {
            return null   // offline: the rows just say Open
        } finally {
            c?.disconnect()
        }
    }

    // ---- tap, download, install --------------------------------------------------------------------

    /** A tap on a row: downloads the app or stops the download. An installed app opens a small menu. */
    fun press(a: Activity, app: App) {
        when (state(a, app)) {
            State.GET -> get(a, app)
            State.UPDATE, State.OPEN -> installedMenu(a, app)
            State.LOADING -> if (SystemClock.elapsedRealtime() - startedAt > CANCEL_AFTER_MS) cancel.set(true)
            State.INSTALLING -> {}
            State.PART_OF_HOME -> say(a, a.getString(R.string.apps_airplay_inside))
        }
    }

    /** The menu of an installed app: Open, Update when there is one, and Uninstall. */
    private fun installedMenu(a: Activity, app: App) {
        val sheet = GlassDialog.sheet(a).title(app.name)
        if (state(a, app) == State.UPDATE) sheet.item(R.drawable.ic_system_update, R.string.apps_update) { get(a, app) }
        sheet.item(R.drawable.ic_play, R.string.apps_open) { open(a, app) }
        sheet.destructiveItem(R.drawable.ic_delete, R.string.apps_uninstall) { uninstall(a, app) }
        sheet.show()
    }

    /** Asks Android to remove an app. Android shows its own question first, so nothing is removed without the user's yes. */
    private fun uninstall(a: Activity, app: App) {
        try {
            a.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg)))
        } catch (ignored: RuntimeException) {
            say(a, a.getString(R.string.apps_not_removed, app.name))
        }
    }

    /** Starts a download, if none is running and this app may install apps (asked before the download, not after it). */
    private fun get(a: Activity, app: App) {
        val busy = loading
        when {
            busy != null -> say(a, a.getString(R.string.apps_wait, busy.name))
            !Updater.canInstall(a) -> Permissions.askForInstall(a) { Updater.openInstallPermissionSettings(a) }
            else -> download(a.applicationContext, app)
        }
    }

    private fun say(c: Context, text: String) {
        android.widget.Toast.makeText(c.applicationContext, text, android.widget.Toast.LENGTH_LONG).show()
    }

    /** Starts an installed app. */
    private fun open(a: Activity, app: App) {
        val pm = a.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(app.pkg) ?: pm.getLaunchIntentForPackage(app.pkg)
        try {
            a.startActivity(intent!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (ignored: RuntimeException) {
            say(a, a.getString(R.string.apps_not_opened, app.name))
        }
    }

    /** Downloads the newest file, checks it and hands it to Android's installer. */
    private fun download(c: Context, app: App) {
        val stop = AtomicBoolean()
        cancel = stop
        loading = app
        installing = false
        percent = 0
        startedAt = SystemClock.elapsedRealtime()
        changed()
        Thread {
            val dir = File(c.cacheDir, "more-apps")
            val file = File(dir, "app.apk")
            try {
                dir.mkdirs()
                val url = "$OWNER${app.repo}/releases/latest/download/${app.file()}"
                ReleaseApi.download(url, file, 0, { done, total -> progress(done, total) }, stop, USER_AGENT, false)
                if (!isGenuine(c, app, file)) {
                    finish(c, c.getString(R.string.apps_not_genuine, app.name))
                } else {
                    main.post {
                        installing = true
                        changed()
                    }
                    UpdateInstaller.commit(c, file, app.pkg, UpdateInstaller.ACTION_MORE_APP)
                }
            } catch (e: ReleaseApi.ApiException) {
                finish(
                    c,
                    when (e.kind) {
                        ReleaseApi.ApiException.CANCELLED -> null
                        ReleaseApi.ApiException.SPACE -> c.getString(R.string.upd_err_space)
                        else -> c.getString(R.string.apps_error, app.name)
                    },
                )
            } catch (e: IOException) {
                finish(c, c.getString(R.string.apps_not_installed, app.name))
            } finally {
                file.delete()   // Android keeps its own copy for the installer
            }
        }.start()
    }

    private fun progress(done: Long, total: Long) {
        val p = if (total > 0) minOf(100L, done * 100 / total).toInt() else 0
        if (p == percent) return
        main.post {
            percent = p
            changed()
        }
    }

    /** True only when the file is the expected app, signed with the maker's own certificate. */
    private fun isGenuine(c: Context, app: App, file: File): Boolean {
        val info = c.packageManager.getPackageArchiveInfo(file.absolutePath, ApkVerifier.signerFlags()) ?: return false
        return info.packageName == app.pkg && ApkVerifier.signers(info).contains(app.cert)
    }

    /** Called by [InstallReceiver] with Android's verdict. */
    fun onInstallResult(c: Context, status: Int) {
        val app = loading ?: return
        finish(
            c,
            when (status) {
                PackageInstaller.STATUS_SUCCESS -> c.getString(R.string.apps_installed, app.name)
                PackageInstaller.STATUS_FAILURE_ABORTED -> null   // the user said no
                PackageInstaller.STATUS_FAILURE_STORAGE -> c.getString(R.string.upd_err_space)
                else -> c.getString(R.string.apps_not_installed, app.name)
            },
        )
    }

    /** The download or install is over: the row goes back to normal, with a message when there is something to say. */
    private fun finish(c: Context, message: String?) {
        main.post {
            loading = null
            installing = false
            changed()
            if (message != null) say(c, message)
        }
    }
}
