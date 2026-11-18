package com.musicplayer.lite

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Looks for a newer version on GitHub Releases, downloads it, checks it and hands it to
 * Android's installer. One instance lives for the whole process, so a download keeps going
 * while the Settings screen is closed and reopened.
 *
 * The state is only changed on the main thread. Network work happens on a background thread.
 */
class Updater(private val app: Context, private val config: Config) {
    enum class State {
        IDLE, CHECKING, UP_TO_DATE, NONE_PUBLISHED, AVAILABLE,
        DOWNLOADING, VERIFYING, READY, NEEDS_PERMISSION, INSTALLING, ERROR
    }

    fun interface Listener {
        fun onUpdaterChanged()
    }

    fun interface Verifier {
        /** 0 when the file is fine, otherwise a string resource explaining the problem. */
        fun check(c: Context, apk: File, installedVersion: String?): Int
    }

    fun interface Committer {
        @Throws(IOException::class)
        fun commit(c: Context, apk: File)
    }

    /** Where to look and how; tests point it at a local server. */
    class Config(
        @JvmField val apiBase: String,
        @JvmField val repo: String,
        @JvmField val allowInsecure: Boolean,
        @JvmField val dir: File,
        @JvmField val currentVersion: String?,
        @JvmField val verifier: Verifier,
        @JvmField val committer: Committer,
    )

    private val prefs: Prefs = Prefs.get(app)
    private val currentVersion: String = config.currentVersion ?: installedVersion(app)
    private val userAgent: String = "MusicPlayer/$currentVersion"
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val listeners = ArrayList<Listener>()
    private val cancel = AtomicBoolean()

    private var state = State.IDLE
    private var release: Release? = null
    private var percent = 0
    private var errorRes = 0
    private var errorDetail = ""
    private var apk: File? = null

    init {
        restoreRemembered()
    }

    /** A newer release found on an earlier run is shown again straight away, even offline. */
    private fun restoreRemembered() {
        val json = prefs.cachedReleaseJson() ?: return
        try {
            val r = Release.parse(json)
            if (Release.isNewer(r.version, currentVersion)) {
                release = r
                state = State.AVAILABLE
            }
        } catch (ignored: JSONException) {
            // A damaged remembered answer is simply forgotten.
        } catch (ignored: Release.ParseException) {
            // A damaged remembered answer is simply forgotten.
        }
    }

    // ---- what the screens read ----------------------------------------------------------------

    fun state(): State = state

    /** The newest release we know of, which may be the one already installed. */
    fun release(): Release? = release

    /** The newest release, only when it is newer than what is installed; otherwise null. */
    fun newerRelease(): Release? {
        val r = release
        return if (r != null && Release.isNewer(r.version, currentVersion)) r else null
    }

    fun currentVersion(): String = currentVersion

    fun percent(): Int = percent

    /** A string resource describing the last error (valid while the state is ERROR). */
    fun errorRes(): Int = errorRes

    fun errorDetail(): String = errorDetail

    fun lastCheck(): Long = prefs.lastUpdateCheck()

    fun busy(): Boolean =
        state == State.CHECKING || state == State.DOWNLOADING || state == State.VERIFYING || state == State.INSTALLING

    /** Everything the Settings screen shows about updates, captured at one moment. */
    class Status(
        @JvmField val state: State,
        @JvmField val release: Release?,
        @JvmField val currentVersion: String,
        @JvmField val percent: Int,
        @JvmField val errorRes: Int,
        @JvmField val errorDetail: String,
        @JvmField val lastCheck: Long,
    )

    fun status(): Status = Status(state, release, currentVersion, percent, errorRes, errorDetail, lastCheck())

    fun addListener(l: Listener) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    // ---- checking ---------------------------------------------------------------------------------

    /** Checks at most once a day, and only if the user has not turned automatic checks off. */
    fun autoCheckIfDue() {
        if (!prefs.autoUpdateCheck() || busy()) return
        val now = System.currentTimeMillis()
        if (now - prefs.lastUpdateCheck() < DAY_MS) return
        if (now - prefs.lastUpdateAttempt() < HOUR_MS) return
        check(true)
    }

    /** Asks GitHub for the newest release. An automatic check stays silent when it fails. */
    fun check(automatic: Boolean) {
        if (busy()) return
        val before = state
        setState(State.CHECKING)
        io.execute {
            val now = System.currentTimeMillis()
            try {
                val r = ReleaseApi.fetchLatest(config.apiBase, config.repo, userAgent, config.allowInsecure)
                main.post {
                    prefs.saveUpdateCheck(now, r.raw)
                    release = r
                    setState(if (Release.isNewer(r.version, currentVersion)) State.AVAILABLE else State.UP_TO_DATE)
                }
            } catch (e: ReleaseApi.ApiException) {
                main.post {
                    prefs.saveUpdateAttempt(now)
                    if (e.kind == ReleaseApi.ApiException.NOT_FOUND) {
                        release = null
                        prefs.saveUpdateCheck(now, null)
                        setState(State.NONE_PUBLISHED)
                    } else if (automatic) {
                        setState(if (before == State.CHECKING) State.IDLE else before)
                    } else {
                        fail(errorFor(e.kind), e.message)
                    }
                }
            }
        }
    }

    // ---- downloading ------------------------------------------------------------------------------

