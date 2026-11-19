package com.musicplayer.lite

import android.annotation.SuppressLint
import java.util.Collections
import java.util.Locale
import java.util.regex.Pattern

/**
 * Directory tree built from the paths of all indexed tracks. Only folders that
 * contain music (directly or deeper) exist in the tree.
 */
object FolderTree {
    private const val SEP = " › "

    class Node(
        @JvmField val path: String,
        @JvmField val name: String,
        @JvmField val parent: Node?,
    ) {
        @JvmField val children: MutableList<Node> = ArrayList()
        @JvmField val tracks: MutableList<Track> = ArrayList()
        /** Number of tracks in this folder and everything below it. */
        @JvmField var total = 0
    }

    /** A sub-folder as shown in a list: single-child chains are collapsed into one row. */
    class Entry(@JvmField val node: Node, @JvmField val label: String)

    @JvmStatic
    fun build(all: List<Track>): Node {
        val root = Node("", "", null)
        val map = HashMap<String, Node>()
        map[""] = root
        for (t in all) {
            ensure(map, t.dir).tracks.add(t)
        }
        finish(root)
        return root
    }

    private fun ensure(map: MutableMap<String, Node>, dir: String): Node {
        map[dir]?.let { return it }
        val slash = dir.lastIndexOf('/')
        val parentPath = if (slash <= 0) "" else dir.substring(0, slash)
        val name = if (slash >= 0) dir.substring(slash + 1) else dir
        val parent = ensure(map, parentPath)
        val n = Node(dir, name, parent)
        parent.children.add(n)
        map[dir] = n
        return n
    }

    private val BY_NAME = Comparator<Node> { a, b -> natural(a.name, b.name) }
    private val BY_FILE = Comparator<Track> { a, b -> natural(a.fileName, b.fileName) }

    private fun finish(n: Node) {
        var sum = n.tracks.size
        for (c in n.children) {
            finish(c)
            sum += c.total
        }
        n.total = sum
        Collections.sort(n.children, BY_NAME)
        Collections.sort(n.tracks, BY_FILE)
    }

    /** First folder that actually branches or holds tracks: skips "/storage/emulated" style prefixes. */
    @JvmStatic
    fun visibleRoot(root: Node): Node {
        var n = root
        while (n.tracks.isEmpty() && n.children.size == 1) n = n.children[0]
        return n
    }

    /**
     * The folder shown one level above `n`, skipping the single-child chains that
     * [entries] collapses. Null when `n` is already the top.
     */
    @JvmStatic
    fun parentInView(n: Node, visibleRoot: Node?): Node? {
        if (n === visibleRoot) return null
        var p = n.parent ?: return null
        while (p !== visibleRoot && p.parent != null && p.tracks.isEmpty() && p.children.size == 1) {
            p = p.parent!!
        }
        return p
    }

    @JvmStatic
    fun entries(n: Node): List<Entry> {
        val out = ArrayList<Entry>(n.children.size)
        for (c in n.children) {
            var cur = c
            var label = step("", cur)
            while (cur.tracks.isEmpty() && cur.children.size == 1) {
                cur = cur.children[0]
                label = step(label, cur)
            }
            out.add(Entry(cur, label))
        }
        return numberSameNames(out)
    }

    /**
     * Two drives with the same name (a car stereo with two USB drives shows "USB drive" twice)
     * are told apart by a number: "USB drive 1" and "USB drive 2".
     */
    private fun numberSameNames(entries: List<Entry>): List<Entry> {
        val counts = HashMap<String, Int>()
        for (e in entries) counts[e.label] = (counts[e.label] ?: 0) + 1
        if (counts.values.none { it > 1 }) return entries
        val next = HashMap<String, Int>()
        return entries.map { e ->
            if ((counts[e.label] ?: 0) < 2) {
                e
            } else {
                val n = (next[e.label] ?: 0) + 1
                next[e.label] = n
                Entry(e.node, e.label + " " + n)
            }
        }
    }

