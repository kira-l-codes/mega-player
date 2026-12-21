package com.kiralcodes.megaplayer.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * The trailer opens a search for the title and its year: in the YouTube app when it is installed,
 * in the browser otherwise. Nothing is scraped and nothing is embedded, so there is no key and no
 * dead end; the button is only shown when there is a title to search for.
 */
fun openTrailer(context: Context, title: String, year: String?, videoId: String? = null) {
    val video = videoId?.trim().orEmpty()
    if (video.isNotBlank()) {
        // The panel's own id: the exact trailer, not a search for it.
        val app = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$video"))
            .setPackage("com.google.android.youtube")
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$video"))
        try {
            context.startActivity(app)
        } catch (missing: ActivityNotFoundException) {
            context.startActivity(web)
        } catch (blocked: SecurityException) {
            context.startActivity(web)
        }
        return
    }
    if (title.isBlank()) return
    val query = Uri.encode(
        listOfNotNull(title.trim(), year?.takeIf { it.length == 4 }, "trailer").joinToString(" ")
    )
    val app = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube://results?search_query=$query"))
        .setPackage("com.google.android.youtube")
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$query"))
    try {
        context.startActivity(app)
    } catch (missing: ActivityNotFoundException) {
        context.startActivity(web)
    } catch (blocked: SecurityException) {
        context.startActivity(web)
    }
}
