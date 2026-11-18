package com.musicplayer.lite

import android.Manifest
import android.app.Application
import org.junit.Assert.assertArrayEquals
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
import org.robolectric.shadows.ShadowDialog

/** Which permissions each Android version needs, and the glass question that comes before them. */
@RunWith(RobolectricTestRunner::class)
class PermissionsTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        TestMedia.resetSingletons()
        app = RuntimeEnvironment.getApplication()
    }

    @Test
    fun musicPermissionsDependOnTheAndroidVersion() {
        assertArrayEquals(
            "Android 8 to 12: storage", arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            Permissions.musicPermissions(26),
        )
        assertArrayEquals(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), Permissions.musicPermissions(32))
        assertArrayEquals(
            "Android 13+: audio files only, no notification question",
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO),
            Permissions.musicPermissions(33),
        )
    }

    @Test
    fun writeAccessIsNeededOnOlderAndroidOnly() {
        assertFalse("Android 9 without the grant", Permissions.hasWrite(28, false))
        assertTrue("Android 9 with the grant", Permissions.hasWrite(28, true))
        assertFalse("Android 10 without the grant", Permissions.hasWrite(29, false))
        assertTrue("Android 11 asks per delete instead", Permissions.hasWrite(30, false))
        assertTrue(Permissions.hasWrite(35, false))
    }

    @Test
    fun thisPhoneNeedsNoWriteAccessBecauseTheTestRunsOnAndroid15() {
        assertTrue(Permissions.hasWrite(app))
    }

    @Test
    fun musicAccessIsAskedForDirectlyWithoutAPopUpOfOurOwn() {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).create().start().resume().visible().get()
        ShadowDialog.reset()   // a pop-up left over from an earlier test
        Permissions.askForMusic(a, 7)
        assertEquals(
            "Android's own question comes straight away", Manifest.permission.READ_MEDIA_AUDIO,
            shadowOf(a).lastRequestedPermission.requestedPermissions[0],
        )
        assertNull("no pop-up of ours", ShadowDialog.getLatestDialog())
    }
}
