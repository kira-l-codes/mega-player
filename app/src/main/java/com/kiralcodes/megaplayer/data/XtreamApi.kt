package com.kiralcodes.megaplayer.data

import com.kiralcodes.megaplayer.BuildConfig
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Talks to an Xtream Codes server (player_api.php) and builds playback URLs. */
class XtreamApi(server: String, private val username: String, private val password: String) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    val base: String = normalize(server)

    private fun normalize(raw: String): String {
        var value = raw.trim()
        if (!value.startsWith("http://") && !value.startsWith("https://")) value = "http://$value"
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

    private fun get(url: HttpUrl): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "MegaPlayer/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body?.string() ?: throw IOException("Empty response")
        }
    }

    fun authenticate(): AccountInfo =
        XtreamParser.parseAccount(get(apiUrl(null))) ?: throw AuthException("Login refused")

    fun liveCategories(): List<Category> =
        XtreamParser.parseCategories(get(apiUrl("get_live_categories")))

    fun liveChannels(categoryId: String?): List<LiveChannel> {
        val params = if (categoryId.isNullOrBlank()) emptyMap() else mapOf("category_id" to categoryId)
        return XtreamParser.parseLiveChannels(get(apiUrl("get_live_streams", params)))
    }

    fun vodCategories(): List<Category> =
        XtreamParser.parseCategories(get(apiUrl("get_vod_categories")))

    fun movies(categoryId: String?): List<Movie> {
        val params = if (categoryId.isNullOrBlank()) emptyMap() else mapOf("category_id" to categoryId)
        return XtreamParser.parseMovies(get(apiUrl("get_vod_streams", params)))
    }

    fun seriesCategories(): List<Category> =
        XtreamParser.parseCategories(get(apiUrl("get_series_categories")))

    fun series(categoryId: String?): List<Series> {
        val params = if (categoryId.isNullOrBlank()) emptyMap() else mapOf("category_id" to categoryId)
        return XtreamParser.parseSeries(get(apiUrl("get_series", params)))
    }

    fun seriesDetail(seriesId: String): SeriesDetail =
        XtreamParser.parseSeriesDetail(get(apiUrl("get_series_info", mapOf("series_id" to seriesId))))
            ?: throw IOException("Series not found")

    fun liveUrl(streamId: String): String = "$base/live/$username/$password/$streamId.m3u8"

    fun movieUrl(streamId: String, extension: String): String =
        "$base/movie/$username/$password/$streamId.$extension"

    fun episodeUrl(episodeId: String, extension: String): String =
        "$base/series/$username/$password/$episodeId.$extension"
}
