package com.kiralcodes.megaplayer.data

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** What OMDb knows about one episode: its real title, when it aired, what it is about, its score. */
data class OmdbEpisode(
    val title: String?,
    val released: String?,
    val plot: String?,
    val rating: Double?
)

/** What OMDb knows about a title, in the words the app shows. */
data class OmdbInfo(
    val imdbId: String,
    val title: String,
    val plot: String?,
    val genres: List<String>,
    val year: String?,
    val released: String?,
    val runtime: String?,
    val rating: Double?,
    val votes: String?,
    val country: String?,
    val director: String?,
    val writers: List<String>,
    val actors: List<String>,
    val poster: String?,
    val awards: String?
)

/**
 * OMDb, the outside source: IMDb's own data, used only to fill what the panel left empty. The
 * panel always wins; an English OMDb plot never replaces Arabic text from the provider.
 *
 * Matching is by the cleaned title and the year, with type=movie for films and type=series for
 * shows. A hit needs a name match or a year within one: no hit means no field, never a guess.
 * Answers are kept on the phone for twelve hours. With no key the whole thing stays off.
 */
class OmdbClient(private val context: Context) {

    private val root = File(context.applicationContext.filesDir, "omdb")
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    /** Read fresh each time: the owner can paste a key and expect it to work without a restart. */
    val key: String get() = OmdbKeyStore(context).key

    /** With no key in Settings the outside source stays off and the panel data stands alone. */
    val enabled: Boolean get() = key.isNotBlank()

    fun info(type: String, title: String, year: String?): OmdbInfo? {
        // Tests answer here so the fill can be drawn without reaching the network.
        testAnswer?.let { return it(type, title, year) }
        if (!enabled) return null
        val wanted = clean(title)
        if (wanted.isBlank()) return null
        val cacheKey = (if (type == "movie") "m:" else "s:") + wanted.lowercase() + ":" + (year ?: "")
        cached(cacheKey)?.let { return it }
        val info = lookUp(type, wanted, year) ?: return null
        save(cacheKey, info)
        return info
    }

    /**
     * One episode of a show, by the show's IMDb id and the panel's own season and episode numbers.
     * This is where a show's episode titles, air dates and plots come from: his panel sends none.
     */
    fun episode(seriesImdbId: String, season: Int, number: Int): OmdbEpisode? {
        testEpisodeAnswer?.let { return it(seriesImdbId, season, number) }
        if (!enabled || seriesImdbId.isBlank() || season <= 0 || number <= 0) return null
        val cacheKey = "e:" + seriesImdbId + ":" + season + ":" + number
        val file = cacheFile(cacheKey)
        if (file != null && file.isFile &&
            System.currentTimeMillis() - file.lastModified() <= KEEP_MS
        ) {
            runCatching { JSONObject(file.readText()) }.getOrNull()?.let { saved ->
                return OmdbEpisode(
                    title = saved.optString("title").ifBlank { null },
                    released = saved.optString("released").ifBlank { null },
                    plot = saved.optString("plot").ifBlank { null },
                    rating = saved.optDouble("rating", 0.0).takeIf { it > 0.0 }
                )
            }
        }
        val body = raw(
            mapOf(
                "i" to seriesImdbId,
                "Season" to season.toString(),
                "Episode" to number.toString()
            )
        ) ?: return null
        val found = OmdbEpisode(
            title = body.optString("Title").takeIf { it.isNotBlank() && it != "N/A" },
            released = body.optString("Released").takeIf { it.isNotBlank() && it != "N/A" },
            plot = body.optString("Plot").takeIf { it.isNotBlank() && it != "N/A" },
            rating = body.optString("imdbRating").toDoubleOrNull()?.takeIf { it > 0.0 }
        )
        if (file != null) {
            runCatching {
                file.parentFile?.mkdirs()
                file.writeText(
                    JSONObject().apply {
                        put("title", found.title.orEmpty())
                        put("released", found.released.orEmpty())
                        put("plot", found.plot.orEmpty())
                        put("rating", found.rating?.takeIf { it.isFinite() } ?: 0.0)
                    }.toString()
                )
            }
        }
        return found
    }

