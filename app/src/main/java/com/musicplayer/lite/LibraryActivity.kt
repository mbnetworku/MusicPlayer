package com.musicplayer.lite

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.util.IdentityHashMap
import java.util.Random

/**
 * The home screen: Songs, Folders, Albums and Artists, with search and a mini player.
 * On car head units and tablets in landscape it also hosts the player on the left.
 */
open class LibraryActivity : BoundActivity(), Library.Listener, RowAdapter.HeaderListener, Updater.Listener {

    private fun interface ServiceAction {
        fun run(s: PlaybackService)
    }

    /** The tag of the header above the favorites: the songs that Play and Shuffle start. */
    private class TrackList(val tracks: List<Track>)

    private lateinit var library: Library
    private lateinit var prefs: Prefs
    private lateinit var adapter: RowAdapter
    private lateinit var list: ListView
    private lateinit var emptyView: View
    private lateinit var emptyTitle: TextView
    private lateinit var emptyBody: TextView
    private lateinit var emptyAction: TextView
    private lateinit var emptyIcon: ImageView
    private lateinit var eqBars: EqBarsView
    private lateinit var subtitle: TextView
    private lateinit var searchBar: View
    private lateinit var searchInput: EditText
    private val tabViews = arrayOfNulls<View>(5)
    private lateinit var titleView: TextView
    private var mini: MiniPlayerView? = null
    private var panel: NowPlayingView? = null
    private lateinit var updateBanner: View
    private lateinit var updateBannerText: TextView
    private lateinit var updater: Updater

    /** The New design has no Artists tab. */
    private var newDesign = false
    private val searchHandler = Handler(Looper.getMainLooper())
    private val searchRebuild = Runnable {
        rebuild()
        list.setSelection(0)
    }
    private var tab = 0
    /** Null means the top of the folder tree. */
    private var folder: FolderTree.Node? = null
    private var openGroup: Library.Group? = null
    private var query = ""
    /** The tracks a tap on a song row plays from. */
    private var context: List<Track> = emptyList()
    private var restoreFolder: String? = null
    private var restoreGroup: String? = null
    private var permissionDenied = false
    private var scanning = false
    private var pending: ServiceAction? = null
    private var scrolledToPlaying = false

    // ---- lifecycle ------------------------------------------------------------------------

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        newDesign = Design.isNew(this)
        setContentView(if (newDesign) R.layout.activity_library_new else R.layout.activity_library)
        prepareWindow()
        library = Library.get(this)
        prefs = Prefs.get(this)

        list = findViewById(R.id.list)
        emptyView = findViewById(R.id.empty)
        emptyTitle = findViewById(R.id.empty_title)
        emptyBody = findViewById(R.id.empty_body)
        emptyAction = findViewById(R.id.empty_action)
        emptyIcon = findViewById(R.id.empty_icon)
        eqBars = findViewById(R.id.btn_eq)
        subtitle = findViewById(R.id.subtitle)
        titleView = findViewById(R.id.title)
        searchBar = findViewById(R.id.search_bar)
        searchInput = findViewById(R.id.search_input)
        mini = findViewById(R.id.mini)
        panel = findViewById(R.id.np)
        panel?.setMoreListener { t -> showSongMenu(t.title, listOf(t), true, true) }
        updater = Updater.get(this)
        updateBanner = findViewById(R.id.update_banner)
        updateBannerText = findViewById(R.id.update_banner_text)
        findViewById<View>(R.id.update_banner_action).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<View>(R.id.update_banner_close).setOnClickListener {
            updater.newerRelease()?.let { prefs.dismissUpdate(it.version) }
            refreshBanner()
        }
        tabViews[TAB_SONGS] = findViewById(R.id.tab_songs)
        tabViews[TAB_FOLDERS] = findViewById(R.id.tab_folders)
        tabViews[TAB_ALBUMS] = findViewById(R.id.tab_albums)
        tabViews[TAB_ARTISTS] = findViewById(R.id.tab_artists)   // null in the New design
        tabViews[TAB_FAVORITES] = findViewById(R.id.tab_favorites)

