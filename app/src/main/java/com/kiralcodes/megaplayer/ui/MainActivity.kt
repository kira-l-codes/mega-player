package com.kiralcodes.megaplayer.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.AuthException
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.UserDataStore
import coil.load
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityMainBinding
import com.kiralcodes.megaplayer.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Browse screen. Each tab loads its own catalogue once (live, movies and series come from their own
 * endpoints, never a mixed list), keeps it grouped by category in memory, and filters locally, so
 * switching categories or tabs is instant on a source with tens of thousands of items.
 *
 * Above the section sit the home rows: Continue watching with a bar per title, Recently added and
 * Top rated, each capped with See All for the full list. Everything is read from the active
 * account's own store, so two subscriptions never see each other's hearts or resume points.
 */
class MainActivity : AppCompatActivity() {

    private enum class Section { LIVE, MOVIES, SERIES }

    private enum class Sort { PROVIDER, NAME, RATING, ADDED }

    private class Tab {
        var categories: List<Category> = emptyList()
        var channelGroups: Map<String, List<LiveChannel>> = emptyMap()
        var posterGroups: Map<String, List<PosterItem>> = emptyMap()
        var selected: String? = null
        var loaded = false
        var signature: String = ""
        var sort: Sort = Sort.PROVIDER
        var sorted: List<PosterItem>? = null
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
    private lateinit var accounts: AccountStore
    private lateinit var account: Account
    private lateinit var api: XtreamApi
    private lateinit var userData: UserDataStore
    private lateinit var catalogue: CatalogueStore
    private lateinit var homeAdapter: HomeAdapter
    private var featuredChannel: LiveChannel? = null
    private var featuredPoster: PosterItem? = null
    private lateinit var drawerAdapter: DrawerCategoryAdapter
    private var accountKey: String = ""

    private val tabs = HashMap<Section, Tab>()
    private var section = Section.LIVE
    private var loadJob: Job? = null
    private var requestId = 0
    private var shown = 0
    private var query = ""
    private var seeAll: String? = null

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
        accounts = AccountStore(this)
        val active = accounts.active()
        if (active == null) {
            goToLogin(signedOut = false)
            return
        }
        account = active
        api = XtreamApi(account.server, account.username, account.password)
        userData = UserDataStore(this, account.id)
        catalogue = CatalogueStore(this)
        accountKey = catalogue.accountKey(account.server, account.username)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.contentRoot.applySystemBarInsets(includeTop = false, includeBottom = false)
        binding.heroTopRow.applySystemBarInsets(includeTop = true, includeBottom = false)
        binding.drawerPanel.applySystemBarInsets(includeTop = true, includeBottom = true)

        homeAdapter = HomeAdapter(
            onChannel = { channel -> openChannel(channel) },
            onPoster = { poster -> openPoster(poster) },
            onResume = { card -> openWide(card) },
            onSeeAll = { key -> seeAll = key; render() },
            onBack = { seeAll = null; render() },
            isFavourite = { key -> userData.isFavourite(key) },
            onFavourite = { key -> userData.toggleFavourite(key) },
            channelSubtitle = { channel -> categoryNameOf(channel) },
            onChannelLongClick = { channel -> openChannelInfo(channel) }
        )

        binding.accountChip.text = account.label
        binding.accountChip.setOnClickListener { showProfile() }
        binding.refreshButton.setOnClickListener { refresh(section, silent = true) }
        binding.searchButton.setOnClickListener { toggleSearch() }
        binding.playButton.setOnClickListener { playFeatured() }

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

