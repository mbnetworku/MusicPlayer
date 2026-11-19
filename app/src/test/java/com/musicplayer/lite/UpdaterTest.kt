package com.musicplayer.lite

import android.app.Application
import android.content.pm.PackageInstaller
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Random
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** The whole update flow against a local server that pretends to be GitHub. */
@RunWith(RobolectricTestRunner::class)
class UpdaterTest {
    private lateinit var app: Application
    private lateinit var server: TestServer
    private lateinit var dir: File
    private val commits = AtomicInteger()
    private lateinit var apkBytes: ByteArray
    private lateinit var apkSha: String

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        TestMedia.resetSingletons()
        server = TestServer()
        dir = Files.createTempDirectory("updates").toFile()
        apkBytes = ByteArray(300 * 1024)
        Random(1).nextBytes(apkBytes)
        apkSha = ReleaseApi.hex(MessageDigest.getInstance("SHA-256").digest(apkBytes))
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun releaseJson(tag: String, digest: String, sumFile: Boolean): String {
        val apk = server.base() + "/download/app.apk"
        val sum = if (sumFile) {
            "{\"name\":\"app.apk.sha256\",\"size\":70,\"browser_download_url\":\"" + server.base() +
                "/download/app.apk.sha256\",\"digest\":null},"
        } else {
            ""
        }
        return "{\"tag_name\":\"" + tag + "\",\"html_url\":\"https://example.org/r\",\"body\":\"## Notes\"," +
            "\"assets\":[" + sum + "{\"name\":\"app.apk\",\"size\":" + apkBytes.size +
            ",\"browser_download_url\":\"" + apk + "\",\"digest\":" + digest + "}]}"
    }

    private fun updater(current: String, allowInsecure: Boolean, verifierResult: Int): Updater {
        val config = Updater.Config(server.base(), REPO, allowInsecure, dir, current,
            { _, _, _ -> verifierResult }, { _, _ -> commits.incrementAndGet() })
        val u = Updater(app, config)
        Updater.replaceForTests(u)
        return u
    }

    private fun publish(tag: String, digest: String, sumFile: Boolean) {
        server.text("/repos/$REPO/releases/latest", 200, releaseJson(tag, digest, sumFile))
        server.bytes("/download/app.apk", apkBytes)
    }

    private fun filesLeft(): Int = dir.listFiles()?.size ?: 0

    @Test
    fun findsANewerRelease() {
        publish("v1.2.0", "\"sha256:$apkSha\"", false)
        val u = updater("1.1.0", true, 0)
        assertEquals(Updater.State.IDLE, u.state())
        u.check(false)
        assertEquals(Updater.State.CHECKING, u.state())
        waitFor(u, Updater.State.AVAILABLE)
        assertEquals("1.2.0", u.newerRelease()!!.version)
        assertTrue(u.lastCheck() > 0)
    }

    @Test
    fun saysYouAreUpToDate() {
        publish("v1.1.0", "null", false)
        val u = updater("1.1.0", true, 0)
        u.check(false)
        waitFor(u, Updater.State.UP_TO_DATE)
        assertNull(u.newerRelease())
    }

    @Test
    fun noReleaseYetIsNotAnError() {
        server.text("/repos/$REPO/releases/latest", 404, "{\"message\":\"Not Found\"}")
        val u = updater("1.1.0", true, 0)
        u.check(false)
        waitFor(u, Updater.State.NONE_PUBLISHED)
    }

    @Test
    fun rateLimitGivesAClearMessage() {
        server.text("/repos/$REPO/releases/latest", 403, "{\"message\":\"rate limit\"}")
        val u = updater("1.1.0", true, 0)
        u.check(false)
        waitFor(u, Updater.State.ERROR)
        assertEquals(R.string.upd_err_limit, u.errorRes())
    }

    @Test
    fun unreachableServerGivesANetworkMessage() {
        // Port 1 is reserved and nothing listens there, so the connection is refused. (A port that was
        // only just closed could be handed to another program in between.)
        val config = Updater.Config("http://127.0.0.1:1", REPO, true, dir, "1.1.0",
            { _, _, _ -> 0 }, { _, _ -> commits.incrementAndGet() })
        val u = Updater(app, config)
        Updater.replaceForTests(u)
        u.check(false)
        waitFor(u, Updater.State.ERROR)
        assertEquals(R.string.upd_err_network, u.errorRes())
    }

    @Test
    fun anAutomaticCheckStaysSilentWhenItFails() {
        server.text("/repos/$REPO/releases/latest", 500, "boom")
        val u = updater("1.1.0", true, 0)
        u.check(true)
        waitFor(u, Updater.State.IDLE)
    }

    @Test
    fun downloadsVerifiesAndGetsReady() {
        publish("v1.2.0", "\"sha256:$apkSha\"", false)
        val u = updater("1.1.0", true, 0)
        u.check(false)
        waitFor(u, Updater.State.AVAILABLE)
        u.download()
        assertEquals(Updater.State.DOWNLOADING, u.state())
        waitFor(u, Updater.State.READY)
        val saved = File(dir, "MusicPlayer-1.2.0.apk")
        assertTrue(saved.isFile)
        assertEquals(apkBytes.size.toLong(), saved.length())
        assertFalse("no half-finished file is left", File(dir, "download.part").exists())
    }

