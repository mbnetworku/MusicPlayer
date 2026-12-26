package com.musicplayer.lite

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Looks after the SD cards and USB drives. A car radio does not really switch off with the car: it sleeps, and
 * a USB drive comes back some seconds after the screen. Android does not always tell the apps about that, so
 * this class looks for the drives itself: when the app is opened, when the screen goes on and when a drive is
 * announced, and then a few more times in the next minute.
 *
 * A drive that is there but has no songs in the list is helped in three steps: Android is asked to read the
 * drive again; Android is asked for each song file; and until that works the app lists the files by itself.
 *
 * Used from the main thread; the slow work runs on threads of its own.
 */
class Drives(private val app: Context, private val library: Library) {

    fun interface Listener {
        /** The drive at this path was taken out, or is about to be. Files on it must be let go. */
        fun onDriveGone(path: String)
    }

    private val main = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<Listener>()

    /** The drives that are there now, by name. */
    private var present: Map<String, File> = emptyMap()
    /** Every drive this app has met since it started, by name. */
    private val met = HashMap<String, File>()
    /** Since when each drive is there. */
    private val since = HashMap<String, Long>()
    /** The drives Android was already asked about, so it is asked once each time a drive comes. */
    private val asked = HashSet<String>()

    /** Which look of the series comes next; -1 when no series is running. */
    private var step = -1
    /** When the look that is still running began; 0 when none is. A broken drive can hold one up. */
    private var checkingSince = 0L
    private var ticket = 0
    private var needsAllFiles = false

    /** Looks once, and plans the next look. */
    private val again: Runnable = object : Runnable {
        override fun run() {
            check()
            if (step < WAITS_MS.size) {
                main.postDelayed(this, WAITS_MS[step++])
            } else {
                step = -1
                if (library.songs().isEmpty()) library.tellListeners()   // "looking" becomes "no music found"
            }
        }
    }

    private val refreshSoon = Runnable { library.refresh() }

