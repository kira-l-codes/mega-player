package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * The panel that holds the player's controls. It reports the start and the end of any touch on any
 * control, so the auto-hide timer waits while a finger is down on the seek bar or a button.
 */
internal class ControlsFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var onTouchStart: (() -> Unit)? = null
    var onTouchEnd: (() -> Unit)? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> onTouchStart?.invoke()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onTouchEnd?.invoke()
        }
        return super.dispatchTouchEvent(event)
    }
}
