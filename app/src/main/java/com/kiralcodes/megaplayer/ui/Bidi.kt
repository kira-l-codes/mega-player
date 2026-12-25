package com.kiralcodes.megaplayer.ui

import android.view.View
import android.widget.TextView

/**
 * Mixed Arabic and Latin titles. A title like "Quraan for kids - القرأن الكريم للاطفال" is one
 * paragraph, not two fragments: its direction is decided once, from the script it mostly carries,
 * instead of being inherited from whichever character happens to come first. With one deliberate
 * direction the line wraps at word boundaries and stays inside the box it was given, so a wrapped
 * line can never drift under the controls beside it.
 */
object Bidi {

    private fun isArabicLetter(ch: Char): Boolean =
        ch in '\u0600'..'\u06FF' ||
            ch in '\u0750'..'\u077F' ||
            ch in '\u08A0'..'\u08FF' ||
            ch in '\uFB50'..'\uFDFF' ||
            ch in '\uFE70'..'\uFEFF'

    fun arabicLetters(text: CharSequence): Int = text.count { isArabicLetter(it) }

    fun latinLetters(text: CharSequence): Int = text.count { it in 'a'..'z' || it in 'A'..'Z' }

    /**
     * Right to left when the title carries more Arabic letters than Latin ones, left to right
     * otherwise. A pure Latin title is LTR, a pure Arabic one is RTL, and a mixed one follows the
     * language that dominates it, whatever it starts with.
     */
    /**
     * Each Latin run becomes one isolated unit with non-breaking spaces, so a line break can only
     * fall before or after it, never inside it. Everything else keeps its own characters.
     */
    fun isolateLatin(text: CharSequence): CharSequence {
        val out = StringBuilder(text.length + 8)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch in 'a'..'z' || ch in 'A'..'Z' || ch.isDigit()) {
                var j = i
                while (j < text.length && (text[j] in 'a'..'z' || text[j] in 'A'..'Z' ||
                        text[j].isDigit() || text[j] == ' ' || text[j] == '\'' || text[j] == '-')
                ) {
                    j++
                }
                var end = j
                while (end > i && text[end - 1] == ' ') end--
                out.append('\u2066')
                for (k in i until end) out.append(if (text[k] == ' ') '\u00A0' else text[k])
                out.append('\u2069')
                i = end
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    fun isRtl(text: CharSequence?): Boolean {
        if (text.isNullOrBlank()) return false
        return arabicLetters(text) > latinLetters(text)
    }
}

/**
 * Sets a title's paragraph direction and alignment together, so every screen draws a mixed title
 * the same way: one direction, wrapping at words, aligned to the start of its own box.
 *
 * In a mixed title each Latin run is wrapped in its own isolate and its inner spaces are made
 * non-breaking, so "Quraan for kids" cannot be split around the Arabic beside it. Only mixed titles
 * are touched: a title in one script is left exactly as the panel sent it.
 */
fun TextView.applyTitleBidi(text: CharSequence? = this.text) {
    val mixed = !text.isNullOrBlank() && Bidi.arabicLetters(text) > 0 && Bidi.latinLetters(text) > 0
    textDirection =
        if (Bidi.isRtl(text)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    if (mixed && text != null && text != this.text) {
        this.text = Bidi.isolateLatin(text)
    } else if (mixed && text != null) {
        // Called with no argument, on the text already set: isolate it once, not twice.
        if (!text.contains('\u2066')) this.text = Bidi.isolateLatin(text)
    }
}
