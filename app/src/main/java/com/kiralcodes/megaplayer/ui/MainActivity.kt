package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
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
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.TrendRead
import com.kiralcodes.megaplayer.data.TrendReader
import com.kiralcodes.megaplayer.data.TrendSource
import com.kiralcodes.megaplayer.data.TrendStore
import com.kiralcodes.megaplayer.data.TrendRowStore
import com.kiralcodes.megaplayer.data.TrendingStore
import com.kiralcodes.megaplayer.data.WatchTitle
import com.kiralcodes.megaplayer.data.UserDataStore
import coil.load
import kotlin.math.abs
import com.kiralcodes.megaplayer.data.PlayerSettings
import com.kiralcodes.megaplayer.data.ArtworkTrace
import com.kiralcodes.megaplayer.data.PanelArt
import com.kiralcodes.megaplayer.data.FanartClient
import com.kiralcodes.megaplayer.data.RefreshSettings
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
        var recent: List<PosterItem>? = null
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
    private lateinit var trendStore: TrendStore
    private lateinit var trendingStore: TrendingStore
    private val trendRows = LinkedHashMap<String, TrendRow>()
    private var heroCollapse = 0f

    /**
     * The hero's own views. Today they are the block included by Home; when the hero becomes the
     * list's first item this is the one place that changes, because everything goes through it.
     */
    private lateinit var heroView: com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding

    /** How far he has scrolled into the hero, in pixels: the one value the collapse is made from. */
    private var heroOffset = 0f

    /** Whether the bar is up, so the layout changes on the crossing and not on every frame. */
    private var heroBarShown = false

    /** The hero's room moves in these steps; its drawing moves with every pixel of scroll. */
    private val HERO_HEIGHT_STEPS = 6f
    private var trendingAsked = false
    private var trendingDone = false
    private var trendingFailed = 0
    private val trendingLanguage by lazy { TrendingFeed.language(this) }

    /** The section as it was last worked out: read first, refreshed behind him when it is old. */
    private val trendRowStore by lazy { TrendRowStore(this, accountKey) }


    /** The chart, filtered to this catalogue, split by kind. Empty until it has been read. */
    private var movieTrends: List<TrendCard> = emptyList()
    private var seriesTrends: List<TrendCard> = emptyList()

    /** Per kind: the chart was already asked for, and a read is in flight right now. */
    private val trendsAsked = HashSet<Boolean>()
    private val trendsReading = HashSet<Boolean>()
    private lateinit var catalogue: CatalogueStore
    private lateinit var playerSettings: PlayerSettings
    private lateinit var refreshSettings: RefreshSettings
    private var refreshMenu: View? = null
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

    /** One of the drawer's four own screens, or null while a section's own list is on. */
    private var pinned: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        accounts = AccountStore(this)
        playerSettings = PlayerSettings(this)
        refreshSettings = RefreshSettings(this)
        val active = accounts.active()
        if (active == null) {
            goToLogin(signedOut = false)
            return
        }
        account = active
        api = XtreamApi(account.server, account.username, account.password)
        userData = UserDataStore(this, account.id)
        trendStore = TrendStore(this, account.id)
        trendingStore = TrendingStore(this, account.id)
        catalogue = CatalogueStore(this)
        accountKey = catalogue.accountKey(account.server, account.username)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // The hero is the list's first item now, so it is inflated once here and attached when that
        // item binds: it scrolls with the rows and nothing resizes it while the list moves.
        heroView = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(layoutInflater)
        binding.contentRoot.applySystemBarInsets(includeTop = false, includeBottom = false)
        heroView.heroTopRow.applySystemBarInsets(includeTop = true, includeBottom = false)
        binding.drawerPanel.applySystemBarInsets(includeTop = true, includeBottom = true)
        binding.stickyBar.applySystemBarInsets(includeTop = true, includeBottom = false)
        binding.stickySearch.setOnClickListener { openSearch() }

        homeAdapter = HomeAdapter(
            onChannel = { channel -> openChannel(channel) },
            onPoster = { poster ->
                val trend = (movieTrends + seriesTrends).firstOrNull { it.poster.id == poster.id }
                if (trend != null) openTrend(trend) else openPoster(poster)
            },
            onResume = { card -> openWide(card) },
            onSeeAll = { key ->
                if (key.startsWith(SEE_ALL_TRENDING)) {
                    TrendingActivity.start(this)
                } else {
                    seeAll = key
                    render()
                }
            },
            onBack = {
                if (pinned != null) pinned = null else seeAll = null
                render()
            },
            isFavourite = { key -> userData.isFavourite(key) },
            onFavourite = { key -> userData.toggleFavourite(key) },
            channelSubtitle = { channel -> categoryNameOf(channel) },
            onChannelLongClick = { channel -> openChannelInfo(channel) },
            onHeroSlot = { slot -> attachHero(slot) },
            onLiveCategory = { showLiveCategories() },
            onLiveSearch = { openSearch() },
            onLiveSort = { showSort() },
            onChannelTile = { channel -> openChannel(channel) },
            onChannelHeart = { channel ->
                // The same store the channel rows use, so a heart is the same heart everywhere.
                userData.toggleFavourite("live:" + channel.id)
                render()
            },
            onNote = { key ->
                when {
                    key.endsWith(":lists") -> retryTrending()
                    key.startsWith(ROW_TREND_RETRY) -> retryTrends(key.endsWith(":s"))
                }
            }
        )

        heroView.accountChip.text = account.label
        heroView.accountChip.setOnClickListener { showProfile() }
        heroView.refreshButton.setOnClickListener { toggleRefreshMenu() }
        binding.menuScrim.setOnClickListener { closeRefreshMenu() }
        heroView.searchButton.setOnClickListener { toggleSearch() }
        heroView.playButton.setOnClickListener { playFeatured() }

        heroView.detailsButton.setOnClickListener { openHeroDetails() }

        // The hero turns by hand: the frame under it reports a sideways drag from anywhere on the
        // hero, and holding a finger on it stops the automatic turn for a moment.
        heroView.hero.onSwipe = { delta -> stepHero(delta) }
        heroView.hero.onTouch = { pauseHeroRotation() }

        heroView.menuButton.setOnClickListener { openDrawer() }
        heroView.downloadsButton.setOnClickListener { openDownloads() }
        binding.drawerDownloads.setOnClickListener { openDownloads() }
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
                if (query.isNotEmpty()) ensureSearchCatalogues()
                binding.searchClear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                shown = PAGE_SIZE
                render()
            }
        })
        binding.searchClear.setOnClickListener { binding.searchField.setText("") }
        binding.searchBack.setOnClickListener { closeSearch() }
        heroView.sortButton.setOnClickListener { showSort() }

        binding.retryButton.setOnClickListener { reload() }
        // The hero gives its room to the rows as he reads down, and takes it back on the way up.
        // The hero is inside the list, so the scroll carries it. Only its drawing is touched here,
        // and the bar is raised when the list comes to rest, never mid-gesture.
        binding.contentRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recycler: RecyclerView, dx: Int, dy: Int) {
                fadeHeroWithScroll(recycler)
                updateHeroBar(recycler)
            }

            override fun onScrollStateChanged(recycler: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) updateHeroBar(recycler)
            }
        })
        // The hero does not move while he scrolls: the collapse that changed its height inside
        // onScrolled relaid the screen out mid-gesture and ate the scroll. Until it is rebuilt as a
        // single scrolling container, the hero stays whole and the list keeps the gesture.

        binding.contentRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) pauseHeroRotation()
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

        // The bar floats over the page. The page keeps room for it, the capsule clears the gesture
        // area, and the rows pass under the fade above it instead of being cut off.
        val navSpace = (BAR_HEIGHT_DP + BAR_MARGIN_DP) * resources.displayMetrics.density
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.navHost) { view, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout()
            )
            val gesture = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemGestures() or
                    androidx.core.view.WindowInsetsCompat.Type.systemBars()
            ).bottom
            view.setPadding(0, 0, 0, gesture)
            // The top row sits inside the artwork, and the artwork runs under the status bar by
            // design. It takes the inset here as well as on its own listener: whichever view the
            // dispatch reaches first, the row ends up below the clock rather than under it.
            heroView.heroTopRow.setPadding(0, bars.top, 0, 0)
            binding.stickyBar.setPadding(0, bars.top, 0, 0)
            val bottom = (navSpace + gesture + 12 * resources.displayMetrics.density).toInt()
            binding.contentRecycler.setPadding(
                binding.contentRecycler.paddingLeft,
                binding.contentRecycler.paddingTop,
                binding.contentRecycler.paddingRight,
                bottom
            )
            insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(binding.navHost)
        // The ends are true semicircles, so the radius is half the height: the bar grows with the
        // font scale, and a fixed radius would leave it a rounded rectangle at the larger sizes.
        binding.bottomNav.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> roundBar(view) }
        binding.bottomNav.post { roundBar(binding.bottomNav) }
        // One family: the destination that is not the current one is outlined, the current one is
        // filled. The menu's own selector does not see the item's checked state on every version of
        // the component, so the swap is made here, where the selection is known for certain.
        paintNavIcons()
        // Tapping the tab he is already on takes him back to the top of it.
        binding.bottomNav.setOnItemReselectedListener {
            binding.contentRecycler.smoothScrollToPosition(0)
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            // The selection is already the new one when this runs, so the icons are repainted here.
            binding.bottomNav.post { paintNavIcons() }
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

                    searchOpen -> closeSearch()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        showSection(lastSection())
        UpdateChecker.check(this, announceWhenCurrent = false)
    }

    override fun onPause() {
        super.onPause()
        // Nothing animates while the screen is not the one being looked at.
        if (::binding.isInitialized) stopHeroRotation()
        if (::binding.isInitialized) downloadsTicker.removeCallbacks(downloadsTick)
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) startHeroRotation()
        // Back from anywhere, the badge tells the truth about what is still moving.
        if (::binding.isInitialized) refreshDownloadsBadge()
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
        heroView.accountChip.text = active.label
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

    /** A chart poster is not a title yet: it may answer to several entries in the catalogue. */
    private fun openTrend(card: TrendCard) {
        if (card.matches.isEmpty()) return
        val choices = card.matches.map { item ->
            TrendChoice(
                title = listOfNotNull(item.title, item.subtitle?.takeIf { it.isNotBlank() })
                    .joinToString(" · "),
                category = posterCategoryName(item.categoryId)
            )
        }
        trendChooser(this, choices.size, choices) { which ->
            card.matches.getOrNull(which)?.let { openPoster(it) }
        }
    }

    /** The category's own name, for the line under a title in the chooser. */
    private fun posterCategoryName(id: String): String? {
        if (id.isBlank()) return null
        val categories = tabs[if (section == Section.SERIES) Section.SERIES else Section.MOVIES]
            ?.categories
            .orEmpty()
        return categories.firstOrNull { it.id == id }?.name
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
        // Continue watching is a way back into a title, not a play button: a film or an episode
        // opens its own page, where he reads what it is and decides to play. A live channel has no
        // such page, so it still starts straight away.
        if (startWideTap(this, wideTap(card, ::seriesIdFor))) return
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
                // The card's line already carries a time left; storing it again would double it
                // on the next visit to the row.
                subtitle = withoutTimeLeft(this, card.subtitle),
                image = card.image,
                url = url
            )
        )
    }

    /**
     * The show behind an episode card. Newer cards carry the id; a card saved before it was
     * stored is matched by the show's name in the catalogue that is already loaded.
     */
    private fun seriesIdFor(name: String): String? {
        val wanted = name.trim()
        if (wanted.isEmpty()) return null
        val lists = listOfNotNull(
            tabs[Section.SERIES]?.posterGroups?.values?.flatten(),
            searchSeries
        )
        return lists.asSequence().flatten()
            .firstOrNull { it.isSeries && it.title.equals(wanted, ignoreCase = true) }
            ?.id
    }

    /** The dot on the downloads icon: shown while anything is running or waiting. */
    private fun refreshDownloadsBadge() {
        if (!::account.isInitialized) return
        val active = DownloadStore(this, account.id).all().any {
            it.state == DownloadState.RUNNING || it.state == DownloadState.QUEUED
        }
        heroView.downloadsBadge.visibility = if (active) View.VISIBLE else View.GONE
        downloadsTicker.removeCallbacks(downloadsTick)
        if (active) downloadsTicker.postDelayed(downloadsTick, 2500L)
    }

    private val downloadsTick = object : Runnable {
        override fun run() = refreshDownloadsBadge()
    }
    private val downloadsTicker = android.os.Handler(android.os.Looper.getMainLooper())

    private fun openDownloads() {
        closeDrawer()
        DownloadsActivity.start(this)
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

    /**
     * How far the hero has given way, 0 at rest and 1 fully collapsed: a continuous fraction of the
     * list's own scroll, so the motion follows the finger instead of jumping at a threshold.
     */
    /** The hero is attached to the list's first item when that item binds. */
    private fun attachHero(slot: android.widget.FrameLayout) {
        val root = heroView.root
        if (root.parent === slot) return
        (root.parent as? android.view.ViewGroup)?.removeView(root)
        slot.addView(
            root,
            android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        // The artwork moved to a new parent, so its row asks for the window's insets again: the top
        // of the screen is measured once more here rather than trusted to an earlier dispatch.
        slot.post {
            val insets = androidx.core.view.ViewCompat.getRootWindowInsets(binding.rootView)
            if (insets != null) {
                val bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                        androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                )
                heroView.heroTopRow.setPadding(0, bars.top, 0, 0)
            }
        }
    }

    /** The hero's drawing as it leaves: no layout, no measurement, only what is on the screen. */
    private fun fadeHeroWithScroll(recycler: RecyclerView) {
        val manager = recycler.layoutManager as? LinearLayoutManager ?: return
        val top = manager.findViewByPosition(0)?.top ?: return
        val full = resources.getDimensionPixelSize(R.dimen.hero_height).toFloat().coerceAtLeast(1f)
        val out = (-top / full).coerceIn(0f, 1f)
        heroView.root.alpha = (1f - out * 0.9f).coerceIn(0.1f, 1f)
        heroView.root.scaleX = 1f - 0.05f * out
        heroView.root.scaleY = 1f - 0.05f * out
        heroView.root.translationY = -full * 0.05f * out
    }

    /**
     * The bar takes the top once the hero is gone: the crossing is the hero's own bottom edge leaving
     * the viewport. The change is applied when it flips, once, so the list is never relaid out frame
     * after frame. While the search screen is up there is no bar at all: the field owns the top.
     */
    /** Outlined for the destinations that are not current, filled for the one that is. */
    private fun paintNavIcons() {
        val current = binding.bottomNav.selectedItemId
        for (id in intArrayOf(R.id.tab_live, R.id.tab_movies, R.id.tab_series, R.id.tab_settings)) {
            val filled = when (id) {
                R.id.tab_live -> R.drawable.ic_tv_filled
                R.id.tab_movies -> R.drawable.ic_movie
                R.id.tab_series -> R.drawable.ic_series
                else -> R.drawable.ic_settings
            }
            val outlined = when (id) {
                R.id.tab_live -> R.drawable.ic_tv_outline
                R.id.tab_movies -> R.drawable.ic_movie_outline
                R.id.tab_series -> R.drawable.ic_series_outline
                else -> R.drawable.ic_settings_outline
            }
            binding.bottomNav.menu.findItem(id)?.setIcon(if (id == current) filled else outlined)
        }
    }

    /** Half the height on every corner: the capsule's ends are semicircles whatever the height is. */
    private fun roundBar(view: View) {
        if (view.height <= 0) return
        val half = view.height / 2f
        val density = resources.displayMetrics.density
        when (val background = view.background?.mutate()) {
            // The capsule is a fill with two halo layers outside it; each end is a semicircle, so
            // each layer's radius is its own half height.
            is android.graphics.drawable.LayerDrawable -> {
                val radii = floatArrayOf(half + 3f * density, half + 1.5f * density, half)
                for (index in 0 until background.numberOfLayers) {
                    val layer = background.getDrawable(index) as? android.graphics.drawable.GradientDrawable
                        ?: continue
                    val radius = radii.getOrElse(index) { half }
                    if (layer.cornerRadius != radius) layer.cornerRadius = radius
                }
            }

            is android.graphics.drawable.GradientDrawable ->
                if (background.cornerRadius != half) background.cornerRadius = half

            else -> Unit
        }
    }

    private fun updateHeroBar(recycler: RecyclerView) {
        if (searchOpen) return
        // Where the hero actually is, not an estimate of how far the list has gone: a grid's scroll
        // offset is averaged across its children, so a tall hero among short rows made the crossing
        // arrive late. Once the item is recycled there is no position, and that means it is gone.
        val manager = recycler.layoutManager as? LinearLayoutManager ?: return
        val itemHeight = heroView.root.height.takeIf { it > 0 }
            ?: resources.getDimensionPixelSize(R.dimen.hero_height)
        val first = manager.findFirstVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION) return
        val heroItem = manager.findViewByPosition(0)
        val gone = when {
            heroItem != null -> heroItem.top + itemHeight <= 0
            // Its row is no longer laid out at all: the list has moved past it.
            first > 0 -> true
            // Laid out but the hero's row is not among the children yet: fall back to the offset.
            else -> recycler.computeVerticalScrollOffset() >= itemHeight
        }
        if (gone == heroBarShown) return
        heroBarShown = gone
        // The bar sits over the list and never changes its height, so showing it cannot change the
        // scroll offset and the state cannot flicker back and forth. Its own alpha is set here too:
        // the space was being reserved while the contents stayed at the alpha the old collapse left.
        binding.stickyBar.alpha = if (gone) 1f else 0f
        binding.stickyBar.visibility = if (gone) View.VISIBLE else View.GONE
        // The rows pass under the bar and fade into it rather than being pushed down: padding the
        // list would move the very thing this decision is read from, so the crossing could flip
        // back and forth on the boundary. The bar's own background and fade do that work instead,
        // and nothing about the list's layout changes on the crossing.
    }

    /** What the finger has done: the only input the collapse has, down or up. */
    internal fun heroScrolled(dy: Int) {
        if (dy == 0) return
        heroOffset = (heroOffset + dy).coerceIn(0f, heroCollapseDistance())
        applyHeroCollapse(heroOffset / heroCollapseDistance())
    }

    /** The list came to rest: at the top the screen is exactly what it is at rest. */
    internal fun heroSettled(atTop: Boolean, atBottom: Boolean = false) {
        if (atTop) {
            heroOffset = 0f
            applyHeroCollapse(0f)
        } else if (atBottom || heroOffset >= heroCollapseDistance()) {
            heroOffset = heroCollapseDistance()
            applyHeroCollapse(1f)
        }
    }

    /** True when the list has no more to give: its content fits, or it is at the end. */
    private fun atEnd(recycler: RecyclerView): Boolean {
        val range = recycler.computeVerticalScrollRange() - recycler.height
        if (range <= 0) return true
        return recycler.computeVerticalScrollOffset() >= range - 1
    }

    /** How far the finger travels before the hero has given all of its room away. */
    private fun heroCollapseDistance(): Float {
        val wanted = resources.getDimensionPixelSize(R.dimen.hero_height) * 0.55f
        // A tab whose list is shorter than that distance still has to finish the collapse, so the
        // distance never exceeds what the list can actually scroll.
        val range = binding.contentRecycler.computeVerticalScrollRange() -
            binding.contentRecycler.height
        val usable = if (range > 0) minOf(wanted, range.toFloat()) else wanted
        return usable.coerceAtLeast(1f)
    }

    /** The one place the hero's size and the sticky bar's presence are decided. */
    internal fun applyHeroCollapse(fraction: Float) {
        if (!::binding.isInitialized) return
        val collapsed = fraction.coerceIn(0f, 1f)
        heroCollapse = collapsed
        val full = resources.getDimensionPixelSize(R.dimen.hero_height)
        // It keeps a sliver rather than going to nothing: a view that vanishes makes the rows jump.
        // It gives up its room faster than it fades, so there is never a band of empty dark where
        // the artwork used to be.
        // The hero's room moves in a handful of steps, its drawing moves with every pixel of scroll:
        // a relayout on each scroll frame is what stutters on a small phone.
        val step = (collapsed * HERO_HEIGHT_STEPS).toInt() / HERO_HEIGHT_STEPS
        val height = (full * (1f - step)).toInt()
        if (heroView.hero.layoutParams.height != height) {
            heroView.hero.layoutParams.height = height
            heroView.hero.requestLayout()
        }
        // Drawing only from here: no measure, no layout, no child touched.
        // The hero's own controls leave first, so the sticky bar takes over a clear top rather than
        // sharing it: two search buttons and two titles over each other reads as a fault.
        val scale = 1f - 0.08f * collapsed
        heroView.hero.scaleX = scale
        heroView.hero.scaleY = scale
        heroView.hero.translationY = -full * 0.04f * collapsed
        heroView.hero.alpha = (1f - collapsed * 2.4f).coerceIn(0f, 1f)
        heroView.heroDots.alpha = (1f - collapsed * 2.4f).coerceIn(0f, 1f)
        heroView.heroTopRow.alpha = (1f - collapsed * 3f).coerceIn(0f, 1f)
        binding.stickyBar.alpha = ((collapsed - 0.42f) / 0.45f).coerceIn(0f, 1f)
        binding.stickyBar.visibility = if (collapsed > 0.4f) View.VISIBLE else View.GONE
    }

    private fun showSection(next: Section) {
        saveScroll()
        section = next
        heroOffset = 0f
        heroBarShown = false
        binding.stickyBar.visibility = View.GONE
        applyHeroCollapse(0f)
        seeAll = null
        pinned = null
        rememberLast()
        query = ""
        binding.searchField.setText("")
        binding.searchClear.visibility = View.GONE
        val tab = tabs.getOrPut(next) { Tab() }
        binding.contentRecycler.layoutManager = gridManager()
        binding.contentRecycler.adapter = homeAdapter
        if (tab.loaded) {
            render()
        } else {
            heroView.headerTitle.text = sectionTitle(next)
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
        if (category.id == PIN_TREND) {
            TrendingActivity.start(this)
            return
        }
        if (category.id.startsWith(PIN_PREFIX)) {
            saveScroll()
            pinned = category.id
            seeAll = null
            query = ""
            shown = PAGE_SIZE
            drawerAdapter.select(category.id)
            if (category.id == PIN_FAVOURITES) ensureSearchCatalogues()
            render()
            binding.contentRecycler.scrollToPosition(0)
            return
        }
        pinned = null
        val tab = tabs.getOrPut(section) { Tab() }
        rememberLast()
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

    // region refresh menu

    /**
     * The refresh icon opens a small menu instead of refreshing straight away: when the catalogue
     * was last read, the one primary action, and how often to read it. One setting for the app.
     */
    private fun toggleRefreshMenu() {
        if (refreshMenu != null) {
            closeRefreshMenu()
            return
        }
        val view = layoutInflater.inflate(R.layout.popup_refresh, binding.menuHost, false)
        view.layoutDirection = View.LAYOUT_DIRECTION_LOCALE
        binding.menuHost.removeAllViews()
        binding.menuHost.addView(view)
        bindRefreshMenu(view)
        binding.menuScrim.visibility = View.VISIBLE
        binding.menuHost.visibility = View.VISIBLE
        refreshMenu = view
        placeRefreshMenu(view)
    }

    private fun closeRefreshMenu() {
        refreshMenu = null
        binding.menuHost.removeAllViews()
        binding.menuHost.visibility = View.GONE
        binding.menuScrim.visibility = View.GONE
    }

    /**
     * Under the refresh icon, on the icon's own side of the screen, and never past the edge in
     * either direction.
     */
    private fun placeRefreshMenu(view: View) {
        val width = (248 * resources.displayMetrics.density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED
        )
        val anchor = heroView.refreshButton
        val screen = resources.displayMetrics.widthPixels
        val rtl = isRtlLayout()
        // Flush with the header's own edge on that side, which is where the icon lives, and never
        // past either edge of the screen.
        val left = (screen - width - 8).coerceAtLeast(8)
        val top = anchor.getLocationOnScreen(IntArray(2).also { anchor.getLocationOnScreen(it) })
            .let { _ ->
                val y = IntArray(2).also { anchor.getLocationOnScreen(it) }[1]
                y + anchor.height + (4 * resources.displayMetrics.density).toInt()
            }
        val params = binding.menuHost.layoutParams as android.widget.FrameLayout.LayoutParams
        params.width = width
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        // Absolute gravity, so the margin is the same edge in both reading directions and the
        // panel cannot be pushed off the screen by the layout mirroring itself.
        params.gravity = android.view.Gravity.TOP or android.view.Gravity.LEFT
        params.leftMargin = left
        params.topMargin = top
        binding.menuHost.layoutParams = params
    }

    private fun bindRefreshMenu(view: View) {
        view.findViewById<TextView>(R.id.lastUpdated).text = lastUpdatedText()
        view.findViewById<View>(R.id.refreshNow).setOnClickListener {
            closeRefreshMenu()
            refresh(section, silent = true)
        }
        val rows = listOf(
            Triple(R.id.intervalHourly, R.id.checkHourly, R.id.labelHourly),
            Triple(R.id.intervalDaily, R.id.checkDaily, R.id.labelDaily),
            Triple(R.id.intervalThreeDays, R.id.checkThreeDays, R.id.labelThreeDays)
        )
        val values = listOf(
            RefreshSettings.HOURLY,
            RefreshSettings.DAILY,
            RefreshSettings.THREE_DAYS
        )
        for ((index, row) in rows.withIndex()) {
            val chosen = values[index] == refreshSettings.interval
            val check = view.findViewById<TextView>(row.second)
            val label = view.findViewById<TextView>(row.third)
            check.visibility = if (chosen) View.VISIBLE else View.GONE
            label.setTextColor(getColor(if (chosen) R.color.accent else R.color.text))
            view.findViewById<View>(row.first).setOnClickListener {
                refreshSettings.interval = values[index]
                closeRefreshMenu()
                val tab = tabs[section]
                val stale = tab == null || !tab.loaded ||
                    System.currentTimeMillis() - refreshSettings.lastRefreshAt >
                    refreshSettings.intervalMs()
                if (stale) refresh(section, silent = true)
            }
        }
    }

    /** When the catalogue was last read, in words: "Last updated 5 min ago", or never. */
    private fun lastUpdatedText(): String {
        val at = refreshSettings.lastRefreshAt
        if (at <= 0L) return getString(R.string.updated_never)
        val minutes = (System.currentTimeMillis() - at) / 60_000L
        if (minutes < 1L) return getString(R.string.updated_just_now)
        val ago = when {
            minutes < 60L -> resources.getQuantityString(
                R.plurals.minutes_ago,
                minutes.toInt(),
                num(minutes.toInt())
            )

            minutes < 24L * 60L -> {
                val hours = (minutes / 60L).toInt()
                resources.getQuantityString(R.plurals.hours_ago, hours, num(hours))
            }

            else -> {
                val days = (minutes / (24L * 60L)).toInt()
                resources.getQuantityString(R.plurals.days_ago, days, num(days))
            }
        }
        return getString(R.string.updated_ago, ago)
    }

    // endregion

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

        drawerAll = pinnedRows() + (tab?.categories ?: emptyList())
        drawerAdapter.submit(drawerAll, pinned ?: tab?.selected, countsFor(tab) + pinnedCounts())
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
            pinnedRows() + drawerAll.filter {
                !it.id.startsWith(PIN_PREFIX) && it.name.contains(trimmed, ignoreCase = true)
            }
        }
        drawerAdapter.submit(filtered, pinned ?: tab?.selected, countsFor(tab) + pinnedCounts())
        if (trimmed.isEmpty()) {
            val selected = drawerAdapter.selectedPosition()
            if (selected > 0) binding.drawerRecycler.scrollToPosition(selected)
        }
    }

    /** The drawer's own four rows: what he saved, what is trending, what is new, what he watched. */
    private fun pinnedRows(): List<Category> = listOf(
        Category(PIN_TREND, getString(R.string.pin_trend)),
        Category(PIN_FAVOURITES, getString(R.string.pin_favourites)),
        Category(PIN_WATCHED, getString(R.string.pin_watched))
    )

    private fun pinnedTitle(pin: String): String = when (pin) {
        PIN_FAVOURITES -> getString(R.string.pin_favourites)
        PIN_TREND -> getString(R.string.pin_trend)
        PIN_RECENT -> getString(R.string.pin_recent)
        else -> getString(R.string.pin_watched)
    }

    /** Each of the four counts its own list, for the section on the screen. */
    private fun pinnedCounts(): Map<String, Int> {
        val tab = tabs[section]
        val trend = if (section == Section.SERIES) seriesTrends else movieTrends
        val recent = when {
            tab == null -> 0
            section == Section.LIVE -> liveRecentlyAdded(tab, Int.MAX_VALUE).size
            else -> recentlyAdded(tab, RECENT_WINDOW).size
        }
        return mapOf(
            PIN_FAVOURITES to userData.favourites().size,
            PIN_RECENT to recent,
            PIN_WATCHED to watchedCards().size
        )
    }

    private fun countsFor(tab: Tab?): Map<String, Int> {
        if (tab == null) return emptyMap()
        val groups: Map<String, List<*>> =
            if (section == Section.LIVE) tab.channelGroups else tab.posterGroups
        val counts = HashMap<String, Int>()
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
        val tab = tabs.getOrPut(target) { Tab() }
        if (tab.selected == null && target == section) tab.selected = savedCategory()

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
                if (System.currentTimeMillis() - cached.savedAt > refreshSettings.intervalMs()) {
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
                    ext = item.container ?: "mp4",
                    rating = item.rating,
                    year = item.year,
                    genre = item.genre,
                    plot = item.plot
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
        tab.recent = null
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
                tab.recent = null
                withContext(Dispatchers.IO) {
                    runCatching { catalogue.save(accountKey, target.name, data.categories, itemsFor(data)) }
                }
                if (target == section && (!silent || previous != tab.signature)) {
                    if (silent) saveScroll()
                    render()
                }
                refreshSettings.lastRefreshAt = System.currentTimeMillis()
                // The chart is filtered against this kind's own catalogue, so it is read as soon
                // as that catalogue is on the phone: the other tab has nothing to do with it.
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
        heroView.refreshProgress.visibility = if (active) View.VISIBLE else View.GONE
        heroView.refreshButton.visibility = if (active) View.INVISIBLE else View.VISIBLE
    }

    private fun itemsFor(data: Loaded): List<CatalogueStore.Item> = when (data) {
        is Loaded.Channels -> data.groups[ALL].orEmpty().map {
            CatalogueStore.Item(it.id, it.name, it.icon, it.epgChannelId, it.categoryId.orEmpty(), it.added)
        }

        is Loaded.Posters -> data.groups[ALL].orEmpty().map {
            CatalogueStore.Item(
                it.id, it.title, it.image, it.subtitle, it.categoryId, it.added, it.ext,
                it.rating, it.year, it.genre, it.plot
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
                    subtitle = listOfNotNull(movie.year, stars(movie.rating))
                        .joinToString(" · ")
                        .ifBlank { null },
                    isSeries = false,
                    categoryId = movie.categoryId.orEmpty(),
                    added = movie.added,
                    rating = movie.ratingValue,
                    ext = movie.containerExtension,
                    year = movie.year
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
                    backdrop = series.backdrop,
                    subtitle = listOfNotNull(series.year, series.genre)
                        .joinToString(" · ")
                        .ifBlank { null },
                    isSeries = true,
                    categoryId = series.categoryId.orEmpty(),
                    added = series.added,
                    rating = series.ratingValue,
                    year = series.year,
                    genre = series.genre,
                    plot = series.plot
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
        val seenShows = HashSet<String>()
        // The full list asks for no limit, which is Int.MAX_VALUE: pre-sizing with that threw
        // before a single card was added. Pre-size with something sane and let the list grow.
        val out = ArrayList<WideCard>(minOf(cap, 64))
        for (recent in userData.recents()) {
            if (recent.type != type) continue
            if (section != Section.LIVE && !recent.resumable) continue
            // A show he is two episodes into is one card, not two: the episode he watched last
            // stands for the show, with its own progress. A film is always its own card.
            if (recent.type == "episode") {
                val show = recent.seriesId?.takeIf { it.isNotBlank() } ?: recent.title
                if (!seenShows.add(show)) continue
            }
            out.add(
                WideCard(
                    type = recent.type,
                    id = recent.id,
                    ext = recent.ext,
                    title = recent.title,
                    subtitle = subtitleFor(recent),
                    image = recent.image,
                    progress = recent.progress,
                    showProgress = section != Section.LIVE,
                    seriesId = recent.seriesId
                )
            )
            if (out.size >= cap) break
        }
        return out
    }

    private fun subtitleFor(recent: Recent): String? {
        val minutes = ((recent.durationMs - recent.positionMs) / 60_000L).toInt()
        val left = if (recent.durationMs > 0L && minutes > 0) {
            resources.getQuantityString(R.plurals.minutes_left, minutes, num(minutes))
        } else {
            null
        }
        return listOfNotNull(withoutTimeLeft(this, recent.subtitle), left)
            .distinct()
            .joinToString(" · ")
            .ifBlank { null }
    }

    /**
     * The newest titles, worked out once when the catalogue arrives and kept, so a screen never
     * sorts tens of thousands of titles just to draw a row of twelve.
     */
    private fun recentlyAdded(tab: Tab, cap: Int = ROW_CAP): List<PosterItem> {
        val newest = tab.recent ?: sortedPosters(tab)
            .filter { (it.added ?: 0L) > 0L }
            .sortedByDescending { it.added }
            .also { tab.recent = it }
        if (newest.size < 2) return emptyList()
        return newest.take(cap)
    }

    private fun topRated(tab: Tab, cap: Int = ROW_CAP): List<PosterItem> {
        val list = sortedPosters(tab).filter { (it.rating ?: 0.0) > 0.0 }
        if (list.size < 2) return emptyList()
        return list.sortedByDescending { it.rating }.take(cap)
    }

    /** Top rated first when there is enough of it, then the panel's own categories in its order. */
    private fun shelves(tab: Tab): List<Pair<String, List<PosterItem>>> {
        val out = ArrayList<Pair<String, List<PosterItem>>>()
        val top = topRated(tab, Int.MAX_VALUE)
        if (top.size >= SHELF_MIN) out.add(getString(R.string.top_rated) to top)
        for (category in tab.categories) {
            if (out.size >= MAX_SHELVES) break
            if (category.id == ALL) continue
            val items = tab.posterGroups[category.id].orEmpty()
            if (items.size < SHELF_MIN) continue
            out.add(category.name to items)
        }
        return out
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

    /**
     * One of the drawer's four screens, in the content area the rows already use: a way back, then
     * the list itself. A favourite resolves against the catalogues on the phone, so a heart he
     * tapped on Movies is still there when he opens the list from Series.
     */
    private fun buildPinned(pin: String, tab: Tab, out: MutableList<HomeItem>) {
        out.add(HomeItem.Back(pinnedTitle(pin)))
        when (pin) {
            PIN_FAVOURITES -> {
                val items = favouriteItems()
                if (items.isEmpty()) {
                    out.add(HomeItem.Note(getString(R.string.pin_favourites_empty)))
                } else {
                    items.forEach {
                        when (it) {
                            is LiveChannel -> out.add(HomeItem.ChannelLine(it))
                            is PosterItem -> out.add(HomeItem.PosterCell(it))
                            else -> Unit
                        }
                    }
                }
            }

            PIN_TREND -> {
                val isSeries = section == Section.SERIES
                val cards = if (isSeries) seriesTrends else movieTrends
                val status = trendStore.status(isSeries)
                when {
                    cards.isNotEmpty() -> cards.forEach { out.add(HomeItem.PosterCell(it.poster)) }
                    trendsReading.contains(isSeries) ->
                        out.add(HomeItem.Note(getString(R.string.trend_reading)))

                    status.read == TrendRead.FAILED -> out.add(
                        HomeItem.Note(trendFailedText(status.reason), trendRetryKey(isSeries))
                    )

                    status.read == TrendRead.OK ->
                        out.add(HomeItem.Note(getString(R.string.trend_none_match)))

                    else -> out.add(HomeItem.Note(getString(R.string.trend_reading)))
                }
            }

            PIN_RECENT -> {
                val recent = if (section == Section.LIVE) {
                    liveRecentlyAdded(tab, Int.MAX_VALUE)
                } else {
                    recentlyAdded(tab, RECENT_WINDOW).map { poster ->
                        WideCard(
                            type = if (poster.isSeries) "series" else "movie",
                            id = poster.id,
                            ext = poster.ext,
                            title = poster.title,
                            subtitle = poster.subtitle,
                            image = poster.image,
                            progress = 0f,
                            showProgress = false
                        )
                    }
                }
                if (recent.isEmpty()) {
                    out.add(HomeItem.Note(getString(R.string.pin_recent_empty)))
                } else {
                    recent.forEach { out.add(HomeItem.ResumeCell(it)) }
                }
            }

            else -> {
                val watched = watchedCards()
                if (watched.isEmpty()) {
                    out.add(HomeItem.Note(getString(R.string.pin_watched_empty)))
                } else {
                    watched.forEach { out.add(HomeItem.ResumeCell(it)) }
                }
            }
        }
    }

    /** Everything this section has watched, finished or not, newest first. */
    private fun watchedCards(): List<WideCard> {
        val type = when (section) {
            Section.LIVE -> "live"
            Section.MOVIES -> "movie"
            Section.SERIES -> "episode"
        }
        return userData.recents().filter { it.type == type }.map { recent ->
            WideCard(
                type = recent.type,
                id = recent.id,
                ext = recent.ext,
                title = recent.title,
                subtitle = subtitleFor(recent),
                image = recent.image,
                progress = recent.progress,
                showProgress = section != Section.LIVE,
                seriesId = recent.seriesId
            )
        }
    }

    /** His hearts, as the titles and channels they point at, resolved on the phone. */
    private fun favouriteItems(): List<Any> {
        val keys = userData.favourites()
        if (keys.isEmpty()) return emptyList()
        val catalogues = ArrayList<PosterItem>()
        searchMovies?.let { catalogues.addAll(it) }
        searchSeries?.let { catalogues.addAll(it) }
        if (searchMovies == null) {
            catalogues.addAll(tabs[Section.MOVIES]?.posterGroups?.get(ALL).orEmpty())
        }
        if (searchSeries == null) {
            catalogues.addAll(tabs[Section.SERIES]?.posterGroups?.get(ALL).orEmpty())
        }
        val posters = catalogues.filter { keys.contains(it.key) }.distinctBy { it.key }
        val channels = tabs[Section.LIVE]?.channelGroups?.get(ALL).orEmpty()
            .filter { keys.contains("live:" + it.id) }
        return channels + posters
    }

    private fun buildItems(tab: Tab): List<HomeItem> {
        val out = ArrayList<HomeItem>()
        // The search screen starts empty: no home rows show through under the field.
        if (searchOpen && query.isEmpty()) return out
        // The hero leads the page, in the list, so it leaves with the scroll instead of above it.
        if (query.isEmpty() && seeAll == null && pinned == null) out.add(HomeItem.Hero)
        if (query.isNotEmpty()) {
            // One search, every kind: the channels, the movies and the series that match, each
            // under its own heading, so a name is never missed because it sat in another tab.
            val q = query
            val perKind = if (shown > SEARCH_PER_KIND) SEARCH_PER_KIND else shown
            // Every heading carries how many matches it has, so a section never looks short
            // because only its first few are on the screen.
            val liveTab = tabs[Section.LIVE] ?: tab
            val pool = if (section == Section.LIVE) {
                liveCategory?.let { id -> liveTab.channelGroups[id].orEmpty() }
                    ?: channelsOf(liveTab)
            } else {
                channelsOf(liveTab)
            }
            val channels = pool.filter { it.name.contains(q, ignoreCase = true) }
            if (channels.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.search_channels), null, channels.size))
                channels.take(perKind).forEach { out.add(HomeItem.ChannelLine(it)) }
            }
            val movies = (searchMovies ?: sortedPosters(tabs[Section.MOVIES] ?: tab))
                .filter { !it.isSeries && it.title.contains(q, ignoreCase = true) }
            if (movies.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.search_movies), null, movies.size))
                movies.take(perKind).forEach { out.add(HomeItem.PosterCell(it)) }
            }
            val series = (searchSeries ?: sortedPosters(tabs[Section.SERIES] ?: tab))
                .filter { it.isSeries && it.title.contains(q, ignoreCase = true) }
            if (series.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.search_series), null, series.size))
                series.take(perKind).forEach { out.add(HomeItem.PosterCell(it)) }
            }
            return out
        }

        val pin = pinned
        if (pin != null) {
            buildPinned(pin, tab, out)
            return out
        }

        // A category is a branch off its tab's home: its own heading, the row he left off in, then
        // that category's titles a page at a time.
        val category = tab.selected
        if (category != null) {
            val total = if (section == Section.LIVE) channelsOf(tab).size else postersOf(tab).size
            out.add(HomeItem.Header(currentTitle(tab), null, total))
            addWatchedRow(tab, out)
            if (section == Section.LIVE) {
                channelsOf(tab).take(shown).forEach { out.add(HomeItem.ChannelLine(it)) }
            } else {
                sortedPosters(tab).take(shown).forEach { out.add(HomeItem.PosterCell(it)) }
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

        addWatchedRow(tab, out)

        // The section follows the tab it sits on: shows on Series, films on Movies. The drawer's own
        // screen is untouched and still shows the whole chart.
        if (section == Section.MOVIES || section == Section.SERIES) addTrendingRows(out)

        if (section == Section.LIVE) {
            // One category at a time, three to a row: the picker sits beside the heading, so the
            // whole screen is the category he is in instead of every category stacked down it.
            val cats = tab.channelGroups.filterKeys { it != ALL }.filterValues { it.isNotEmpty() }
            val chosen = liveCategory?.takeIf { cats.containsKey(it) } ?: cats.keys.firstOrNull()
            if (chosen != null) {
                liveCategory = chosen
                val name = tab.categories.firstOrNull { it.id == chosen }?.name
                    ?: getString(R.string.live_channels)
                out.add(HomeItem.LiveBar(name))
                val keys = userData.favourites()
                cats[chosen].orEmpty().take(shown).forEach { channel ->
                    out.add(HomeItem.ChannelTile(channel, keys.contains("live:" + channel.id)))
                }
                // The newest channels keep their own row, after the grid, so the grid itself sits
                // directly under the heading instead of below three other rows.
                val fresh = liveRecentlyAdded(tab)
                if (fresh.isNotEmpty()) {
                    out.add(HomeItem.Header(getString(R.string.recently_added), ROW_RECENT))
                    out.add(HomeItem.Resumes(fresh))
                }
            }
        } else {
            val recent = recentlyAdded(tab)
            if (recent.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.recently_added), ROW_RECENT))
                out.add(HomeItem.PosterRow(recent))
            }
        }
        return out
    }

    /**
     * The row he left off in, at the top of a home and of every category: what he was watching, or
     * the channels he watched last on Live. It comes from his own history, so it costs nothing.
     */
    private fun addWatchedRow(tab: Tab, out: MutableList<HomeItem>) {
        if (section == Section.LIVE) {
            val watched = watchedCards()
            if (watched.isNotEmpty()) {
                out.add(HomeItem.Header(getString(R.string.pin_watched), null, watched.size))
                out.add(HomeItem.Resumes(watched.take(ROW_CAP)))
            }
            return
        }
        val continueRow = continueCards()
        if (continueRow.isNotEmpty()) {
            out.add(HomeItem.Header(getString(R.string.continue_watching), ROW_CONTINUE))
            out.add(HomeItem.Resumes(continueRow))
        }
    }

    /**
     * One kind's row, from that kind's own catalogue. What was read last time shows at once; the
     * chart is re-read in the background when the saved copy is a day old, and a read that fails
     * leaves the reason on the row instead of an empty space.
     */
    private fun loadTrends(isSeries: Boolean) {
        val target = if (isSeries) Section.SERIES else Section.MOVIES
        val tab = tabs[target] ?: return
        if (!tab.loaded) return
        val catalogue = sortedPosters(tab)
        val saved = trendStore.entries(isSeries)
        val asked = trendsAsked.contains(isSeries)
        val reading = trendsReading.contains(isSeries)
        if (saved.isEmpty()) {
            if (!asked && !reading) readTrends(isSeries, catalogue)
            return
        }
        lifecycleScope.launch {
            setTrends(isSeries, withContext(Dispatchers.Default) { trendCards(saved, catalogue) })
            render()
            val stale = trendStore.isStale(isSeries)
            if (!asked && !reading && stale) readTrends(isSeries, catalogue)
        }
    }

    private fun readTrends(isSeries: Boolean, catalogue: List<PosterItem>) {
        if (!trendsAsked.add(isSeries)) return
        trendsReading.add(isSeries)
        render()
        lifecycleScope.launch {
            val result = TrendReader.read(api, isSeries)
            trendsReading.remove(isSeries)
            val entries = result.getOrNull()
            if (entries == null) {
                val error = result.exceptionOrNull() ?: Exception(TrendReader.DATA)
                trendStore.markFailed(isSeries, TrendReader.reason(error))
            } else {
                val cards = withContext(Dispatchers.Default) { trendCards(entries, catalogue) }
                trendStore.save(isSeries, entries)
                setTrends(isSeries, cards)
            }
            render()
        }
    }

    /**
     * The section: one heading, then each provider's list with five posters and the line that says
     * how many of that list's titles his catalogue holds. A list with nothing he can open is left
     * out rather than drawn empty.
     */
    private fun addTrendingRows(out: MutableList<HomeItem>) {
        // A screen that was rebuilt, or a tab that comes back to this one, takes the rows that are
        // already worked out instead of starting from an empty gap of its own.
        if (trendRows.isEmpty()) {
            val warm = TrendSession.get(TrendSession.key(accountKey, trendingLanguage))
            if (warm != null && warm.rows.isNotEmpty()) {
                trendRows.putAll(warm.rows)
                trendingAsked = true
                trendingDone = true
            }
        }
        if (trendRows.isEmpty()) {
            if (!trendingAsked) loadTrending()
            // While the index and the day's lists are being read, the section says it is reading
            // rather than leaving a gap where it will be.
            if (trendingAsked && !trendingDone && trendingFailed == 0) {
                out.add(HomeItem.Header(getString(R.string.trending_section), null))
                out.add(HomeItem.Note(getString(R.string.trending_loading), null))
                return
            }
            // A section that cannot be read says so, in the place it would have been.
            if (trendingDone && trendingFailed > 0) {
                out.add(HomeItem.Header(getString(R.string.trending_section), null))
                out.add(
                    HomeItem.Note(getString(R.string.trending_failed), ROW_TREND_RETRY + "lists")
                )
            }
            return
        }
        val seriesOnly = section == Section.SERIES
        val ready = TREND_PROVIDERS.mapNotNull { provider ->
            val row = trendRows[provider.key] ?: return@mapNotNull null
            // One chart, read once, drawn for the tab it is on: a film has no business on the
            // Series tab and a show has none on Movies.
            val items = row.items.filter { it.isSeries == seriesOnly }
            if (items.isEmpty()) return@mapNotNull null
            Triple(provider, row, items)
        }
        if (ready.isEmpty()) {
            // Today's chart has nothing for this tab: say it where the section would be, so the tab
            // is never left wondering whether the section is missing or empty.
            out.add(HomeItem.Header(getString(R.string.trending_section), SEE_ALL_TRENDING))
            out.add(HomeItem.Note(getString(R.string.trend_none_match), null))
            return
        }
        out.add(HomeItem.Header(getString(R.string.trending_section), SEE_ALL_TRENDING))
        for ((provider, row, items) in ready) {
            out.add(
                HomeItem.Header(
                    getString(provider.labelRes),
                    SEE_ALL_TRENDING + ":" + provider.key,
                    chevron = true
                )
            )
            // The row draws every title it counted: a count larger than the row is a lie.
            out.add(HomeItem.PosterStrip(items))
            out.add(HomeItem.Note(getString(R.string.trending_count, items.size, row.returned)))
        }
    }

    /**
     * What is stored draws first and the day's lists replace it as they arrive, one request per
     * provider, so a provider that is slow or refusing costs its own row and nothing else.
     */
    /** The section's own tap when no list could be read: forget the attempt and ask again. */
    private fun retryTrending() {
        trendingAsked = false
        trendingDone = false
        trendingFailed = 0
        trendRows.clear()
        // A tap on the section asks for today's answer, not the stored one.
        trendRowStore.clear(trendingLanguage)
        loadTrending()
        render()
    }

    private fun loadTrending() {
        if (trendingAsked) return
        trendingAsked = true
        // Before any request: the section the last run worked out, off the disk, so it is on the
        // first frame of a cold start instead of appearing after a catalogue read and eight lists.
        if (trendRows.isEmpty()) {
            val stored = trendRowStore.read(trendingLanguage)
            if (stored.isNotEmpty()) {
                for ((providerKey, row) in stored) trendRows[providerKey] = row.toRow()
                trendingDone = true
                // This is reached from inside a render pass, so the new rows are drawn on the next
                // one: asking for a render here would be undone by the pass that is already running.
                binding.contentRecycler.post { render() }
            }
        }
        // Fresh enough: nothing to ask for, and the index is not even built.
        if (trendRows.isNotEmpty() && trendRowStore.ageMs(trendingLanguage) <= TREND_FRESH_MS) return
        lifecycleScope.launch {
            val built = withContext(Dispatchers.Default) {
                TrendIndex(TrendingFeed.catalogue(this@MainActivity, accountKey))
            }
            // The section screen opens from this work rather than repeating it: same shelf, same
            // rows, handed over in memory.
            val sessionKey = TrendSession.key(accountKey, trendingLanguage)
            val snapshot = TrendSession.get(sessionKey)
                ?: TrendSnapshot(sessionKey, built).also { TrendSession.put(it) }
            val index = snapshot.index
            for (provider in TREND_PROVIDERS) {
                val saved = trendingStore.entries(provider.key, trendingLanguage)
                if (saved.isNotEmpty()) {
                    val row = withContext(Dispatchers.Default) { index.match(saved) }
                    trendRows[provider.key] = row
                    snapshot.rows[provider.key] = row
                }
            }
            render()
            for (provider in TREND_PROVIDERS) {
                launch {
                    val result = TrendingFeed.rowResult(trendingStore, provider, trendingLanguage)
                    val titles = result.getOrDefault(emptyList())
                    if (titles.isEmpty() && result.isFailure) trendingFailed++
                    val row = withContext(Dispatchers.Default) { index.match(titles) }
                    trendRows[provider.key] = row
                    snapshot.rows[provider.key] = row
                    trendRowStore.save(
                        trendingLanguage,
                        trendRows.mapValues { (_, value) -> value.toSnapshot() }
                    )
                    trendingDone = true
                    render()
                }
            }
        }
    }

    private fun setTrends(isSeries: Boolean, cards: List<TrendCard>) {
        if (isSeries) seriesTrends = cards else movieTrends = cards
    }

    /** The row's own tap: forget the failed attempt and ask the feed again, now. */
    private fun retryTrends(isSeries: Boolean) {
        trendsAsked.remove(isSeries)
        trendsReading.remove(isSeries)
        loadTrends(isSeries)
    }

    private fun trendRetryKey(isSeries: Boolean) = ROW_TREND_RETRY + if (isSeries) ":s" else ":m"

    private fun trendFailedText(reason: String?): String {
        val words = chartReason(this, reason)
        return if (words == null) {
            getString(R.string.trend_failed)
        } else {
            getString(R.string.trend_failed_why, words)
        }
    }

    /**
     * A row's own list has no title of its own to show above it, so the artwork hero folds down to
     * the top bar: no black block where a picture would be, and the row's heading is the only
     * heading on the screen.
     */
    private fun applyHeroMode() {
        // No artwork is no reason to fold the hero away: it draws a gradient of its own instead.
        val compact = seeAll != null || pinned != null
        val height = if (compact) {
            (56 * resources.displayMetrics.density).toInt() + statusBarHeight()
        } else {
            resources.getDimensionPixelSize(R.dimen.hero_height)
        }
        heroView.hero.layoutParams = heroView.hero.layoutParams.also { it.height = height }
        // The row's own heading is the back row under the top bar, so the big title would be the
        // same words twice.
        heroView.headerTitle.visibility = if (compact) View.GONE else View.VISIBLE
        if (!compact) return
        heroView.heroArt.visibility = View.GONE
        heroView.heroArtNext.visibility = View.GONE
        heroView.heroLogo.visibility = View.GONE
        heroView.heroScrim.visibility = View.GONE
        heroView.heroRating.visibility = View.GONE
        heroView.heroMeta.visibility = View.GONE
        heroView.heroPlot.visibility = View.GONE
        heroView.heroProgressBar.visibility = View.GONE
        heroView.heroDots.visibility = View.GONE
        heroView.playButton.visibility = View.GONE
        heroView.detailsButton.visibility = View.GONE
    }

    /** The tab he was last on, from the phone; Live when there is nothing saved. */
    private fun lastSection(): Section {
        val name = lastPrefs().getString("section_" + accountKey, null) ?: return Section.LIVE
        return Section.values().firstOrNull { it.name == name } ?: Section.LIVE
    }

    private fun lastPrefs() = getSharedPreferences("mega_last", MODE_PRIVATE)

    /** Remembers the tab and the category, so the next launch opens where he left off. */
    private fun rememberLast() {
        lastPrefs().edit()
            .putString("section_" + accountKey, section.name)
            .putString("category_" + accountKey, tabs[section]?.selected.orEmpty())
            .apply()
    }

    /** The category he was in last time on this tab, applied when its catalogue arrives. */
    private fun savedCategory(): String? =
        lastPrefs().getString("category_" + accountKey, null)?.takeIf { it.isNotBlank() }

    /** The Live category the grid is on, and where the scroll sat in each one he left. */
    private var liveCategory: String? = null
    private val liveScroll = HashMap<String, android.os.Parcelable?>()

    private fun render() {
        val tab = tabs[section] ?: return
        if (!tab.loaded) return
        binding.progress.visibility = View.GONE
        bindHero(tab)
        applyHeroMode()
        // The order control belongs to a list he is browsing, not to Home: on the home of a tab
        // there is no single list for it to order.
        heroView.sortButton.visibility =
            if (searchOpen || section == Section.LIVE || query.isNotEmpty() || seeAll != null ||
                pinned != null || tab.selected == null
            ) {
                View.GONE
            } else {
                View.VISIBLE
            }
        heroView.sortButton.text = sortLabel(tab.sort)

        val items = buildItems(tab)
        homeAdapter.submit(items)
        updateCount(tab, items)
        updateEmpty(tab)
    }

    /** One title the hero can show: what it is called, what it is, and how far in he is. */
    internal data class Featured(
        val title: String,
        val meta: String,
        val image: String?,
        val isLive: Boolean,
        val channel: LiveChannel?,
        val poster: PosterItem?,
        val card: WideCard? = null,
        val facts: List<String> = emptyList(),
        val plot: String? = null,
        val progress: Float = 0f,
        val resumeMinutes: Int = 0,
        /** For a show, the show's own id: an episode card carries its episode, not the show. */
        val seriesKey: String? = null
    )

    private var searchMovies: List<PosterItem>? = null
    private var searchSeries: List<PosterItem>? = null
    private var heroItems: List<Featured> = emptyList()
    private var heroIndex = 0
    private var heroFrontIsNext = false
    private var heroSignature: String = ""
    private val heroHandler = Handler(Looper.getMainLooper())
    private var heroTick: Runnable? = null
    private var heroResume: Runnable? = null

    /**
     * Artwork Led: the hero shows a featured title from the current list, with one action. It moves
     * through a few of them on its own, and stops the moment a finger touches it.
     */
    private fun bindHero(tab: Tab) {
        val items = featuredItems(tab)
        // render() runs on every small change (a heart, a page appended, a refresh). Re-binding the
        // hero each time cancelled its own artwork load and left the band empty, which is what he
        // was seeing most of the time.
        val signature = section.name + "|" + items.joinToString("|") {
            it.title + "#" + (it.image ?: "") + "#" + (it.poster?.image ?: "")
        }
        if (signature == heroSignature && heroItems.isNotEmpty()) return
        heroSignature = signature
        heroItems = items
        heroIndex = 0
        showHero(animate = false)
        startHeroRotation()
        ensureHeroInfo()
    }

    /**
     * The hero rotates through the first few Recently added titles that actually have artwork, in
     * the order the row shows them, so it never lands on an empty frame.
     */
    /**
     * A search covers every kind, so the movies and the series have to be readable even when their
     * tabs were never opened. They are already saved on the phone, so they are read once, kept in
     * memory for the next search, and the list is rebuilt when they arrive.
     */
    private fun ensureSearchCatalogues() {
        if (searchMovies != null && searchSeries != null) return
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val savedMovies = runCatching { catalogue.load(accountKey, Section.MOVIES.name) }
                    .getOrNull()?.items.orEmpty()
                val movies = if (savedMovies.isNotEmpty()) {
                    savedMovies.map { it.toSearchPoster(series = false) }
                } else {
                    runCatching { api.movies() }.getOrDefault(emptyList()).map { movie ->
                        PosterItem(
                            id = movie.id,
                            title = movie.name,
                            image = movie.poster,
                            subtitle = listOfNotNull(
                                movie.year,
                                stars(movie.rating)
                            ).joinToString(" · ").ifBlank { null },
                            isSeries = false,
                            categoryId = movie.categoryId.orEmpty(),
                            added = movie.added,
                            rating = movie.ratingValue,
                            ext = movie.containerExtension,
                            year = movie.year
                        )
                    }
                }
                val savedSeries = runCatching { catalogue.load(accountKey, Section.SERIES.name) }
                    .getOrNull()?.items.orEmpty()
                val series = if (savedSeries.isNotEmpty()) {
                    savedSeries.map { it.toSearchPoster(series = true) }
                } else {
                    runCatching { api.series() }.getOrDefault(emptyList()).map { show ->
                        PosterItem(
                            id = show.id,
                            title = show.name,
                            image = show.cover,
                            backdrop = show.backdrop,
                            subtitle = listOfNotNull(show.year, show.genre)
                                .joinToString(" · ").ifBlank { null },
                            isSeries = true,
                            categoryId = show.categoryId.orEmpty(),
                            added = show.added,
                            rating = show.ratingValue,
                            year = show.year,
                            genre = show.genre,
                            plot = show.plot
                        )
                    }
                }
                movies to series
            }
            if (searchMovies == null) searchMovies = loaded.first
            if (searchSeries == null) searchSeries = loaded.second
            if (query.isNotEmpty() || pinned == PIN_FAVOURITES) render()
        }
    }

    private fun CatalogueStore.Item.toSearchPoster(series: Boolean) = PosterItem(
        id = id,
        title = name,
        image = image,
        subtitle = extra?.ifBlank { null },
        isSeries = series,
        categoryId = categoryId,
        added = added,
        ext = container ?: "mp4",
        rating = rating,
        year = year,
        genre = genre,
        plot = plot
    )

    /**
     * What the hero shows, nearest him first: what he is in the middle of, then the chart, then the
     * newest titles. Only a few, and only ones with a picture to show.
     */
    private fun featuredItems(tab: Tab): List<Featured> {
        if (seeAll != null) return emptyList()
        if (section == Section.LIVE) {
            val channels = liveRecentlyAdded(tab, Int.MAX_VALUE)
                .filter { !it.image.isNullOrBlank() }
                .take(HERO_ITEMS)
            return channels.map { card ->
                val channel = channelsOf(tab).firstOrNull { it.id == card.id }
                val category = channel?.let { categoryNameOf(it) }
                val sectionLabel = currentTitle(tab)
                val meta = if (category.isNullOrBlank() || category.equals(sectionLabel, true)) {
                    getString(R.string.hero_live_now)
                } else {
                    getString(R.string.hero_live_now) + " · " + category
                }
                Featured(card.title, meta, card.image, true, channel, null, card = card)
            }
        }
        val out = ArrayList<Featured>()
        val seen = HashSet<String>()
        continueCards(HERO_ITEMS).forEach { card ->
            if (out.size >= HERO_ITEMS) return@forEach
            if (!seen.add(card.type + ":" + card.id)) return@forEach
            val recent = userData.recents().firstOrNull { it.type == card.type && it.id == card.id }
            // The row he is in the middle of still carries the title's own facts, so the hero shows
            // the rating and the year it would show if he had never started it.
            val known = sortedPosters(tab).firstOrNull {
                it.id == card.id && it.isSeries == (card.type == "episode")
            }
            val poster = withHeroInfo(
                known ?: PosterItem(
                    id = card.id,
                    title = card.title,
                    image = card.image,
                    subtitle = card.subtitle,
                    isSeries = card.type == "episode",
                    categoryId = "",
                    ext = card.ext
                )
            )
            out.add(
                Featured(
                    title = card.title,
                    meta = card.subtitle.orEmpty(),
                    image = card.image,
                    isLive = false,
                    channel = null,
                    poster = poster,
                    card = card,
                    facts = if (poster.isSeries) {
                        seriesFacts(poster, seriesId = card.seriesId)
                    } else {
                        factsOf(poster)
                    },
                    plot = poster.plot,
                    progress = card.progress,
                    resumeMinutes = recent?.let { minutesLeft(it) } ?: 0,
                    seriesKey = if (poster.isSeries) card.seriesId ?: poster.id else null
                )
            )
        }
        val trending =
            if (section == Section.SERIES) seriesTrends.map { it.poster } else movieTrends.map { it.poster }
        trending.forEach { poster ->
            if (out.size < HERO_ITEMS && seen.add(poster.key)) out.add(featuredOf(poster))
        }
        recentlyAdded(tab, Int.MAX_VALUE).forEach { poster ->
            if (out.size < HERO_ITEMS && seen.add(poster.key)) out.add(featuredOf(poster))
        }
        return out
    }

    /**
     * A show often comes without a rating or a genre, which would leave the hero a bare title. What
     * is always known is filled in instead: where he stopped in it, how much is left, and how many
     * episodes the show has.
     */
    private fun seriesFacts(poster: PosterItem, seriesId: String? = null): List<String> {
        val out = ArrayList(factsOf(poster))
        val show = seriesId?.takeIf { it.isNotBlank() } ?: poster.id
        val recent = userData.recents()
            .firstOrNull { it.type == "episode" && it.seriesId == show }
        if (recent != null) {
            val where = withoutTimeLeft(this, recent.subtitle)
            if (!where.isNullOrBlank()) out.add(where)
            val minutes = minutesLeft(recent)
            if (minutes > 0) out.add(resumeText(minutes))
        }
        val count = seriesCount(show)
        if (count > 0) out.add(getString(R.string.episodes_count, num(count)))
        return out
    }

    private fun seriesCount(id: String): Int =
        heroInfoPrefs().getString("s:" + id, null)?.split('\u0001')?.getOrNull(2)?.toIntOrNull() ?: 0

    private fun featuredOf(poster: PosterItem): Featured {
        val recent = userData.recents().firstOrNull { it.key == poster.key }
        val filled = withHeroInfo(poster)
        return Featured(
            title = filled.title,
            meta = filled.subtitle.orEmpty(),
            image = filled.image,
            isLive = false,
            channel = null,
            poster = filled,
            facts = if (filled.isSeries) seriesFacts(filled) else factsOf(filled),
            plot = filled.plot,
            progress = recent?.progress ?: 0f,
            resumeMinutes = recent?.let { minutesLeft(it) } ?: 0,
            seriesKey = if (filled.isSeries) filled.id else null
        )
    }

    /** Year, genre and running time, in that order, whichever of them the panel gave us. */
    private fun factsOf(poster: PosterItem): List<String> = listOfNotNull(
        poster.year?.takeIf { it.isNotBlank() },
        poster.genre?.takeIf { it.isNotBlank() },
        poster.duration?.takeIf { it.isNotBlank() }
    )

    /** A resume card carries its facts in its second line, so they are read back from there. */
    private fun factsFromSubtitle(subtitle: String?): List<String> =
        subtitle.orEmpty().split(" · ")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.toDoubleOrNull() == null }

    private fun minutesLeft(recent: Recent): Int {
        if (recent.durationMs <= 0L) return 0
        val left = (recent.durationMs - recent.positionMs) / 60_000L
        return left.toInt().coerceAtLeast(0)
    }

    /** The hero's own facts are kept per account, so a title is asked about once and never again. */
    private fun heroInfoPrefs() = getSharedPreferences("mega_hero_$accountKey", MODE_PRIVATE)

    private fun withHeroInfo(poster: PosterItem): PosterItem {
        if (poster.isSeries) {
            val raw = heroInfoPrefs().getString("s:" + poster.id, null) ?: return poster
            val parts = raw.split('\u0001')
            return poster.copy(
                genre = parts.getOrNull(0)?.ifBlank { null } ?: poster.genre,
                plot = parts.getOrNull(1)?.ifBlank { null } ?: poster.plot
            )
        }
        if (!poster.genre.isNullOrBlank()) return poster
        val raw = heroInfoPrefs().getString(poster.id, null) ?: return poster
        val parts = raw.split('\u0001')
        return poster.copy(
            genre = parts.getOrNull(0)?.ifBlank { null } ?: poster.genre,
            duration = parts.getOrNull(1)?.ifBlank { null } ?: poster.duration,
            plot = parts.getOrNull(2)?.ifBlank { null } ?: poster.plot
        )
    }

    private var heroInfoLoading = false

    /**
     * A movie's genre, running time and synopsis are only on its own page at the panel, so the few
     * the hero can show are asked for once, kept on the phone, and the hero redraws when they land.
     * It is four small requests at most, never the catalogue.
     */
    private fun ensureHeroInfo() {
        if (heroInfoLoading) return
        // A show is asked about by its own id: an episode card carries the episode, not the show.
        val wanted = heroItems.mapNotNull { item ->
            val poster = item.poster ?: return@mapNotNull null
            if (poster.isSeries) {
                val show = item.seriesKey ?: poster.id
                if (heroInfoPrefs().getString("s:" + show, null) == null) show to true else null
            } else {
                if (poster.genre.isNullOrBlank() && heroInfoPrefs().getString(poster.id, null) == null) {
                    poster.id to false
                } else {
                    null
                }
            }
        }.distinctBy { it.first }
        if (wanted.isEmpty()) return
        heroInfoLoading = true
        lifecycleScope.launch {
            var learned = false
            for ((id, isShow) in wanted) {
                if (isShow) {
                    val detail = withContext(Dispatchers.IO) {
                        runCatching { api.seriesDetail(id) }.getOrNull()
                    } ?: continue
                    val genre = detail.genre?.trim().orEmpty()
                    val plot = detail.plot?.trim().orEmpty()
                    val count = detail.episodes.size
                    if (genre.isBlank() && plot.isBlank() && count == 0) continue
                    heroInfoPrefs().edit().putString(
                        "s:" + id,
                        listOf(genre, plot, count.toString())
                            .joinToString("\u0001") { it.replace('\u0001', ' ') }
                    ).apply()
                    learned = true
                    continue
                }
                val info = withContext(Dispatchers.IO) { runCatching { api.vodInfo(id) }.getOrNull() }
                    ?: continue
                val genre = info.genre?.trim().orEmpty()
                val duration = runtimeText(info.duration).orEmpty()
                val plot = info.plot?.trim().orEmpty()
                if (genre.isBlank() && duration.isBlank() && plot.isBlank()) continue
                heroInfoPrefs().edit().putString(
                    id,
                    listOf(genre, duration, plot).joinToString("\u0001") { it.replace('\u0001', ' ') }
                ).apply()
                learned = true
            }
            heroInfoLoading = false
            if (learned && !isFinishing) {
                heroItems = heroItems.map { item ->
                    val poster = item.poster
                    if (poster == null) item else {
                        val filled = withHeroInfo(poster)
                        item.copy(
                            poster = filled,
                            facts = if (filled.isSeries) {
                                seriesFacts(filled, seriesId = item.seriesKey)
                            } else {
                                factsOf(filled)
                            },
                            plot = filled.plot
                        )
                    }
                }
                showHero(animate = false)
            }
        }
    }

    /** "00:02:35:00" or "143" from the panel, in the words the screen uses. */
    private fun runtimeText(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val numbers = text.split(':', ' ', '.', '-').mapNotNull { it.toIntOrNull() }
        if (numbers.isEmpty()) return null
        // "02:35:00" and "00:02:35:00" both mean hours first; "143" and "143 min" mean minutes.
        val minutes = if (text.count { it == ':' } >= 2) {
            numbers.first() * 60 + numbers.getOrElse(1) { 0 }
        } else {
            numbers.first()
        }
        if (minutes <= 0) return null
        val hours = minutes / 60
        val rest = minutes % 60
        return if (hours > 0) {
            getString(R.string.runtime_hours_minutes, num(hours), num(rest))
        } else {
            getString(R.string.runtime_minutes, num(rest))
        }
    }

    /** No artwork is no empty black: a gradient built from the title itself, under the title. */
    private fun fallbackGradient(seed: String): GradientDrawable {
        val hue = ((seed.hashCode() % 360) + 360) % 360
        val top = Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.5f, 0.36f))
        val bottom = Color.HSVToColor(floatArrayOf(((hue + 28) % 360).toFloat(), 0.72f, 0.09f))
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom))
    }

    private fun showHero(animate: Boolean) {
        val item = heroItems.getOrNull(heroIndex)
        if (item == null) {
            featuredChannel = null
            featuredPoster = null
            tabs[section]?.let { heroView.headerTitle.text = headerText(it) }
            heroView.heroRating.visibility = View.GONE
            heroView.heroMeta.visibility = View.GONE
            heroView.heroPlot.visibility = View.GONE
            heroView.playButton.visibility = View.GONE
            heroView.detailsButton.visibility = View.GONE
            heroView.heroProgressBar.visibility = View.GONE
            heroView.heroArt.visibility = View.GONE
            heroView.heroArtNext.visibility = View.GONE
            heroView.heroScrim.setBackgroundResource(R.drawable.bg_hero_scrim)
            heroView.heroLogo.visibility = View.GONE
            heroView.heroDots.visibility = View.GONE
            return
        }
        val tracedKey = item.poster?.key ?: item.title
        if (tracedKey != lastTracedHero) {
            lastTracedHero = tracedKey
            ArtworkTrace.reset(this)
        }
        featuredChannel = item.channel
        featuredPoster = item.poster
        heroView.headerTitle.text = item.title

        // The rating the catalogue already has, in an outlined chip. No rating, no chip: the line
        // then starts with the year.
        val rating = item.poster?.rating?.takeIf { it > 0.0 }
            ?.let { String.format(Locale.US, "%.1f", it) }
        heroView.heroRating.text = rating.orEmpty()
        heroView.heroRating.visibility = if (rating == null) View.GONE else View.VISIBLE
        val facts = if (item.isLive) listOfNotNull(item.meta.ifBlank { null }) else item.facts
        // Each fact keeps its own direction, so an Arabic line with Latin words in it still reads
        // from the right without the numbers jumping.
        heroView.heroMeta.text = facts.joinToString(" · ") { "\u2068" + it + "\u2069" }
        heroView.heroMeta.visibility = if (facts.isEmpty()) View.GONE else View.VISIBLE
        (heroView.heroMeta.layoutParams as? LinearLayout.LayoutParams)?.let { params ->
            params.marginStart = if (rating == null) 0 else (10 * resources.displayMetrics.density).toInt()
            heroView.heroMeta.layoutParams = params
        }

        heroView.heroPlot.text = item.plot.orEmpty()
        heroView.heroPlot.visibility = if (item.plot.isNullOrBlank()) View.GONE else View.VISIBLE

        // One action, and it says what it will do: play, or carry on from where he stopped.
        val resuming = item.progress > 0.02f
        heroView.playButton.text = when {
            resuming && item.resumeMinutes > 0 -> getString(R.string.continue_play) + " · " +
                resumeText(item.resumeMinutes)

            resuming -> getString(R.string.continue_play)
            else -> getString(R.string.play)
        }
        heroView.playButton.visibility = View.VISIBLE
        // A live channel has no page of its own, so there is nothing for Details to open.
        heroView.detailsButton.visibility = if (item.isLive) View.GONE else View.VISIBLE

        heroView.heroProgressBar.visibility = if (resuming) View.VISIBLE else View.GONE
        if (resuming) setHeroProgress(item.progress)

        // A channel has a small square logo and no artwork, so the hero shows that logo sharp over
        // a soft, enlarged copy of itself.
        heroView.heroLogo.visibility =
            if (item.isLive && !item.image.isNullOrBlank()) View.VISIBLE else View.GONE
        if (heroView.heroLogo.visibility == View.VISIBLE) {
            heroView.heroLogo.load(item.image) {
                crossfade(true)
                error(android.graphics.drawable.ColorDrawable(0x00000000))
            }
        }
        if (!item.isLive && item.image.isNullOrBlank()) {
            // No wide picture from the panel. A poster is portrait, but enlarged and dimmed it
            // still reads as artwork, which beats a bare band; the band stays underneath in case
            // the poster will not load. The outside source is asked at the same time and, when it
            // answers, its wide picture fades in over this.
            heroView.hero.background = fallbackGradient(item.poster?.id ?: item.title)
            heroView.heroScrim.setBackgroundResource(R.drawable.bg_hero_scrim_poster)
            heroUsesPosterBackdrop = true
            setHeroArtwork(heroArtFor(item), animate, soft = false)
            requestBackdrop(item)
        } else {
            heroUsesPosterBackdrop = false
            heroView.heroScrim.setBackgroundResource(R.drawable.bg_hero_scrim)
            heroView.hero.background = ContextCompat.getDrawable(this, R.drawable.bg_hero_slate)
            setHeroArtwork(heroArtFor(item), animate, soft = item.isLive)
        }
        // A film's row has no wide picture: ask the panel for the one on screen, if it has any.
        if (!item.isLive) requestFilmBackdrop(item)
        traceHeroDrawState()
        animateHeroText(animate)
        bindHeroDots()
        ensureHeroInfo()
    }

    /**
     * Records what the hero's layers actually are once the frame has been laid out: which layer is
     * meant to be showing, its visibility, alpha and size in pixels, the bitmap's own size, whether
     * the band is drawn above it, and how tall the hero is. A picture that loaded and did not appear
     * is one of those facts, and this says which.
     */
    private fun traceHeroDrawState() {
        heroView.hero.post {
            val art = heroView.heroArt
            val next = heroView.heroArtNext
            val shown = if (next.drawable != null && next.alpha > 0.5f) next else art
            val drawable = shown.drawable
            val bandAbove =
                heroView.hero.indexOfChild(heroView.heroFallback) > heroView.hero.indexOfChild(shown)
            ArtworkTrace.replaceStep(
                this,
                "draw ",
                "draw " + (if (shown === next) "next" else "art") +
                    " v=" + shown.visibility +
                    " a=" + String.format(Locale.US, "%.2f", shown.alpha) +
                    " " + shown.width + "x" + shown.height +
                    " img=" + (drawable?.intrinsicWidth ?: -1) + "x" + (drawable?.intrinsicHeight ?: -1) +
                    " band=" + (if (bandAbove) "above" else "under") +
                    " hero=" + heroView.hero.height + "px"
            )
        }
    }

    /** Which hero the diagnostic line is about, so a new hero starts a new line. */
    private var lastTracedHero: String? = null

    /** True when the hero is drawing the panel's poster rather than a wide picture (tests read it). */
    internal var heroUsesPosterBackdrop = false
        private set

    /** The last image the hero asked for, so a test can check the choice without a network. */
    internal var heroAskedFor: String? = null
        private set

    /**
     * A film's row carries no wide picture, but the panel's own detail call carries one for some
     * films. Only the film on screen is asked for, and the answer is remembered either way, so the
     * catalogue is never walked for artwork.
     */
    private fun requestFilmBackdrop(item: Featured) {
        val poster = item.poster ?: return
        if (poster.isSeries || item.isLive) return
        if (!poster.backdrop.isNullOrBlank()) return
        val id = poster.id
        val known = PanelArt.known(this, id)
        if (known != null) {
            if (known.isNotBlank()) applyFilmBackdrop(poster.key, known)
            return
        }
        lifecycleScope.launch {
            val url = withContext(Dispatchers.IO) {
                runCatching { api.vodInfo(id)?.backdrop }.getOrNull()
            }
            PanelArt.remember(this@MainActivity, id, url)
            if (!url.isNullOrBlank()) applyFilmBackdrop(poster.key, url)
        }
    }

    /** Draws it only while that film is still the hero, so a late answer cannot land elsewhere. */
    private fun applyFilmBackdrop(key: String, url: String) {
        if (heroItems.getOrNull(heroIndex)?.poster?.key != key) return
        heroUsesPosterBackdrop = false
        heroView.heroScrim.setBackgroundResource(R.drawable.bg_hero_scrim)
        setHeroArtwork(url, animate = true, soft = true)
    }

    /** Which hero the last backdrop request was for, so a late answer cannot land on another. */
    private var backdropWanted: String? = null
    private val fanart by lazy { FanartClient(this) }

    /**
     * Asks the outside source for a wide picture for this hero, off the main thread. The panel
     * always wins: this only runs when the panel sent nothing wide. A late answer for a hero that
     * has already moved on is dropped.
     */
    private fun requestBackdrop(item: Featured) {
        val poster = item.poster ?: return
        if (item.isLive) return
        val wanted = poster.key
        backdropWanted = wanted
        lifecycleScope.launch {
            val url = withContext(Dispatchers.IO) {
                runCatching {
                    fanart.backdrop(
                        if (poster.isSeries) "series" else "movie",
                        poster.title,
                        poster.year
                    )
                }.getOrNull()
            }
            if (url.isNullOrBlank()) return@launch
            if (backdropWanted != wanted) return@launch
            if (heroItems.getOrNull(heroIndex)?.poster?.key != wanted) return@launch
            heroView.hero.background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_hero_slate)
            heroView.heroScrim.setBackgroundResource(R.drawable.bg_hero_scrim)
            setHeroArtwork(url, animate = true, soft = true)
        }
    }

    /** The time left on the Continue button: hours and minutes when there is an hour or more. */
    private fun resumeText(minutes: Int): String =
        if (minutes >= 60) {
            getString(R.string.runtime_hours_minutes, num(minutes / 60), num(minutes % 60))
        } else {
            getString(R.string.runtime_minutes, num(minutes))
        }

    /** The resume hairline along the hero's bottom edge, filling from the reading edge. */
    private fun setHeroProgress(fraction: Float) {
        val width = heroView.hero.width
        if (width <= 0) {
            heroView.hero.post { setHeroProgress(fraction) }
            return
        }
        val fill = (width * fraction.coerceIn(0f, 1f)).toInt()
        heroView.heroProgressFill.layoutParams =
            heroView.heroProgressFill.layoutParams.also { it.width = fill }
    }

    /** One slide on, or one back, from a swipe. */
    private fun stepHero(delta: Int) {
        if (heroItems.size < 2) return
        heroIndex = ((heroIndex + delta) % heroItems.size + heroItems.size) % heroItems.size
        showHero(animate = true)
        pauseHeroRotation()
    }

    /** Crossfades the artwork on the second layer, then makes it the front one. */
    /**
     * What the hero draws for one item: its wide artwork when the panel sent one, otherwise its
     * poster, which still reads as a backdrop. Null only when the item has no artwork at all.
     */
    internal fun heroArtFor(item: Featured): String? =
        item.poster?.backdrop?.takeIf { it.isNotBlank() }
            ?: item.image?.takeIf { it.isNotBlank() }
            ?: item.poster?.image?.takeIf { it.isNotBlank() }

    private fun setHeroArtwork(image: String?, animate: Boolean, soft: Boolean) {
        heroAskedFor = image
        if (image.isNullOrBlank()) {
            // Nothing to draw: the slate stays, so the title and buttons never sit on a void.
            heroView.heroArt.visibility = View.GONE
            heroView.heroArtNext.visibility = View.GONE
            return
        }
        // Load into the layer that is NOT on screen. Which one that is comes from the views
        // themselves, not from a flag two places can flip: that was how a loaded picture ended up
        // faded out by the next pass over the same hero.
        val front = if (heroView.heroArt.visibility == View.VISIBLE &&
            heroView.heroArt.alpha >= 0.5f
        ) heroView.heroArt else heroView.heroArtNext
        val back = if (front === heroView.heroArt) heroView.heroArtNext else heroView.heroArt
        back.visibility = View.VISIBLE
        back.alpha = 0f
        back.scaleX = 1f
        back.scaleY = 1f
        // The picture is fetched and decoded first, then set on the layer in the same step as the
        // swap. Loading straight into the view left the drawable's arrival and the layer swap in
        // two different callbacks, and on the real Home the picture never appeared.
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val request = coil.request.ImageRequest.Builder(this@MainActivity)
                        .data(image)
                        .allowHardware(false)
                        .build()
                    val result = coil.Coil.imageLoader(this@MainActivity).execute(request)
                    (result as? coil.request.SuccessResult)?.drawable
                }.getOrNull()
            }
            if (loaded == null) {
                ArtworkTrace.appendOnce(this@MainActivity, "image failed to load")
                if (front.visibility != View.VISIBLE) back.visibility = View.GONE
                return@launch
            }
            back.setImageDrawable(loaded)
            ArtworkTrace.appendOnce(this@MainActivity, "image loaded")
            showHeroLayer(front, back, animate)
        }
    }

    /**
     * Puts the loaded picture on screen and takes the old one away, once. Everything about which
     * layer is front is decided here, from the views themselves.
     */
    internal fun showHeroLayer(front: ImageView, back: ImageView, animate: Boolean) {
        // The layer meant to be in front ends VISIBLE with alpha 1, always, whatever the animation
        // does. Leaving that to an animator is what put a loaded picture on screen at alpha 0: the
        // next rebind cancelled the fade before it had run.
        back.animate().cancel()
        front.animate().cancel()
        back.visibility = View.VISIBLE
        back.alpha = 1f
        heroFrontIsNext = back === heroView.heroArtNext
        val frontAbove = heroView.hero.indexOfChild(front) > heroView.hero.indexOfChild(back)
        if (animate && motionAllowed() && frontAbove && front !== back) {
            // The old picture is drawn above the new one, so it can fade away and reveal it.
            front.animate().alpha(0f).setDuration(HERO_FADE_MS).withEndAction {
                if (front !== back) {
                    front.visibility = View.GONE
                    front.alpha = 1f
                }
            }.start()
        } else {
            front.alpha = 1f
            if (front !== back) front.visibility = View.GONE
        }
        kenBurns(back)
        traceHeroDrawState()
    }

    /** The slow drift that keeps a still artwork alive. Cheap: one scale on one layer. */
    private fun kenBurns(view: ImageView) {
        view.animate().cancel()
        view.scaleX = 1f
        view.scaleY = 1f
        if (!motionAllowed()) return
        view.animate()
            .scaleX(HERO_ZOOM)
            .scaleY(HERO_ZOOM)
            .setDuration(HERO_INTERVAL_MS + HERO_FADE_MS.toLong())
            .setInterpolator(LinearInterpolator())
            .start()
    }

    private fun animateHeroText(animate: Boolean) {
        val views = listOf(
            heroView.headerTitle,
            heroView.heroRating,
            heroView.heroMeta,
            heroView.heroPlot,
            heroView.heroButtons
        )
        if (!animate || !motionAllowed()) {
            views.forEach { it.alpha = 1f; it.translationY = 0f }
            return
        }
        views.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = 14f * resources.displayMetrics.density
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * 60L)
                .setDuration(HERO_TEXT_MS.toLong())
                .start()
        }
    }

    private fun bindHeroDots() {
        heroView.heroDots.removeAllViews()
        if (heroItems.size < 2) {
            heroView.heroDots.visibility = View.GONE
            return
        }
        heroView.heroDots.visibility = View.VISIBLE
        val size = (5 * resources.displayMetrics.density).toInt()
        val gap = (5 * resources.displayMetrics.density).toInt()
        heroItems.indices.forEach { index ->
            val dot = View(this)
            val params = LinearLayout.LayoutParams(size, size)
            params.marginStart = gap
            dot.layoutParams = params
            val colour = getColor(if (index == heroIndex) R.color.accent else R.color.text_dim)
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colour)
            }
            heroView.heroDots.addView(dot)
        }
    }

    private fun startHeroRotation() {
        stopHeroRotation()
        if (heroItems.size < 2 || !motionAllowed()) return
        val tick = object : Runnable {
            override fun run() {
                if (heroItems.size < 2) return
                heroIndex = (heroIndex + 1) % heroItems.size
                showHero(animate = true)
                heroHandler.postDelayed(this, HERO_INTERVAL_MS)
            }
        }
        heroTick = tick
        heroHandler.postDelayed(tick, HERO_INTERVAL_MS)
    }

    private fun stopHeroRotation() {
        heroTick?.let { heroHandler.removeCallbacks(it) }
        heroResume?.let { heroHandler.removeCallbacks(it) }
        heroTick = null
        heroResume = null
    }

    /** A finger on the hero stops it, and it picks up again a few seconds after the finger leaves. */
    private fun pauseHeroRotation() {
        stopHeroRotation()
        val resume = Runnable { startHeroRotation() }
        heroResume = resume
        heroHandler.postDelayed(resume, HERO_PAUSE_MS)
    }

    /** Motion is off when the setting is off, or when the system asks for less of it. */
    private fun motionAllowed(): Boolean {
        if (!playerSettings.heroMotion) return false
        val scale = android.provider.Settings.Global.getFloat(
            contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        return scale != 0f
    }

    /** The second line of a dense row: the channel's category, which is what the user browsed. */
    private fun categoryNameOf(channel: LiveChannel): String? {
        val tab = tabs[section] ?: return null
        val id = channel.categoryId ?: return null
        return tab.categories.firstOrNull { it.id == id }?.name
    }

    /** Play does what it says: the film, the show's next episode, or the channel, from where he is. */
    private fun playFeatured() {
        val item = heroItems.getOrNull(heroIndex) ?: return
        item.channel?.let { openChannel(it); return }
        val card = item.card
        if (card != null) {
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
            return
        }
        val poster = item.poster ?: return
        if (poster.isSeries) {
            playShowFromHero(poster)
            return
        }
        PlayerActivity.start(
            this,
            PlaybackMedia(
                type = "movie",
                id = poster.id,
                ext = poster.ext,
                title = poster.title,
                subtitle = poster.subtitle,
                image = poster.image,
                url = api.movieUrl(poster.id, poster.ext)
            )
        )
    }

    /** A show plays its first episode; the show's own page is one tap away under Details. */
    private fun playShowFromHero(poster: PosterItem) {
        lifecycleScope.launch {
            val detail = withContext(Dispatchers.IO) { runCatching { api.seriesDetail(poster.id) }.getOrNull() }
            val episode = detail?.episodes?.firstOrNull()
            if (episode == null) {
                openPoster(poster)
                return@launch
            }
            PlayerActivity.start(
                this@MainActivity,
                PlaybackMedia(
                    type = "episode",
                    id = episode.id,
                    ext = episode.containerExtension,
                    title = poster.title,
                    subtitle = getString(
                        R.string.season_episode,
                        num(episode.season),
                        num(episode.number)
                    ),
                    image = poster.image,
                    url = api.episodeUrl(episode.id, episode.containerExtension)
                )
            )
        }
    }

    /** Details opens the title's own page: the one place with everything about it. */
    private fun openHeroDetails() {
        val item = heroItems.getOrNull(heroIndex) ?: return
        val card = item.card
        if (card != null && card.type == "episode" && !card.seriesId.isNullOrBlank()) {
            SeriesDetailActivity.start(this, card.seriesId, card.title, card.image)
            return
        }
        item.poster?.let { openPoster(it) }
    }

    /** True while the search screen is the one on the phone. */
    private val searchOpen: Boolean
        get() = ::binding.isInitialized && binding.searchHeader.visibility == View.VISIBLE

    /** The hero carries one search control; it opens the search screen. */
    private fun toggleSearch() {
        if (searchOpen) closeSearch() else openSearch()
    }

    private fun openSearch() {
        setSearchMode(true)
        // The search screen starts empty: no home rows are left behind under the field.
        render()
        binding.searchHeader.post {
            binding.searchField.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.searchField, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /** The back arrow leaves the search screen and puts the home back the way it was. */
    private fun closeSearch() {
        if (!searchOpen) return
        binding.searchField.setText("")
        binding.searchField.clearFocus()
        hideKeyboard()
        setSearchMode(false)
        render()
        // Back on the home page the bar follows the list again from wherever it is now.
        updateHeroBar(binding.contentRecycler)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.searchField.windowToken, 0)
    }

    /**
     * While a search is open the artwork hero steps aside: the field belongs at the top of the
     * screen, above the results, with nothing decorative in front of it.
     */
    private fun setSearchMode(on: Boolean) {
        // The header takes the status bar inset itself, so the back arrow and the field sit below
        // it and the results begin underneath: the hero, the count line, the sort control and the
        // bottom bar all step out of the way.
        binding.searchHeader.visibility = if (on) View.VISIBLE else View.GONE
        // The bar was left up by the scroll he opened the search from, and it sat over the field:
        // the keyboard came up on an empty screen. Search is its own screen, so the bar steps out
        // and the field is the first thing under the status bar.
        if (on) {
            heroBarShown = false
            binding.stickyBar.visibility = View.GONE
        }
        heroView.hero.visibility = if (on) View.GONE else View.VISIBLE
        binding.bottomNav.visibility = if (on) View.GONE else View.VISIBLE
        binding.searchHeader.setPadding(0, if (on) statusBarHeight() else 0, 0, 0)
        heroView.countText.visibility = View.GONE
        heroView.sortButton.visibility = View.GONE
        // Results are always the three-across grid, whichever tab the search was opened from, so a
        // single movie is one card and never a poster stretched across the phone.
        binding.contentRecycler.layoutManager = gridManager()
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

    /** The category picker: one list, the one he picks becomes the grid, each keeps its place. */
    private fun showLiveCategories() {
        val tab = tabs[Section.LIVE] ?: return
        val cats = tab.categories.filter { tab.channelGroups[it.id].orEmpty().isNotEmpty() }
        if (cats.isEmpty()) return
        val names = cats.map { it.name }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.live_channels)
            .setSingleChoiceItems(names, cats.indexOfFirst { it.id == liveCategory }) { dialog, which ->
                val recycler = binding.contentRecycler
                // The layout manager's own state keeps the item and the offset, not just an index,
                // so coming back to a category lands where he left it.
                liveCategory?.let { old -> liveScroll[old] = recycler.layoutManager?.onSaveInstanceState() }
                liveCategory = cats[which].id
                dialog.dismiss()
                render()
                recycler.post {
                    liveScroll[liveCategory]?.let { state ->
                        recycler.layoutManager?.onRestoreInstanceState(state)
                    }
                }
            }
            .show()
    }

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
        // A search carries a count on each of its headings instead of one total line.
        if (searchOpen || (seeAll == null && pinned == null && tab.selected == null)) {
            heroView.countText.visibility = View.GONE
            return
        }
        val count: Int
        val text: String
        if (query.isNotEmpty()) {
            count = items.size
            if (count == 0) {
                heroView.countText.text = getString(R.string.search_no_results, query)
                heroView.countText.visibility = View.VISIBLE
                return
            }
            text = plural(count)
        } else if (seeAll != null || pinned != null) {
            count = items.count { it is HomeItem.PosterCell || it is HomeItem.ResumeCell || it is HomeItem.ChannelLine }
            text = plural(count)
        } else {
            count = if (section == Section.LIVE) channelsOf(tab).size else sortedPosters(tab).size
            text = plural(count)
        }
        heroView.countText.text = text
        heroView.countText.visibility = View.VISIBLE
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
        if (searchOpen && query.isEmpty()) {
            binding.emptyState.visibility = View.VISIBLE
            binding.emptyIcon.visibility = View.VISIBLE
            binding.emptyText.text = getString(R.string.search_start)
            binding.emptyHint.visibility = View.GONE
            binding.retryButton.visibility = View.GONE
            return
        }
        if (query.isNotEmpty()) {
            binding.emptyState.visibility = View.VISIBLE
            binding.emptyIcon.visibility = View.VISIBLE
            binding.emptyText.text = getString(R.string.search_no_results, query)
            binding.emptyHint.visibility = View.GONE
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
        heroView.countText.text = getString(R.string.loading)
        heroView.countText.visibility = View.VISIBLE
    }

    private fun showFailed() {
        binding.progress.visibility = View.GONE
        heroView.countText.visibility = View.GONE
        binding.emptyState.visibility = View.VISIBLE
        binding.emptyText.text = getString(R.string.empty_failed_title)
        binding.emptyHint.text = getString(R.string.load_failed)
        binding.emptyHint.visibility = View.VISIBLE
        binding.retryButton.visibility = View.VISIBLE
    }

    private fun showEmpty(message: Int) {
        binding.emptyState.visibility = View.VISIBLE
        binding.emptyText.text = getString(message)
        binding.emptyHint.visibility = View.GONE
        binding.retryButton.visibility = View.GONE
    }

    // endregion

    internal companion object {
        const val ALL = "all"
        /** The floating bar's own height and the margin it floats by, in dp. */
        const val BAR_HEIGHT_DP = 64
        const val BAR_MARGIN_DP = 12

        const val PAGE_SIZE = 120
        const val PREFETCH = 12
        const val MOVIE_EXTENSION = "mp4"
        const val STALE_MS = 60 * 60 * 1000L
        const val BACKGROUND_REFRESH_DELAY_MS = 5_000L
        const val DRAWER_WIDTH = 0.86f
        const val ROW_CAP = 12
        const val ROW_CONTINUE = "continue"
        const val ROW_TREND = "trend"
        const val ROW_TREND_RETRY = "trend-retry"
        const val PIN_PREFIX = "#"
        const val PIN_FAVOURITES = "#favourites"
        const val PIN_TREND = "#trend"
        const val SEE_ALL_TRENDING = "trend"
        const val TREND_ROW_CAP = 5
        const val PIN_RECENT = "#recent"
        const val PIN_WATCHED = "#watched"
        private const val TREND_CAP = 20
        private const val SHELF_CAP = 20
        private const val RECENT_WINDOW = 60
        private const val SHELF_MIN = 4
        private const val MAX_SHELVES = 12
        const val ROW_RECENT = "recent"
        const val ROW_TOP = "top"

        /** How many of each kind a search shows before the user narrows it. */
        const val SEARCH_PER_KIND = 8

        /** The hero: how many titles it rotates through, and how it moves. */
        const val HERO_ITEMS = 4
        const val HERO_INTERVAL_MS = 6_000L
        const val HERO_PAUSE_MS = 8_000L
        const val HERO_FADE_MS = 600L
        const val HERO_TEXT_MS = 260
        const val HERO_ZOOM = 1.06f
    }
}
