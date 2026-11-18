package com.musicplayer.lite

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Walks every readable storage volume (internal, SD card, USB drives) for audio
 * files that MediaStore does not know yet and asks the system scanner to index them.
 */
object StorageScanner {

    fun interface Callback {
        /** @param requested number of new files handed to the system scanner */
        fun onDone(requested: Int)
    }

    private val EXTENSIONS = hashSetOf(
        "mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "amr", "mka", "mid", "midi",
    )
    private const val MAX_DEPTH = 12
    private const val MAX_FILES = 50000
    /** Entries (files and folders) looked at in one scan, so a huge or looping tree cannot keep it busy for ever. */
    private const val MAX_VISITED = 300000
    /** How long to wait for the system scanner before the scan is reported as done anyway. */
    const val SCAN_TIMEOUT_MS = 120_000L

    @JvmStatic
    fun scan(context: Context, known: Set<String>, cb: Callback) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val finished = AtomicBoolean()   // the caller is told once, by whoever comes first
        Thread({
            val found = ArrayList<String>()
            val visited = intArrayOf(0)
            for (root in roots(app)) walk(root, 0, known, found, visited)
            if (found.isEmpty()) {
                finish(finished, main, cb, 0)
                return@Thread
            }
            val left = AtomicInteger(found.size)
            MediaScannerConnection.scanFile(app, found.toTypedArray(), null) { _, _ ->
                if (left.decrementAndGet() == 0) finish(finished, main, cb, found.size)
            }
            // If the system scanner never answers for some file, the scan must not stay "busy" for ever.
            main.postDelayed({
                if (!finished.get()) Diag.count(Diag.SCAN_STOPPED)
                finish(finished, main, cb, found.size)
            }, SCAN_TIMEOUT_MS)
        }, "storage-scan").start()
    }

    @JvmStatic
    private fun finish(finished: AtomicBoolean, main: Handler, cb: Callback, requested: Int) {
        if (finished.compareAndSet(false, true)) main.post { cb.onDone(requested) }
    }

    @Suppress("DEPRECATION")
    private fun roots(app: Context): Set<File> {
        val roots = LinkedHashSet<File>()
        addIfReadable(roots, Environment.getExternalStorageDirectory())
        val appDirs = app.getExternalFilesDirs(null)
        if (appDirs != null) {
            for (f in appDirs) {
                if (f == null) continue
                val p = f.absolutePath
                val i = p.indexOf("/Android/data")
                if (i > 0) addIfReadable(roots, File(p.substring(0, i)))
            }
        }
        val volumes = File("/storage").listFiles()
        if (volumes != null) {
            for (v in volumes) {
                val n = v.name
                if (n != "emulated" && n != "self") addIfReadable(roots, v)
            }
        }
        // Head units that mount USB drives under /mnt.
        for (base in arrayOf("/mnt/usb_storage", "/mnt/media_rw")) {
            File(base).listFiles()?.forEach { addIfReadable(roots, it) }
        }
        return roots
    }

    private fun addIfReadable(roots: MutableSet<File>, f: File?) {
        if (f != null && f.isDirectory && f.canRead()) roots.add(f)
    }

    private fun walk(dir: File, depth: Int, known: Set<String>, out: MutableList<String>, visited: IntArray) {
        if (depth > MAX_DEPTH || out.size >= MAX_FILES || visited[0] >= MAX_VISITED) return
        val kids = dir.listFiles() ?: return
        for (f in kids) {
            if (f.name == ".nomedia") return // the owner asked for this folder to be skipped
        }
        for (f in kids) {
            if (++visited[0] > MAX_VISITED) return
            val name = f.name
            if (name.startsWith(".")) continue
            if (f.isDirectory) {
                if (depth == 0 && name == "Android") continue
                walk(f, depth + 1, known, out, visited)
            } else {
                val dot = name.lastIndexOf('.')
                if (dot > 0 && EXTENSIONS.contains(name.substring(dot + 1).lowercase(Locale.ROOT))) {
                    val p = f.absolutePath
                    if (!known.contains(p)) out.add(p)
                }
            }
        }
    }
}
