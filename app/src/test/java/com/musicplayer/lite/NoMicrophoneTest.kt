package com.musicplayer.lite

import android.content.pm.PackageManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The app never asks for the microphone. */
@RunWith(RobolectricTestRunner::class)
class NoMicrophoneTest {
    @Test
    fun theAppDoesNotRequestRecordAudio() {
        val app = RuntimeEnvironment.getApplication()
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        assertNotNull(info.requestedPermissions)
        assertFalse(info.requestedPermissions!!.contains("android.permission.RECORD_AUDIO"))
    }
}
