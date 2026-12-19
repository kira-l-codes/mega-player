package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageButton

/**
 * An icon with a thin dark outline around its own shape.
 *
 * The scrims fade all the way out now, so a thin white icon sits straight on grass and skin and
 * washes out. A panel is not the answer. The outline is drawn by repeating the icon in a dark tint
 * one pixel around itself and then drawing the icon on top, which every canvas honours: a shadow
 * layer is not drawn on a hardware canvas, and a software layer for a 16dp icon is a worse trade.
 */
private const val OUTLINE = 0xC6000000.toInt()

private fun Canvas.drawOutlined(
    icon: android.graphics.drawable.Drawable?,
    tint: ColorStateList?,
    density: Float,
    draw: () -> Unit
) {
    if (icon == null) {
        draw()
        return
    }
    val step = density * 0.8f
    icon.setTint(OUTLINE)
    var dx = -1
    while (dx <= 1) {
        var dy = -1
        while (dy <= 1) {
            if (dx != 0 || dy != 0) {
                save()
                translate(dx * step, dy * step)
                draw()
                restore()
            }
            dy++
        }
        dx++
    }
    if (tint != null) icon.setTintList(tint) else icon.setTintList(null)
    draw()
}

internal class ShadowIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : androidx.appcompat.widget.AppCompatImageView(context, attrs, defStyle) {

    override fun onDraw(canvas: Canvas) {
        canvas.drawOutlined(drawable, imageTintList, resources.displayMetrics.density) { super.onDraw(canvas) }
    }
}

internal class ShadowIconButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : AppCompatImageButton(context, attrs, defStyle) {

    override fun onDraw(canvas: Canvas) {
        canvas.drawOutlined(drawable, imageTintList, resources.displayMetrics.density) { super.onDraw(canvas) }
    }
}
