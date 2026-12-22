package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.ui.EngineHandoff
import com.kiralcodes.megaplayer.ui.PlaybackEngine
import com.kiralcodes.megaplayer.ui.PlaybackMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The switch itself: a stream that fails in the built-in engine must reach the second engine with
 * the same address, the same second, the same audio language and the same subtitle language.
 */
class EngineHandoffTest {

    private class FakeEngine(
        override val name: String,
        var position: Long = 0L,
        var audio: String? = null,
        var subtitles: String? = null
    ) : PlaybackEngine {
        var startedMedia: PlaybackMedia? = null
        var startedAt: Long = -1L
        var startedAudio: String? = null
        var startedSubtitles: String? = null
        var stopped = false

        override fun start(
            media: PlaybackMedia,
            startMs: Long,
            audioLanguage: String?,
            subtitleLanguage: String?
        ) {
            startedMedia = media
            startedAt = startMs
            startedAudio = audioLanguage
            startedSubtitles = subtitleLanguage
        }

        override fun stop() {
            stopped = true
        }

        override fun positionMs(): Long = position

        override fun setPaused(paused: Boolean) = Unit

        override fun isPaused(): Boolean = false

        override fun seekTo(ms: Long) {
            position = ms
        }

        override fun setSpeed(speed: Float) = Unit
        override fun durationMs(): Long = 3_600_000L
        override fun audioLanguage(): String? = audio
        override fun subtitleLanguage(): String? = subtitles
        override fun release() = Unit
    }

    private val film = PlaybackMedia(
        type = "movie",
        id = "101",
        ext = "mkv",
        title = "الجواهرجي",
        subtitle = null,
        image = null,
        url = "http://panel.example/movie/kira/secret/101.mkv"
    )

    @Test
    fun aFailingStreamReachesTheSecondEngineAtTheSameSecond() {
        val exo = FakeEngine("ExoPlayer", position = 1_234_000L, audio = "ara", subtitles = "eng")
        val mpv = FakeEngine("MPV")
        val handoff = EngineHandoff(exo, mpv)
        handoff.current = film

        val request = handoff.request()
        handoff.apply(request)

        assertTrue("the first engine is stopped", exo.stopped)
        assertTrue("the switch is recorded", handoff.switched)
        assertEquals("MPV", handoff.fallbackName())
        assertEquals(film, mpv.startedMedia)
        assertEquals("the same second carries over", 1_234_000L, mpv.startedAt)
        assertEquals("the audio language carries over", "ara", mpv.startedAudio)
        assertEquals("the subtitle language carries over", "eng", mpv.startedSubtitles)
    }

    @Test
    fun aStreamThatNeverStartedCarriesZeroRatherThanGarbage() {
        val exo = FakeEngine("ExoPlayer", position = -1L)
        val mpv = FakeEngine("MPV")
        val handoff = EngineHandoff(exo, mpv)
        handoff.current = film

        handoff.apply(handoff.request())

        assertEquals(0L, mpv.startedAt)
        assertEquals(film.url, mpv.startedMedia?.url)
    }

    @Test
    fun theHandoffHappensOnce() {
        val exo = FakeEngine("ExoPlayer", position = 10_000L)
        val mpv = FakeEngine("MPV")
        val handoff = EngineHandoff(exo, mpv)
        handoff.current = film
        assertFalse(handoff.switched)
        handoff.apply(handoff.request())
        assertTrue(handoff.switched)
    }
}
