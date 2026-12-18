package com.kiralcodes.megaplayer.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AuthException
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.data.SessionStore
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityMainBinding
import com.kiralcodes.megaplayer.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Browse screen. Each tab loads its own catalogue once (live, movies and series come from their own
 * endpoints, never a mixed list), keeps it grouped by category in memory, and filters locally, so
 * switching categories or tabs is instant on a source with tens of thousands of items.
 *
 * Categories live in one drawer, opened from the header, with the search field and the item count
 * on every row. The header names the category you are in; there is no second control for the same
 * job. Every category keeps its own scroll position.
 */
class MainActivity : AppCompatActivity() {

    private enum class Section { LIVE, MOVIES, SERIES }

    private class Tab {
        var categories: List<Category> = emptyList()
        var channelGroups: Map<String, List<LiveChannel>> = emptyMap()
        var posterGroups: Map<String, List<PosterItem>> = emptyMap()
        var selected: String? = null
        var loaded = false
        var signature: String = ""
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
    private lateinit var drawerAdapter: DrawerCategoryAdapter
    private lateinit var catalogue: CatalogueStore
    private var accountKey: String = ""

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

    private val tabs = HashMap<Section, Tab>()
    private var section = Section.LIVE
    private var loadJob: Job? = null
    private var requestId = 0
    private var shown = 0

    /** Category id -> first visible position and top offset, kept for the current session. */
    private val scrollPositions = HashMap<String, Pair<Int, Int>>()
    private var drawerOpen = false
    private var drawerAll: List<Category> = emptyList()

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
        binding.contentRoot.applySystemBarInsets(includeTop = true, includeBottom = false)
        binding.drawerPanel.applySystemBarInsets(includeTop = true, includeBottom = true)

        catalogue = CatalogueStore(this)
        accountKey = catalogue.accountKey(store.server!!, store.username!!)

        binding.accountChip.text = store.username
        binding.accountChip.setOnClickListener { openSettings() }
        binding.refreshButton.setOnClickListener { refresh(section, silent = true) }

        binding.menuButton.setOnClickListener { openDrawer() }
        binding.drawerClose.setOnClickListener { closeDrawer() }
        binding.drawerScrim.setOnClickListener { closeDrawer() }