    @Test
    fun usesTheChecksumFileWhenGithubGivesNoDigest() {
        publish("v1.2.0", "null", true)
        server.text("/download/app.apk.sha256", 200, "$apkSha  app.apk\n")
        val u = updater("1.1.0", true, 0)
        u.check(false)
        waitFor(u, Updater.State.AVAILABLE)
        u.download()
        waitFor(u, Updater.State.READY)
    }

    @Test
    fun aWrongChecksumDeletesTheFile() {
        publish("v1.2.0", "\"sha256:" + "0".repeat(64) + "\"", false)
        val u = updater("1.1.0", true, 0)
        u.check(false)
        waitFor(u, Updater.State.AVAILABLE)
        u.download()
        waitFor(u, Updater.State.ERROR)
        assertEquals(R.string.upd_err_checksum, u.errorRes())
        assertEquals("nothing left behind", 0, filesLeft())
    }

    @Test
    fun aFileTheVerifierRejectsIsDeleted() {
        publish("v1.2.0", "\"sha256:$apkSha\"", false)
        val u = updater("1.1.0", true, R.string.upd_err_signature)
        u.check(false)
        waitFor(u, Updater.State.AVAILABLE)
        u.download()
        waitFor(u, Updater.State.ERROR)
        assertEquals(R.string.upd_err_signature, u.errorRes())
        assertFalse(File(dir, "MusicPlayer-1.2.0.apk").exists())
    }

    @Test
    fun productionRefusesPlainHttp() {
        publish("v1.2.0", "null", false)
        val u = updater("1.1.0", false, 0) // allowInsecure = false, like the real app
        u.check(false)
        waitFor(u, Updater.State.ERROR)
        assertEquals(R.string.upd_err_insecure, u.errorRes())
    }

    @Test
    fun aDownloadCanBeCancelled() {
        publish("v1.2.0", "null", false)
        server.slowBytes("/download/app.apk", apkBytes, 80)
        val u = updater("1.1.0", true, 0)
        u.check(false)
        waitFor(u, Updater.State.AVAILABLE)
        u.download()
        val end = System.currentTimeMillis() + 5_000
        while (u.percent() == 0 && System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
        assertTrue("download started", u.percent() > 0)
        u.cancelDownload()
        waitFor(u, Updater.State.AVAILABLE)
        assertEquals(0, filesLeft())
    }

    @Test
    fun aNewerReleaseIsRememberedOffline() {
        publish("v1.2.0", "null", false)
        val first = updater("1.1.0", true, 0)
        first.check(false)
        waitFor(first, Updater.State.AVAILABLE)

        server.close()
        val second = updater("1.1.0", true, 0)
        assertEquals("shown again straight away, with no network", Updater.State.AVAILABLE, second.state())
        assertEquals("1.2.0", second.newerRelease()!!.version)
    }

    @Test
    fun onceInstalledTheRememberedReleaseIsNoLongerNewer() {
        publish("v1.2.0", "null", false)
        val first = updater("1.1.0", true, 0)
        first.check(false)
        waitFor(first, Updater.State.AVAILABLE)
        val upgraded = updater("1.2.0", true, 0)
        assertNull(upgraded.newerRelease())
        assertEquals(Updater.State.IDLE, upgraded.state())
    }

    @Test
    fun automaticChecksAreThrottledAndCanBeSwitchedOff() {
        publish("v1.1.0", "null", false)
        val prefs = Prefs.get(app)
        val u = updater("1.1.0", true, 0)

        prefs.setAutoUpdateCheck(false)
        u.autoCheckIfDue()
        assertEquals("switched off: no request", 0, server.requests.get())

        prefs.setAutoUpdateCheck(true)
        u.autoCheckIfDue()
        waitFor(u, Updater.State.UP_TO_DATE)
        val afterFirst = server.requests.get()
        assertEquals(1, afterFirst)

        u.autoCheckIfDue() // checked a moment ago: not due again for a day
        ShadowLooper.idleMainLooper()
        assertEquals(afterFirst, server.requests.get())
    }

    @Test
    fun installNeedsPermissionBeforeItCommits() {
        publish("v1.2.0", "\"sha256:$apkSha\"", false)
        val u = updater("1.1.0", true, 0)
        u.check(false)
        waitFor(u, Updater.State.AVAILABLE)
        u.download()
        waitFor(u, Updater.State.READY)

        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().get()
        shadowOf(a.packageManager).setCanRequestPackageInstalls(false)
        u.install(a)
        assertEquals(Updater.State.NEEDS_PERMISSION, u.state())
        assertEquals(0, commits.get())

        shadowOf(a.packageManager).setCanRequestPackageInstalls(true)
        u.install(a)
        val end = System.currentTimeMillis() + 5_000
        while (commits.get() == 0 && System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
        assertEquals(1, commits.get())
        assertEquals(Updater.State.INSTALLING, u.state())

        // Android says the user declined: back to ready. Then success clears everything.
        u.onInstallResult(PackageInstaller.STATUS_FAILURE_ABORTED, "declined")
        assertEquals(Updater.State.READY, u.state())
        u.onInstallResult(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, "conflict")
        assertEquals(R.string.upd_err_signature, u.errorRes())
    }

    private companion object {
        const val REPO = "owner/app"

        fun waitFor(u: Updater, wanted: Updater.State) {
            val end = System.currentTimeMillis() + 10_000
            while (u.state() != wanted && System.currentTimeMillis() < end) {
                ShadowLooper.idleMainLooper()
                Thread.sleep(10)
            }
            ShadowLooper.idleMainLooper()
            assertEquals(wanted, u.state())
        }
    }
}
