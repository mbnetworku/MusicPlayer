package com.musicplayer.lite

import android.content.ContentUris
import android.provider.MediaStore
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

/** Tells Robolectric's fake MediaPlayer that the test songs exist, so they can "play". */
object FakePlayback {
    @JvmStatic
    fun register() {
        for (s in TestMedia.SONGS.toList() + TestMedia.EXTRA) {
            val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, s[0] as Long)
            ShadowMediaPlayer.addMediaInfo(
                DataSource.toDataSource(RuntimeEnvironment.getApplication(), uri),
                ShadowMediaPlayer.MediaInfo(s[5] as Int, 0),
            )
        }
    }
}
