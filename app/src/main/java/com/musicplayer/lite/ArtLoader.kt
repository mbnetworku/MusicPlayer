package com.musicplayer.lite

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import java.util.Collections
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.function.BooleanSupplier

/**
 * Album art for lists, the player and the notification. Small memory cache, two
 * worker threads, newest request first so fast scrolling stays responsive.
 */
class ArtLoader private constructor(private val app: Context) {

    fun interface Callback {
        /** Called on the main thread; `art` is null when the track has none. */
        fun onArt(art: Bitmap?)
    }

    /**
     * Runs the most recently submitted task first, and keeps at most [MAX_WAITING] waiting:
     * when it is full the oldest request (the row scrolled away longest ago) is dropped.
     */
    private class LifoQueue : LinkedBlockingDeque<Runnable>() {
        override fun offer(e: Runnable): Boolean {
            while (size >= MAX_WAITING) {
                if (pollLast() == null) break
                Diag.count(Diag.ART_SKIPPED)
            }
            return offerFirst(e)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val cache: LruCache<String, Bitmap>
    private val missing: MutableSet<String> = Collections.newSetFromMap(
        Collections.synchronizedMap(
            object : LinkedHashMap<String, Boolean>(64, 0.75f, false) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
                    size > MAX_MISSING
            },
        ),
    )
    private val pool: ThreadPoolExecutor
    /** The cover of the playing song has its own lane, so a fast scroll can never delay or drop it. */
    private val nowPlayingPool: ThreadPoolExecutor
    private val placeholders = arrayOfNulls<Drawable.ConstantState>(PALETTE.size)