        drawerAdapter = DrawerCategoryAdapter { category ->
            pickCategory(category)
            closeDrawer()
        }
        binding.drawerRecycler.layoutManager = LinearLayoutManager(this)
        binding.drawerRecycler.adapter = drawerAdapter
        binding.drawerSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = filterDrawer(s?.toString().orEmpty())
        })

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

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawerOpen) {
                    closeDrawer()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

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
        if (next == section && tabs[next]?.loaded == true) return
        saveScroll()
        section = next
        val tab = tabs.getOrPut(next) { Tab() }
        binding.contentRecycler.layoutManager =
            if (next == Section.LIVE) LinearLayoutManager(this) else GridLayoutManager(this, 3)
        binding.contentRecycler.adapter =
            if (next == Section.LIVE) channelAdapter else posterAdapter
        if (tab.loaded) {
            render(tab)
        } else {
            binding.headerTitle.text = sectionTitle(next)
            loadTab(next)
        }
    }

    private fun pickCategory(category: Category) {
        val tab = tabs.getOrPut(section) { Tab() }
        saveScroll()
        tab.selected = category.id.ifBlank { null }
        drawerAdapter.select(tab.selected)
        render(tab)
    }

    private fun reload() {
        saveScroll()
        tabs[section] = Tab()
        loadTab(section)
    }

    // region drawer

    private fun openDrawer() {
        if (drawerOpen) return
        drawerOpen = true
        val tab = tabs[section]
        binding.drawerTitle.text = sectionTitle(section)
        binding.drawerSearch.setText("")
        binding.drawerContainer.visibility = View.VISIBLE

        val width = (resources.displayMetrics.widthPixels * DRAWER_WIDTH).toInt()
        binding.drawerPanel.layoutParams = binding.drawerPanel.layoutParams.also { it.width = width }
        binding.drawerPanel.background = drawerBackground()
        val from = if (isRtlLayout()) width.toFloat() else -width.toFloat()
        binding.drawerPanel.translationX = from
        binding.drawerScrim.alpha = 0f
        binding.drawerPanel.animate().translationX(0f).setDuration(180).start()
        binding.drawerScrim.animate().alpha(1f).setDuration(180).start()

        drawerAll = listOf(Category("", getString(R.string.all_categories))) +
            (tab?.categories ?: emptyList())
        drawerAdapter.submit(drawerAll, tab?.selected, countsFor(tab))
        val selected = drawerAdapter.selectedPosition()
        if (selected > 0) binding.drawerRecycler.scrollToPosition(selected)
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        val width = binding.drawerPanel.width.toFloat()
        val to = if (isRtlLayout()) width else -width
        binding.drawerPanel.animate().translationX(to).setDuration(160).start()
        binding.drawerScrim.animate().alpha(0f).setDuration(160).withEndAction {
            if (!drawerOpen) binding.drawerContainer.visibility = View.GONE
        }.start()
        binding.drawerSearch.clearFocus()
    }

    private fun filterDrawer(query: String) {
        val tab = tabs[section]
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            drawerAll
        } else {
            drawerAll.filter { it.name.contains(trimmed, ignoreCase = true) }
        }
        drawerAdapter.submit(filtered, tab?.selected, countsFor(tab))
        if (trimmed.isEmpty()) {
            val selected = drawerAdapter.selectedPosition()
            if (selected > 0) binding.drawerRecycler.scrollToPosition(selected)
        }
    }

    private fun countsFor(tab: Tab?): Map<String, Int> {
        if (tab == null) return emptyMap()
        val groups: Map<String, List<*>> =
            if (section == Section.LIVE) tab.channelGroups else tab.posterGroups
        val counts = HashMap<String, Int>()
        counts[""] = groups[ALL]?.size ?: 0
        for ((key, value) in groups) {
            if (key != ALL) counts[key] = value.size
        }
        for (category in tab.categories) {
            if (!counts.containsKey(category.id)) counts[category.id] = 0
        }
        return counts
    }

    private fun drawerBackground(): GradientDrawable {
        val radius = 18f * resources.displayMetrics.density
        val radii = if (isRtlLayout()) {
            floatArrayOf(radius, radius, 0f, 0f, 0f, 0f, radius, radius)
        } else {
            floatArrayOf(0f, 0f, radius, radius, radius, radius, 0f, 0f)
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(getColor(R.color.surface))
            cornerRadii = radii
        }
    }

    private fun isRtlLayout(): Boolean =
        resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    // endregion

    private fun sectionTitle(target: Section): String = getString(
        when (target) {
            Section.LIVE -> R.string.nav_live
            Section.MOVIES -> R.string.nav_movies
            Section.SERIES -> R.string.nav_series
        }
    )

    private fun currentTitle(tab: Tab): String {
        val id = tab.selected ?: return sectionTitle(section)
        return tab.categories.firstOrNull { it.id == id }?.name ?: sectionTitle(section)
    }

    /**
     * The catalogue saved on the phone is shown at once when there is one. The server is only
     * asked when nothing is saved, or when the saved copy is older than STALE_MS — and then it
     * runs in the background while the saved list stays on screen.
     */
    private fun loadTab(target: Section) {
        loadJob?.cancel()
        val token = ++requestId

        if (catalogue.exists(accountKey, target.name)) {
            loadJob = lifecycleScope.launch {
                val cached = withContext(Dispatchers.IO) {
                    runCatching { catalogue.load(accountKey, target.name) }.getOrNull()
                }
                if (token != requestId) return@launch
                if (cached == null) {
                    if (target == section) showLoading()
                    refresh(target, silent = false)
                    return@launch
                }
                applyCached(target, cached)
                if (System.currentTimeMillis() - cached.savedAt > STALE_MS) {
                    refresh(target, silent = true)
                }
            }
        } else {
            if (target == section) showLoading()
            refresh(target, silent = false)
        }
    }

    private fun applyCached(target: Section, cached: CatalogueStore.Cached) {
        val tab = tabs.getOrPut(target) { Tab() }
        if (tab.loaded) return
        tab.categories = cached.categories
        if (target == Section.LIVE) {
            val channels = cached.items.map { item ->
                LiveChannel(
                    id = item.id,
                    name = item.name,
                    icon = item.image,
                    categoryId = item.categoryId.ifBlank { null },
                    epgChannelId = item.extra
                )
            }
            val groups = HashMap<String, List<LiveChannel>>()
            groups[ALL] = channels
            channels.groupBy { it.categoryId.orEmpty() }.forEach { (id, list) ->
                if (id.isNotEmpty()) groups[id] = list
            }
            tab.channelGroups = groups
        } else {
            val posters = cached.items.map { item ->
                PosterItem(
                    id = item.id,
                    title = item.name,
                    image = item.image,
                    subtitle = item.extra,
                    isSeries = target == Section.SERIES,
                    categoryId = item.categoryId
                )
            }
            val groups = HashMap<String, List<PosterItem>>()
            groups[ALL] = posters
            posters.groupBy { it.categoryId }.forEach { (id, list) ->
                if (id.isNotEmpty()) groups[id] = list
            }
            tab.posterGroups = groups
        }
        tab.loaded = true
        tab.signature = signatureOf(tab)
        if (target == section) render(tab)
    }

    /** Fetches one catalogue and saves it. A silent refresh never clears or blocks the list. */
    private fun refresh(target: Section, silent: Boolean) {
        loadJob?.cancel()
        val token = ++requestId
        if (silent) {
            setRefreshing(true)
        } else if (target == section) {
            showLoading()
        }

        loadJob = lifecycleScope.launch {
            if (silent) delay(BACKGROUND_REFRESH_DELAY_MS)
            val result = withContext(Dispatchers.IO) { runCatching { fetch(target) } }
            setRefreshing(false)
            if (token != requestId) return@launch

            result.onSuccess { data ->
                val tab = tabs.getOrPut(target) { Tab() }
                val previous = tab.signature
                tab.categories = data.categories
                when (data) {
                    is Loaded.Channels -> tab.channelGroups = data.groups
                    is Loaded.Posters -> tab.posterGroups = data.groups
                }
                tab.loaded = true
                tab.signature = signatureOf(tab)
                withContext(Dispatchers.IO) {
                    runCatching {
                        catalogue.save(accountKey, target.name, data.categories, itemsFor(data))
                        catalogue.keepOnly(accountKey)
                    }
                }
                if (target == section && (!silent || previous != tab.signature)) {
                    if (silent) saveScroll()
                    render(tab)
                }
            }.onFailure { error ->
                if (error is AuthException) {
                    catalogue.clear()
                    store.clear()
                    goToLogin(signedOut = true)
                } else if (target == section && !silent) {
                    showFailed()
                }
            }
        }
    }

    private fun setRefreshing(active: Boolean) {
        binding.refreshProgress.visibility = if (active) View.VISIBLE else View.GONE
        binding.refreshButton.visibility = if (active) View.INVISIBLE else View.VISIBLE
    }

    private fun itemsFor(data: Loaded): List<CatalogueStore.Item> = when (data) {
        is Loaded.Channels -> data.groups[ALL].orEmpty().map {
            CatalogueStore.Item(it.id, it.name, it.icon, it.epgChannelId, it.categoryId.orEmpty())
        }

        is Loaded.Posters -> data.groups[ALL].orEmpty().map {
            CatalogueStore.Item(it.id, it.title, it.image, it.subtitle, it.categoryId)
        }
    }

    private fun signatureOf(tab: Tab): String {
        val list: List<*> =
            if (section == Section.LIVE) tab.channelGroups[ALL].orEmpty() else tab.posterGroups[ALL].orEmpty()
        val last = when (val item = list.lastOrNull()) {
            is LiveChannel -> item.id
            is PosterItem -> item.id
            else -> ""
        }
        return list.size.toString() + ":" + last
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
        binding.headerTitle.text = currentTitle(tab)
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

        val saved = scrollPositions[scrollKey(tab)]
        val start = saved?.first ?: 0
        shown = minOf(count, maxOf(PAGE_SIZE, start + PAGE_SIZE))
        if (section == Section.LIVE) {
            channelAdapter.setItems(if (shown == 0) emptyList() else channels.subList(0, shown))
        } else {
            posterAdapter.setItems(if (shown == 0) emptyList() else posters.subList(0, shown))
        }
        if (start > 0) {
            (binding.contentRecycler.layoutManager as? LinearLayoutManager)
                ?.scrollToPositionWithOffset(start, saved?.second ?: 0)
        }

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

    private fun scrollKey(tab: Tab): String = section.name + ":" + (tab.selected ?: ALL)

    private fun saveScroll() {
        val tab = tabs[section] ?: return
        if (!tab.loaded) return
        val layoutManager = binding.contentRecycler.layoutManager as? LinearLayoutManager ?: return
        val position = layoutManager.findFirstVisibleItemPosition()
        if (position == RecyclerView.NO_POSITION) return
        val view = layoutManager.findViewByPosition(position) ?: return
        scrollPositions[scrollKey(tab)] =
            position to (view.top - binding.contentRecycler.paddingTop)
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
        const val STALE_MS = 60 * 60 * 1000L
        const val BACKGROUND_REFRESH_DELAY_MS = 5_000L
        const val DRAWER_WIDTH = 0.86f
    }
}
