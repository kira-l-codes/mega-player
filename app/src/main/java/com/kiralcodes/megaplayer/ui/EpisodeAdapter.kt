package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Episode
import com.kiralcodes.megaplayer.databinding.ItemEpisodeBinding

class EpisodeAdapter(private val onClick: (Episode) -> Unit) :
    ListAdapter<Episode, EpisodeAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemEpisodeBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemEpisodeBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(episode: Episode) {
            binding.number.text = episode.number.toString()
            binding.title.text = episode.title
            val context = binding.root.context
            val details = context.getString(R.string.season_number, episode.season) + " · " +
                context.getString(R.string.episode_number, episode.number)
            binding.subtitle.text = details
            binding.subtitle.visibility = View.VISIBLE
            binding.root.setOnClickListener { onClick(episode) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<Episode>() {
        override fun areItemsTheSame(oldItem: Episode, newItem: Episode) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Episode, newItem: Episode) = oldItem == newItem
    }
}
