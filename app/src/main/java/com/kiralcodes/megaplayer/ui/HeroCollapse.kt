package com.kiralcodes.megaplayer.ui

import android.view.View

/**
 * How a page's backdrop gives its room to the content as he reads down, shared by the two screens
 * that have one. The same shape on both: the artwork gives up height a little faster than it fades,
 * its own controls leave first, and a small bar takes the top so nothing is lost when it is gone.
 */
object HeroCollapse {

    /** 0 at rest, 1 fully collapsed, from the scroll's own offset. */
    fun fraction(offset: Int, fullHeightPx: Int): Float {
        if (fullHeightPx <= 0) return 0f
        return (offset / (fullHeightPx * 0.55f)).coerceIn(0f, 1f)
    }

    /** The backdrop's height and fade, and the fade of whatever sits on it. */
    fun apply(hero: View, fullHeightPx: Int, collapsed: Float, fadeWith: List<View> = emptyList()) {
        if (fullHeightPx <= 0) return
        val c = collapsed.coerceIn(0f, 1f)
        val remaining = 1f - c
        val height = (fullHeightPx * remaining * remaining).toInt()
        if (hero.layoutParams.height != height) {
            hero.layoutParams.height = height
            hero.requestLayout()
        }
        hero.alpha = (1f - c * 2.4f).coerceIn(0f, 1f)
        for (view in fadeWith) view.alpha = (1f - c * 3f).coerceIn(0f, 1f)
    }

    /** The bar arrives once the backdrop is well on its way, and is solid by the time it is gone. */
    fun barAlpha(collapsed: Float): Float = ((collapsed - 0.42f) / 0.45f).coerceIn(0f, 1f)

    fun barVisible(collapsed: Float): Boolean = collapsed > 0.4f
}
