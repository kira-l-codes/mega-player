package com.kiralcodes.megaplayer.ui

import android.graphics.Outline
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.LiveChannel
import coil.load
import com.kiralcodes.megaplayer.databinding.ItemChannelBinding

/**
 * The browse list: the home rows (Continue watching, Recently added, Top rated) above the section
 * itself, and the section as channels or as a poster grid. One adapter so the rows scroll with the
 * list instead of being pinned above it.
 */
sealed class HomeItem {
    data class Header(
        val title: String,
        val seeAllKey: String?,
        val count: Int? = null,
        /** A row whose own line of posters is the way in: one chevron, no words. */
        val chevron: Boolean = false
    ) : HomeItem()
    /** The hero, as the list's first item: it scrolls with the rows and is never resized by them. */
    object Hero : HomeItem()

    data class Back(val title: String) : HomeItem()
    data class Resumes(val items: List<WideCard>) : HomeItem()
    data class ResumeCell(val card: WideCard) : HomeItem()
    data class PosterRow(val items: List<PosterItem>) : HomeItem()

    /** The section's row: artwork only, small enough that five fit across a phone. */
    data class PosterStrip(val items: List<PosterItem>) : HomeItem()
    data class ChannelLine(val channel: LiveChannel) : HomeItem()

    /** The Live heading with its three controls: category, search inside it, and order. */
    data class LiveBar(val categoryName: String) : HomeItem()

    /** One channel in the Live grid: logo, name under it, and its heart. */
    data class ChannelTile(val channel: LiveChannel, val favourite: Boolean) : HomeItem()
    data class PosterCell(val poster: PosterItem) : HomeItem()

    /** A row's own line of words where its posters would be: reading, or why there are none. */
    data class Note(val text: String, val retryKey: String? = null) : HomeItem()
}

