package com.musicplayer.lite

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.SectionIndexer
import android.widget.TextView

/** One adapter for every list: songs, folders, albums, artists and the play queue. */
class RowAdapter(private val context: Context, private val headerListener: HeaderListener?) : BaseAdapter(), SectionIndexer {

    fun interface HeaderListener {
        fun onHeaderAction(row: Row, shuffle: Boolean)
    }

    /** The "more" button at the end of a row (the same actions as a long press). */
    fun interface MoreListener {
        fun onMore(row: Row, anchor: View)
    }

    class Row private constructor(
        @JvmField val type: Int,
        @JvmField val title: String,
        /** Second line for folder, group and header rows; tracks build theirs from [subMode]. */
        @JvmField val sub: String,
        /** Header only: small label above the title. */
        @JvmField val path: String?,
        /** Header only: show Play all and Shuffle. */
        @JvmField val actions: Boolean,
        /** Track rows, and group rows that show album art. */
        @JvmField val track: Track?,
        @JvmField val subMode: Int,
        /** Position of the track inside the list a tap plays from. */
        @JvmField val index: Int,
        /** Icon for folder rows and for groups without art. */
        @JvmField val icon: Int,
        @JvmField val tag: Any?,
    ) {
        /** The number shown in front of a song; 0 means index + 1. */
        @JvmField var number = 0

        /** Songs, albums, artists and folders have songs behind them, so they have a menu. */
        fun hasMenu(): Boolean = type == TRACK || type == GROUP || (type == FOLDER && tag != null)

        companion object {
            @JvmStatic
            fun track(t: Track, subMode: Int, index: Int): Row = Row(TRACK, t.title, "", null, false, t, subMode, index, 0, null)

            @JvmStatic
            fun folder(title: String, sub: String, icon: Int, tag: Any?): Row =
                Row(FOLDER, title, sub, null, false, null, 0, -1, icon, tag)

            @JvmStatic
            fun group(title: String, sub: String, art: Track?, icon: Int, tag: Any?): Row =
                Row(GROUP, title, sub, null, false, art, 0, -1, icon, tag)

            @JvmStatic
            fun header(path: String?, title: String, sub: String, actions: Boolean, tag: Any?): Row =
                Row(HEADER, title, sub, path, actions, null, 0, -1, 0, tag)

            @JvmStatic
            fun section(letter: String): Row = Row(SECTION, letter, "", null, false, null, 0, -1, 0, null)
        }
    }

    private class ItemHolder(v: View) {
        val art: ImageView = v.findViewById(R.id.row_art)
        val playing: EqBarsView = v.findViewById(R.id.row_playing)
        val favorite: View = v.findViewById(R.id.row_fav)
        val more: View = v.findViewById(R.id.row_more)
        val title: TextView = v.findViewById(R.id.row_title)
        val sub: TextView = v.findViewById(R.id.row_sub)
        val number: TextView = v.findViewById(R.id.row_number)
    }

    private class HeaderHolder(v: View) {
        val path: TextView = v.findViewById(R.id.hdr_path)
        val title: TextView = v.findViewById(R.id.hdr_title)
        val sub: TextView = v.findViewById(R.id.hdr_sub)
        val actions: View = v.findViewById(R.id.hdr_actions)
        val play: View = v.findViewById(R.id.hdr_play)
        val shuffle: View = v.findViewById(R.id.hdr_shuffle)
    }

    private val inflater: LayoutInflater = LayoutInflater.from(context)
    private var moreListener: MoreListener? = null
    private val artPx: Int = context.resources.getDimensionPixelSize(R.dimen.row_art)
    private val accent: Int = Design.accent(context)
    private val primary: Int = context.getColor(R.color.text_primary)
    private val secondary: Int = context.getColor(R.color.text_secondary)
    private val accentTint: ColorStateList = ColorStateList.valueOf(accent)
    /** The song that is playing keeps its own colour (red in Classic), so it is easy to find; buttons stay plain. */
    private val nowPlayingColor: Int = if (Design.isNew(context)) accent else context.getColor(R.color.accent_text)
    private val primaryTint: ColorStateList = ColorStateList.valueOf(primary)
    private val newDesign: Boolean = Design.isNew(context)
    private val artBackground: Int = Design.drawableRes(context, R.attr.appArt, R.drawable.bg_art)
    private val tileBackground: Int = Design.drawableRes(context, R.attr.appTile, R.drawable.bg_tile)
    private val glass: Boolean = Appearance.glass(context)
    private val favorites: Favorites = Favorites.get(context)

