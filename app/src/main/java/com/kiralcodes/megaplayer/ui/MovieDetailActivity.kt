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
import com.kiralcodes.megaplayer.data.OmdbClient
import com.kiralcodes.megaplayer.data.OmdbInfo
import com.kiralcodes.megaplayer.data.TmdbIndex
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityMovieDetailBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One movie: its poster as the hero, the panel's plot and cast, one Play button, and the other
 * movies from the same category underneath. The poster and meta come from the catalogue the app
 * already holds, so the screen is complete before the panel answers.
 */
class MovieDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMovieDetailBinding
    private lateinit var userData: UserDataStore
    private var movieId = ""
    private var movieTitle = ""
    private var movieImage: String? = null
    private var movieMeta: String? = null
    private var movieCategory: String? = null
    private var extension: String? = null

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
        // The backdrop stays still while he scrolls, for the same reason as the series screen.

        userData = UserDataStore(this, AccountStore(this).active()?.id.orEmpty())

        movieId = intent.getStringExtra(EXTRA_ID).orEmpty()
        movieTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        movieImage = intent.getStringExtra(EXTRA_IMAGE)
        movieMeta = intent.getStringExtra(EXTRA_META)
        movieCategory = intent.getStringExtra(EXTRA_CATEGORY)
        extension = intent.getStringExtra(EXTRA_EXT)?.takeIf { it.isNotBlank() }

        val account = AccountStore(this).active()
        accountId = account?.id.orEmpty()
        if (account == null) {
            finish()
            return
        }
        val api = XtreamApi(account.server, account.username, account.password)

        binding.backButton.setOnClickListener { finish() }
        binding.titleText.text = movieTitle
        binding.titleText.applyTitleBidi(movieTitle)
        binding.stickyTitle.text = movieTitle
        binding.stickyTitle.applyTitleBidi(movieTitle)
        binding.metaText.text = movieMeta.orEmpty()
        binding.metaText.visibility = if (movieMeta.isNullOrBlank()) View.GONE else View.VISIBLE
        if (movieImage.isNullOrBlank()) {
            binding.hero.setImageDrawable(null)
        } else {
            binding.hero.load(movieImage) { crossfade(true) }
        }

        val key = "movie:$movieId"
        paintFavourite(userData.isFavourite(key))
        binding.favouriteButton.setOnClickListener {
            userData.toggleFavourite(key)
            paintFavourite(userData.isFavourite(key))
        }

        binding.playButton.setOnClickListener { play(api) }
        binding.downloadButton.setOnClickListener { download(api) }
        paintDownload()
        binding.castRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.castRecycler.adapter = castAdapter
        showTrailer()


        loadInfo(api)
        loadMore(account)

        // The bar belongs to the page, not to a collapse: it takes the top the moment the backdrop's
        // own bottom edge leaves it, exactly as the home page's does. Nothing about the page's layout
        // changes when it appears, so the scroll keeps its own gesture.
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
        // The first call happens before the page has been measured, when the backdrop's bottom is
        // still zero; this one settles it as soon as there is a real position to read.
        binding.heroBox.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateBar() }
        updateBar()
    }

    /** The rating the panel gave, in the outlined chip. */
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

    private fun showRating(raw: String?) {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) return
        binding.ratingChip.text = value
        binding.ratingChip.visibility = View.VISIBLE
        // The meta line drops its own copy of the rating once the chip shows it.
        val parts = movieMeta.orEmpty().split(" · ")
        val kept = parts.filter { it.trim() != value }
        if (kept.size != parts.size && kept.isNotEmpty()) {
            binding.metaText.text = kept.joinToString(" · ")
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** The little table: release, runtime, genre, country, rating, each only when it is known. */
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
            numericDate(released)?.let { getString(R.string.fact_released) to it },
            runtimeLabel(this, runtime)?.let { getString(R.string.fact_runtime) to it },
            genre?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_genre) to it },
            country?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_country) to it },
            director?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_director) to it },
            writer?.takeIf { it.isNotBlank() }?.let { getString(R.string.fact_writer) to it },
            // The chip above already carries the rating; the table does not repeat it.
            rating?.takeIf { it.isNotBlank() && binding.ratingChip.visibility != View.VISIBLE }
                ?.let { getString(R.string.fact_rating) to it }
        )
        if (rows.isEmpty()) {
            binding.factsTitle.visibility = View.GONE
            binding.factsBox.visibility = View.GONE
            return
        }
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

    /**
     * OMDb fills the gaps only: the panel wins wherever it has something. A missing poster, plot,
     * rating, genre, runtime or director comes from OMDb, and an English OMDb plot never replaces
     * the panel's own words.
     */
    private fun fillFromOmdb(panel: com.kiralcodes.megaplayer.data.VodInfo?) {
        val omdb = OmdbClient(this)
        if (!omdb.enabled) return
        val year = panel?.releaseDate?.take(4) ?: movieMeta?.take(4)
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { omdb.info("movie", movieTitle, year) } ?: return@launch
            omdbInfo = found
            if (binding.plotText.visibility != View.VISIBLE && !found.plot.isNullOrBlank()) {
                binding.plotText.text = found.plot
                binding.plotText.visibility = View.VISIBLE
                binding.storyTitle.visibility = View.VISIBLE
            }
            if (binding.ratingChip.visibility != View.VISIBLE) {
                showRating(found.rating?.let { String.format(java.util.Locale.US, "%.1f", it) })
            }
            if (movieImage.isNullOrBlank() && !found.poster.isNullOrBlank()) {
                binding.hero.load(found.poster) { crossfade(true) }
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
            // When the panel sent nothing for the line, the same answer that filled the table
            // fills it too: year, runtime and genres.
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
            showTrailer()
        }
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

    private fun paintFavourite(on: Boolean) {
        binding.favouriteButton.setImageResource(
            if (on) R.drawable.ic_heart_filled else R.drawable.ic_heart
        )
        binding.favouriteButton.imageTintList = android.content.res.ColorStateList.valueOf(
            getColor(if (on) R.color.accent else R.color.text)
        )
    }

    override fun onResume() {
        super.onResume()
        // Coming back from the Downloads screen, the button already says what happened.
        if (::binding.isInitialized) paintDownload()
    }

    /** The download button says what has happened to this film: here, on its way, or neither. */
    private fun paintDownload() {
        val state = DownloadStore(this, accountId).find("movie:$movieId")?.state
        val arrived = state == DownloadState.DONE
        val moving = state == DownloadState.RUNNING || state == DownloadState.QUEUED
        binding.downloadButton.setImageResource(
            if (arrived) R.drawable.ic_check else R.drawable.ic_download
        )
        binding.downloadButton.imageTintList = android.content.res.ColorStateList.valueOf(
            getColor(if (arrived || moving) R.color.accent else R.color.text)
        )
        binding.downloadButton.contentDescription = getString(
            when {
                arrived -> R.string.download_state_downloaded
                moving -> R.string.download_state_downloading
                else -> R.string.download_action
            }
        )
    }

    /** The same stream the player opens, kept on the phone so it plays with no network. */
    private fun download(api: XtreamApi) {
        val ext = extension?.takeIf { it.isNotBlank() } ?: "mp4"
        DownloadActions.start(
            this,
            DownloadStore(this, accountId),
            Download(
                key = "movie:" + movieId,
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

    private fun play(api: XtreamApi) {
        // The catalogue's own container is used when it has one; the panel's answer fills the gap.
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
            )
        )
    }

    private var accountId: String = ""
    private var omdbInfo: OmdbInfo? = null
    private var trailerId: String? = null
    private val castAdapter = CastAdapter()

    private fun loadInfo(api: XtreamApi) {
        lifecycleScope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching { api.vodInfo(movieId) }.getOrNull()
            }
            // The panel names this title by id here; keep it, so matching stops being a name guess.
            TmdbIndex(this@MovieDetailActivity, accountId)
                .put("movie:$movieId", info?.tmdbId)
            binding.progress.visibility = View.GONE
            if (info == null) {
                binding.plotText.visibility = View.GONE
                binding.storyTitle.visibility = View.GONE
                return@launch
            }
            if (extension.isNullOrBlank()) {
                extension = info.containerExtension?.takeIf { it.isNotBlank() }
            }
            trailerId = info.youtubeTrailer
            showTrailer()
            val plot = info.plot.orEmpty()
            binding.plotText.text = plot
            binding.plotText.visibility = if (plot.isBlank()) View.GONE else View.VISIBLE
            binding.storyTitle.visibility = if (plot.isBlank()) View.GONE else View.VISIBLE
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
                rating = info.rating
            )
            fillFromOmdb(info)
            // Year, runtime and genres, the three the mockup's line carries, from the panel's own
            // fields. The rating lives in the chip; it is not repeated here.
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
