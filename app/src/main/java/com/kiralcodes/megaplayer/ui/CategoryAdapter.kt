package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.databinding.ItemCategoryBinding
import java.util.Locale

class CategoryAdapter(
    private val onClick: (Category) -> Unit
) : RecyclerView.Adapter<CategoryAdapter.Holder>() {

    private var items: List<Category> = emptyList()
    private var counts: Map<String, Int> = emptyMap()
    private var selectedId: String = ""

    fun submit(newItems: List<Category>, selected: String?, newCounts: Map<String, Int> = emptyMap()) {
        items = newItems
        counts = newCounts
        selectedId = selected.orEmpty()
        notifyDataSetChanged()
    }

    fun select(id: String?) {
        selectedId = id.orEmpty()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemCategoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val count = counts[item.id]
        holder.binding.chip.text = if (count != null) {
            item.name + " (" + String.format(Locale.US, "%,d", count) + ")"
        } else {
            item.name
        }
        holder.binding.chip.isSelected = item.id == selectedId
        holder.binding.chip.setOnClickListener { onClick(item) }
    }

    class Holder(val binding: ItemCategoryBinding) : RecyclerView.ViewHolder(binding.root)
}
