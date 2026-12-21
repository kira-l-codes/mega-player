package com.kiralcodes.megaplayer.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.TrendProvider
import com.kiralcodes.megaplayer.data.TrendRowStore
import com.kiralcodes.megaplayer.data.TrendingStore
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.WatchTitle
import com.kiralcodes.megaplayer.databinding.ActivityTrendingBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The whole section, on its own screen: every provider's list, in the order the section draws them,
 * each one only showing titles his own catalogue holds. A provider whose list is empty or cannot be
 * read is left out entirely - an empty heading would only say that something went wrong.
 */
class TrendingActivity : AppCompatActivity() {

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, TrendingActivity::class.java))
        }
    }

    private lateinit var binding: ActivityTrendingBinding
    private lateinit var adapter: HomeAdapter
    private lateinit var store: TrendingStore
    private lateinit var userData: UserDataStore

    private val accountId: String by lazy { AccountStore(this).active()?.id.orEmpty() }

    /** The catalogue is stored under the account's own key, which is not its id. */
    private val accountKey: String by lazy {
        val account = AccountStore(this).active()
        if (account == null) "" else com.kiralcodes.megaplayer.data.CatalogueStore(this)
            .accountKey(account.server, account.username)
    }
    private val language: String by lazy { TrendingFeed.language(this) }
    private val sessionKey: String by lazy { TrendSession.key(accountKey, language) }
    private val rowStore by lazy { TrendRowStore(this, accountKey) }
    private val rows = LinkedHashMap<String, TrendRow>()
    private val lists = LinkedHashMap<String, List<WatchTitle>>()
    private var catalogue: List<PosterItem> = emptyList()
    private var index: TrendIndex? = null
    private var loaded = false
    private var failed = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityTrendingBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = TrendingStore(this, accountId)
        userData = UserDataStore(this, accountId)

        adapter = HomeAdapter(
            onChannel = {},
            onPoster = { poster -> openPoster(poster) },
            onResume = {},
            onSeeAll = {},
            onBack = { finish() },
            isFavourite = { key -> userData.isFavourite(key) },
            onFavourite = { key -> userData.toggleFavourite(key); render() },
            onNote = {}
        )
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = true)
        binding.contentRecycler.layoutManager = LinearLayoutManager(this)
        binding.contentRecycler.adapter = adapter
        binding.backButton.setOnClickListener { finish() }

        // The screen is filled before anything is asked for: what the last run worked out.
        val stored = rowStore.read(language)
        if (stored.isNotEmpty()) {
            for ((providerKey, row) in stored) rows[providerKey] = row.toRow()
            loaded = true
            binding.progress.visibility = View.GONE
            render()
        }
        if (stored.isNotEmpty() && rowStore.ageMs(language) <= TREND_FRESH_MS) return

        // Home has usually just built all of this. Taking its work is the difference between the
        // section opening at once and it redoing the catalogue and eight lists first.
        val warm = TrendSession.get(sessionKey)
        if (warm != null) {
            index = warm.index
            rows.putAll(warm.rows)
            loaded = true
            binding.progress.visibility = View.GONE
            render()
            refresh()
            return
        }

        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            catalogue = withContext(Dispatchers.IO) {
                TrendingFeed.catalogue(this@TrendingActivity, accountKey)
            }
            // One cleaned shelf for all eight rows: cleaning it per row is what a phone cannot do.
            val built = withContext(Dispatchers.Default) { TrendIndex(catalogue) }
            index = built
            TrendSession.put(TrendSnapshot(sessionKey, built))
            // What was read yesterday draws at once; today's lists replace it as they arrive.
            val saved = TREND_PROVIDERS.associate { provider ->
                provider.key to store.entries(provider.key, language)
            }
            apply(saved)
            loaded = true
            binding.progress.visibility = View.GONE
            render()
            refresh()
        }
    }

    private fun refresh() {
        for (provider in TREND_PROVIDERS) {
            lifecycleScope.launch {
                val result = TrendingFeed.rowResult(store, provider, language)
                val titles = result.getOrDefault(emptyList())
                if (titles.isEmpty() && result.isFailure) failed++
                lists[provider.key] = titles
                val row = withContext(Dispatchers.Default) {
                    index?.match(titles) ?: TrendRow(titles.size, emptyList())
                }
                rows[provider.key] = row
                TrendSession.get(sessionKey)?.rows?.put(provider.key, row)
                rowStore.save(language, rows.mapValues { (_, value) -> value.toSnapshot() })
                render()
            }
        }
    }

    private fun apply(saved: Map<String, List<WatchTitle>>) {
        for ((key, titles) in saved) {
            if (titles.isEmpty()) continue
            lists[key] = titles
            rows[key] = index?.match(titles) ?: TrendRow(titles.size, emptyList())
        }
    }

    private fun render() {
        val items = ArrayList<HomeItem>()
        for (provider in TREND_PROVIDERS) {
            val row = rows[provider.key] ?: continue
            if (row.items.isEmpty()) continue
            items.add(HomeItem.Header(getString(provider.labelRes), null))
            items.add(HomeItem.PosterRow(row.items))
            items.add(HomeItem.Note(getString(R.string.trending_count, row.items.size, row.returned)))
        }
        if (items.isEmpty() && loaded) {
            items.add(
                HomeItem.Note(
                    if (failed > 0) getString(R.string.trending_failed)
                    else getString(R.string.trend_none_match)
                )
            )
        }
        adapter.submit(items)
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
}
