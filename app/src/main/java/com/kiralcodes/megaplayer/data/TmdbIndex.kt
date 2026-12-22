package com.kiralcodes.megaplayer.data

import android.content.Context

/**
 * The panel's own TMDB ids, kept as they are learned. A list request rarely carries one; a title's
 * own page does, so the id is stored the first time he opens that title and is there afterwards.
 * With an id, matching a chart entry stops being a guess about a name.
 */
class TmdbIndex(context: Context, accountId: String) {

    private val prefs = context.applicationContext
        .getSharedPreferences("mega_tmdb_$accountId", Context.MODE_PRIVATE)

    fun put(key: String, tmdbId: String?) {
        val id = tmdbId?.trim().orEmpty()
        if (key.isBlank() || id.isEmpty() || id == "0") return
        prefs.edit().putString(key, id).apply()
    }

    fun get(key: String): String? = prefs.getString(key, null)

    /** How many titles of this account are known by id: the number that decides how much of the
     *  matching is exact rather than guessed. */
    fun known(): Int = prefs.all.size
}
