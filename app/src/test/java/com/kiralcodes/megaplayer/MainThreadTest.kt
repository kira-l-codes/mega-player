package com.kiralcodes.megaplayer

import android.os.Looper
import com.kiralcodes.megaplayer.ui.MainThread
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The player touches views from engine callbacks, and libmpv's events arrive on its own thread.
 * These tests hold the two ends of that: the hop defers a background call to the main thread, and
 * the engine callbacks are wired through it. The second test reads the source on purpose: it is the
 * one that fails if a callback is rewired straight to a view again, which is the crash Kira hit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class MainThreadTest {

    @Test
    fun aCallFromAnotherThreadWaitsForTheMainThread() {
        val ran = AtomicBoolean(false)
        val worker = Thread { MainThread.post { ran.set(true) } }
        worker.start()
        worker.join()

        assertFalse("the view change ran on the calling thread", ran.get())
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("the view change never reached the main thread", ran.get())
    }

    @Test
    fun aCallAlreadyOnTheMainThreadRunsImmediately() {
        var ran = false
        MainThread.post { ran = true }
        assertTrue(ran)
    }

    @Test
    fun everyEngineCallbackGoesThroughTheMainThread() {
        val player = File("src/main/java/com/kiralcodes/megaplayer/ui/PlayerActivity.kt").readText()
        val mpv = File("src/main/java/com/kiralcodes/megaplayer/ui/MpvEngine.kt").readText()

        assertTrue(
            "the built-in engine's error callback is not hopped",
            player.contains("onError = { error -> MainThread.post")
        )
        assertTrue(
            "the built-in engine's end callback is not hopped",
            player.contains("onEnded = { MainThread.post")
        )
        assertTrue(
            "the fallback engine's failure callback is not hopped",
            player.contains("onFailure = { reason -> MainThread.post")
        )
        assertTrue(
            "the playing-state callback is not hopped",
            player.contains("override fun onIsPlayingChanged(isPlaying: Boolean) {\n                    MainThread.post")
        )
        assertTrue(
            "the lineup is applied straight from the coroutine",
            player.contains("MainThread.post {\n                liveLineup = lineup")
        )
        assertTrue(
            "libmpv's end-file event calls the failure callback on its own thread",
            mpv.contains("MainThread.post { onFailure(")
        )
        assertFalse(
            "libmpv's end-file event still calls the callback directly",
            mpv.contains("-> if (!loaded) onFailure(")
        )
    }
}
