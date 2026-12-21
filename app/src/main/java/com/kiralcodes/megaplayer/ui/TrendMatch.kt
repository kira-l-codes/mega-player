package com.kiralcodes.megaplayer.ui

import com.kiralcodes.megaplayer.data.PosterSnapshot
import com.kiralcodes.megaplayer.data.TrendRowSnapshot
import com.kiralcodes.megaplayer.data.WatchTitle

/** One provider's row as the screen draws it: the titles his catalogue actually holds. */
data class TrendRow(
    /** How many titles the provider's list returned for his country, matched or not. */
    val returned: Int,
    val items: List<PosterItem>
)

/**
 * The section's matching rule: a title on a provider's list becomes a card only when his own
 * catalogue holds it, because a card he cannot open would make the row a lie.
 *
 * The list is ranked by the provider and that order is kept. A title is found by its cleaned name
 * in either language - the list answers with the English title and, in the Arabic build, with the
 * Arabic one - and the year has to agree within one, which is what keeps a remake away from the
 * original.
 */
/** The row as it goes to the disk, and back: the section is drawn from this before any request. */
fun TrendRow.toSnapshot(): TrendRowSnapshot =
    TrendRowSnapshot(returned, items.map { it.toSnapshot() })

fun PosterItem.toSnapshot(): PosterSnapshot = PosterSnapshot(
    id = id,
    title = title,
    image = image,
    subtitle = subtitle,
    isSeries = isSeries,
    categoryId = categoryId,
    added = added,
    rating = rating,
    ext = ext,
    year = year,
    genre = genre,
    plot = plot,
    duration = duration
)

fun TrendRowSnapshot.toRow(): TrendRow = TrendRow(returned, items.map { it.toPoster() })

fun PosterSnapshot.toPoster(): PosterItem = PosterItem(
    id = id,
    title = title,
    image = image,
    subtitle = subtitle,
    isSeries = isSeries,
    categoryId = categoryId,
    added = added,
    rating = rating,
    ext = ext,
    year = year,
    genre = genre,
    plot = plot,
    duration = duration
)

/**
 * His catalogue, cleaned once and kept: the eight rows ask the same shelf the same question, and
 * cleaning a large catalogue for every row was what made the section take eleven seconds on six
 * thousand titles - and, with eight rows cleaning at once, what made a phone run out of memory.
 */
class TrendIndex(catalogue: List<PosterItem>) {

    internal class Entry(val item: PosterItem, val keys: Keys, val year: Int?)

    private val entries: List<Entry> = catalogue.mapNotNull { poster ->
        val keys = keys(poster.title)
        if (keys.latin.length < 3 && keys.any.length < 3) null
        else Entry(poster, keys, yearOf(poster.subtitle))
    }

    /** Exact names first, so the common case is one lookup instead of a walk of the shelf. */
    private val byLatin: Map<String, Entry> = entries.associateBy { it.keys.latin }

    private val byAny: Map<String, Entry> = entries.associateBy { it.keys.any }

    /** A name that is only part of a panel's title is looked for among the titles it starts with. */
    private val byToken: Map<String, List<Entry>> = entries.groupBy { it.keys.latin.takeWhile { c -> c != ' ' } }

    fun match(titles: List<WatchTitle>): TrendRow {
        if (entries.isEmpty()) return TrendRow(titles.size, emptyList())
        val out = ArrayList<PosterItem>()
        val taken = HashSet<String>()
        for (title in titles) {
            val wanted = ArrayList<Keys>(2)
            wanted.add(keys(title.title))
            title.originalTitle?.let { wanted.add(keys(it)) }
            var best: Entry? = null
            var bestRank = Int.MAX_VALUE
            for (key in wanted) {
                val exact = byLatin[key.latin] ?: byAny[key.any]
                if (exact != null && exact.item.id !in taken && sameYear(title.year, exact.year)) {
                    best = exact
                    bestRank = 0
                    break
                }
            }
            if (best == null) {
                // Only the titles that begin with the same word can answer to a partial name.
                val pool = ArrayList<Entry>(8)
                for (key in wanted) {
                    val token = key.latin.takeWhile { c -> c != ' ' }
                    if (token.length >= 3) byToken[token]?.let { pool.addAll(it) }
                }
                for (entry in pool) {
                    if (entry.item.id in taken) continue
                    val rank = bestRank(wanted, entry, title.year) ?: continue
                    if (rank < bestRank) {
                        bestRank = rank
                        best = entry
                    }
                }
            }
            val hit = best ?: continue
            taken.add(hit.item.id)
            out.add(hit.item)
        }
        return TrendRow(titles.size, out)
    }
}

/** The one-shot form, for tests and for a single row. */
fun matchTrends(titles: List<WatchTitle>, catalogue: List<PosterItem>): TrendRow =
    TrendIndex(catalogue).match(titles)


internal data class Keys(val latin: String, val any: String)

internal fun keys(raw: String): Keys = Keys(latin = cleanTitle(raw), any = cleanName(raw))

/** Lower is better: an exact name beats a name that merely starts with it. */
internal fun bestRank(wanted: List<Keys>, item: TrendIndex.Entry, year: Int?): Int? {
    if (year != null && item.year != null && kotlin.math.abs(year - item.year) > 1) return null
    var best: Int? = null
    for (key in wanted) {
        val rank = rankOf(key.latin, item.keys.latin) ?: rankOf(key.any, item.keys.any)
        if (rank != null && (best == null || rank < best!!)) best = rank
    }
    return best
}

private fun sameYear(year: Int?, other: Int?): Boolean {
    if (year == null || other == null) return true
    return kotlin.math.abs(year - other) <= 1
}

/** 0 exact, 1 the list's title starts his name, 2 his name carries it as whole words. */
private fun rankOf(wanted: String, name: String): Int? {
    if (wanted.length < 3 || name.length < 3) return null
    return when {
        name == wanted -> 0
        name.startsWith("$wanted ") -> 1
        name.endsWith(" $wanted") -> 2
        name.contains(" $wanted ") -> 2
        else -> null
    }
}

/**
 * A panel's title as the words that identify it, with Arabic kept. The Arabic build of the list
 * answers in Arabic, so a cleaner that throws Arabic away - right for an English chart - would
 * match nothing there. Decoration still goes: brackets, quality tags, a trailing year.
 */
fun cleanName(raw: String): String {
    var text = raw.lowercase()
    text = text.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]|\\{[^}]*\\}"), " ")
    text = text.replace(
        Regex("\\b(4k|8k|uhd|hd|sd|fhd|fullhd|bluray|brrip|webrip|web-dl|hdtv|dvdrip|x264|x265|hevc|aac|ac3|remux|proper|repack|extended|unrated|dubbed|subbed|مترجم|مدبلج)\\b"),
        " "
    )
    text = text.replace(Regex("\\b\\d{3,4}p\\b"), " ")
    text = text.replace(Regex("\\b(19|20)\\d{2}\\b"), " ")
    text = text.replace(Regex("[^\\p{L}\\p{N}&]+"), " ")
    return text.trim().replace(Regex("\\s+"), " ")
}

/** The year a poster's own line carries, when it carries one. */
private fun yearOf(subtitle: String?): Int? =
    subtitle?.let { Regex("\\b(19|20)\\d{2}\\b").find(it)?.value?.toIntOrNull() }
