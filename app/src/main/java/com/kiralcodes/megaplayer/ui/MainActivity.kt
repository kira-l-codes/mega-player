package com.kiralcodes.megaplayer.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AuthException
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.data.SessionStore
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityMainBinding
import com.kiralcodes.megaplayer.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private enum class Section { LIVE, MOVIES, SERIES }

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: SessionStore
    private lateinit var api: XtreamApi

    private val rowAdapter = RowAdapter { row -> openRow(row) }
    private val categoryAdapter = CategoryAdapter { category -> pickCategory(category) }
    private val categoryCache = HashMap<Section, List<Category>>()

    private var section = Section.LIVE
    private var categories: List<Category> = emptyList()
    private var selectedCategory: String? = null
    private var loadJob: Job? = null
    private var requestId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SessionStore(this)
        if (!store.isLoggedIn) {
            goToLogin(signedOut = false)
            return
        }
        api = XtreamApi(store.server!!, store.username!!, store.password!!)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = false)

        binding.accountChip.text = store.username
        binding.accountChip.setOnClickListener { openSettings() }

        binding.contentRecycler.adapter = rowAdapter
        binding.categoriesRecycler.layoutManager =
            LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        binding.categoriesRecycler.adapter = categoryAdapter
        binding.retryButton.setOnClickListener { load() }

        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.tab_live -> {
                    switchTo(Section.LIVE)
                    true
                }

                R.id.tab_movies -> {
                    switchTo(Section.MOVIES)
                    true
                }

                R.id.tab_series -> {
                    switchTo(Section.SERIES)
                    true
                }

                R.id.tab_settings -> {
                    openSettings()
                    false
                }

                else -> false
            }
        }

        switchTo(Section.LIVE)
        UpdateChecker.check(this, announceWhenCurrent = false)
    }

    override fun onResume() {
        super.onResume()
        if (!::store.isInitialized) return
        if (!store.isLoggedIn) {
            goToLogin(signedOut = true)
            return
        }
        binding.accountChip.text = store.username
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun goToLogin(signedOut: Boolean) {
        val intent = Intent(this, LoginActivity::class.java)
        intent.putExtra(LoginActivity.EXTRA_SIGNED_OUT, signedOut)
        startActivity(intent)
        finish()
    }

    private fun switchTo(newSection: Section) {
        val changed = newSection != section
        section = newSection
        if (changed) selectedCategory = null
        binding.contentRecycler.layoutManager =
            if (section == Section.LIVE) LinearLayoutManager(this) else GridLayoutManager(this, 3)
        categories = categoryCache[section] ?: emptyList()
        categoryAdapter.submit(categoriesWithAll(), selectedCategory)
        load()
    }

    private fun pickCategory(category: Category) {
        selectedCategory = category.id.ifBlank { null }
        categoryAdapter.select(selectedCategory)
        load()
    }

    private fun categoriesWithAll(): List<Category> =
        listOf(Category("", getString(R.string.all_categories))) + categories

    private fun load() {
        loadJob?.cancel()
        val current = ++requestId
        val currentSection = section
        val currentCategory = selectedCategory
        showLoading()

        loadJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { fetch(currentSection, currentCategory) }
            }
            if (current != requestId) return@launch

            result.onSuccess { (loadedCategories, rows) ->
                if (loadedCategories != null) {
                    categoryCache[currentSection] = loadedCategories
                    categories = loadedCategories
                    categoryAdapter.submit(categoriesWithAll(), currentCategory)
                }
                binding.progress.visibility = View.GONE
                rowAdapter.submitList(rows)
                if (rows.isEmpty()) showEmpty(currentSection, failed = false) else hideEmpty()
            }.onFailure { error ->
                if (error is AuthException) {
                    store.clear()
                    goToLogin(signedOut = true)
                } else {
                    rowAdapter.submitList(emptyList())
                    showEmpty(currentSection, failed = true)
                }
            }
        }
    }

    private fun fetch(sec: Section, category: String?): Pair<List<Category>?, List<Row>> {
        val cached = categoryCache[sec]
        return when (sec) {
            Section.LIVE -> {
                if (cached == null) api.authenticate()
                val cats = cached ?: api.liveCategories()
                val rows = api.liveChannels(category).map { Row.Channel(it) }
                (if (cached == null) cats else null) to rows
            }

            Section.MOVIES -> {
                val cats = cached ?: api.vodCategories()
                val rows = api.movies(category).map { movie ->
                    Row.Poster(
                        id = movie.id,
                        title = movie.name,
                        image = movie.poster,
                        subtitle = listOfNotNull(movie.year, movie.rating?.let { "★ $it" })
                            .joinToString(" · ")
                            .ifBlank { null },
                        isSeries = false
                    )
                }
                (if (cached == null) cats else null) to rows
            }

            Section.SERIES -> {
                val cats = cached ?: api.seriesCategories()
                val rows = api.series(category).map { series ->
                    Row.Poster(
                        id = series.id,
                        title = series.name,
                        image = series.cover,
                        subtitle = listOfNotNull(series.year, series.genre)
                            .joinToString(" · ")
                            .ifBlank { null },
                        isSeries = true
                    )
                }
                (if (cached == null) cats else null) to rows
            }
        }
    }

    private fun openRow(row: Row) {
        when (row) {
            is Row.Channel -> PlayerActivity.start(
                this,
                row.channel.name,
                api.liveUrl(row.channel.id)
            )

            is Row.Poster -> {
                if (row.isSeries) {
                    SeriesDetailActivity.start(this, row.id, row.title)
                } else {
                    PlayerActivity.start(this, row.title, api.movieUrl(row.id, "mp4"))
                }
            }
        }
    }

    private fun showLoading() {
        binding.progress.visibility = View.VISIBLE
        binding.emptyState.visibility = View.GONE
    }

    private fun hideEmpty() {
        binding.emptyState.visibility = View.GONE
    }

    private fun showEmpty(sec: Section, failed: Boolean) {
        binding.progress.visibility = View.GONE
        binding.emptyState.visibility = View.VISIBLE
        binding.emptyText.text = if (failed) {
            getString(R.string.load_failed)
        } else {
            when (sec) {
                Section.LIVE -> getString(R.string.empty_live)
                Section.MOVIES -> getString(R.string.empty_movies)
                Section.SERIES -> getString(R.string.empty_series)
            }
        }
        binding.retryButton.visibility = if (failed) View.VISIBLE else View.GONE
    }
}