    /**
     * Last resort when a name lookup finds nothing: a search by name, then the first hit of the same
     * kind that is not years away from the one we were given. This is what saves titles whose
     * punctuation or subtitle differs between the panel and IMDb.
     */
    private fun search(type: String, title: String, year: String?): OmdbInfo? {
        val body = raw(mapOf("s" to title, "type" to type)) ?: return null
        val results = body.optJSONArray("Search") ?: return null
        val wanted = year?.toIntOrNull() ?: 0
        var best: String? = null
        var bestGap = Int.MAX_VALUE
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            val id = row.optString("imdbID").ifBlank { continue }
            if (!row.optString("Type").equals(type, ignoreCase = true)) continue
            val itsYear = row.optString("Year").take(4).toIntOrNull() ?: 0
            val gap = if (wanted > 0 && itsYear > 0) kotlin.math.abs(itsYear - wanted) else 0
            if (gap > 1) continue
            if (gap < bestGap) {
                best = id
                bestGap = gap
            }
        }
        val id = best ?: return null
        return query(mapOf("i" to id))
    }

    /**
     * A check of this key on its own, for the Test button. One title everybody can look up, so the
     * answer is about the key and not about a title the service does not have.
     */
    fun check(): KeyCheck = check(key)

    /** The same check for a key that has been typed but not saved yet. */
    fun check(candidate: String): KeyCheck {
        val key = candidate.trim()
        if (key.isBlank()) return KeyCheck.MISSING
        val url = runCatching {
            "https://www.omdbapi.com/".toHttpUrl().newBuilder()
                .addQueryParameter("i", "tt0133093")
                .addQueryParameter("apikey", key)
                .build()
        }.getOrNull() ?: return KeyCheck.NO_ANSWER
        return runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                // A refused key comes back as a failure with the key named in it.
                if (response.code in 200..299 && body.contains("\"Response\":\"False\"")) {
                    KeyCheck.REJECTED
                } else {
                    FanartClient.classify(response.code, body)
                }
            }
        }.getOrNull() ?: KeyCheck.NO_ANSWER
    }

    private fun raw(params: Map<String, String>): JSONObject? {
        val url = runCatching {
            val builder = "https://www.omdbapi.com/".toHttpUrl().newBuilder()
            params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
            builder.addQueryParameter("plot", "full")
            builder.addQueryParameter("apikey", key)
            builder.build()
        }.getOrNull() ?: return null
        return runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return null
                JSONObject(response.body?.string().orEmpty())
            }
        }.getOrNull()?.takeIf { !it.optString("Response").equals("False", true) }
    }

    private fun lookUp(type: String, title: String, year: String?): OmdbInfo? {
        val byTitle = query(mapOf("t" to title, "type" to type) + (year?.let { mapOf("y" to it) } ?: emptyMap()))
        val found = byTitle ?: run {
            // The provider's year can be the release year of a different cut: try without it, but
            // only take a hit whose year is within one of the one we were given.
            val loose = query(mapOf("t" to title, "type" to type)) ?: return null
            val wantedYear = year?.toIntOrNull() ?: 0
            val itsYear = loose.year?.toIntOrNull() ?: 0
            if (wantedYear > 0 && itsYear > 0 && kotlin.math.abs(itsYear - wantedYear) > 1) return null
            loose
        }
        return found ?: search(type, title, year)
    }

    private fun query(params: Map<String, String>): OmdbInfo? {
        val url = runCatching {
            val builder = "https://www.omdbapi.com/".toHttpUrl().newBuilder()
            params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
            builder.addQueryParameter("plot", "full")
            builder.addQueryParameter("apikey", key)
            builder.build()
        }.getOrNull() ?: return null
        val body = runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return null
                JSONObject(response.body?.string().orEmpty())
            }
        }.getOrNull() ?: return null
        if (body.optString("Response").equals("False", true)) return null
        val id = body.optString("imdbID").ifBlank { return null }
        return OmdbInfo(
            imdbId = id,
            title = body.optString("Title"),
            plot = body.optString("Plot").takeIf { it.isNotBlank() && it != "N/A" },
            genres = split(body.optString("Genre")),
            year = body.optString("Year").take(4).ifBlank { null },
            released = body.optString("Released").takeIf { it.isNotBlank() && it != "N/A" },
            runtime = body.optString("Runtime").takeIf { it.isNotBlank() && it != "N/A" },
            rating = body.optString("imdbRating").toDoubleOrNull()?.takeIf { it > 0.0 },
            votes = body.optString("imdbVotes").takeIf { it.isNotBlank() && it != "N/A" },
            country = body.optString("Country").takeIf { it.isNotBlank() && it != "N/A" },
            director = body.optString("Director").takeIf { it.isNotBlank() && it != "N/A" },
            writers = split(body.optString("Writer")),
            actors = split(body.optString("Actors")),
            poster = body.optString("Poster").takeIf { it.isNotBlank() && it != "N/A" },
            awards = body.optString("Awards").takeIf { it.isNotBlank() && it != "N/A" }
        )
    }

    private fun split(raw: String): List<String> =
        raw.split(',').map { it.trim() }.filter { it.isNotEmpty() && it != "N/A" }

    // region cache: twelve hours on the phone

    private fun cached(key: String): OmdbInfo? {
        val file = cacheFile(key) ?: return null
        if (!file.isFile) return null
        if (System.currentTimeMillis() - file.lastModified() > KEEP_MS) return null
        return runCatching { decode(JSONObject(file.readText())) }.getOrNull()
    }

    private fun save(key: String, info: OmdbInfo) {
        val file = cacheFile(key) ?: return
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(encode(info).toString())
        }
    }

    private fun cacheFile(key: String): File? {
        val name = key.lowercase().replace(Regex("[^a-z0-9:._-]"), "_").take(120)
        return File(root, name + ".json")
    }

    private fun encode(info: OmdbInfo): JSONObject = JSONObject().apply {
        put("id", info.imdbId)
        put("title", info.title)
        put("plot", info.plot.orEmpty())
        put("genres", org.json.JSONArray(info.genres))
        put("year", info.year.orEmpty())
        put("released", info.released.orEmpty())
        put("runtime", info.runtime.orEmpty())
        put("rating", info.rating?.takeIf { it.isFinite() } ?: 0.0)
        put("votes", info.votes.orEmpty())
        put("country", info.country.orEmpty())
        put("director", info.director.orEmpty())
        put("writers", org.json.JSONArray(info.writers))
        put("actors", org.json.JSONArray(info.actors))
        put("poster", info.poster.orEmpty())
        put("awards", info.awards.orEmpty())
    }

    private fun decode(json: JSONObject): OmdbInfo = OmdbInfo(
        imdbId = json.optString("id"),
        title = json.optString("title"),
        plot = json.optString("plot").ifBlank { null },
        genres = strings(json, "genres"),
        year = json.optString("year").ifBlank { null },
        released = json.optString("released").ifBlank { null },
        runtime = json.optString("runtime").ifBlank { null },
        rating = json.optDouble("rating", 0.0).takeIf { it > 0.0 },
        votes = json.optString("votes").ifBlank { null },
        country = json.optString("country").ifBlank { null },
        director = json.optString("director").ifBlank { null },
        writers = strings(json, "writers"),
        actors = strings(json, "actors"),
        poster = json.optString("poster").ifBlank { null },
        awards = json.optString("awards").ifBlank { null }
    )

    private fun strings(json: JSONObject, name: String): List<String> {
        val out = ArrayList<String>()
        json.optJSONArray(name)?.let { for (i in 0 until it.length()) out.add(it.optString(i)) }
        return out
    }

    // endregion

    companion object {
        /** Set only by tests so the fill can be drawn without the network; null in the app. */
        @Volatile
        var testAnswer: ((String, String?, String?) -> OmdbInfo?)? = null

        /** Set only by tests: what an episode lookup should answer. */
        @Volatile
        var testEpisodeAnswer: ((String, Int, Int) -> OmdbEpisode?)? = null

        private const val KEEP_MS = 12 * 60 * 60 * 1000L

        private val JUNK = Regex(
            "\\b(4k|uhd|fhd|hd|sd|hevc|h26[45]|x26[45]|multi|vip|dub(bed)?|sub(bed|s)?|vostfr|cam|ts|web[- ]?dl|bluray|1080p|720p|2160p|imax)\\b",
            RegexOption.IGNORE_CASE
        )

        /** The provider's title without its quality tags, language prefix, year or season marks. */
        fun clean(raw: String): String = raw
            .replace(Regex("^\\s*[\\[(|][^\\])|]{1,12}[\\])|]\\s*"), "")
            .replace(Regex("^\\s*[A-Za-z]{2,4}\\s*[|:\\-–]\\s+"), "")
            .replace(Regex("[\\[(][^\\])]*[\\])]"), " ")
            .replace(Regex("\\b(19|20)\\d\\d\\b"), " ")
            .replace(JUNK, " ")
            .replace(Regex("\\bs\\d{1,2}(e\\d{1,3})?\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("[._]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .replace(Regex("\\s+(US|UK)$"), "")
    }
}
