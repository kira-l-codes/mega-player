package com.kiralcodes.megaplayer.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns Xtream Codes JSON into the app's models.
 *
 * Servers disagree on types: numbers arrive as ints or as strings, missing values as
 * null, "" or the literal text "null". Every read here goes through the same helpers.
 */
object XtreamParser {

    private fun JSONObject.text(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        if (value.isEmpty() || value == "null") return null
        return value
    }

    private fun JSONObject.number(key: String): Int? = text(key)?.toDoubleOrNull()?.toInt()

    /** Epoch seconds, sent as a number or as a string by different panels. */
    private fun JSONObject.seconds(key: String): Long? =
        text(key)?.toDoubleOrNull()?.toLong()

    private fun JSONObject.ratingValue(key: String): Double? =
        text(key)?.toDoubleOrNull()?.takeIf { it > 0.0 }

    /** Panels send "added" as seconds since the epoch, sometimes as a string. */
    private fun JSONObject.added(key: String): Long? =
        text(key)?.toDoubleOrNull()?.toLong()?.takeIf { it > 0L }

    /** Panels sometimes prepend a byte-order mark, a PHP warning or blank lines before the JSON. */
    private fun payload(body: String, open: Char, close: Char): String? {
        val trimmed = body.trim().trimStart('\uFEFF')
        val start = trimmed.indexOf(open)
        val end = trimmed.lastIndexOf(close)
        if (start < 0 || end <= start) return null
        return trimmed.substring(start, end + 1)
    }

    private fun arrayOf(body: String): JSONArray? {
        val json = payload(body, '[', ']') ?: return null
        return runCatching { JSONArray(json) }.getOrNull()
    }

    private fun objectOf(body: String): JSONObject? {
        val json = payload(body, '{', '}') ?: return null
        return runCatching { JSONObject(json) }.getOrNull()
    }

    /** Returns the account when the server accepts the login, null when it does not. */
    fun parseAccount(body: String): AccountInfo? {
        val root = objectOf(body) ?: return null
        val user = root.optJSONObject("user_info") ?: return null
        if (user.text("auth") != "1") return null
        val expires = user.text("exp_date")?.toLongOrNull()
        return AccountInfo(
            username = user.text("username").orEmpty(),
            status = user.text("status"),
            expiresAt = expires,
            maxConnections = user.text("max_connections"),
            activeConnections = user.text("active_cons")
        )
    }

