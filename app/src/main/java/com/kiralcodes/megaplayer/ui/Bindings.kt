package com.kiralcodes.megaplayer.ui

import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import coil.load
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.databinding.ItemChannelBinding

/** One place for how a row, a poster and a wide card look, so the grid and the rows agree. */

internal fun bindChannelRow(
    binding: ItemChannelBinding,
    channel: LiveChannel,
    isFavourite: (String) -> Boolean,
    onFavourite: (String) -> Unit,
    onClick: (LiveChannel) -> Unit,
    subtitle: String? = null,
    onLongClick: ((LiveChannel) -> Unit)? = null
) {
    binding.name.text = channel.name
    binding.programme.text = subtitle.orEmpty()
    binding.programme.visibility = if (subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
    if (channel.icon.isNullOrBlank()) {
        binding.logo.setImageResource(R.drawable.ic_channel)
    } else {
        binding.logo.load(channel.icon) {
            crossfade(true)
            placeholder(R.drawable.ic_channel)
            error(R.drawable.ic_channel)
        }
    }
    binding.liveBadge.text = binding.root.context.getString(R.string.live_badge)
    binding.liveBadge.visibility = View.VISIBLE

    val key = "live:" + channel.id
    paintHeart(binding.heart, isFavourite(key), R.color.text_dim)
    binding.heart.setOnClickListener {
        onFavourite(key)
        paintHeart(binding.heart, isFavourite(key), R.color.text_dim)
    }
    binding.root.setOnClickListener { onClick(channel) }
    binding.root.setOnLongClickListener {
        if (onLongClick == null) return@setOnLongClickListener false
        onLongClick(channel)
        true
    }
}

internal fun bindPosterCell(
    view: View,
    poster: PosterItem,
    isFavourite: (String) -> Boolean,
    onFavourite: (String) -> Unit,
    onClick: (PosterItem) -> Unit
) {
    val image: ImageView = view.findViewById(R.id.poster)
    val title: TextView = view.findViewById(R.id.title)
    val subtitle: TextView = view.findViewById(R.id.subtitle)
    val heart: ImageButton? = view.findViewById(R.id.heart)

    title.text = poster.title
    if (poster.subtitle.isNullOrBlank()) {
        subtitle.visibility = View.GONE
    } else {
        subtitle.text = poster.subtitle
        subtitle.visibility = View.VISIBLE
    }
    if (poster.image.isNullOrBlank()) {
        // No picture from the panel: the title's own initial, never a bare grey box.
        image.setImageDrawable(InitialArt(poster.title))
    } else {
        image.load(poster.image) {
            crossfade(true)
        }
    }
    heart?.let {
        paintHeart(it, isFavourite(poster.key), R.color.text)
        it.setOnClickListener { _ ->
            onFavourite(poster.key)
            paintHeart(it, isFavourite(poster.key), R.color.text)
        }
    }
    view.setOnClickListener { onClick(poster) }
}

internal fun bindResumeCard(
    view: View,
    card: WideCard,
    fullWidth: Boolean,
    onClick: (WideCard) -> Unit
) {
    val image: ImageView = view.findViewById(R.id.image)
    val title: TextView = view.findViewById(R.id.title)
    val subtitle: TextView = view.findViewById(R.id.subtitle)
    val bar: ProgressBar = view.findViewById(R.id.progressBar)
    val play: View = view.findViewById(R.id.playIcon)

    play.visibility = if (card.playsOnTap) View.VISIBLE else View.GONE
    title.text = card.title
    if (card.subtitle.isNullOrBlank()) {
        subtitle.visibility = View.GONE
    } else {
        subtitle.text = card.subtitle
        subtitle.visibility = View.VISIBLE
    }
    if (card.image.isNullOrBlank()) {
        image.setImageDrawable(InitialArt(card.title))
    } else {
        image.load(card.image) {
            crossfade(true)
            placeholder(R.drawable.ic_channel)
            error(R.drawable.ic_channel)
        }
    }
    if (card.showProgress) {
        bar.visibility = View.VISIBLE
        bar.progress = (card.progress * 1000).toInt().coerceIn(0, 1000)
    } else {
        bar.visibility = View.GONE
    }
    if (fullWidth) {
        view.layoutParams = (view.layoutParams ?: ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )).also { it.width = ViewGroup.LayoutParams.MATCH_PARENT }
        // One shape for every card in a full width list: a 16:9 box, cropped to fill, so a wide
        // still and a tall poster read as the same card instead of two different ones.
        val box = view.findViewById<View>(R.id.imageBox)
        if (box != null) {
            val width = view.resources.displayMetrics.widthPixels
            box.layoutParams = box.layoutParams.also { it.height = width * 9 / 16 }
        }
    }
    view.setOnClickListener { onClick(card) }
}

private fun paintHeart(heart: ImageButton, on: Boolean, offColor: Int) {
    heart.setImageResource(if (on) R.drawable.ic_heart_filled else R.drawable.ic_heart)
    heart.imageTintList = ColorStateList.valueOf(
        heart.context.getColor(if (on) R.color.accent else offColor)
    )
}