        adapter = RowAdapter(this, this)
        adapter.setMoreListener { row, _ -> onRowLongClick(row) }
        list.adapter = adapter
        list.setOnItemClickListener { _, v, position, _ ->
            Haptics.tap(v)
            onRowClick(adapter.getItem(position))
        }
        list.setOnItemLongClickListener { _, _, position, _ -> onRowLongClick(adapter.getItem(position)) }

        for (i in tabViews.indices) {
            val view = tabViews[i] ?: continue
            view.setOnClickListener { v ->
                Haptics.tap(v)
                selectTab(i)
            }
        }
        findViewById<View>(R.id.btn_search).setOnClickListener { toggleSearch() }
        // wide screens: the equalizer presets right beside the player
        findViewById<View>(R.id.btn_front_eq)?.setOnClickListener { v ->
            Haptics.tap(v)
            pickPreset()
        }
        // the car layout has no bottom bar
        findViewById<View>(R.id.btn_search_round)?.setOnClickListener { v ->
            Haptics.tap(v)
            toggleSearch()
        }
        findViewById<View>(R.id.search_close).setOnClickListener { closeSearch() }
        findViewById<View>(R.id.btn_eq).setOnClickListener {
            startActivity(Intent(this, EqualizerActivity::class.java))
        }
        findViewById<View>(R.id.btn_more).setOnClickListener { showMenu() }
        findViewById<View>(R.id.btn_queue)?.setOnClickListener {
            startActivity(Intent(this, QueueActivity::class.java))
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                query = s?.toString() ?: ""
                searchHandler.removeCallbacks(searchRebuild)
                if (query.trim().isEmpty()) {
                    rebuild()   // leaving the search is instant
                    list.setSelection(0)
                } else {
                    // The search is repeated when the typing pauses, not for every letter.
                    searchHandler.postDelayed(searchRebuild, SEARCH_PAUSE_MS.toLong())
                }
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        val kept = restartState(state)
        if (kept != null) {
            tab = skipHiddenTab(Fmt.clamp(kept.getInt(STATE_TAB, 0), 0, tabViews.size - 1))
            restoreFolder = kept.getString(STATE_FOLDER)
            restoreGroup = kept.getString(STATE_GROUP)
            query = kept.getString(STATE_QUERY, "")
            if (query.isNotEmpty()) {
                searchBar.visibility = View.VISIBLE
                if (searchInput.text.isEmpty()) searchInput.setText(query)
            }
            scrolledToPlaying = true   // the screen comes back where the user was, not at the playing song
        } else {
            tab = skipHiddenTab(Fmt.clamp(prefs.lastTab(), 0, tabViews.size - 1))
            // Opened again after being closed: back in the same folder, album or artist.
            restoreFolder = prefs.lastFolder()
            restoreGroup = prefs.lastGroup()
        }

        // TV: the glass tab bar, and moving around with the remote.
        TvSupport.glassTabs(findViewById(android.R.id.content), list)
        TvSupport.setUpList(list, { tabViews[tab] }, { findViewById(R.id.np_play) })

        library.addListener(this)
        if (Library.hasPermission(this)) {
            library.ensureLoaded()
        } else if (state == null) {
            requestPermission()
        }
        rebuild()
    }

    override fun onResume() {
        super.onResume()
        // Back from the system settings screen with the permission granted, or a new USB stick.
        if (Library.hasPermission(this)) {
            permissionDenied = false
            library.ensureLoaded()
        }
        rebuild()
    }

    override fun onStart() {
        super.onStart()
        updater.addListener(this)
        updater.autoCheckIfDue()
        refreshBanner()
    }

    override fun onStop() {
        updater.removeListener(this)
        super.onStop()
    }

    override fun onUpdaterChanged() {
        refreshBanner()
    }

    /** Shows "Version X is available" when a newer version is known and has not been dismissed. */
    private fun refreshBanner() {
        val newer = updater.newerRelease()
        val show = newer != null && newer.version != prefs.dismissedUpdate()
        updateBanner.visibility = if (show) View.VISIBLE else View.GONE
        if (show && newer != null) updateBannerText.text = getString(R.string.upd_banner_text, newer.version)
        offerUpdate(newer)
    }

