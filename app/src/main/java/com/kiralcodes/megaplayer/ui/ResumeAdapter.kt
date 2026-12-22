package com.kiralcodes.megaplayer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R

/**
 * One wide tile: a title to resume with the bar showing how far in it stopped, or a live channel
 * with the bar hidden. The same tile serves Continue watching and the live Recently added row.
 */
data class WideCard(
    val type: String,
    val id: String,
    val ext: String,
    val title: String,
    val subtitle: String?,
    val image: String?,
    val progress: Float,
    val showProgress: Boolean,
    /** For an episode, the show whose page the tap opens. */
    val seriesId: String? = null
) {
    /**
     * Only a live channel starts playing on tap. A film or an episode opens its own page first,
     * so the play badge would promise something the tap does not do.
     */
    val playsOnTap: Boolean
        get() = type == "live"
}

class ResumeAdapter(
    private val onClick: (WideCard) -> Unit,
    private val fullWidth: Boolean = false
) : RecyclerView.Adapter<ResumeAdapter.Holder>() {

    private val items = ArrayList<WideCard>()

    fun setItems(cards: List<WideCard>) {
        items.clear()
        items.addAll(cards)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_resume_card, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        fun bind(card: WideCard) = bindResumeCard(itemView, card, fullWidth, onClick)
    }
}