    init {
        val kb = (Runtime.getRuntime().maxMemory() / 1024 / 12).toInt()
        cache = object : LruCache<String, Bitmap>(maxOf(4096, kb)) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }
        pool = ThreadPoolExecutor(2, 2, 20, TimeUnit.SECONDS, LifoQueue())
        pool.allowCoreThreadTimeOut(true)
        nowPlayingPool = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, LinkedBlockingDeque())
        nowPlayingPool.allowCoreThreadTimeOut(true)
    }

    fun forgetMisses() {
        missing.clear()
    }

    /** Shows a placeholder at once, then the real art when it has been decoded. */
    fun load(t: Track, view: ImageView, px: Int) {
        val key = t.artKey() + "@" + px
        view.setTag(R.id.tag_art, key)
        val hit = cache.get(key)
        if (hit != null) {
            view.setImageBitmap(hit)
            return
        }
        view.setImageDrawable(placeholder(t.artKey()))
        if (missing.contains(key)) return
        pool.execute {
            if (key != view.getTag(R.id.tag_art)) return@execute
            val b = decode(t, px)
            if (b == null) {
                missing.add(key)
                return@execute
            }
            cache.put(key, b)
            main.post {
                if (key == view.getTag(R.id.tag_art)) CoverFade.show(view, BitmapDrawable(view.resources, b))
            }
        }
    }

    /**
     * For the player: the old cover changes softly into the new one. The placeholder comes only when the new
     * cover takes long, or when the song has none. [put] shows a cover in its own way instead.
     */
    fun loadSoftly(t: Track, view: ImageView, px: Int, put: (Drawable) -> Unit = { CoverFade.show(view, it) }) {
        if (!Motion.on(view) || view.drawable == null) {
            load(t, view, px)
            return
        }
        val key = t.artKey() + "@" + px
        view.setTag(R.id.tag_art, key)
        val hit = cache.get(key)
        if (hit != null) {
            put(BitmapDrawable(view.resources, hit))
            return
        }
        if (missing.contains(key)) {
            put(placeholder(t.artKey()))
            return
        }
        val plain = Runnable { if (key == view.getTag(R.id.tag_art)) put(placeholder(t.artKey())) }
        main.postDelayed(plain, PATIENCE_MS)
        pool.execute {
            if (key != view.getTag(R.id.tag_art)) return@execute
            val b = decode(t, px)
            if (b == null) missing.add(key) else cache.put(key, b)
            main.post {
                main.removeCallbacks(plain)
                if (b == null) plain.run()
                else if (key == view.getTag(R.id.tag_art)) put(BitmapDrawable(view.resources, b))
            }
        }
    }

    fun loadAsync(t: Track, px: Int, cb: Callback) {
        loadAsync(t, px, cb, null)
    }

    /** As above; `wanted` says whether the answer is still needed once it is this request's turn. */
    fun loadAsync(t: Track, px: Int, cb: Callback, wanted: BooleanSupplier?) {
        val key = t.artKey() + "@" + px
        val hit = cache.get(key)
        if (hit != null) {
            cb.onArt(hit)
            return
        }
        if (missing.contains(key)) {
            cb.onArt(null)
            return
        }
        nowPlayingPool.execute {
            if (wanted != null && !wanted.asBoolean) return@execute   // the song changed while this waited
            val b = decode(t, px)
            if (b != null) cache.put(key, b) else missing.add(key)
            main.post { cb.onArt(b) }
        }
    }

    fun placeholder(key: String): Drawable {
        val i = (key.hashCode() and 0x7fffffff) % PALETTE.size
        val cs = placeholders[i]
        if (cs != null) return cs.newDrawable()
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, PALETTE[i])
        val note = app.getDrawable(R.drawable.ic_music_note)!!.mutate()
        note.setTint(0x73FFFFFF)
        val layers = LayerDrawable(arrayOf(g, InsetDrawable(note, 0.3f)))
        placeholders[i] = layers.constantState
        return layers
    }

    /**
     * Gives back a better cover when `small` is much smaller than the `px` it will be shown at.
     * Windows leaves a 75 pixel AlbumArtSmall.jpg beside songs, with a larger Folder.jpg next to it,
     * and Android may pick the small one.
     */
    private fun sharper(t: Track, small: Bitmap, px: Int): Bitmap {
        if (small.width * 2 >= px || t.dir.isEmpty()) return small
        val folder = java.io.File(t.path()).parentFile ?: return small
        for (name in arrayOf("Folder.jpg", "cover.jpg")) {
            val b = try {
                BitmapFactory.decodeFile(java.io.File(folder, name).path)
            } catch (e: OutOfMemoryError) {
                null
            } ?: continue
            if (b.width > small.width) return b
        }
        return small
    }

    private fun decode(t: Track, px: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29 && !t.isFile()) {
            return try {
                sharper(t, app.contentResolver.loadThumbnail(t.uri(), Size(px, px), null), px)
            } catch (e: Exception) {
                null
            }
        }
        val r = MediaMetadataRetriever()
        try {
            if (t.dir.isEmpty()) r.setDataSource(app, t.uri()) else r.setDataSource(t.path())
            val pic = r.embeddedPicture ?: return null   // there is no way to read it in pieces: it comes whole
            if (pic.size > MAX_EMBEDDED_BYTES) {
                Diag.count(Diag.ART_TOO_BIG)
                return null
            }
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(pic, 0, pic.size, o)
            var sample = 1
            while (o.outWidth / (sample * 2) >= px && o.outHeight / (sample * 2) >= px) sample *= 2
            o.inJustDecodeBounds = false
            o.inSampleSize = sample
            return BitmapFactory.decodeByteArray(pic, 0, pic.size, o)
        } catch (e: Exception) {
            return null
        } catch (e: OutOfMemoryError) {
            Diag.count(Diag.ART_TOO_BIG)
            return null
        } finally {
            try {
                r.release()
            } catch (ignored: Exception) {
                // nothing left to free
            }
        }
    }

    companion object {
        /** How long the old cover stays while the new one is read, before the plain picture comes. */
        private const val PATIENCE_MS = 250L

        private val PALETTE = arrayOf(
            intArrayOf(0xFF3A2A12.toInt(), 0xFF6B4A12.toInt()),
            intArrayOf(0xFF12323A.toInt(), 0xFF1F5A66.toInt()),
            intArrayOf(0xFF2B2A4A.toInt(), 0xFF4B4A86.toInt()),
            intArrayOf(0xFF3A1F24.toInt(), 0xFF7A3340.toInt()),
            intArrayOf(0xFF1F3A26.toInt(), 0xFF2F6B43.toInt()),
            intArrayOf(0xFF2C3440.toInt(), 0xFF4A5A70.toInt()),
            intArrayOf(0xFF40301C.toInt(), 0xFF8A6A2C.toInt()),
            intArrayOf(0xFF38202F.toInt(), 0xFF703F5E.toInt()),
        )

        /** Most cover requests that may wait at once. A fling through a long list makes more; the oldest go. */
        private const val MAX_WAITING = 96
        /** Most "no cover found" answers remembered between two reloads of the song list. */
        private const val MAX_MISSING = 4096
        /** A cover picture inside a song file larger than this is not loaded (older Android reads it whole). */
        private const val MAX_EMBEDDED_BYTES = 12 * 1024 * 1024

        // Holds the application context only, so it cannot leak an Activity.
        @SuppressLint("StaticFieldLeak")
        private var instance: ArtLoader? = null

        @JvmStatic
        @Synchronized
        fun get(c: Context): ArtLoader {
            var a = instance
            if (a == null) {
                a = ArtLoader(c.applicationContext)
                instance = a
            }
            return a
        }

        /** The two colours a cover without artwork is drawn with; also tints the glass backdrop. */
        @JvmStatic
        fun paletteFor(key: String): IntArray = PALETTE[(key.hashCode() and 0x7fffffff) % PALETTE.size]
    }
}
