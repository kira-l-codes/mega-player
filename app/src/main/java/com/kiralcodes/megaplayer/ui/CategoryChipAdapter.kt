package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Category

/**
 * The strip of categories across the top of a browse screen. It carries the drawer's own sections,
 * so a category can be reached from the screen he is on instead of through the menu. The selected
 * one is an amber pill; the rest are outlines. The drawer keeps the search and the full list.
 */
class CategoryChipAdapter(
    private val onClick: (Category) -> Unit
) : RecyclerView.Adapter<CategoryChipAdapter.Holder>() {

    private var items: List<Category> = emptyList()
    private var selectedId: String = ""

    fun submit(newItems: List<Category>, selected: String?) {
        items = newItems
        selectedId = selected.orEmpty()
        notifyDataSetChanged()
    }

    fun selectedPosition(): Int = items.indexOfFirst { it.id == selectedId }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(
            LayoutInflater.from(parent.context)
                .inflate(R.layout.item_category_chip, parent, false) as TextView
        )

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val selected = item.id == selectedId
        holder.text.text = item.name
        holder.text.isSelected = selected
        holder.text.setTextColor(
            ContextCompat.getColor(
                holder.text.context,
                if (selected) R.color.on_accent else R.color.text
            )
        )
        holder.text.setOnClickListener { onClick(item) }
    }

    class Holder(val text: TextView) : RecyclerView.ViewHolder(text)

    companion object {
        fun layoutId(): Int = R.layout.item_category_chip
    }
}