    /** A pop-up while the app is in use, once for each new version. */
    private fun offerUpdate(newer: Release?) {
        if (newer == null || isFinishing || isDestroyed) return
        if (newer.version == prefs.promptedUpdate()) return
        prefs.setPromptedUpdate(newer.version)
        GlassDialog.alert(this)
            .icon(R.drawable.ic_system_update)
            .title(R.string.upd_popup_title)
            .message(getString(R.string.upd_popup_body, newer.version))
            .positive(R.string.upd_popup_now) {
                updater.download()
                startActivity(Intent(this, SettingsActivity::class.java))
            }
            .negative(R.string.upd_popup_later, null)
            .show()
    }

    override fun onDestroy() {
        searchHandler.removeCallbacks(searchRebuild)
        library.removeListener(this)
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        saveForRestart(out)
    }

    override fun saveForRestart(out: Bundle) {
        out.putInt(STATE_TAB, tab)
        out.putString(STATE_QUERY, query)
        folder?.let { out.putString(STATE_FOLDER, it.path) }
        openGroup?.let { out.putString(STATE_GROUP, it.key) }
    }

    override fun onServiceReady() {
        mini?.bind(service)
        panel?.bind(service)
        val a = pending
        val s = service
        if (a != null && s != null) {
            pending = null
            a.run(s)
        }
    }

    override fun onPlaybackUpdated() {
        val s = service ?: return
        adapter.setCurrentTrack(currentId())
        adapter.setPlaying(s.isPlaying())
        scrollToPlayingOnce()
        eqBars.setPlaying(s.isPlaying())
        mini?.refresh()
        panel?.refresh()
        // Songs on a USB drive would not open: offer "All files access" once (Settings keeps a row for it later).
        if (s.takeAllFilesHint() && !prefs.askedAllFiles() && !isFinishing) {
            prefs.setAskedAllFiles(true)
            Permissions.askForAllFiles(this)
        }
    }

    override fun onTick() {
        mini?.tick()
        panel?.tick()
    }

    override fun onFavoritesChanged() {
        rebuild()
    }

