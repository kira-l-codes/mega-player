package com.kiralcodes.megaplayer.data

import org.json.JSONArray
import org.json.JSONObject

/** One row of the Trending section: whose list it is, and the country that list is read for. */
data class TrendProvider(
    val key: String,
    val labelRes: Int,
    val packages: List<String>,
    val country: String,
    /** True for the one row that is a country of its own, so its label says which. */
    val marked: Boolean = false
)

/** One title on a provider's list: what it is called there, the year, and how to find its poster. */
data class WatchTitle(
    val title: String,
    val originalTitle: String?,
    val year: Int?,
    val tmdbId: Long?,
    val isSeries: Boolean,
    val poster: String?
)

/**
 * The trending lists, read from JustWatch's public catalogue. One query per row, because each row
 * is one provider in one country; the answer is ranked already, so the app never reorders it.
 */
object JustWatch {

    const val ENDPOINT = "https://apis.justwatch.com/graphql"

    /** Posters come as a template; these two fill it. The 332-wide cut is sharp on a phone. */
    private const val POSTER_ROOT = "https://images.justwatch.com"
    private const val POSTER_PROFILE = "s332"
    private const val POSTER_FORMAT = "jpg"

    const val FIRST = 40

    private const val QUERY = """query GetTrendingTitles(${'$'}country: Country!, ${'$'}language: Language!, ${'$'}first: Int!, ${'$'}filter: TitleFilter) {
  popularTitles(country: ${'$'}country, first: ${'$'}first, filter: ${'$'}filter, sortBy: TRENDING) {
    edges {
      node {
        __typename
        ... on Movie { objectType content(country: ${'$'}country, language: ${'$'}language) { title originalTitle originalReleaseYear posterUrl externalIds { tmdbId } } }
        ... on Show { objectType content(country: ${'$'}country, language: ${'$'}language) { title originalTitle originalReleaseYear posterUrl externalIds { tmdbId } } }
      }
    }
  }
}"""

    /** The request body for one row. Only a test changes the language or the country. */
    fun body(packages: List<String>, country: String, language: String, first: Int = FIRST): String {
        val variables = JSONObject()
            .put("country", country)
            .put("language", language)
            .put("first", first)
            .put(
                "filter",
                JSONObject().put("packages", JSONArray(packages))
            )
        return JSONObject()
            .put("operationName", "GetTrendingTitles")
            .put("variables", variables)
            .put("query", QUERY)
            .toString()
    }

    fun parse(body: String): List<WatchTitle> {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val edges = root.optJSONObject("data")
            ?.optJSONObject("popularTitles")
            ?.optJSONArray("edges") ?: return emptyList()
        val out = ArrayList<WatchTitle>(edges.length())
        for (i in 0 until edges.length()) {
            val node = edges.optJSONObject(i)?.optJSONObject("node") ?: continue
            val content = node.optJSONObject("content") ?: continue
            val title = content.optString("title").trim()
            if (title.isEmpty()) continue
            val poster = content.optString("posterUrl").ifBlank { null }?.let(::posterUrl)
            out.add(
                WatchTitle(
                    title = title,
                    originalTitle = content.optString("originalTitle").trim().ifBlank { null },
                    year = content.optInt("originalReleaseYear").takeIf { it > 0 },
                    tmdbId = content.optJSONObject("externalIds")
                        ?.optLong("tmdbId")?.takeIf { it > 0L },
                    isSeries = node.optString("objectType").equals("SHOW", ignoreCase = true),
                    poster = poster
                )
            )
        }
        return out
    }

    /** The template the answer carries is not a picture until the size and the format go in. */
    private fun posterUrl(template: String): String? {
        if (template.isBlank()) return null
        val filled = template
            .replace("{profile}", POSTER_PROFILE)
            .replace("{format}", POSTER_FORMAT)
        return if (filled.startsWith("http")) filled else POSTER_ROOT + filled
    }
}
