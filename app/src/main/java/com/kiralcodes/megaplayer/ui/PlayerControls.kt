package com.kiralcodes.megaplayer.ui

import android.os.Handler
import android.os.Looper
import android.view.View

/**
 * The player's overlay, as a small state machine: it comes up on a tap, goes away on its own after a
 * few seconds, and stays while the stream is paused or a sheet is open. Locked means nothing on the
 * panel answers a tap except the one button that unlocks it.
 */
internal class PlayerControls(
    private val overlay: View,
    private val unlock: View,
    private val hint: View,
    private val mpvRow: View,
    private val mpvActive: () -> Boolean = { false },
    private val hideDelayMs: Long = HIDE_DELAY_MS,
    private val handler: Handler = Handler(Looper.getMainLooper())
) {

    var playing: Boolean = true
        private set
    var locked: Boolean = false
        private set
    var sheetOpen: Boolean = false
        private set
    var inPictureInPicture: Boolean = false
        private set
    var dragging: Boolean = false
        private set

    val visible: Boolean get() = overlay.visibility == View.VISIBLE

    private val hide = Runnable { hideNow() }
    private val hideHint = Runnable {
        hint.visibility = View.GONE
        unlock.visibility = if (locked) View.VISIBLE else View.GONE
    }

    /** True when nothing on the screen should keep the panel from going away. */
    val autoHideArmed: Boolean
        get() = playing && !locked && !sheetOpen && !inPictureInPicture && !dragging

    fun show() {
        handler.removeCallbacks(hide)
        if (locked) {
            overlay.visibility = View.GONE
            unlock.visibility = View.VISIBLE
            return
        }
        overlay.visibility = View.VISIBLE
        unlock.visibility = View.GONE
        mpvRow.visibility = if (mpvActive()) View.VISIBLE else View.GONE
        schedule()
    }

    fun hideNow() {
        handler.removeCallbacks(hide)
        if (locked) {
            overlay.visibility = View.GONE
            unlock.visibility = View.VISIBLE
            return
        }
        overlay.visibility = View.GONE
        unlock.visibility = View.GONE
        mpvRow.visibility = View.GONE
    }

    /** A tap on the picture: up when it is down, down when it is up. */
    fun toggle() {
        if (locked) {
            showUnlockHint()
            return
        }
        if (visible) hideNow() else show()
    }

    /**
     * While locked a tap puts one pill in the middle of the picture that says how to get out, and
     * the small unlock button stays in the corner. Two obvious ways out, neither of them a gesture
     * anyone has to guess.
     */
    fun showUnlockHint() {
        if (!locked) return
        overlay.visibility = View.GONE
        unlock.visibility = View.VISIBLE
        hint.visibility = View.VISIBLE
        handler.removeCallbacks(hideHint)
        handler.postDelayed(hideHint, HINT_DELAY_MS)
    }

    fun onPlayingChanged(isPlaying: Boolean) {
        playing = isPlaying
        if (isPlaying) schedule() else show()
    }

    fun setLocked(on: Boolean) {
        locked = on
        handler.removeCallbacks(hide)
        if (on) {
            overlay.visibility = View.GONE
            mpvRow.visibility = View.GONE
            unlock.visibility = View.VISIBLE
        } else {
            handler.removeCallbacks(hideHint)
            hint.visibility = View.GONE
            unlock.visibility = View.GONE
            show()
        }
    }

    fun onSheetOpened() {
        sheetOpen = true
        show()
    }

    fun onSheetClosed() {
        sheetOpen = false
        schedule()
    }

    fun onPictureInPictureChanged(inside: Boolean) {
        inPictureInPicture = inside
        if (inside) hideNow() else show()
    }

    /** Hold the panel open while a finger is on a control, then let it time out again. */
    fun holdOpen() {
        handler.removeCallbacks(hide)
    }

    /** A finger on the seek bar: nothing hides until it lifts, and the timer starts again after. */
    fun onDragStart() {
        dragging = true
        holdOpen()
    }

    fun onDragEnd() {
        dragging = false
        schedule()
    }

    fun schedule() {
        handler.removeCallbacks(hide)
        if (!autoHideArmed) return
        handler.postDelayed(hide, hideDelayMs)
    }

    companion object {
        /** Long enough to read the row, short enough to get out of the picture. */
        const val HIDE_DELAY_MS = 4_000L

        /** How long the unlock hint stays in the middle of the picture. */
        const val HINT_DELAY_MS = 2_500L
    }
}
