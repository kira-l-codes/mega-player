package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.SessionStore
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivitySeriesDetailBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SeriesDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySeriesDetailBinding
    private lateinit var api: XtreamApi
    private lateinit var seriesId: String
    private val episodeAdapter = EpisodeAdapter { episode -> openEpisode(episode.id, episode.containerExtension, episode.title) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        val store = SessionStore(this)
        if (!store.isLoggedIn) {
            finish()
            return
        }
        api = XtreamApi(store.server!!, store.username!!, store.password!!)
        seriesId = intent.getStringExtra(EXTRA_ID).orEmpty()

        binding = ActivitySeriesDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = true)

        binding.titleText.text = intent.getStringExtra(EXTRA_NAME).orEmpty()
        binding.backButton.setOnClickListener { finish() }
        binding.episodesRecycler.layoutManager = LinearLayoutManager(this)
        binding.episodesRecycler.adapter = episodeAdapter

        load()
    }

    private fun load() {
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { api.seriesDetail(seriesId) } }
            binding.progress.visibility = View.GONE
            result.onSuccess { detail ->
                val context = this@SeriesDetailActivity
                if (!detail.plot.isNullOrBlank()) {
                    binding.plotText.text = detail.plot
                } else {
                    binding.plotText.visibility = View.GONE
                }
                binding.metaText.text = listOfNotNull(
                    detail.genre,
                    detail.year,
                    detail.rating?.let { "★ $it" },
                    detail.episodes.size.takeIf { it > 0 }
                        ?.let { context.getString(R.string.episodes) + ": $it" }
                ).joinToString(" · ")

                val cover = detail.cover ?: intent.getStringExtra(EXTRA_COVER)
                if (!cover.isNullOrBlank()) {
                    binding.cover.load(cover) {
                        crossfade(true)
                        placeholder(R.drawable.ic_play)
                        error(R.drawable.ic_play)
                    }
                } else {
                    binding.cover.setImageResource(R.drawable.ic_play)
                }

                episodeAdapter.submitList(detail.episodes)
                if (detail.episodes.isEmpty()) {
                    binding.emptyText.text = context.getString(R.string.no_episodes)
                    binding.emptyText.visibility = View.VISIBLE
                }
            }.onFailure {
                binding.emptyText.text = getString(R.string.load_failed)
                binding.emptyText.visibility = View.VISIBLE
            }
        }
    }

    private fun openEpisode(id: String, extension: String, title: String) {
        PlayerActivity.start(this, title, api.episodeUrl(id, extension))
    }

    companion object {
        private const val EXTRA_ID = "series_id"
        private const val EXTRA_NAME = "series_name"
        private const val EXTRA_COVER = "series_cover"

        fun start(context: Context, seriesId: String, name: String, cover: String? = null) {
            val intent = Intent(context, SeriesDetailActivity::class.java)
                .putExtra(EXTRA_ID, seriesId)
                .putExtra(EXTRA_NAME, name)
                .putExtra(EXTRA_COVER, cover)
            context.startActivity(intent)
        }
    }
}
