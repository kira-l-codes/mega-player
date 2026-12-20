package com.kiralcodes.megaplayer.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import androidx.appcompat.app.AlertDialog
import com.kiralcodes.megaplayer.R

/** One line of the chooser: the entry's name, and the category it sits in. */
data class TrendChoice(val title: String, val category: String?)

/**
 * The dialog a chart poster opens: every catalogue entry that answers to that title, each with its
 * category, so he picks instead of the app picking for him. One builder, used by the screen and by
 * the capture that proves it, so the two cannot drift.
 */
fun trendChooser(
    activity: Activity,
    count: Int,
    choices: List<TrendChoice>,
    onPick: (Int) -> Unit
): AlertDialog {
    val adapter = object : BaseAdapter() {
        override fun getCount(): Int = choices.size
        override fun getItem(position: Int): Any = choices[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView
                ?: activity.layoutInflater.inflate(R.layout.item_choice_row, parent, false)
            val choice = choices[position]
            view.findViewById<android.widget.TextView>(R.id.choiceTitle).text = choice.title
            val category = view.findViewById<android.widget.TextView>(R.id.choiceCategory)
            if (choice.category.isNullOrBlank()) {
                category.visibility = View.GONE
            } else {
                category.text = choice.category
                category.visibility = View.VISIBLE
            }
            return view
        }
    }
    return AlertDialog.Builder(activity, R.style.MegaDialog)
        .setTitle(activity.getString(R.string.trend_choose, num(count)))
        .setAdapter(adapter) { _, which -> onPick(which) }
        .setNegativeButton(activity.getString(R.string.close), null)
        .show()
}
