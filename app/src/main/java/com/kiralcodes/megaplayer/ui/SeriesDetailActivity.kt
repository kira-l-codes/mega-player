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
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.data.Episode
import com.kiralcodes.megaplayer.data.EpisodeTitle
import com.kiralcodes.megaplayer.data.OmdbClient
import com.kiralcodes.megaplayer.data.OmdbEpisode
import com.kiralcodes.megaplayer.data.SeriesDetail
import com.kiralcodes.megaplayer.data.TmdbIndex
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivitySeriesDetailBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One show, in the order he reads it: the wide picture, the title, the episode he is inside, the
 * season chips and that season's episodes, then the words about the show. The picture is the
 * outside source's wide one when it has any, then the panel's own, then its poster.
 */
class SeriesDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySeriesDetailBinding

    /** The backdrop's own height at rest, read once, so a collapse can always be undone. */
    private var heroFull = 0
    private lateinit var api: XtreamApi
    private lateinit var seriesId: String
    private var seriesName: String = ""
    private var cover: String? = null
    private var episodes: List<Episode> = emptyList()
    private var userData: UserDataStore? = null
    private var accountId: String = ""
    private var trailerId: String? = null
    private val castAdapter = CastAdapter()
    private val artwork by lazy { DetailArtwork(this) }

    /** The season on screen. His own season opens first; the first one when nothing was started. */
    private var selectedSeason: Int? = null
    private var resolved: Map<String, OmdbEpisode> = emptyMap()
    private val episodeAdapter = DetailEpisodeAdapter { episode -> openEpisode(episode, false) }

    /** The three pictures the hero can draw, kept apart so a late answer cannot undo an earlier one. */
    private var panelWide: String? = null
    private var poster: String? = null
    private var fanartWide: String? = null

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
        binding.episodesRecycler.adapter = episodeAdapter
        binding.castRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.castRecycler.adapter = castAdapter
        episodeAdapter.onDownload = { episode -> downloadEpisode(episode) }
        binding.resumeButton.setOnClickListener { resumeEpisode(false) }
        binding.startOverButton.setOnClickListener { resumeEpisode(true) }
        poster = cover
        paintHero()

        binding.detailScroll.setOnScrollChangeListener { _, _, _, _, _ -> updateBar() }
        binding.detailContent.setPadding(
            binding.detailContent.paddingLeft,
            binding.detailContent.paddingTop,
            binding.detailContent.paddingRight,
            ((MainActivity.BAR_HEIGHT_DP + MainActivity.BAR_MARGIN_DP + 16) *
                resources.displayMetrics.density).toInt()
        )
        binding.heroBox.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateBar() }
        load()
    }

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
        if (heroFull <= 0) return
        HeroCollapse.apply(binding.heroBox, heroFull, collapsed, listOf(binding.heroTop))
        binding.stickyBar.alpha = HeroCollapse.barAlpha(collapsed)
        binding.stickyBar.visibility =
            if (HeroCollapse.barVisible(collapsed)) View.VISIBLE else View.GONE
    }

    /** What the hero is drawing, in the order it was chosen. The capture test reads it. */
    internal fun heroArt(): String? = DetailArt.order(fanartWide, panelWide, poster)

    /** Outside picture, then the panel's wide one, then its poster, then the designed band. */
    private fun paintHero() {
        val art = DetailArt.order(fanartWide, panelWide, poster)
        if (art.isNullOrBlank()) {
            binding.cover.setImageDrawable(null)
        } else {
            binding.cover.load(art) { crossfade(true) }
        }
    }

    private fun askForWidePicture(year: String?) {
        if (!artwork.enabled || seriesName.isBlank()) return
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) {
                artwork.lookup("series", seriesName, year)
            }
            if (found.isNullOrBlank()) return@launch
            fanartWide = found
            paintHero()
        }
    }

    private fun load() {
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { api.seriesDetail(seriesId) } }
            binding.progress.visibility = View.GONE
            result.onSuccess { detail ->
                TmdbIndex(this@SeriesDetailActivity, accountId).put("series:$seriesId", detail.tmdbId)
                showPlot(detail.plot.orEmpty())
                val seasons = detail.episodes.map { it.season }.distinct().size
                binding.metaText.text = listOfNotNull(
                    detail.year,
                    seasons.takeIf { it > 0 }?.let { getString(R.string.seasons_count, num(it)) },
                    detail.genre
                ).joinToString(" · ")
                poster = detail.cover ?: cover
                if (!detail.backdrop.isNullOrBlank()) panelWide = detail.backdrop
                paintHero()
                askForWidePicture(detail.year)
                if (!detail.rating.isNullOrBlank()) {
                    binding.ratingChip.text = detail.rating
                    binding.ratingChip.visibility = View.VISIBLE
                }
                fillFacts(detail)
                trailerId = detail.youtubeTrailer
                if (seriesName.isNotBlank()) {
                    binding.trailerButton.visibility = View.VISIBLE
                    binding.trailerButton.setOnClickListener {
                        openTrailer(this@SeriesDetailActivity, seriesName, detail.year, trailerId)
                    }
                }
                val panelCast = detail.cast.orEmpty()
                if (panelCast.isNotBlank()) {
                    binding.castTitle.visibility = View.VISIBLE
                    binding.castRecycler.visibility = View.VISIBLE
                    castAdapter.submit(
                        panelCast.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                            .map { CastPerson(it, null) }
                    )
                }
                fillFromOmdb(detail)
                episodes = detail.episodes
                if (episodes.isEmpty()) {
                    binding.emptyText.text = getString(R.string.no_episodes)
                    binding.emptyText.visibility = View.VISIBLE
                }
                selectedSeason = resumeTarget()?.first?.season ?: episodes.firstOrNull()?.season
                renderSeasons()
                renderEpisodes()
                renderResume()
                fillEpisodesFromOmdb(detail)
            }.onFailure {
                binding.emptyText.text = getString(R.string.load_failed)
                binding.emptyText.visibility = View.VISIBLE
                renderResume()
            }
        }
    }

    /** The chips, one per season the panel sent, with the open one amber. */
    private fun renderSeasons() {
        val seasons = episodes.map { it.season }.distinct().sorted()
        bindSeasonChips(binding.seasonChips, seasons, selectedSeason) { season ->
            selectedSeason = season
            renderSeasons()
            renderEpisodes()
        }
    }

    /** The open season's episodes, one line each, under a header that says which season it is. */
    private fun renderEpisodes() {
        val season = selectedSeason
        val store = userData
        val list = episodes.filter { season == null || it.season == season }
        if (list.isNotEmpty() && season != null) {
            binding.episodesHeader.text = getString(R.string.season_header, num(season)) +
                " · " + getString(R.string.season_count, num(list.size))
        }
        val next = nextEpisodeId()
        val states = downloadStates()
        val rows = list.map { episode ->
            val label = EpisodeTitle.label(episode.title, episode.season, episode.number)
            val name = resolved[episode.id]?.title?.takeIf { it.isNotBlank() }
                ?: episodeName(this, label)
            val progress = store?.progress("episode:" + episode.id)
            val finished = store?.isFinished("episode:" + episode.id) == true
            val length = episodeLength(this, episode.duration)
            val meta = listOfNotNull(
                length,
                getString(R.string.in_progress).takeIf { progress != null }
            ).joinToString(" · ")
            DetailEpisodeRow(
                episode = episode,
                label = label,
                name = name,
                meta = meta,
                progress = progress,
                finished = finished,
                download = states[episode.id]
            )
        }
        episodeAdapter.submitList(rows)
        // Opening the show lands on the episode he stopped in, so he never hunts for it.
        val resume = resumeTarget()?.first ?: next
        if (resume != null && rows.any { it.episode.id == resume.id }) {
            val index = rows.indexOfFirst { it.episode.id == resume.id }
            binding.episodesRecycler.post { binding.episodesRecycler.scrollToPosition(index) }
        }
    }

    /** The episode straight after the one he stopped in, when there is one in this season. */
    private fun nextEpisodeId(): Episode? {
        val stopped = resumeTarget()?.first ?: return null
        val index = episodes.indexOfFirst { it.id == stopped.id }
        return episodes.getOrNull(index + 1)
    }

    /**
     * Where he is in the show: the exact episode, how much is left, and the way back in. With
     * nothing started the card stays away and the episode list is the way in.
     */
    private fun renderResume() {
        val target = resumeTarget()
        if (target == null) {
            binding.resumeCard.visibility = View.GONE
            return
        }
        val (episode, progress) = target
        val label = EpisodeTitle.label(episode.title, episode.season, episode.number)
        val name = resolved[episode.id]?.title?.takeIf { it.isNotBlank() }
            ?: episodeName(this, label)
        binding.resumeCard.visibility = View.VISIBLE
        binding.resumeLabel.text = getString(R.string.next_up_season, num(label.season))
        val code = getString(R.string.season_episode, num(label.season), num(label.number))
        val left = resources.getQuantityString(
            R.plurals.minutes_left,
            minutesLeft(progress),
            num(minutesLeft(progress))
        )
        // The panel's own code is the name until OMDb answers; it is never printed twice.
        binding.resumeText.text = listOfNotNull(
            code,
            name.takeIf { it.isNotBlank() && it != code },
            left
        ).joinToString(" · ")
        binding.resumeProgress.progress =
            if (progress.durationMs > 0L) (progress.fraction * 1000).toInt() else 0
        binding.resumeButton.setOnClickListener { openEpisode(episode, false) }
        binding.startOverButton.setOnClickListener { openEpisode(episode, true) }
    }

    private fun resumeEpisode(fromStart: Boolean) {
        val episode = resumeTarget()?.first ?: return
        openEpisode(episode, fromStart)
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

    /**
     * The little table: creator, genre, first air date and rating, each when it is known. The
     * episode count is not here: the panel's own total does not always match the rows it sends, and
     * the list below says exactly how many it is showing, so a second number would only disagree.
     */
    private fun fillFacts(detail: SeriesDetail) {
        val rows = listOfNotNull(
            detail.director?.takeIf { it.isNotBlank() }
                ?.let { getString(R.string.fact_creator) to it },
            detail.genre?.takeIf { it.isNotBlank() }
                ?.let { getString(R.string.fact_genre) to it },
            numericDate(detail.year)?.let { getString(R.string.fact_first_aired) to it },
            detail.rating?.takeIf { it.isNotBlank() }
                ?.let { getString(R.string.fact_rating) to it }
        )
        binding.factsTitle.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
        binding.factsBox.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
        fillFactRows(binding.factsBox, rows)
    }

    private fun showPlot(text: String) {
        if (text.isBlank()) {
            binding.plotText.visibility = View.GONE
            binding.storyTitle.visibility = View.GONE
            binding.moreToggle.visibility = View.GONE
            return
        }
        binding.plotText.text = text
        binding.plotText.applyTitleBidi(text)
        binding.plotText.visibility = View.VISIBLE
        binding.storyTitle.visibility = View.VISIBLE
        bindExpandablePlot(binding.plotText, binding.moreToggle)
    }

    /**
     * His panel sends no episode titles, air dates or plots, so they come from OMDb: the show's
     * IMDb id from a title and year, then one query per episode with the panel's own numbers.
     */
    private fun fillEpisodesFromOmdb(detail: SeriesDetail) {
        val omdb = OmdbClient(this)
        if (!omdb.enabled || seriesName.isBlank() || detail.episodes.isEmpty()) return
        lifecycleScope.launch {
            val show = withContext(Dispatchers.IO) { omdb.info("series", seriesName, detail.year) }
                ?: return@launch
            val found = LinkedHashMap<String, OmdbEpisode>()
            for (episode in detail.episodes.take(30)) {
                val one = withContext(Dispatchers.IO) {
                    omdb.episode(show.imdbId, episode.season, episode.number)
                } ?: continue
                found[episode.id] = one
                if (found.size % 4 == 0) {
                    resolved = HashMap(found)
                    renderEpisodes()
                }
            }
            if (found.isNotEmpty()) {
                resolved = found
                renderEpisodes()
                renderResume()
            }
        }
    }

    /** OMDb fills the gaps only: the panel's own words and pictures always win. */
    private fun fillFromOmdb(detail: SeriesDetail) {
        val omdb = OmdbClient(this)
        if (!omdb.enabled || seriesName.isBlank()) return
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { omdb.info("series", seriesName, null) }
                ?: return@launch
            if (binding.plotText.visibility != View.VISIBLE && !found.plot.isNullOrBlank()) {
                showPlot(found.plot)
            }
            if (binding.ratingChip.visibility != View.VISIBLE && found.rating != null) {
                binding.ratingChip.text = String.format(java.util.Locale.US, "%.1f", found.rating)
                binding.ratingChip.visibility = View.VISIBLE
            }
            if (binding.castRecycler.visibility != View.VISIBLE && found.actors.isNotEmpty()) {
                binding.castTitle.visibility = View.VISIBLE
                binding.castRecycler.visibility = View.VISIBLE
                castAdapter.submit(found.actors.map { CastPerson(it, null) })
            }
            if (poster.isNullOrBlank() && !found.poster.isNullOrBlank()) {
                poster = found.poster
                paintHero()
            }
            fillFacts(detail.copy(genre = detail.genre ?: found.genres.joinToString(", ").ifBlank { null }, director = detail.director ?: found.director))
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

    /** One control, two states: on the list, or not. */
    private fun paintFavourite(on: Boolean) {
        binding.favouriteButton.setText(if (on) R.string.in_my_list else R.string.my_list)
        binding.favouriteButton.setIconResource(
            if (on) R.drawable.ic_heart_filled else R.drawable.ic_heart
        )
        binding.favouriteButton.iconTint = android.content.res.ColorStateList.valueOf(
            getColor(if (on) R.color.accent else R.color.text)
        )
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized || episodes.isEmpty()) return
        renderEpisodes()
        renderResume()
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
        renderEpisodes()
    }

    private fun openEpisode(episode: Episode, fromStart: Boolean) {
        val index = episodes.indexOfFirst { it.id == episode.id }
        val following = if (index >= 0) episodes.drop(index + 1) else emptyList()
        PlayerActivity.start(
            this,
            mediaFor(episode),
            following.map { mediaFor(it) },
            seriesId,
            fromStart = fromStart
        )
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
