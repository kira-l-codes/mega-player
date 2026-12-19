package com.kiralcodes.megaplayer.ui

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.PlayerSettings
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.VodInfo
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityPlayerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the player was asked to open. The resume position is read from the account store. */
data class PlaybackMedia(
    val type: String,
    val id: String,
    val ext: String,
    val title: String,
    val subtitle: String?,
    val image: String?,
    val url: String
)

/** Why a stream did not play, so the screen can say something true instead of one generic line. */
internal enum class PlaybackFailure { NO_LINK, FORMAT, OTHER }

internal fun classifyPlaybackError(error: PlaybackException): PlaybackFailure = when (error.errorCode) {
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
    PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> PlaybackFailure.NO_LINK

    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> PlaybackFailure.FORMAT

    else -> PlaybackFailure.OTHER
}

/**
 * The catalogue's container extension is what the provider listed, and on Arabic film catalogues
 * that is often mkv. If a movie still refuses to open, this asks the panel for that title's own
 * record and hands back the address it really has, so an entry saved with the wrong extension
 * corrects itself instead of staying broken.
 */
internal class MovieSource(
    private val api: XtreamApi,
    private val movieUrl: (String, String) -> String
) {
    fun corrected(media: PlaybackMedia, info: VodInfo?): PlaybackMedia? {
        if (info == null) return null
        val direct = info.directSource
        if (!direct.isNullOrBlank()) return media.copy(url = direct)
        val ext = info.containerExtension?.trim()?.lowercase().orEmpty()
        if (ext.isEmpty() || ext == media.ext.lowercase()) return null
        return media.copy(ext = ext, url = movieUrl(media.id, ext))
    }

    suspend fun resolve(media: PlaybackMedia): PlaybackMedia? = withContext(Dispatchers.IO) {
        val info = runCatching { api.vodInfo(media.id) }.getOrNull()
        corrected(media, info)
    }
}

