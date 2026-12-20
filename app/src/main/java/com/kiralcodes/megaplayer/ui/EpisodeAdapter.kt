package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Episode
import com.kiralcodes.megaplayer.data.EpisodeLabel
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.databinding.ItemEpisodeBinding
import com.kiralcodes.megaplayer.databinding.ItemSeasonHeaderBinding

/**
 * The episode list: a header per season, then one short line per episode with its number and its
 * name. The show's name is the page title, so it never repeats on a row.
 */
class EpisodeAdapter(private val onClick: (Episode) -> Unit) :
    ListAdapter<EpisodeRow, RecyclerView.ViewHolder>(Diff) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is EpisodeRow.Season -> TYPE_SEASON
        is EpisodeRow.Item -> TYPE_EPISODE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_SEASON) {
            SeasonHolder(ItemSeasonHeaderBinding.inflate(inflater, parent, false))
        } else {
            EpisodeHolder(ItemEpisodeBinding.inflate(inflater, parent, false), onClick)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is EpisodeRow.Season -> (holder as SeasonHolder).bind(row.season)
            is EpisodeRow.Item -> (holder as EpisodeHolder).bind(row.label, row.episode, row.progress)
        }
    }

    class SeasonHolder(private val binding: ItemSeasonHeaderBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(season: Int) {
            binding.seasonName.text = binding.root.context.getString(R.string.season_header, season)
        }
    }

    class EpisodeHolder(
        private val binding: ItemEpisodeBinding,
        private val onClick: (Episode) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(label: EpisodeLabel, episode: Episode, progress: UserDataStore.Progress?) {
            val context = binding.root.context
            val name = episodeName(context, label)
            binding.number.text = label.number.toString()
            binding.title.text = name
            binding.progress.visibility = if (progress == null) View.GONE else View.VISIBLE
            binding.watched.visibility = if (progress == null) View.GONE else View.VISIBLE
            if (progress != null) {
                binding.progress.progress = (progress.fraction * 1000).toInt()
                binding.watched.text = watchedLabel(progress)
            }
            binding.root.contentDescription = context.getString(R.string.episode_line, label.number, name)
            binding.root.setOnClickListener { onClick(episode) }
        }

        /** "34 min left", the same words the home row uses, so the two never disagree. */
        private fun watchedLabel(progress: UserDataStore.Progress): String {
            val context = binding.root.context
            val leftMs = (progress.durationMs - progress.positionMs).coerceAtLeast(0L)
            val minutes = ((leftMs + 59_999L) / 60_000L).toInt()
            return context.getString(R.string.minutes_left, minutes)
        }
    }

    private object Diff : DiffUtil.ItemCallback<EpisodeRow>() {
        override fun areItemsTheSame(oldItem: EpisodeRow, newItem: EpisodeRow): Boolean =
            when {
                oldItem is EpisodeRow.Season && newItem is EpisodeRow.Season ->
                    oldItem.season == newItem.season

                oldItem is EpisodeRow.Item && newItem is EpisodeRow.Item ->
                    oldItem.episode.id == newItem.episode.id

                else -> false
            }

        override fun areContentsTheSame(oldItem: EpisodeRow, newItem: EpisodeRow): Boolean =
            oldItem == newItem
    }

    companion object {
        private const val TYPE_SEASON = 0
        private const val TYPE_EPISODE = 1
    }
}
