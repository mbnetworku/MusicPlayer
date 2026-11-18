package com.musicplayer.lite

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings

/**
 * Every permission question starts with a liquid-glass pop-up that says why the permission is
 * needed. "Allow" then shows Android's own question; "Not allowed" leaves the feature off.
 * What each Android version needs differs, so it is decided here in one place.
 */
object Permissions {

    /** Reading music. Nothing else is asked at the start. */
    @JvmStatic
    @SuppressLint("InlinedApi")   // the newer permissions are only listed on the versions that have them
    fun musicPermissions(sdk: Int): Array<String> =
        if (sdk >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    /** Asks Android for the music permission straight away: no pop-up of our own comes first. */
    @JvmStatic
    fun askForMusic(a: Activity, requestCode: Int) {
        a.requestPermissions(musicPermissions(Build.VERSION.SDK_INT), requestCode)
    }

    /** Android 10 and older need write access to delete a file the app did not create. */
    @JvmStatic
    fun hasWrite(c: Context): Boolean = hasWrite(
        Build.VERSION.SDK_INT,
        c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED,
    )

    /** Android 11 and newer never need it (the system asks per delete); older versions need the grant. */
    @JvmStatic
    fun hasWrite(sdk: Int, granted: Boolean): Boolean = sdk >= 30 || granted

    @JvmStatic
    fun askForWrite(a: Activity, requestCode: Int, denied: Runnable?) {
        GlassDialog.alert(a)
            .icon(R.drawable.ic_delete)
            .title(R.string.perm_write_title)
            .message(R.string.perm_write_body)
            .positive(R.string.perm_allow) {
                a.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), requestCode)
            }
            .negative(R.string.perm_deny, denied)
            .show()
    }

    /** Android will not ask again: explain, and offer this app's page in Android settings. */
    @JvmStatic
    fun askForSettings(a: Activity, icon: Int, title: Int, body: Int, declined: Runnable?) {
        GlassDialog.alert(a)
            .icon(icon)
            .title(title)
            .message(body)
            .positive(R.string.perm_open_settings) { openAppSettings(a) }
            .negative(R.string.perm_not_now, declined)
            .show()
    }

    /** Before sending the user to Android's "install unknown apps" page for updates. */
    @JvmStatic
    fun askForInstall(a: Activity, proceed: Runnable?) {
        GlassDialog.alert(a)
            .icon(R.drawable.ic_system_update)
            .title(R.string.perm_install_title)
            .message(R.string.perm_install_body)
            .positive(R.string.perm_allow, proceed)
            .negative(R.string.perm_deny, null)
            .show()
    }

    /** Before reading the device wallpaper for the glass background. */
    @JvmStatic
    fun askForWallpaper(a: Activity, proceed: Runnable?, declined: Runnable?) {
        GlassDialog.alert(a)
            .icon(R.drawable.ic_image)
            .title(R.string.perm_wallpaper_title)
            .message(R.string.perm_wallpaper_body)
            .positive(R.string.perm_allow, proceed)
            .negative(R.string.perm_deny, declined)
            .show()
    }

    // ---- all files access (optional) -------------------------------------------------------------------

    /** Android 11 and newer have this special permission; older versions do not need it. */
    @JvmStatic
    fun allFilesNeeded(): Boolean = Build.VERSION.SDK_INT >= 30

    /** For the tests: pretend the permission is on or off. Null uses Android's answer. */
    @JvmField
    var allFilesForTests: Boolean? = null

    @JvmStatic
    fun hasAllFiles(): Boolean {
        allFilesForTests?.let { return it }
        return try {
            Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()
        } catch (e: RuntimeException) {
            false   // a radio whose system cannot answer: treat it as not allowed, and never crash the player
        }
    }

    /** Opens Android's own page where the user allows or refuses access to all files. */
    @JvmStatic
    fun openAllFilesSettings(a: Activity) {
        try {
            a.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", a.packageName, null)),
            )
        } catch (e: ActivityNotFoundException) {
            try {
                a.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (ignored: ActivityNotFoundException) {
                openAppSettings(a)   // a radio without that page: the app's general page
            }
        }
    }

    /** Explains why, then opens that page. Asked once on its own; Settings has a row for later. */
    @JvmStatic
    fun askForAllFiles(a: Activity) {
        GlassDialog.alert(a)
            .icon(R.drawable.ic_folder)
            .title(R.string.perm_allfiles_title)
            .message(R.string.perm_allfiles_body)
            .positive(R.string.perm_open_settings) { openAllFilesSettings(a) }
            .negative(R.string.perm_not_now, null)
            .show()
    }

    @JvmStatic
    fun openAppSettings(a: Activity) {
        a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.packageName, null)))
    }
}
