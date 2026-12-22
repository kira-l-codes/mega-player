package com.kiralcodes.megaplayer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The section as it was last worked out, on the phone: each provider's row with the posters the
 * catalogue held, the count its list carried, and when that row was read.
 *
 * This is what makes the section appear in the first frame of a cold start. Matching the lists
 * against a large catalogue is the expensive part, and doing it again every time the app is opened
 * is what he kept feeling as the section reloading. It is worked out once, kept here, and drawn
 * from the disk until it is an hour old; the new rows replace it in place when they arrive.
 */
class TrendRowStore(context: Context, accountKey: String) {

    private val prefs = context.applicationContext
        .getSharedPreferences("mega_trend_rows_$accountKey", Context.MODE_PRIVATE)

    /** Each provider's row, keyed by the provider's own key. */
    fun read(language: String): Map<String, TrendRowSnapshot> {
        val raw = prefs.getString(key(language), null) ?: return emptyMap()
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val rows = root.optJSONArray("rows") ?: return emptyMap()
        val out = LinkedHashMap<String, TrendRowSnapshot>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val providerKey = row.optString("key").ifBlank { continue }
            val items = row.optJSONArray("items") ?: JSONArray()
            val posters = ArrayList<PosterSnapshot>(items.length())
            for (j in 0 until items.length()) {
                val item = items.optJSONObject(j) ?: continue
                val id = item.optString("id").ifBlank { continue }
                posters.add(
                    PosterSnapshot(
                        id = id,
                        title = item.optString("title"),
                        image = item.optString("image").ifBlank { null },
                        subtitle = item.optString("subtitle").ifBlank { null },
                        isSeries = item.optBoolean("series"),
                        categoryId = item.optString("category"),
                        added = item.optLong("added").takeIf { it > 0L },
                        rating = item.optDouble("rating").takeIf { it.isFinite() },
                        ext = item.optString("ext").ifBlank { "mp4" },
                        year = item.optString("year").ifBlank { null },
                        genre = item.optString("genre").ifBlank { null },
                        plot = item.optString("plot").ifBlank { null },
                        duration = item.optString("duration").ifBlank { null }
                    )
                )
            }
            out[providerKey] = TrendRowSnapshot(
                returned = row.optInt("returned"),
                items = posters
            )
        }
        return out
    }

    fun save(language: String, rows: Map<String, TrendRowSnapshot>) {
        // A cache is never worth a crash: whatever arrives, a row that cannot be written costs the
        // stored copy and nothing else.
        runCatching { write(language, rows) }
    }

    private fun write(language: String, rows: Map<String, TrendRowSnapshot>) {
        val array = JSONArray()
        for ((providerKey, row) in rows) {
            if (row.items.isEmpty()) continue
            val items = JSONArray()
            for (poster in row.items) {
                items.put(
                    JSONObject()
                        .put("id", poster.id)
                        .put("title", poster.title)
                        .put("image", poster.image ?: "")
                        .put("subtitle", poster.subtitle ?: "")
                        .put("series", poster.isSeries)
                        .put("category", poster.categoryId)
                        .put("added", poster.added ?: 0L)
                        // JSON refuses NaN and Infinity, and a rating the panel never gave is a
                        // real case: it is left out rather than written as a number that is not one.
                        .also { json ->
                            poster.rating?.takeIf { it.isFinite() }?.let { json.put("rating", it) }
                        }
                        .put("ext", poster.ext)
                        .put("year", poster.year ?: "")
                        .put("genre", poster.genre ?: "")
                        .put("plot", poster.plot ?: "")
                        .put("duration", poster.duration ?: "")
                )
            }
            array.put(
                JSONObject()
                    .put("key", providerKey)
                    .put("returned", row.returned)
                    .put("items", items)
            )
        }
        prefs.edit()
            .putString(key(language), JSONObject().put("rows", array).toString())
            .putLong(stampKey(language), System.currentTimeMillis())
            .apply()
    }

    /** How long ago the section was worked out, or Long.MAX_VALUE when it never was. */
    fun ageMs(language: String): Long {
        val at = prefs.getLong(stampKey(language), 0L)
        if (at <= 0L) return Long.MAX_VALUE
        return System.currentTimeMillis() - at
    }

    fun clear(language: String) {
        prefs.edit().remove(key(language)).remove(stampKey(language)).apply()
    }

    private fun key(language: String) = "rows_$language"

    private fun stampKey(language: String) = "rows_${language}_at"
}

/** One provider's row as it is kept on disk. */
data class TrendRowSnapshot(val returned: Int, val items: List<PosterSnapshot>)

/** One poster as it is kept on disk: everything the card and the tap need, nothing else. */
data class PosterSnapshot(
    val id: String,
    val title: String,
    val image: String?,
    val subtitle: String?,
    val isSeries: Boolean,
    val categoryId: String,
    val added: Long?,
    val rating: Double?,
    val ext: String,
    val year: String?,
    val genre: String?,
    val plot: String?,
    val duration: String?
)
