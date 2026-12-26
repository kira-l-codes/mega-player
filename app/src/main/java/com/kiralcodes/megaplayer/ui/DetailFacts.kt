package com.kiralcodes.megaplayer.ui

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.kiralcodes.megaplayer.R

/**
 * The facts table on a details page: one line per fact, the label quiet on the left and the value
 * on the right, a hairline between them. It is built here rather than in XML because the rows come
 * from whichever source answered, and the shape has to stay the same whatever it sent.
 */
fun fillFactRows(box: LinearLayout, rows: List<Pair<String, String>>) {
    val context = box.context
    val density = context.resources.displayMetrics.density
    fun dp(value: Int) = (value * density).toInt()
    box.removeAllViews()
    if (rows.isEmpty()) return
    rows.forEachIndexed { index, pair ->
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = context.resources.configuration.layoutDirection
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(13), 0, dp(13))
        }
        val name = TextView(context).apply {
            text = pair.first
            setTextColor(context.getColor(R.color.text_dim))
            textSize = 13f
        }
        val number = TextView(context).apply {
            text = pair.second
            textDirection = View.TEXT_DIRECTION_LTR
            setTextColor(context.getColor(R.color.text))
            textSize = 13f
            typeface = Typeface.DEFAULT
            gravity = Gravity.END
            textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        }
        row.addView(
            name,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            number,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(16) }
        )
        box.addView(row)
        if (index < rows.size - 1) {
            box.addView(
                View(context).apply { setBackgroundColor(context.getColor(R.color.divider)) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
            )
        }
    }
}

/**
 * The plot shows four lines and a More control; the control only exists when there is more to read,
 * so a short plot never carries a dead link.
 */
fun bindExpandablePlot(plot: TextView, toggle: TextView) {
    val more = plot.context.getString(R.string.more)
    val less = plot.context.getString(R.string.less)
    plot.maxLines = PLOT_LINES
    toggle.visibility = View.GONE
    toggle.setOnClickListener(null)
    plot.setOnClickListener(null)
    // maxLines hides the lines past the cut, so the count has to come from the text laid out at
    // the plot's own width, not from the view's own layout.
    plot.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(
            view: View,
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
            oldLeft: Int,
            oldTop: Int,
            oldRight: Int,
            oldBottom: Int
        ) {
            val width = plot.width - plot.paddingLeft - plot.paddingRight
            if (width <= 0) return
            view.removeOnLayoutChangeListener(this)
            val text = plot.text?.toString().orEmpty()
            if (text.isBlank()) return
            val full = android.text.StaticLayout.Builder
                .obtain(text, 0, text.length, plot.paint, width)
                .setLineSpacing(plot.lineSpacingExtra, plot.lineSpacingMultiplier)
                .build()
            if (full.lineCount <= PLOT_LINES) {
                toggle.visibility = View.GONE
                return
            }
            toggle.visibility = View.VISIBLE
            toggle.text = more
            val expand = {
                val open = plot.maxLines != Int.MAX_VALUE
                plot.maxLines = if (open) Int.MAX_VALUE else PLOT_LINES
                toggle.text = if (open) less else more
            }
            toggle.setOnClickListener { expand() }
            plot.setOnClickListener { expand() }
        }
    })
}

private const val PLOT_LINES = 4
