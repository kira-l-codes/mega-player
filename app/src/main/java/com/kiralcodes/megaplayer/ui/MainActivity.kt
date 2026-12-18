package com.kiralcodes.megaplayer.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AuthException
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.data.SessionStore
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityMainBinding
import com.kiralcodes.megaplayer.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Browse screen. Each tab loads its own catalogue once (live, movies and series come from their own
 * endpoints, never a mixed list), keeps it grouped by category in memory, and filters locally, so
 * switching categories or tabs is instant on a source with tens of thousands of items.
 */
class MainActivity : AppCompatActivity() {

    private enum class Section { LIVE, MOVIES, SERIES }

    private class Tab {
        var categories: List<Category> = emptyList()
        var channelGroups: Map<String, List<LiveChannel>> = emptyMap()
        var posterGroups: Map<String, List<PosterItem>> = emptyMap()
        var selected: String? = null
        var loaded = false
    }

    private sealed class Loaded {
        abstract val categories: List<Category>
        data class Channels(
            override val categories: List<Category>,
            val groups: Map<String, List<LiveChannel>>
        ) : Loaded()

        data class Posters(
            override val categories: List<Category>,
            val groups: Map<String, List<PosterItem>>
        ) : Loaded()
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: SessionStore
    private lateinit var api: XtreamApi

    private val channelAdapter = ChannelAdapter { channel ->
        PlayerActivity.start(this, channel.name, api.liveUrl(channel.id))
    }

    private val posterAdapter = PosterAdapter { poster ->
        if (poster.isSeries) {
            SeriesDetailActivity.start(this, poster.id, poster.title)
        } else {
            PlayerActivity.start(this, poster.title, api.movieUrl(poster.id, MOVIE_EXTENSION))
        }
    }

    private val categoryAdapter = CategoryAdapter { category -> pickCategory(category) }

    private val tabs = HashMap<Section, Tab>()
    private var section = Section.LIVE
    private var loadJob: Job? = null
    private var requestId = 0
    private var shown = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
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

