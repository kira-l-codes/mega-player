package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.databinding.ItemChannelBinding

/** Live TV rows: logo, full channel name, LIVE badge and the favourite heart. */
class ChannelAdapter(
    private val onClick: (LiveChannel) -> Unit,
    private val isFavourite: (String) -> Boolean = { false },
    private val onFavourite: (String) -> Unit = {},
    private val subtitle: (LiveChannel) -> String? = { null },
    private val onLongClick: (LiveChannel) -> Unit = {}
) : RecyclerView.Adapter<ChannelAdapter.Holder>() {

    private val items = ArrayList<LiveChannel>()

    fun setItems(channels: List<LiveChannel>) {
        items.clear()
        items.addAll(channels)
        notifyDataSetChanged()
    }

    fun append(channels: List<LiveChannel>) {
        if (channels.isEmpty()) return
        val start = items.size
        items.addAll(channels)
        notifyItemRangeInserted(start, channels.size)
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemChannelBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    inner class Holder(private val binding: ItemChannelBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(channel: LiveChannel) =
            bindChannelRow(
                binding,
                channel,
                isFavourite,
                onFavourite,
                onClick,
                subtitle(channel),
                onLongClick
            )
    }
}