class HomeAdapter(
    private val onChannel: (LiveChannel) -> Unit,
    private val onPoster: (PosterItem) -> Unit,
    private val onResume: (WideCard) -> Unit,
    private val onSeeAll: (String) -> Unit,
    private val onBack: () -> Unit,
    private val isFavourite: (String) -> Boolean,
    private val onFavourite: (String) -> Unit,
    private val channelSubtitle: (LiveChannel) -> String? = { null },
    private val onChannelLongClick: (LiveChannel) -> Unit = {},
    private val onNote: (String) -> Unit = {},
    /** Called with the frame the hero should be attached to when the list draws its first item. */
    private val onHeroSlot: (android.widget.FrameLayout) -> Unit = {},
    private val onLiveCategory: () -> Unit = {},
    private val onLiveSearch: () -> Unit = {},
    private val onLiveSort: () -> Unit = {},
    private val onChannelTile: (LiveChannel) -> Unit = {},
    private val onChannelHeart: (LiveChannel) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = ArrayList<HomeItem>()

    /** What the screen is showing, for the tests that check a row's contents. */
    internal fun shown(): List<HomeItem> = items.toList()

    fun submit(list: List<HomeItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    /** Poster cells take one column of the grid; everything else runs the full width. */
    fun spanSize(position: Int): Int = when (items.getOrNull(position)) {
        // A resume card is one column of the same grid the posters use, so no list in the app is
        // the single full-width column that blew the artwork up.
        is HomeItem.PosterCell, is HomeItem.ResumeCell, is HomeItem.ChannelTile -> 1
        else -> SPAN
    }

    fun item(position: Int): HomeItem? = items.getOrNull(position)

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is HomeItem.Hero -> TYPE_HERO
        is HomeItem.Header -> TYPE_HEADER
        is HomeItem.Back -> TYPE_BACK
        is HomeItem.Resumes -> TYPE_RESUME_ROW
        is HomeItem.ResumeCell -> TYPE_RESUME_CELL
        is HomeItem.PosterRow -> TYPE_POSTER_ROW
        is HomeItem.PosterStrip -> TYPE_POSTER_STRIP
        is HomeItem.ChannelLine -> TYPE_CHANNEL
        is HomeItem.PosterCell -> TYPE_POSTER
        is HomeItem.Note -> TYPE_NOTE
        is HomeItem.LiveBar -> TYPE_LIVE_BAR
        is HomeItem.ChannelTile -> TYPE_CHANNEL_TILE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HERO -> HeroHolder(inflater.inflate(R.layout.item_hero_slot, parent, false))
            TYPE_HEADER -> HeaderHolder(inflater.inflate(R.layout.item_section_header, parent, false))
            TYPE_BACK -> BackHolder(inflater.inflate(R.layout.item_seeall_back, parent, false))
            TYPE_RESUME_ROW -> ResumeRowHolder(inflater.inflate(R.layout.item_row, parent, false))
            TYPE_POSTER_ROW -> PosterRowHolder(inflater.inflate(R.layout.item_row, parent, false))
            TYPE_POSTER_STRIP -> StripHolder(inflater.inflate(R.layout.item_row, parent, false))
            TYPE_RESUME_CELL -> CellHolder(inflater.inflate(R.layout.item_resume_card, parent, false))
            TYPE_CHANNEL -> ChannelHolder(ItemChannelBinding.inflate(inflater, parent, false))
            TYPE_NOTE -> NoteHolder(inflater.inflate(R.layout.item_note, parent, false))
            TYPE_LIVE_BAR -> LiveBarHolder(inflater.inflate(R.layout.item_live_bar, parent, false))
            TYPE_CHANNEL_TILE -> ChannelTileHolder(
                inflater.inflate(R.layout.item_channel_tile, parent, false)
            )
            else -> CellHolder(inflater.inflate(R.layout.item_poster, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is HomeItem.Hero -> (holder as HeroHolder).bind()
            is HomeItem.Header -> (holder as HeaderHolder).bind(item)
            is HomeItem.Back -> (holder as BackHolder).bind(item)
            is HomeItem.Resumes -> (holder as ResumeRowHolder).bind(item.items)
            is HomeItem.PosterRow -> (holder as PosterRowHolder).bind(item.items)
            is HomeItem.PosterStrip -> (holder as StripHolder).bind(item.items)
            is HomeItem.ResumeCell -> (holder as CellHolder).bindResume(item.card)
            is HomeItem.ChannelLine -> (holder as ChannelHolder).bind(item.channel)
            is HomeItem.PosterCell -> (holder as CellHolder).bindPoster(item.poster)
            is HomeItem.Note -> (holder as NoteHolder).bind(item)
            is HomeItem.LiveBar -> (holder as LiveBarHolder).bind(item)
            is HomeItem.ChannelTile -> (holder as ChannelTileHolder).bind(item)
        }
    }

    private inner class HeroHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val slot: android.widget.FrameLayout = view.findViewById(R.id.heroSlot)

        fun bind() {
            onHeroSlot(slot)
        }
    }

    private inner class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.sectionTitle)
        private val seeAll: TextView = view.findViewById(R.id.seeAll)

        fun bind(item: HomeItem.Header) {
            title.text = item.title
            val key = item.seeAllKey
            val count = item.count
            when {
                // A search heading carries how many matches it has, quiet and on the right.
                count != null -> {
                    seeAll.visibility = View.VISIBLE
                    seeAll.text = count.toString()
                    seeAll.setTextColor(itemView.context.getColor(R.color.text_dim))
                    seeAll.isClickable = false
                    seeAll.setOnClickListener(null)
                }

                key == null -> {
                    seeAll.visibility = View.GONE
                    seeAll.setOnClickListener(null)
                }

                item.chevron -> {
                    seeAll.visibility = View.VISIBLE
                    seeAll.text = "\u203A"
                    seeAll.setTextColor(itemView.context.getColor(R.color.text_dim))
                    seeAll.textSize = 18f
                    seeAll.isClickable = true
                    seeAll.setOnClickListener { onSeeAll(key) }
                }

                else -> {
                    seeAll.visibility = View.VISIBLE
                    seeAll.text = itemView.context.getString(R.string.see_all)
                    seeAll.setTextColor(itemView.context.getColor(R.color.accent))
                    seeAll.isClickable = true
                    seeAll.setOnClickListener { onSeeAll(key) }
                }
            }
        }
    }

    private inner class BackHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.backTitle)
        fun bind(item: HomeItem.Back) {
            title.text = item.title
            itemView.setOnClickListener { onBack() }
        }
    }

    private inner class ResumeRowHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val adapter = ResumeAdapter(onClick = { onResume(it) })
        private val list: RecyclerView = view.findViewById(R.id.rowRecycler)

        init {
            list.layoutManager = LinearLayoutManager(view.context, RecyclerView.HORIZONTAL, false)
            list.adapter = adapter
        }

        fun bind(items: List<WideCard>) = adapter.setItems(items)
    }

    private inner class StripHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val adapter = StripAdapter()
        private val list: RecyclerView = view.findViewById(R.id.rowRecycler)

        init {
            list.layoutManager = LinearLayoutManager(view.context, RecyclerView.HORIZONTAL, false)
            list.adapter = adapter
            val pad = (16 * view.context.resources.displayMetrics.density).toInt()
            list.setPadding(pad, 0, pad, 0)
            list.clipToPadding = false
        }

        fun bind(items: List<PosterItem>) = adapter.setItems(items)
    }

    /** A section poster carries artwork alone: the row's name is its heading, not a caption. */
    private inner class StripAdapter : RecyclerView.Adapter<StripAdapter.Cell>() {
        private val items = ArrayList<PosterItem>()

        fun setItems(list: List<PosterItem>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Cell {
            val density = parent.context.resources.displayMetrics.density
            val image = ImageView(parent.context)
            image.layoutParams = RecyclerView.LayoutParams(
                (58 * density).toInt(),
                (87 * density).toInt()
            )
            image.scaleType = ImageView.ScaleType.CENTER_CROP
            image.setBackgroundResource(R.drawable.bg_card)
            image.clipToOutline = true
            val radius = 8 * density
            image.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: Outline) {
                    outline.setRoundRect(0, 0, v.width, v.height, radius)
                }
            }
            return Cell(image)
        }

        override fun onBindViewHolder(holder: Cell, position: Int) {
            val poster = items[position]
            val cell = holder.itemView
            val density = cell.context.resources.displayMetrics.density
            (cell.layoutParams as? RecyclerView.LayoutParams)?.marginEnd = (8 * density).toInt()
            (cell as ImageView).load(poster.image) { crossfade(true) }
            cell.contentDescription = poster.title
            cell.setOnClickListener { onPoster(poster) }
        }

        inner class Cell(view: View) : RecyclerView.ViewHolder(view)
    }

    private inner class PosterRowHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val adapter =
            PosterAdapter(R.layout.item_poster_row, { onPoster(it) }, isFavourite, onFavourite)
        private val list: RecyclerView = view.findViewById(R.id.rowRecycler)

        init {
            list.layoutManager = LinearLayoutManager(view.context, RecyclerView.HORIZONTAL, false)
            list.adapter = adapter
        }

        fun bind(items: List<PosterItem>) = adapter.setItems(items)
    }

    private inner class CellHolder(view: View) : RecyclerView.ViewHolder(view) {
        fun bindPoster(poster: PosterItem) =
            bindPosterCell(itemView, poster, isFavourite, onFavourite, onPoster)

        fun bindResume(card: WideCard) = bindResumeCard(itemView, card, false, onResume)
    }

    private inner class LiveBarHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val category: TextView = view.findViewById(R.id.liveCategory)
        private val search: View = view.findViewById(R.id.liveSearch)
        private val sort: View = view.findViewById(R.id.liveSort)

        fun bind(item: HomeItem.LiveBar) {
            category.text = item.categoryName
            category.setOnClickListener { onLiveCategory() }
            search.setOnClickListener { onLiveSearch() }
            sort.setOnClickListener { onLiveSort() }
        }
    }

    private inner class ChannelTileHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val logo: ImageView = view.findViewById(R.id.tileLogo)
        private val name: TextView = view.findViewById(R.id.tileName)
        private val heart: android.widget.ImageButton = view.findViewById(R.id.tileHeart)
        private val body: View = view.findViewById(R.id.tileBody)

        fun bind(item: HomeItem.ChannelTile) {
            val channel = item.channel
            name.text = channel.name
            if (channel.icon.isNullOrBlank()) {
                logo.setImageDrawable(null)
            } else {
                logo.load(channel.icon) { crossfade(true) }
            }
            heart.setImageResource(
                if (item.favourite) R.drawable.ic_heart_filled else R.drawable.ic_heart
            )
            heart.imageTintList = android.content.res.ColorStateList.valueOf(
                itemView.context.getColor(if (item.favourite) R.color.accent else R.color.text_dim)
            )
            heart.setOnClickListener { onChannelHeart(channel) }
            body.setOnClickListener { onChannelTile(channel) }
        }
    }

    private inner class NoteHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val text: TextView = view.findViewById(R.id.noteText)

        fun bind(item: HomeItem.Note) {
            text.text = item.text
            val key = item.retryKey
            text.setTextColor(
                itemView.context.getColor(if (key == null) R.color.text_dim else R.color.accent)
            )
            text.isClickable = key != null
            text.setOnClickListener(key?.let { k -> View.OnClickListener { onNote(k) } })
        }
    }

    private inner class ChannelHolder(private val binding: ItemChannelBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(channel: LiveChannel) =
            bindChannelRow(
                binding,
                channel,
                isFavourite,
                onFavourite,
                onChannel,
                channelSubtitle(channel),
                onChannelLongClick
            )
    }

    companion object {
        const val SPAN = 3
        private const val TYPE_HEADER = 0
        private const val TYPE_BACK = 1
        private const val TYPE_RESUME_ROW = 2
        private const val TYPE_POSTER_STRIP = 9
        private const val TYPE_POSTER_ROW = 3
        private const val TYPE_CHANNEL = 4
        private const val TYPE_POSTER = 5
        private const val TYPE_RESUME_CELL = 6
        private const val TYPE_NOTE = 7
        private const val TYPE_LIVE_BAR = 11
        private const val TYPE_CHANNEL_TILE = 12
        private const val TYPE_HERO = 10
    }
}
