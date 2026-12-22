package com.kiralcodes.megaplayer.data

/** One episode as it should be read: the season, the number in it, and the name if there is one. */
data class EpisodeLabel(val season: Int, val number: Int, val name: String?)

/**
 * The provider sends one string per episode that repeats everything: the show's name, the season
 * and episode markers, and a title. "Breaking Bad ( عائلي ) - S01E01 - Episode 1" printed raw puts
 * the show name on every row and the episode number on it three times, and that is why the list
 * read as broken. This takes the parts apart, and says nothing when the provider gave no real title
 * rather than inventing one from the placeholder.
 */
object EpisodeTitle {

    /** S01E01, s1e1, S01.E01, S01 E01: the panels in use all write the pair this way. */
    private val MARKER = Regex("(?i)\\bS(\\d{1,3})[ ._-]?E(\\d{1,4})\\b")

    /** A placeholder, not a title: "Episode 1", "Ep 4", "الحلقة 3". */
    private val PLACEHOLDER = Regex("(?i)^(episode|ep|الحلقة|حلقة)\\s*\\d*$")

    private val EDGES = charArrayOf('-', ':', '|', '.', '–', '—', '_', ' ')

    fun label(raw: String, season: Int, number: Int): EpisodeLabel {
        val text = digits(raw.trim())
        val marker = MARKER.find(text)
        var foundSeason = season
        var foundNumber = number
        var rest = text
        if (marker != null) {
            // The marker is stripped from the name only. Numbering is the panel's own episode_num,
            // because the two disagree: episode 5 can be titled S01E06.
            rest = text.substring(marker.range.last + 1)
        }
        val name = rest.trim(*EDGES).trim().takeIf { it.isNotEmpty() && !PLACEHOLDER.matches(it) }
        return EpisodeLabel(foundSeason, foundNumber, name?.take(80))
    }

    /**
     * Some panels write the marker with Arabic-Indic digits ("S٠١E٠١"). The pattern reads ASCII, so
     * the digits are folded first; the title itself is otherwise untouched.
     */
    private fun digits(text: String): String {
        if (text.none { it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' }) return text
        val out = StringBuilder(text.length)
        for (c in text) {
            out.append(
                when (c) {
                    in '\u0660'..'\u0669' -> '0' + (c - '\u0660')
                    in '\u06F0'..'\u06F9' -> '0' + (c - '\u06F0')
                    else -> c
                }
            )
        }
        return out.toString()
    }
}