    private var rows: List<Row> = emptyList()
    private var currentId = -1L
    /** The playing song itself: a folder, album or artist that holds it is marked too. */
    private var currentTrack: Track? = null
    /** The music is playing (the bars on the current row move) or paused (they rest). */
    private var playing = false
    /** When set (the queue screen), the playing row is picked by position, not by track id. */
    private var currentIndex = -1

    private var sections: Array<Any> = arrayOf()
    private var sectionStart = IntArray(0)
    private var sectionOfRow = IntArray(0)

    fun setMoreListener(l: MoreListener?) {
        moreListener = l
        notifyDataSetChanged()
    }

    fun setRows(newRows: List<Row>, indexed: Boolean) {
        rows = newRows
        if (indexed) {
            buildSections()
        } else {
            sections = arrayOf()
            sectionStart = IntArray(0)
            sectionOfRow = IntArray(0)
        }
        notifyDataSetChanged()
    }

    /** Marks the row with this [id] as playing. [track] is the playing song; its folder or album is marked too. */
    fun setCurrentTrack(id: Long, track: Track? = null) {
        if (id == currentId && track === currentTrack) return
        currentId = id
        currentTrack = track
        notifyDataSetChanged()
    }

    /** The position of the marked song, or else of the folder, album or artist it is in; -1 when there is none. */
    fun currentRow(): Int {
        val song = rows.indexOfFirst { isCurrent(it) }
        return if (song >= 0) song else rows.indexOfFirst { holdsCurrent(it) }
    }

    /** True for a folder, album or artist that has the playing song in it. */
    private fun holdsCurrent(r: Row): Boolean {
        val t = currentTrack ?: return false
        return when (val tag = r.tag) {
            is FolderTree.Entry -> t.dir == tag.node.path || t.dir.startsWith(tag.node.path + "/")
            is Library.Group -> r.type == GROUP && tag.tracks.any { it.id == t.id }
            else -> false
        }
    }

    fun setPlaying(on: Boolean) {
        if (on == playing) return
        playing = on
        notifyDataSetChanged()
    }

    /** The favorites changed: redraw the hearts. */
    fun refreshFavorites() {
        notifyDataSetChanged()
    }

    fun setCurrentIndex(index: Int) {
        if (index == currentIndex) return
        currentIndex = index
        notifyDataSetChanged()
    }

    private fun buildSections() {
        val names = ArrayList<String>()
        val starts = ArrayList<Int>()
        sectionOfRow = IntArray(rows.size)
        var last: String? = null
        for (i in rows.indices) {
            if (rows[i].type == HEADER) {   // the Play and Shuffle row belongs to no letter
                sectionOfRow[i] = 0
                continue
            }
            val s = Fmt.section(rows[i].title)
            if (s != last) {
                names.add(s)
                starts.add(i)
                last = s
            }
            sectionOfRow[i] = names.size - 1
        }
        sections = names.toTypedArray()
        sectionStart = IntArray(starts.size)
        for (i in sectionStart.indices) sectionStart[i] = starts[i]
    }

    // ---- BaseAdapter ----------------------------------------------------------------

    override fun getCount(): Int = rows.size

