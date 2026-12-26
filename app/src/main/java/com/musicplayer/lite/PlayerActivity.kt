package com.musicplayer.lite

import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.view.View

/** Full-screen Now Playing for phones and portrait screens. */
class PlayerActivity : BoundActivity() {
    private var player: NowPlayingView? = null
    private var eqBars: EqBarsView? = null
    private var swipeDown: SwipeDownToClose? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (resources.getBoolean(R.bool.split_layout)) {
            // Car and tablet landscape: the library screen already shows the player.
            finish()
            return
        }
        setContentView(R.layout.activity_player)
        prepareWindow()
        val np = findViewById<NowPlayingView>(R.id.np)
        player = np
        np.setMoreListener { t -> showSongMenu(t.title, listOf(t), true, true) }
        np.setPictureListener { barsMenu().show() }
        swipeDown = SwipeDownToClose(this)
        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_queue).setOnClickListener { startActivity(Intent(this, QueueActivity::class.java)) }
        val bars = findViewById<EqBarsView>(R.id.btn_eq)
        eqBars = bars
        bars.setOnClickListener { startActivity(Intent(this, EqualizerActivity::class.java)) }
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (swipeDown?.onTouch(e) == true) return true
        return super.dispatchTouchEvent(e)
    }

    override fun onServiceReady() {
        player?.bind(service)
    }

    override fun onPlaybackUpdated() {
        player?.refresh()
        val s = service
        if (s != null) eqBars?.setPlaying(s.isPlaying())
    }

    override fun onTick() {
        player?.tick()
    }
}
