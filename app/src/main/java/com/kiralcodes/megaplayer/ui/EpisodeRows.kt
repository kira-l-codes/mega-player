package com.kiralcodes.megaplayer.ui

import android.content.Context
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Episode
import com.kiralcodes.megaplayer.data.EpisodeLabel
import com.kiralcodes.megaplayer.data.EpisodeTitle
import com.kiralcodes.megaplayer.data.UserDataStore

/** A season header, then its episodes: one list, so a header scrolls with the season it names. */
sealed class EpisodeRow {
    data class Season(val season: Int) : EpisodeRow()

    data class Item(
        val episode: Episode,
        val label: EpisodeLabel,
        val progress: UserDataStore.Progress? = null
    ) : EpisodeRow()
}

/** The provider's episode list, grouped by the season the title itself says. */
fun episodeRows(
    episodes: List<Episode>,
    progress: (Episode) -> UserDataStore.Progress? = { null }
): List<EpisodeRow> {
    val labelled = episodes.map { it to EpisodeTitle.label(it.title, it.season, it.number) }
    val out = ArrayList<EpisodeRow>(episodes.size + 4)
    labelled.groupBy { it.second.season }
        .toSortedMap()
        .forEach { (season, group) ->
            out.add(EpisodeRow.Season(season))
            group.sortedBy { it.second.number }.forEach { (episode, label) ->
                out.add(EpisodeRow.Item(episode, label, progress(episode)))
            }
        }
    return out
}

/**
 * What the row says beside the number: the provider's own title when it gave one, and otherwise the
 * number in the reader's language. Never an invented name.
 */
fun episodeName(context: Context, label: EpisodeLabel): String =
    label.name ?: context.getString(R.string.episode_fallback, label.number)

/** The same words inside the player, where the number and the name share one line. */
fun episodeLine(context: Context, label: EpisodeLabel): String =
    context.getString(R.string.episode_line, label.number, episodeName(context, label))
