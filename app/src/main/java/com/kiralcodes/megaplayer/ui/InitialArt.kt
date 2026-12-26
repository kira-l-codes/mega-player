package com.kiralcodes.megaplayer.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * What a cell draws when the panel sent no picture at all.
 *
 * A bare grey rectangle looks broken, and it is not ours to fix at the source: the panel simply has
 * nothing for some titles. So the cell draws the title's own initial over a colour taken from the
 * title, which reads as a placeholder rather than as a failure. The same title always gets the same
 * colour, so a row of them looks made, not random.
 */
class InitialArt(private val title: String) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(214, 244, 246, 250)
        textAlign = Paint.Align.CENTER
    }
    private var gradient: LinearGradient? = null

    /** The one letter this title shows: the first one that is actually a letter or a digit. */
    private fun initial(): String {
        val cleaned = title.trim().removePrefix("[").trim()
        val first = cleaned.firstOrNull { it.isLetterOrDigit() } ?: return "?"
        return first.uppercase()
    }

    private fun hue(): Float = ((title.hashCode() % 360) + 360) % 360f

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val top = Color.HSVToColor(floatArrayOf(hue(), 0.42f, 0.30f))
        val bottom = Color.HSVToColor(floatArrayOf((hue() + 26f) % 360f, 0.62f, 0.11f))
        val shader = gradient ?: LinearGradient(
            0f, b.top.toFloat(), 0f, b.bottom.toFloat(), top, bottom, Shader.TileMode.CLAMP
        ).also { gradient = it }
        paint.shader = shader
        canvas.drawRect(b, paint)

        letter.textSize = (b.height() * 0.34f).coerceIn(12f, b.width() * 0.6f)
        val middle = b.exactCenterY() - (letter.descent() + letter.ascent()) / 2f
        canvas.drawText(initial(), b.exactCenterX(), middle, letter)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        letter.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        letter.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
