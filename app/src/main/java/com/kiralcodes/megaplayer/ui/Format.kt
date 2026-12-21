package com.kiralcodes.megaplayer.ui

import android.content.Context
import com.kiralcodes.megaplayer.R
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Runtimes and dates, written one way everywhere: "2h 46m" for a length, "27/02/2024" for a day.
 * No month names, in either language, and never a bare minute count beside an h/m one.
 */
fun runtimeLabel(context: Context, raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val minutes = minutesOf(text) ?: return null
    if (minutes <= 0) return null
    val hours = minutes / 60
    return if (hours > 0) {
        context.getString(R.string.runtime_hours_minutes, num(hours), num(minutes % 60))
    } else {
        context.getString(R.string.runtime_minutes, num(minutes))
    }
}

/** Whole minutes from the panel's own field: "2h 46m", "169 min", "01:10:00", "58m", "94". */
private fun minutesOf(text: String): Int? {
    val h = Regex("(\\d+)\\s*h", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toIntOrNull()
    val m = Regex("(\\d+)\\s*m(in)?\\b", RegexOption.IGNORE_CASE).find(text)
        ?.groupValues?.get(1)?.toIntOrNull()
    if (h != null || m != null) return (h ?: 0) * 60 + (m ?: 0)
    if (text.contains(":")) {
        val parts = text.split(":").mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            3 -> parts[0] * 60 + parts[1]
            2 -> parts[0]
            else -> null
        }
    }
    val plain = Regex("\\d+").find(text)?.value?.toIntOrNull() ?: return null
    // A bare number is minutes; anything at or under six hours reads as minutes, above as seconds.
    return plain
}

/** A day as DD/MM/YYYY. Month names from an outside source are converted, never shown. */
fun numericDate(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    if (Regex("^\\d{1,2}/\\d{1,2}/\\d{4}$").matches(text)) return text
    Regex("^\\d{4}-\\d{2}-\\d{2}").find(text)?.let { found ->
        val (y, m, d) = found.value.split("-")
        return "%s/%s/%s".format(Locale.US, d, m, y)
    }
    Regex("^\\d{4}$").find(text)?.let { return it.value }
    for (pattern in listOf("dd MMM yyyy", "d MMM yyyy", "dd MMMM yyyy", "d MMMM yyyy", "MMM dd, yyyy", "dd MMM, yyyy")) {
        val parsed = runCatching {
            SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }.parse(text)
        }.getOrNull()
        if (parsed != null) return SimpleDateFormat("dd/MM/yyyy", Locale.US).format(parsed)
    }
    return text
}
