package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R

/** A movie or a series, in the poster grid or in a horizontal row. */
data class PosterItem(
    val id: String,
    val title: String,
    val image: String?,
    val subtitle: String?,
    val isSeries: Boolean,
    val categoryId: String,
    val added: Long? = null,
    val rating: Double? = null,
    val ext: String = "mp4",
    /** What the hero's second line needs, when the catalogue has it. */
    val year: String? = null,
    val genre: String? = null,
    val plot: String? = null,
    val duration: String? = null,
    /** The panel's wide picture, when it sent one: better across the hero than a portrait cover. */
    val backdrop: String? = null
) {
    val key: String get() = (if (isSeries) "series:" else "movie:") + id
}

class PosterAdapter(
    private val layoutRes: Int = R.layout.item_poster,
    private val onClick: (PosterItem) -> Unit,
    private val isFavourite: (String) -> Boolean = { false },
    private val onFavourite: (String) -> Unit = {}
) : RecyclerView.Adapter<PosterAdapter.Holder>() {

    private val items = ArrayList<PosterItem>()

    fun setItems(posters: List<PosterItem>) {
        items.clear()
        items.addAll(posters)
        notifyDataSetChanged()
    }

    fun append(posters: List<PosterItem>) {
        if (posters.isEmpty()) return
        val start = items.size
        items.addAll(posters)
        notifyItemRangeInserted(start, posters.size)
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(layoutRes, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        fun bind(poster: PosterItem) =
            bindPosterCell(itemView, poster, isFavourite, onFavourite, onClick)
    }
}
