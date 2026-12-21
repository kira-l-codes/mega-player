package com.kiralcodes.megaplayer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** What the last read of a chart did, kept on the phone so the row can still say it tomorrow. */
enum class TrendRead { NONE, OK, FAILED }

data class TrendStatus(val read: TrendRead, val at: Long, val reason: String?)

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
        markOk(isSeries)
    }

    fun status(isSeries: Boolean): TrendStatus {
        val read = when (prefs.getString(stateKey(isSeries), null)) {
            "ok" -> TrendRead.OK
            "failed" -> TrendRead.FAILED
            else -> TrendRead.NONE
        }
        return TrendStatus(
            read = read,
            at = prefs.getLong(attemptKey(isSeries), 0L),
            reason = prefs.getString(reasonKey(isSeries), null)
        )
    }

    fun markFailed(isSeries: Boolean, reason: String) {
        prefs.edit()
            .putString(stateKey(isSeries), "failed")
            .putString(reasonKey(isSeries), reason)
            .putLong(attemptKey(isSeries), System.currentTimeMillis())
            .apply()
    }

    fun markOk(isSeries: Boolean) {
        prefs.edit()
            .putString(stateKey(isSeries), "ok")
            .remove(reasonKey(isSeries))
            .putLong(attemptKey(isSeries), System.currentTimeMillis())
            .apply()
    }

    fun isStale(isSeries: Boolean): Boolean {
        val at = prefs.getLong(stampKey(isSeries), 0L)
        if (at <= 0L) return true
        return System.currentTimeMillis() - at > DAY_MS
    }

    private fun key(isSeries: Boolean) = if (isSeries) "series" else "movies"

    private fun stampKey(isSeries: Boolean) = key(isSeries) + "_at"

    private fun stateKey(isSeries: Boolean) = key(isSeries) + "_state"

    private fun reasonKey(isSeries: Boolean) = key(isSeries) + "_reason"

    private fun attemptKey(isSeries: Boolean) = key(isSeries) + "_attempt"

    private companion object {
        const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
