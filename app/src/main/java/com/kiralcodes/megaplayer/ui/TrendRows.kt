package com.kiralcodes.megaplayer.ui

import com.kiralcodes.megaplayer.data.TrendEntry

/**
 * One chart title that his catalogue actually holds, with every entry that answers to it. The
 * poster comes from the chart; the matches are what the tap offers, because a panel's names are
 * decorated ("Shelter", "Take Shelter", "Shelter in Place HD") and picking one silently would hide
 * the rest.
 */
data class TrendCard(
    val title: String,
    val year: Int?,
    val image: String?,
    val isSeries: Boolean,
    val matches: List<PosterItem>
) {
    /** The row renders chart posters through the same card the rest of the app uses. */
    val poster: PosterItem
        get() = PosterItem(
            id = "trend:" + title + (year?.let { "|$it" } ?: ""),
            title = title,
            image = image,
            subtitle = year?.toString(),
            isSeries = isSeries,
            categoryId = ""
        )
}

/**
 * The chart, filtered to what he can actually watch: a title with no entry in the catalogue is not
 * shown at all, because padding the row with titles he cannot open would make the label a lie.
 */
fun trendCards(entries: List<TrendEntry>, catalogue: List<PosterItem>): List<TrendCard> {
    if (catalogue.isEmpty()) return emptyList()
    val cleaned = catalogue.map { it to cleanTitle(it.title) }.filter { it.second.isNotEmpty() }
    val out = ArrayList<TrendCard>()
    val seen = HashSet<String>()
    for (entry in entries) {
        val wanted = cleanTitle(entry.title)
        if (wanted.length < 3) continue
        if (!seen.add(wanted)) continue
        val matches = cleaned.asSequence()
            .mapNotNull { (item, name) -> rank(wanted, name)?.let { item to it } }
            // The year on the chart decides first; how close the name is breaks the tie.
            .sortedWith(compareBy({ if (sameYear(entry.year, it.first)) 0 else 1 }, { it.second }))
            .map { it.first }
            .toList()
        if (matches.isEmpty()) continue
        out.add(TrendCard(entry.title, entry.year, entry.poster, entry.isSeries, matches))
    }
    return out
}

/** 0 exact, 1 the chart title starts the panel's name, 2 the name contains it as whole words. */
private fun rank(wanted: String, name: String): Int? = when {
    name == wanted -> 0
    name.startsWith("$wanted ") -> 1
    name.endsWith(" $wanted") -> 2
    name.contains(" $wanted ") -> 2
    else -> null
}

private fun sameYear(year: Int?, item: PosterItem): Boolean {
    if (year == null) return false
    return item.subtitle?.contains(year.toString()) == true
}

/**
 * A panel's title as the words that identify it: the show name is usually followed by decoration -
 * "( عائلي )", "- مترجم", "HD", a year, a quality tag - and none of that is part of the name the
 * chart uses. Matching on the raw string would miss almost everything.
 */
fun cleanTitle(raw: String): String {
    var text = raw.lowercase()
    text = text.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]|\\{[^}]*\\}"), " ")
    text = text.replace(Regex("[\\u0600-\\u06FF]+"), " ")
    text = text.replace(
        Regex("\\b(4k|8k|uhd|hd|sd|fhd|fullhd|bluray|brrip|webrip|web-dl|hdtv|dvdrip|x264|x265|hevc|aac|ac3|remux|proper|repack|extended|unrated|dubbed|subbed)\\b"),
        " "
    )
    text = text.replace(Regex("\\b\\d{3,4}p\\b"), " ")
    text = text.replace(Regex("\\b(19|20)\\d{2}\\b"), " ")
    text = text.replace(Regex("[^a-z0-9&]+"), " ")
    return text.trim().replace(Regex("\\s+"), " ")
}
