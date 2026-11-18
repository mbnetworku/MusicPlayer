package com.musicplayer.lite

import android.app.Application
import android.view.View
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLooper
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class SettingsActivityTest {
    private lateinit var app: Application
    private lateinit var prefs: Prefs
    private lateinit var server: TestServer

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
        prefs = Prefs.get(app)
        server = TestServer()
        val service = Robolectric.buildService(PlaybackService::class.java).create().get()
        TestMedia.exposeService(app, service)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun useUpdater(current: String): Updater {
        val dir = Files.createTempDirectory("settings-updates").toFile()
        val config = Updater.Config(server.base(), "o/r", true, dir, current, { _, _, _ -> 0 }, { _, _ -> })
        val u = Updater(app, config)
        Updater.replaceForTests(u)
        return u
    }

    private fun open(): ActivityController<SettingsActivity> =
        Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().visible()

    @Test
    fun startsOnTheDefaults() {
        useUpdater("1.1.0")
        val a = open().get()
        val group = a.findViewById<RadioGroup>(R.id.theme_group)
        assertEquals(R.id.theme_system, group.checkedRadioButtonId)
        assertTrue("says what the device is using", text(a, R.id.theme_system_now).contains("mode"))
        assertTrue("liquid glass is on by default", switchIn(a, R.id.row_glass).isChecked)
        assertFalse(switchIn(a, R.id.row_show_all).isChecked)
        assertTrue("automatic update checks start on", switchIn(a, R.id.row_auto).isChecked)
        assertEquals(
            "Version 1.1.0",
            a.findViewById<View>(R.id.row_version).findViewById<TextView>(R.id.set_title).text.toString(),
        )
        assertEquals("Check for updates", text(a, R.id.upd_action))
    }

    @Test
    fun choosingAThemeIsSaved() {
        useUpdater("1.1.0")
        val a = open().get()
        val group = a.findViewById<RadioGroup>(R.id.theme_group)
        group.check(R.id.theme_dark)
        assertEquals(Appearance.DARK, prefs.themeMode())
        group.check(R.id.theme_light)
        assertEquals(Appearance.LIGHT, prefs.themeMode())
        group.check(R.id.theme_system)
        assertEquals(Appearance.FOLLOW_DEVICE, prefs.themeMode())
    }

    @Test
    fun theGlassSwitchIsSaved() {
        useUpdater("1.1.0")
        val a = open().get()
        switchIn(a, R.id.row_glass).isChecked = true
        assertTrue(prefs.glass())
    }

    @Test
    fun libraryAndUpdateSwitchesAreSaved() {
        useUpdater("1.1.0")
        val a = open().get()
        switchIn(a, R.id.row_show_all).isChecked = true
        assertTrue(prefs.showAllAudio())
        switchIn(a, R.id.row_auto).isChecked = false
        assertFalse(prefs.autoUpdateCheck())
    }

    @Test
    fun checkingForUpdatesShowsTheResult() {
        server.text(
            "/repos/o/r/releases/latest", 200,
            "{\"tag_name\":\"v1.1.0\",\"assets\":[{\"name\":\"a.apk\"," +
                "\"browser_download_url\":\"" + server.base() + "/a.apk\",\"size\":10}]}",
        )
        val u = useUpdater("1.1.0")
        val a = open().get()
        a.findViewById<View>(R.id.upd_action).performClick()
        waitFor(u, Updater.State.UP_TO_DATE)
        assertTrue(sub(a, R.id.row_version).startsWith("You have the latest version."))
    }

    @Test
    fun aNewerVersionOffersTheDownloadWithItsNotes() {
        val json = "{\"tag_name\":\"v9.9.9\",\"html_url\":\"https://example.org\",\"body\":\"## New\\n- Faster\"," +
            "\"assets\":[{\"name\":\"a.apk\",\"browser_download_url\":\"" + server.base() +
            "/a.apk\",\"size\":2202009}]}"
        prefs.saveUpdateCheck(System.currentTimeMillis(), json)
        useUpdater("1.1.0")
        val a = open().get()
        assertEquals("Download and install", text(a, R.id.upd_action))
        assertTrue(sub(a, R.id.row_version).contains("9.9.9"))
        assertTrue(sub(a, R.id.row_version).contains("2.1 MB"))
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.upd_notes).visibility)
        assertTrue(text(a, R.id.upd_notes).contains("Faster"))
        assertFalse("markdown marks are removed", text(a, R.id.upd_notes).contains("##"))
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.upd_secondary).visibility)
    }

    @Test
    fun errorsAreShownWithATryAgainButton() {
        server.text("/repos/o/r/releases/latest", 403, "{}")
        val u = useUpdater("1.1.0")
        val a = open().get()
        a.findViewById<View>(R.id.upd_action).performClick()
        waitFor(u, Updater.State.ERROR)
        assertTrue(sub(a, R.id.row_version).contains("limiting requests"))
        assertEquals("Try again", text(a, R.id.upd_action))
    }

    private companion object {
        fun waitFor(u: Updater, state: Updater.State) {
            val end = System.currentTimeMillis() + 10_000
            while (u.state() != state && System.currentTimeMillis() < end) {
                ShadowLooper.idleMainLooper()
                Thread.sleep(10)
            }
        }

        fun switchIn(a: SettingsActivity, rowId: Int): Switch =
            a.findViewById<View>(rowId).findViewById(R.id.set_switch)

        fun text(a: SettingsActivity, id: Int): String = a.findViewById<TextView>(id).text.toString()

        fun sub(a: SettingsActivity, rowId: Int): String =
            a.findViewById<View>(rowId).findViewById<TextView>(R.id.set_sub).text.toString()
    }
}
