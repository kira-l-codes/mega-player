package com.kiralcodes.megaplayer.ui

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.LiveChannel

/**
 * The channel list inside the player. One plain row per channel with the number in front, so a
 * lineup of thousands scrolls without work on the main thread, and the channel being watched is
 * marked in place rather than kept as a second list.
 */
class ChannelSheetAdapter(
    private val onPick: (LiveChannel) -> Unit
) : RecyclerView.Adapter<ChannelSheetAdapter.Holder>() {

    private val items = ArrayList<LiveChannel>()
    private var currentId: String? = null

    fun submit(channels: List<LiveChannel>, current: String?) {
        items.clear()
        items.addAll(channels)
        currentId = current
        notifyDataSetChanged()
    }

    /** The stream changed under the list: move the mark without rebuilding it. */
    fun markCurrent(id: String?) {
        if (currentId == id) return
        val before = items.indexOfFirst { it.id == currentId }
        currentId = id
        val after = items.indexOfFirst { it.id == currentId }
        if (before >= 0) notifyItemChanged(before)
        if (after >= 0) notifyItemChanged(after)
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_channel_sheet, parent, false)
        return Holder(view, onPick)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position], items[position].id == currentId, position + 1)
    }

    class Holder(view: View, private val onPick: (LiveChannel) -> Unit) :
        RecyclerView.ViewHolder(view) {

        private val number: TextView = view.findViewById(R.id.channelNumber)
        private val name: TextView = view.findViewById(R.id.channelName)
        private val now: TextView = view.findViewById(R.id.channelNow)

        fun bind(channel: LiveChannel, isCurrent: Boolean, position: Int) {
            val shown = channel.num ?: position
            number.text = shown.toString()
            name.text = channel.name
            name.setTextColor(
                ContextCompat.getColor(itemView.context, if (isCurrent) R.color.accent else R.color.text)
            )
            name.setTypeface(null, if (isCurrent) Typeface.BOLD else Typeface.NORMAL)
            number.setTextColor(
                ContextCompat.getColor(itemView.context, if (isCurrent) R.color.accent else R.color.text_dim)
            )
            now.visibility = if (isCurrent) View.VISIBLE else View.GONE
            itemView.contentDescription = itemView.context.getString(
                if (isCurrent) R.string.player_channel_row_current else R.string.player_channel_row,
                shown,
                channel.name
            )
            itemView.setOnClickListener { onPick(channel) }
        }
    }
}
