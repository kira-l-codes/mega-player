package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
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
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.data.OmdbClient
import com.kiralcodes.megaplayer.data.OmdbInfo
import com.kiralcodes.megaplayer.data.TmdbIndex
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.VodInfo
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityMovieDetailBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One film, in the order he reads it: the wide picture, the title, where he stopped, what he can do,
 * what it is about, who is in it, the facts, and the other films beside it. The picture is the
 * outside source's wide one when it has any, then the panel's own, then its poster.
 */
class MovieDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMovieDetailBinding

    /** The backdrop's own height at rest, read once, so a collapse can always be undone. */
    private var heroFull = 0
    private lateinit var userData: UserDataStore
    private var movieId = ""
    private var movieTitle = ""
    private var movieImage: String? = null
    private var movieMeta: String? = null
    private var movieCategory: String? = null
    private var extension: String? = null
    private var accountId: String = ""
    private var omdbInfo: OmdbInfo? = null
    private var trailerId: String? = null
    private val castAdapter = CastAdapter()
    private val artwork by lazy { DetailArtwork(this) }

    /** The three pictures the hero can draw, kept apart so a late answer cannot undo an earlier one. */
    private var panelWide: String? = null
    private var poster: String? = null
    private var fanartWide: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        binding = ActivityMovieDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.heroTop.applySystemBarInsets(includeTop = true, includeBottom = false)
        binding.stickyBar.applySystemBarInsets(includeTop = true, includeBottom = false)
        binding.stickyBack.setOnClickListener { finish() }

        val account = AccountStore(this).active()
        if (account == null) {
            finish()
            return
        }
        accountId = account.id
        userData = UserDataStore(this, account.id)
        val api = XtreamApi(account.server, account.username, account.password)

        movieId = intent.getStringExtra(EXTRA_ID).orEmpty()
        movieTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        movieImage = intent.getStringExtra(EXTRA_IMAGE)
        movieMeta = intent.getStringExtra(EXTRA_META)
        movieCategory = intent.getStringExtra(EXTRA_CATEGORY)
        extension = intent.getStringExtra(EXTRA_EXT)?.takeIf { it.isNotBlank() }

        binding.backButton.setOnClickListener { finish() }
        binding.titleText.text = movieTitle
        binding.titleText.applyTitleBidi(movieTitle)
        binding.stickyTitle.text = movieTitle
        binding.stickyTitle.applyTitleBidi(movieTitle)
        binding.metaText.text = movieMeta.orEmpty()
        binding.metaText.visibility = if (movieMeta.isNullOrBlank()) View.GONE else View.VISIBLE
        poster = movieImage
        paintHero()

        val key = "movie:$movieId"
        paintFavourite(userData.isFavourite(key))
        binding.favouriteButton.setOnClickListener {
            userData.toggleFavourite(key)
            paintFavourite(userData.isFavourite(key))
        }

        binding.playButton.setOnClickListener { play(api, fromStart = false) }
        binding.playPill.setOnClickListener { play(api, fromStart = false) }
        binding.startOverButton.setOnClickListener { play(api, fromStart = true) }
        binding.downloadButton.setOnClickListener { download(api) }
        paintDownload()
        binding.castRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.castRecycler.adapter = castAdapter
        showTrailer()

        loadInfo(api)
        loadMore(account)

        // The bar belongs to the page, not to a collapse: it takes the top the moment the backdrop's
        // own bottom edge leaves it, exactly as the home page's does.
        binding.detailScroll.setOnScrollChangeListener { _, _, _, _, _ -> updateBar() }
        // The navigation floats over this page too, so the last row has room to clear it.
        val barSpace = ((MainActivity.BAR_HEIGHT_DP + MainActivity.BAR_MARGIN_DP + 16) *
            resources.displayMetrics.density).toInt()
        binding.detailRoot.setPadding(
            binding.detailRoot.paddingLeft,
            binding.detailRoot.paddingTop,
            binding.detailRoot.paddingRight,
            barSpace + (18 * resources.displayMetrics.density).toInt()
        )
        binding.heroBox.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateBar() }
        updateBar()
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
            binding.hero.setImageDrawable(null)
        } else {
            binding.hero.load(art) { crossfade(true) }
        }
    }

    /**
     * The outside source is asked once per page, after the panel has answered, so the year is known.
     * The panel's own picture is on screen meanwhile, and stays if the answer is nothing.
     */
    private fun askForWidePicture(year: String?) {
        if (!artwork.enabled || movieTitle.isBlank()) return
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) {
                artwork.lookup("movie", movieTitle, year)
            }
            if (found.isNullOrBlank()) return@launch
            fanartWide = found
            paintHero()
        }
    }

    private fun showRating(raw: String?) {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) return
        binding.ratingChip.text = value
        binding.ratingChip.visibility = View.VISIBLE
        val parts = movieMeta.orEmpty().split(" · ")
        val kept = parts.filter { it.trim() != value }
        if (kept.size != parts.size && kept.isNotEmpty()) {
            binding.metaText.text = kept.joinToString(" · ")
        }
    }

    /** The little table: release, runtime, genre, country, director, writer, each when it is known. */
    private fun fillFacts(
        released: String?,
        runtime: String?,
        genre: String?,
        country: String?,
        rating: String?,
        director: String? = null,
        writer: String? = null
    ) {
        val rows = listOfNotNull(
            director?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_director) to it },
            genre?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_genre) to it },
            country?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_country) to it },
            runtimeLabel(this, runtime)?.let { getString(R.string.fact_runtime) to it },
            numericDate(released)?.let { getString(R.string.fact_released) to it },
            writer?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_writer) to it },
            rating?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_rating) to it }
        )
        binding.factsTitle.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
        binding.factsBox.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
        fillFactRows(binding.factsBox, rows)
    }

    /**
     * Where he stopped, when there is a position worth going back to: how much he watched, how much
     * is left, and the bar in between. With nothing to resume the card goes and the amber Play takes
     * its place, so there is always exactly one primary control.
     */
    private fun renderResume(durationRaw: String? = null) {
        val progress = userData.progress("movie:$movieId")
        if (progress == null) {
            binding.resumeCard.visibility = View.GONE
            binding.playPill.visibility = View.VISIBLE
            return
        }
        binding.resumeCard.visibility = View.VISIBLE
        binding.playPill.visibility = View.GONE
        binding.resumeLabel.setText(R.string.you_stopped_here)
        val watched = (progress.positionMs / 60_000L).toInt().coerceAtLeast(1)
        val watchedText = getString(R.string.minutes_short, num(watched))
        val durationMs = if (progress.durationMs > 0L) {
            progress.durationMs
        } else {
            durationFrom(durationRaw)
        }
        val leftText = if (durationMs > 0L) {
            val left = ((durationMs - progress.positionMs).coerceAtLeast(0L) / 60_000L).toInt()
            getString(R.string.minutes_short, num(left.coerceAtLeast(0)))
        } else {
            null
        }
        binding.resumeText.text = if (leftText == null) {
            watchedText
        } else {
            getString(R.string.watched_and_left, watchedText, leftText)
        }
        binding.resumeProgress.progress =
            if (durationMs > 0L) (progress.positionMs.toFloat() / durationMs * 1000).toInt() else 0
    }

    /** The panel's own running time, when the player never wrote one down. */
    private fun durationFrom(raw: String?): Long {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return 0L
        if (text.contains(':')) {
            val parts = text.split(':').mapNotNull { it.trim().toIntOrNull() }
            if (parts.size >= 2) return (parts[0] * 60L + parts[1]) * 60_000L
        }
        val hours = Regex("(\\d+)\\s*h").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val minutes = Regex("(\\d+)\\s*m").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return (hours * 60L + minutes) * 60_000L
    }

    /**
     * OMDb fills the gaps only: the panel wins wherever it has something. A missing poster, plot,
     * rating, genre, runtime or director comes from OMDb, and an English OMDb plot never replaces
     * the panel's own words.
     */
    private fun fillFromOmdb(panel: VodInfo?) {
        val omdb = OmdbClient(this)
        if (!omdb.enabled) return
        val year = panel?.releaseDate?.take(4) ?: movieMeta?.take(4)
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { omdb.info("movie", movieTitle, year) }
                ?: return@launch
            omdbInfo = found
            if (binding.plotText.visibility != View.VISIBLE && !found.plot.isNullOrBlank()) {
                showPlot(found.plot)
            }
            if (binding.ratingChip.visibility != View.VISIBLE) {
                showRating(found.rating?.let { String.format(java.util.Locale.US, "%.1f", it) })
            }
            if (poster.isNullOrBlank() && !found.poster.isNullOrBlank()) {
                poster = found.poster
                paintHero()
            }
            if (binding.castRecycler.visibility != View.VISIBLE && found.actors.isNotEmpty()) {
                binding.castTitle.visibility = View.VISIBLE
                binding.castRecycler.visibility = View.VISIBLE
                castAdapter.submit(found.actors.map { CastPerson(it, null) })
            }
            fillFacts(
                released = found.released,
                runtime = found.runtime,
                genre = found.genres.joinToString(", ").ifBlank { null },
                country = found.country,
                rating = found.rating?.let { String.format(java.util.Locale.US, "%.1f", it) },
                director = found.director,
                writer = found.writers.joinToString(", ").ifBlank { null }
            )
            if (binding.metaText.text.isNullOrBlank()) {
                val line = listOfNotNull(
                    numericDate(found.year)?.takeLast(4),
                    runtimeLabel(this@MovieDetailActivity, found.runtime),
                    found.genres.joinToString(", ").ifBlank { null }
                )
                if (line.isNotEmpty()) {
                    binding.metaText.text = line.joinToString(" · ")
                    binding.metaText.visibility = View.VISIBLE
                }
            }
            renderResume(panel?.duration)
            showTrailer()
        }
    }

    /** The plot, with its More control when it runs past four lines. */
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

    /** The trailer is offered only when there is a title to search for. */
    private fun showTrailer() {
        if (movieTitle.isBlank()) {
            binding.trailerButton.visibility = View.GONE
            return
        }
        binding.trailerButton.visibility = View.VISIBLE
        binding.trailerButton.setOnClickListener {
            openTrailer(this, movieTitle, movieMeta?.take(4), trailerId)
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
        if (!::binding.isInitialized) return
        // Coming back from the player or the Downloads screen, both controls say what happened.
        paintDownload()
        renderResume(null)
    }

    /** The download control says what has happened to this film: here, on its way, or neither. */
    private fun paintDownload() {
        val state = DownloadStore(this, accountId).find("movie:$movieId")?.state
        val arrived = state == DownloadState.DONE
        val moving = state == DownloadState.RUNNING || state == DownloadState.QUEUED
        binding.downloadButton.setText(
            if (arrived) R.string.download_state_downloaded else R.string.download_action
        )
        binding.downloadButton.setIconResource(
            if (arrived) R.drawable.ic_check else R.drawable.ic_download
        )
        binding.downloadButton.iconTint = android.content.res.ColorStateList.valueOf(
            getColor(if (arrived || moving) R.color.accent else R.color.text)
        )
    }

    /** The same stream the player opens, kept on the phone so it plays with no network. */
    private fun download(api: XtreamApi) {
        val ext = extension?.takeIf { it.isNotBlank() } ?: "mp4"
        DownloadActions.start(
            this,
            DownloadStore(this, accountId),
            Download(
                key = "movie:$movieId",
                kind = "movie",
                id = movieId,
                title = movieTitle,
                subtitle = movieMeta,
                image = movieImage,
                url = api.movieUrl(movieId, ext),
                ext = ext
            )
        )
        paintDownload()
    }

    private fun play(api: XtreamApi, fromStart: Boolean) {
        val ext = extension?.takeIf { it.isNotBlank() } ?: "mp4"
        PlayerActivity.start(
            this,
            PlaybackMedia(
                type = "movie",
                id = movieId,
                ext = ext,
                title = movieTitle,
                subtitle = movieMeta,
                image = movieImage,
                url = api.movieUrl(movieId, ext)
            ),
            fromStart = fromStart
        )
    }

    private fun loadInfo(api: XtreamApi) {
        lifecycleScope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching { api.vodInfo(movieId) }.getOrNull()
            }
            TmdbIndex(this@MovieDetailActivity, accountId).put("movie:$movieId", info?.tmdbId)
            binding.progress.visibility = View.GONE
            if (info == null) {
                binding.plotText.visibility = View.GONE
                binding.storyTitle.visibility = View.GONE
                renderResume(null)
                return@launch
            }
            if (extension.isNullOrBlank()) {
                extension = info.containerExtension?.takeIf { it.isNotBlank() }
            }
            trailerId = info.youtubeTrailer
            showTrailer()
            showPlot(info.plot.orEmpty())
            val cast = info.cast.orEmpty()
            if (cast.isNotBlank()) {
                binding.castTitle.visibility = View.VISIBLE
                binding.castRecycler.visibility = View.VISIBLE
                castAdapter.submit(
                    cast.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        .map { CastPerson(it, null) }
                )
            }
            if (!info.rating.isNullOrBlank()) showRating(info.rating)
            fillFacts(
                released = info.releaseDate,
                runtime = info.duration,
                genre = info.genre,
                country = null,
                rating = info.rating,
                director = info.director
            )
            if (!info.backdrop.isNullOrBlank()) {
                panelWide = info.backdrop
                paintHero()
            }
            renderResume(info.duration)
            askForWidePicture(numericDate(info.releaseDate)?.takeLast(4) ?: movieMeta?.take(4))
            fillFromOmdb(info)
            val line = listOfNotNull(
                numericDate(info.releaseDate)?.takeLast(4),
                runtimeLabel(this@MovieDetailActivity, info.duration),
                info.genre?.takeIf { it.isNotBlank() }
            )
            if (line.isNotEmpty()) {
                binding.metaText.text = line.joinToString(" · ")
                binding.metaText.visibility = View.VISIBLE
            }
        }
    }

    /** The other movies in the same category, from the catalogue already on the phone. */
    private fun loadMore(account: com.kiralcodes.megaplayer.data.Account) {
        val store = CatalogueStore(this)
        val key = store.accountKey(account.server, account.username)
        val cached = runCatching { store.load(key, "movies") }.getOrNull() ?: return
        val siblings = cached.items
            .filter { it.id != movieId }
            .filter { movieCategory.isNullOrBlank() || it.categoryId == movieCategory }
            .take(14)
            .map { item ->
                PosterItem(
                    id = item.id,
                    title = item.name,
                    image = item.image,
                    subtitle = null,
                    isSeries = false,
                    categoryId = item.categoryId,
                    ext = item.container ?: "mp4"
                )
            }
        if (siblings.isEmpty()) return
        binding.moreTitle.visibility = View.VISIBLE
        binding.moreRecycler.visibility = View.VISIBLE
        val adapter = PosterAdapter(layoutRes = R.layout.item_poster_rail, onClick = { poster ->
            start(this, poster.id, poster.title, poster.image, null, movieCategory, poster.ext)
        })
        binding.moreRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.moreRecycler.adapter = adapter
        adapter.setItems(siblings)
    }

    companion object {
        private const val EXTRA_ID = "movie_id"
        private const val EXTRA_TITLE = "movie_title"
        private const val EXTRA_IMAGE = "movie_image"
        private const val EXTRA_META = "movie_meta"
        private const val EXTRA_CATEGORY = "movie_category"
        private const val EXTRA_EXT = "movie_ext"

        fun start(
            context: Context,
            id: String,
            title: String,
            image: String?,
            meta: String?,
            category: String?,
            ext: String = "mp4"
        ) {
            context.startActivity(
                Intent(context, MovieDetailActivity::class.java)
                    .putExtra(EXTRA_ID, id)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_IMAGE, image)
                    .putExtra(EXTRA_META, meta)
                    .putExtra(EXTRA_CATEGORY, category)
                    .putExtra(EXTRA_EXT, ext)
            )
        }
    }
}
