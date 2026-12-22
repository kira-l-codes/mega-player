package com.kiralcodes.megaplayer.ui

import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.TrendProvider

/**
 * The section's rows, in the order they are drawn. Each row is one provider's list in one country:
 * Lebanon for every row, because that is where he watches, except the one list that only exists in
 * the United States, whose label says so.
 */
val TREND_PROVIDERS: List<TrendProvider> = listOf(
    TrendProvider(
        key = "week",
        labelRes = R.string.trending_row_week,
        packages = listOf("nfx", "prv", "dnp", "sha", "osn", "atp", "mxx"),
        country = "LB"
    ),
    TrendProvider("nfx", R.string.trending_row_netflix, listOf("nfx"), "LB"),
    TrendProvider("prv", R.string.trending_row_prime, listOf("prv"), "LB"),
    TrendProvider("dnp", R.string.trending_row_disney, listOf("dnp"), "LB"),
    TrendProvider("sha", R.string.trending_row_shahid, listOf("sha"), "LB"),
    TrendProvider("osn", R.string.trending_row_osn, listOf("osn"), "LB"),
    TrendProvider("mxx", R.string.trending_row_hbomax, listOf("mxx"), "US", marked = true),
    TrendProvider("atp", R.string.trending_row_appletv, listOf("atp"), "LB")
)

/**
 * How long the section is trusted without asking again. The lists move over a day, not over a
 * minute, and a phone that opens the app should not pay for eight requests to learn what it already
 * knows: past this, the rows are worked out again behind what is on screen.
 */
const val TREND_FRESH_MS = 60L * 60L * 1000L
