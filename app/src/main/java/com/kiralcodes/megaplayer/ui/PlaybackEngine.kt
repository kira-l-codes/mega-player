package com.kiralcodes.megaplayer.ui

/**
 * One playback engine behind the same three calls, so the player can hand a stream from the
 * built-in engine to the second one without the screen knowing which is running.
 */
internal interface PlaybackEngine {
    val name: String

    /** Starts the stream at the given position, keeping the audio and subtitle language it had. */
    fun start(media: PlaybackMedia, startMs: Long, audioLanguage: String?, subtitleLanguage: String?)

    fun stop()

    fun positionMs(): Long

    /** The transport the overlay drives: play and pause, a jump to a time, a playback speed. */
    fun setPaused(paused: Boolean)

    fun isPaused(): Boolean

    fun seekTo(ms: Long)

    fun setSpeed(speed: Float)

    fun durationMs(): Long

    fun audioLanguage(): String?

    fun subtitleLanguage(): String?

    fun release()
}

/** Everything the second engine needs to continue exactly where the first one stopped. */
internal data class SwitchRequest(
    val media: PlaybackMedia,
    val startMs: Long,
    val audioLanguage: String?,
    val subtitleLanguage: String?
)

/**
 * The handoff itself: what the first engine was showing when it failed, and the call that starts
 * the second one with the same stream, position and languages.
 */
internal class EngineHandoff(
    private val primary: PlaybackEngine,
    private val fallback: PlaybackEngine
) {
    var switched: Boolean = false
        private set

    fun request(): SwitchRequest {
        val request = SwitchRequest(
            media = current ?: throw IllegalStateException("nothing playing"),
            startMs = primary.positionMs().coerceAtLeast(0L),
            audioLanguage = primary.audioLanguage(),
            subtitleLanguage = primary.subtitleLanguage()
        )
        primary.stop()
        switched = true
        return request
    }

    fun apply(request: SwitchRequest) {
        fallback.start(request.media, request.startMs, request.audioLanguage, request.subtitleLanguage)
    }

    fun fallbackName(): String = fallback.name

    fun primaryName(): String = primary.name

    var current: PlaybackMedia? = null
}
