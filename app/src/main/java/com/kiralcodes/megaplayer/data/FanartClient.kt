package com.kiralcodes.megaplayer.data

import android.content.Context
import com.kiralcodes.megaplayer.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * fanart.tv, the outside source for a wide backdrop.
 *
 * The panel sends a portrait poster and, for many titles, nothing wide. fanart.tv has wide
 * backgrounds keyed by the IMDb id, which is the one id both it and OMDb understand: OMDb turns the
 * panel's title and year into an id, fanart.tv turns the id into a picture. Nothing here invents a
 * match. No id, no artwork, and the screen keeps its own band.
 *
 * The key is put into the build from a local file that is never committed, so a published APK
 * carries it and the repository does not. With no key the whole thing stays off.
 */
class FanartClient(context: Context, private val omdb: OmdbClient = OmdbClient(context)) {

    private val root = File(context.applicationContext.filesDir, "fanart")
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val key = BuildConfig.FANART_API_KEY

    /** Both halves are needed: no key or no OMDb key means no backdrop. */
    val enabled: Boolean get() = key.isNotBlank() && omdb.enabled

    /**
     * The wide backdrop for one title, or null. Cached on the phone for a week, so a hero that
     * comes back around costs nothing.
     */
    fun backdrop(type: String, title: String, year: String?): String? {
        testAnswer?.let { return it(type, title, year) }
        if (!enabled) return null
        val wanted = OmdbClient.clean(title)
        if (wanted.isBlank()) return null
        val cacheKey = (if (type == "movie") "m:" else "s:") + wanted.lowercase() + ":" + (year ?: "")
        val file = cacheFile(cacheKey)
        if (file != null && file.isFile &&
            System.currentTimeMillis() - file.lastModified() <= KEEP_MS
        ) {
            val saved = runCatching { file.readText().trim() }.getOrNull()
            // An empty file is a remembered "this one has none": do not ask again for a week.
            return saved?.takeIf { it.isNotBlank() }
        }
        val imdbId = omdb.info(type, wanted, year)?.imdbId?.takeIf { it.startsWith("tt") }
        val url = imdbId?.let { bestBackdrop(body(it, type), type) }
        if (file != null) {
            runCatching {
                file.parentFile?.mkdirs()
                file.writeText(url.orEmpty())
                file.setLastModified(System.currentTimeMillis())
            }
        }
        return url
    }

    private fun body(imdbId: String, type: String): JSONObject? {
        val path = if (type == "movie") "movies" else "tv"
        val url = "https://webservice.fanart.tv/v3/$path/$imdbId?api_key=$key"
        val request = runCatching { Request.Builder().url(url).build() }.getOrNull() ?: return null
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                JSONObject(response.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    private fun cacheFile(key: String): File? {
        val name = key.lowercase().replace(Regex("[^a-z0-9:._-]"), "_").take(120)
        return File(root, name + ".txt")
    }

    companion object {
        private const val KEEP_MS = 7L * 24 * 60 * 60 * 1000

        /** Set only by tests so the hero can be drawn without the network; null in the app. */
        @Volatile
        var testAnswer: ((String, String, String?) -> String?)? = null

        /**
         * The best wide picture the site sent: English first, then the one most people liked. A
         * film may only have a poster there, which is still better wide than a black band.
         */
        fun bestBackdrop(body: JSONObject?, type: String): String? {
            if (body == null) return null
            val keys =
                if (type == "movie") listOf("moviebackground", "movieposter", "hdmovieclearart")
                else listOf("showbackground", "tvthumb", "tvposter")
            for (name in keys) {
                val items = body.optJSONArray(name) ?: continue
                var best: String? = null
                var bestScore = -1
                var bestEnglish = false
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val url = item.optString("url").trim()
                    if (url.isEmpty()) continue
                    val english = item.optString("lang").equals("en", ignoreCase = true)
                    val likes = item.optString("likes").toIntOrNull() ?: 0
                    // English wins outright; within the same language, more likes wins.
                    if ((english && !bestEnglish) ||
                        (english == bestEnglish && likes > bestScore)
                    ) {
                        best = url
                        bestScore = likes
                        bestEnglish = english
                    }
                }
                if (best != null) return best
            }
            return null
        }
    }
}
