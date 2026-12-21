package com.kiralcodes.megaplayer.ui

import android.content.Context
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Episode
import com.kiralcodes.megaplayer.data.EpisodeLabel
import com.kiralcodes.megaplayer.data.EpisodeTitle
import com.kiralcodes.megaplayer.data.UserDataStore

/** A season header, then its episodes: one list, so a header scrolls with the season it names. */
sealed class EpisodeRow {
    /** A season that opens and closes, and says how many episodes it holds. */
    data class Season(val season: Int, val count: Int, val open: Boolean) : EpisodeRow()

    data class Item(
        val episode: Episode,
        val label: EpisodeLabel,
        val progress: UserDataStore.Progress? = null,
        /** Ran to the credits: done, and the list says so. */
        val finished: Boolean = false,
        /** The episode straight after the one he stopped in: where he goes next. */
        val next: Boolean = false
    ) : EpisodeRow()
}

/**
 * The provider's episode list, grouped by the season the title itself says. A season whose number
 * is in [open] shows its episodes; [open] null means every season is open, which is what the
 * player's sheet wants. The header is always there, with its count, so a closed season still says
 * what it holds.
 */
fun episodeRows(
    episodes: List<Episode>,
    open: Set<Int>? = null,
    progress: (Episode) -> UserDataStore.Progress? = { null },
    finished: (Episode) -> Boolean = { false },
    next: (Episode) -> Boolean = { false }
): List<EpisodeRow> {
    val labelled = episodes.map { it to EpisodeTitle.label(it.title, it.season, it.number) }
    val out = ArrayList<EpisodeRow>(episodes.size + 4)
    labelled.groupBy { it.second.season }
        .toSortedMap()
        .forEach { (season, group) ->
            val expanded = open == null || open.contains(season)
            out.add(EpisodeRow.Season(season, group.size, expanded))
            if (!expanded) return@forEach
            group.sortedBy { it.second.number }.forEach { (episode, label) ->
                out.add(
                    EpisodeRow.Item(
                        episode = episode,
                        label = label,
                        progress = progress(episode),
                        finished = finished(episode),
                        next = next(episode)
                    )
                )
            }
        }
    return out
}

/**
 * How long the episode runs, in whole minutes, from the panel's own field. Null when the panel sent
 * nothing usable, because a made-up length is worse than no length.
 */
fun episodeLength(context: Context, raw: String?): String? = runtimeLabel(context, raw)

/**
 * What the row says beside the number: the provider's own title when it gave one, and otherwise the
 * number in the reader's language. Never an invented name.
 */
fun episodeName(context: Context, label: EpisodeLabel): String =
    label.name ?: code(label)

/** S01E05, from the panel's own season and episode numbers, never from its title. */
fun code(label: EpisodeLabel): String = String.format(
    java.util.Locale.US,
    "S%02dE%02d",
    label.season,
    label.number
)

/**
 * The line under an episode's title: the panel's code when the name above it came from OMDb, then
 * when it aired and its score. The code is not repeated when it is the title itself.
 */
fun episodeMeta(
    label: EpisodeLabel,
    nameFromOmdb: String?,
    airDate: String?,
    rating: Double?
): String = listOfNotNull(
    nameFromOmdb?.let { code(label) },
    numericDate(airDate),
    rating?.let { String.format(java.util.Locale.US, "%.1f", it) }
).joinToString(" · ")

/** The same words inside the player, where the number and the name share one line. */
fun episodeLine(context: Context, label: EpisodeLabel): String =
    context.getString(R.string.episode_line, num(label.number), episodeName(context, label))

/** How much of the episode is left, in whole minutes, the way the home row says it. */
fun minutesLeft(progress: UserDataStore.Progress): Int {
    val left = (progress.durationMs - progress.positionMs).coerceAtLeast(0L)
    return ((left + 59_999L) / 60_000L).toInt()
}

/**
 * The player sheet's line for one episode: the number, the name, and how much is left when there is
 * a saved position. One builder, used by the player and by the capture that proves it.
 */
fun episodeSheetLine(context: Context, row: EpisodeRow.Item): String {
    val line = episodeLine(context, row.label)
    val progress = row.progress ?: return line
    return line + " · " + context.resources.getQuantityString(
        R.plurals.minutes_left,
        minutesLeft(progress),
        num(minutesLeft(progress))
    )
}
