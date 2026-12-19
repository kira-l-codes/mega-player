package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.content.Intent
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.util.Rational
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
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
        if (!direct.isNullOrBlank()) {
            return media.copy(url = direct)
        }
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
 * Plays a channel, a movie or an episode, and remembers where it stopped.
 *
 * The position is written to the active account's own store while it plays, so Continue watching
 * can reopen the title at the same second and another account never sees this one's progress.
 */
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private var player: ExoPlayer? = null
    private var userData: UserDataStore? = null
    private var media: PlaybackMedia? = null
    private var source: MovieSource? = null
    private var correctedOnce = false
    private var pendingStartMs = 0L
    private lateinit var settings: PlayerSettings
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
        binding.titleText.text = listOfNotNull(opened.title, opened.subtitle)
            .joinToString(" · ")
        binding.backButton.setOnClickListener { finish() }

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

        // Every extractor ExoPlayer has (mkv, mp4, ts, avi) plus the FFmpeg audio decoders, so an
        // AC3 or DTS track inside an mkv or a live mpeg-ts channel still has sound. A hardware
        // decoder that refuses a stream falls back to software instead of failing the stream.
        val renderers = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        val exoPlayer = ExoPlayer.Builder(this, renderers).build()
        player = exoPlayer
        binding.playerView.player = exoPlayer
        exoPlayer.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                onFailure(error)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) onEnded()
            }
        })

        binding.retryButton.setOnClickListener {
            binding.errorPanel.visibility = View.GONE
            prepare(opened)
        }

        val start = if (opened.type == "live") 0L else userData?.position(keyOf(opened)) ?: 0L
        if (start > 5_000L) pendingStartMs = start
        prepare(opened)
        saver.postDelayed(saveRunnable, SAVE_EVERY_MS)
        savePosition()
    }

    private fun prepare(item: PlaybackMedia) {
        val exo = player ?: return
        exo.setMediaItem(MediaItem.fromUri(item.url))
        if (pendingStartMs > 5_000L) {
            exo.seekTo(pendingStartMs)
            pendingStartMs = 0L
        }
        exo.prepare()
        exo.playWhenReady = true
    }

    /**
     * A movie that will not open gets one more try with the address the panel itself reports; if
     * that changes nothing, the screen says what happened and offers another player.
     */
    private fun onFailure(error: PlaybackException) {
        val opened = media ?: return
        val resolver = source
        if (opened.type == "movie" && !correctedOnce && resolver != null) {
            correctedOnce = true
            lifecycleScope.launch {
                val fixed = resolver.resolve(opened)
                if (fixed != null && fixed.url != opened.url) {
                    media = fixed
                    rememberExtension(fixed)
                    prepare(fixed)
                } else {
                    showFailure(classifyPlaybackError(error), opened)
                }
            }
            return
        }
        showFailure(classifyPlaybackError(error), opened)
    }

    /** Finishing an episode rolls into the next one at 00:00 when the account asked for that. */
    private fun onEnded() {
        if (!settings.autoPlayNext) return
        val next = queue.removeFirstOrNull() ?: return
        savePosition()
        correctedOnce = false
        pendingStartMs = 0L
        media = next
        binding.titleText.text = listOfNotNull(next.title, next.subtitle).joinToString(" · ")
        binding.errorPanel.visibility = View.GONE
        prepare(next)
    }

    /** Picture-in-picture when the account leaves the player, if that is switched on. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!::settings.isInitialized || !settings.pictureInPicture) return
        runCatching {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
            )
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        binding.topBar.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        if (isInPictureInPictureMode) binding.errorPanel.visibility = View.GONE
    }

    /** Keeps the corrected address, so Continue watching opens it right next time. */
    private fun rememberExtension(fixed: PlaybackMedia) {
        val store = userData ?: return
        val existing = store.recents().firstOrNull { it.key == keyOf(fixed) } ?: return
        store.touch(existing.copy(ext = fixed.ext))
    }

    private fun showFailure(reason: PlaybackFailure, item: PlaybackMedia) {
        binding.errorText.text = getString(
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

    override fun onPause() {
        savePosition()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        savePosition()
        player?.pause()
    }

    override fun onDestroy() {
        saver.removeCallbacks(saveRunnable)
        savePosition()
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun keyOf(media: PlaybackMedia): String = media.type + ":" + media.id

    private fun savePosition() {
        val exo = player ?: return
        val store = userData ?: return
        val opened = media ?: return
        val live = opened.type == "live"
        val position = if (live) 0L else exo.currentPosition.coerceAtLeast(0L)
        val duration = if (live) 0L else exo.duration.coerceAtLeast(0L)
        store.touch(
            Recent(
                key = keyOf(opened),
                type = opened.type,
                id = opened.id,
                title = opened.title,
                subtitle = opened.subtitle,
                image = opened.image,
                ext = opened.ext,
                positionMs = position,
                durationMs = duration,
                updatedAt = System.currentTimeMillis()
            )
        )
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
