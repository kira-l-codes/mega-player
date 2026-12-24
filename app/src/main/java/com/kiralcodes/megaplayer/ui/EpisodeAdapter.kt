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
import coil.load
import com.kiralcodes.megaplayer.databinding.ItemEpisodeBinding
import com.kiralcodes.megaplayer.databinding.ItemSeasonHeaderBinding

/**
 * The episode list: a header per season that opens and closes, and one short line per episode with
 * its number, its name and its running time. The show's name is the page title, so it never repeats
 * on a row. The episode he stopped in keeps its amber number and says how much is left, so the
 * place he left is visible without opening anything.
 */
class EpisodeAdapter(
    private val onClick: (Episode) -> Unit,
    private val onToggleSeason: (Int) -> Unit = {},
    private val onDownload: (Episode) -> Unit = {}
) : ListAdapter<EpisodeRow, RecyclerView.ViewHolder>(Diff) {

    /** OMDb's answer per episode id: the real title, air date, plot and score. */
    var resolved: Map<String, com.kiralcodes.megaplayer.data.OmdbEpisode> = emptyMap()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    /** Which episodes are already downloaded, and which are on their way, by episode id. */
    var downloadStates: Map<String, com.kiralcodes.megaplayer.data.DownloadState> = emptyMap()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    /** The show's backdrop, used for an episode the panel sent no still for. */
    var fallbackCover: String? = null
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is EpisodeRow.Season -> TYPE_SEASON
        is EpisodeRow.Item -> TYPE_EPISODE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_SEASON) {
            SeasonHolder(ItemSeasonHeaderBinding.inflate(inflater, parent, false), onToggleSeason)
        } else {
            EpisodeHolder(ItemEpisodeBinding.inflate(inflater, parent, false), onClick, onDownload)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is EpisodeRow.Season -> (holder as SeasonHolder).bind(row)
            is EpisodeRow.Item -> (holder as EpisodeHolder).bind(
                row.label,
                row.episode,
                row.progress,
                row.finished,
                row.next,
                fallbackCover,
                resolved[row.episode.id],
                downloadStates[row.episode.id]
            )
        }
    }

    class SeasonHolder(
        private val binding: ItemSeasonHeaderBinding,
        private val onToggle: (Int) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: EpisodeRow.Season) {
            val context = binding.root.context
            binding.seasonName.text = context.getString(R.string.season_header, num(row.season))
            binding.seasonCount.text = context.getString(R.string.season_count, num(row.count))
            // The chevron points into the page: right in English, left in Arabic, and down when
            // the season is open, so a closed season reads as opening toward its episodes.
            val rtl = binding.root.resources.configuration.layoutDirection ==
                View.LAYOUT_DIRECTION_RTL
            val closed = if (rtl) 180f else 0f
            binding.chevron.rotation = if (row.open) 90f else closed
            binding.root.contentDescription = context.getString(
                if (row.open) R.string.season_collapse else R.string.season_expand,
                context.getString(R.string.season_header, num(row.season)),
                num(row.count)
            )
            binding.root.setOnClickListener { onToggle(row.season) }
        }
    }

    class EpisodeHolder(
        private val binding: ItemEpisodeBinding,
        private val onClick: (Episode) -> Unit,
        private val onDownload: (Episode) -> Unit = {}
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(
            label: EpisodeLabel,
            episode: Episode,
            progress: UserDataStore.Progress?,
            finished: Boolean = false,
            next: Boolean = false,
            fallback: String? = null,
            omdb: com.kiralcodes.megaplayer.data.OmdbEpisode? = null,
            download: com.kiralcodes.megaplayer.data.DownloadState? = null
        ) {
            val context = binding.root.context
            // The panel has no episode name, only the code, so the name comes from OMDb and the
            // code sits small beneath it. Without a name the code is the title, once, not twice.
            val realName = omdb?.title?.takeIf { it.isNotBlank() }
            val name = realName ?: episodeName(context, label)
            val current = progress != null
            binding.number.text = label.number.toString()
            binding.number.setBackgroundResource(
                if (current) R.drawable.bg_number_badge_current else R.drawable.bg_number_badge
            )
            binding.number.setTextColor(
                context.getColor(if (current) R.color.on_accent else R.color.accent)
            )
            binding.title.text = name
            binding.title.applyTitleBidi(name)

            // The episode's own still, else the show's backdrop, else a plain card. Never an empty
            // frame and never a placeholder glyph that reads as an error.
            val still = episode.image?.takeIf { it.isNotBlank() } ?: fallback
            if (still.isNullOrBlank()) {
                // No still and no backdrop: the row closes up rather than showing an empty box.
                binding.still.setImageDrawable(null)
                binding.still.visibility = View.GONE
            } else {
                binding.still.visibility = View.VISIBLE
                binding.still.load(still) {
                    crossfade(true)
                    // A picture that cannot be fetched is no picture: the box goes, the row stays.
                    error(R.drawable.bg_card)
                    listener(onError = { _, _ -> binding.still.visibility = View.GONE })
                }
            }

            // When it aired, in numbers, beside how long it runs.
            // When it aired and its score, when either is known. The running time has its own place
            // at the end of the row, so it is not repeated here.
            val meta = episodeMeta(
                label = label,
                nameFromOmdb = realName,
                airDate = omdb?.released ?: episode.airDate,
                rating = omdb?.rating
            )
            if (meta.isBlank()) {
                binding.airDate.visibility = View.GONE
            } else {
                binding.airDate.text = meta
                binding.airDate.applyTitleBidi(meta)
                binding.airDate.visibility = View.VISIBLE
            }

            // Two lines of what it is about, when the panel sent any.
            val about = (omdb?.plot ?: episode.plot)?.trim().orEmpty()
            if (about.isBlank()) {
                binding.plot.visibility = View.GONE
            } else {
                binding.plot.text = about
                binding.plot.applyTitleBidi(about)
                binding.plot.visibility = View.VISIBLE
            }
            binding.title.setTextColor(
                context.getColor(if (finished && !current) R.color.text_dim else R.color.text)
            )
            binding.title.setTypeface(
                null,
                if (current) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            // The control says what has happened to this episode: nothing, on its way, or here.
            val arrived = download == com.kiralcodes.megaplayer.data.DownloadState.DONE
            val moving = download == com.kiralcodes.megaplayer.data.DownloadState.RUNNING ||
                download == com.kiralcodes.megaplayer.data.DownloadState.QUEUED
            binding.download.setImageResource(
                if (arrived) R.drawable.ic_check else R.drawable.ic_download
            )
            binding.download.imageTintList = android.content.res.ColorStateList.valueOf(
                context.getColor(if (arrived || moving) R.color.accent else R.color.text_dim)
            )
            binding.download.contentDescription = context.getString(
                when {
                    arrived -> R.string.download_state_downloaded
                    moving -> R.string.download_state_downloading
                    else -> R.string.download_episode_action
                }
            )
            binding.download.setOnClickListener { onDownload(episode) }
            binding.progress.visibility = if (current) View.VISIBLE else View.GONE
            if (progress != null) binding.progress.progress = (progress.fraction * 1000).toInt()

            // One trailing line: where he stopped in it, then what is next, then what is done,
            // otherwise how long it runs.
            val trailing = if (next && progress == null && !finished) {
                context.getString(R.string.next_episode)
            } else if (finished && progress == null) {
                context.getString(R.string.watched)
            } else if (progress != null) {
                context.resources.getQuantityString(
                    R.plurals.minutes_left,
                    minutesLeft(progress),
                    num(minutesLeft(progress))
                )
            } else {
                episodeLength(context, episode.duration)
            }
            if (trailing.isNullOrBlank()) {
                binding.watched.visibility = View.GONE
            } else {
                binding.watched.text = trailing
                binding.watched.setTextColor(
                    context.getColor(
                        when {
                            current -> R.color.accent
                            next -> R.color.accent
                            else -> R.color.text_dim
                        }
                    )
                )
                binding.watched.visibility = View.VISIBLE
            }
            binding.root.contentDescription =
                context.getString(R.string.episode_line, num(label.number), name)
            binding.root.setOnClickListener { onClick(episode) }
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
