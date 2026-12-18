package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.databinding.ItemChannelBinding

/** Live TV rows: logo, full channel name, LIVE badge. */
class ChannelAdapter(private val onClick: (LiveChannel) -> Unit) :
    RecyclerView.Adapter<ChannelAdapter.Holder>() {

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
        fun bind(channel: LiveChannel) {
            binding.name.text = channel.name
            if (channel.icon.isNullOrBlank()) {
                binding.logo.setImageResource(R.drawable.ic_channel)
            } else {
                binding.logo.load(channel.icon) {
                    crossfade(true)
                    placeholder(R.drawable.ic_channel)
                    error(R.drawable.ic_channel)
                }
            }
            binding.liveBadge.text = binding.root.context.getString(R.string.live_badge)
            binding.liveBadge.visibility = View.VISIBLE
            binding.root.setOnClickListener { onClick(channel) }
        }
    }
}
