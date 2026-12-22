package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * The hero's own frame, so a sideways drag turns the slide wherever it starts: on the artwork, on
 * the title, on the buttons at the bottom.
 *
 * The hero lives inside the page's vertical scroller, and a scroll container takes a drag for
 * itself as soon as it decides the finger is moving. This frame watches every event before its
 * children see it, and the moment a drag is clearly sideways it tells the parent not to intercept,
 * so the page keeps scrolling vertically while a sideways drag reaches the hero. A slow drag counts
 * as well as a quick flick: the distance is what turns the slide, not the speed.
 */
class HeroSwipeFrame @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : FrameLayout(context, attrs, defStyle) {

    /** One slide on (+1) or back (-1), in the order the dots run. */
    var onSwipe: ((Int) -> Unit)? = null

    /** A finger is down: the hero holds still while it is there. */
    var onTouch: (() -> Unit)? = null

    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val reach = 36 * resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var sideways = false
    private var tracking = false

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                sideways = false
                tracking = true
                onTouch?.invoke()
            }

            MotionEvent.ACTION_MOVE -> if (tracking) {
                val dx = event.x - downX
                val dy = event.y - downY
                if (!sideways && abs(dx) > slop && abs(dx) > abs(dy) * 1.2f) {
                    sideways = true
                    // The page must not take this drag: it belongs to the hero.
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }

            MotionEvent.ACTION_UP -> if (tracking) {
                val dx = event.x - downX
                if (sideways && abs(dx) > reach) {
                    val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
                    // Towards the end of the reading order is forward, in either language.
                    val forward = if (rtl) dx > 0 else dx < 0
                    onSwipe?.invoke(if (forward) 1 else -1)
                }
                parent?.requestDisallowInterceptTouchEvent(false)
            }

            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        // Claim the gesture as the hero's own. Without this the artwork and the scrim are not
        // clickable, so nothing takes the down event and every later move goes nowhere: the drag
        // is simply lost, which is what made the hero impossible to swipe.
        val handled = super.dispatchTouchEvent(event)
        return handled || tracking
    }
}
