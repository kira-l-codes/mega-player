package com.kiralcodes.megaplayer.ui

import android.content.Context
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.TrendReader

/**
 * A chart read's reason code as words in the app's own language, or null when there is nothing to
 * name. The row on the home screen and the line in Settings say the same thing.
 */
fun chartReason(context: Context, reason: String?): String? = when {
    reason.isNullOrBlank() -> null
    reason == TrendReader.OFFLINE -> context.getString(R.string.reason_offline)
    reason == TrendReader.TIMEOUT -> context.getString(R.string.reason_timeout)
    reason == TrendReader.SECURE -> context.getString(R.string.reason_secure)
    reason == TrendReader.EMPTY -> context.getString(R.string.reason_empty)
    reason.startsWith("http ") ->
        context.getString(R.string.reason_http, reason.removePrefix("http ").trim())

    else -> context.getString(R.string.reason_data)
}
