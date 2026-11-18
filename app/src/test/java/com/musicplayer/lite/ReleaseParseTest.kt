package com.musicplayer.lite

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Runs under Robolectric because it needs the real org.json, not the empty stub. */
@RunWith(RobolectricTestRunner::class)
class ReleaseParseTest {

    @Test
    fun readsTheFileAndItsChecksum() {
        val r = Release.parse(release("", "\"sha256:ABCDEF0123\"", "\"## New\\n- thing\""))
        assertEquals("1.2.0", r.version)
        assertEquals("MusicPlayer-1.2.0.apk", r.apkName)
        assertEquals(APK, r.apkUrl)
        assertEquals(95257L, r.apkSize)
        assertEquals("abcdef0123", r.sha256)
        assertEquals("https://github.com/o/r/releases/tag/v1.2.0", r.pageUrl)
        assertEquals("## New\n- thing", r.notes)
    }

    @Test
    fun jsonNullIsMissingNotTheWordNull() {
        val r = Release.parse(release("", "null", "null"))
        assertNull(r.sha256)
        assertEquals("", r.notes)
    }

    @Test
    fun findsASeparateChecksumFile() {
        val sumAsset = "{\"name\":\"MusicPlayer-1.2.0.apk.sha256\",\"size\":90," +
            "\"browser_download_url\":\"" + APK + ".sha256\",\"digest\":null},"
        val r = Release.parse(release(sumAsset, "null", "\"\""))
        assertEquals("$APK.sha256", r.sha256Url)
        assertEquals("the .apk is chosen, not the checksum file", "MusicPlayer-1.2.0.apk", r.apkName)
    }

    @Test
    fun aReleaseWithoutAnAppFileIsRefused() {
        val json = "{\"tag_name\":\"v1.2.0\",\"assets\":[{\"name\":\"notes.txt\"," +
            "\"browser_download_url\":\"https://x/notes.txt\"}]}"
        try {
            Release.parse(json)
            fail("expected NO_FILE")
        } catch (e: Release.ParseException) {
            assertEquals(Release.ParseException.NO_FILE, e.kind)
        }
    }

    @Test
    fun aReleaseWithoutATagIsRefused() {
        try {
            Release.parse("{\"assets\":[]}")
            fail("expected BAD_RESPONSE")
        } catch (e: Release.ParseException) {
            assertEquals(Release.ParseException.BAD_RESPONSE, e.kind)
        }
    }

    @Test(expected = JSONException::class)
    fun notJsonIsRefused() {
        Release.parse("<html>rate limited</html>")
    }

    private companion object {
        const val APK = "https://github.com/o/r/releases/download/v1.2.0/MusicPlayer-1.2.0.apk"

        fun release(extraAsset: String, digest: String, body: String): String =
            "{\"tag_name\":\"v1.2.0\",\"html_url\":\"https://github.com/o/r/releases/tag/v1.2.0\"," +
                "\"body\":" + body + ",\"draft\":false,\"prerelease\":false,\"assets\":[" +
                extraAsset +
                "{\"name\":\"MusicPlayer-1.2.0.apk\",\"size\":95257,\"browser_download_url\":\"" + APK + "\"," +
                "\"digest\":" + digest + "}]}"
    }
}
