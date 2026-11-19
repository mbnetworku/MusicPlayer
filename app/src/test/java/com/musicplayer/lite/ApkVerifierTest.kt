package com.musicplayer.lite

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** The checks that run on a downloaded file before Android is asked to install it. */
@RunWith(RobolectricTestRunner::class)
class ApkVerifierTest {

    @Test
    fun aNewerVersionSignedWithTheSameKeyIsAccepted() {
        assertEquals(0, judge(ME, "1.2.0", keys("A"), keys("A")))
    }

    @Test
    fun anotherAppIsRefused() {
        assertEquals(R.string.upd_err_wrong_app, judge("com.other.app", "9.0.0", keys("A"), keys("A")))
    }

    @Test
    fun aVersionThatIsNotNewerIsRefused() {
        assertEquals(R.string.upd_err_old, judge(ME, "1.1.0", keys("A"), keys("A")))
        assertEquals(R.string.upd_err_old, judge(ME, "1.0.9", keys("A"), keys("A")))
        assertEquals(R.string.upd_err_old, judge(ME, null, keys("A"), keys("A")))
    }

    @Test
    fun aDifferentSigningKeyIsRefusedWithAClearMessage() {
        assertEquals(R.string.upd_err_signature, judge(ME, "1.2.0", keys("B"), keys("A")))
    }

    @Test
    fun anyCertificateInCommonIsEnough() {
        // Key rotation: the new file proves it may use the old key as well as a new one.
        assertEquals(0, judge(ME, "1.2.0", keys("A", "B"), keys("A")))
        assertEquals(0, judge(ME, "1.2.0", keys("B"), keys("A", "B")))
    }

    @Test
    fun whenACertificateCannotBeReadAndroidDecides() {
        assertEquals(0, judge(ME, "1.2.0", keys(), keys("A")))
        assertEquals(0, judge(ME, "1.2.0", keys("A"), keys()))
    }

    @Test
    fun theOrderOfTheChecksPutsTheMostUsefulMessageFirst() {
        // Wrong app wins over everything, an old version wins over a key mismatch.
        assertEquals(R.string.upd_err_wrong_app, judge("com.other.app", "0.1", keys("B"), keys("A")))
        assertEquals(R.string.upd_err_old, judge(ME, "1.0.0", keys("B"), keys("A")))
    }

    @Test
    fun aFileThatIsNotAnAppIsInvalid() {
        val c = RuntimeEnvironment.getApplication()
        val junk = File.createTempFile("not-an-apk", ".apk")
        junk.writeText("this is not an apk")
        assertEquals(R.string.upd_err_invalid, ApkVerifier.check(c, junk, "1.1.0"))
        assertEquals(R.string.upd_err_invalid, ApkVerifier.check(c, File(junk.parentFile, "missing.apk"), "1.1.0"))
    }

    private companion object {
        const val ME = "com.musicplayer.lite"

        fun keys(vararg names: String): Set<String> = names.toHashSet()

        fun judge(pkg: String, version: String?, archiveKeys: Set<String>, installedKeys: Set<String>): Int =
            ApkVerifier.judge(ME, pkg, version, "1.1.0", archiveKeys, installedKeys)
    }
}
