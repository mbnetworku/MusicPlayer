package com.musicplayer.lite

import android.app.Application
import android.content.pm.PackageInfo
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Settings > More apps: every app is listed, and its button says what fits this device. */
@RunWith(RobolectricTestRunner::class)
class MoreAppsTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
        Prefs.get(app).setAutoUpdateCheck(false)   // no look at GitHub from a test
    }

    /** Pretends that an app is installed. */
    private fun install(pkg: String, version: String) {
        val info = PackageInfo()
        info.packageName = pkg
        info.versionName = version
        shadowOf(app.packageManager).installPackage(info)
    }

    /** The button texts of the rows in Settings, by app name. */
    private fun buttons(): Map<String, String> {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().visible().get()
        val card = a.findViewById<LinearLayout>(R.id.more_apps)
        return (0 until card.childCount).map { card.getChildAt(it) }.associate {
            it.findViewById<TextView>(R.id.app_name).text.toString() to it.findViewById<TextView>(R.id.app_action).text.toString()
        }
    }

    @Test
    fun offersEveryAppThatIsNotInstalled() {
        assertEquals(
            mapOf("YouTV Plus" to "Download", "File Manager Plus" to "Download", "Apple TV Home" to "Download", "AirPlay TV" to "Download"),
            buttons(),
        )
    }

    @Test
    fun knowsInstalledAppsAndDoesNotOfferAirPlayTwice() {
        install("com.younew.tv", "33.35")
        install("com.mb.appletvlauncher", "1.5.6-modern")
        assertEquals(
            mapOf("YouTV Plus" to "Installed", "File Manager Plus" to "Download", "Apple TV Home" to "Installed", "AirPlay TV" to "Built in"),
            buttons(),
        )
    }
}