    /** "Internal storage › Music › Rock". */
    @JvmStatic
    fun breadcrumb(n: Node): String {
        val chain = ArrayList<Node>()
        var c: Node? = n
        while (c != null && c.parent != null) {
            chain.add(c)
            c = c.parent
        }
        chain.reverse()
        var label = ""
        for (x in chain) label = step(label, x)
        return label
    }

    private fun step(label: String, n: Node): String {
        val f = friendly(n.path)
        if (f != null) return f
        return if (label.isEmpty()) n.name else label + SEP + n.name
    }

    /** All tracks in this folder, then in its sub-folders, in display order. */
    @JvmStatic
    fun flatten(n: Node): List<Track> {
        val out = ArrayList<Track>(n.total)
        collect(n, out)
        return out
    }

    private fun collect(n: Node, out: MutableList<Track>) {
        out.addAll(n.tracks)
        for (c in n.children) collect(c, out)
    }

    @JvmStatic
    fun find(root: Node, path: String?): Node? {
        if (path.isNullOrEmpty()) return null
        var n: Node = root
        outer@ while (n.path != path) {
            for (c in n.children) {
                if (path == c.path || path.startsWith(c.path + "/")) {
                    n = c
                    continue@outer
                }
            }
            return null
        }
        return n
    }

    @JvmStatic
    fun countFolders(n: Node): Int {
        var c = if (n.tracks.isEmpty()) 0 else 1
        for (ch in n.children) c += countFolders(ch)
        return c
    }

    // ---- storage volume names ------------------------------------------------

    private val VOLUME_ID: Pattern = Pattern.compile("^/(?:storage|mnt/media_rw)/([0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})$")
    private val USB_ROOT: Pattern =
        Pattern.compile("(?i)^/(?:storage|mnt)/(?:usb[^/]*|udisk[^/]*|usb_storage/[^/]+(?:/udisk[^/]*)?)$")

    /** A readable name when `path` is the root of a storage volume, otherwise null. */
    @JvmStatic
    @SuppressLint("SdCardPath")
    fun friendly(path: String): String? {
        when (path) {
            "/storage/emulated/0", "/storage/self/primary", "/storage/sdcard0",
            "/mnt/shell/emulated/0", "/mnt/sdcard", "/sdcard",
            -> return "Internal storage"
            "/storage/sdcard1", "/storage/extSdCard", "/storage/external_sd",
            "/mnt/extSdCard", "/mnt/external_sd", "/mnt/sdcard2",
            -> return "SD card"
        }
        val m = VOLUME_ID.matcher(path)
        if (m.matches()) return "SD card or USB (" + m.group(1)!!.uppercase(Locale.ROOT) + ")"
        if (USB_ROOT.matcher(path).matches()) return "USB drive"
        return null
    }

    // ---- natural ordering ("Track 2" before "Track 10") -----------------------

    @JvmStatic
    fun natural(a: String, b: String): Int {
        var i = 0
        var j = 0
        val la = a.length
        val lb = b.length
        while (i < la && j < lb) {
            val ca = a[i]
            val cb = b[j]
            if (Character.isDigit(ca) && Character.isDigit(cb)) {
                var si = i
                var sj = j
                while (i < la && Character.isDigit(a[i])) i++
                while (j < lb && Character.isDigit(b[j])) j++
                while (si < i - 1 && a[si] == '0') si++
                while (sj < j - 1 && b[sj] == '0') sj++
                val lenA = i - si
                val lenB = j - sj
                if (lenA != lenB) return if (lenA < lenB) -1 else 1
                for (k in 0 until lenA) {
                    val x = a[si + k]
                    val y = b[sj + k]
                    if (x != y) return if (x < y) -1 else 1
                }
            } else {
                val x = Character.toLowerCase(ca)
                val y = Character.toLowerCase(cb)
                if (x != y) return if (x < y) -1 else 1
                i++
                j++
            }
        }
        return Integer.compare(la - i, lb - j)
    }
}