    fun parseCategories(body: String): List<Category> {
        val array = arrayOf(body) ?: return emptyList()
        val out = ArrayList<Category>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.text("category_id") ?: continue
            out.add(Category(id, item.text("category_name") ?: id))
        }
        return out
    }

    fun parseLiveChannels(body: String): List<LiveChannel> {
        val array = arrayOf(body) ?: return emptyList()
        val out = ArrayList<LiveChannel>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.text("stream_id") ?: continue
            out.add(
                LiveChannel(
                    id = id,
                    name = item.text("name") ?: id,
                    icon = item.text("stream_icon"),
                    categoryId = item.text("category_id"),
                    epgChannelId = item.text("epg_channel_id"),
                    added = item.added("added"),
                    num = item.text("num")?.trim()?.toIntOrNull()
                )
            )
        }
        return out
    }

    fun parseMovies(body: String): List<Movie> {
        val array = arrayOf(body) ?: return emptyList()
        val out = ArrayList<Movie>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.text("stream_id") ?: continue
            out.add(
                Movie(
                    id = id,
                    name = item.text("name") ?: id,
                    poster = item.text("stream_icon"),
                    rating = item.text("rating")?.takeIf { it != "0" && it != "0.0" },
                    ratingValue = item.ratingValue("rating"),
                    year = item.text("year"),
                    added = item.added("added"),
                    containerExtension = item.text("container_extension") ?: "mp4",
                    categoryId = item.text("category_id")
                )
            )
        }
        return out
    }

    /** A field a panel sends as one string on some entries and as a list on others. */
    private fun JSONObject.firstOf(name: String): String? {
        val array = optJSONArray(name)
        if (array != null) {
            for (i in 0 until array.length()) {
                array.optString(i).trim().takeIf { it.isNotEmpty() }?.let { return it }
            }
            return null
        }
        return text(name)
    }

    fun parseSeries(body: String): List<Series> {
        val array = arrayOf(body) ?: return emptyList()
        val out = ArrayList<Series>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.text("series_id") ?: continue
            out.add(
                Series(
                    id = id,
                    name = item.text("name") ?: id,
                    cover = item.text("cover"),
                    backdrop = item.firstOf("backdrop_path"),
                    rating = item.text("rating")?.takeIf { it != "0" && it != "0.0" },
                    ratingValue = item.ratingValue("rating"),
                    year = item.text("releaseDate")?.take(4),
                    added = item.added("last_modified") ?: item.added("added"),
                    genre = item.text("genre"),
                    plot = item.text("plot"),
                    categoryId = item.text("category_id")
                )
            )
        }
        return out
    }

    /**
     * A single movie's own record. Panels disagree with their own catalogue list here, and the
     * container_extension in this answer is the one the file really has.
     */
    /**
     * EPG listings, newest servers first: `epg_listings` with base64 titles, and the same
     * payload flattened into `data` by some panels. Unknown or missing times are dropped.
     */
    fun parseEpg(body: String): List<EpgProgramme> {
        val root = objectOf(body) ?: return emptyList()
        val list = root.optJSONArray("epg_listings")
            ?: root.optJSONObject("data")?.optJSONArray("epg_listings")
            ?: return emptyList()
        val out = ArrayList<EpgProgramme>(list.length())
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val title = decode(item.text("title")) ?: continue
            val start = item.seconds("start_timestamp") ?: item.seconds("start") ?: continue
            val end = item.seconds("stop_timestamp") ?: item.seconds("end") ?: continue
            if (end <= start) continue
            out.add(
                EpgProgramme(
                    title = title,
                    description = decode(item.text("description")),
                    start = start,
                    end = end,
                    nowPlaying = item.text("now_playing") == "1"
                )
            )
        }
        out.sortBy { it.start }
        return out
    }

    /** Panels send the EPG text base64 encoded; a few send it as plain UTF-8. */
    private fun decode(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val packed = raw.trim()
        val decoded = runCatching {
            val bytes = java.util.Base64.getMimeDecoder().decode(packed)
            val text = String(bytes, Charsets.UTF_8)
            // Only trust the decode when it round-trips: a plain title like "Movie Night" also
            // "decodes" to bytes, and would otherwise show as garbage.
            val again = java.util.Base64.getEncoder().encodeToString(bytes)
            if (again == packed.replace(Regex("\\s"), "") && !text.contains('\uFFFD')) text else null
        }.getOrNull()
        val cleaned = (decoded ?: raw).trim()
        return cleaned.ifEmpty { null }
    }

    fun parseVodInfo(body: String): VodInfo? {
        val root = objectOf(body) ?: return null
        val data = root.optJSONObject("movie_data") ?: return null
        val extension = data.text("container_extension")
        val direct = data.text("direct_source")
        if (extension == null && direct == null) return null
        val info = root.optJSONObject("info")
        return VodInfo(
            containerExtension = extension,
            directSource = direct,
            plot = info?.text("plot") ?: info?.text("description"),
            cast = info?.text("cast") ?: info?.text("actors"),
            genre = info?.text("genre"),
            duration = info?.text("duration") ?: info?.text("episode_run_time"),
            releaseDate = info?.text("releasedate") ?: info?.text("releaseDate"),
            rating = info?.text("rating"),
            tmdbId = info?.text("tmdb_id") ?: info?.text("tmdb"),
            youtubeTrailer = info?.text("youtube_trailer"),
            director = info?.text("director"),
            backdrop = info?.firstOf("backdrop_path")
        )
    }

    /** Series details come back with an episodes object keyed by season number. */
    fun parseSeriesDetail(body: String): SeriesDetail? {
        val root = objectOf(body) ?: return null
        val info = root.optJSONObject("info")
        val episodes = ArrayList<Episode>()
        val seasons = root.optJSONObject("episodes")
        if (seasons != null) {
            val keys = seasons.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val list = seasons.optJSONArray(key) ?: continue
                for (i in 0 until list.length()) {
                    val item = list.optJSONObject(i) ?: continue
                    val id = item.text("id") ?: continue
                    val season = item.number("season") ?: key.toIntOrNull() ?: 0
                    val number = item.number("episode_num") ?: (i + 1)
                    val title = item.text("title") ?: "Episode $number"
                    val epInfo = item.optJSONObject("info")
                    episodes.add(
                        Episode(
                            id = id,
                            title = title,
                            season = season,
                            number = number,
                            containerExtension = item.text("container_extension") ?: "mp4",
                            plot = epInfo?.text("plot"),
                            duration = epInfo?.text("duration"),
                            image = epInfo?.text("movie_image")
                                ?: epInfo?.text("cover")
                                ?: item.text("movie_image"),
                            airDate = epInfo?.text("releasedate")
                                ?: epInfo?.text("airdate")
                                ?: item.text("airdate")
                        )
                    )
                }
            }
        }
        episodes.sortWith(compareBy({ it.season }, { it.number }))
        if (info == null && episodes.isEmpty()) return null
        return SeriesDetail(
            plot = info?.text("plot"),
            cover = info?.text("cover"),
            genre = info?.text("genre"),
            year = info?.text("releaseDate")?.take(4),
            rating = info?.text("rating")?.takeIf { it != "0" && it != "0.0" },
            episodes = episodes,
            tmdbId = info?.text("tmdb_id") ?: info?.text("tmdb"),
            cast = info?.text("cast"),
            director = info?.text("director"),
            youtubeTrailer = info?.text("youtube_trailer"),
            backdrop = info?.firstOf("backdrop_path")
        )
    }
}
