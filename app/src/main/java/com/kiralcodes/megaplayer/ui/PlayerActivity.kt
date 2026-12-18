package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.UserDataStore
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

        val opened = readMedia()
        media = opened
        binding.titleText.text = listOfNotNull(opened.title, opened.subtitle)
            .joinToString(" · ")
        binding.backButton.setOnClickListener { finish() }

        val account = AccountStore(this).active()
        userData = account?.let { UserDataStore(this, it.id) }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val exoPlayer = ExoPlayer.Builder(this).build()
        player = exoPlayer
        binding.playerView.player = exoPlayer
        exoPlayer.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(
                    this@PlayerActivity,
                    R.string.player_error,
                    Toast.LENGTH_LONG
                ).show()
            }
        })

        val start = if (opened.type == "live") 0L else userData?.position(keyOf(opened)) ?: 0L
        exoPlayer.setMediaItem(MediaItem.fromUri(opened.url))
        if (start > 5_000L) exoPlayer.seekTo(start)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true

        saver.postDelayed(saveRunnable, SAVE_EVERY_MS)
        savePosition()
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
        private const val SAVE_EVERY_MS = 5_000L

        fun start(context: Context, media: PlaybackMedia) {
            val intent = Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_TYPE, media.type)
                .putExtra(EXTRA_ID, media.id)
                .putExtra(EXTRA_EXT, media.ext)
                .putExtra(EXTRA_TITLE, media.title)
                .putExtra(EXTRA_SUBTITLE, media.subtitle)
                .putExtra(EXTRA_IMAGE, media.image)
                .putExtra(EXTRA_URL, media.url)
            context.startActivity(intent)
        }
    }
}
