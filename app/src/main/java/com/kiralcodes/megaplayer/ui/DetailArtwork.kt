package com.kiralcodes.megaplayer.ui

import android.content.Context
import com.kiralcodes.megaplayer.data.FanartClient

/**
 * The picture at the top of a details page, in the same order as the home hero: the outside
 * source's wide picture first, then the wide picture the panel sent, then its poster. Kira said the
 * outside pictures look much nicer, so they lead here too, and nothing that draws today stops
 * drawing when the lookup finds nothing.
 */
object DetailArt {
    fun order(fanart: String?, panelWide: String?, poster: String?): String? =
        fanart?.takeIf { it.isNotBlank() }
            ?: panelWide?.takeIf { it.isNotBlank() }
            ?: poster?.takeIf { it.isNotBlank() }
}

/** One lookup per page, off the main thread, with the answer kept on disk by [FanartClient]. */
class DetailArtwork(context: Context) {
    private val fanart = FanartClient(context)

    val enabled: Boolean get() = fanart.enabled

    fun lookup(type: String, title: String, year: String?): String? {
        if (title.isBlank()) return null
        return runCatching { fanart.backdrop(type, title, year) }.getOrNull()
    }
}
