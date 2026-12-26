package com.musicplayer.lite

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import java.io.File
import java.text.Collator
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Every audio file on the device, read from MediaStore. The index is built on a
 * background thread and swapped in on the main thread, where it is read.
 */
class Library private constructor(private val app: Context) {

    /** An album or an artist. */
    class Group(@JvmField val key: String, @JvmField val name: String) {
        @JvmField var subtitle: String = ""
        @JvmField val tracks: MutableList<Track> = ArrayList()

        fun artTrack(): Track? = if (tracks.isEmpty()) null else tracks[0]
    }

    fun interface Listener {
        fun onLibraryChanged()
    }

    private class Snapshot {
        var tracks: List<Track> = Collections.emptyList()
        var songs: List<Track> = Collections.emptyList()
        var twins: MutableMap<String, MutableList<Track>> = HashMap()
        var byId: Map<Long, Track> = Collections.emptyMap()
        var byPath: Map<String, Track> = Collections.emptyMap()
        var albums: List<Group> = Collections.emptyList()
        var artists: List<Group> = Collections.emptyList()
        var root: FolderTree.Node = FolderTree.Node("", "", null)
        var folders = 0
        /** Android's music library did not answer. */
        var failed = false
    }

    private val main = Handler(Looper.getMainLooper())
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
    private val listeners = ArrayList<Listener>()
    private val waiting = ArrayList<Runnable>()
    private val delayedRefresh = Runnable { refresh() }
    private var firstChangeAt = 0L

    private var data = Snapshot()
    private var loaded = false
    private var loading = false
    private var dirty = false

    /** Run after the next load that has seen everything up to now. */
    private val afterLoad = ArrayList<Runnable>()
    private var loadedAt = 0L
    private var failures = 0

    /** Songs on a drive that Android does not list, found by the app itself: by the path of the drive. */
    private val ownFiles = ConcurrentHashMap<String, List<Track>>()
    private val drives = Drives(app, this)

    /** Ids of rows that could not be opened. The player tries their twins instead. */
    private val unplayable = HashSet<Long>()

