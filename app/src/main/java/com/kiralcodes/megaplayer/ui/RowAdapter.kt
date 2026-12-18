package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.databinding.ItemChannelBinding
import com.kiralcodes.megaplayer.databinding.ItemPosterBinding

/** One row in the browse lists: a live channel row or a poster in the grid. */
sealed class Row {
    data class Channel(val channel: LiveChannel) : Row()

    data class Poster(
        val id: String,
        val title: String,
        val image: String?,
        val subtitle: String?,
        val isSeries: Boolean
    ) : Row()
}

class RowAdapter(private val onClick: (Row) -> Unit) :
    ListAdapter<Row, RecyclerView.ViewHolder>(Diff) {

    override fun getItemViewType(position: Int): Int =
        if (getItem(position) is Row.Channel) TYPE_CHANNEL else TYPE_POSTER

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_CHANNEL) {
            ChannelHolder(ItemChannelBinding.inflate(inflater, parent, false))
        } else {
            PosterHolder(ItemPosterBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is Row.Channel -> (holder as ChannelHolder).bind(row.channel)
            is Row.Poster -> (holder as PosterHolder).bind(row)
        }
    }

    inner class ChannelHolder(private val binding: ItemChannelBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(channel: LiveChannel) {
            binding.name.text = channel.name
            val context = binding.root.context
            val hasIcon = !channel.icon.isNullOrBlank()
            binding.subtitle.text = if (hasIcon) {
                context.getString(R.string.live_badge)
            } else {
                context.getString(R.string.channel_fallback)
            }
            binding.subtitle.visibility = if (hasIcon) View.VISIBLE else View.GONE
            if (hasIcon) {
                binding.logo.load(channel.icon) {
                    crossfade(true)
                    placeholder(R.drawable.ic_channel)
                    error(R.drawable.ic_channel)
                }
            } else {
                binding.logo.setImageResource(R.drawable.ic_channel)
            }
            binding.root.setOnClickListener { onClick(Row.Channel(channel)) }
        }
    }

    inner class PosterHolder(private val binding: ItemPosterBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(poster: Row.Poster) {
            binding.title.text = poster.title
            binding.subtitle.text = poster.subtitle.orEmpty()
            binding.subtitle.visibility =
                if (poster.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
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

    private object Diff : DiffUtil.ItemCallback<Row>() {
        override fun areItemsTheSame(oldItem: Row, newItem: Row): Boolean = when {
            oldItem is Row.Channel && newItem is Row.Channel -> oldItem.channel.id == newItem.channel.id
            oldItem is Row.Poster && newItem is Row.Poster -> oldItem.id == newItem.id
            else -> false
        }

        override fun areContentsTheSame(oldItem: Row, newItem: Row): Boolean = oldItem == newItem
    }

    private companion object {
        const val TYPE_CHANNEL = 0
        const val TYPE_POSTER = 1
    }
}
