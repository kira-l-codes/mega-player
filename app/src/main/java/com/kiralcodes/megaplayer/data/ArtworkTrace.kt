package com.kiralcodes.megaplayer.data

import android.content.Context

/**
 * One line about the last hero artwork attempt: what was asked, what came back.
 *
 * When a hero shows no picture there is no way to tell from the outside whether the title did not
 * match, the site had nothing, or the image itself failed. This records the whole attempt so the
 * answer is readable on the phone instead of guessed at.
 */
object ArtworkTrace {

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("artwork_trace", Context.MODE_PRIVATE)

    /** Replaces the line: it always describes the most recent attempt, not a history. */
    fun write(context: Context, line: String) {
        runCatching { prefs(context).edit().putString("last", line.take(400)).apply() }
    }

    fun read(context: Context): String =
        runCatching { prefs(context).getString("last", "").orEmpty() }.getOrDefault("")

    /** Starts a fresh line: one attempt, not a history of every rebind. */
    fun reset(context: Context) {
        write(context, "")
    }

    /** Replaces any earlier step that starts with this prefix, so one attempt keeps one of each. */
    fun replaceStep(context: Context, prefix: String, step: String) {
        val kept = read(context).split(" -> ").filter { it.isNotBlank() && !it.startsWith(prefix) }
        write(context, (kept + step).joinToString(" -> "))
    }

    /** Adds a step unless the line already ends with it: a re-render is not new information. */
    fun appendOnce(context: Context, step: String) {
        val now = read(context)
        if (now.endsWith(step)) return
        append(context, step)
    }

    /** Adds one step to the line being built, so the reader sees the order of what happened. */
    fun append(context: Context, step: String) {
        val now = read(context)
        write(context, if (now.isBlank()) step else "$now -> $step")
    }
}
