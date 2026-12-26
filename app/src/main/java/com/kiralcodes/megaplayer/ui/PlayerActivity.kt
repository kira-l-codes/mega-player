package com.kiralcodes.megaplayer.ui

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.GestureDetector
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import kotlin.math.abs
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.PlayerSettings
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.VodInfo
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityPlayerBinding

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
    private var playbackSpeed: Float = 1f

    /** The channels beside this one, in the order the catalogue keeps them, for zapping. */
    private var barsHidden = true
    private var seriesId: String? = null

    // The picture's own gestures: which side a double tap landed on, how far the last jump
    // reached, and whether a swipe has taken over the rail it started on.
    private var pendingSeekTarget = 0L
    private var lastJumpAt = 0L
    private var lastJumpForward: Boolean? = null
    private var railLatched = 0
    private var railDownX = 0f
    private var brightnessLevel = DEFAULT_BRIGHTNESS
    private var railStartY = 0f
    private var railLastY = 0f
    private var railStartValue = 0f
    private var neighbours: List<PlaybackMedia> = emptyList()
    private var neighbourIndex = -1

    /** The whole live lineup for this account, in the panel's own order: the zapping and the sheet. */
    private var liveLineup: List<com.kiralcodes.megaplayer.data.LiveChannel> = emptyList()
    private var channelAdapter: ChannelSheetAdapter? = null
    private var channelQuery = ""
    private var userData: UserDataStore? = null
    private var media: PlaybackMedia? = null
    private var source: MovieSource? = null
    private var correctedOnce = false
    private var switched = false
    private var pendingStartMs = 0L
    private val queue = ArrayDeque<PlaybackMedia>()

    /** The overlay: up on a tap, gone after a few seconds, never gone while paused or on a sheet. */
    private lateinit var controls: PlayerControls
    private var api: XtreamApi? = null
    private val controlsHandler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (::binding.isInitialized && binding.controlsOverlay.visibility == View.VISIBLE) {
                refreshTimeline()
            }
            controlsHandler.postDelayed(this, TICK_MS)
        }
    }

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
        applyReadabilityShadows()

        settings = PlayerSettings(this)
        val opened = readMedia()
        media = opened
        queue.addAll(EpisodeQueue.decode(intent.getStringExtra(EXTRA_QUEUE)))
        seriesId = intent.getStringExtra(EXTRA_SERIES)
        showTitle(opened)

        controls = PlayerControls(
            overlay = binding.controlsOverlay,
            unlock = binding.unlockButton,
            hint = binding.unlockHint,
            mpvRow = binding.mpvControls,
            mpvActive = { binding.mpvSurface.visibility == View.VISIBLE }
        )
        binding.backButton.setOnClickListener { finish() }
        binding.lockButton.setOnClickListener {
            controls.setLocked(true)
            // The first time he ever locks it, say how to get out.
            if (!settings.lockHintSeen) {
                settings.lockHintSeen = true
                controls.showUnlockHint()
            }
        }
        binding.unlockButton.setOnClickListener { controls.setLocked(false) }
        binding.unlockHint.setOnClickListener { controls.setLocked(false) }
        binding.tracksButton.setOnClickListener { showTracks() }
        binding.guideButton.setOnClickListener { showGuide() }
        binding.infoButton.setOnClickListener { showInfo() }
        binding.fullscreenButton.setOnClickListener { toggleFullscreen() }
        binding.tapLayer.setOnClickListener(null)
        // The side scrim has to fade from the edge it sits on, and a gradient does not mirror
        // itself: in Arabic the sliders are on the right, so the dark end belongs on the right.
        binding.controlsContent.applySafeInsets()
        binding.lockLayer.applySafeInsets()
        binding.controlsContent.onTouchStart = { controls.holdOpen() }
        binding.controlsContent.onTouchEnd = { controls.schedule() }
        setupSliders()
        setupSeek()
        setupTransport()
        setupGestures()
        controls.show()
        binding.mpvSurface.setOnClickListener { toggleMpvControls() }
        binding.mpvBack.setOnClickListener { mpv?.seekBy(-settings.seekSeconds * 1000L) }
        binding.mpvForward.setOnClickListener { mpv?.seekBy(settings.seekSeconds * 1000L) }
        binding.mpvPlayPause.setOnClickListener {
            val engine = mpv ?: return@setOnClickListener
            engine.setPaused(!engine.isPaused())
            controls.onPlayingChanged(!engine.isPaused())
        }

        binding.retryButton.setOnClickListener {
            binding.errorPanel.visibility = View.GONE
            play(opened)
        }

        val account = AccountStore(this).active()
        userData = account?.let { UserDataStore(this, it.id) }
        if (account != null) {
            val api = XtreamApi(account.server, account.username, account.password)
            this.api = api
            source = MovieSource(api) { id, ext -> api.movieUrl(id, ext) }
        }

        applyOrientationLock()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding.channelsButton.setOnClickListener { showChannelSheet() }
        binding.startOverButton.setOnClickListener { startOver() }
        if (opened.type == "live" && account != null) {
            binding.channelsButton.visibility = View.VISIBLE
            loadChannelLineup(account, opened)
        }

        // Resume is offered when there is something worth continuing: half a minute in, and not
        // so close to the credits that it is really finished.
        val fromStart = intent.getBooleanExtra(EXTRA_FROM_START, false)
        val saved = if (opened.type == "live" || fromStart) null else userData?.progress(keyOf(opened))
        val start = saved?.positionMs ?: 0L
        if (start > 0L) {
            pendingStartMs = start
            binding.startOverButton.visibility = View.VISIBLE
        }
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
        binding.titleText.text = item.title
        binding.titleText.applyTitleBidi(item.title)
        val line = item.subtitle
        binding.programmeText.text = line
        binding.programmeText.visibility = if (line.isNullOrBlank()) View.GONE else View.VISIBLE
        binding.liveDot.visibility = if (item.type == "live") View.VISIBLE else View.GONE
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
            onError = { error -> MainThread.post { onExoError(error) } },
            onEnded = { MainThread.post { onEnded() } }
        ).also { exo = it }
        active = engine
        // The built-in engine is the quiet default; the chip only appears when the fallback
        // engine has taken over, which is the one case worth telling him about mid-film.
        binding.engineChip.visibility = View.GONE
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
            onFailure = { reason -> MainThread.post { onMpvFailure(reason) } }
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
        // A download plays from this phone: there is no panel URL to correct it to.
        if (opened.url.startsWith("file:")) {
            handOver(opened, error)
            return
        }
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
            onFailure = { reason -> MainThread.post { onMpvFailure(reason) } }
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

    /**
     * From the top, on purpose. Resume is the default, so the way back to the beginning is a
     * control he can see rather than a gesture he has to know, and it goes away once used.
     */
    private fun startOver() {
        active?.seekTo(0L)
        pendingStartMs = 0L
        binding.startOverButton.visibility = View.GONE
        refreshTimeline()
        announce(getString(R.string.player_from_start))
        controls.show()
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
        controls.onPictureInPictureChanged(isInPictureInPictureMode)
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
        controlsHandler.removeCallbacks(ticker)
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
                updatedAt = System.currentTimeMillis(),
                seriesId = if (opened.type == "episode") seriesId else null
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
    private fun showTracks() {
        val player = (active as? ExoEngine)?.player
        if (player == null) {
            announce(getString(R.string.player_mpv_note))
            return
        }
        val audio = audioTracks(player)
        val subs = subtitleTracks(player)
        val sheet = sheet()
        val content = layoutInflater.inflate(R.layout.sheet_player, null)
        val list = content.findViewById<android.widget.LinearLayout>(R.id.trackList)
        val inflater = layoutInflater

        fun section(text: String) {
            val view = inflater.inflate(R.layout.item_sheet_section, list, false)
            view.findViewById<TextView>(R.id.sectionName).text = text
            list.addView(view)
        }

        fun row(label: String, checked: Boolean, action: () -> Unit) {
            val view = inflater.inflate(R.layout.item_track_row, list, false)
            view.findViewById<TextView>(R.id.trackName).text = label
            view.findViewById<View>(R.id.trackCheck).visibility =
                if (checked) View.VISIBLE else View.INVISIBLE
            view.setOnClickListener {
                action()
                sheet.dismiss()
            }
            list.addView(view)
        }

        fun selected(choice: TrackChoice): Boolean =
            player.trackSelectionParameters.overrides[choice.group]
                ?.trackIndices?.contains(choice.index) == true

        if (audio.isNotEmpty()) {
        section(getString(R.string.player_audio))
        audio.forEach { choice ->
            row(choice.label, selected(choice)) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setOverrideForType(TrackSelectionOverride(choice.group, choice.index))
                    .build()
            }
        }

        }

        if (subs.isNotEmpty()) {
        section(getString(R.string.player_subtitles))
        val subsOff = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        row(getString(R.string.player_off), subsOff) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
        subs.forEach { choice ->
            row(choice.label, !subsOff && selected(choice)) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(choice.group, choice.index))
                    .build()
            }
        }
        }

        // Speed belongs beside the tracks, not as another button in the row: it is a setting of
        // the stream, not a move you make while watching.
        if (media?.type != "live") {
            section(getString(R.string.player_speed))
            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                row(speedLabel(speed), playbackSpeed == speed) { applySpeed(speed) }
            }
        }

        sheet.setContentView(content)
        sheet.show()
    }

    /**
     * The rest of the show, in the player: seasons as sections, the episode playing marked, and
     * choosing another one closes the sheet and opens it without leaving the screen.
     */
    private fun showEpisodes() {
        val id = seriesId ?: return
        val api = api ?: return
        val item = media ?: return
        lifecycleScope.launch {
            val detail = withContext(Dispatchers.IO) { runCatching { api.seriesDetail(id) } }
                .getOrNull()
            if (detail == null || detail.episodes.isEmpty()) {
                announce(getString(R.string.player_no_episodes))
                return@launch
            }
            val sheet = sheet()
            val content = layoutInflater.inflate(R.layout.sheet_player, null)
            content.findViewById<TextView>(R.id.sheetTitle).text =
                getString(R.string.player_episodes)
            val list = content.findViewById<android.widget.LinearLayout>(R.id.trackList)
            val inflater = layoutInflater

            fun section(text: String) {
                val view = inflater.inflate(R.layout.item_sheet_section, list, false)
                view.findViewById<TextView>(R.id.sectionName).text = text
                list.addView(view)
            }

            fun mediaOf(episode: com.kiralcodes.megaplayer.data.Episode): PlaybackMedia =
                PlaybackMedia(
                    type = "episode",
                    id = episode.id,
                    ext = episode.containerExtension,
                    title = item.title,
                    subtitle = episodeLine(
                        this@PlayerActivity,
                        com.kiralcodes.megaplayer.data.EpisodeTitle
                            .label(episode.title, episode.season, episode.number)
                    ),
                    image = item.image,
                    url = api.episodeUrl(episode.id, episode.containerExtension)
                )

            episodeRows(
                detail.episodes,
                progress = { episode -> userData?.progress("episode:" + episode.id) }
            ).forEach { row ->
                if (row is EpisodeRow.Season) {
                    section(getString(R.string.season_header, num(row.season)))
                    return@forEach
                }
                val episode = (row as EpisodeRow.Item).episode
                run {
                    val view = inflater.inflate(R.layout.item_track_row, list, false)
                    val rowItem = row as EpisodeRow.Item
                    view.findViewById<TextView>(R.id.trackName).text =
                        episodeSheetLine(this@PlayerActivity, rowItem)
                    view.findViewById<View>(R.id.trackCheck).visibility =
                        if (episode.id == item.id) View.VISIBLE else View.INVISIBLE
                    view.setOnClickListener {
                        sheet.dismiss()
                        if (episode.id == item.id) return@setOnClickListener
                        val next = mediaOf(episode)
                        savePosition()
                        queue.clear()
                        queue.addAll(
                            detail.episodes
                                .filter {
                                    it.season > episode.season ||
                                        (it.season == episode.season && it.number > episode.number)
                                }
                                .sortedWith(compareBy({ it.season }, { it.number }))
                                .map { mediaOf(it) }
                        )
                        media = next
                        showTitle(next)
                        play(next)
                        setupTransport()
                        controls.show()
                    }
                    list.addView(view)
                }
            }
            sheet.setContentView(content)
            sheet.show()
        }
    }

    /** One sheet, two kinds: the audio and the subtitles the stream really carries. */

    /**
     * A sheet keeps the controls up: the buttons that opened it stay where the finger left them
     * until it is dismissed.
     */
    private fun sheet(): com.google.android.material.bottomsheet.BottomSheetDialog =
        com.google.android.material.bottomsheet.BottomSheetDialog(this).also { sheet ->
            sheet.setOnShowListener { controls.onSheetOpened() }
            sheet.setOnDismissListener { controls.onSheetClosed() }
        }

    /** The guide we already read for channel info, in a sheet over the stream. */
    private fun showGuide() {
        val item = media ?: return
        val client = api ?: return
        val sheet = sheet()
        val list = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(0, 24, 0, 24)
        }
        val title = TextView(this).apply {
            text = getString(R.string.guide_title)
            textSize = 13f
            setTextColor(getColor(R.color.text_dim))
            setPadding(48, 12, 48, 20)
        }
        list.addView(title)
        sheet.setContentView(android.widget.ScrollView(this).apply { addView(list) })
        sheet.show()
        lifecycleScope.launch {
            val programmes = withContext(Dispatchers.IO) {
                val now = runCatching { client.shortEpg(item.id, 12) }.getOrDefault(emptyList())
                if (now.isNotEmpty()) now else runCatching { client.daySchedule(item.id) }
                    .getOrDefault(emptyList())
            }
            if (programmes.isEmpty()) {
                list.addView(
                    TextView(this@PlayerActivity).apply {
                        text = getString(R.string.guide_empty)
                        textSize = 15f
                        setTextColor(getColor(R.color.text))
                        setPadding(48, 12, 48, 28)
                    }
                )
                return@launch
            }
            val at = System.currentTimeMillis() / 1000L
            val inflater = android.view.LayoutInflater.from(this@PlayerActivity)
            programmes.forEach { programme ->
                val row = inflater.inflate(R.layout.item_epg_programme, list, false)
                row.findViewById<TextView>(R.id.programmeTime).text = clock(programme.start)
                row.findViewById<TextView>(R.id.programmeTitle).text = programme.title
                if (at in programme.start until programme.end || programme.nowPlaying) {
                    row.findViewById<View>(R.id.programmeNow).visibility = View.VISIBLE
                    row.findViewById<TextView>(R.id.programmeTitle)
                        .setTextColor(getColor(R.color.accent))
                }
                list.addView(row)
            }
        }
    }

    private fun clock(seconds: Long): String =
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(seconds * 1000L))

    /** Landscape is what the player asks for; this lets the phone turn if he wants it upright. */
    /**
     * Fullscreen is the system bars, nothing else: the picture does not reload, the position does
     * not move and the crop does not change. The orientation lock is a setting of its own now.
     */
    private fun toggleFullscreen() {
        val controller = WindowInsetsControllerCompat(window, binding.root)
        if (barsHidden) {
            controller.show(WindowInsetsCompat.Type.systemBars())
            barsHidden = false
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            barsHidden = true
        }
        controls.schedule()
    }

    private fun applyOrientationLock() {
        requestedOrientation =
            if (settings.orientationLock) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    /** Brightness and volume, on the left, where the reference puts them. */
    private fun setupSliders() {
        val stored = window.attributes.screenBrightness
        val brightness = if (stored < 0f) DEFAULT_BRIGHTNESS else stored
        binding.brightnessSlider.progress = (brightness * 100).toInt().coerceIn(1, 100)
        binding.brightnessLabel.text = binding.brightnessSlider.progress.toString() + "%"
        // A screen reader says what the rail is and what it is set to, and the value follows.
        binding.brightnessSlider.contentDescription = getString(
            R.string.player_brightness_percent, binding.brightnessSlider.progress
        )
        binding.brightnessSlider.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    val value = progress.coerceAtLeast(1)
                    binding.brightnessLabel.text = value.toString() + "%"
                    bar.contentDescription = getString(R.string.player_brightness_percent, value)
                    if (!fromUser) return
                    window.attributes = window.attributes.apply {
                        screenBrightness = value / 100f
                    }
                    controls.schedule()
                }

                override fun onStartTrackingTouch(bar: SeekBar) {
                    controls.holdOpen()
                }

                override fun onStopTrackingTouch(bar: SeekBar) {
                    controls.schedule()
                }
            }
        )

        val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        binding.volumeSlider.max =
            (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)
        binding.volumeSlider.progress =
            audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        binding.volumeLabel.text = percentOf(binding.volumeSlider.progress, binding.volumeSlider.max)
        binding.volumeSlider.contentDescription = getString(
            R.string.player_volume_percent,
            ((binding.volumeSlider.progress * 100f) / binding.volumeSlider.max).toInt()
        )
        binding.volumeSlider.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    binding.volumeLabel.text = percentOf(progress, bar.max)
                    bar.contentDescription = getString(
                        R.string.player_volume_percent, ((progress * 100f) / bar.max).toInt()
                    )
                    if (!fromUser) return
                    audio?.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
                    controls.schedule()
                }

                override fun onStartTrackingTouch(bar: SeekBar) {
                    controls.holdOpen()
                }

                override fun onStopTrackingTouch(bar: SeekBar) {
                    controls.schedule()
                }
            }
        )
    }

    /**
     * The timeline: the position, the bar and the ten-second jump back. A live channel has no
     * timeline, so the row steps out of the way for it.
     */
    private fun setupSeek() {
        val item = media ?: return
        val timeline = item.type != "live"
        binding.seekRow.visibility = if (timeline) View.VISIBLE else View.GONE
        // A screen reader must be able to read the position and step it without a drag.
        binding.seekBar.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                val position = binding.seekBar.positionMs
                val duration = binding.seekBar.durationMs
                val percent = if (duration > 0) position * 100f / duration else 0f
                info.className = android.widget.SeekBar::class.java.name
                info.contentDescription =
                    getString(R.string.player_timeline, clockMs(position), clockMs(duration))
                info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
                    AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, percent
                )
                info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD)
                info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                when (action) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> {
                        jump(1)
                        return true
                    }

                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> {
                        jump(-1)
                        return true
                    }
                }
                return super.performAccessibilityAction(host, action, args)
            }
        }
        binding.seekBar.onSeekStart = { controls.onDragStart() }
        binding.seekBar.onSeekEnd = { target ->
            when (val engine = active) {
                is ExoEngine -> engine.player.seekTo(target)
                else -> engine?.let { mpv?.seekBy(target - it.positionMs()) }
            }
            binding.positionText.text = clockMs(target)
            controls.onDragEnd()
        }
        if (!timeline) return
        controlsHandler.post(ticker)
    }

    private fun skipBy(deltaMs: Long) {
        val engine = active ?: return
        val duration = engine.durationMs()
        var target = (engine.positionMs() + deltaMs).coerceAtLeast(0L)
        if (duration > 0L) target = target.coerceAtMost(duration)
        engine.seekTo(target)
        refreshTimeline()
        controls.schedule()
    }

    /**
     * The transport: fifteen seconds back, play or pause, fifteen seconds on. One interval for the
     * buttons and the double tap, so a viewer never has to remember which gesture uses which.
     */
    private fun setupTransport() {
        // A linear channel has nothing to skip and nothing to scrub: no seek path, no speed.
        // Its transport is play and pause only, plus channel stepping in a later pass.
        val live = media?.type == "live"
        binding.back15Group.visibility = if (live) View.GONE else View.VISIBLE
        binding.forward15Group.visibility = if (live) View.GONE else View.VISIBLE
        binding.guideButton.visibility = if (live) View.VISIBLE else View.GONE
        // A series can move on without leaving the player; a movie cannot.
        binding.nextEpisodeButton.visibility =
            if (!live && queue.isNotEmpty()) View.VISIBLE else View.GONE
        binding.episodesButton.visibility =
            if (!live && !seriesId.isNullOrBlank()) View.VISIBLE else View.GONE
        binding.episodesButton.setOnClickListener { showEpisodes() }
        binding.nextEpisodeButton.setOnClickListener {
            val next = queue.firstOrNull() ?: return@setOnClickListener
            savePosition()
            queue.removeAt(0)
            media = next
            showTitle(next)
            play(next)
            setupTransport()
            controls.show()
        }
        binding.liveStateText.setOnClickListener { resumeLive() }
        binding.back15.contentDescription =
            getString(R.string.player_skip_back, settings.seekSeconds)
        binding.forward15.contentDescription =
            getString(R.string.player_forward, settings.seekSeconds)
        // The number inside the arc is the only thing that says what the button does before he
        // presses it, so it comes from the same setting the gesture and the buttons use.
        binding.back15Text.text = settings.seekSeconds.toString()
        binding.forward15Text.text = settings.seekSeconds.toString()
        binding.back15.setOnClickListener { jump(-1) }
        binding.forward15.setOnClickListener { jump(1) }
        binding.playPause.setOnClickListener { togglePlayPause() }
        updatePlayButton(controls.playing)
    }

    /**
     * The channels on either side of this one, read from the catalogue already on the phone: the
     * same order the list showed, inside the channel's own category. No network call, so zapping
     * works on a slow link.
     */
    /**
     * The lineup behind zapping and the channel sheet. It comes from the phone first, and from the
     * panel when the cache has nothing for the channel that was opened, because a channel can be
     * opened from the home card, the guide or a resume row and zapping has to work from all of them.
     */
    private fun loadChannelLineup(account: Account, opened: PlaybackMedia) {
        setChannelControlsReady(false)
        lifecycleScope.launch {
            val store = CatalogueStore(this@PlayerActivity)
            val key = store.accountKey(account.server, account.username)
            val cached = withContext(Dispatchers.IO) {
                runCatching { store.load(key, "live") }.getOrNull()
            }
            var lineup = cached?.items.orEmpty().map {
                com.kiralcodes.megaplayer.data.LiveChannel(
                    id = it.id,
                    name = it.name,
                    icon = it.image,
                    categoryId = it.categoryId,
                    epgChannelId = null
                )
            }
            if (lineup.isEmpty() || lineup.none { it.id == opened.id }) {
                val fresh = withContext(Dispatchers.IO) {
                    runCatching { api?.liveChannels() }.getOrNull()
                }.orEmpty()
                if (fresh.isNotEmpty()) lineup = fresh
            }
            if (isFinishing || isDestroyed) return@launch
            // The list arrived from a background dispatcher; the views it feeds are on main.
            MainThread.post {
                liveLineup = lineup
                applyLineup(opened)
            }
        }
    }

    /** Point the chevrons and the sheet at the channel now playing. No network here. */
    private fun applyLineup(opened: PlaybackMedia) {
        val api = api
        val mine = liveLineup.firstOrNull { it.id == opened.id }
        val category = mine?.categoryId.orEmpty()
        val inCategory = if (category.isBlank()) liveLineup
        else liveLineup.filter { it.categoryId == category }.ifEmpty { liveLineup }
        neighbours = if (api == null) emptyList() else inCategory.map {
            PlaybackMedia(
                type = "live",
                id = it.id,
                ext = "m3u8",
                title = it.name,
                subtitle = null,
                image = it.icon,
                url = api.liveUrl(it.id)
            )
        }
        neighbourIndex = neighbours.indexOfFirst { it.id == opened.id }
        setupChannelStepping()
        renderChannelSheet()
    }

    private fun setChannelControlsReady(ready: Boolean) {
        binding.prevChannel.visibility = View.VISIBLE
        binding.nextChannel.visibility = View.VISIBLE
        binding.prevChannel.isEnabled = false
        binding.nextChannel.isEnabled = false
        binding.prevChannel.alpha = DISABLED_ALPHA
        binding.nextChannel.alpha = DISABLED_ALPHA
        if (ready) setupChannelStepping()
    }

    private fun setupChannelStepping() {
        val hasPrev = neighbourIndex > 0
        val hasNext = neighbourIndex >= 0 && neighbourIndex < neighbours.size - 1
        // In live the pair stays on screen: a control that disappears reads as a broken screen, so
        // a channel with no neighbour shows a dimmed chevron instead of losing the control.
        binding.prevChannel.visibility = View.VISIBLE
        binding.nextChannel.visibility = View.VISIBLE
        binding.prevChannel.isEnabled = hasPrev
        binding.nextChannel.isEnabled = hasNext
        binding.prevChannel.alpha = if (hasPrev) 1f else DISABLED_ALPHA
        binding.nextChannel.alpha = if (hasNext) 1f else DISABLED_ALPHA
        binding.prevChannel.setOnClickListener { tuneChannel(-1) }
        binding.nextChannel.setOnClickListener { tuneChannel(1) }
    }

    /**
     * The channel list, in from the end edge over the picture: the stream stays in view beside it,
     * which is the whole point of picking another channel without leaving what he is watching.
     */
    private fun showChannelSheet() {
        if (binding.channelPanel.visibility == View.VISIBLE) {
            hideChannelPanel()
            return
        }
        val panel = binding.channelPanel
        panel.removeAllViews()
        val content = layoutInflater.inflate(R.layout.panel_channels, panel, false)
        panel.addView(content)

        val width = (resources.displayMetrics.widthPixels * PANEL_WIDTH_FRACTION).toInt()
        val params = panel.layoutParams as android.widget.FrameLayout.LayoutParams
        params.width = width
        params.gravity = Gravity.END
        panel.layoutParams = params

        val recycler = content.findViewById<RecyclerView>(R.id.channelRecycler)
        val adapter = ChannelSheetAdapter { channel -> switchToChannel(channel) }
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter
        recycler.setHasFixedSize(true)
        recycler.setItemViewCacheSize(12)
        channelAdapter = adapter

        val search = content.findViewById<EditText>(R.id.channelSearch)
        search.setText(channelQuery)
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                channelQuery = s?.toString().orEmpty()
                renderChannelSheet()
            }
        })
        content.findViewById<View>(R.id.panelClose).setOnClickListener { hideChannelPanel() }

        // The panel is the control while it is up; the player's own buttons behind it would be a
        // second set of the same thing, half covered by the list.
        binding.controlsOverlay.visibility = View.GONE
        val rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        panel.translationX = if (rtl) -width.toFloat() else width.toFloat()
        panel.visibility = View.VISIBLE
        panel.animate().translationX(0f).setDuration(PANEL_SLIDE_MS).start()
        renderChannelSheet()
    }

    private fun hideChannelPanel() {
        val panel = binding.channelPanel
        if (panel.visibility != View.VISIBLE) return
        val rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val away = if (rtl) -panel.width.toFloat() else panel.width.toFloat()
        panel.animate().translationX(away).setDuration(PANEL_SLIDE_MS).withEndAction {
            panel.visibility = View.GONE
            panel.removeAllViews()
            channelAdapter = null
        }.start()
        controls.show()
    }

    /** Filter and draw the list. The current channel is marked, not scrolled to on every keystroke. */
    private fun renderChannelSheet() {
        val adapter = channelAdapter ?: return
        val query = channelQuery.trim()
        val rows = if (query.isEmpty()) liveLineup else liveLineup.filter {
            it.name.contains(query, ignoreCase = true) ||
                (it.num?.toString() ?: "").startsWith(query)
        }
        adapter.submit(rows, media?.id)
        val panel = binding.channelPanel
        panel.findViewById<TextView>(R.id.channelCount)?.text =
            getString(R.string.player_channels_count, rows.size)
        panel.findViewById<View>(R.id.channelEmpty)?.visibility =
            if (rows.isEmpty()) View.VISIBLE else View.GONE
    }

    /** One tap in the list: the same channel position, a different stream, no screen change. */
    private fun switchToChannel(channel: com.kiralcodes.megaplayer.data.LiveChannel) {
        val api = api ?: return
        val item = PlaybackMedia(
            type = "live",
            id = channel.id,
            ext = "m3u8",
            title = channel.name,
            subtitle = null,
            image = channel.icon,
            url = api.liveUrl(channel.id)
        )
        media = item
        showTitle(item)
        play(item)
        applyLineup(item)
        controls.show()
    }

    /** Step to the channel beside this one. A linear feed has nothing else to step through. */
    private fun tuneChannel(delta: Int) {
        val target = neighbourIndex + delta
        val next = neighbours.getOrNull(target) ?: return
        neighbourIndex = target
        media = next
        showTitle(next)
        play(next)
        setupChannelStepping()
        renderChannelSheet()
        controls.show()
    }

    private fun togglePlayPause() {
        val engine = active ?: return
        val pause = !engine.isPaused()
        engine.setPaused(pause)
        updatePlayButton(!pause)
        controls.onPlayingChanged(!pause)
        controls.schedule()
    }

    private fun updatePlayButton(playing: Boolean) {
        binding.playPause.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        binding.playPause.contentDescription =
            getString(if (playing) R.string.player_pause else R.string.player_play)
        // A paused linear channel is not a paused recording: say so, and offer the way back.
        val live = media?.type == "live"
        binding.liveStateText.visibility = if (live && !playing) View.VISIBLE else View.GONE
        if (live) {
            binding.liveDot.visibility = if (playing) View.VISIBLE else View.GONE
            binding.programmeText.visibility =
                if (!playing || media?.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
        }
    }

    /** Back to the live edge: reopening the channel is the only honest way to get there. */
    private fun resumeLive() {
        val engine = active ?: return
        engine.setPaused(false)
        updatePlayButton(true)
        controls.onPlayingChanged(true)
        controls.schedule()
    }

    /**
     * A double tap on the picture jumps, and says what it did: which way, how far, and the time he
     * landed on. The side follows the reading direction, so in Arabic the right half goes back.
     */
    private fun setupGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                controls.toggle()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (media?.type == "live") return true
                val forward = forwardSide(e.x)
                val now = android.os.SystemClock.uptimeMillis()
                val chained = lastJumpForward == forward && now - lastJumpAt < JUMP_CHAIN_MS
                lastJumpAt = now
                lastJumpForward = forward
                jump(if (forward) 1 else -1, chained)
                return true
            }
        })

        val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
        binding.tapLayer.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    railLatched = 0
                    railDownX = event.x
                    railStartY = event.y
                    railLastY = event.y
                    railStartValue = 0f
                }

                MotionEvent.ACTION_MOVE -> {
                    if (railLatched == 0) {
                        val dy = event.y - railStartY
                        val dx = event.x - railDownX
                        val vertical = abs(dy) >= maxOf(12 * resources.displayMetrics.density, slop.toFloat())
                        if (vertical && abs(dy) >= 1.5f * abs(dx)) {
                            railLatched = railFor(event.x)
                            railStartValue = railValue(railLatched)
                            railLastY = event.y
                            controls.holdOpen()
                        }
                    } else {
                        val span = 0.6f * binding.tapLayer.height
                        if (span > 0f) {
                            val delta = (railLastY - event.y) / span * RAIL_RANGE
                            railLastY = event.y
                            setRailValue(railLatched, railValue(railLatched) + delta)
                        }
                        return@setOnTouchListener true
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (railLatched != 0) {
                        railLatched = 0
                        controls.schedule()
                        return@setOnTouchListener true
                    }
                }
            }
            detector.onTouchEvent(event)
        }
    }

    /** Which way a double tap goes: the outer thirds seek, the middle does not. */
    private fun forwardSide(x: Float): Boolean {
        val width = binding.tapLayer.width.coerceAtLeast(1)
        val fraction = (x / width).coerceIn(0f, 1f)
        val rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        return if (rtl) fraction <= 0.36f else fraction >= 0.64f
    }

    /** The rail a swipe started on: brightness on the start side, volume on the end side. */
    private fun railFor(x: Float): Int {
        val width = binding.tapLayer.width.coerceAtLeast(1)
        val fraction = (x / width).coerceIn(0f, 1f)
        val rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val onStartSide = if (rtl) fraction >= 0.64f else fraction <= 0.36f
        return if (onStartSide) RAIL_BRIGHTNESS else RAIL_VOLUME
    }

    private fun railValue(rail: Int): Float = when (rail) {
        RAIL_BRIGHTNESS -> window.attributes.screenBrightness.takeIf { it >= 0f }
            ?: brightnessLevel

        else -> {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val max = (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)
            (audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0) / max.toFloat()
        }
    }

    private fun setRailValue(rail: Int, value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        if (rail == RAIL_BRIGHTNESS) {
            brightnessLevel = clamped
            window.attributes = window.attributes.apply { screenBrightness = clamped }
            binding.brightnessSlider.progress = (clamped * 100).toInt()
            binding.brightnessLabel.text = "${(clamped * 100).toInt()}%"
        } else {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (clamped * max).toInt(), 0)
            binding.volumeSlider.progress = (clamped * max).toInt()
            binding.volumeLabel.text = "${(clamped * 100).toInt()}%"
        }
        controls.show()
    }

    private fun jump(direction: Int, chained: Boolean = false) {
        val engine = active ?: return
        val step = settings.seekSeconds.coerceIn(5, 60) * 1000L * direction
        val duration = engine.durationMs()
        val base = if (chained) pendingSeekTarget else engine.positionMs()
        var target = (base + step).coerceAtLeast(0L)
        if (duration > 0L) target = target.coerceAtMost(duration)
        engine.seekTo(target)
        pendingSeekTarget = target
        showJump(direction > 0, target)
        refreshTimeline()
        controls.holdOpen()
        controls.schedule()
    }

    private val hideJump = Runnable {
        binding.jumpLayer.visibility = View.GONE
    }

    private fun showJump(forward: Boolean, targetMs: Long) {
        binding.jumpIcon.setImageResource(
            if (forward) R.drawable.ic_forward else R.drawable.ic_replay
        )
        binding.jumpText.text = getString(R.string.player_seconds, settings.seekSeconds)
        binding.jumpTime.text = clockMs(targetMs)
        val params = binding.jumpIndicator.layoutParams as android.widget.FrameLayout.LayoutParams
        params.gravity = (if (forward) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
        binding.jumpIndicator.layoutParams = params
        binding.jumpLayer.visibility = View.VISIBLE
        controlsHandler.removeCallbacks(hideJump)
        controlsHandler.postDelayed(hideJump, JUMP_INDICATOR_MS)
    }

    private fun applySpeed(speed: Float) {
        playbackSpeed = speed
        active?.setSpeed(speed)
        announce(getString(R.string.player_speed) + " " + speedLabel(speed))
    }

    private fun speedLabel(speed: Float): String =
        if (speed == speed.toInt().toFloat()) "${speed.toInt()}x"
        else String.format(java.util.Locale.US, "%sx", speed)


    private fun refreshTimeline() {
        val engine = active ?: return
        if (media?.type == "live") return
        val position = engine.positionMs()
        val duration = engine.durationMs()
        binding.durationText.text = clockMs(duration)
        binding.seekBar.durationMs = duration
        binding.seekBar.positionMs = position
        binding.seekBar.bufferedMs = (engine as? ExoEngine)?.player?.bufferedPosition ?: position
        binding.positionText.text =
            clockMs(if (controls.dragging) binding.seekBar.currentMs else position)
    }

    private fun clockMs(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        val hours = total / 3600L
        val minutes = (total % 3600L) / 60L
        val seconds = total % 60L
        return if (hours > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    /**
     * The scrims fade all the way out, so the small text sits on whatever the picture happens to
     * be. A soft dark shadow keeps it readable on grass and skin and disappears on a dark frame.
     */
    private fun applyReadabilityShadows() {
        val d = resources.displayMetrics.density
        val shadow = 0xCC000000.toInt()
        listOf(
            binding.titleText, binding.programmeText,
            binding.brightnessLabel, binding.volumeLabel,
            binding.positionText, binding.durationText
        ).forEach { text ->
            text.setShadowLayer(2.5f * d, 0f, 1f * d, shadow)
        }
    }

    private fun percentOf(value: Int, max: Int): String =
        ((value * 100f) / max.coerceAtLeast(1)).toInt().toString() + "%"

    private fun showInfo() {
        val item = media ?: return
        val engine = active?.name ?: "-"
        // Never the stream address: it carries the provider and the account.
        val line = getString(R.string.player_info_line, engine, item.title)
        val rating = if (item.subtitle?.contains("★") == true) getString(R.string.player_info_rating) else ""
        announce(if (rating.isEmpty()) line else "$line · $rating")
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

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    MainThread.post {
                        controls.onPlayingChanged(isPlaying)
                        updatePlayButton(isPlaying)
                    }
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

        override fun setPaused(paused: Boolean) {
            if (paused) player.pause() else player.play()
        }

        override fun isPaused(): Boolean = !player.playWhenReady

        override fun seekTo(ms: Long) = player.seekTo(ms.coerceAtLeast(0L))

        override fun setSpeed(speed: Float) {
            player.playbackParameters = PlaybackParameters(speed)
        }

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
        /** Long enough to read where he landed, short enough not to sit over the picture. */
        const val JUMP_INDICATOR_MS = 800L

        /** A second double tap on the same side inside this window adds one more step. */
        const val JUMP_CHAIN_MS = 650L

        private const val RAIL_BRIGHTNESS = 1
        private const val RAIL_VOLUME = 2

        /** The panel takes this much of the width: the stream keeps the rest of the screen. */
        private const val PANEL_WIDTH_FRACTION = 0.42f

        /** In and out quickly enough to feel like the same screen. */
        private const val PANEL_SLIDE_MS = 160L

        /** A chevron with nothing to step to stays visible, dimmed. */
        private const val DISABLED_ALPHA = 0.35f

        /** A full-height swipe covers this much of the rail. */
        private const val RAIL_RANGE = 1f

        private const val EXTRA_TYPE = "type"
        private const val EXTRA_ID = "id"
        private const val EXTRA_EXT = "ext"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE = "subtitle"
        private const val EXTRA_IMAGE = "image"
        private const val EXTRA_URL = "url"
        private const val EXTRA_QUEUE = "queue"
        private const val EXTRA_SERIES = "series_id"

        /** The details page asked for the beginning: the saved position is ignored, and replaced. */
        private const val EXTRA_FROM_START = "from_start"
        const val DEFAULT_BRIGHTNESS = 0.5f
        const val TICK_MS = 500L
        private const val SAVE_EVERY_MS = 5_000L

        fun start(
            context: Context,
            media: PlaybackMedia,
            queue: List<PlaybackMedia> = emptyList(),
            seriesId: String? = null,
            fromStart: Boolean = false
        ) {
            val intent = Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_TYPE, media.type)
                .putExtra(EXTRA_ID, media.id)
                .putExtra(EXTRA_EXT, media.ext)
                .putExtra(EXTRA_TITLE, media.title)
                .putExtra(EXTRA_SUBTITLE, media.subtitle)
                .putExtra(EXTRA_IMAGE, media.image)
                .putExtra(EXTRA_URL, media.url)
            if (queue.isNotEmpty()) intent.putExtra(EXTRA_QUEUE, EpisodeQueue.encode(queue))
            if (!seriesId.isNullOrBlank()) intent.putExtra(EXTRA_SERIES, seriesId)
            if (fromStart) intent.putExtra(EXTRA_FROM_START, true)
            context.startActivity(intent)
        }
    }
}
