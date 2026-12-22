package com.kiralcodes.megaplayer.crash

import android.text.SpannableString
import android.text.Spanned
import android.text.style.LeadingMarginSpan
import android.view.View
import android.widget.TextView
import kotlin.math.min

/**
 * How the report is laid out on the crash screen. A frame wraps as one block instead of breaking
 * mid-identifier, because a stack frame is a single thought, and the card is as tall as what it
 * holds up to a share of the screen rather than always filling it, because a short report inside a
 * tall empty box reads as a half-built screen.
 */
object CrashScreen {

    /** The card never takes more than this much of the screen; the rest scrolls. */
    const val MAX_HEIGHT_FRACTION = 0.6f

    /** Every line that is part of a stack frame gets a hanging indent. */
    fun withHangingIndent(text: String, indentPx: Int): CharSequence {
        val spanned = SpannableString(text)
        var index = 0
        for (line in text.split("\n")) {
            val isFrame = line.startsWith("  ")
            val end = min(index + line.length + 1, text.length)
            if (isFrame && indentPx > 0) {
                spanned.setSpan(
                    LeadingMarginSpan.Standard(0, indentPx),
                    index,
                    end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            index = end
        }
        return spanned
    }

    /** Size the card to the report, capped, so a short report does not leave a hole. */
    fun fit(scroll: View, text: TextView, maxHeightPx: Int) {
        val width = if (scroll.width > 0) scroll.width else text.width
        if (width <= 0) return
        val inner = (width - text.paddingStart - text.paddingEnd).coerceAtLeast(1)
        text.measure(
            View.MeasureSpec.makeMeasureSpec(inner, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val wanted = text.measuredHeight + text.paddingTop + text.paddingBottom
        val height = min(wanted, maxHeightPx)
        scroll.layoutParams = scroll.layoutParams.apply { this.height = height }
        scroll.requestLayout()
    }
}
