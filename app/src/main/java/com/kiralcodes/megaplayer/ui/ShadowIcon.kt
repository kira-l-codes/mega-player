package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageButton
import androidx.appcompat.widget.AppCompatImageView

/**
 * An icon that keeps a soft dark edge under itself.
 *
 * The scrims fade all the way out now, so on a bright picture the thin icons sit straight on grass
 * and skin and wash out. A panel is not the answer; a shadow is. The radius is small enough to be
 * invisible on a dark frame and enough to hold a white one.
 */
private fun shadowPaint(density: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = 0
    setShadowLayer(3f * density, 0f, 1f * density, 0xC6000000.toInt())
}

internal class ShadowIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : AppCompatImageView(context, attrs, defStyle) {

    private val paint by lazy { shadowPaint(resources.displayMetrics.density) }

    init {
        // setShadowLayer is only honoured for text on a hardware canvas, so this view draws into
        // its own software layer. It is a 16dp icon; the cost is nothing.
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.saveLayer(null, paint)
        super.onDraw(canvas)
        canvas.restore()
    }
}

internal class ShadowIconButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : AppCompatImageButton(context, attrs, defStyle) {

    private val paint by lazy { shadowPaint(resources.displayMetrics.density) }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.saveLayer(null, paint)
        super.onDraw(canvas)
        canvas.restore()
    }
}
