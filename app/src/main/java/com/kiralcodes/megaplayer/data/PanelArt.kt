package com.kiralcodes.megaplayer.data

import android.content.Context

/**
 * Wide pictures the panel holds but does not list.
 *
 * A film's row in the catalogue has no wide picture, and the panel's own detail call carries one for
 * some films and nothing for the rest. Asking for every film would be tens of thousands of requests,
 * so this only ever asks for the film whose hero is on screen, and remembers the answer either way
 * so a hero that comes back around costs nothing.
 */
object PanelArt {

    private const val KEEP_MS = 7L * 24 * 60 * 60 * 1000

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("panel_art", Context.MODE_PRIVATE)

    /** Null when nothing is known yet, an empty string when the panel had nothing for it. */
    fun known(context: Context, filmId: String): String? {
        val p = prefs(context)
        val at = p.getLong(key(filmId) + ":at", 0L)
        if (at <= 0L || System.currentTimeMillis() - at > KEEP_MS) return null
        return p.getString(key(filmId), "") ?: ""
    }

    fun remember(context: Context, filmId: String, url: String?) {
        prefs(context).edit()
            .putString(key(filmId), url.orEmpty())
            .putLong(key(filmId) + ":at", System.currentTimeMillis())
            .apply()
    }

    private fun key(filmId: String) = "f:" + filmId
}
