package com.kiralcodes.megaplayer.data

import android.content.Context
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
 * The key is the owner's own, pasted into Settings and read from there at runtime, so a published
 * APK carries no key at all. With no key the whole thing stays off and the hero keeps its band.
 */
class FanartClient(context: Context, private val omdb: OmdbClient = OmdbClient(context)) {

    private val app = context.applicationContext
    private val root = File(app.filesDir, "fanart")
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val store = FanartKeyStore(context)

    /** Both halves are needed: no key of its own, or no OMDb key, means no backdrop. */
    val enabled: Boolean get() = store.key.isNotBlank() && omdb.enabled

    /**
     * The wide backdrop for one title, or null.
     *
     * Answers are kept on the phone, but never across a change of key: the cache lives under a
     * folder named after both keys, so pasting a key makes the next open look again instead of
     * finding yesterday's "this one has none". A hit is kept for a week; a miss for a day only,
     * because a miss is usually a title the panel spells differently, not a fact about the title.
     */
    fun backdrop(type: String, title: String, year: String?): String? {
        testAnswer?.let { return it(type, title, year) }
        val shownYear = year?.takeIf { it.isNotBlank() } ?: "no year"
        if (store.key.isBlank()) {
            ArtworkTrace.write(app, "$title ($shownYear) -> no fanart.tv key")
            return null
        }
        if (!omdb.enabled) {
            ArtworkTrace.write(app, "$title ($shownYear) -> no OMDb key, so no id to look up")
            return null
        }
        val wanted = OmdbClient.clean(title)
        if (wanted.isBlank()) {
            ArtworkTrace.write(app, "$title ($shownYear) -> nothing left to search after cleaning")
            return null
        }
        ArtworkTrace.write(app, "\"$title\" ($shownYear) -> search \"$wanted\"")
        val cacheKey = (if (type == "movie") "m:" else "s:") + wanted.lowercase() + ":" + (year ?: "")
        val file = cacheFile(cacheKey)
        if (file != null && file.isFile) {
            val saved = runCatching { file.readText().trim() }.getOrNull()
            val age = System.currentTimeMillis() - file.lastModified()
            if (saved != null) {
                if (saved.isNotBlank() && age <= KEEP_MS) {
                    ArtworkTrace.append(app, "remembered backdrop")
                    return saved
                }
                if (saved.isBlank() && age <= MISS_KEEP_MS) {
                    ArtworkTrace.append(app, "remembered: nothing found today")
                    return null
                }
            }
        }
        // The cleaned name first, then the panel's own spelling: some titles differ only in that.
        var info = omdb.info(type, wanted, year)
        if (info == null && title.trim() != wanted) info = omdb.info(type, title.trim(), year)
        val imdbId = info?.imdbId?.takeIf { it.startsWith("tt") }
        ArtworkTrace.append(app, if (imdbId != null) "OMDb id $imdbId" else "OMDb: no match")
        val answer = imdbId?.let { body(it, type) }
        val url = bestBackdrop(answer, type)
        ArtworkTrace.append(
            app,
            when {
                imdbId == null -> "no fanart.tv call"
                answer == null -> "fanart.tv: no answer"
                url == null -> "fanart.tv: no backdrop"
                else -> "fanart.tv: backdrop found"
            }
        )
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
        val url = "https://webservice.fanart.tv/v3/$path/$imdbId?api_key=${store.key}"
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
        return File(File(root, cacheFolder(store.key, omdb.key)), name + ".txt")
    }

    /**
     * A check of this key on its own, for the Test button: one call the site answers for everybody,
     * so the answer is about the key and nothing else.
     */
    fun check(): KeyCheck = check(store.key)

    /** The same check for a key that has been typed but not saved yet. */
    fun check(candidate: String): KeyCheck {
        val key = candidate.trim()
        if (key.isBlank()) return KeyCheck.MISSING
        val url = "https://webservice.fanart.tv/v3/movies/tt0133093?api_key=$key"
        val request = runCatching { Request.Builder().url(url).build() }.getOrNull()
            ?: return KeyCheck.NO_ANSWER
        val answer = runCatching {
            client.newCall(request).execute().use { response ->
                classify(response.code, response.body?.string().orEmpty())
            }
        }.getOrNull()
        return answer ?: KeyCheck.NO_ANSWER
    }

    companion object {
        private const val KEEP_MS = 7L * 24 * 60 * 60 * 1000
        private const val MISS_KEEP_MS = 24L * 60 * 60 * 1000

        /**
         * The folder a pair of keys keeps its answers in. Both keys are in it because a backdrop
         * needs both: change either and every remembered answer is about a different question.
         */
        fun cacheFolder(fanartKey: String, omdbKey: String): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest((fanartKey.trim() + "|" + omdbKey.trim()).toByteArray())
            return digest.joinToString("") { "%02x".format(it) }.take(16)
        }

        /** Forgets every remembered answer: a new key means every old answer is stale. */
        fun clearCache(context: Context) {
            runCatching {
                File(context.applicationContext.filesDir, "fanart").deleteRecursively()
            }
        }

        /** What a service's answer means, so the screen can say it in one line. */
        fun classify(status: Int, body: String): KeyCheck = when {
            // A refused key is sometimes dressed as a successful answer, so it is read first.
            body.contains("Invalid API key", ignoreCase = true) -> KeyCheck.REJECTED
            status in 200..299 -> KeyCheck.OK
            status == 401 || status == 403 -> KeyCheck.REJECTED
            status >= 500 -> KeyCheck.NO_ANSWER
            else -> KeyCheck.REJECTED
        }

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