    fun download() {
        val r = release
        if (r == null || busy()) return
        cancel.set(false)
        percent = 0
        setState(State.DOWNLOADING)
        io.execute {
            val part = File(config.dir, "download.part")
            val dest = File(config.dir, "MusicPlayer-" + r.version + ".apk")
            try {
                if (!config.dir.isDirectory && !config.dir.mkdirs()) {
                    throw ReleaseApi.ApiException(ReleaseApi.ApiException.NETWORK, "no folder for the download")
                }
                deleteOldDownloads()
                val actual = ReleaseApi.download(
                    r.apkUrl, part, r.apkSize, { done, total -> postProgress(done, total) },
                    cancel, userAgent, config.allowInsecure,
                )
                var expected = r.sha256
                if (expected == null && r.sha256Url != null) {
                    expected = firstWord(ReleaseApi.fetchText(r.sha256Url, "text/plain", userAgent, config.allowInsecure, false))
                }
                if (expected != null && !expected.equals(actual, ignoreCase = true)) {
                    throw ReleaseApi.ApiException(ReleaseApi.ApiException.CHECKSUM, "checksum differs")
                }
                if (!part.renameTo(dest)) {
                    throw ReleaseApi.ApiException(ReleaseApi.ApiException.NETWORK, "could not save the file")
                }
                main.post { setState(State.VERIFYING) }
                val problem = config.verifier.check(app, dest, currentVersion)
                if (problem != 0) {
                    dest.delete()
                    main.post { fail(problem, "") }
                    return@execute
                }
                main.post {
                    apk = dest
                    setState(State.READY)
                }
            } catch (e: ReleaseApi.ApiException) {
                part.delete()
                main.post {
                    if (e.kind == ReleaseApi.ApiException.CANCELLED) setState(State.AVAILABLE)
                    else fail(errorFor(e.kind), e.message)
                }
            }
        }
    }

    fun cancelDownload() {
        cancel.set(true)
    }

    private fun postProgress(done: Long, total: Long) {
        val p = if (total > 0) minOf(100L, done * 100 / total).toInt() else 0
        main.post {
            if (state == State.DOWNLOADING && p != percent) {
                percent = p
                notifyListeners()
            }
        }
    }

    private fun deleteOldDownloads() {
        val old = config.dir.listFiles() ?: return
        for (f in old) {
            if (f.name.endsWith(".apk") || f.name.endsWith(".part")) f.delete()
        }
    }

    fun install(a: Activity) {
        val file = apk
        if (file == null || (state != State.READY && state != State.NEEDS_PERMISSION)) return
        if (!canInstall(a)) {
            setState(State.NEEDS_PERMISSION)
            return
        }
        setState(State.INSTALLING)
        io.execute {
            try {
                config.committer.commit(app, file)
            } catch (e: IOException) {
                main.post { fail(R.string.upd_err_install, e.message.toString()) }
            }
        }
    }

    /** Called by [InstallReceiver] with Android's verdict. */
    fun onInstallResult(status: Int, message: String?) {
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                apk = null
                prefs.saveUpdateCheck(prefs.lastUpdateCheck(), null)
                release = null
                setState(State.IDLE)
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> setState(State.READY) // the user said no; they can try again
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> fail(R.string.upd_err_signature, message.toString())
            else -> fail(R.string.upd_err_install, message.toString())
        }
    }

    // ---- state ---------------------------------------------------------------------------------------------

    private fun errorFor(kind: Int): Int = when (kind) {
        ReleaseApi.ApiException.RATE_LIMIT -> R.string.upd_err_limit
        ReleaseApi.ApiException.BAD_RESPONSE -> R.string.upd_err_response
        ReleaseApi.ApiException.NO_FILE -> R.string.upd_err_no_file
        ReleaseApi.ApiException.INSECURE -> R.string.upd_err_insecure
        ReleaseApi.ApiException.CHECKSUM -> R.string.upd_err_checksum
        ReleaseApi.ApiException.SPACE -> R.string.upd_err_space
        else -> R.string.upd_err_network
    }

    private fun fail(res: Int, detail: String?) {
        errorRes = res
        errorDetail = detail ?: ""
        setState(State.ERROR)
    }

    private fun setState(s: State) {
        state = s
        notifyListeners()
    }

    private fun notifyListeners() {
        for (l in ArrayList(listeners)) l.onUpdaterChanged()
    }

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000
        private const val HOUR_MS = 60L * 60 * 1000

        // Holds the application context only, so it cannot leak an Activity.
        @SuppressLint("StaticFieldLeak")
        private var instance: Updater? = null

        @JvmStatic
        @Synchronized
        fun get(c: Context): Updater {
            var u = instance
            if (u == null) {
                val app = c.applicationContext
                u = Updater(app, defaultConfig(app))
                instance = u
            }
            return u
        }

        /** Lets tests use a differently configured updater. */
        @JvmStatic
        @Synchronized
        fun replaceForTests(updater: Updater?) {
            instance = updater
        }

        @JvmStatic
        fun defaultConfig(app: Context): Config = Config(
            "https://api.github.com", app.getString(R.string.update_repo), false,
            File(app.cacheDir, "updates"), null,
            { c, apk, v -> ApkVerifier.check(c, apk, v) },
            { c, apk -> UpdateInstaller.commit(c, apk) },
        )

        private fun installedVersion(c: Context): String =
            try {
                val info = c.packageManager.getPackageInfo(c.packageName, 0)
                info.versionName ?: "0"
            } catch (e: PackageManager.NameNotFoundException) {
                "0"
            }

        private fun firstWord(text: String): String {
            val t = text.trim()
            val space = t.indexOf(' ')
            return (if (space < 0) t else t.substring(0, space)).lowercase(Locale.ROOT)
        }

        // ---- installing -----------------------------------------------------------------------------------

        /** Android needs the user's one-time permission before an app may install packages. */
        @JvmStatic
        fun canInstall(c: Context): Boolean = c.packageManager.canRequestPackageInstalls()

        @JvmStatic
        fun openInstallPermissionSettings(a: Activity) {
            a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
        }
    }
}
