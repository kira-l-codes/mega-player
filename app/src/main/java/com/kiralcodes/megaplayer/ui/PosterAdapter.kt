package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.databinding.ItemPosterBinding

/** A movie or a series in the poster grid. */
data class PosterItem(
    val id: String,
    val title: String,
    val image: String?,
    val subtitle: String?,
    val isSeries: Boolean,
    val categoryId: String
)

class PosterAdapter(private val onClick: (PosterItem) -> Unit) :
    RecyclerView.Adapter<PosterAdapter.Holder>() {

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
        Holder(ItemPosterBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    inner class Holder(private val binding: ItemPosterBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(poster: PosterItem) {
            binding.title.text = poster.title
            if (poster.subtitle.isNullOrBlank()) {
                binding.subtitle.visibility = View.GONE
            } else {
                binding.subtitle.text = poster.subtitle
                binding.subtitle.visibility = View.VISIBLE
            }
            if (poster.image.isNullOrBlank()) {
                binding.poster.setImageResource(R.drawable.ic_play)
            } else {
                binding.poster.load(poster.image) {
                    crossfade(true)
                    placeholder(R.drawable.ic_play)
                    error(R.drawable.ic_play)
                }
            }
            binding.root.setOnClickListener { onClick(poster) }
        }
    }
}
