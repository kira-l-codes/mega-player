package com.kiralcodes.megaplayer.data

import org.json.JSONObject

/** One title on an outside chart: what it is called there, the year, and its artwork. */
data class TrendEntry(
    val title: String,
    val year: Int?,
    val poster: String?,
    val isSeries: Boolean
)

/**
 * The trend chart the app reads. Apple publishes storefront charts as public JSON with no key and
 * no account, so the ranking comes from outside and the app only decides what it can show: the
 * titles that already exist in his catalogue. What the chart is stays in the row's own label -
 * what people buy and rent on Apple TV in that storefront, not a count of every viewer anywhere.
 */
object TrendSource {

    /** The storefront whose chart is read. Lebanon's own store is thin and years out of date. */
    const val STOREFRONT = "us"

    /** Where the feed lives. Only a test changes it, to serve a chart from its own server. */
    var host: String = "https://itunes.apple.com"

    fun url(isSeries: Boolean, storefront: String = STOREFRONT, limit: Int = 100): String {
        val chart = if (isSeries) "toptvseasons" else "topmovies"
        return host.trimEnd('/') + "/$storefront/rss/$chart/limit=$limit/json"
    }

    fun parse(body: String, isSeries: Boolean): List<TrendEntry> {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val entries = root.optJSONObject("feed")?.optJSONArray("entry") ?: return emptyList()
        val out = ArrayList<TrendEntry>(entries.length())
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: continue
            val title = item.optJSONObject("im:name")?.optString("label")?.trim().orEmpty()
            if (title.isEmpty()) continue
            val released = item.optJSONObject("im:releaseDate")?.optString("label").orEmpty()
            val year = Regex("(\\d{4})").find(released)?.groupValues?.get(1)?.toIntOrNull()
            out.add(
                TrendEntry(
                    title = title,
                    year = year,
                    poster = largestImage(item),
                    isSeries = isSeries
                )
            )
        }
        return out
    }

    /** The feed repeats the same artwork at several sizes; the last one is the biggest. */
    private fun largestImage(item: JSONObject): String? {
        val images = item.optJSONArray("im:image") ?: return null
        var best: String? = null
        for (i in 0 until images.length()) {
            val label = images.optJSONObject(i)?.optString("label").orEmpty()
            if (label.isNotEmpty()) best = label
        }
        return best
    }
}
