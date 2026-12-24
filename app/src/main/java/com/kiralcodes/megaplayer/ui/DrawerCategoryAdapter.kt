package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.databinding.ItemDrawerCategoryBinding
import java.util.Locale

/**
 * The category drawer list. Each row takes its direction from its own label, so an Arabic
 * category reads name on the right and count on the left while a Latin one keeps the mirror
 * image of that, on the same screen. The list is virtualised, so a source with tens of
 * thousands of categories still opens and scrolls.
 */
class DrawerCategoryAdapter(
    private val onClick: (Category) -> Unit
) : RecyclerView.Adapter<DrawerCategoryAdapter.Holder>() {

    private var items: List<Category> = emptyList()
    private var counts: Map<String, Int> = emptyMap()
    private var selectedId: String = ""

    fun submit(newItems: List<Category>, selected: String?, newCounts: Map<String, Int>) {
        items = newItems
        counts = newCounts
        selectedId = selected.orEmpty()
        notifyDataSetChanged()
    }

    fun select(id: String?) {
        val previous = selectedId
        selectedId = id.orEmpty()
        if (previous == selectedId) return
        notifyDataSetChanged()
    }

    fun selectedPosition(): Int = items.indexOfFirst { it.id == selectedId }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemDrawerCategoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val binding = holder.binding
        val selected = item.id == selectedId

        binding.drawerRow.layoutDirection =
            if (Bidi.isRtl(item.name)) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        binding.drawerRow.setBackgroundResource(
            if (selected) R.drawable.bg_drawer_row_selected else android.R.color.transparent
        )
        binding.drawerBar.visibility = if (selected) View.VISIBLE else View.INVISIBLE
        binding.drawerName.text = item.name
        binding.drawerName.applyTitleBidi(item.name)
        binding.drawerName.setTextColor(
            ContextCompat.getColor(
                binding.root.context,
                if (selected) R.color.accent else R.color.text
            )
        )
        val count = counts[item.id]
        binding.drawerCount.text =
            if (count == null) "" else String.format(Locale.US, "%,d", count)
        binding.drawerCount.setTextColor(
            ContextCompat.getColor(
                binding.root.context,
                if (selected) R.color.accent else R.color.text_dim
            )
        )
        binding.root.setOnClickListener { onClick(item) }
    }

    class Holder(val binding: ItemDrawerCategoryBinding) :
        RecyclerView.ViewHolder(binding.root)

    companion object {
        /** Kept for the older callers: the same dominant-script rule the titles use. */
        fun isRtl(text: String): Boolean = Bidi.isRtl(text)

        @Suppress("unused")
        private fun firstStrongIsRtl(text: String): Boolean {
            for (ch in text) {
                when (Character.getDirectionality(ch)) {
                    Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                    Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true

                    Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
                }
            }
            return false
        }
    }
}
