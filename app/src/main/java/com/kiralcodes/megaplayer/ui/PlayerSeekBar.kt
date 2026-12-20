package com.kiralcodes.megaplayer.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.kiralcodes.megaplayer.R
import java.util.Locale
import kotlin.math.abs

/**
 * The timeline of the player: a thick rounded track, the watched part in amber, the rest in slate,
 * a faint buffered stretch ahead of the knob, and a knob that grows while a finger holds it. While
 * dragging, the time he is scrubbing to is drawn just above the knob, so he lets go knowing where he
 * will land. Everything mirrors in Arabic, the drag direction included.
 */
internal class PlayerSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var durationMs: Long = 0L
        set(value) {
            field = value.coerceAtLeast(0L)
            invalidate()
        }

    var positionMs: Long = 0L
        set(value) {
            field = value.coerceAtLeast(0L)
            if (!dragging) invalidate()
        }

    var bufferedMs: Long = 0L
        set(value) {
            field = value.coerceAtLeast(0L)
            invalidate()
        }

    var onSeekStart: (() -> Unit)? = null
    var onSeekEnd: ((Long) -> Unit)? = null

    var dragging: Boolean = false
        private set

    private var dragMs: Long = 0L

    /** The time the knob is over right now, whether he is dragging or not. */
    val currentMs: Long get() = if (dragging) dragMs else positionMs

    private val density = resources.displayMetrics.density
    private val trackHeight = 6f * density
    private val knobRadius = 7f * density
    private val knobHeldRadius = 9f * density
    private val labelGap = 6f * density
    private val labelPaddingX = 8f * density
    private val labelPaddingY = 4f * density
    private val labelSize = 11f * density

    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val watched = Paint(Paint.ANTI_ALIAS_FLAG)
    private val buffered = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelBack = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        track.color = context.getColor(R.color.track)
        watched.color = context.getColor(R.color.accent)
        buffered.color = context.getColor(R.color.track_buffered)
        knob.color = context.getColor(R.color.text)
        label.color = context.getColor(R.color.text)
        label.textSize = labelSize
        label.isAntiAlias = true
        labelBack.color = context.getColor(R.color.player_slate)
        isClickable = true
        isFocusable = false
    }

    private val rtl: Boolean get() = layoutDirection == LAYOUT_DIRECTION_RTL
    private val startX: Float get() = paddingLeft + knobRadius
    private val endX: Float get() = width - paddingRight - knobRadius

    /**
     * Where the programme starts on the track: the left end in English, the right end in Arabic.
     * The watched and buffered parts are measured from here, never from the left edge, so the fill
     * always sits between the knob and the end playback began at.
     */
    private val originX: Float get() = if (rtl) endX else startX

    private fun xFor(ms: Long): Float {
        val span = (endX - startX).coerceAtLeast(1f)
        val fraction = if (durationMs <= 0L) 0f else (ms.toFloat() / durationMs).coerceIn(0f, 1f)
        return if (rtl) endX - span * fraction else startX + span * fraction
    }

    private fun msFor(x: Float): Long {
        val span = (endX - startX).coerceAtLeast(1f)
        val fraction = ((x - startX) / span).coerceIn(0f, 1f)
        val value = if (rtl) 1f - fraction else fraction
        return (value * durationMs).toLong().coerceIn(0L, durationMs)
    }

    override fun onDraw(canvas: Canvas) {
        // The knob is the tallest thing on this row while it is held, so the track sits high
        // enough for the whole circle to fit inside the view: drawing it at the bottom edge cut
        // the knob flat on a real phone.
        val midY = height - knobHeldRadius - 1f
        val half = trackHeight / 2f

        rect.set(startX, midY - half, endX, midY + half)
        canvas.drawRoundRect(rect, half, half, track)

        if (durationMs > 0L) {
            val bufferedX = xFor(bufferedMs.coerceAtMost(durationMs))
            if (abs(bufferedX - originX) > 0.5f) {
                rect.set(
                    minOf(originX, bufferedX), midY - half,
                    maxOf(originX, bufferedX), midY + half
                )
                canvas.drawRoundRect(rect, half, half, buffered)
            }

            val knobX = xFor(currentMs)
            rect.set(minOf(originX, knobX), midY - half, maxOf(originX, knobX), midY + half)
            canvas.drawRoundRect(rect, half, half, watched)

            canvas.drawCircle(knobX, midY, if (dragging) knobHeldRadius else knobRadius, knob)

            if (dragging) drawTarget(canvas, knobX, midY)
        }
    }

    /** The time he is scrubbing to, in a small slate pill just above the knob. */
    private fun drawTarget(canvas: Canvas, knobX: Float, midY: Float) {
        val text = clock(currentMs)
        val textWidth = label.measureText(text)
        val boxWidth = textWidth + labelPaddingX * 2
        val boxHeight = labelSize + labelPaddingY * 2
        val left = (knobX - boxWidth / 2f).coerceIn(0f, width - boxWidth)
        val top = (midY - knobRadius - labelGap - boxHeight).coerceAtLeast(0f)

        rect.set(left, top, left + boxWidth, top + boxHeight)
        canvas.drawRoundRect(rect, boxHeight / 2f, boxHeight / 2f, labelBack)
        val baseline = top + boxHeight / 2f - (label.descent() + label.ascent()) / 2f
        canvas.drawText(text, left + labelPaddingX, baseline, label)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (durationMs <= 0L) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                dragMs = msFor(event.x)
                parent?.requestDisallowInterceptTouchEvent(true)
                onSeekStart?.invoke()
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> if (dragging) {
                dragMs = msFor(event.x)
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                val target = msFor(event.x)
                dragging = false
                invalidate()
                onSeekEnd?.invoke(target)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** For a preview: draw the knob at this time with the target pill showing, as if held. */
    fun previewDrag(ms: Long) {
        dragging = true
        dragMs = ms.coerceIn(0L, if (durationMs > 0L) durationMs else ms)
        invalidate()
    }

    fun previewRelease() {
        dragging = false
        invalidate()
    }

    private fun clock(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        val hours = total / 3600L
        val minutes = (total % 3600L) / 60L
        val seconds = total % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }
}
