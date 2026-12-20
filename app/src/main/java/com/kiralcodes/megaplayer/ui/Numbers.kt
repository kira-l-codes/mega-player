package com.kiralcodes.megaplayer.ui

import java.util.Locale

/**
 * A count the way the app writes it in every language: Western digits. Android's own formatting
 * turns "%d" into Arabic-Indic digits under an Arabic locale, which put "بقي ٢٩ دقيقة" beside a
 * badge reading "3" on the same row. One number system per screen, so the numbers are formatted
 * here and the strings take them as text.
 */
fun num(value: Int): String = String.format(Locale.US, "%d", value)

fun num(value: Long): String = String.format(Locale.US, "%d", value)
