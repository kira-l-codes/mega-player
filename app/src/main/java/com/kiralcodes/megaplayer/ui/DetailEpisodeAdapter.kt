package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.Episode
import com.kiralcodes.megaplayer.data.EpisodeLabel
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.databinding.ItemDetailEpisodeBinding

/** One episode on a show's details page: what the row needs to say, already worked out. */
data class DetailEpisodeRow(
    val episode: Episode,
    val label: EpisodeLabel,
    val name: String,
    val meta: String,
    val progress: UserDataStore.Progress? = null,
    val finished: Boolean = false,
    val download: DownloadState? = null
) {
    /** The one he is inside: the row takes the amber hairline and its own bar. */
    val current: Boolean get() = progress != null
}

/**
 * The season's episodes, one line each: number, name, length, and what has happened to it. A
 * finished episode carries a tick, the one he is inside carries the amber line and how much is
 * left, and the download control sits at the end of every row so it is never hunted for.
 */
class DetailEpisodeAdapter(private val onClick: (Episode) -> Unit) :
    ListAdapter<DetailEpisodeRow, DetailEpisodeAdapter.Holder>(Diff) {

    var onDownload: (Episode) -> Unit = {}

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(
            ItemDetailEpisodeBinding.inflate(LayoutInflater.from(parent.context), parent, false),
            onClick,
            { episode -> onDownload(episode) }
        )

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    class Holder(
        private val binding: ItemDetailEpisodeBinding,
        private val onClick: (Episode) -> Unit,
        private val onDownload: (Episode) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        /** The row's own ripple, kept so a recycled row goes back to it. */
        private val plain: android.graphics.drawable.Drawable? = binding.row.background

        fun bind(row: DetailEpisodeRow) {
            val context = binding.root.context
            val current = row.current
            binding.number.text = row.label.number.toString()
            binding.number.setTextColor(
                context.getColor(if (current) R.color.accent else R.color.text_dim)
            )
            binding.title.text = row.name
            binding.title.applyTitleBidi(row.name)
            binding.title.setTextColor(context.getColor(R.color.text))
            binding.title.setTypeface(
                null,
                if (current) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            binding.meta.text = row.meta
            binding.meta.setTextColor(
                context.getColor(if (current) R.color.accent else R.color.text_dim)
            )
            if (current) {
                binding.row.setBackgroundResource(R.drawable.bg_episode_current)
            } else {
                binding.row.background = plain
            }

            val progress = row.progress
            if (progress != null && progress.durationMs > 0L) {
                binding.progress.visibility = View.VISIBLE
                binding.progress.progress = (progress.fraction * 1000).toInt()
            } else {
                binding.progress.visibility = View.GONE
            }
            binding.tick.visibility =
                if (row.finished && !current) View.VISIBLE else View.GONE

            val arrived = row.download == DownloadState.DONE
            val moving = row.download == DownloadState.RUNNING || row.download == DownloadState.QUEUED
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
            binding.download.setOnClickListener { onDownload(row.episode) }
            binding.row.contentDescription =
                context.getString(R.string.episode_line, row.label.number.toString(), row.name)
            binding.row.setOnClickListener { onClick(row.episode) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<DetailEpisodeRow>() {
        override fun areItemsTheSame(oldItem: DetailEpisodeRow, newItem: DetailEpisodeRow): Boolean =
            oldItem.episode.id == newItem.episode.id

        override fun areContentsTheSame(oldItem: DetailEpisodeRow, newItem: DetailEpisodeRow): Boolean =
            oldItem == newItem
    }
}

/**
 * The season chips: one per season, the open one amber. The chips are the only way a season opens
 * on this page, so there is no second control doing the same thing.
 */
fun bindSeasonChips(
    container: LinearLayout,
    seasons: List<Int>,
    selected: Int?,
    onPick: (Int) -> Unit
) {
    val context = container.context
    val density = context.resources.displayMetrics.density
    fun dp(value: Int) = (value * density).toInt()
    container.removeAllViews()
    seasons.forEach { season ->
        val chip = TextView(context).apply {
            text = context.getString(R.string.season_chip, num(season))
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = android.view.Gravity.CENTER
            setTextColor(context.getColorStateList(R.color.season_chip_text))
            setBackgroundResource(R.drawable.bg_chip)
            isSelected = season == selected
            isClickable = true
            isFocusable = true
            setPadding(dp(16), dp(8), dp(16), dp(8))
            minWidth = dp(52)
            textDirection = View.TEXT_DIRECTION_LTR
            contentDescription = context.getString(R.string.season_header, num(season))
            setOnClickListener { onPick(season) }
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        if (container.childCount > 0) params.marginStart = dp(8)
        container.addView(chip, params)
    }
}
