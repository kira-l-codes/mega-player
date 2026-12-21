package com.kiralcodes.megaplayer.data

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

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
class OmdbClient(context: Context) {

    private val root = File(context.applicationContext.filesDir, "omdb")
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val key = OmdbKeyStore(context).key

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
        return found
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
        put("rating", info.rating ?: 0.0)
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
