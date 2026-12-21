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

    /**
     * How many steps the backdrop's own height moves in. Its drawing moves continuously; only the
     * room it occupies moves in steps, because that is a layout change, and a layout change on every
     * scroll frame is what stutters on a small phone. Six steps over the whole collapse are
     * invisible behind the fade and cost six relayouts instead of one per frame.
     */
    private const val HEIGHT_STEPS = 6f

    /** The backdrop's room and its drawing, and the fade of whatever sits on it. */
    fun apply(hero: View, fullHeightPx: Int, collapsed: Float, fadeWith: List<View> = emptyList()) {
        if (fullHeightPx <= 0) return
        val c = collapsed.coerceIn(0f, 1f)

        // The room it takes: in steps, so the rows rise without a relayout per frame.
        val step = (c * HEIGHT_STEPS).toInt() / HEIGHT_STEPS
        val height = (fullHeightPx * (1f - step)).toInt()
        if (hero.layoutParams.height != height) {
            hero.layoutParams.height = height
            hero.requestLayout()
        }

        // Everything else is drawing only: these are render properties, so no measure, no layout
        // and no child is touched however far he scrolls.
        val scale = 1f - 0.08f * c
        hero.scaleX = scale
        hero.scaleY = scale
        hero.translationY = -fullHeightPx * 0.04f * c
        hero.alpha = (1f - c * 2.4f).coerceIn(0f, 1f)
        for (view in fadeWith) view.alpha = (1f - c * 3f).coerceIn(0f, 1f)
    }

    /** The bar arrives once the backdrop is well on its way, and is solid by the time it is gone. */
    fun barAlpha(collapsed: Float): Float = ((collapsed - 0.42f) / 0.45f).coerceIn(0f, 1f)

    fun barVisible(collapsed: Float): Boolean = collapsed > 0.4f
}
