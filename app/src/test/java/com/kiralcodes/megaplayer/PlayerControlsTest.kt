package com.kiralcodes.megaplayer

import android.app.Application
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.ui.PlayerControls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * The overlay's own rules, away from the stream: up on a tap, gone after a few seconds, held open
 * while paused or while a sheet is open, and nothing but the unlock button while locked.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerControlsTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private class Panel(val controls: PlayerControls, val overlay: View, val unlock: View)

    private fun panel(hideDelayMs: Long = PlayerControls.HIDE_DELAY_MS): Panel {
        val overlay = FrameLayout(app)
        val unlock = FrameLayout(app)
        val mpvRow = FrameLayout(app).apply { visibility = View.GONE }
        val controls = PlayerControls(
            overlay = overlay,
            unlock = unlock,
            mpvRow = mpvRow,
            hideDelayMs = hideDelayMs
        )
        return Panel(controls, overlay, unlock)
    }

    private fun advance(ms: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    }

    @Test
    fun `it comes up and goes away on its own`() {
        val panel = panel()
        panel.controls.show()
        assertEquals(View.VISIBLE, panel.overlay.visibility)

        advance(2_000)
        assertEquals("still up before the delay is over", View.VISIBLE, panel.overlay.visibility)

        advance(2_000)
        assertEquals("gone after three and a half seconds", View.GONE, panel.overlay.visibility)
    }

    @Test
    fun `a tap brings it back and a second tap hides it`() {
        val panel = panel()
        panel.controls.show()
        panel.controls.toggle()
        assertEquals("a tap on the picture hides it at once", View.GONE, panel.overlay.visibility)

        panel.controls.toggle()
        assertEquals(View.VISIBLE, panel.overlay.visibility)
    }

    @Test
    fun `paused keeps it up`() {
        val panel = panel()
        panel.controls.show()
        panel.controls.onPlayingChanged(false)
        advance(6_000)
        assertEquals("nothing hides while the stream is paused", View.VISIBLE, panel.overlay.visibility)

        panel.controls.onPlayingChanged(true)
        advance(4_000)
        assertEquals("playing again, it goes away", View.GONE, panel.overlay.visibility)
    }

    @Test
    fun `a sheet keeps it up`() {
        val panel = panel()
        panel.controls.show()
        panel.controls.onSheetOpened()
        advance(6_000)
        assertEquals("the buttons stay while a sheet is open", View.VISIBLE, panel.overlay.visibility)

        panel.controls.onSheetClosed()
        advance(4_000)
        assertEquals(View.GONE, panel.overlay.visibility)
    }

    @Test
    fun `locked hides everything but the unlock button`() {
        val panel = panel()
        panel.controls.show()
        panel.controls.setLocked(true)
        assertEquals(View.GONE, panel.overlay.visibility)
        assertEquals(View.VISIBLE, panel.unlock.visibility)
        assertTrue(panel.controls.locked)

        // A tap on the picture must not bring the panel back while it is locked.
        panel.controls.toggle()
        assertEquals(View.GONE, panel.overlay.visibility)

        panel.controls.setLocked(false)
        assertEquals(View.VISIBLE, panel.overlay.visibility)
        assertEquals(View.GONE, panel.unlock.visibility)
        assertFalse(panel.controls.locked)
    }

    @Test
    fun `picture in picture takes it away and gives it back`() {
        val panel = panel()
        panel.controls.show()
        panel.controls.onPictureInPictureChanged(true)
        assertEquals(View.GONE, panel.overlay.visibility)

        panel.controls.onPictureInPictureChanged(false)
        assertEquals(View.VISIBLE, panel.overlay.visibility)
    }
}
