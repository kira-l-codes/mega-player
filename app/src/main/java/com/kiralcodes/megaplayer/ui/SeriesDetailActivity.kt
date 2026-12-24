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
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.data.Episode
import com.kiralcodes.megaplayer.data.OmdbClient
import com.kiralcodes.megaplayer.data.EpisodeTitle
import com.kiralcodes.megaplayer.data.TmdbIndex
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivitySeriesDetailBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SeriesDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySeriesDetailBinding
    private lateinit var api: XtreamApi
    private lateinit var seriesId: String
    private var seriesName: String = ""
    private var cover: String? = null
    private var episodes: List<Episode> = emptyList()
    private var userData: UserDataStore? = null
    private var accountId: String = ""
    private var trailerId: String? = null
    private val castAdapter = CastAdapter()

    /** The seasons he has opened. The one holding his episode starts open; the rest start closed. */
    private val openSeasons = linkedSetOf<Int>()
    private val episodeAdapter = EpisodeAdapter(
        onClick = { episode -> openEpisode(episode) },
        onToggleSeason = { season -> toggleSeason(season) },
        onDownload = { episode -> downloadEpisode(episode) }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        val account = AccountStore(this).active()
        if (account == null) {
            finish()
            return
        }
        api = XtreamApi(account.server, account.username, account.password)
        accountId = account.id
        userData = UserDataStore(this, account.id)
        seriesId = intent.getStringExtra(EXTRA_ID).orEmpty()
        seriesName = intent.getStringExtra(EXTRA_NAME).orEmpty()
        cover = intent.getStringExtra(EXTRA_COVER)

        binding = ActivitySeriesDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.heroTop.applySystemBarInsets(includeTop = true, includeBottom = false)
        binding.stickyBar.applySystemBarInsets(includeTop = true, includeBottom = false)
        binding.stickyBack.setOnClickListener { finish() }
        // The backdrop stays still while he scrolls: a collapse that changes its height inside a
        // scroll pass relaid the screen out mid-gesture. It comes back once it is rebuilt.

        binding.episodesRecycler.applySystemBarInsets(includeTop = false, includeBottom = true)

        binding.titleText.text = seriesName
        binding.titleText.applyTitleBidi(seriesName)
        binding.stickyTitle.text = seriesName
        binding.stickyTitle.applyTitleBidi(seriesName)
        binding.backButton.setOnClickListener { finish() }
        userData?.let { store ->
            paintFavourite(store.isFavourite("series:$seriesId"))
            binding.favouriteButton.setOnClickListener {
                store.toggleFavourite("series:$seriesId")
                paintFavourite(store.isFavourite("series:$seriesId"))
            }
        }
        binding.episodesRecycler.layoutManager = LinearLayoutManager(this)
        binding.castRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.castRecycler.adapter = castAdapter
        binding.episodesRecycler.adapter = episodeAdapter

        // The whole page scrolls as one now, backdrop included, so the bar is decided by where the
        // backdrop actually is rather than by a collapse of its own.
        binding.detailScroll.setOnScrollChangeListener { _, _, _, _, _ -> updateBar() }
        // The navigation floats over this page too, so the last row has room to clear it.
        binding.detailContent.setPadding(
            binding.detailContent.paddingLeft,
            binding.detailContent.paddingTop,
            binding.detailContent.paddingRight,
            ((MainActivity.BAR_HEIGHT_DP + MainActivity.BAR_MARGIN_DP + 16) *
                resources.displayMetrics.density).toInt()
        )
        // The first call happens before the page has been measured, when the backdrop's bottom is
        // still zero; this one settles it as soon as there is a real position to read.
        binding.heroBox.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateBar() }

        load()
    }

    private var heroFull = 0

    /** The bar is up exactly while the backdrop's bottom is above the top of the page. */
    internal fun updateBar() {
        val gone = binding.heroBox.bottom - binding.detailScroll.scrollY <= 0
        binding.stickyBar.alpha = if (gone) 1f else 0f
        binding.stickyBar.visibility = if (gone) View.VISIBLE else View.GONE
    }

    /** The one place this screen's backdrop and its bar are decided. */
    internal fun applyHeroCollapse(fraction: Float) {
        if (heroFull <= 0) heroFull = binding.heroBox.height
        val collapsed = fraction.coerceIn(0f, 1f)
        HeroCollapse.apply(binding.heroBox, heroFull, collapsed, listOf(binding.heroTop))
        binding.stickyBar.alpha = HeroCollapse.barAlpha(collapsed)
        binding.stickyBar.visibility =
            if (HeroCollapse.barVisible(collapsed)) View.VISIBLE else View.GONE
    }

    private fun load() {
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { api.seriesDetail(seriesId) } }
            binding.progress.visibility = View.GONE
            result.onSuccess { detail ->
                TmdbIndex(this@SeriesDetailActivity, accountId)
                    .put("series:$seriesId", detail.tmdbId)
                val context = this@SeriesDetailActivity
                if (!detail.plot.isNullOrBlank()) {
                    binding.plotText.text = detail.plot
                } else {
                    binding.plotText.visibility = View.GONE
                    binding.storyTitle.visibility = View.GONE
                }
                binding.metaText.text = listOfNotNull(
                    detail.year,
                    detail.genre,
                    detail.episodes.size.takeIf { it > 0 }
                        ?.let { context.getString(R.string.episodes) + ": " + num(it) }
                ).joinToString(" · ")

                val poster = detail.cover ?: cover
                episodeAdapter.fallbackCover = poster
                if (!poster.isNullOrBlank()) {
                    binding.cover.load(poster) {
                        crossfade(true)
                        placeholder(R.drawable.ic_play)
                        error(R.drawable.ic_play)
                    }
                } else {
                    binding.cover.setImageResource(R.drawable.ic_play)
                }

                if (!detail.rating.isNullOrBlank()) {
                    binding.ratingChip.text = detail.rating
                    binding.ratingChip.visibility = View.VISIBLE
                }
                fillFacts(detail.genre, detail.year, detail.rating)
                trailerId = detail.youtubeTrailer
                if (seriesName.isNotBlank()) {
                    binding.trailerButton.visibility = View.VISIBLE
                    binding.trailerButton.setOnClickListener {
                        openTrailer(this@SeriesDetailActivity, seriesName, detail.year, trailerId)
                    }
                }
                // The panel sends the show's own cast: show it, no outside source needed.
                val panelCast = detail.cast.orEmpty()
                if (panelCast.isNotBlank() && castAdapter.itemCount == 0) {
                    binding.castTitle.visibility = View.VISIBLE
                    binding.castRecycler.visibility = View.VISIBLE
                    castAdapter.submit(
                        panelCast.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                            .map { CastPerson(it, null) }
                    )
                }
                fillFromOmdb()
                episodes = detail.episodes
                fillFacts(
                    genre = detail.genre,
                    year = detail.year,
                    rating = detail.rating,
                    director = detail.director,
                    writer = null
                )
                if (openSeasons.isEmpty()) {
                    val resume = resumeTarget()
                    val season = resume?.first?.season ?: detail.episodes.firstOrNull()?.season
                    if (season != null) openSeasons.add(season)
                }
                renderEpisodes()
                renderResume()
                fillEpisodesFromOmdb(detail)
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

    /**
     * His panel sends no episode titles, air dates or plots, so they come from OMDb: the show's
     * IMDb id from a title and year, then one query per episode with the panel's own numbers.
     * With no key nothing happens, and the rows keep their code, length and backdrop.
     */
    private fun fillEpisodesFromOmdb(detail: com.kiralcodes.megaplayer.data.SeriesDetail) {
        val omdb = OmdbClient(this)
        if (!omdb.enabled || seriesName.isBlank() || detail.episodes.isEmpty()) return
        lifecycleScope.launch {
            val show = withContext(Dispatchers.IO) { omdb.info("series", seriesName, detail.year) }
                ?: return@launch
            val found = LinkedHashMap<String, com.kiralcodes.megaplayer.data.OmdbEpisode>()
            for (episode in detail.episodes.take(30)) {
                val one = withContext(Dispatchers.IO) {
                    omdb.episode(show.imdbId, episode.season, episode.number)
                } ?: continue
                found[episode.id] = one
                if (found.size % 4 == 0) episodeAdapter.resolved = HashMap(found)
            }
            if (found.isNotEmpty()) episodeAdapter.resolved = found
        }
    }

    /** The little table: year, genre, rating, episodes, each only when it is known. */
    private fun fillFacts(
        genre: String?,
        year: String?,
        rating: String?,
        director: String? = null,
        writer: String? = null
    ) {
        val rows = listOfNotNull(
            numericDate(year)?.let { getString(R.string.fact_released) to it },
            genre?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_genre) to it },
            director?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_director) to it },
            writer?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_writer) to it },
            rating?.takeIf { it.isNotBlank() && binding.ratingChip.visibility != View.VISIBLE }
                ?.let { getString(R.string.fact_rating) to it },
            episodes.size.takeIf { it > 0 }?.let { getString(R.string.episodes) to num(it).toString() }
        )
        if (rows.isEmpty()) return
        binding.factsTitle.visibility = View.VISIBLE
        binding.factsBox.visibility = View.VISIBLE
        binding.factsBox.removeAllViews()
        rows.forEach { (label, value) ->
            val row = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                layoutDirection = resources.configuration.layoutDirection
                setPadding(0, dp(5), 0, dp(5))
            }
            val name = android.widget.TextView(this).apply {
                text = label
                setTextColor(getColor(R.color.text_dim))
                textSize = 12f
            }
            val number = android.widget.TextView(this).apply {
                text = value
                textDirection = android.view.View.TEXT_DIRECTION_LTR
                setTextColor(getColor(R.color.text))
                textSize = 12f
                gravity = android.view.Gravity.END
            }
            row.addView(name, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(number, android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT))
            binding.factsBox.addView(row)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** OMDb fills the gaps only: the panel's own words and pictures always win. */
    private fun fillFromOmdb() {
        val omdb = OmdbClient(this)
        if (!omdb.enabled || seriesName.isBlank()) return
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { omdb.info("series", seriesName, null) }
                ?: return@launch
            if (binding.plotText.visibility != View.VISIBLE && !found.plot.isNullOrBlank()) {
                binding.plotText.text = found.plot
                binding.plotText.visibility = View.VISIBLE
            }
            if (binding.ratingChip.visibility != View.VISIBLE && found.rating != null) {
                binding.ratingChip.text = String.format(java.util.Locale.US, "%.1f", found.rating)
                binding.ratingChip.visibility = View.VISIBLE
            }
            if (found.actors.isNotEmpty()) {
                binding.castTitle.visibility = View.VISIBLE
                binding.castRecycler.visibility = View.VISIBLE
                castAdapter.submit(found.actors.map { CastPerson(it, null) })
            }
            fillFacts(
                genre = found.genres.joinToString(", ").ifBlank { null },
                year = found.year,
                rating = null,
                director = found.director,
                writer = found.writers.joinToString(", ").ifBlank { null }
            )
            if (binding.metaText.text.isNullOrBlank()) {
                val line = listOfNotNull(
                    numericDate(found.year)?.takeLast(4),
                    found.genres.joinToString(", ").ifBlank { null }
                )
                if (line.isNotEmpty()) {
                    binding.metaText.text = line.joinToString(" · ")
                    binding.metaText.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun paintFavourite(on: Boolean) {
        binding.favouriteButton.setIconResource(
            if (on) R.drawable.ic_heart_filled else R.drawable.ic_heart
        )
        binding.favouriteButton.iconTint = android.content.res.ColorStateList.valueOf(
            getColor(if (on) R.color.accent else R.color.text)
        )
    }

    private fun renderEpisodes() {
        val store = userData
        val resume = resumeTarget()?.first
        val after = resume?.let { stopped ->
            episodes.getOrNull(episodes.indexOfFirst { it.id == stopped.id } + 1)
        }
        val rows = episodeRows(
            episodes = episodes,
            open = openSeasons,
            progress = { episode -> store?.progress("episode:" + episode.id) },
            finished = { episode -> store?.isFinished("episode:" + episode.id) == true },
            next = { episode -> after != null && episode.id == after.id }
        )
        episodeAdapter.downloadStates = downloadStates()
        episodeAdapter.submitList(rows)
        // Opening the show lands on the episode he stopped in, so he never hunts for it.
        if (resume != null) {
            val index = rows.indexOfFirst { it is EpisodeRow.Item && it.episode.id == resume.id }
            if (index >= 0) {
                binding.episodesRecycler.post { binding.episodesRecycler.scrollToPosition(index) }
            }
        }
    }

    private fun toggleSeason(season: Int) {
        if (!openSeasons.remove(season)) openSeasons.add(season)
        renderEpisodes()
    }

    /**
     * The one control at the top of the page: the episode he stopped in, with how much is left, so
     * getting back takes one tap instead of hunting for the row. Nothing shows when he has not
     * started the show yet.
     */
    private fun renderResume() {
        val target = resumeTarget()
        if (target == null) {
            binding.resumeButton.visibility = View.GONE
            return
        }
        val (episode, progress) = target
        val label = EpisodeTitle.label(episode.title, episode.season, episode.number)
        binding.resumeButton.text = getString(
            R.string.resume_episode,
            getString(R.string.season_episode, num(label.season), num(label.number)),
            resources.getQuantityString(
                R.plurals.minutes_left,
                minutesLeft(progress),
                num(minutesLeft(progress))
            )
        )
        binding.resumeButton.setOnClickListener { openEpisode(episode) }
        binding.resumeButton.visibility = View.VISIBLE
    }

    /** The episode of this show he watched last and has not finished, with where he stopped. */
    private fun resumeTarget(): Pair<Episode, UserDataStore.Progress>? {
        val store = userData ?: return null
        val watched = store.recents()
            .filter { it.type == "episode" }
            .sortedByDescending { it.updatedAt }
        for (recent in watched) {
            val episode = episodes.firstOrNull { it.id == recent.id } ?: continue
            val progress = store.progress("episode:" + episode.id) ?: continue
            return episode to progress
        }
        return null
    }

    override fun onResume() {
        super.onResume()
        // Back from the Downloads screen, each row already shows what happened to its episode.
        if (::binding.isInitialized) episodeAdapter.downloadStates = downloadStates()
    }

    /** What each episode of this show has on the phone right now. */
    private fun downloadStates(): Map<String, DownloadState> {
        val store = DownloadStore(this, accountId)
        val states = LinkedHashMap<String, DownloadState>()
        for (episode in episodes) {
            store.find("episode:" + episode.id)?.let { states[episode.id] = it.state }
        }
        return states
    }

    /** One episode at a time: the same stream the player would open, kept on the phone instead. */
    private fun downloadEpisode(episode: Episode) {
        val ext = episode.containerExtension.ifBlank { "mp4" }
        val label = EpisodeTitle.label(episode.title, episode.season, episode.number)
        DownloadActions.start(
            this,
            DownloadStore(this, accountId),
            Download(
                key = "episode:" + episode.id,
                kind = "episode",
                id = episode.id,
                title = seriesName.ifBlank { episode.title },
                subtitle = getString(
                    R.string.season_episode,
                    num(label.season),
                    num(label.number)
                ),
                image = episode.image ?: cover,
                url = api.episodeUrl(episode.id, ext),
                ext = ext,
                seriesId = seriesId
            )
        )
        episodeAdapter.downloadStates = downloadStates()
    }

    private fun openEpisode(episode: Episode) {
        val index = episodes.indexOfFirst { it.id == episode.id }
        val following = if (index >= 0) episodes.drop(index + 1) else emptyList()
        PlayerActivity.start(this, mediaFor(episode), following.map { mediaFor(it) }, seriesId)
    }

    private fun mediaFor(episode: Episode): PlaybackMedia = PlaybackMedia(
        type = "episode",
        id = episode.id,
        ext = episode.containerExtension,
        title = seriesName.ifBlank { episode.title },
        subtitle = EpisodeTitle
            .label(episode.title, episode.season, episode.number)
            .let { getString(R.string.season_episode, num(it.season), num(it.number)) },
        image = cover,
        url = api.episodeUrl(episode.id, episode.containerExtension)
    )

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
