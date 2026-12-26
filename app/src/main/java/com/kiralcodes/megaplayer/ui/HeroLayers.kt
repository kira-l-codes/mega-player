package com.kiralcodes.megaplayer.ui

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView

/**
 * Swaps the hero's two picture layers, and guarantees the state it leaves behind.
 *
 * The layer that is meant to be showing a picture ends VISIBLE with alpha 1, in this same step. It
 * must never depend on an animation finishing: a rebind or the hourly refresh cancels running
 * animators, and a fade cancelled halfway is how a loaded picture ended up on screen at alpha 0.
 * The only thing that animates is the picture being replaced, which is drawn above the new one, so
 * it can fade away and reveal it.
 */
internal fun swapHeroLayers(
    container: ViewGroup,
    front: ImageView,
    back: ImageView,
    animate: Boolean,
    fadeMs: Long
) {
    back.animate().cancel()
    front.animate().cancel()
    back.visibility = View.VISIBLE
    back.alpha = 1f
    val frontAbove = container.indexOfChild(front) > container.indexOfChild(back)
    if (animate && frontAbove && front !== back) {
        front.animate().alpha(0f).setDuration(fadeMs).withEndAction {
            if (front !== back) {
                front.visibility = View.GONE
                front.alpha = 1f
            }
        }.start()
    } else {
        front.alpha = 1f
        if (front !== back) front.visibility = View.GONE
    }
}
