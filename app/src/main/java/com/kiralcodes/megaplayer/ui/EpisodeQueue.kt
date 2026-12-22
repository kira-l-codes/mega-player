package com.kiralcodes.megaplayer.ui

import org.json.JSONArray
import org.json.JSONObject

/**
 * The episodes that follow the one playing, so finishing one can roll into the next at 00:00
 * without going back to the series screen.
 */
internal object EpisodeQueue {

    fun encode(items: List<PlaybackMedia>): String {
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject()
                    .put("type", item.type)
                    .put("id", item.id)
                    .put("ext", item.ext)
                    .put("title", item.title)
                    .put("subtitle", item.subtitle ?: "")
                    .put("image", item.image ?: "")
                    .put("url", item.url)
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<PlaybackMedia> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<PlaybackMedia>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (url.isEmpty()) continue
            out.add(
                PlaybackMedia(
                    type = item.optString("type").ifBlank { "episode" },
                    id = item.optString("id"),
                    ext = item.optString("ext").ifBlank { "mp4" },
                    title = item.optString("title"),
                    subtitle = item.optString("subtitle").ifBlank { null },
                    image = item.optString("image").ifBlank { null },
                    url = url
                )
            )
        }
        return out
    }
}