    override fun getItem(position: Int): Row = rows[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getViewTypeCount(): Int = TYPES

    override fun getItemViewType(position: Int): Int = rows[position].type

    /**
     * While true, a TV remote can choose the title block, to get to its Play all and Shuffle buttons.
     * A list takes the remote away from a button in any row that is not the chosen one.
     */
    var titleCanBeChosen = false

    override fun isEnabled(position: Int): Boolean {
        val row = rows[position]
        if (row.type == HEADER) return titleCanBeChosen && row.actions
        return row.type != SECTION
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val r = rows[position]
        if (r.type == SECTION) return sectionView(r, convertView, parent)
        return if (r.type == HEADER) headerView(r, convertView, parent) else itemView(r, convertView, parent)
    }

    private fun itemView(r: Row, convertView: View?, parent: ViewGroup): View {
        val v: View
        val h: ItemHolder
        if (convertView == null) {
            v = inflater.inflate(R.layout.row_item, parent, false)
            h = ItemHolder(v)
            v.tag = h
            // The "..." gets the same round glass as the other buttons.
            if (glass) v.findViewById<View>(R.id.row_more)?.background = Glass.pill(context, false)
        } else {
            v = convertView
            h = v.tag as ItemHolder
        }
        val current = isCurrent(r)
        h.title.text = r.title
        h.title.setTextColor(if (current || holdsCurrent(r)) nowPlayingColor else primary)
        // The song's place in the list: 1, 2, 3 ... The playing one is in the accent colour.
        h.number.visibility = if (r.type == TRACK) View.VISIBLE else View.GONE
        if (r.type == TRACK) {
            h.number.text = (if (r.number > 0) r.number else r.index + 1).toString()
            h.number.setTextColor(if (current) nowPlayingColor else secondary)
        }

        val sub = if (r.type == TRACK) trackSubtitle(r) else r.sub
        h.sub.text = sub
        h.sub.visibility = if (sub.isEmpty()) View.GONE else View.VISIBLE
        val listener = moreListener
        val menu = listener != null && r.hasMenu()
        h.more.visibility = if (menu) View.VISIBLE else View.GONE
        h.more.setOnClickListener(if (menu) View.OnClickListener { x -> listener!!.onMore(r, x) } else null)
        h.playing.visibility = if (current) View.VISIBLE else View.GONE
        h.playing.setPlaying(current && playing)
        h.favorite.visibility = if (r.type == TRACK && favorites.contains(r.track)) View.VISIBLE else View.GONE

        val track = r.track
        if (track != null) {
            h.art.scaleType = ImageView.ScaleType.CENTER_CROP
            h.art.imageTintList = null
            h.art.setBackgroundResource(artBackground)
            ArtLoader.get(context).load(track, h.art, artPx)
        } else {
            h.art.setTag(R.id.tag_art, null)
            h.art.setBackgroundResource(tileBackground)
            h.art.scaleType = ImageView.ScaleType.CENTER
            // New design: folder, album and artist icons are one plain colour (white on black, black on
            // white), and the folder has two layers.
            h.art.imageTintList = if (newDesign) primaryTint else accentTint
            h.art.setImageResource(if (newDesign && r.icon == R.drawable.ic_folder) R.drawable.ic_folder_duo else r.icon)
        }
        return v
    }

    private fun sectionView(r: Row, convertView: View?, parent: ViewGroup): View {
        val v = convertView ?: inflater.inflate(R.layout.row_section, parent, false)
        v.findViewById<TextView>(R.id.sec_letter).text = r.title
        return v
    }

    private fun headerView(r: Row, convertView: View?, parent: ViewGroup): View {
        val v: View
        val h: HeaderHolder
        if (convertView == null) {
            v = inflater.inflate(R.layout.row_header, parent, false)
            h = HeaderHolder(v)
            v.tag = h
        } else {
            v = convertView
            h = v.tag as HeaderHolder
        }
        setTextOrHide(h.path, r.path)
        setTextOrHide(h.title, r.title)
        setTextOrHide(h.sub, r.sub)
        h.actions.visibility = if (r.actions) View.VISIBLE else View.GONE
        if (glass && r.actions) {
            h.play.background = Glass.pill(context, false)
            h.shuffle.background = Glass.pill(context, false)
        }
        h.play.setOnClickListener { headerListener?.onHeaderAction(r, false) }
        h.shuffle.setOnClickListener { headerListener?.onHeaderAction(r, true) }
        return v
    }

    private fun isCurrent(r: Row): Boolean {
        if (r.type != TRACK) return false
        return if (currentIndex >= 0) r.index == currentIndex else r.track!!.id == currentId
    }

    // ---- SectionIndexer (the alphabet bubble while fast-scrolling) --------------------------

    override fun getSections(): Array<Any> = sections

    override fun getPositionForSection(section: Int): Int {
        if (sectionStart.isEmpty()) return 0
        return sectionStart[Fmt.clamp(section, 0, sectionStart.size - 1)]
    }

    override fun getSectionForPosition(position: Int): Int {
        if (sectionOfRow.isEmpty()) return 0
        return sectionOfRow[Fmt.clamp(position, 0, sectionOfRow.size - 1)]
    }

    companion object {
        const val TRACK = 0
        const val FOLDER = 1
        const val GROUP = 2
        const val HEADER = 3
        /** The letter above a group of songs. */
        const val SECTION = 4
        private const val TYPES = 5

        const val SUB_ARTIST_ALBUM = 0
        const val SUB_ARTIST = 1
        const val SUB_ALBUM = 2

        private fun setTextOrHide(tv: TextView, s: String?) {
            val has = !s.isNullOrEmpty()
            tv.text = if (has) s else ""
            tv.visibility = if (has) View.VISIBLE else View.GONE
        }

        private fun trackSubtitle(r: Row): String {
            val t = r.track!!
            return when (r.subMode) {
                SUB_ARTIST -> t.artist
                SUB_ALBUM -> t.album
                else -> t.artist + " · " + t.album
            }
        }
    }
}
