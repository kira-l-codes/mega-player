package com.kiralcodes.megaplayer.ui

import android.content.Context
import com.kiralcodes.megaplayer.R

/** Where a tap on a wide card goes: a page of its own, or straight into playback. */
sealed class WideTap {
    data class Series(val id: String, val name: String, val cover: String?) : WideTap()
    data class Movie(
        val id: String,
        val title: String,
        val image: String?,
        val meta: String?,
        val ext: String
    ) : WideTap()

    /** A live channel: no page to read, so the tap is the play button. */
    data object Play : WideTap()
}

/**
 * The card decides the destination, not the row it sits in. A film or an episode carries what its
 * page needs, so the tap lands there and he chooses whether to play; only a live channel plays.
 * An episode saved before the show's id was stored is matched by name through [seriesIdOf].
 */
fun wideTap(card: WideCard, seriesIdOf: (String) -> String? = { null }): WideTap =
    when (card.type) {
        "movie" -> WideTap.Movie(card.id, card.title, card.image, card.subtitle, card.ext)
        "episode" -> {
            val series = card.seriesId?.takeIf { it.isNotBlank() } ?: seriesIdOf(card.title)
            if (series.isNullOrBlank()) WideTap.Play else WideTap.Series(series, card.title, card.image)
        }

        else -> WideTap.Play
    }

/** Opens the card's own page. False when there is no page and the card plays instead. */
fun startWideTap(context: Context, tap: WideTap): Boolean = when (tap) {
    is WideTap.Series -> {
        SeriesDetailActivity.start(context, tap.id, tap.name, tap.cover)
        true
    }

    is WideTap.Movie -> {
        MovieDetailActivity.start(
            context,
            tap.id,
            tap.title,
            tap.image,
            withoutTimeLeft(context, tap.meta),
            null,
            tap.ext
        )
        true
    }

    WideTap.Play -> false
}

/**
 * A resumed title stores the line it was opened with, and that line already carried a time left;
 * appending another one made cards read "★ 4 · 87 min left · 86 min left".
 */
internal fun withoutTimeLeft(context: Context, text: String?): String? {
    if (text.isNullOrBlank()) return null
    val template = context.resources.getQuantityString(R.plurals.minutes_left, 0, "0")
    val pattern = Regex("^" + Regex.escape(template).replace("0", "\\E\\d+\\Q") + "$")
    val kept = text.split(" · ").filterNot { pattern.matches(it.trim()) }
    return kept.joinToString(" · ").ifBlank { null }
}