    override fun onLibraryChanged() {
        folder?.let { folder = FolderTree.find(library.folderRoot(), it.path) }
        openGroup?.let { openGroup = library.findGroup(tab == TAB_ALBUMS, it.key) }
        rebuild()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (searchBar.visibility == View.VISIBLE) {
            closeSearch()
            return
        }
        if (tab == TAB_FOLDERS && FolderTree.parentInView(currentFolder(), visibleRoot()) != null) {
            goUp()
            return
        }
        if ((tab == TAB_ALBUMS || tab == TAB_ARTISTS) && openGroup != null) {
            openGroup = null
            rebuild()
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    /** A tab that this design does not show (Artists in the New design) opens Songs instead. */
    private fun skipHiddenTab(t: Int): Int = if (tabViews[t] == null) TAB_SONGS else t

    // ---- permissions -------------------------------------------------------------------------

    private fun requestPermission() {
        Permissions.askForMusic(this, REQ_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode != REQ_PERMISSIONS) return
        if (Library.hasPermission(this)) {
            permissionDenied = false
            library.refresh()
        } else {
            permissionDenied = !shouldShowRequestPermissionRationale(Library.audioPermission())
        }
        rebuild()
    }

    private fun openAppSettings() {
        Permissions.askForSettings(
            this, R.drawable.ic_music_note, R.string.perm_music_off_title, R.string.perm_music_off_body, null,
        )
    }

    // ---- building the list ----------------------------------------------------------------------

    private fun visibleRoot(): FolderTree.Node = FolderTree.visibleRoot(library.folderRoot())

    private fun currentFolder(): FolderTree.Node = folder ?: visibleRoot()

    private fun plural(res: Int, n: Int): String = resources.getQuantityString(res, n, n)

    private fun rebuild() {
        if (library.isLoaded()) {
            restoreFolder?.let {
                folder = FolderTree.find(library.folderRoot(), it)
                restoreFolder = null
            }
            restoreGroup?.let {
                openGroup = library.findGroup(tab == TAB_ALBUMS, it)
                restoreGroup = null
            }
        }
        // Kept at every move, so it is there however the app gets closed.
        if (library.isLoaded()) prefs.setLastPlace(tab, folder?.path, openGroup?.key)
        val searching = query.trim().isNotEmpty()
        val shown = if (searching) TAB_SONGS else tab
        val rows = ArrayList<RowAdapter.Row>()
        var indexed = false
        when (shown) {
            TAB_FOLDERS -> addFolderRows(rows)
            TAB_ALBUMS -> addGroupRows(rows, true)
            TAB_ARTISTS -> addGroupRows(rows, false)
            TAB_FAVORITES -> addFavoriteRows(rows)
            else -> {
                val all = sorted(library.songs())
                val src = if (searching) searchResults(all) else all
                val numbers = IdentityHashMap<Track, Int>()
                if (searching) for (i in all.indices) numbers[all[i]] = i + 1
                context = src
                val letters = !searching && prefs.sortKey() == SortOrder.TITLE && !prefs.sortReverse()
                if (!searching && src.isNotEmpty()) {
                    rows.add(RowAdapter.Row.header("", "", "", true, TrackList(src)))   // Play and Shuffle
                }
                var lastLetter = ""
                for (i in src.indices) {
                    if (letters) {
                        val letter = Fmt.section(src[i].title)
                        if (letter != lastLetter) {
                            rows.add(RowAdapter.Row.section(letter))
                            lastLetter = letter
                        }
                    }
                    val row = RowAdapter.Row.track(src[i], RowAdapter.SUB_ARTIST_ALBUM, i)
                    if (searching) numbers[src[i]]?.let { row.number = it }   // its number in the Songs list
                    rows.add(row)
                }
                indexed = !searching && prefs.sortKey() == SortOrder.TITLE && !prefs.sortReverse()
            }
        }
        adapter.setRows(rows, indexed)
        // No fast-scroll handle: even while hidden it took the taps meant for a row's "more" button.
        list.isFastScrollEnabled = false
        for (i in tabViews.indices) tabViews[i]?.isSelected = i == shown
        titleView.setText(if (searching) R.string.search_title else TAB_TITLES[shown])
        updateSubtitle(shown)
        updateEmpty(searching, shown, rows.isEmpty())
        if (service != null) adapter.setCurrentTrack(currentId())
        scrollToPlayingOnce()
    }

    /** When the app is opened, the list starts at the song that was playing, not at the top. */
    private fun scrollToPlayingOnce() {
        if (scrolledToPlaying || service == null || !library.isLoaded() || adapter.count == 0) return
        val id = currentId()
        if (id < 0) return
        scrolledToPlaying = true
        for (i in 0 until adapter.count) {
            val r = adapter.getItem(i)
            if (r.type == RowAdapter.TRACK && r.track?.id == id) {
                list.post { list.setSelectionFromTop(maxOf(0, i - 1), 0) }
                return
            }
        }
    }

    /**
     * The id of the row that stands for the playing song. The Songs list shows a song once, so the row that
     * plays can be another row of the same song (from another folder, or the second row of a USB drive that
     * was mounted again): then the row of the same song in the list is the one that is marked.
     */
    private fun currentId(): Long {
        val t = service?.currentTrack() ?: return -1
        var same: Track? = null
        for (i in 0 until adapter.count) {
            val r = adapter.getItem(i)
            if (r.type != RowAdapter.TRACK) continue
            val rt = r.track ?: continue
            if (rt.id == t.id) return t.id
            if (same == null && Library.sameSong(rt, t)) same = rt
        }
        return same?.id ?: t.id
    }

    private fun addFolderRows(rows: MutableList<RowAdapter.Row>) {
        val vroot = visibleRoot()
        val node = currentFolder()
        val tracks = sorted(node.tracks)
        context = tracks
        if (node.total > 0) {
            var sub = plural(R.plurals.songs_count, node.total)
            if (node.children.isNotEmpty()) sub += SEP + plural(R.plurals.folders_count, node.children.size)
            val crumb = if (node === vroot && node.tracks.isEmpty()) {
                getString(R.string.all_folders)
            } else {
                FolderTree.breadcrumb(node)
            }
            rows.add(RowAdapter.Row.header(crumb, "", sub, true, node))
        }
        val up = FolderTree.parentInView(node, vroot)
        if (up != null) {
            val where = if (up === vroot && up.tracks.isEmpty()) {
                getString(R.string.all_folders)
            } else {
                FolderTree.breadcrumb(up)
            }
            rows.add(RowAdapter.Row.folder(getString(R.string.folder_up), where, R.drawable.ic_arrow_upward, null))
        }
        for (e in FolderTree.entries(node)) {
            rows.add(RowAdapter.Row.folder(e.label, plural(R.plurals.songs_count, e.node.total), R.drawable.ic_folder, e))
        }
        for (i in tracks.indices) {
            rows.add(RowAdapter.Row.track(tracks[i], RowAdapter.SUB_ARTIST_ALBUM, i))
        }
    }

    /** A number finds the song with that number in the Songs list; words find songs by name. */
    private fun searchResults(all: List<Track>): List<Track> {
        val q = query.trim()
        val found = sorted(library.search(q))
        if (q.isNotEmpty() && q.length <= 6 && q.matches(Regex("[0-9]+"))) {
            val n = q.toInt()
            if (n >= 1 && n <= all.size) {
                val byNumber = all[n - 1]
                val out = ArrayList<Track>(found.size + 1)
                out.add(byNumber)
                for (t in found) if (t !== byNumber) out.add(t)
                return out
            }
        }
        return found
    }

    private fun sorted(tracks: List<Track>): List<Track> = SortOrder.apply(tracks, prefs.sortKey(), prefs.sortReverse())

    /** Pick how the songs are ordered; the same choice is used in Songs, search and folders. */
    private fun showSortMenu() {
        val names = intArrayOf(
            R.string.sort_title, R.string.sort_artist, R.string.sort_album, R.string.sort_recent, R.string.sort_length,
        )
        val d = GlassDialog.sheet(this)
        for (key in names.indices) {
            val on = key == prefs.sortKey()
            d.item(R.drawable.ic_sort, (if (on) "✓ " else "") + getString(names[key])) {
                prefs.setSort(key, prefs.sortReverse())
                rebuild()
            }
        }
        d.item(R.drawable.ic_sort, (if (prefs.sortReverse()) "✓ " else "") + getString(R.string.sort_reverse)) {
            prefs.setSort(prefs.sortKey(), !prefs.sortReverse())
            rebuild()
        }
        d.show()
    }

    private fun addGroupRows(rows: MutableList<RowAdapter.Row>, albums: Boolean) {
        val group = openGroup
        if (group == null) {
            context = emptyList()
            for (g in if (albums) library.albums() else library.artists()) {
                rows.add(
                    RowAdapter.Row.group(
                        g.name, g.subtitle, if (albums) g.artTrack() else null,
                        if (albums) R.drawable.ic_album else R.drawable.ic_person, g,
                    ),
                )
            }
        } else {
            context = group.tracks
            rows.add(
                RowAdapter.Row.header(
                    getString(if (albums) R.string.label_album else R.string.label_artist),
                    group.name, group.subtitle, true, group,
                ),
            )
            for (i in group.tracks.indices) {
                rows.add(
                    RowAdapter.Row.track(group.tracks[i], if (albums) RowAdapter.SUB_ARTIST else RowAdapter.SUB_ALBUM, i),
                )
            }
        }
    }

    /** The favorites, newest first, under a header with Play and Shuffle. */
    private fun addFavoriteRows(rows: MutableList<RowAdapter.Row>) {
        val tracks = Favorites.get(this).tracks(library)
        context = tracks
        if (tracks.isEmpty()) return
        rows.add(RowAdapter.Row.header(null, "", plural(R.plurals.songs_count, tracks.size), true, TrackList(tracks)))
        for (i in tracks.indices) {
            rows.add(RowAdapter.Row.track(tracks[i], RowAdapter.SUB_ARTIST_ALBUM, i))
        }
    }

    private fun updateSubtitle(shown: Int) {
        if (shown == TAB_FAVORITES) {
            subtitle.text = ""   // the header row above the list says how many songs there are
            return
        }
        // The Folders tab lists every file, so it counts every file: a song kept on two drives
        // counts twice there, as it does in the "All folders" line under the title.
        val songs = if (shown == TAB_FOLDERS) library.tracks().size else library.songs().size
        if (songs == 0) {
            subtitle.text = ""
            return
        }
        subtitle.text = getString(
            R.string.pair, plural(R.plurals.songs_count, songs), plural(R.plurals.folders_count, library.folderCount()),
        )
    }

    private fun updateEmpty(searching: Boolean, shown: Int, rowsEmpty: Boolean) {
        val permitted = Library.hasPermission(this)
        var show = true
        emptyAction.visibility = View.VISIBLE
        emptyIcon.setImageResource(R.drawable.ic_music_note)
        if (!permitted) {
            emptyTitle.setText(R.string.empty_permission_title)
            emptyBody.setText(R.string.empty_permission_body)
            emptyAction.setText(
                if (permissionDenied) R.string.empty_permission_settings else R.string.empty_permission_action,
            )
            emptyAction.setOnClickListener {
                if (permissionDenied) openAppSettings() else requestPermission()
            }
        } else if (library.isLoaded() && library.songs().isEmpty()) {
            emptyTitle.setText(R.string.empty_none_title)
            emptyBody.setText(R.string.empty_none_body)
            emptyAction.setText(R.string.empty_none_action)
            emptyAction.setOnClickListener { startScan() }
        } else if (rowsEmpty && searching) {
            emptyTitle.setText(R.string.empty_search_title)
            emptyBody.setText(R.string.empty_search_body)
            emptyAction.visibility = View.GONE
        } else if (rowsEmpty && shown == TAB_FAVORITES && library.isLoaded()) {
            emptyIcon.setImageResource(R.drawable.ic_favorite_border)
            emptyTitle.setText(R.string.empty_fav_title)
            emptyBody.setText(R.string.empty_fav_body)
            emptyAction.visibility = View.GONE
        } else {
            show = false
        }
        emptyView.visibility = if (show) View.VISIBLE else View.GONE
        list.visibility = if (show) View.GONE else View.VISIBLE
    }

    /** A list of the equalizer presets; the chosen one is ticked. Opens the equalizer if there is none. */
    private fun pickPreset() {
        val fx = service?.effects()
        if (fx == null || !fx.hasEq()) {
            startActivity(Intent(this, EqualizerActivity::class.java))
            return
        }
        val sheet = GlassDialog.sheet(this).title(R.string.eq_title)
        for (i in 0 until EqPresets.COUNT) {
            val chosen = fx.isEnabled() && fx.preset() == i
            sheet.item(if (chosen) R.drawable.ic_bars else 0, getString(EqPresets.NAMES[i])) {
                if (!fx.isEnabled()) fx.setEnabled(true)
                fx.usePreset(i)
                fx.commit()
            }
        }
        sheet.show()
    }

    // ---- navigation ---------------------------------------------------------------------------------

    private fun selectTab(t: Int) {
        if (query.isNotEmpty()) {
            searchInput.setText("")   // triggers a rebuild through the text watcher
            hideSearchBar()
        }
        tab = t
        openGroup = null
        prefs.setLastTab(t)
        rebuild()
        list.setSelection(0)
    }

    private fun openFolder(node: FolderTree.Node) {
        folder = node
        rebuild()
        list.setSelection(0)
    }

    private fun goUp() {
        val up = FolderTree.parentInView(currentFolder(), visibleRoot()) ?: return
        folder = up
        rebuild()
        list.setSelection(0)
    }

    private fun toggleSearch() {
        if (searchBar.visibility == View.VISIBLE) {
            closeSearch()
            return
        }
        searchBar.visibility = View.VISIBLE
        searchInput.requestFocus()
        getSystemService(InputMethodManager::class.java)?.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeSearch() {
        searchInput.setText("")
        hideSearchBar()
    }

    private fun hideSearchBar() {
        searchBar.visibility = View.GONE
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(searchInput.windowToken, 0)
    }

    // ---- row actions ---------------------------------------------------------------------------------

    private fun onRowClick(r: RowAdapter.Row) {
        when (r.type) {
            RowAdapter.TRACK -> play(context, r.index, false)
            RowAdapter.FOLDER -> {
                val tag = r.tag
                if (tag is FolderTree.Entry) openFolder(tag.node) else goUp()
            }
            RowAdapter.GROUP -> {
                openGroup = r.tag as Library.Group
                rebuild()
                list.setSelection(0)
            }
        }
    }

    override fun onHeaderAction(row: RowAdapter.Row, shuffle: Boolean) {
        tracksOf(row)?.let { play(it, 0, shuffle) }
    }

    private fun onRowLongClick(r: RowAdapter.Row): Boolean {
        val tracks = tracksOf(r)
        if (tracks.isNullOrEmpty()) return false
        showSongMenu(r.title, tracks, r.type == RowAdapter.TRACK, false)
        return true
    }

    private fun play(tracks: List<Track>, index: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        val start = if (shuffle) Random().nextInt(tracks.size) else index
        withService { s -> s.playQueue(tracks, start, shuffle) }
    }

    private fun withService(a: ServiceAction) {
        val s = service
        if (s != null) a.run(s) else pending = a
    }

    // ---- overflow menu and scan ------------------------------------------------------------------

    private fun showMenu() {
        val sheet = GlassDialog.sheet(this).atTop()
            .item(R.drawable.ic_settings, R.string.menu_settings) {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
            .item(R.drawable.ic_sort, R.string.menu_sort) { showSortMenu() }
            .item(R.drawable.ic_refresh, R.string.menu_scan) { startScan() }
        if (service?.currentTrack() != null) {
            sheet.item(R.drawable.ic_timer, sleepLabel()) { showSleepMenu() }
        }
        sheet.show()
    }

    private fun startScan() {
        if (scanning) return
        if (!Library.hasPermission(this)) {
            requestPermission()
            return
        }
        scanning = true
        toast(R.string.scanning)
        val lib = library
        StorageScanner.scan(this, lib.knownPaths()) { requested ->
            scanning = false
            Toast.makeText(
                applicationContext,
                if (requested == 0) getString(R.string.scan_nothing_new)
                else resources.getQuantityString(R.plurals.scan_added, requested, requested),
                Toast.LENGTH_SHORT,
            ).show()
            lib.refresh()
        }
    }

    companion object {
        private const val TAB_SONGS = 0
        private const val TAB_FOLDERS = 1
        private const val TAB_ALBUMS = 2
        private const val TAB_ARTISTS = 3
        private const val TAB_FAVORITES = 4
        private const val REQ_PERMISSIONS = 1
        private const val SEP = " · "
        private val TAB_TITLES = intArrayOf(
            R.string.tab_songs, R.string.tab_folders, R.string.tab_albums, R.string.tab_artists, R.string.tab_favorites,
        )
        private const val STATE_TAB = "tab"
        private const val STATE_FOLDER = "folder"
        private const val STATE_GROUP = "group"
        private const val STATE_QUERY = "query"

        /** How long the typing must pause before the list is searched again. */
        const val SEARCH_PAUSE_MS = 180

        private fun tracksOf(r: RowAdapter.Row): List<Track>? {
            val tag = r.tag
            return when {
                r.type == RowAdapter.TRACK -> r.track?.let { listOf(it) }
                tag is FolderTree.Node -> FolderTree.flatten(tag)
                tag is FolderTree.Entry -> FolderTree.flatten(tag.node)
                tag is Library.Group -> tag.tracks
                tag is TrackList -> tag.tracks
                else -> null
            }
        }
    }
}
