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
    fun isRtl(text: CharSequence?): Boolean {
        if (text.isNullOrBlank()) return false
        return arabicLetters(text) > latinLetters(text)
    }
}

/**
 * Sets a title's paragraph direction and alignment together, so every screen draws a mixed title
 * the same way: one direction, wrapping at words, aligned to the start of its own box.
 */
fun TextView.applyTitleBidi(text: CharSequence? = this.text) {
    textDirection =
        if (Bidi.isRtl(text)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
}
