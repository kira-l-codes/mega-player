package com.kiralcodes.megaplayer.data

import com.kiralcodes.megaplayer.BuildConfig
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Talks to an Xtream Codes server (player_api.php) and builds playback URLs.
 *
 * The data strategy follows what works on large providers: the whole catalogue is fetched once per
 * kind, categories come from their own endpoint, and the app filters locally. A panel will ban an
 * address that fires a burst of requests, so at most two go out at a time, and a request that fails
 * for a passing reason is retried with a growing pause.
 */
class XtreamApi(server: String, private val username: String, private val password: String) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(CATALOG_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val gate = Semaphore(MAX_PARALLEL)

    val base: String = normalize(server)

    private fun normalize(raw: String): String {
        var value = raw.trim()
        if (!value.startsWith("http://") && !value.startsWith("https://")) value = "http://$value"
        value = value.replace(Regex("/(player_api\\.php|get\\.php|panel_api\\.php).*$", RegexOption.IGNORE_CASE), "")
        while (value.endsWith("/")) value = value.dropLast(1)
        return value
    }

    private fun apiUrl(action: String?, params: Map<String, String> = emptyMap()): HttpUrl {
        val builder = "$base/player_api.php".toHttpUrlOrNull()?.newBuilder()
            ?: throw IOException("Bad server address")
        builder.addQueryParameter("username", username)
        builder.addQueryParameter("password", password)
        if (action != null) builder.addQueryParameter("action", action)
        for ((key, value) in params) builder.addQueryParameter(key, value)
        return builder.build()
    }

    private fun get(
        url: HttpUrl,
        retries: Int = RETRIES,
        client: OkHttpClient = this.client
    ): String {
        var attempt = 0
        while (true) {
            try {
                return execute(url, client)
            } catch (error: AuthException) {
                throw error
            } catch (error: IOException) {
                if (attempt >= retries) throw error
                attempt++
                Thread.sleep(1000L * (1 shl (attempt - 1)) + Random.nextLong(400))
            }
        }
    }

    private fun execute(url: HttpUrl, client: OkHttpClient = this.client): String {
        gate.acquire()
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "MegaPlayer/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body?.string()
                if (body.isNullOrBlank()) throw IOException("Empty response")
                return body
            }
        } finally {
            gate.release()
        }
    }

    /**
     * A public feed outside the panel: no account involved, and its own short deadline. The
     * catalogue's read timeout is a minute and a half because a panel can be slow; a chart that
     * has not answered in fifteen seconds is not coming, and the row must not wait on it.
     */
    fun chart(url: String): String {
        val target = url.toHttpUrlOrNull() ?: throw IOException("Bad chart address")
        val feed = client.newBuilder()
            .callTimeout(CHART_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
        return get(target, retries = CHART_RETRIES, client = feed)
    }

    fun authenticate(): AccountInfo =
        XtreamParser.parseAccount(get(apiUrl(null))) ?: throw AuthException("Login refused")

    fun liveCategories(): List<Category> =
        XtreamParser.parseCategories(get(apiUrl("get_live_categories")))

    /** The whole live catalogue: one request, then the app filters by category locally. */
    fun liveChannels(): List<LiveChannel> =
        XtreamParser.parseLiveChannels(get(apiUrl("get_live_streams"), retries = CATALOG_RETRIES))

    fun vodCategories(): List<Category> =
        XtreamParser.parseCategories(get(apiUrl("get_vod_categories")))

    fun movies(): List<Movie> =
        XtreamParser.parseMovies(get(apiUrl("get_vod_streams"), retries = CATALOG_RETRIES))

    fun seriesCategories(): List<Category> =
        XtreamParser.parseCategories(get(apiUrl("get_series_categories")))

    fun series(): List<Series> =
        XtreamParser.parseSeries(get(apiUrl("get_series"), retries = CATALOG_RETRIES))

    /** The panel's own answer for one film, untouched: the diagnostic export sends this back. */
    fun vodInfoRaw(streamId: String): String =
        get(apiUrl("get_vod_info", mapOf("vod_id" to streamId)))

    /** The panel's own answer for one show, untouched. */
    fun seriesRaw(seriesId: String): String =
        get(apiUrl("get_series_info", mapOf("series_id" to seriesId)))

    fun vodInfo(streamId: String): VodInfo =
        XtreamParser.parseVodInfo(get(apiUrl("get_vod_info", mapOf("vod_id" to streamId))))
            ?: throw IOException("No movie info")

    fun seriesDetail(seriesId: String): SeriesDetail =
        XtreamParser.parseSeriesDetail(get(apiUrl("get_series_info", mapOf("series_id" to seriesId))))
            ?: throw IOException("Series not found")

    /**
     * The next programmes on a channel, for the hero line and the channel info screen.
     * Servers that carry no EPG answer with an empty list rather than an error.
     */
    fun shortEpg(streamId: String, limit: Int = 12): List<EpgProgramme> =
        XtreamParser.parseEpg(get(apiUrl("get_short_epg", mapOf("stream_id" to streamId, "limit" to limit.toString()))))

    /** The channel's whole day of programmes. */
    fun daySchedule(streamId: String): List<EpgProgramme> =
        XtreamParser.parseEpg(get(apiUrl("get_simple_data_table", mapOf("stream_id" to streamId))))

    fun liveUrl(streamId: String): String = "$base/live/$username/$password/$streamId.m3u8"

    fun movieUrl(streamId: String, extension: String): String =
        "$base/movie/$username/$password/$streamId.$extension"

    fun episodeUrl(episodeId: String, extension: String): String =
        "$base/series/$username/$password/$episodeId.$extension"

    private companion object {
        const val MAX_PARALLEL = 2
        const val RETRIES = 3
        const val CATALOG_RETRIES = 1
        const val CATALOG_TIMEOUT_SECONDS = 90L
        const val CHART_TIMEOUT_SECONDS = 15L
        const val CHART_RETRIES = 1
    }
}