    init {
        // New files, a USB stick or an SD card being scanned: refresh shortly after.
        app.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, object : ContentObserver(main) {
                override fun onChange(selfChange: Boolean) = refreshSoon()
            })
        // A drive that comes back with the same songs changes no song, only the drive itself ("content://media/abcd-1234").
        app.contentResolver.registerContentObserver(
            Uri.parse("content://" + MediaStore.AUTHORITY), true, object : ContentObserver(main) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    if (uri != null && uri.pathSegments.size <= 1) refreshSoon()
                }
            })
        drives.watch()
    }

    /** Loads again when the changes calm down, but never waits longer than MAX_CHANGE_WAIT_MS in all. */
    private fun refreshSoon() {
        val now = SystemClock.elapsedRealtime()
        if (firstChangeAt == 0L) firstChangeAt = now
        val left = firstChangeAt + MAX_CHANGE_WAIT_MS - now
        main.removeCallbacks(delayedRefresh)
        main.postDelayed(delayedRefresh, maxOf(0L, minOf(CHANGE_QUIET_MS, left)))
    }

    /** The SD cards and USB drives. */
    fun drives(): Drives = drives

    // ---- access (main thread) -----------------------------------------------

    fun tracks(): List<Track> = data.tracks

    /** The Songs list: every file, but a song that is in the library several times shows once. */
    fun songs(): List<Track> = data.songs

    fun byId(id: Long): Track? = data.byId[id]

    /** The song stored at this file path, or null. */
    fun byPath(path: String?): Track? = data.byPath[path]

    fun albums(): List<Group> = data.albums

    fun artists(): List<Group> = data.artists

    fun folderRoot(): FolderTree.Node = data.root

    fun folderCount(): Int = data.folders

    fun isLoaded(): Boolean = loaded

    fun findGroup(album: Boolean, key: String?): Group? {
        if (key == null) return null
        return (if (album) data.albums else data.artists).firstOrNull { it.key == key }
    }

    fun search(query: String): List<Track> {
        val q = query.trim()
        if (q.isEmpty()) return data.songs
        val tokens = q.split(Regex("\\s+"))
        return data.songs.filter { t ->
            tokens.all { k ->
                Fmt.containsIgnoreCase(t.title, k) || Fmt.containsIgnoreCase(t.artist, k) ||
                    Fmt.containsIgnoreCase(t.album, k) || Fmt.containsIgnoreCase(t.fileName, k)
            }
        }
    }

    /** The paths Android already lists. Files the app found by itself are left out: Android can still take them up. */
    fun knownPaths(): MutableSet<String> {
        val s = HashSet<String>(data.tracks.size * 2)
        for (t in data.tracks) if (!t.isFile()) s.add(t.path())
        return s
    }

    /** True when the list has a song from the drive at [root]. */
    fun hasSongsOn(root: File): Boolean = data.tracks.any { Drives.isOn(it.dir, root) }

    /** The songs the app found on a drive by itself. They are listed until Android lists them. From any thread. */
    fun setOwnFiles(root: File, songs: List<Track>) {
        ownFiles[root.path] = songs
        main.post { refresh() }
    }

    /** Tells the screens to look again, although the songs are the same. */
    fun tellListeners() {
        for (l in ArrayList(listeners)) l.onLibraryChanged()
    }

    fun addListener(l: Listener) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    /** Runs [r] once the first load has finished (immediately if it already has). */
    fun whenLoaded(r: Runnable) {
        if (loaded) {
            r.run()
            return
        }
        waiting.add(r)
        ensureLoaded()
    }

    fun ensureLoaded() {
        if (!loaded && !loading) refresh()
    }

    // ---- loading ------------------------------------------------------------

    /** Loads the list again and then runs [r], when the list is surely newer than this call. */
    fun refreshThen(r: Runnable) {
        afterLoad.add(r)
        refresh()
    }

    /** Loads the list again when the last load is longer ago than this. */
    fun refreshIfOlder(ms: Long) {
        if (loaded && SystemClock.elapsedRealtime() - loadedAt > ms) refresh()
    }

    fun refresh() {
        if (loading) {
            dirty = true
            return
        }
        loading = true
        dirty = false
        firstChangeAt = 0
        val showAll = Prefs.get(app).showAllAudio()
        io.execute {
            val started = SystemClock.elapsedRealtime()
            val s = query(showAll)
            Diag.reloaded(SystemClock.elapsedRealtime() - started, s.tracks.size)
            main.post {
                // A reload that found the same songs changes nothing, so the screen is not redrawn
                // (a USB drive that keeps announcing changes made the list blink).
                RELOADS.incrementAndGet()
                loadedAt = SystemClock.elapsedRealtime()
                // No answer from Android (just after the car starts, for example): keep the list and try again.
                val again = s.failed && hasPermission(app) && failures++ < MAX_FAILURES
                if (!s.failed) failures = 0
                val nothingNew = s.failed && loaded && s.tracks.isEmpty()
                val same = loaded && (nothingNew || sameTracks(data.tracks, s.tracks))
                if (nothingNew) {
                    // the list stays as it is
                } else if (!same) {
                    data = s
                } else {
                    // The list is the same, but a second row of a song may have come or gone (a USB drive
                    // mounted again). The player needs those rows to find one that opens.
                    data.twins = s.twins
                    data.byId = s.byId
                }
                loaded = true
                loading = false
                if (!same) ArtLoader.get(app).forgetMisses()
                if (!same) for (l in ArrayList(listeners)) l.onLibraryChanged()
                val run = ArrayList(waiting)
                waiting.clear()
                for (r in run) r.run()
                if (dirty) {
                    refresh()
                    return@post
                }
                val then = ArrayList(afterLoad)
                afterLoad.clear()
                for (r in then) r.run()
                if (again) main.postDelayed(delayedRefresh, FAILURE_PAUSE_MS)
            }
        }
    }

    private fun query(showAll: Boolean): Snapshot {
        val s = Snapshot()
        val sdk = Build.VERSION.SDK_INT
        val base = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        val projection = if (sdk >= 29) {
            base + arrayOf(MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.VOLUME_NAME)
        } else {
            base
        }
        val selection = if (showAll) null else
            MediaStore.Audio.Media.IS_MUSIC + "!=0 AND " +
                MediaStore.Audio.Media.IS_ALARM + "=0 AND " +
                MediaStore.Audio.Media.IS_NOTIFICATION + "=0 AND " +
                MediaStore.Audio.Media.IS_RINGTONE + "=0"

        val unknownArtist = app.getString(R.string.unknown_artist)
        val unknownAlbum = app.getString(R.string.unknown_album)
        val pool = HashMap<String, String>()
        val out = ArrayList<Track>()
        val extras = ArrayList<Track>()   // the same file listed again: kept as a spare

        try {
            val c = app.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null, null,
            )
            if (c == null) s.failed = true
            c?.use {
                val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val iDuration = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val iTrack = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val iRel = if (sdk >= 29) c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH) else -1
                val iVol = if (sdk >= 29) c.getColumnIndexOrThrow(MediaStore.Audio.Media.VOLUME_NAME) else -1

                val seen = HashSet<String>()
                while (c.moveToNext()) {
                    val path: String? = c.getString(iData)
                    val dir: String
                    val file: String
                    if (!path.isNullOrEmpty()) {
                        val slash = path.lastIndexOf('/')
                        dir = if (slash > 0) path.substring(0, slash) else ""
                        file = if (slash >= 0) path.substring(slash + 1) else path
                    } else {
                        val name: String? = c.getString(iName)
                        dir = fallbackDir(
                            if (iRel >= 0) c.getString(iRel) else null,
                            if (iVol >= 0) c.getString(iVol) else null,
                        )
                        file = name ?: ""
                    }
                    // The same file can be listed twice (for example a USB drive shown under two paths).
                    val again = !seen.add(sameFileKey(dir, file, c.getInt(iDuration)))
                    var title: String? = c.getString(iTitle)
                    if (title == null || title.trim().isEmpty()) title = stripExtension(file)
                    (if (again) extras else out).add(
                        Track(
                            c.getLong(iId),
                            title,
                            intern(pool, clean(c.getString(iArtist), unknownArtist)),
                            intern(pool, clean(c.getString(iAlbum), unknownAlbum)),
                            c.getLong(iAlbumId),
                            c.getInt(iDuration),
                            c.getInt(iTrack),
                            intern(pool, dir),
                            file,
                        ),
                    )
                }
            }
        } catch (e: RuntimeException) {
            // No permission yet, or the provider is not ready.
            s.failed = true
        }
        addOwnFiles(out)
        if (s.failed && out.isEmpty()) return s   // an empty library, for now

        val coll = Collator.getInstance()
        coll.strength = Collator.PRIMARY
        out.sortWith { a, b ->
            var r = coll.compare(a.title, b.title)
            if (r == 0) r = coll.compare(a.artist, b.artist)
            if (r != 0) r else a.id.compareTo(b.id)
        }

        val byId = HashMap<Long, Track>(out.size * 2)
        val byPath = HashMap<String, Track>(out.size * 2)
        for (t in out) {
            byId[t.id] = t
            byPath[t.path()] = t
        }
        // A second row of the same file can be playing (see twinsOf): it must be found again by its id,
        // for example when the saved queue is restored after the app was closed.
        for (t in extras) byId.putIfAbsent(t.id, t)

        s.tracks = Collections.unmodifiableList(out)
        s.songs = Collections.unmodifiableList(withoutRepeats(out))
        for (t in out + extras) {
            s.twins.getOrPut(mediaKey(t)) { ArrayList(2) }.add(t)
        }
        s.byId = byId
        s.byPath = byPath
        s.albums = buildAlbums(out, coll)
        s.artists = buildArtists(out, coll)
        s.root = FolderTree.build(out)
        s.folders = FolderTree.countFolders(s.root)
        return s
    }

    /** Adds the songs that only the app found, as long as their files are there and Android does not list them. */
    private fun addOwnFiles(out: MutableList<Track>) {
        if (ownFiles.isEmpty()) return
        // Compared without the name of the drive: some radios show one drive under two names.
        val listed = out.mapTo(HashSet()) { belowMounts(it.path()).substringAfter('/') }
        for ((root, songs) in ownFiles) {
            for (t in songs) {
                val inside = t.path().substring(root.length + 1)
                if (inside !in listed && File(t.path()).exists()) out.add(t)
            }
        }
    }

    /**
     * The other rows of the music library that are the same song: after a USB drive was mounted again the
     * library may list a file twice, and only one of the two rows can be opened. The ones that failed
     * before come last.
     */
    fun twinsOf(t: Track): MutableList<Track> {
        val l = data.twins[mediaKey(t)]
        val out = ArrayList<Track>()
        if (l == null) return out
        for (x in l) if (x.id != t.id && !unplayable.contains(x.id)) out.add(x)
        for (x in l) if (x.id != t.id && unplayable.contains(x.id)) out.add(x)
        return out
    }

    fun markUnplayable(id: Long) {
        unplayable.add(id)
    }

    fun markPlayable(id: Long) {
        unplayable.remove(id)
    }

    private fun buildAlbums(tracks: List<Track>, coll: Collator): List<Group> {
        val map = LinkedHashMap<String, Group>()
        for (t in tracks) {
            val key = if (t.albumId > 0) "a" + t.albumId else "n" + t.album.lowercase(Locale.ROOT)
            map.getOrPut(key) { Group(key, t.album) }.tracks.add(t)
        }
        val inAlbum = Comparator<Track> { a, b ->
            when {
                a.trackNo != b.trackNo -> a.trackNo.compareTo(b.trackNo)
                a.trackNo == 0 -> FolderTree.natural(a.fileName, b.fileName)
                else -> coll.compare(a.title, b.title)
            }
        }
        val out = ArrayList(map.values)
        for (g in out) {
            g.tracks.sortWith(inAlbum)
            val first = g.tracks[0].artist
            val various = g.tracks.any { it.artist != first }
            val n = g.tracks.size
            g.subtitle = (if (various) app.getString(R.string.various_artists) else first) +
                " · " + app.resources.getQuantityString(R.plurals.songs_count, n, n)
        }
        out.sortWith { a, b -> coll.compare(a.name, b.name) }
        return Collections.unmodifiableList(out)
    }

    private fun buildArtists(tracks: List<Track>, coll: Collator): List<Group> {
        val map = LinkedHashMap<String, Group>()
        for (t in tracks) {
            val key = t.artist.lowercase(Locale.ROOT)
            map.getOrPut(key) { Group(key, t.artist) }.tracks.add(t)
        }
        val inArtist = Comparator<Track> { a, b ->
            val r = coll.compare(a.album, b.album)
            when {
                r != 0 -> r
                a.trackNo != b.trackNo -> a.trackNo.compareTo(b.trackNo)
                else -> coll.compare(a.title, b.title)
            }
        }
        val out = ArrayList(map.values)
        for (g in out) {
            g.tracks.sortWith(inArtist)
            val na = g.tracks.mapTo(HashSet()) { it.album }.size
            val ns = g.tracks.size
            g.subtitle = app.resources.getQuantityString(R.plurals.albums_count, na, na) +
                " · " + app.resources.getQuantityString(R.plurals.songs_count, ns, ns)
        }
        out.sortWith { a, b -> coll.compare(a.name, b.name) }
        return Collections.unmodifiableList(out)
    }

    companion object {
        // Holds the application context only, so it cannot leak an Activity.
        @SuppressLint("StaticFieldLeak")
        private var instance: Library? = null

        /** Changes that keep coming still lead to a reload at least this often. */
        private const val MAX_CHANGE_WAIT_MS = 10_000L
        private const val CHANGE_QUIET_MS = 1500L

        /** When Android's music library does not answer, it is asked this often again, with this pause. */
        private const val MAX_FAILURES = 5
        private const val FAILURE_PAUSE_MS = 3000L

        /** How many reloads have finished, also those that found nothing new. For the tests. */
        @JvmField
        val RELOADS = AtomicInteger()

        @JvmStatic
        @Synchronized
        fun get(c: Context): Library {
            var i = instance
            if (i == null) {
                i = Library(c.applicationContext)
                instance = i
            }
            return i
        }

        @JvmStatic
        fun audioPermission(): String =
            if (Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO
            else android.Manifest.permission.READ_EXTERNAL_STORAGE

        @JvmStatic
        fun hasPermission(c: Context): Boolean =
            c.checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED

        private fun mediaKey(t: Track): String =
            (t.title + "|" + t.artist + "|" + t.album).lowercase(Locale.ROOT) + "|" + t.durationMs / 1000

        /** The two rows are the same song: same title, artist, album and length (to the second). */
        @JvmStatic
        fun sameSong(a: Track?, b: Track?): Boolean =
            a === b || (a != null && b != null && mediaKey(a) == mediaKey(b))

        /** Same title, artist, album and length (to the second) is one song, whatever the folder. */
        @JvmStatic
        fun withoutRepeats(sorted: List<Track>): List<Track> {
            val seen = HashSet<String>(sorted.size * 2)
            return sorted.filterTo(ArrayList(sorted.size)) { seen.add(mediaKey(it)) }
        }

        private fun sameTracks(a: List<Track>, b: List<Track>): Boolean {
            if (a.size != b.size) return false
            for (i in a.indices) {
                val x = a[i]
                val y = b[i]
                if (x.id != y.id || x.title != y.title || x.path() != y.path() ||
                    x.durationMs != y.durationMs || x.artist != y.artist || x.album != y.album
                ) {
                    return false
                }
            }
            return true
        }

        /**
         * A key that is the same for one file seen through two mount points: /storage/ABCD-1234/x,
         * /mnt/media_rw/ABCD-1234/x and /mnt/usb/ABCD-1234/x all become "ABCD-1234/x".
         */
        @JvmStatic
        fun sameFileKey(dir: String?, file: String, durationMs: Int): String =
            belowMounts(dir ?: "") + "/$file#$durationMs"

        /** A path without the place where Android hangs in its drives: it starts with the name of the drive. */
        @JvmStatic
        fun belowMounts(path: String): String {
            for (prefix in arrayOf("/mnt/media_rw/", "/storage/", "/mnt/usb/", "/mnt/")) {
                if (path.startsWith(prefix)) return path.substring(prefix.length)
            }
            return path
        }

        private fun fallbackDir(relative: String?, volume: String?): String {
            val root = if (volume == null || volume.startsWith("external_primary") || volume == "external") {
                "/storage/emulated/0"
            } else {
                "/storage/" + volume.uppercase(Locale.ROOT)
            }
            val r = (relative ?: "").trimEnd('/')
            return if (r.isEmpty()) root else "$root/$r"
        }

        private fun clean(v: String?, fallback: String): String {
            if (v == null) return fallback
            val t = v.trim()
            return if (t.isEmpty() || t == "<unknown>") fallback else t
        }

        private fun stripExtension(name: String): String {
            val dot = name.lastIndexOf('.')
            return if (dot > 0) name.substring(0, dot) else name
        }

        private fun intern(pool: MutableMap<String, String>, s: String): String = pool.getOrPut(s) { s }
    }
}
