package com.kiralcodes.megaplayer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One thing the account watched, with the second it stopped at. */
data class Recent(
    val key: String,
    val type: String,
    val id: String,
    val title: String,
    val subtitle: String?,
    val image: String?,
    val ext: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    /** For an episode, the show it belongs to, so a tap can open the show before it plays. */
    val seriesId: String? = null
) {
    /** 0 when the item never started, 1 when it is finished. */
    val progress: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    val resumable: Boolean
        get() = positionMs > 5_000L && progress < 0.95f
}

/**
 * What belongs to one account: favourites, recently watched and where each title stopped.
 *
 * The file is named after the account id, so two subscriptions on the same phone never read each
 * other's hearts or positions.
 */
class UserDataStore(context: Context, accountId: String) {

    private val prefs = context.applicationContext
        .getSharedPreferences("mega_user_$accountId", Context.MODE_PRIVATE)

    fun favourites(): MutableSet<String> =
        HashSet(prefs.getStringSet(KEY_FAVOURITES, emptySet()) ?: emptySet())

    fun isFavourite(key: String): Boolean = favourites().contains(key)

    /** Returns the new state: true when it is now a favourite. */
    fun toggleFavourite(key: String): Boolean {
        val set = favourites()
        val nowFavourite = if (set.contains(key)) {
            set.remove(key)
            false
        } else {
            set.add(key)
            true
        }
        prefs.edit().putStringSet(KEY_FAVOURITES, set).apply()
        return nowFavourite
    }

    fun recents(): List<Recent> {
        val raw = prefs.getString(KEY_RECENTS, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Recent>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id")
            val type = item.optString("type")
            if (id.isEmpty() || type.isEmpty()) continue
            out.add(
                Recent(
                    key = item.optString("key").ifBlank { "$type:$id" },
                    type = type,
                    id = id,
                    title = item.optString("title"),
                    subtitle = item.optString("subtitle").ifBlank { null },
                    image = item.optString("image").ifBlank { null },
                    ext = item.optString("ext").ifBlank { "mp4" },
                    positionMs = item.optLong("pos", 0L),
                    durationMs = item.optLong("dur", 0L),
                    updatedAt = item.optLong("at", 0L),
                    seriesId = item.optString("series").ifBlank { null }
                )
            )
        }
        out.sortByDescending { it.updatedAt }
        return out
    }

    fun position(key: String): Long = recents().firstOrNull { it.key == key }?.positionMs ?: 0L

    /** Where he stopped and how long the episode is, or null when there is nothing worth offering. */
    fun progress(key: String): Progress? {
        val item = recents().firstOrNull { it.key == key } ?: return null
        if (item.positionMs < MIN_RESUME_MS) return null
        if (item.durationMs > 0L && item.positionMs >= item.durationMs - FINISHED_MARGIN_MS) return null
        return Progress(item.positionMs, item.durationMs)
    }

    /** An episode that ran to the credits is finished, not something to continue. */
    fun isFinished(key: String): Boolean {
        val item = recents().firstOrNull { it.key == key } ?: return false
        return item.durationMs > 0L && item.positionMs >= item.durationMs - FINISHED_MARGIN_MS
    }

    data class Progress(val positionMs: Long, val durationMs: Long) {
        val fraction: Float
            get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    }

    /** Puts this title at the top of the list, replacing what was there for it. */
    fun touch(recent: Recent) {
        val list = recents().filterNot { it.key == recent.key }.toMutableList()
        list.add(0, recent)
        while (list.size > MAX_RECENTS) list.removeAt(list.size - 1)
        val array = JSONArray()
        for (item in list) {
            array.put(
                JSONObject()
                    .put("key", item.key)
                    .put("type", item.type)
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("subtitle", item.subtitle ?: "")
                    .put("image", item.image ?: "")
                    .put("ext", item.ext)
                    .put("pos", item.positionMs)
                    .put("dur", item.durationMs)
                    .put("at", item.updatedAt)
                    .put("series", item.seriesId ?: "")
            )
        }
        prefs.edit().putString(KEY_RECENTS, array.toString()).apply()
    }

    /**
     * Forgets the watch history: what was watched and where each title stopped. The favourites and
     * everything else in this file stay, because clearing history is not clearing the account.
     */
    fun clearHistory() {
        prefs.edit().remove(KEY_RECENTS).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        /** Under half a minute in, there is nothing to continue: it is the beginning. */
        const val MIN_RESUME_MS = 30_000L

        /** Within a minute of the end, the episode is finished rather than resumable. */
        const val FINISHED_MARGIN_MS = 60_000L

        const val KEY_FAVOURITES = "favourites"
        const val KEY_RECENTS = "recents"
        const val MAX_RECENTS = 60
    }
}
