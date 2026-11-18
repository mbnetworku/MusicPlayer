package com.musicplayer.lite

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {

    @Test
    fun readsVersionsWithOrWithoutAV() {
        assertArrayEquals(intArrayOf(1, 2, 3), Release.parseVersion("1.2.3"))
        assertArrayEquals(intArrayOf(1, 2, 3), Release.parseVersion("v1.2.3"))
        assertArrayEquals(intArrayOf(1, 2, 0), Release.parseVersion("1.2"))
        assertArrayEquals(intArrayOf(2, 0, 0), Release.parseVersion("V2"))
    }

    @Test
    fun ignoresSuffixesAndGarbage() {
        assertArrayEquals(intArrayOf(1, 2, 0), Release.parseVersion("1.2.0-beta.1"))
        assertArrayEquals(intArrayOf(0, 0, 0), Release.parseVersion(""))
        assertArrayEquals(intArrayOf(0, 0, 0), Release.parseVersion(null))
        assertArrayEquals(intArrayOf(0, 0, 0), Release.parseVersion("latest"))
    }

    @Test
    fun comparesNumbersNotText() {
        assertTrue(Release.isNewer("1.10.0", "1.9.9"))
        assertTrue(Release.isNewer("2.0.0", "1.99.99"))
        assertTrue(Release.isNewer("v1.0.1", "1.0.0"))
        assertFalse(Release.isNewer("1.0.0", "1.0.0"))
        assertFalse(Release.isNewer("1.0", "1.0.0"))
        assertFalse(Release.isNewer("1.0.0", "1.0.1"))
        assertEquals(0, Release.compare("v1.2.3", "1.2.3"))
    }

    @Test
    fun formatsDownloadSizes() {
        assertEquals("512 B", Fmt.size(512))
        assertEquals("93 KB", Fmt.size(95_257))
        assertEquals("2.1 MB", Fmt.size(2_202_009))
    }
}
