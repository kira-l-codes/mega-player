package com.kiralcodes.megaplayer.ui

import java.util.Locale

/**
 * The provider's rating as it is shown: one decimal, so a bare "7" does not leave him guessing
 * whether it is out of five or ten. A missing or non-numeric rating shows nothing at all.
 */
internal fun stars(rating: String?): String? =
    rating?.trim()?.toDoubleOrNull()?.let { String.format(Locale.US, "★ %.1f", it) }
