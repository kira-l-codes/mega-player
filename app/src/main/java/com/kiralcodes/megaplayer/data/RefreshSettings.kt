package com.kiralcodes.megaplayer.data

import android.content.Context

/**
 * How often the catalogue is re-read, and when it was last read. One setting for the whole app, not
 * per account: it is about the phone's data and the panel's load, not about who is signed in.
 */
class RefreshSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("mega_refresh", Context.MODE_PRIVATE)

    /** The interval he picked, or hourly, which is what the app did before there was a choice. */
    var interval: String
        get() = prefs.getString(KEY_INTERVAL, HOURLY) ?: HOURLY
        set(value) {
            prefs.edit().putString(KEY_INTERVAL, value).apply()
        }

    fun intervalMs(): Long = when (interval) {
        DAILY -> DAY_MS
        THREE_DAYS -> 3 * DAY_MS
        else -> HOUR_MS
    }

    /** When a catalogue was last read from the panel, or 0 when it never has been. */
    var lastRefreshAt: Long
        get() = prefs.getLong(KEY_LAST, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST, value).apply()
        }

    companion object {
        const val HOURLY = "hourly"
        const val DAILY = "daily"
        const val THREE_DAYS = "three_days"

        const val HOUR_MS = 60L * 60L * 1000L
        const val DAY_MS = 24L * HOUR_MS

        private const val KEY_INTERVAL = "interval"
        private const val KEY_LAST = "last_refresh"
    }
}
