package com.kiralcodes.megaplayer.ui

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
fun matchTrends(titles: List<WatchTitle>, catalogue: List<PosterItem>): TrendRow {
    if (catalogue.isEmpty()) return TrendRow(titles.size, emptyList())
    val shelf = catalogue.map { ShelfItem(it, keys(it.title), yearOf(it.subtitle)) }
    val out = ArrayList<PosterItem>()
    val taken = HashSet<String>()
    for (title in titles) {
        if (out.size >= MAX_CARDS) break
        val wanted = ArrayList<Keys>(2)
        wanted.add(keys(title.title))
        title.originalTitle?.let { wanted.add(keys(it)) }
        val best = shelf.asSequence()
            .filter { it.item.id !in taken }
            .mapNotNull { item -> bestRank(wanted, item, title.year)?.let { item to it } }
            .minByOrNull { it.second }
            ?.first
            ?: continue
        taken.add(best.item.id)
        out.add(best.item)
    }
    return TrendRow(titles.size, out)
}

private const val MAX_CARDS = 20

private data class Keys(val latin: String, val any: String)

private data class ShelfItem(val item: PosterItem, val keys: Keys, val year: Int?)

private fun keys(raw: String): Keys = Keys(latin = cleanTitle(raw), any = cleanName(raw))

/** Lower is better: an exact name beats a name that merely starts with it. */
private fun bestRank(wanted: List<Keys>, item: ShelfItem, year: Int?): Int? {
    if (year != null && item.year != null && kotlin.math.abs(year - item.year) > 1) return null
    var best: Int? = null
    for (key in wanted) {
        val rank = rankOf(key.latin, item.keys.latin) ?: rankOf(key.any, item.keys.any)
        if (rank != null && (best == null || rank < best!!)) best = rank
    }
    return best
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
