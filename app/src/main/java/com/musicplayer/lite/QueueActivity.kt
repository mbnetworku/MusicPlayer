package com.musicplayer.lite

import android.os.Bundle
import android.view.View
import android.widget.ListView
import android.widget.TextView

/** The play order: tap a song to jump to it, long-press to remove it. */
class QueueActivity : BoundActivity() {
    private lateinit var adapter: RowAdapter
    private lateinit var list: ListView
    private lateinit var glide: ListGlide
    private lateinit var empty: View
    private lateinit var subtitle: TextView
    private var shownVersion = -1
    /** The song the list last moved to; each new song moves the list once. */
    private var followed: Track? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.activity_queue)
        prepareWindow()
        list = findViewById(R.id.list)
        empty = findViewById(R.id.empty)
        subtitle = findViewById(R.id.subtitle)
        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }

        adapter = RowAdapter(this, null)
        list.adapter = adapter
        glide = ListGlide(list)
        list.setOnItemClickListener { _, _, position, _ ->
            service?.skipToQueueItem(adapter.getItem(position).index)
        }
        list.setOnItemLongClickListener { _, _, position, _ ->
            val index = adapter.getItem(position).index
            GlassDialog.sheet(this).title(adapter.getItem(position).title)
                .destructiveItem(R.drawable.ic_close, R.string.action_remove) { service?.removeFromQueue(index) }
                .show()
            true
        }
    }

    override fun onFavoritesChanged() {
        adapter.refreshFavorites()
    }

    override fun onPlaybackUpdated() {
        val s = service ?: return
        adapter.setPlaying(s.isPlaying())
        val q = s.queue()
        if (q.version() != shownVersion) {
            shownVersion = q.version()
            val tracks = q.tracks()
            val rows = ArrayList<RowAdapter.Row>(tracks.size)
            for (i in tracks.indices) {
                rows.add(RowAdapter.Row.track(tracks[i], RowAdapter.SUB_ARTIST_ALBUM, i))
            }
            adapter.setRows(rows, false)
            subtitle.text = resources.getQuantityString(R.plurals.songs_count, tracks.size, tracks.size)
        }
        adapter.setCurrentIndex(q.position())
        empty.visibility = if (q.size() == 0) View.VISIBLE else View.GONE
        val song = q.current()
        if (song != null && song !== followed) {
            val first = followed == null
            followed = song
            if (first) {
                list.setSelection(maxOf(0, q.position() - 2))
            } else {
                list.post { if (!PlayingRow.isOnScreen(list, q.position())) glide.to(q.position()) }
            }
        }
    }
}