        binding.searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                binding.searchClear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                shown = PAGE_SIZE
                render()
            }
        })
        binding.searchClear.setOnClickListener { binding.searchField.setText("") }
        binding.sortButton.setOnClickListener { showSort() }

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
                when {
                    drawerOpen -> closeDrawer()
                    seeAll != null -> {
                        seeAll = null
                        render()
                    }

                    query.isNotEmpty() -> binding.searchField.setText("")
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        showSection(Section.LIVE)
        UpdateChecker.check(this, announceWhenCurrent = false)
    }

    override fun onResume() {
        super.onResume()
        if (!::accounts.isInitialized) return
        val active = accounts.active()
        if (active == null) {
            goToLogin(signedOut = true)
            return
        }
        if (active.id != account.id) {
            recreate()
            return
        }
        account = active
        binding.accountChip.text = active.label
        // Coming back from the player: the resume row and the hearts may have changed.
        render()
    }

    // region opening things

    private fun openChannel(channel: LiveChannel) {
        PlayerActivity.start(
            this,
            PlaybackMedia(
                type = "live",
                id = channel.id,
                ext = "m3u8",
                title = channel.name,
                subtitle = null,
                image = channel.icon,
                url = api.liveUrl(channel.id)
            )
        )
    }

    /** Long press on a live row: the channel's own page, with what is on now and the day ahead. */
    private fun openChannelInfo(channel: LiveChannel) {
        ChannelInfoActivity.start(
            this,
            channel.id,
            channel.name,
            channel.icon,
            categoryNameOf(channel)
        )
    }

    private fun openPoster(poster: PosterItem) {
        if (poster.isSeries) {
            SeriesDetailActivity.start(this, poster.id, poster.title, poster.image)
        } else {
            MovieDetailActivity.start(
                this,
                poster.id,
                poster.title,
                poster.image,
                poster.subtitle,
                poster.categoryId,
                poster.ext
            )
        }
    }

    private fun openWide(card: WideCard) {
        val url = when (card.type) {
            "live" -> api.liveUrl(card.id)
            "movie" -> api.movieUrl(card.id, card.ext)
            else -> api.episodeUrl(card.id, card.ext)
        }
        PlayerActivity.start(
            this,
            PlaybackMedia(
                type = card.type,
                id = card.id,
                ext = card.ext,
                title = card.title,
                subtitle = card.subtitle,
                image = card.image,
                url = url
            )
        )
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

    // endregion

    // region profile

    private fun showProfile() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.sheet_profile, null)
        view.findViewById<TextView>(R.id.profileInitial).text = AccountStore.initial(account.label)
        view.findViewById<TextView>(R.id.profileName).text = account.label
        view.findViewById<TextView>(R.id.profileType).text = getString(R.string.xtream_codes)
        view.findViewById<TextView>(R.id.profileExpiry).text = expiryText(account.expiresAt)
        view.findViewById<View>(R.id.rowSwitch).setOnClickListener {
            dialog.dismiss()
            switchAccount()
        }
        view.findViewById<View>(R.id.rowManage).setOnClickListener {
            dialog.dismiss()
            startActivity(Intent(this, AccountsActivity::class.java))
        }
        view.findViewById<View>(R.id.rowRefresh).setOnClickListener {
            dialog.dismiss()
            refreshPlaylist()
        }
        view.findViewById<View>(R.id.rowSettings).setOnClickListener {
            dialog.dismiss()
            openSettings()
        }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun expiryText(expiresAt: Long?): String {
        if (expiresAt == null || expiresAt <= 0L) return getString(R.string.account_no_expiry)
        val date = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(expiresAt * 1000L))
        return getString(R.string.account_expiry, date)
    }

    private fun switchAccount() {
        val others = accounts.accounts().filter { it.id != account.id }
        if (others.isEmpty()) {
            startActivity(Intent(this, AccountsActivity::class.java))
            return
        }
        val labels = others.map { it.label }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.switch_account)
            .setItems(labels) { _, which ->
                accounts.setActive(others[which].id)
                recreate()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun refreshPlaylist() {
        catalogue.clear(accountKey)
        tabs.clear()
        shown = PAGE_SIZE
        Toast.makeText(this, R.string.refreshing_playlist, Toast.LENGTH_SHORT).show()
        loadTab(section)
    }

    // endregion

    private fun showSection(next: Section) {
        saveScroll()
        section = next
        seeAll = null
        query = ""
        binding.searchField.setText("")
        binding.searchClear.visibility = View.GONE
        val tab = tabs.getOrPut(next) { Tab() }
        binding.contentRecycler.layoutManager =
            if (next == Section.LIVE) LinearLayoutManager(this) else gridManager()
        binding.contentRecycler.adapter = homeAdapter
        if (tab.loaded) {
            render()
        } else {
            binding.headerTitle.text = sectionTitle(next)
            loadTab(next)
        }
    }

    private fun gridManager(): GridLayoutManager {
        val manager = GridLayoutManager(this, HomeAdapter.SPAN)
        manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int = homeAdapter.spanSize(position)
        }
        return manager
    }

    private fun pickCategory(category: Category) {
        val tab = tabs.getOrPut(section) { Tab() }
        saveScroll()
        tab.selected = category.id.ifBlank { null }
        seeAll = null
        shown = PAGE_SIZE
        drawerAdapter.select(tab.selected)
        render()
        val saved = scrollPositions[scrollKey(tab)]
        val manager = binding.contentRecycler.layoutManager as? LinearLayoutManager
        if (saved != null && manager != null) {
            manager.scrollToPositionWithOffset(saved.first, saved.second)
        } else {
            binding.contentRecycler.scrollToPosition(0)
        }
    }

    private fun reload() {
        saveScroll()
        tabs[section] = Tab()
        shown = PAGE_SIZE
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

    private fun headerText(tab: Tab): String {
        val key = seeAll
        if (key != null) return rowTitle(key)
        return currentTitle(tab)
    }

    private fun rowTitle(key: String): String = getString(
        when (key) {
            ROW_CONTINUE -> R.string.continue_watching
            ROW_RECENT -> R.string.recently_added
            else -> R.string.top_rated
        }
    )

    // region data

    /**
     * The catalogue saved on the phone is shown at once when there is one. The server is only
     * asked when nothing is saved, or when the saved copy is older than STALE_MS, and then it runs
     * in the background while the saved list stays on screen.
     */
    private fun loadTab(target: Section) {
        loadJob?.cancel()
        val token = ++requestId
        shown = PAGE_SIZE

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
                    epgChannelId = item.extra,
                    added = item.added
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
                    categoryId = item.categoryId,
                    added = item.added,
                    ext = item.container ?: "mp4"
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
        tab.sorted = null
        if (target == section) render()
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
                tab.sorted = null
                withContext(Dispatchers.IO) {
                    runCatching { catalogue.save(accountKey, target.name, data.categories, itemsFor(data)) }
                }
                if (target == section && (!silent || previous != tab.signature)) {
                    if (silent) saveScroll()
                    render()
                }
            }.onFailure { error ->
                if (error is AuthException) {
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
            CatalogueStore.Item(it.id, it.name, it.icon, it.epgChannelId, it.categoryId.orEmpty(), it.added)
        }

        is Loaded.Posters -> data.groups[ALL].orEmpty().map {
            CatalogueStore.Item(
                it.id, it.title, it.image, it.subtitle, it.categoryId, it.added, it.ext
            )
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
                    categoryId = movie.categoryId.orEmpty(),
                    added = movie.added,
                    rating = movie.ratingValue,
                    ext = movie.containerExtension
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
                    categoryId = series.categoryId.orEmpty(),
                    added = series.added,
                    rating = series.ratingValue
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

    // endregion

    // region rendering

    private fun channelsOf(tab: Tab): List<LiveChannel> =
        tab.channelGroups[tab.selected ?: ALL].orEmpty()

    private fun postersOf(tab: Tab): List<PosterItem> =
        tab.posterGroups[tab.selected ?: ALL].orEmpty()

    /** The section list in the order the account asked for. */
    private fun sortedPosters(tab: Tab): List<PosterItem> {
        val cached = tab.sorted
        if (cached != null) return cached
        val list = postersOf(tab)
        val result = when (tab.sort) {
            Sort.PROVIDER -> list
            Sort.NAME -> list.sortedBy { it.title.lowercase(Locale.getDefault()) }
            Sort.RATING -> list.sortedWith(compareByDescending<PosterItem> { it.rating ?: -1.0 })
            Sort.ADDED -> list.sortedWith(compareByDescending<PosterItem> { it.added ?: 0L })
        }
        tab.sorted = result
        return result
    }

    private fun continueCards(cap: Int = ROW_CAP): List<WideCard> {
        val type = when (section) {
            Section.LIVE -> "live"
            Section.MOVIES -> "movie"
            Section.SERIES -> "episode"
        }
        return userData.recents()
            .filter { it.type == type }
            .filter { section == Section.LIVE || it.resumable }
            .take(cap)
            .map { recent ->
                WideCard(
                    type = recent.type,
                    id = recent.id,
                    ext = recent.ext,
                    title = recent.title,
                    subtitle = subtitleFor(recent),
                    image = recent.image,
                    progress = recent.progress,
                    showProgress = section != Section.LIVE
                )
            }
    }

    private fun subtitleFor(recent: Recent): String? {
        val minutes = ((recent.durationMs - recent.positionMs) / 60_000L).toInt()
        val left = if (recent.durationMs > 0L && minutes > 0) {
            getString(R.string.minutes_left, minutes)
        } else {
            null
        }
        return listOfNotNull(recent.subtitle, left).joinToString(" · ").ifBlank { null }
    }

    private fun recentlyAdded(tab: Tab, cap: Int = ROW_CAP): List<PosterItem> {
        val list = sortedPosters(tab).filter { (it.added ?: 0L) > 0L }
        if (list.size < 2) return emptyList()
        return list.sortedByDescending { it.added }.take(cap)
    }

    private fun topRated(tab: Tab, cap: Int = ROW_CAP): List<PosterItem> {
        val list = sortedPosters(tab).filter { (it.rating ?: 0.0) > 0.0 }
        if (list.size < 2) return emptyList()
        return list.sortedByDescending { it.rating }.take(cap)
    }

    private fun liveRecentlyAdded(tab: Tab, cap: Int = ROW_CAP): List<WideCard> {
        val list = channelsOf(tab).filter { (it.added ?: 0L) > 0L }
        if (list.size < 2) return emptyList()
        return list.sortedByDescending { it.added }.take(cap).map { channel ->
            WideCard(
                type = "live",
                id = channel.id,
                ext = "m3u8",
                title = channel.name,
                subtitle = null,
                image = channel.icon,
                progress = 0f,
                showProgress = false
            )
        }
    }

    private fun buildItems(tab: Tab): List<HomeItem> {
        val out = ArrayList<HomeItem>()
        if (query.isNotEmpty()) {
            // One search, every kind: the channels, the movies and the series that match, each
            // under its own heading, so a name is never missed because it sat in another tab.
            val q = query
            val perKind = if (shown > SEARCH_PER_KIND) SEARCH_PER_KIND else shown
            val channels = channelsOf(tabs[Section.LIVE] ?: tab)
                .filter { it.name.contains(q, ignoreCase = true) }
                .take(perKind)
            if (channels.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.search_channels), null))
                channels.forEach { out.add(HomeItem.ChannelLine(it)) }
            }
            val movies = sortedPosters(tabs[Section.MOVIES] ?: tab)
                .filter { !it.isSeries && it.title.contains(q, ignoreCase = true) }
                .take(perKind)
            if (movies.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.search_movies), null))
                movies.forEach { out.add(HomeItem.PosterCell(it)) }
            }
            val series = sortedPosters(tabs[Section.SERIES] ?: tab)
                .filter { it.isSeries && it.title.contains(q, ignoreCase = true) }
                .take(perKind)
            if (series.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.search_series), null))
                series.forEach { out.add(HomeItem.PosterCell(it)) }
            }
            return out
        }

        val key = seeAll
        if (key != null) {
            out.add(HomeItem.Back(rowTitle(key)))
            when (key) {
                ROW_CONTINUE -> continueCards(Int.MAX_VALUE).forEach {
                    out.add(HomeItem.ResumeCell(it))
                }

                ROW_RECENT -> if (section == Section.LIVE) {
                    liveRecentlyAdded(tab, Int.MAX_VALUE).forEach { out.add(HomeItem.ResumeCell(it)) }
                } else {
                    recentlyAdded(tab, Int.MAX_VALUE).forEach { out.add(HomeItem.PosterCell(it)) }
                }

                else -> topRated(tab, Int.MAX_VALUE).forEach { out.add(HomeItem.PosterCell(it)) }
            }
            return out
        }

        val continueRow = continueCards()
        if (continueRow.isNotEmpty()) {
            out.add(HomeItem.Header(getString(R.string.continue_watching), ROW_CONTINUE))
            out.add(HomeItem.Resumes(continueRow))
        }

        if (section == Section.LIVE) {
            val recent = liveRecentlyAdded(tab)
            if (recent.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.recently_added), ROW_RECENT))
                out.add(HomeItem.Resumes(recent))
            }
        } else {
            val recent = recentlyAdded(tab)
            if (recent.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.recently_added), ROW_RECENT))
                out.add(HomeItem.PosterRow(recent))
            }
            val top = topRated(tab)
            if (top.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.top_rated), ROW_TOP))
                out.add(HomeItem.PosterRow(top))
            }
        }

        out.add(HomeItem.Header(currentTitle(tab), null))
        if (section == Section.LIVE) {
            channelsOf(tab).take(shown).forEach { out.add(HomeItem.ChannelLine(it)) }
        } else {
            sortedPosters(tab).take(shown).forEach { out.add(HomeItem.PosterCell(it)) }
        }
        return out
    }

    private fun render() {
        val tab = tabs[section] ?: return
        if (!tab.loaded) return
        binding.progress.visibility = View.GONE
        bindHero(tab)
        binding.sortButton.visibility =
            if (section == Section.LIVE || query.isNotEmpty() || seeAll != null) View.GONE else View.VISIBLE
        binding.sortButton.text = sortLabel(tab.sort)

        val items = buildItems(tab)
        homeAdapter.submit(items)
        updateCount(tab, items)
        updateEmpty(tab)
    }

    /**
     * Artwork Led: the hero shows the first item of the current list, with one action.
     * Live gets the channel logo on the slate, movies and series get the poster as artwork.
     */
    private fun bindHero(tab: Tab) {
        val live = section == Section.LIVE && seeAll == null
        val channel = if (live) channelsOf(tab).firstOrNull() else null
        val poster = if (!live && seeAll == null) sortedPosters(tab).firstOrNull() else null
        featuredChannel = channel
        featuredPoster = poster

        val title = channel?.name ?: poster?.title ?: headerText(tab)
        binding.headerTitle.text = title

        val meta = when {
            channel != null -> getString(R.string.hero_live_now) + " · " + currentTitle(tab)
            poster != null -> poster.subtitle.orEmpty()
            else -> ""
        }
        binding.heroMeta.text = meta
        binding.heroMeta.visibility = if (meta.isEmpty()) View.GONE else View.VISIBLE

        binding.playButton.visibility =
            if (channel == null && poster == null) View.GONE else View.VISIBLE

        if (channel != null) {
            binding.heroArt.visibility = View.GONE
            binding.heroLogo.visibility = View.VISIBLE
            if (channel.icon.isNullOrBlank()) {
                binding.heroLogo.setImageResource(R.drawable.ic_channel)
            } else {
                binding.heroLogo.load(channel.icon) {
                    crossfade(true)
                    placeholder(R.drawable.ic_channel)
                    error(R.drawable.ic_channel)
                }
            }
        } else if (poster != null) {
            binding.heroLogo.visibility = View.GONE
            binding.heroArt.visibility = View.VISIBLE
            if (poster.image.isNullOrBlank()) {
                binding.heroArt.setImageDrawable(null)
            } else {
                binding.heroArt.load(poster.image) {
                    crossfade(true)
                }
            }
        } else {
            binding.heroLogo.visibility = View.GONE
            binding.heroArt.visibility = View.GONE
        }
    }

    /** The second line of a dense row: the channel's category, which is what the user browsed. */
    private fun categoryNameOf(channel: LiveChannel): String? {
        val tab = tabs[section] ?: return null
        val id = channel.categoryId ?: return null
        return tab.categories.firstOrNull { it.id == id }?.name
    }

    private fun playFeatured() {
        featuredChannel?.let { openChannel(it); return }
        featuredPoster?.let { openPoster(it) }
    }

    /** The hero carries one search control; the field opens under it instead of a second bar. */
    private fun toggleSearch() {
        val showing = binding.searchRow.visibility == View.VISIBLE
        if (showing) {
            binding.searchField.setText("")
            binding.searchRow.visibility = View.GONE
            setSearchMode(false)
        } else {
            binding.searchRow.visibility = View.VISIBLE
            setSearchMode(true)
            binding.searchField.requestFocus()
        }
    }

    /**
     * While a search is open the artwork hero steps aside: the field belongs at the top of the
     * screen, above the results, with nothing decorative in front of it.
     */
    private fun setSearchMode(on: Boolean) {
        binding.hero.visibility = if (on) View.GONE else View.VISIBLE
        val top = if (on) statusBarHeight() else 0
        binding.searchRow.setPadding(0, top, 0, 0)
    }

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun sortLabel(sort: Sort): String = getString(R.string.sort) + " · " + getString(
        when (sort) {
            Sort.PROVIDER -> R.string.sort_provider
            Sort.NAME -> R.string.sort_name
            Sort.RATING -> R.string.sort_rating
            Sort.ADDED -> R.string.sort_added
        }
    )

    private fun showSort() {
        val tab = tabs.getOrPut(section) { Tab() }
        val options = arrayOf(
            getString(R.string.sort_provider),
            getString(R.string.sort_name),
            getString(R.string.sort_rating),
            getString(R.string.sort_added)
        )
        val current = when (tab.sort) {
            Sort.PROVIDER -> 0
            Sort.NAME -> 1
            Sort.RATING -> 2
            Sort.ADDED -> 3
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.sort)
            .setSingleChoiceItems(options, current) { dialog, which ->
                tab.sort = when (which) {
                    1 -> Sort.NAME
                    2 -> Sort.RATING
                    3 -> Sort.ADDED
                    else -> Sort.PROVIDER
                }
                tab.sorted = null
                dialog.dismiss()
                render()
            }
            .show()
    }

    private fun updateCount(tab: Tab, items: List<HomeItem>) {
        if (seeAll == null) {
            binding.countText.visibility = View.GONE
            return
        }
        val count: Int
        val text: String
        if (query.isNotEmpty()) {
            count = items.size
            if (count == 0) {
                binding.countText.text = getString(R.string.search_no_results, query)
                binding.countText.visibility = View.VISIBLE
                return
            }
            text = plural(count)
        } else if (seeAll != null) {
            count = items.count { it is HomeItem.PosterCell || it is HomeItem.ResumeCell || it is HomeItem.ChannelLine }
            text = plural(count)
        } else {
            count = if (section == Section.LIVE) channelsOf(tab).size else sortedPosters(tab).size
            text = plural(count)
        }
        binding.countText.text = text
        binding.countText.visibility = View.VISIBLE
    }

    private fun plural(count: Int): String = when (section) {
        Section.LIVE -> resources.getQuantityString(R.plurals.channel_count, count, formatCount(count))
        Section.MOVIES -> resources.getQuantityString(R.plurals.movie_count, count, formatCount(count))
        Section.SERIES -> resources.getQuantityString(R.plurals.series_count, count, formatCount(count))
    }

    private fun updateEmpty(tab: Tab) {
        val empty = homeAdapter.itemCount == 0
        if (!empty) {
            binding.emptyState.visibility = View.GONE
            return
        }
        if (query.isNotEmpty()) {
            binding.emptyState.visibility = View.VISIBLE
            binding.emptyText.text = getString(R.string.search_no_results, query)
            binding.retryButton.visibility = View.GONE
            return
        }
        showEmpty(
            when (section) {
                Section.LIVE -> R.string.empty_live
                Section.MOVIES -> R.string.empty_movies
                Section.SERIES -> R.string.empty_series
            }
        )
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

    private fun appendPage() {
        val tab = tabs[section] ?: return
        if (!tab.loaded || query.isNotEmpty() || seeAll != null) return
        val total = if (section == Section.LIVE) channelsOf(tab).size else postersOf(tab).size
        if (shown >= total) return
        shown = minOf(shown + PAGE_SIZE, total)
        render()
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

    // endregion

    private companion object {
        const val ALL = "all"
        const val PAGE_SIZE = 120
        const val PREFETCH = 12
        const val MOVIE_EXTENSION = "mp4"
        const val STALE_MS = 60 * 60 * 1000L
        const val BACKGROUND_REFRESH_DELAY_MS = 5_000L
        const val DRAWER_WIDTH = 0.86f
        const val ROW_CAP = 12
        const val ROW_CONTINUE = "continue"
        const val ROW_RECENT = "recent"
        const val ROW_TOP = "top"

        /** How many of each kind a search shows before the user narrows it. */
        const val SEARCH_PER_KIND = 8
    }
}
