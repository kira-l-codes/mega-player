package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * The soft edge behind the sliders. It draws its own gradient from the edge it sits on inward, so
 * the dark end is always at the screen edge and the inner end is fully transparent, in both
 * directions of writing. A gradient drawable does not mirror itself, which is how the dark end
 * ended up on the inside in Arabic.
 */
internal class EdgeScrim @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shader: Shader? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val from = if (rtl) w.toFloat() else 0f
        val to = if (rtl) 0f else w.toFloat()
        shader = LinearGradient(
            from, 0f, to, 0f,
            EDGE, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        paint.shader = shader
    }

    override fun onDraw(canvas: Canvas) {
        if (shader == null) return
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    private companion object {
        /** 55% black at the edge, nothing at the inner end. */
        const val EDGE = 0x8C000000.toInt()
    }
}
