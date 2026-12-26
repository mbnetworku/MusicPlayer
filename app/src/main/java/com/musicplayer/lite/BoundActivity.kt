package com.musicplayer.lite

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.Toast
import java.util.Random

/** An activity that is bound to the playback service while it is on screen. */
abstract class BoundActivity : Activity(), PlaybackService.Listener {

    /** Non-null between [onServiceReady] and onStop. */
    @JvmField
    protected var service: PlaybackService? = null

    private var bound = false
    /** The look (theme mode and glass) this screen was built with. */
    private var look = 0
    /** The glass look's window background; null in the flat looks. */
    private var backdrop: BackdropDrawable? = null
    /** The glass look follows the cover that is playing (instead of a fixed picture or a plain page). */
    private var coverBackdrop = false
    /** This screen is the one in use. */
    private var inFront = false
    private var backdropKey = ""
    /** Songs waiting for the user's answer to a permission or system question before they are deleted. */
    private var pendingDelete: List<Track> = emptyList()
    private val favoritesListener = Favorites.Listener { onFavoritesChanged() }
    private val ticker = Handler(Looper.getMainLooper())
    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (service != null) onTick()
            ticker.postDelayed(this, TICK_MS.toLong())
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder !is PlaybackService.LocalBinder) return
            val s = binder.getService()
            service = s
            s.addListener(this@BoundActivity)
            onServiceReady()
            onPlaybackChanged()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
        }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Appearance.wrap(base))
    }

    override fun onCreate(state: Bundle?) {
        look = Appearance.signature(this)
        Design.apply(this)   // the New design's colours and shapes, before any layout is inflated
        super.onCreate(state)
    }

    /**
     * Draws the screen again with a new look. Unlike recreate() this fades from the old screen to the new
     * one instead of flashing; the scroll position of a ScrollView is kept.
     */
    @Suppress("DEPRECATION")
    internal fun restartSoft() {
        val again = Intent(intent)
        val sv = findScroll(window.decorView)
        if (sv != null) again.putExtra(EXTRA_SCROLL_Y, sv.scrollY)
        // What the screen showed (a tab, an open folder, a search) comes back too, as after recreate().
        val keep = Bundle()
        saveForRestart(keep)
        if (!keep.isEmpty) again.putExtra(EXTRA_RESTART_STATE, keep)
        again.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        finish()
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
        startActivity(again)
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
    }

    /** After a soft restart: put a ScrollView back where it was. */
    /** A screen that shows a tab, a folder or a search writes it here, so that a soft restart keeps it. */
    protected open fun saveForRestart(out: Bundle) {}

    /**
     * The state to start from: the saved state after a rotation, or what [saveForRestart] kept for a
     * soft restart (taken once, so that a later rotation does not bring it back).
     */
    protected fun restartState(state: Bundle?): Bundle? {
        if (state != null) return state
        val kept = intent.getBundleExtra(EXTRA_RESTART_STATE)
        intent.removeExtra(EXTRA_RESTART_STATE)
        return kept
    }

    protected fun restoreScroll() {
        val y = intent.getIntExtra(EXTRA_SCROLL_Y, 0)
        intent.removeExtra(EXTRA_SCROLL_Y)   // once: a later rotation keeps the place the user scrolled to
        val sv = findScroll(window.decorView)
        if (y > 0 && sv != null) sv.post { sv.scrollTo(0, y) }
    }

    override fun onResume() {
        super.onResume()
        // The look was changed in Settings while this screen waited in the background.
        if (Appearance.signature(this) != look) restartSoft()
        inFront = true
        moveBackdrop()
    }

    override fun onPause() {
        inFront = false
        moveBackdrop()
        super.onPause()
    }

    /** The ambient colours move only while the screen is in use and music plays; otherwise they stand still and cost no power. */
    private fun moveBackdrop() {
        backdrop?.setDrifting(coverBackdrop && inFront && service?.isPlaying() == true)
    }

    override fun onStart() {
        super.onStart()
        bound = bindService(Intent(this, PlaybackService::class.java), connection, BIND_AUTO_CREATE)
        ticker.postDelayed(tick, TICK_MS.toLong())
        Favorites.get(this).addListener(favoritesListener)
    }

    override fun onStop() {
        ticker.removeCallbacks(tick)
        Favorites.get(this).removeListener(favoritesListener)
        service?.let {
            it.removeListener(this)
            service = null
        }
        if (bound) {
            unbindService(connection)
            bound = false
        }
        super.onStop()
    }

    /** The service is connected; [service] can be used. */
    protected open fun onServiceReady() {}

    /** About twice a second while the screen is visible and the service is connected. */
    protected open fun onTick() {}

    /** A song was added to the favorites or taken off, here or on another screen. Main thread. */
    protected open fun onFavoritesChanged() {}

    /** Track, play state, queue or modes changed. Called on the main thread. */
    protected open fun onPlaybackUpdated() {}

    final override fun onPlaybackChanged() {
        if (backdrop != null && coverBackdrop) updateBackdrop()
        moveBackdrop()
        onPlaybackUpdated()
    }

    private fun updateBackdrop() {
        val t = service?.currentTrack()
        val key = t?.artKey() ?: ""
        if (key == backdropKey) return
        backdropKey = key
        if (t == null) {
            backdrop?.setArt(null, "", true)
            return
        }
        ArtLoader.get(this).loadAsync(t, BACKDROP_ART_PX, { bitmap ->
            if (key == backdropKey) backdrop?.setArt(bitmap, key, true)
        }, { key == backdropKey })
    }

    /**
     * Call right after setContentView. Keeps content clear of the status and navigation bars
     * when the system draws edge to edge (Android 15 and newer; older versions report zero),
     * styles the system bars for the light or dark look, and applies the liquid-glass look
     * when it is switched on.
     */
    @Suppress("DEPRECATION")
    protected fun prepareWindow() {
        val content = findViewById<View>(android.R.id.content)
        content.setOnApplyWindowInsetsListener { v, insets ->
            var left = insets.systemWindowInsetLeft
            var top = insets.systemWindowInsetTop
            var right = insets.systemWindowInsetRight
            var bottom = insets.systemWindowInsetBottom
            if (Build.VERSION.SDK_INT >= 28) {
                val cut = insets.displayCutout
                if (cut != null) {
                    left = maxOf(left, cut.safeInsetLeft)
                    top = maxOf(top, cut.safeInsetTop)
                    right = maxOf(right, cut.safeInsetRight)
                    bottom = maxOf(bottom, cut.safeInsetBottom)
                }
            }
            v.setPadding(left, top, right, bottom)
            insets
        }

        TvSupport.showFocus(window)   // on a TV: show what the remote has selected

        val glass = Appearance.glass(this)
        Appearance.styleSystemBars(this, glass)
        if (glass) {
            val background = Appearance.glassBackground(this)
            if (background == Appearance.BG_COVER) {
                coverBackdrop = true
                val b = BackdropDrawable(this)
                backdrop = b
                b.setArt(null, "", false)
                window.setBackgroundDrawable(b)
            } else if (background == Appearance.BG_PICTURE || background == Appearance.BG_WALLPAPER) {
                val kind = BackgroundStore.kindFor(background)
                if (BackgroundStore.has(this, kind)) {
                    // The page is plain until the saved picture has been read.
                    val b = BackdropDrawable(this)
                    backdrop = b
                    b.setPlain(false)
                    window.setBackgroundDrawable(b)
                    BackgroundStore.load(this, kind) { bitmap ->
                        if (bitmap != null) backdrop?.setPicture(bitmap, true)
                    }
                }
            }
            Glass.decorate(content)
        }
    }

    // ---- sleep timer -------------------------------------------------------------------------------

    /** "Sleep timer", with what is left when one is running. */
    protected fun sleepLabel(): String {
        val name = getString(R.string.sleep_timer)
        val s = service ?: return name
        if (s.sleepMode() == PlaybackService.SLEEP_END_OF_SONG) {
            return getString(R.string.sleep_label_song, name)
        }
        if (s.sleepMode() == PlaybackService.SLEEP_TIMED) {
            val min = maxOf(1L, (s.sleepRemainingMs() + 59_999) / 60_000).toInt()
            return getString(R.string.sleep_label_left, name, resources.getQuantityString(R.plurals.sleep_minutes, min, min))
        }
        return name
    }

    /** The choices of the sleep timer: the music pauses by itself after a while. */
    protected fun showSleepMenu() {
        val s = service ?: return
        val sheet = GlassDialog.sheet(this).title(R.string.sleep_title)
        if (s.sleepMode() != PlaybackService.SLEEP_OFF) {
            sheet.destructiveItem(R.drawable.ic_close, R.string.sleep_off) {
                service?.cancelSleepTimer()
                toast(R.string.sleep_toast_off)
            }
        }
        for (min in SLEEP_MINUTES) {
            val label = resources.getQuantityString(R.plurals.sleep_minutes, min, min)
            sheet.item(R.drawable.ic_timer, label) {
                val now = service ?: return@item
                now.setSleepTimer(min)
                Toast.makeText(this, getString(R.string.sleep_toast_set, label), Toast.LENGTH_SHORT).show()
            }
        }
        if (s.currentTrack() != null) {
            sheet.item(R.drawable.ic_music_note, R.string.sleep_end_of_song) {
                val now = service ?: return@item
                now.sleepAtEndOfSong()
                toast(R.string.sleep_toast_song)
            }
        }
        sheet.show()
    }

    // ---- the look of the moving bars -----------------------------------------------------------------

    /**
     * A glass menu with every design of the moving bars, moving. A tap on one shows it on the
     * song's picture at once and closes the menu. The caller may add rows before showing it.
     */
    protected fun barsMenu(): GlassDialog {
        val sheet = GlassDialog.sheet(this).title(R.string.set_bar_style_section)
        val picker = BarStylePicker(this, null, true)
        val side = resources.getDimensionPixelSize(R.dimen.picker_side)
        picker.setPadding(side, 0, side, side / 2)
        picker.setListener { sheet.dismiss() }
        return sheet.view(picker)
    }

    // ---- the "more" menu of songs, and deleting them ---------------------------------------------

    /**
     * The glass action sheet for one song, or for the songs of an album, artist or folder.
     * `current` is true for the song that is playing now (it cannot be queued after itself).
     */
    protected fun showSongMenu(title: CharSequence, tracks: List<Track>, single: Boolean, current: Boolean) {
        if (tracks.isEmpty()) return
        val sheet = GlassDialog.sheet(this).title(title)
        if (!single) {
            sheet.item(R.drawable.ic_play, R.string.action_play) { playTracks(tracks, false) }
            sheet.item(R.drawable.ic_shuffle, R.string.action_shuffle) { playTracks(tracks, true) }
        }
        if (!current) {
            sheet.item(R.drawable.ic_playlist_play, R.string.action_play_next) {
                service?.playNext(tracks)
                toast(R.string.toast_play_next)
            }
            sheet.item(R.drawable.ic_playlist_add, R.string.action_add_queue) {
                service?.enqueue(tracks)
                toast(R.string.toast_added)
            }
        }
        val allFavorite = Favorites.get(this).containsAll(tracks)
        sheet.item(
            if (allFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
            if (allFavorite) {
                if (single) R.string.action_favorite_remove else R.string.action_favorite_remove_all
            } else {
                if (single) R.string.action_favorite_add else R.string.action_favorite_add_all
            },
        ) { toggleFavorites(tracks, !allFavorite) }
        if (current && service != null) {
            sheet.item(R.drawable.ic_timer, sleepLabel()) { showSleepMenu() }
        }
        if (single) {
            sheet.item(R.drawable.ic_info, R.string.action_info) { showSongInfo(tracks[0]) }
        }
        sheet.destructiveItem(R.drawable.ic_delete, if (single) R.string.action_delete else R.string.action_delete_many) {
            confirmDelete(tracks, title)
        }
        sheet.show()
    }

    /** Adds the songs to the favorites, or takes them off, and says so. */
    protected fun toggleFavorites(tracks: List<Track>, add: Boolean) {
        val favorites = Favorites.get(this)
        val changed = if (add) favorites.add(tracks) else favorites.remove(tracks)
        if (tracks.size == 1) {
            toast(if (add) R.string.toast_fav_added else R.string.toast_fav_removed)
        } else {
            Toast.makeText(
                applicationContext,
                resources.getQuantityString(
                    if (add) R.plurals.toast_fav_added_many else R.plurals.toast_fav_removed_many, changed, changed,
                ),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    /** Plays `tracks` from the top, in order or shuffled. */
    protected open fun playTracks(tracks: List<Track>, shuffle: Boolean) {
        val s = service
        if (s == null || tracks.isEmpty()) return
        s.playQueue(tracks, if (shuffle) Random().nextInt(tracks.size) else 0, shuffle)
    }

    private fun showSongInfo(t: Track) {
        val text = getString(R.string.info_body, t.artist, t.album, Fmt.time(t.durationMs.toLong()), t.path())
        GlassDialog.alert(this).icon(R.drawable.ic_info).title(t.title).message(text)
            .negative(R.string.dialog_close, null).show()
    }

    /** Asks "delete for good?" in a glass pop-up. Nothing is deleted until the user agrees. */
    protected fun confirmDelete(tracks: List<Track>, name: CharSequence?) {
        if (tracks.isEmpty()) return
        val n = tracks.size
        GlassDialog.alert(this)
            .icon(R.drawable.ic_delete)
            .title(
                if (n == 1) getString(R.string.delete_title_one, name)
                else resources.getQuantityString(R.plurals.delete_title_many, n, n),
            )
            .message(R.string.delete_body)
            .positive(R.string.delete_confirm) { startDelete(tracks) }
            .negative(R.string.dialog_cancel, null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun startDelete(tracks: List<Track>) {
        // Songs that only the app found have no entry Android could ask about: the app deletes the files.
        val own = tracks.filter { it.isFile() }
        if (own.isNotEmpty()) {
            finishDelete(MediaDeleter.deleteDirect(this, own), own.size)
            if (own.size < tracks.size) startDelete(tracks.filter { !it.isFile() })
            return
        }
        when (MediaDeleter.planFor(Build.VERSION.SDK_INT, Permissions.hasWrite(this))) {
            MediaDeleter.SYSTEM -> {
                try {
                    val sender = MediaDeleter.systemRequest(contentResolver, tracks)
                    pendingDelete = tracks
                    startIntentSenderForResult(sender, REQ_DELETE, null, 0, 0, 0)
                } catch (e: IntentSender.SendIntentException) {
                    pendingDelete = emptyList()
                    toast(R.string.delete_failed)
                } catch (e: RuntimeException) {
                    pendingDelete = emptyList()
                    toast(R.string.delete_failed)
                }
            }
            MediaDeleter.NEEDS_PERMISSION -> {
                pendingDelete = tracks
                Permissions.askForWrite(this, REQ_WRITE) { pendingDelete = emptyList() }
            }
            else -> finishDelete(MediaDeleter.deleteDirect(this, tracks), tracks.size)
        }
    }

    private fun finishDelete(gone: Set<Long>, asked: Int) {
        pendingDelete = emptyList()
        if (gone.isNotEmpty()) {
            val library = Library.get(this)
            // A deleted song is no longer a favorite. Looked up now, while the library still has it.
            val deleted = ArrayList<Track>()
            for (id in gone) {
                val t = library.byId(id)
                if (t != null) deleted.add(t)
            }
            Favorites.get(this).remove(deleted)
            service?.removeTracks(gone)
            library.refresh()
        }
        if (gone.size == asked) {
            Toast.makeText(
                applicationContext,
                resources.getQuantityString(R.plurals.deleted_count, gone.size, gone.size),
                Toast.LENGTH_SHORT,
            ).show()
        } else {
            toast(R.string.delete_failed)
        }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_DELETE) return
        val asked = pendingDelete
        pendingDelete = emptyList()
        if (resultCode == RESULT_OK && asked.isNotEmpty()) finishDelete(MediaDeleter.ids(asked), asked.size)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode != REQ_WRITE) return
        val asked = pendingDelete
        pendingDelete = emptyList()
        if (results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED && asked.isNotEmpty()) {
            finishDelete(MediaDeleter.deleteDirect(this, asked), asked.size)
        } else if (asked.isNotEmpty() && !shouldShowRequestPermissionRationale(if (permissions.isNotEmpty()) permissions[0] else "")) {
            Permissions.askForSettings(this, R.drawable.ic_delete, R.string.perm_write_title, R.string.perm_write_settings, null)
        }
    }

    protected fun toast(res: Int) {
        Toast.makeText(applicationContext, res, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TICK_MS = 500
        private const val BACKDROP_ART_PX = 96
        private const val REQ_DELETE = 9001
        private const val REQ_WRITE = 9002

        const val EXTRA_SCROLL_Y = "scrollY"
        const val EXTRA_RESTART_STATE = "restartState"

        @JvmField
        val SLEEP_MINUTES = intArrayOf(15, 30, 45, 60)

        private fun findScroll(v: View): View? {
            if (v is ScrollView) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    val r = findScroll(v.getChildAt(i))
                    if (r != null) return r
                }
            }
            return null
        }
    }
}
