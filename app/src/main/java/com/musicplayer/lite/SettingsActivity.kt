package com.musicplayer.lite

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Outline
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Appearance, library options, updates and a short About. */
open class SettingsActivity : BoundActivity(), Updater.Listener, MoreApps.Listener {
    private lateinit var prefs: Prefs
    private lateinit var library: Library
    private lateinit var updater: Updater
    private var scanning = false

    private var action: TextView? = null
    private var secondary: TextView? = null
    /** A picture is being read; another tap waits until it is done. */
    private var pictureBusy = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(if (Design.isNew(this)) R.layout.activity_settings_new else R.layout.activity_settings)
        prepareWindow()
        restoreScroll()
        prefs = Prefs.get(this)
        library = Library.get(this)
        updater = Updater.get(this)
        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }
        bindDesign()
        bindAppearance()
        bindTextSize()
        bindBackground()
        bindClarity()
        fitChoices()
        val ambient = setupRow(R.id.row_ambient, R.string.set_ambient, R.string.set_ambient_sub, true)
        ambient.isSaveEnabled = false   // the setting is read again below, never restored from an old state
        ambient.isChecked = prefs.glassBackground() == Appearance.BG_COVER
        ambient.setOnCheckedChangeListener { _, on ->
            applyBackground(if (on) Appearance.BG_COVER else Appearance.BG_PLAIN)
        }
        bindLibrary()
        bindUpdates()
        bindMoreApps()
        findViewById<TextView>(R.id.about_text).setText(R.string.about_body)
        val diag = (Library.get(this).drives().summary() + "\n" + Diag.summary(this)).trim()
        val diagView = findViewById<TextView>(R.id.diag_text)
        diagView.text = getString(R.string.set_diag) + "\n" + diag
        diagView.visibility = if (diag.isEmpty()) View.GONE else View.VISIBLE
        findViewById<View>(R.id.about_source).setOnClickListener { openUrl(repoUrl()) }
    }

    override fun onStart() {
        super.onStart()
        updater.addListener(this)
        MoreApps.addListener(this)
        render()
    }

    /** Says whether the permission is on (it is changed on Android's own page, so this is read again on return). */
    private fun refreshAllFilesRow() {
        val row = findViewById<View>(R.id.row_all_files)
        if (row == null || row.visibility != View.VISIBLE) return
        row.findViewById<TextView>(R.id.set_sub).setText(
            if (Permissions.hasAllFiles()) R.string.set_all_files_on else R.string.set_all_files_sub,
        )
    }

    override fun onResume() {
        super.onResume()
        refreshAllFilesRow()
        showMoreApps()   // an app may have been installed or removed meanwhile
        MoreApps.refresh(this)
        // Back from Android's "install unknown apps" screen with the permission granted: carry on.
        if (updater.state() == Updater.State.NEEDS_PERMISSION && Updater.canInstall(this)) {
            updater.install(this)
        }
    }

    override fun onStop() {
        updater.removeListener(this)
        MoreApps.removeListener(this)
        super.onStop()
    }

    override fun onUpdaterChanged() {
        render()
    }

    // ---- design ---------------------------------------------------------------------------------------

    /** Classic or New for the whole app, and Classic or New for the playing screen on its own. */
    private fun bindDesign() {
        val app = findViewById<RadioGroup>(R.id.design_group)
        app.check(if (prefs.design() == Design.NEW) R.id.design_new else R.id.design_classic)
        app.setOnCheckedChangeListener { g, id ->
            val chosen = if (id == R.id.design_new) Design.NEW else Design.CLASSIC
            if (chosen == prefs.design()) return@setOnCheckedChangeListener
            g.setOnCheckedChangeListener(null)   // the screen is rebuilt; keep the new choice as shown
            prefs.setDesign(chosen)
            restartSoft()
        }
        val player = findViewById<RadioGroup>(R.id.player_design_group)
        player.check(if (prefs.playerDesign() == Design.NEW) R.id.player_design_new else R.id.player_design_classic)
        player.setOnCheckedChangeListener { g, id ->
            val chosen = if (id == R.id.player_design_new) Design.NEW else Design.CLASSIC
            if (chosen == prefs.playerDesign()) return@setOnCheckedChangeListener
            g.setOnCheckedChangeListener(null)
            prefs.setPlayerDesign(chosen)
            restartSoft()
        }
    }

    // ---- appearance --------------------------------------------------------------------------------

    private fun bindAppearance() {
        val group = findViewById<RadioGroup>(R.id.theme_group)
        val mode = prefs.themeMode()
        group.check(
            when (mode) {
                Appearance.LIGHT -> R.id.theme_light
                Appearance.DARK -> R.id.theme_dark
                else -> R.id.theme_system
            },
        )
        group.setOnCheckedChangeListener { _, id ->
            val chosen = when (id) {
                R.id.theme_light -> Appearance.LIGHT
                R.id.theme_dark -> Appearance.DARK
                else -> Appearance.FOLLOW_DEVICE
            }
            if (chosen != prefs.themeMode()) {
                prefs.setThemeMode(chosen)
                restartSoft()
            }
        }

        // The device's own setting, not this app's override.
        val device = Resources.getSystem().configuration
        val deviceDark = (device.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        findViewById<TextView>(R.id.theme_system_now).text = getString(
            R.string.theme_system_now,
            getString(if (deviceDark) R.string.mode_dark else R.string.mode_light),
        )

        if (findViewById<View>(R.id.row_glass) != null) {   // the New design's Settings has no switch: it is always glass
            val glass = setupRow(R.id.row_glass, R.string.set_glass, R.string.set_glass_sub, true)
            glass.isChecked = prefs.glass()
            glass.setOnCheckedChangeListener { _, on ->
                prefs.setGlass(on)
                restartSoft()
            }
            if (Design.isNew(this)) {
                glass.setOnCheckedChangeListener(null)
                glass.isChecked = true
                glass.isEnabled = false
            }
        }

        val vibrate = setupRow(R.id.row_vibrate, R.string.set_vibrate, R.string.set_vibrate_sub, true)
        vibrate.isChecked = prefs.vibrate()
        vibrate.setOnCheckedChangeListener { b, on ->
            prefs.setVibrate(on)
            if (on) Haptics.tap(b)
        }
        val buzz = setupRow(
            R.id.row_vibrate_playing, R.string.set_vibrate_playing, R.string.set_vibrate_playing_sub, true,
        )
        buzz.isChecked = prefs.vibratePlaying()
        buzz.setOnCheckedChangeListener { b, on ->
            prefs.setVibratePlaying(on)
            if (on) Haptics.tap(b)
        }
        val tapSkip = setupRow(R.id.row_cover_tap, R.string.set_cover_tap, R.string.set_cover_tap_sub, true)
        tapSkip.isChecked = prefs.coverSwipe()
        tapSkip.setOnCheckedChangeListener { _, on -> prefs.setCoverSwipe(on) }
    }

    /** On a wide screen the round choices keep a handy width instead of running across the whole screen. */
    private fun fitChoices() {
        val choices = intArrayOf(R.id.design_group, R.id.player_design_group, R.id.theme_group, R.id.text_size_group, R.id.clarity_group)
        for (id in choices) setWidth(id, R.dimen.choice_width)
        for (id in intArrayOf(R.id.bg_group, R.id.bar_style_group)) setWidth(id, R.dimen.tiles_width)
    }

    /** Gives a view the width of a dimension; 0 leaves it as wide as its card. */
    private fun setWidth(viewId: Int, dimen: Int) {
        val width = resources.getDimensionPixelSize(dimen)
        if (width > 0) findViewById<View>(viewId).layoutParams.width = width
    }

    /** Text size: Automatic, Normal, Large or Largest. The screen is drawn again at once in the new size. */
    private fun bindTextSize() {
        val ids = intArrayOf(R.id.text_auto, R.id.text_normal, R.id.text_large, R.id.text_largest)   // in the order of TextSize
        val g = findViewById<RadioGroup>(R.id.text_size_group)
        g.check(ids[prefs.textSize()])
        g.setOnCheckedChangeListener { group, id ->
            val chosen = ids.indexOf(id)
            if (chosen < 0 || chosen == prefs.textSize()) return@setOnCheckedChangeListener
            group.setOnCheckedChangeListener(null)
            prefs.setTextSize(chosen)
            restartSoft()
        }
    }

    /** How see-through the glass panels are: Clear, Soft or Frosted. */
    private fun bindClarity() {
        val ids = intArrayOf(R.id.clarity_clear, R.id.clarity_soft, R.id.clarity_frosted)
        val g = findViewById<RadioGroup>(R.id.clarity_group)
        g.check(ids[prefs.glassClarity()])
        g.setOnCheckedChangeListener { group, id ->
            for (i in ids.indices) {
                if (ids[i] == id && i != prefs.glassClarity()) {
                    group.setOnCheckedChangeListener(null)
                    prefs.setGlassClarity(i)
                    restartSoft()   // every panel is drawn again with the new transparency
                }
            }
        }
    }

    // ---- glass background --------------------------------------------------------------------------

    private fun bindBackground() {
        val group = findViewById<RadioGroup>(R.id.bg_group)
        group.check(idForBackground(prefs.glassBackground()))
        refreshBackgroundTexts()
        group.setOnCheckedChangeListener { _, id ->
            val chosen = backgroundForId(id)
            if (chosen == prefs.glassBackground()) return@setOnCheckedChangeListener
            if (chosen == Appearance.BG_PICTURE && !BackgroundStore.has(this, BackgroundStore.KIND_PICTURE)) {
                group.check(idForBackground(prefs.glassBackground()))   // applied once a picture is picked
                pickPicture()
            } else if (chosen == Appearance.BG_WALLPAPER &&
                !BackgroundStore.has(this, BackgroundStore.KIND_WALLPAPER)
            ) {
                group.check(idForBackground(prefs.glassBackground()))   // applied once the wallpaper is read
                useWallpaper()
            } else {
                applyBackground(chosen)
            }
        }
        findViewById<View>(R.id.bg_pick).setOnClickListener { pickPicture() }
        findViewById<View>(R.id.bg_wallpaper_update).setOnClickListener { useWallpaper() }
    }

    private fun refreshBackgroundTexts() {
        val hasPicture = BackgroundStore.has(this, BackgroundStore.KIND_PICTURE)
        val hasWallpaper = BackgroundStore.has(this, BackgroundStore.KIND_WALLPAPER)
        findViewById<TextView>(R.id.bg_picture_sub).setText(
            if (hasPicture) R.string.set_bg_picture_set else R.string.set_bg_picture_none,
        )
        findViewById<TextView>(R.id.bg_pick).setText(if (hasPicture) R.string.set_bg_change else R.string.set_bg_choose)
        findViewById<TextView>(R.id.bg_wallpaper_sub).setText(
            when {
                !hasWallpaper -> R.string.set_bg_wallpaper_none
                prefs.wallpaperIsColors() -> R.string.set_bg_wallpaper_colors
                else -> R.string.set_bg_wallpaper_picture
            },
        )
        findViewById<View>(R.id.bg_wallpaper_update).visibility = if (hasWallpaper) View.VISIBLE else View.GONE
    }

    private fun applyBackground(background: Int) {
        // Show the new choice as selected before the screen is rebuilt. Android saves that state and puts
        // it back in the new screen; if it still showed the old choice, restoring it would undo this one.
        val group = findViewById<RadioGroup>(R.id.bg_group)
        group.setOnCheckedChangeListener(null)
        group.check(idForBackground(background))
        prefs.setGlassBackground(background)
        restartSoft()
    }

    private fun pickPicture() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/*")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(pick, REQ_PICK)
        } catch (e: ActivityNotFoundException) {
            toast(R.string.bg_pick_failed)
        }
    }

    private fun useWallpaper() {
        Permissions.askForWallpaper(this, { readWallpaper() }, null)
    }

    private fun readWallpaper() {
        // Up to Android 12 the wallpaper picture needs the storage permission; later versions give
        // apps only its colours, which readWallpaper falls back to.
        if (Build.VERSION.SDK_INT <= 32 &&
            checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), REQ_WALLPAPER)
            return
        }
        readWallpaperNow()
    }

    private fun readWallpaperNow() {
        if (pictureBusy) return
        pictureBusy = true
        val app = applicationContext
        Thread {
            val result = BackgroundStore.saveWallpaper(app)
            runOnUiThread {
                pictureBusy = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (result == BackgroundStore.FAILED) {
                    toast(R.string.bg_wallpaper_failed)
                    return@runOnUiThread
                }
                prefs.setWallpaperIsColors(result == BackgroundStore.COLORS)
                applyBackground(Appearance.BG_WALLPAPER)
            }
        }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (pictureBusy) return
        pictureBusy = true
        val app = applicationContext
        Thread {
            val ok = BackgroundStore.savePicture(app, uri)
            runOnUiThread {
                pictureBusy = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (ok) applyBackground(Appearance.BG_PICTURE) else toast(R.string.bg_pick_failed)
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode != REQ_WALLPAPER) return
        // Granted: read the picture. Refused: the wallpaper's colours are still available.
        readWallpaperNow()
    }

    // ---- library ------------------------------------------------------------------------------------

    private fun bindLibrary() {
        val showAll = setupRow(R.id.row_show_all, R.string.set_show_all, R.string.set_show_all_sub, true)
        showAll.isChecked = prefs.showAllAudio()
        showAll.setOnCheckedChangeListener { _, on ->
            prefs.setShowAllAudio(on)
            library.refresh()
        }

        val scan = findViewById<View>(R.id.row_scan)
        setupRow(R.id.row_scan, R.string.set_scan, R.string.set_scan_sub, false)
        scan.setOnClickListener { startScan() }

        // Android 11 and newer: the special permission that some car radios need to play from a USB drive.
        val allFiles = findViewById<View>(R.id.row_all_files)
        if (!Permissions.allFilesNeeded()) {
            allFiles.visibility = View.GONE
        } else {
            setupRow(R.id.row_all_files, R.string.set_all_files, R.string.set_all_files_sub, false)
            allFiles.setOnClickListener { Permissions.openAllFilesSettings(this) }
            refreshAllFilesRow()
        }
    }

    private fun startScan() {
        if (scanning) return
        if (!Library.hasPermission(this)) {
            Toast.makeText(applicationContext, R.string.empty_permission_title, Toast.LENGTH_SHORT).show()
            return
        }
        scanning = true
        Toast.makeText(applicationContext, R.string.scanning, Toast.LENGTH_SHORT).show()
        val lib = library
        val before = lib.tracks().size
        StorageScanner.scan(this, lib.knownPaths()) { requested ->
            scanning = false
            lib.drives().lookAgain()
            lib.refreshThen {
                val n = maxOf(requested, lib.tracks().size - before)   // also the songs of a drive that came back
                Toast.makeText(
                    applicationContext,
                    if (n == 0) getString(R.string.scan_nothing_new)
                    else resources.getQuantityString(R.plurals.scan_added, n, n),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    // ---- updates ------------------------------------------------------------------------------------

    private fun bindUpdates() {
        setupRow(R.id.row_version, 0, 0, false)
        val action = findViewById<TextView>(R.id.upd_action)
        val secondary = findViewById<TextView>(R.id.upd_secondary)
        this.action = action
        this.secondary = secondary

        val auto = setupRow(R.id.row_auto, R.string.upd_auto, R.string.upd_auto_sub, true)
        auto.isChecked = prefs.autoUpdateCheck()
        auto.setOnCheckedChangeListener { _, on -> prefs.setAutoUpdateCheck(on) }

        if (Appearance.glass(this)) {
            action.background = Glass.pill(this, true)
            secondary.background = Glass.pill(this, false)
        }
        action.setOnClickListener { onActionClicked() }
        secondary.setOnClickListener {
            val r = updater.release()
            openUrl(if (r != null && r.pageUrl.isNotEmpty()) r.pageUrl else repoUrl() + "/releases")
        }
    }

    private fun onActionClicked() {
        when (updater.state()) {
            Updater.State.AVAILABLE -> updater.download()
            Updater.State.DOWNLOADING -> updater.cancelDownload()
            Updater.State.READY -> updater.install(this)
            Updater.State.NEEDS_PERMISSION ->
                Permissions.askForInstall(this) { Updater.openInstallPermissionSettings(this) }
            Updater.State.ERROR -> if (updater.newerRelease() != null) updater.download() else updater.check(false)
            Updater.State.CHECKING, Updater.State.VERIFYING, Updater.State.INSTALLING -> {}
            else -> updater.check(false)
        }
    }

    // ---- the maker's other apps ----------------------------------------------------------------------

    /** One row for each app: its picture, what it does, and a button text that says what a tap does. */
    private fun bindMoreApps() {
        val card = findViewById<LinearLayout>(R.id.more_apps)
        for (app in MoreApps.ALL) {
            val row = layoutInflater.inflate(R.layout.row_app, card, false)
            row.tag = app
            val picture = row.findViewById<ImageView>(R.id.app_picture)
            picture.setImageResource(app.picture)
            picture.clipToOutline = true
            picture.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, view.width * 0.23f)
                }
            }
            row.findViewById<TextView>(R.id.app_name).text = app.name
            row.setOnClickListener { MoreApps.press(this, app) }
            if (Appearance.glass(this)) Glass.decorate(row.findViewById(R.id.app_action))
            card.addView(row)
        }
        showMoreApps()
    }

    /** Writes what fits each app now, without drawing the rows again, so the remote's cursor stays. */
    private fun showMoreApps() {
        val card = findViewById<LinearLayout>(R.id.more_apps)
        for (i in 0 until card.childCount) {
            val row = card.getChildAt(i)
            val app = row.tag as? MoreApps.App ?: continue
            row.findViewById<TextView>(R.id.app_line).text = MoreApps.line(this, app)
            row.findViewById<TextView>(R.id.app_action).text = MoreApps.action(this, app)
        }
    }

    override fun onMoreAppsChanged() {
        showMoreApps()
    }

    private fun render() {
        if (action == null) return
        renderUpdate(this, findViewById(android.R.id.content), updater.status())
    }

    private fun setupRow(rowId: Int, title: Int, sub: Int, withSwitch: Boolean): Switch =
        setupRow(findViewById(android.R.id.content), rowId, title, sub, withSwitch)

    private fun repoUrl(): String = "https://github.com/" + getString(R.string.update_repo)

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (ignored: ActivityNotFoundException) {
            // No browser on this device.
        }
    }

    companion object {
        private const val REQ_PICK = 9100
        private const val REQ_WALLPAPER = 9101

        private fun backgroundForId(id: Int): Int = when (id) {
            R.id.bg_cover -> Appearance.BG_COVER
            R.id.bg_picture -> Appearance.BG_PICTURE
            R.id.bg_wallpaper -> Appearance.BG_WALLPAPER
            else -> Appearance.BG_PLAIN
        }

        private fun idForBackground(background: Int): Int = when (background) {
            Appearance.BG_COVER -> R.id.bg_cover
            Appearance.BG_PICTURE -> R.id.bg_picture
            Appearance.BG_WALLPAPER -> R.id.bg_wallpaper
            else -> R.id.bg_plain
        }

        /** Fills the update card from a snapshot. Static, so it can be tried with any state. */
        @JvmStatic
        fun renderUpdate(c: Context, root: View, s: Updater.Status) {
            val r = s.release
            val versionRow = root.findViewById<View>(R.id.row_version)
            val action = root.findViewById<TextView>(R.id.upd_action)
            val secondary = root.findViewById<TextView>(R.id.upd_secondary)
            val notesTitle = root.findViewById<TextView>(R.id.upd_notes_title)
            val notes = root.findViewById<TextView>(R.id.upd_notes)
            val hint = root.findViewById<TextView>(R.id.upd_hint)
            val progress = root.findViewById<ProgressBar>(R.id.upd_progress)
            versionRow.findViewById<TextView>(R.id.set_title).text = c.getString(R.string.upd_version, s.currentVersion)

            val status: String
            var actionText = R.string.upd_check
            var actionEnabled = true
            var showNotes = false
            var showProgress = false
            var indeterminate = false
            var hintText: String? = null
            var showSecondary = false

            when (s.state) {
                Updater.State.CHECKING -> {
                    status = c.getString(R.string.upd_checking)
                    actionEnabled = false
                }
                Updater.State.UP_TO_DATE -> status = c.getString(R.string.upd_up_to_date) + checkedSuffix(c, s.lastCheck)
                Updater.State.NONE_PUBLISHED -> status = c.getString(R.string.upd_none)
                Updater.State.AVAILABLE -> {
                    status = availableText(c, r)
                    actionText = R.string.upd_download
                    showNotes = r != null && cleanNotes(r).isNotEmpty()
                    showSecondary = r != null
                }
                Updater.State.DOWNLOADING -> {
                    status = c.getString(R.string.upd_downloading, s.percent)
                    actionText = R.string.upd_cancel
                    showProgress = true
                }
                Updater.State.VERIFYING -> {
                    status = c.getString(R.string.upd_verifying)
                    actionText = R.string.upd_download
                    actionEnabled = false
                    showProgress = true
                    indeterminate = true
                }
                Updater.State.READY -> {
                    status = c.getString(R.string.upd_ready)
                    actionText = R.string.upd_install
                }
                Updater.State.NEEDS_PERMISSION -> {
                    status = c.getString(R.string.upd_allow_title)
                    hintText = c.getString(R.string.upd_allow_body)
                    actionText = R.string.upd_allow_action
                }
                Updater.State.INSTALLING -> {
                    status = c.getString(R.string.upd_installing)
                    actionText = R.string.upd_install
                    actionEnabled = false
                }
                Updater.State.ERROR -> {
                    status = if (s.errorRes == R.string.upd_err_install) {
                        c.getString(R.string.upd_err_install, s.errorDetail)
                    } else {
                        c.getString(s.errorRes)
                    }
                    actionText = R.string.upd_retry
                    showSecondary = r != null
                }
                else -> status = if (s.lastCheck == 0L) {
                    c.getString(R.string.upd_never)
                } else {
                    checkedSuffix(c, s.lastCheck).trim()
                }
            }

            val sub = versionRow.findViewById<TextView>(R.id.set_sub)
            sub.text = status
            sub.visibility = View.VISIBLE
            action.setText(actionText)
            action.isEnabled = actionEnabled
            action.alpha = if (actionEnabled) 1f else 0.5f
            secondary.setText(R.string.upd_view)
            secondary.visibility = if (showSecondary) View.VISIBLE else View.GONE

            notesTitle.visibility = if (showNotes) View.VISIBLE else View.GONE
            notes.visibility = if (showNotes) View.VISIBLE else View.GONE
            if (showNotes && r != null) notes.text = cleanNotes(r)

            progress.visibility = if (showProgress) View.VISIBLE else View.GONE
            progress.isIndeterminate = indeterminate
            if (showProgress && !indeterminate) progress.progress = s.percent

            hint.visibility = if (hintText == null) View.GONE else View.VISIBLE
            if (hintText != null) hint.text = hintText
        }

        private fun availableText(c: Context, r: Release?): String {
            if (r == null) return ""
            return if (r.apkSize > 0) {
                c.getString(R.string.upd_available_size, r.version, Fmt.size(r.apkSize))
            } else {
                c.getString(R.string.upd_available, r.version)
            }
        }

        private fun checkedSuffix(c: Context, lastCheck: Long): String {
            if (lastCheck == 0L) return ""
            val whenText = DateUtils.getRelativeTimeSpanString(
                lastCheck, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
            )
            return "\n" + c.getString(R.string.upd_checked, whenText)
        }

        /** Release notes are Markdown; show them as plain text. */
        private fun cleanNotes(r: Release): String =
            r.notes.replace(Regex("(?m)^#+\\s*"), "").replace("**", "").replace("`", "").trim()

        /** Sets a settings row's texts and shows its switch when it has one. */
        @JvmStatic
        fun setupRow(root: View, rowId: Int, title: Int, sub: Int, withSwitch: Boolean): Switch {
            val row = root.findViewById<View>(rowId)
            badge(row, rowId)
            val titleView = row.findViewById<TextView>(R.id.set_title)
            if (title != 0) titleView.setText(title)
            val subView = row.findViewById<TextView>(R.id.set_sub)
            if (sub != 0) {
                subView.setText(sub)
                subView.visibility = View.VISIBLE
            }
            val toggle = row.findViewById<Switch>(R.id.set_switch)
            // Every row's switch has the same id, so Android would copy one switch's saved position onto the
            // others when the screen is rebuilt. Each switch is set from its own saved setting instead.
            toggle.isSaveEnabled = false
            if (withSwitch) {
                toggle.visibility = View.VISIBLE
                row.setOnClickListener { toggle.toggle() }
            }
            return toggle
        }

        /** A small round icon in front of a row, so each option is easy to find. Plain in Classic, coloured in New. */
        private fun badge(row: View, rowId: Int) {
            val (icon, color) = when (rowId) {
                R.id.row_ambient -> R.drawable.ic_music_note to 0xFFAF52DE.toInt()
                R.id.row_glass -> R.drawable.ic_image to 0xFF5856D6.toInt()
                R.id.row_vibrate -> R.drawable.ic_more_horiz to 0xFFFF9500.toInt()
                R.id.row_vibrate_playing -> R.drawable.ic_music_note to 0xFFFF2D55.toInt()
                R.id.row_cover_tap -> R.drawable.ic_skip_next to 0xFF32ADE6.toInt()
                R.id.row_show_all -> R.drawable.ic_queue_music to 0xFF8E8E93.toInt()
                R.id.row_scan -> R.drawable.ic_refresh to 0xFF34C759.toInt()
                R.id.row_all_files -> R.drawable.ic_folder to 0xFFFF9500.toInt()
                R.id.row_auto -> R.drawable.ic_system_update to 0xFFFF3B30.toInt()
                R.id.row_version -> R.drawable.ic_info to 0xFF8E8E93.toInt()
                else -> return
            }
            val view = row.findViewById<ImageView>(R.id.set_icon) ?: return
            view.setImageResource(icon)
            if (Design.isNew(row.context)) {
                view.setBackgroundResource(R.drawable.n_bg_set_icon)
                view.background.mutate().setTint(color)
                view.imageTintList = ColorStateList.valueOf(Color.WHITE)
            }
            view.visibility = View.VISIBLE
        }
    }
}
