package com.kiralcodes.megaplayer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The trending lists as they were last read, on the phone. A list changes once a day at most, so it
 * is read once a day and kept: the section appears from what is stored, and a list that cannot be
 * read today keeps yesterday's answer instead of emptying the row.
 */
class TrendingStore(context: Context, accountId: String) {

    private val prefs = context.applicationContext
        .getSharedPreferences("mega_trending_$accountId", Context.MODE_PRIVATE)

    fun entries(providerKey: String, language: String): List<WatchTitle> {
        val raw = prefs.getString(key(providerKey, language), null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<WatchTitle>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val title = item.optString("title").trim()
            if (title.isEmpty()) continue
            out.add(
                WatchTitle(
                    title = title,
                    originalTitle = item.optString("original").ifBlank { null },
                    year = item.optInt("year").takeIf { it > 0 },
                    tmdbId = item.optLong("tmdb").takeIf { it > 0L },
                    isSeries = item.optBoolean("series"),
                    poster = item.optString("poster").ifBlank { null }
                )
            )
        }
        return out
    }

    fun save(providerKey: String, language: String, titles: List<WatchTitle>) {
        val array = JSONArray()
        for (title in titles) {
            array.put(
                JSONObject()
                    .put("title", title.title)
                    .put("original", title.originalTitle ?: "")
                    .put("year", title.year ?: 0)
                    .put("tmdb", title.tmdbId ?: 0L)
                    .put("series", title.isSeries)
                    .put("poster", title.poster ?: "")
            )
        }
        prefs.edit()
            .putString(key(providerKey, language), array.toString())
            .putLong(stampKey(providerKey, language), System.currentTimeMillis())
            .apply()
    }

    /** True when there is nothing stored or what is stored is a day old. */
    fun isStale(providerKey: String, language: String): Boolean {
        val at = prefs.getLong(stampKey(providerKey, language), 0L)
        if (at <= 0L) return true
        return System.currentTimeMillis() - at > DAY_MS
    }

    fun has(providerKey: String, language: String): Boolean =
        prefs.contains(key(providerKey, language))

    private fun key(providerKey: String, language: String) = "${providerKey}_$language"

    private fun stampKey(providerKey: String, language: String) = key(providerKey, language) + "_at"

    private companion object {
        const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