    /** Hears about drives that come and go, and about the screen going on after the car was off. */
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val path = i.data?.path ?: ""
            when (i.action) {
                Intent.ACTION_SCREEN_ON -> if (Prefs.get(app).hadDrive()) look()
                Intent.ACTION_MEDIA_MOUNTED -> {
                    forget(path)
                    look()
                }
                Intent.ACTION_MEDIA_SCANNER_FINISHED -> library.refresh()
                else -> gone(path)
            }
        }
    }

    /** Starts listening. Called once, when the library is made; it goes on for as long as the app runs. */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")   // the flag is given wherever Android knows it
    fun watch() {
        val drives = IntentFilter()
        for (a in arrayOf(
            Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_SCANNER_FINISHED, Intent.ACTION_MEDIA_EJECT,
            Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_REMOVED, Intent.ACTION_MEDIA_BAD_REMOVAL,
        )) drives.addAction(a)
        drives.addDataScheme("file")
        for (f in arrayOf(drives, IntentFilter(Intent.ACTION_SCREEN_ON))) {
            // Exported: on some radios other system apps send these. All a message can do is start a look.
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED)
            else app.registerReceiver(receiver, f)
        }
    }

    /** Asks to be told when a drive goes away. */
    fun addListener(l: Listener) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    /** Stops telling this listener. */
    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    // ---- looking ------------------------------------------------------------------------------------

    /** Looks for drives now, and again a few times in the next minute. */
    fun look() {
        main.removeCallbacks(again)
        step = 0
        library.refreshIfOlder(STALE_MS)
        again.run()
    }

    /** The user pressed Scan: Android is asked again about every drive, also about one it was asked about before. */
    fun lookAgain() {
        asked.clear()
        look()
    }

    /** True while it is still worth waiting for a drive on this device. */
    fun isLooking(): Boolean = step >= 0 && Prefs.get(app).hadDrive()

    /** Finds out on another thread which drives there are. */
    private fun check() {
        val now = SystemClock.elapsedRealtime()
        if (checkingSince != 0L && now - checkingSince < CHECK_LIMIT_MS) return
        checkingSince = now
        val mine = ++ticket
        Thread({
            val drives = StorageScanner.drives(app)
            main.post {
                if (mine == ticket) {
                    checkingSince = 0
                    found(drives)
                }
            }
        }, "drives").start()
    }

    /** The answer of [check]: loads the list again when the drives are not the same as before. */
    private fun found(drives: List<File>) {
        val now = SystemClock.elapsedRealtime()
        val before = present
        val fresh = LinkedHashMap<String, File>()
        for (d in drives) fresh.putIfAbsent(nameOf(d.path), d)
        present = fresh
        met.putAll(fresh)
        since.keys.retainAll(fresh.keys)
        for (name in fresh.keys) if (!since.containsKey(name)) since[name] = now
        asked.retainAll { it.substringBefore(' ') in fresh.keys }
        if (fresh.isNotEmpty()) Prefs.get(app).setHadDrive()
        if (fresh.keys != before.keys || (fresh.isNotEmpty() && library.isLoaded() && library.songs().isEmpty())) {
            library.refreshThen { helpSilentDrives() }
        } else {
            helpSilentDrives()
        }
    }

    /** A drive that has been there for a while without any song in the list: ask Android about it. */
    private fun helpSilentDrives() {
        if (!library.isLoaded() || !Library.hasPermission(app)) return
        val now = SystemClock.elapsedRealtime()
        for ((name, root) in present) {
            if (library.hasSongsOn(root) || now - (since[name] ?: now) < QUIET_MS) continue
            if (asked.add(name + " " + Permissions.hasAllFiles())) ask(root)
        }
    }

    /** Asks Android to read the drive again; if that brings no songs, or no answer, the app reads it. */
    private fun ask(root: File) {
        val answered = AtomicBoolean()
        val next = Runnable {
            if (answered.compareAndSet(false, true)) library.refreshThen {
                if (present.containsKey(nameOf(root.path)) && !library.hasSongsOn(root)) {
                    Thread({ readByApp(root) }, "drive-read").start()
                }
            }
        }
        Thread({
            StorageScanner.wake(app, root)
            main.post(next)
        }, "drive-ask").start()
        main.postDelayed(next, ASK_LIMIT_MS)
    }

    /** Lists the song files of a drive without Android's help, first by name and then with their titles. */
    private fun readByApp(root: File) {
        val files = StorageScanner.files(root)
        if (files.isEmpty()) {
            if (Permissions.allFilesNeeded() && !Permissions.hasAllFiles()) main.post { offerAllFiles() }
            return
        }
        library.setOwnFiles(root, files.map { DriveReader.byName(app, File(it)) })
        // Android's own entries are better (they have covers and albums), so it is asked for each file too.
        val left = CountDownLatch(files.size)
        MediaScannerConnection.scanFile(app, files.toTypedArray(), null) { _, _ -> left.countDown() }
        left.await(ASK_LIMIT_MS, TimeUnit.MILLISECONDS)
        main.post {
            library.refreshThen {
                val rest = files.filter { library.byPath(it)?.isFile() != false }
                if (rest.isNotEmpty()) {
                    Thread({ library.setOwnFiles(root, DriveReader.withTitles(app, rest) { isPresent(root) }) }, "drive-titles").start()
                }
            }
        }
    }

    /** Android hides the files of the drive from the app: the library screen may offer the permission for it. */
    private fun offerAllFiles() {
        if (library.songs().isNotEmpty()) return
        needsAllFiles = true
        library.tellListeners()
    }

    /** True once when "All files access" may bring the songs of a drive. */
    fun takeAllFilesHint(): Boolean {
        val hint = needsAllFiles
        needsAllFiles = false
        return hint
    }

    // ---- drives that go away ------------------------------------------------------------------------

    /** A drive is going: whoever reads from it stops, and its songs leave the list. */
    private fun gone(path: String) {
        if (path.isNotEmpty()) for (l in ArrayList(listeners)) l.onDriveGone(path)
        forget(path)
        main.removeCallbacks(refreshSoon)
        main.postDelayed(refreshSoon, GONE_PAUSE_MS)
    }

    /** Forgets what is known about a drive, so it counts as new when it is found again. */
    private fun forget(path: String) {
        val name = nameOf(path)
        present = present - name
        since.remove(name)
        asked.removeAll { it.substringBefore(' ') == name }
    }

    /** Whether Android still has this drive. */
    private fun isPresent(root: File): Boolean {
        val state = Environment.getExternalStorageState(root)
        if (state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY) return true
        return state == Environment.MEDIA_UNKNOWN && root.isDirectory   // a path that only this radio knows
    }

    /** True when the song is on a drive that was there before and is not there now. */
    fun isGone(t: Track): Boolean = met.values.any { isOn(t.dir, it) && !isPresent(it) }

    // ---- for Settings -------------------------------------------------------------------------------

    /** One line for each drive: its name, how many songs it has, and who found them. */
    fun summary(): String {
        if (present.isEmpty()) return if (Prefs.get(app).hadDrive()) app.getString(R.string.diag_no_drive) else ""
        return present.entries.joinToString("\n") { (name, root) ->
            val songs = library.tracks().filter { isOn(it.dir, root) }
            val own = songs.any { it.isFile() }
            app.getString(if (own) R.string.diag_drive_own else R.string.diag_drive, name, songs.size)
        }
    }

    companion object {
        /** The pauses between the looks of one series: about a minute in all. */
        private val WAITS_MS = longArrayOf(2000, 3000, 4000, 6000, 10_000, 15_000, 20_000)
        /** How long a new drive may be silent before Android is asked about it. */
        const val QUIET_MS = 6000L
        /** How long to wait for Android's answer before the app reads the drive itself. */
        const val ASK_LIMIT_MS = 20_000L
        /** A look that takes longer than this is hanging on a broken drive; the next one does not wait for it. */
        private const val CHECK_LIMIT_MS = 10_000L
        /** A list older than this is loaded again when the app is opened. */
        private const val STALE_MS = 20_000L
        private const val GONE_PAUSE_MS = 800L

        /** The name of a drive, the same under every path it can have: /storage/ABCD-1234 is "ABCD-1234". */
        @JvmStatic
        fun nameOf(path: String): String = path.trimEnd('/').substringAfterLast('/').uppercase(Locale.ROOT)

        /** True when the folder [dir] is on the drive at [root], also when the drive is seen through another path. */
        @JvmStatic
        fun isOn(dir: String, root: File): Boolean {
            if (dir == root.path || dir.startsWith(root.path + "/")) return true
            return Library.belowMounts(dir).substringBefore('/').equals(root.name, ignoreCase = true)
        }
    }
}