        binding.categoriesRecycler.layoutManager =
            LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        binding.categoriesRecycler.adapter = categoryAdapter
        binding.retryButton.setOnClickListener { reload() }
        binding.contentRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val layoutManager = recyclerView.layoutManager ?: return
                val last = when (layoutManager) {
                    is GridLayoutManager -> layoutManager.findLastVisibleItemPosition()
                    is LinearLayoutManager -> layoutManager.findLastVisibleItemPosition()
                    else -> return
                }
                if (layoutManager.itemCount - last <= PREFETCH) appendPage()
            }
        })

        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.tab_live -> {
                    showSection(Section.LIVE)
                    true
                }

                R.id.tab_movies -> {
                    showSection(Section.MOVIES)
                    true
                }

                R.id.tab_series -> {
                    showSection(Section.SERIES)
                    true
                }

                R.id.tab_settings -> {
                    openSettings()
                    false
                }

                else -> false
            }
        }

        showSection(Section.LIVE)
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

    private fun showSection(next: Section) {
        section = next
        val tab = tabs.getOrPut(next) { Tab() }
        binding.contentRecycler.layoutManager =
            if (next == Section.LIVE) LinearLayoutManager(this) else GridLayoutManager(this, 3)
        binding.contentRecycler.adapter =
            if (next == Section.LIVE) channelAdapter else posterAdapter
        if (tab.loaded) {
            showCategories(tab)
            render(tab)
        } else {
            categoryAdapter.submit(
                listOf(Category("", getString(R.string.all_categories))),
                null,
                emptyMap()
            )
            loadTab(next)
        }
    }

    private fun pickCategory(category: Category) {
        val tab = tabs.getOrPut(section) { Tab() }
        tab.selected = category.id.ifBlank { null }
        categoryAdapter.select(tab.selected)
        render(tab)
    }

    private fun reload() {
        tabs[section] = Tab()
        loadTab(section)
    }

    private fun showCategories(tab: Tab) {
        val counts = HashMap<String, Int>()
        val groups: Map<String, List<*>> =
            if (section == Section.LIVE) tab.channelGroups else tab.posterGroups
        for ((key, value) in groups) {
            if (key != ALL) counts[key] = value.size
        }
        categoryAdapter.submit(
            listOf(Category("", getString(R.string.all_categories))) + tab.categories,
            tab.selected,
            counts
        )
    }

    private fun loadTab(target: Section) {
        loadJob?.cancel()
        val token = ++requestId
        showLoading()

        loadJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { fetch(target) } }
            if (token != requestId) return@launch

            result.onSuccess { data ->
                val tab = tabs.getOrPut(target) { Tab() }
                tab.categories = data.categories
                when (data) {
                    is Loaded.Channels -> tab.channelGroups = data.groups
                    is Loaded.Posters -> tab.posterGroups = data.groups
                }
                tab.loaded = true
                tab.selected = null
                if (target == section) {
                    showCategories(tab)
                    render(tab)
                }
            }.onFailure { error ->
                if (error is AuthException) {
                    store.clear()
                    goToLogin(signedOut = true)
                } else if (target == section) {
                    showFailed()
                }
            }
        }
    }

    /** One request per catalogue, grouped by category id. Categories come from their own endpoint. */
    private fun fetch(target: Section): Loaded = when (target) {
        Section.LIVE -> {
            val categories = api.liveCategories()
            val all = api.liveChannels()
            val groups = HashMap<String, List<LiveChannel>>()
            groups[ALL] = all
            all.groupBy { it.categoryId.orEmpty() }.forEach { (id, list) ->
                if (id.isNotEmpty()) groups[id] = list
            }
            Loaded.Channels(categories, groups)
        }

        Section.MOVIES -> {
            val categories = api.vodCategories()
            val all = api.movies().map { movie ->
                PosterItem(
                    id = movie.id,
                    title = movie.name,
                    image = movie.poster,
                    subtitle = listOfNotNull(movie.year, movie.rating?.let { "★ $it" })
                        .joinToString(" · ")
                        .ifBlank { null },
                    isSeries = false,
                    categoryId = movie.categoryId.orEmpty()
                )
            }
            val groups = HashMap<String, List<PosterItem>>()
            groups[ALL] = all
            all.groupBy { it.categoryId }.forEach { (id, list) ->
                if (id.isNotEmpty()) groups[id] = list
            }
            Loaded.Posters(categories, groups)
        }

        Section.SERIES -> {
            val categories = api.seriesCategories()
            val all = api.series().map { series ->
                PosterItem(
                    id = series.id,
                    title = series.name,
                    image = series.cover,
                    subtitle = listOfNotNull(series.year, series.genre)
                        .joinToString(" · ")
                        .ifBlank { null },
                    isSeries = true,
                    categoryId = series.categoryId.orEmpty()
                )
            }
            val groups = HashMap<String, List<PosterItem>>()
            groups[ALL] = all
            all.groupBy { it.categoryId }.forEach { (id, list) ->
                if (id.isNotEmpty()) groups[id] = list
            }
            Loaded.Posters(categories, groups)
        }
    }

    private fun render(tab: Tab) {
        binding.progress.visibility = View.GONE
        val key = tab.selected ?: ALL
        val channels = tab.channelGroups[key].orEmpty()
        val posters = tab.posterGroups[key].orEmpty()
        val count = if (section == Section.LIVE) channels.size else posters.size

        binding.countText.text = when (section) {
            Section.LIVE -> resources.getQuantityString(
                R.plurals.channel_count, count, formatCount(count)
            )

            Section.MOVIES -> resources.getQuantityString(
                R.plurals.movie_count, count, formatCount(count)
            )

            Section.SERIES -> resources.getQuantityString(
                R.plurals.series_count, count, formatCount(count)
            )
        }
        binding.countText.visibility = View.VISIBLE

        shown = 0
        if (section == Section.LIVE) channelAdapter.setItems(emptyList())
        else posterAdapter.setItems(emptyList())
        appendPage(tab)

        if (count == 0) {
            showEmpty(
                when (section) {
                    Section.LIVE -> R.string.empty_live
                    Section.MOVIES -> R.string.empty_movies
                    Section.SERIES -> R.string.empty_series
                }
            )
        } else {
            binding.emptyState.visibility = View.GONE
        }
    }

    private fun appendPage(current: Tab? = null) {
        val tab = current ?: tabs[section] ?: return
        val key = tab.selected ?: ALL
        if (section == Section.LIVE) {
            val list = tab.channelGroups[key].orEmpty()
            val from = shown
            val to = minOf(from + PAGE_SIZE, list.size)
            if (from >= to) return
            if (from == 0) channelAdapter.setItems(list.subList(from, to))
            else channelAdapter.append(list.subList(from, to))
            shown = to
        } else {
            val list = tab.posterGroups[key].orEmpty()
            val from = shown
            val to = minOf(from + PAGE_SIZE, list.size)
            if (from >= to) return
            if (from == 0) posterAdapter.setItems(list.subList(from, to))
            else posterAdapter.append(list.subList(from, to))
            shown = to
        }
    }

    private fun formatCount(count: Int): String = String.format(Locale.US, "%,d", count)

    private fun showLoading() {
        binding.progress.visibility = View.VISIBLE
        binding.emptyState.visibility = View.GONE
        binding.countText.text = getString(R.string.loading)
        binding.countText.visibility = View.VISIBLE
    }

    private fun showFailed() {
        binding.progress.visibility = View.GONE
        binding.countText.visibility = View.GONE
        binding.emptyState.visibility = View.VISIBLE
        binding.emptyText.text = getString(R.string.load_failed)
        binding.retryButton.visibility = View.VISIBLE
    }

    private fun showEmpty(message: Int) {
        binding.emptyState.visibility = View.VISIBLE
        binding.emptyText.text = getString(message)
        binding.retryButton.visibility = View.GONE
    }

    private companion object {
        const val ALL = "all"
        const val PAGE_SIZE = 120
        const val PREFETCH = 12
        const val MOVIE_EXTENSION = "mp4"
    }
}
