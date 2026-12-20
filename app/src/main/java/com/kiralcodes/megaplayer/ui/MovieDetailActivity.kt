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
import com.kiralcodes.megaplayer.data.TmdbIndex
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.UserDataStore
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

        loadInfo(api)
        loadMore(account)
    }

    private fun paintFavourite(on: Boolean) {
        binding.favouriteButton.setImageResource(
            if (on) R.drawable.ic_heart_filled else R.drawable.ic_heart
        )
        binding.favouriteButton.imageTintList = android.content.res.ColorStateList.valueOf(
            getColor(if (on) R.color.accent else R.color.text)
        )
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
                return@launch
            }
            if (extension.isNullOrBlank()) {
                extension = info.containerExtension?.takeIf { it.isNotBlank() }
            }
            val plot = info.plot.orEmpty()
            binding.plotText.text = plot
            binding.plotText.visibility = if (plot.isBlank()) View.GONE else View.VISIBLE
            val cast = info.cast.orEmpty()
            if (cast.isNotBlank()) {
                binding.castTitle.visibility = View.VISIBLE
                binding.castText.visibility = View.VISIBLE
                binding.castText.text = cast
            }
            if (movieMeta.isNullOrBlank()) {
                val parts = listOfNotNull(
                    info.releaseDate?.take(4),
                    info.duration,
                    info.genre,
                    stars(info.rating)
                )
                if (parts.isNotEmpty()) {
                    binding.metaText.text = parts.joinToString(" · ")
                    binding.metaText.visibility = View.VISIBLE
                }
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
        val adapter = PosterAdapter(onClick = { poster ->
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