/**
 * Plays a channel, a movie or an episode with the built-in engine first, and hands the same stream
 * to libmpv when that engine cannot open it. The position, the audio language and the subtitle
 * language travel with the handoff, so the switch is invisible apart from one quiet line.
 */
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private lateinit var settings: PlayerSettings
    private var exo: ExoEngine? = null
    private var mpv: MpvEngine? = null
    private var active: PlaybackEngine? = null
    private var userData: UserDataStore? = null
    private var media: PlaybackMedia? = null
    private var source: MovieSource? = null
    private var correctedOnce = false
    private var switched = false
    private var pendingStartMs = 0L
    private val queue = ArrayDeque<PlaybackMedia>()

    private val saver = Handler(Looper.getMainLooper())
    private val saveRunnable = object : Runnable {
        override fun run() {
            savePosition()
            saver.postDelayed(this, SAVE_EVERY_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settings = PlayerSettings(this)
        val opened = readMedia()
        media = opened
        queue.addAll(EpisodeQueue.decode(intent.getStringExtra(EXTRA_QUEUE)))
        showTitle(opened)

        binding.backButton.setOnClickListener { finish() }
        binding.audioButton.setOnClickListener { showTracks(showAudio = true) }
        binding.subtitlesButton.setOnClickListener { showTracks(showAudio = false) }
        binding.aspectButton.setOnClickListener { cycleAspect() }
        binding.infoButton.setOnClickListener { showInfo() }
        binding.mpvSurface.setOnClickListener { toggleMpvControls() }
        binding.mpvBack.setOnClickListener { mpv?.seekBy(-settings.seekSeconds * 1000L) }
        binding.mpvForward.setOnClickListener { mpv?.seekBy(settings.seekSeconds * 1000L) }
        binding.mpvPlayPause.setOnClickListener {
            val engine = mpv ?: return@setOnClickListener
            engine.setPaused(!engine.isPaused())
        }

        binding.retryButton.setOnClickListener {
            binding.errorPanel.visibility = View.GONE
            play(opened)
        }

        val account = AccountStore(this).active()
        userData = account?.let { UserDataStore(this, it.id) }
        if (account != null) {
            val api = XtreamApi(account.server, account.username, account.password)
            source = MovieSource(api) { id, ext -> api.movieUrl(id, ext) }
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val start = if (opened.type == "live") 0L else userData?.position(keyOf(opened)) ?: 0L
        if (start > 5_000L) pendingStartMs = start
        play(opened)

        saver.postDelayed(saveRunnable, SAVE_EVERY_MS)
        savePosition()
    }

    private fun toggleMpvControls() {
        if (binding.mpvSurface.visibility != View.VISIBLE) return
        binding.mpvControls.visibility =
            if (binding.mpvControls.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    private fun showTitle(item: PlaybackMedia) {
        binding.titleText.text = listOfNotNull(item.title, item.subtitle).joinToString(" · ")
    }

    /** The engine the account asked for, or the built-in one first when it is on automatic. */
    private fun play(item: PlaybackMedia) {
        when (settings.engine) {
            PlayerSettings.ENGINE_MPV -> startMpv(item, pendingStartMs)
            else -> startExo(item, pendingStartMs)
        }
    }

    private fun startExo(item: PlaybackMedia, startMs: Long) {
        binding.playerView.visibility = View.VISIBLE
        binding.mpvSurface.visibility = View.GONE
        mpv?.stop()
        val engine = exo ?: ExoEngine(
            onError = { error -> onExoError(error) },
            onEnded = { onEnded() }
        ).also { exo = it }
        active = engine
        binding.engineChip.text = "ExoPlayer"
        binding.engineChip.visibility = View.VISIBLE
        engine.start(item, startMs, null, null)
        pendingStartMs = 0L
    }

    private fun startMpv(
        item: PlaybackMedia,
        startMs: Long,
        audio: String? = null,
        subs: String? = null
    ) {
        binding.playerView.visibility = View.GONE
        binding.mpvSurface.visibility = View.VISIBLE
        binding.mpvControls.visibility = View.VISIBLE
        exo?.stop()
        val engine = mpv ?: MpvEngine(
            context = this,
            surfaceView = binding.mpvSurface,
            settings = settings,
            onFailure = { reason -> onMpvFailure(reason) }
        ).also { mpv = it }
        active = engine
        binding.engineChip.text = "MPV"
        binding.engineChip.visibility = View.VISIBLE
        engine.start(item, startMs, audio, subs)
        pendingStartMs = 0L
    }

    /**
     * The built-in engine refused the stream: try the panel's own record for a movie first (the
     * extension may be stale), then hand the stream to MPV with the position and languages it had.
     */
    private fun onExoError(error: PlaybackException) {
        val opened = media ?: return
        val position = exo?.positionMs() ?: 0L
        val resolver = source
        if (opened.type == "movie" && !correctedOnce && resolver != null) {
            correctedOnce = true
            lifecycleScope.launch {
                val fixed = resolver.resolve(opened)
                if (fixed != null && fixed.url != opened.url) {
                    media = fixed
                    rememberExtension(fixed)
                    startExo(fixed, position)
                } else {
                    handOver(opened, error)
                }
            }
            return
        }
        handOver(opened, error)
    }

    /**
     * Hand the stream to the second engine. The request takes the position, the audio language and
     * the subtitle language from the engine that failed, so playback continues where it stopped.
     */
    private fun handOver(item: PlaybackMedia, error: PlaybackException) {
        val primary = exo
        if (switched || settings.engine == PlayerSettings.ENGINE_EXO || primary == null) {
            showFailure(classifyPlaybackError(error), item, null)
            return
        }
        val fallback = mpv ?: MpvEngine(
            context = this,
            surfaceView = binding.mpvSurface,
            settings = settings,
            onFailure = { reason -> onMpvFailure(reason) }
        ).also { mpv = it }
        val handoff = EngineHandoff(primary, fallback)
        handoff.current = item
        val request = handoff.request()
        switched = true
        binding.playerView.visibility = View.GONE
        binding.mpvSurface.visibility = View.VISIBLE
        active = fallback
        handoff.apply(request)
        pendingStartMs = 0L
        showEngineNote(getString(R.string.switched_engine))
    }

    private fun onMpvFailure(reason: String) {
        val opened = media ?: return
        showFailure(PlaybackFailure.OTHER, opened, reason)
    }

    /** One quiet line, then it goes away on its own. */
    private fun showEngineNote(text: String) {
        binding.engineNote.text = text
        binding.engineNote.visibility = View.VISIBLE
        binding.engineNote.alpha = 1f
        binding.engineNote.postDelayed({
            binding.engineNote.animate().alpha(0f).setDuration(400).withEndAction {
                binding.engineNote.visibility = View.GONE
            }.start()
        }, 4_000L)
    }

    private fun onEnded() {
        if (!settings.autoPlayNext) return
        val next = queue.removeFirstOrNull() ?: return
        savePosition()
        correctedOnce = false
        switched = false
        pendingStartMs = 0L
        media = next
        showTitle(next)
        binding.errorPanel.visibility = View.GONE
        play(next)
    }

    private fun showFailure(reason: PlaybackFailure, item: PlaybackMedia, extra: String?) {
        binding.errorText.text = extra ?: getString(
            when (reason) {
                PlaybackFailure.NO_LINK -> R.string.player_error_no_link
                PlaybackFailure.FORMAT -> R.string.player_error_format
                PlaybackFailure.OTHER -> R.string.player_error_generic
            }
        )
        binding.errorDetail.text = item.url
        binding.errorDetail.visibility = View.VISIBLE
        binding.errorPanel.visibility = View.VISIBLE
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!settings.pictureInPicture) return
        runCatching {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
            )
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        binding.topBar.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        binding.playerActions.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        binding.mpvControls.visibility = View.GONE
        binding.engineNote.visibility = View.GONE
        if (isInPictureInPictureMode) binding.errorPanel.visibility = View.GONE
    }

    private fun rememberExtension(fixed: PlaybackMedia) {
        val store = userData ?: return
        val existing = store.recents().firstOrNull { it.key == keyOf(fixed) } ?: return
        store.touch(existing.copy(ext = fixed.ext))
    }

    override fun onPause() {
        savePosition()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        savePosition()
    }

    override fun onDestroy() {
        saver.removeCallbacks(saveRunnable)
        savePosition()
        exo?.release()
        mpv?.release()
        exo = null
        mpv = null
        super.onDestroy()
    }

    private fun keyOf(media: PlaybackMedia): String = media.type + ":" + media.id

    private fun savePosition() {
        val engine = active ?: return
        val store = userData ?: return
        val opened = media ?: return
        val live = opened.type == "live"
        store.touch(
            Recent(
                key = keyOf(opened),
                type = opened.type,
                id = opened.id,
                title = opened.title,
                subtitle = opened.subtitle,
                image = opened.image,
                ext = opened.ext,
                positionMs = if (live) 0L else engine.positionMs(),
                durationMs = if (live) 0L else engine.durationMs(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /** One selectable track, with the words the sheet shows for it. */
    private data class TrackChoice(val group: TrackGroup, val index: Int, val label: String)

    private fun audioTracks(player: ExoPlayer): List<TrackChoice> = tracksOf(player, C.TRACK_TYPE_AUDIO)

    private fun subtitleTracks(player: ExoPlayer): List<TrackChoice> =
        tracksOf(player, C.TRACK_TYPE_TEXT)

    private fun tracksOf(player: ExoPlayer, type: Int): List<TrackChoice> {
        val out = ArrayList<TrackChoice>()
        val groups = player.currentTracks.groups
        for (group in groups) {
            if (group.type != type) continue
            for (index in 0 until group.length) {
                if (!group.isTrackSupported(index)) continue
                val format = group.getTrackFormat(index)
                val label = format.label
                    ?: format.language
                    ?: (if (type == C.TRACK_TYPE_AUDIO) "Audio ${out.size + 1}" else "Track ${out.size + 1}")
                out.add(TrackChoice(group.mediaTrackGroup, index, label))
            }
        }
        return out
    }

    /**
     * The audio and subtitle sheet: what the stream really carries, with the current one checked.
     * ExoPlayer does the switching; MPV picks its own tracks, and the sheet says so there.
     */
    private fun showTracks(showAudio: Boolean) {
        val player = (active as? ExoEngine)?.player
        if (player == null) {
            announce(getString(R.string.player_mpv_note))
            return
        }
        val audio = audioTracks(player)
        val subs = subtitleTracks(player)
        if (audio.isEmpty() && subs.isEmpty()) {
            announce(getString(R.string.player_no_tracks))
            return
        }
        val rows = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        rows.add(getString(R.string.player_audio))
        actions.add {}
        audio.forEach { choice ->
            val on = player.trackSelectionParameters.overrides[choice.group]?.trackIndices?.contains(choice.index) == true
            rows.add((if (on) "\u2713  " else "     ") + choice.label)
            actions.add {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setOverrideForType(TrackSelectionOverride(choice.group, choice.index))
                    .build()
            }
        }
        rows.add(getString(R.string.player_subtitles))
        actions.add {}
        val subsOff = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        rows.add((if (subsOff) "\u2713  " else "     ") + getString(R.string.player_off))
        actions.add {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
        subs.forEach { choice ->
            val on = player.trackSelectionParameters.overrides[choice.group]?.trackIndices?.contains(choice.index) == true
            rows.add((if (on) "\u2713  " else "     ") + choice.label)
            actions.add {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(choice.group, choice.index))
                    .build()
            }
        }
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val list = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(0, 24, 0, 24)
        }
        rows.forEachIndexed { index, row ->
            val view = android.widget.TextView(this).apply {
                text = row
                textSize = 15f
                setTextColor(getColor(if (row == getString(R.string.player_audio) || row == getString(R.string.player_subtitles)) R.color.text_dim else R.color.text))
                setPadding(48, 28, 48, 28)
                isClickable = true
                setOnClickListener {
                    actions[index].invoke()
                    sheet.dismiss()
                }
            }
            list.addView(view)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(list) }
        sheet.setContentView(scroll)
        sheet.show()
        if (!showAudio && subs.isNotEmpty()) {
            // Nothing to scroll to: the sheet lists both kinds in one place, in a fixed order.
        }
    }

    /** Fit, fill, zoom: the three ways the same picture can sit in the window. */
    private fun cycleAspect() {
        val view = binding.playerView
        view.resizeMode = when (view.resizeMode) {
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT ->
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM

            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM ->
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL

            else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        announce(
            when (view.resizeMode) {
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Fill"
                else -> "Fit"
            }
        )
    }

    private fun showInfo() {
        val item = media ?: return
        val engine = active?.name ?: "-"
        announce("$engine · ${item.title} · ${item.url}")
    }

    private fun announce(text: String) {
        binding.engineNote.text = text
        binding.engineNote.visibility = View.VISIBLE
        binding.engineNote.alpha = 1f
        binding.engineNote.postDelayed({
            binding.engineNote.animate().alpha(0f).setDuration(400).withEndAction {
                binding.engineNote.visibility = View.GONE
            }
        }, 2200)
    }

    private fun readMedia(): PlaybackMedia = PlaybackMedia(
        type = intent.getStringExtra(EXTRA_TYPE).orEmpty().ifBlank { "movie" },
        id = intent.getStringExtra(EXTRA_ID).orEmpty(),
        ext = intent.getStringExtra(EXTRA_EXT).orEmpty().ifBlank { "mp4" },
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
        subtitle = intent.getStringExtra(EXTRA_SUBTITLE),
        image = intent.getStringExtra(EXTRA_IMAGE),
        url = intent.getStringExtra(EXTRA_URL).orEmpty()
    )

    /** The built-in engine behind the same interface as the second one. */
    private inner class ExoEngine(
        private val onError: (PlaybackException) -> Unit,
        private val onEnded: () -> Unit
    ) : PlaybackEngine {

        override val name = "ExoPlayer"

        // Every extractor ExoPlayer has, the FFmpeg audio decoders preferred, and a software
        // decoder retry when the hardware one refuses a stream.
        val player: ExoPlayer = ExoPlayer.Builder(
            this@PlayerActivity,
            DefaultRenderersFactory(this@PlayerActivity)
                .setEnableDecoderFallback(true)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        ).build()

        init {
            val step = settings.seekSeconds.coerceIn(5, 60) * 1000L
            player.setSeekBackIncrementMs(step)
            player.setSeekForwardIncrementMs(step)
            binding.playerView.player = player
            player.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) = onError(error)

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) onEnded()
                }
            })
        }

        override fun start(
            media: PlaybackMedia,
            startMs: Long,
            audioLanguage: String?,
            subtitleLanguage: String?
        ) {
            player.setMediaItem(MediaItem.fromUri(media.url))
            if (startMs > 5_000L) player.seekTo(startMs)
            player.prepare()
            player.playWhenReady = true
        }

        override fun stop() {
            player.pause()
        }

        override fun positionMs(): Long = player.currentPosition.coerceAtLeast(0L)

        override fun durationMs(): Long = player.duration.coerceAtLeast(0L)

        override fun audioLanguage(): String? = selectedLanguage(C.TRACK_TYPE_AUDIO)

        override fun subtitleLanguage(): String? = selectedLanguage(C.TRACK_TYPE_TEXT)

        private fun selectedLanguage(type: Int): String? {
            for (group in player.currentTracks.groups) {
                if (group.type != type || !group.isSelected) continue
                for (i in 0 until group.length) {
                    if (!group.isTrackSelected(i)) continue
                    val language = group.getTrackFormat(i).language
                    if (!language.isNullOrBlank()) return language
                }
            }
            return null
        }

        override fun release() {
            player.release()
        }
    }

    companion object {
        private const val EXTRA_TYPE = "type"
        private const val EXTRA_ID = "id"
        private const val EXTRA_EXT = "ext"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE = "subtitle"
        private const val EXTRA_IMAGE = "image"
        private const val EXTRA_URL = "url"
        private const val EXTRA_QUEUE = "queue"
        private const val SAVE_EVERY_MS = 5_000L

        fun start(context: Context, media: PlaybackMedia, queue: List<PlaybackMedia> = emptyList()) {
            val intent = Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_TYPE, media.type)
                .putExtra(EXTRA_ID, media.id)
                .putExtra(EXTRA_EXT, media.ext)
                .putExtra(EXTRA_TITLE, media.title)
                .putExtra(EXTRA_SUBTITLE, media.subtitle)
                .putExtra(EXTRA_IMAGE, media.image)
                .putExtra(EXTRA_URL, media.url)
            if (queue.isNotEmpty()) intent.putExtra(EXTRA_QUEUE, EpisodeQueue.encode(queue))
            context.startActivity(intent)
        }
    }
}
