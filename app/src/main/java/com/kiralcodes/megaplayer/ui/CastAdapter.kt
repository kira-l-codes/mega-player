package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.databinding.ItemCastBinding

/** One person in the cast: an initial, the name, and the part they play. */
data class CastPerson(val name: String, val role: String?)

/**
 * The cast row. It is a plain list rather than a grid so a long name wraps to two lines and every
 * card keeps the same height, which is what makes the row read as one band in either language.
 */
class CastAdapter : RecyclerView.Adapter<CastAdapter.Holder>() {

    private val people = ArrayList<CastPerson>()

    fun submit(list: List<CastPerson>) {
        people.clear()
        people.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemCastBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = people.size

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(people[position])

    class Holder(private val binding: ItemCastBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(person: CastPerson) {
            binding.castInitial.text = person.name.trim().take(1)
            binding.castName.text = person.name
            binding.castRole.text = person.role.orEmpty()
            binding.castRole.visibility =
                if (person.role.isNullOrBlank()) android.view.View.GONE else android.view.View.VISIBLE
        }
    }
}
