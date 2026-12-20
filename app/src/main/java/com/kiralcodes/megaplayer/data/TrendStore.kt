package com.kiralcodes.megaplayer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The charts as they were last read, on the phone. A chart changes once a day at most, so it is
 * fetched once a day and kept; the row never waits on the network to appear.
 */
class TrendStore(context: Context, accountId: String) {

    private val prefs = context.applicationContext
        .getSharedPreferences("mega_trends_$accountId", Context.MODE_PRIVATE)

    fun entries(isSeries: Boolean): List<TrendEntry> {
        val raw = prefs.getString(key(isSeries), null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<TrendEntry>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val title = item.optString("title")
            if (title.isEmpty()) continue
            out.add(
                TrendEntry(
                    title = title,
                    year = item.optInt("year").takeIf { it > 0 },
                    poster = item.optString("poster").ifBlank { null },
                    isSeries = isSeries
                )
            )
        }
        return out
    }

    fun save(isSeries: Boolean, entries: List<TrendEntry>) {
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject()
                    .put("title", entry.title)
                    .put("year", entry.year ?: 0)
                    .put("poster", entry.poster ?: "")
            )
        }
        prefs.edit()
            .putString(key(isSeries), array.toString())
            .putLong(stampKey(isSeries), System.currentTimeMillis())
            .apply()
    }

    fun isStale(isSeries: Boolean): Boolean {
        val at = prefs.getLong(stampKey(isSeries), 0L)
        if (at <= 0L) return true
        return System.currentTimeMillis() - at > DAY_MS
    }

    private fun key(isSeries: Boolean) = if (isSeries) "series" else "movies"

    private fun stampKey(isSeries: Boolean) = key(isSeries) + "_at"

    private companion object {
        const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
