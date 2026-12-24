package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.PlayerSettings
import dev.jdtech.mpv.MPVLib

/**
 * The second engine: libmpv. It plays what the built-in engine refuses (odd containers, AC3 and
 * DTS tracks with no hardware decoder, mpeg-ts channels with a broken first keyframe) because it
 * carries its own demuxers and decoders.
 */
internal class MpvEngine(
    private val context: Context,
    private val surfaceView: SurfaceView,
    private val settings: PlayerSettings,
    private val onFailure: (String) -> Unit
) : PlaybackEngine, SurfaceHolder.Callback {

    override val name = "MPV"

    private var created = false
    private var attached = false
    private var loaded = false

    private val observer = object : MPVLib.EventObserver {
        override fun eventProperty(property: String) = Unit
        override fun eventProperty(property: String, value: Long) = Unit
        override fun eventProperty(property: String, value: Double) = Unit
        override fun eventProperty(property: String, value: Boolean) = Unit
        override fun eventProperty(property: String, value: String) = Unit

        override fun event(eventId: Int) {
            when (eventId) {
                MPVLib.MPV_EVENT_FILE_LOADED -> loaded = true
                // libmpv runs this observer on its own handler thread: the callback touches views,
                // so it goes to the main thread first.
                MPVLib.MPV_EVENT_END_FILE -> if (!loaded) {
                    MainThread.post { onFailure(context.getString(R.string.player_mpv_failed)) }
                }
            }
        }
    }

    fun prepare() {
        if (created) return
        MPVLib.create(context)
        MPVLib.setOptionString("vo", "gpu")
        MPVLib.setOptionString("ao", "audiotrack")
        MPVLib.setOptionString("hwdec", if (settings.hardwareDecoding) "auto-safe" else "no")
        MPVLib.setOptionString("sub-ass", if (settings.ssaSubtitles) "yes" else "no")
        MPVLib.setOptionString(
            "audio-spdif",
            if (settings.audioPassthrough) "ac3,eac3,dts,dts-hd,truehd" else ""
        )
        MPVLib.init()
        MPVLib.addObserver(observer)
        created = true
        surfaceView.holder.addCallback(this)
        if (surfaceView.holder.surface != null && surfaceView.holder.surface.isValid) attach()
    }

    private fun attach() {
        if (attached) return
        runCatching { MPVLib.attachSurface(surfaceView.holder.surface) }
        attached = true
    }

    override fun start(
        media: PlaybackMedia,
        startMs: Long,
        audioLanguage: String?,
        subtitleLanguage: String?
    ) {
        prepare()
        loaded = false
        if (!audioLanguage.isNullOrBlank()) {
            runCatching { MPVLib.setPropertyString("alang", audioLanguage) }
        }
        if (!subtitleLanguage.isNullOrBlank()) {
            runCatching { MPVLib.setPropertyString("slang", subtitleLanguage) }
        }
        // mpv wants a path, not a URI: a download lives on this phone.
        val source = if (media.url.startsWith("file://")) media.url.removePrefix("file://") else media.url
        MPVLib.command(arrayOf("loadfile", source, "replace"))
        if (startMs > 5_000L) {
            MPVLib.command(arrayOf("seek", (startMs / 1000.0).toString(), "absolute"))
        }
    }

    /** The same seek step the settings offer, applied inside MPV. */
    fun seekBy(millis: Long) {
        if (!created) return
        runCatching { MPVLib.command(arrayOf("seek", (millis / 1000.0).toString(), "relative")) }
    }

    override fun isPaused(): Boolean =
        runCatching { MPVLib.getPropertyBoolean("pause") }.getOrNull() ?: false

    override fun setPaused(paused: Boolean) {
        if (!created) return
        runCatching { MPVLib.setPropertyBoolean("pause", paused) }
    }

    override fun seekTo(ms: Long) {
        if (!created) return
        runCatching { MPVLib.command(arrayOf("seek", (ms / 1000.0).toString(), "absolute")) }
    }

    override fun setSpeed(speed: Float) {
        if (!created) return
        runCatching { MPVLib.setPropertyDouble("speed", speed.toDouble()) }
    }

    override fun stop() {
        if (!created) return
        runCatching { MPVLib.command(arrayOf("stop")) }
    }

    override fun positionMs(): Long {
        val seconds = runCatching { MPVLib.getPropertyDouble("time-pos") }.getOrNull() ?: return 0L
        return (seconds * 1000).toLong()
    }

    override fun durationMs(): Long {
        val seconds = runCatching { MPVLib.getPropertyDouble("duration") }.getOrNull() ?: return 0L
        return (seconds * 1000).toLong()
    }

    override fun audioLanguage(): String? =
        runCatching { MPVLib.getPropertyString("aid") }.getOrNull()

    override fun subtitleLanguage(): String? =
        runCatching { MPVLib.getPropertyString("sid") }.getOrNull()

    override fun release() {
        if (!created) return
        runCatching { MPVLib.removeObserver(observer) }
        if (attached) {
            runCatching { MPVLib.detachSurface() }
            attached = false
        }
        runCatching { MPVLib.destroy() }
        created = false
    }

    override fun surfaceCreated(holder: SurfaceHolder) = attach()

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = attach()

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (attached) {
            runCatching { MPVLib.detachSurface() }
            attached = false
        }
    }
}
