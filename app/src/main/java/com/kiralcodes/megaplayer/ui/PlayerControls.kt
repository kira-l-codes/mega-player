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

    val visible: Boolean get() = overlay.visibility == View.VISIBLE

    private val hide = Runnable { hideNow() }

    /** True when nothing on the screen should keep the panel from going away. */
    val autoHideArmed: Boolean
        get() = playing && !locked && !sheetOpen && !inPictureInPicture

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
            // The only thing a tap can do while locked is bring the unlock button back.
            unlock.visibility = View.VISIBLE
            overlay.visibility = View.GONE
            return
        }
        if (visible) hideNow() else show()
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

    /** Hold the panel open while a finger is on a slider, then let it time out again. */
    fun holdOpen() {
        handler.removeCallbacks(hide)
    }

    fun schedule() {
        handler.removeCallbacks(hide)
        if (!autoHideArmed) return
        handler.postDelayed(hide, hideDelayMs)
    }

    companion object {
        /** Long enough to read the row, short enough to get out of the picture. */
        const val HIDE_DELAY_MS = 3_500L
    }
}
