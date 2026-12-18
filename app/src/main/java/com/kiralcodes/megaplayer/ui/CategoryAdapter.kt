package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.databinding.ItemCategoryBinding

class CategoryAdapter(
    private val onClick: (Category) -> Unit
) : RecyclerView.Adapter<CategoryAdapter.Holder>() {

    private var items: List<Category> = emptyList()
    private var selectedId: String = ""

    fun submit(newItems: List<Category>, selected: String?) {
        items = newItems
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
        holder.binding.chip.text = item.name
        holder.binding.chip.isSelected = item.id == selectedId
        holder.binding.chip.setOnClickListener { onClick(item) }
    }

    class Holder(val binding: ItemCategoryBinding) : RecyclerView.ViewHolder(binding.root)
}
