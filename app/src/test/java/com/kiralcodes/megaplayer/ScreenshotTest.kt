package com.kiralcodes.megaplayer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.databinding.ActivityLoginBinding
import com.kiralcodes.megaplayer.databinding.ActivityMainBinding
import com.kiralcodes.megaplayer.databinding.ActivitySettingsBinding
import com.kiralcodes.megaplayer.ui.DrawerCategoryAdapter
import com.kiralcodes.megaplayer.ui.ChannelAdapter
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.CastAdapter
import com.kiralcodes.megaplayer.ui.CastPerson
import com.kiralcodes.megaplayer.ui.PosterAdapter
import com.kiralcodes.megaplayer.ui.PosterItem
import com.kiralcodes.megaplayer.ui.WideCard
import com.kiralcodes.megaplayer.ui.applySystemBarInsets
import com.kiralcodes.megaplayer.ui.applySafeInsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Renders the real layouts with sample data, with a simulated status bar and navigation bar
 * so the screenshots show what the phone shows. Run with:
 *   ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*'
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class ScreenshotTest {

    private fun host(): AppCompatActivity {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MegaPlayer)
        return controller.setup().get()
    }

    private fun flush(times: Int = 30) {
        repeat(times) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun simulateBars(root: View, statusBarDp: Int = 28, navBarDp: Int = 48) {
        val density = root.context.resources.displayMetrics.density
        val insets = WindowInsetsCompat.Builder()
            .setInsets(
                WindowInsetsCompat.Type.systemBars(),
                Insets.of(0, (statusBarDp * density).toInt(), 0, (navBarDp * density).toInt())
            )
            .build()
        ViewCompat.dispatchApplyWindowInsets(root, insets)
    }

    private fun capture(name: String, root: View, drawSystemBars: Boolean = true) {
        val metrics = root.context.resources.displayMetrics
        val density = metrics.density
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        flush(4)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)

        if (drawSystemBars) {
            val statusHeight = (28 * density).toInt()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 12 * density
                alpha = 220
            }
            canvas.drawText("20:45", 14 * density, statusHeight * 0.72f, paint)
            val right = width - 14 * density
            canvas.drawRect(right - 26 * density, statusHeight * 0.42f, right - 4 * density, statusHeight * 0.72f, paint)
            val navPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                alpha = 90
            }
            val barTop = height - (10 * density)
            canvas.drawRoundRect(
                width / 2f - 50 * density, barTop, width / 2f + 50 * density, barTop + 3 * density,
                2 * density, 2 * density, navPaint
            )
        }

        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name -> ${File(dir, "$name.png").absolutePath}")
    }

    private fun categories(): List<Category> = listOf(
        Category("", "All"),
        Category("1", "Lebanon"),
        Category("2", "Sports"),
        Category("3", "News"),
        Category("4", "Cinema"),
        Category("5", "Kids")
    )

    private fun channels(count: Int): List<LiveChannel> {
        val names = listOf(
            "LBC International", "MTV Lebanon", "Al Jadeed", "Future TV", "OTV",
            "Tele Liban", "beIN Sports 1 HD", "beIN Sports 2 HD", "Sky News Arabia",
            "Al Jazeera", "MBC 1", "Rotana Cinema", "National Geographic Abu Dhabi"
        )
        return (0 until count).map { index ->
            LiveChannel(
                id = "$index",
                name = names[index % names.size] + " " + (index + 1),
                icon = null,
                categoryId = "1",
                epgChannelId = null
            )
        }
    }

    private fun posters(count: Int, series: Boolean): List<PosterItem> {
        val names = if (series) {
            listOf("Breaking Bad", "The Wire", "Succession", "Dark", "Severance", "The Bear")
        } else {
            listOf("Heat", "The Godfather", "Goodfellas", "Casino", "Pulp Fiction", "Se7en")
        }
        return (0 until count).map { index ->
            PosterItem(
                id = "$index",
                title = names[index % names.size] + " " + (index + 1),
                image = null,
                subtitle = if (series) "2019 · Drama" else "1995 · ★ 8.3",
                isSeries = series,
                categoryId = "1"
            )
        }
    }

    private fun mainScreen(section: Int, items: Int): ActivityMainBinding {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)
        hero.accountChip.text = "kira"
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE

        hero.headerTitle.text = "Live"
        hero.heroMeta.text = "LIVE NOW · Sports"
        hero.heroMeta.visibility = View.VISIBLE
        hero.heroLogo.visibility = View.VISIBLE
        hero.heroLogo.setImageResource(R.drawable.ic_channel)
        hero.playButton.visibility = View.VISIBLE

        when (section) {
            R.id.tab_live -> {
                binding.bottomNav.selectedItemId = R.id.tab_live
                hero.countText.text = "12,480 channels"
                val adapter = ChannelAdapter(onClick = {}, subtitle = { "Sports" })
                binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
                binding.contentRecycler.adapter = adapter
                adapter.setItems(channels(items))
            }

            R.id.tab_movies -> {
                binding.bottomNav.selectedItemId = R.id.tab_movies
                artworkHero(hero, "Dune: Part Two", "2024 · 2h 46m · Sci-Fi · 8.5")
                val adapter = PosterAdapter(onClick = {})
                binding.contentRecycler.layoutManager = GridLayoutManager(activity, 3)
                binding.contentRecycler.adapter = adapter
                adapter.setItems(posters(items, series = false))
            }

            else -> {
                binding.bottomNav.selectedItemId = R.id.tab_series
                artworkHero(hero, "Severance", "2022 · 2 seasons · Drama · 8.7")
                val adapter = PosterAdapter(onClick = {})
                binding.contentRecycler.layoutManager = GridLayoutManager(activity, 3)
                binding.contentRecycler.adapter = adapter
                adapter.setItems(posters(items, series = true))
            }
        }
        flush()
        return binding
    }

    /** The grid the app builds: poster cells take one column, every row runs the full width. */
    private fun grid(activity: AppCompatActivity, adapter: HomeAdapter): GridLayoutManager {
        val manager = GridLayoutManager(activity, HomeAdapter.SPAN)
        manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int = adapter.spanSize(position)
        }
        return manager
    }

    /** Stands in for the poster the real app loads into the hero. */
    private fun artworkHero(hero: com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding, title: String, meta: String) {
        val width = 360
        val height = 320
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(0xFF3A2B18.toInt(), 0xFF1D2A3A.toInt(), 0xFF0B0D12.toInt()),
            null,
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        hero.heroLogo.visibility = View.GONE
        hero.heroArt.visibility = View.VISIBLE
        hero.heroArt.setImageBitmap(bitmap)
        hero.headerTitle.text = title
        hero.heroMeta.text = meta
        hero.heroMeta.visibility = View.VISIBLE
        hero.playButton.visibility = View.VISIBLE
    }


    @Test
    fun movieDetail() {
        val activity = host()
        val binding = com.kiralcodes.megaplayer.databinding.ActivityMovieDetailBinding
            .inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.heroTop.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)

        binding.hero.setImageBitmap(artwork())
        binding.titleText.text = "Dune: Part Two"
        binding.metaText.text = "2024 · 2h 46m · Sci-Fi · 8.5"
        binding.plotText.text =
            "Paul Atreides unites with Chani and the Fremen while on a warpath of revenge " +
                "against the conspirators who destroyed his family, facing a choice between " +
                "the love of his life and the fate of the universe."
        binding.castTitle.visibility = View.VISIBLE
        binding.castRecycler.visibility = View.VISIBLE
        val cast = CastAdapter()
        binding.castRecycler.layoutManager =
            LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false)
        binding.castRecycler.adapter = cast
        cast.submit(
            listOf(
                CastPerson("Timothée Chalamet", "Paul Atreides"),
                CastPerson("Zendaya", "Chani"),
                CastPerson("Rebecca Ferguson", "Lady Jessica"),
                CastPerson("Javier Bardem", "Stilgar")
            )
        )
        binding.progress.visibility = View.GONE
        binding.moreTitle.visibility = View.VISIBLE
        binding.moreRecycler.visibility = View.VISIBLE
        val adapter = PosterAdapter(onClick = {})
        binding.moreRecycler.layoutManager =
            LinearLayoutManager(activity, LinearLayoutManager.HORIZONTAL, false)
        binding.moreRecycler.adapter = adapter
        adapter.setItems(posters(6, series = false))
        flush()
        capture("15-movie-detail", binding.root)
    }

    @Test
    fun searchResults() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)
        hero.accountChip.text = "kira"
        binding.progress.visibility = View.GONE
        hero.headerTitle.text = "Live"
        hero.heroMeta.visibility = View.GONE
        hero.playButton.visibility = View.GONE
        hero.hero.visibility = View.GONE
        hero.heroLogo.visibility = View.GONE
        binding.bottomNav.visibility = View.GONE
        binding.searchHeader.visibility = View.VISIBLE
        binding.searchRow.visibility = View.VISIBLE
        binding.searchHeader.setPadding(
            0,
            (28 * activity.resources.displayMetrics.density).toInt(),
            0,
            0
        )
        binding.searchField.setText("bein")
        hero.countText.visibility = View.VISIBLE
        hero.countText.text = "24 results"

        val adapter = HomeAdapter(
            onChannel = {},
            onPoster = {},
            onResume = {},
            onSeeAll = {},
            onBack = {},
            isFavourite = { false },
            onFavourite = {},
            channelSubtitle = { "Sports" }
        )
        binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
        binding.contentRecycler.adapter = adapter
        // The rows shown are the ones a "bein" search really returns.
        val hits = listOf("beIN Sports 1 HD", "beIN Sports 2 HD", "beIN Max 4").mapIndexed { i, name ->
            LiveChannel(
                id = "b$i",
                name = name,
                icon = null,
                categoryId = "2",
                epgChannelId = null
            )
        }
        adapter.submit(
            listOf(
                HomeItem.Header("Channels", null),
                HomeItem.ChannelLine(hits[0]),
                HomeItem.ChannelLine(hits[1]),
                HomeItem.ChannelLine(hits[2]),
                HomeItem.Header("Movies", null),
                HomeItem.PosterRow(posters(3, series = false)),
                HomeItem.Header("Series", null),
                HomeItem.PosterRow(posters(3, series = true))
            )
        )
        flush()
        capture("16-search", binding.root)
    }

    /** A stand-in for a poster, so a screenshot shows the shape of the artwork area. */
    private fun artwork(): Bitmap {
        val width = 360
        val height = 480
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(0xFF4A3520.toInt(), 0xFF232C3C.toInt(), 0xFF0B0D12.toInt()),
            null,
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        return bitmap
    }

    /** What a real playlist looks like: an Arabic channel with no logo, and long titles. */
    @Test
    fun liveWithRealData() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        hero.heroTopRow.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)
        hero.accountChip.text = "kira20262"
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE

        // No logo at all: the hero keeps its slate and shows no broken-image glyph.
        hero.heroLogo.visibility = View.GONE
        hero.heroArt.visibility = View.GONE
        hero.headerTitle.text = "محمد صديق المنشاوي"
        hero.heroMeta.text = "LIVE NOW"
        hero.heroMeta.visibility = View.VISIBLE
        hero.playButton.visibility = View.VISIBLE

        val adapter = ChannelAdapter(onClick = {}, subtitle = { "Quran Kareem" })
        binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
        binding.contentRecycler.adapter = adapter
        adapter.setItems(
            listOf(
                LiveChannel("1", "محمد صديق المنشاوي", null, "1", null),
                LiveChannel("2", "أحمد بن علي العجمي", null, "1", null),
                LiveChannel("3", "beIN SPORTS 1 HD", null, "2", null)
            )
        )
        flush()
        capture("17-live-real", binding.root)
    }

    /** The Continue watching row with the line a resumed title really carries. */
    @Test
    fun moviesWithRealData() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        hero.heroTopRow.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)
        hero.accountChip.text = "kira20262"
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE
        artworkHero(hero, "الكلاب السبعة مترجم", "2024 · 1h 55m · أكشن")

        val adapter = HomeAdapter(
            onChannel = {},
            onPoster = {},
            onResume = {},
            onSeeAll = {},
            onBack = {},
            isFavourite = { false },
            onFavourite = {}
        )
        binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
        binding.contentRecycler.adapter = adapter
        adapter.submit(
            listOf(
                HomeItem.Header("Continue watching", "continue"),
                HomeItem.Resumes(
                    listOf(
                        WideCard(
                            type = "movie",
                            id = "1",
                            ext = "mkv",
                            title = "الجواهرجي",
                            subtitle = "★ 4 · 86 min left",
                            image = null,
                            progress = 0.35f,
                            showProgress = true
                        ),
                        WideCard(
                            type = "movie",
                            id = "2",
                            ext = "mkv",
                            title = "الكلاب السبعة مترجم",
                            subtitle = "115 min left",
                            image = null,
                            progress = 0.1f,
                            showProgress = true
                        )
                    )
                ),
                HomeItem.Header("Recently added", "recent"),
                HomeItem.PosterRow(posters(6, series = false))
            )
        )
        flush()
        capture("18-movies-real", binding.root)
    }

    /** The same live home with the phone in Arabic: everything mirrors, nothing clips. */
    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun liveArabic() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        hero.heroTopRow.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)
        hero.accountChip.text = "kira20262"
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE

        hero.heroLogo.visibility = View.GONE
        hero.heroArt.visibility = View.GONE
        hero.headerTitle.text = "محمد صديق المنشاوي"
        hero.heroMeta.text = "مباشر الآن"
        hero.heroMeta.visibility = View.VISIBLE
        hero.playButton.visibility = View.VISIBLE

        val adapter = ChannelAdapter(onClick = {}, subtitle = { "قرآن كريم" })
        binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
        binding.contentRecycler.adapter = adapter
        adapter.setItems(
            listOf(
                LiveChannel("1", "محمد صديق المنشاوي", null, "1", null),
                LiveChannel("2", "أحمد بن علي العجمي", null, "1", null),
                LiveChannel("3", "قناة السنة النبوية", null, "1", null)
            )
        )
        flush()
        capture("19-live-ar", binding.root)
    }

    /** The search state as it is now: header at the top, no hero, no bottom bar, results below. */
    @Test
    fun searchState() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        simulateBars(binding.root)
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE

        binding.searchHeader.visibility = View.VISIBLE
        binding.searchHeader.setPadding(
            0,
            (28 * activity.resources.displayMetrics.density).toInt(),
            0,
            0
        )
        hero.hero.visibility = View.GONE
        binding.bottomNav.visibility = View.GONE
        binding.searchField.setText("bein")
        binding.searchClear.visibility = View.VISIBLE

        val adapter = HomeAdapter(
            onChannel = {},
            onPoster = {},
            onResume = {},
            onSeeAll = {},
            onBack = {},
            isFavourite = { false },
            onFavourite = {},
            channelSubtitle = { "Sports" }
        )
        binding.contentRecycler.adapter = adapter
        binding.contentRecycler.layoutManager = grid(activity, adapter)
        adapter.submit(
            listOf(
                HomeItem.Header("Channels", null, 2),
                HomeItem.ChannelLine(
                    LiveChannel("1", "beIN SPORTS 1 HD", null, "2", null)
                ),
                HomeItem.ChannelLine(
                    LiveChannel("2", "beIN SPORTS 2 HD", null, "2", null)
                ),
                HomeItem.Header("Movies", null, 3),
                HomeItem.PosterCell(posters(3, series = false)[0]),
                HomeItem.PosterCell(posters(3, series = false)[1]),
                HomeItem.PosterCell(posters(3, series = false)[2]),
                HomeItem.Header("Series", null, 2),
                HomeItem.PosterCell(posters(2, series = true)[0]),
                HomeItem.PosterCell(posters(2, series = true)[1])
            )
        )
        flush()
        capture("20-search-state", binding.root)
    }

    /** The search screen before anything is typed: the field is empty and no home row shows. */
    @Test
    fun searchStartsEmpty() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        simulateBars(binding.root)
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE
        hero.hero.visibility = View.GONE
        binding.bottomNav.visibility = View.GONE
        binding.searchHeader.visibility = View.VISIBLE
        binding.searchHeader.setPadding(
            0,
            (28 * activity.resources.displayMetrics.density).toInt(),
            0,
            0
        )
        binding.emptyState.visibility = View.VISIBLE
        binding.emptyIcon.visibility = View.VISIBLE
        binding.emptyText.text = activity.getString(R.string.search_start)
        binding.emptyHint.visibility = View.GONE
        binding.retryButton.visibility = View.GONE
        val adapter = HomeAdapter(
            onChannel = {},
            onPoster = {},
            onResume = {},
            onSeeAll = {},
            onBack = {},
            isFavourite = { false },
            onFavourite = {}
        )
        binding.contentRecycler.adapter = adapter
        binding.contentRecycler.layoutManager = grid(activity, adapter)
        adapter.submit(emptyList())
        flush()
        capture("22-search-empty", binding.root)
    }

    /** The same search screen in Arabic: everything mirrors, nothing clips. */
    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun searchArabic() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        simulateBars(binding.root)
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE
        hero.hero.visibility = View.GONE
        binding.bottomNav.visibility = View.GONE
        binding.searchHeader.visibility = View.VISIBLE
        binding.searchHeader.setPadding(
            0,
            (28 * activity.resources.displayMetrics.density).toInt(),
            0,
            0
        )
        binding.searchField.setText("beIN")
        binding.searchClear.visibility = View.VISIBLE
        val adapter = HomeAdapter(
            onChannel = {},
            onPoster = {},
            onResume = {},
            onSeeAll = {},
            onBack = {},
            isFavourite = { false },
            onFavourite = {},
            channelSubtitle = { "رياضة" }
        )
        binding.contentRecycler.adapter = adapter
        binding.contentRecycler.layoutManager = grid(activity, adapter)
        adapter.submit(
            listOf(
                HomeItem.Header(activity.getString(R.string.search_channels), null, 2),
                HomeItem.ChannelLine(
                    LiveChannel("1", "beIN SPORTS 1 HD", null, "2", null)
                ),
                HomeItem.ChannelLine(
                    LiveChannel("2", "قناة السنة النبوية", null, "2", null)
                ),
                HomeItem.Header(activity.getString(R.string.search_movies), null, 3),
                HomeItem.PosterCell(posters(3, series = false)[0]),
                HomeItem.PosterCell(posters(3, series = false)[1]),
                HomeItem.PosterCell(posters(3, series = false)[2]),
                HomeItem.Header(activity.getString(R.string.search_series), null, 1),
                HomeItem.PosterCell(posters(1, series = true)[0])
            )
        )
        flush()
        capture("23-search-ar", binding.root)
    }

    /**
     * The defect Kira hit: one movie result took the whole width of the phone. A single result is
     * now one card in the three-across grid, the same size as any other poster.
     */
    @Test
    fun searchSingleResult() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        simulateBars(binding.root)
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE
        hero.hero.visibility = View.GONE
        binding.bottomNav.visibility = View.GONE
        binding.searchHeader.visibility = View.VISIBLE
        binding.searchHeader.setPadding(
            0,
            (28 * activity.resources.displayMetrics.density).toInt(),
            0,
            0
        )
        binding.searchField.setText("john wick")
        binding.searchClear.visibility = View.VISIBLE

        val adapter = HomeAdapter(
            onChannel = {},
            onPoster = {},
            onResume = {},
            onSeeAll = {},
            onBack = {},
            isFavourite = { false },
            onFavourite = {},
            channelSubtitle = { "Sports" }
        )
        binding.contentRecycler.adapter = adapter
        binding.contentRecycler.layoutManager = grid(activity, adapter)
        adapter.submit(
            listOf(
                HomeItem.Header("Movies", null, 1),
                HomeItem.PosterCell(
                    PosterItem(
                        id = "9",
                        title = "John Wick: Chapter 4",
                        image = null,
                        subtitle = "2023 · ★ 7.7",
                        isSeries = false,
                        categoryId = "1"
                    )
                )
            )
        )
        flush()
        capture("21-search-single", binding.root)
    }

    /**
     * The player overlay over a real picture. Three scenes, because the scrim has to disappear into
     * a bright frame, a dark frame and the black bars of a 4:3 channel alike.
     */
    private fun playerScreen(
        name: String,
        programme: String = "Premier League · 67:10",
        sheet: Boolean = false,
        scene: String = "bright",
        locked: Boolean = false,
        dragging: Boolean = false,
        jumped: Boolean = false,
        live: Boolean = false,
        livePaused: Boolean = false,
        series: Boolean = false,
        brightness: Int = 73,
        volume: Int = 40,
        seekAt: String = "mid",
        channelSheet: String? = null,
        noNeighbour: Boolean = false,
        engine: String = "ExoPlayer"
    ): com.kiralcodes.megaplayer.databinding.ActivityPlayerBinding {
        val activity = host()
        val binding = com.kiralcodes.megaplayer.databinding.ActivityPlayerBinding
            .inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.playerView.visibility = View.GONE
        binding.engineNote.visibility = View.GONE

        val metrics = activity.resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (scene) {
            "dark" -> {
                paint.shader = android.graphics.LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(0xFF10161E.toInt(), 0xFF1D2733.toInt(), 0xFF0A0E13.toInt()),
                    null, android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = null
                paint.color = 0xFF2B3646.toInt()
                canvas.drawRect(w * 0.55f, h * 0.2f, w * 0.75f, h * 0.8f, paint)
            }

            "pillar" -> {
                canvas.drawColor(android.graphics.Color.BLACK)
                paint.color = 0xFF5F8F2F.toInt()
                canvas.drawRect(w * 0.22f, 0f, w * 0.78f, h.toFloat(), paint)
                paint.color = 0xFF2A3A2A.toInt()
                canvas.drawRect(w * 0.22f, 0f, w * 0.78f, h * 0.18f, paint)
            }

            // The worst case for thin white icons and dim small text: a white frame with a pale
            // band and a skin tone, the same tones that washed the labels out on his phone.
            "white" -> {
                canvas.drawColor(0xFFF8F8F5.toInt())
                paint.color = 0xFFEDE9E1.toInt()
                canvas.drawRect(0f, h * 0.42f, w.toFloat(), h.toFloat(), paint)
                paint.color = 0xFFF0C6A6.toInt()
                canvas.drawRect(w * 0.10f, h * 0.18f, w * 0.36f, h * 0.95f, paint)
                paint.color = 0xFF8FBF6A.toInt()
                canvas.drawRect(w * 0.45f, h * 0.55f, w * 0.95f, h * 0.95f, paint)
            }

            // The frame Kira sent, when it is on this machine, so the check is against real tones
            // and not only a synthetic worst case.
            "photo" -> {
                val frame = File("/downloads/421146-fdc89029-c201ac05.jpg")
                val loaded = if (frame.exists()) BitmapFactory.decodeFile(frame.path) else null
                if (loaded != null) {
                    canvas.drawBitmap(
                        loaded,
                        android.graphics.Rect(0, 0, loaded.width, loaded.height),
                        android.graphics.Rect(0, 0, w, h),
                        paint
                    )
                } else {
                    canvas.drawColor(0xFFF8F8F5.toInt())
                }
            }

            else -> {
                paint.shader = android.graphics.LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(0xFFE7D6B4.toInt(), 0xFFC79E6B.toInt(), 0xFF8E6B45.toInt()),
                    null, android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = null
                paint.color = 0xFFF2E4C8.toInt()
                canvas.drawCircle(w * 0.72f, h * 0.42f, h * 0.30f, paint)
                paint.color = 0xFF6E4A2E.toInt()
                canvas.drawCircle(w * 0.30f, h * 0.62f, h * 0.34f, paint)
            }
        }
        binding.root.background =
            android.graphics.drawable.BitmapDrawable(activity.resources, picture)

        binding.titleText.text = "beIN SPORTS 3 SD"
        binding.programmeText.text = programme
        binding.programmeText.visibility = View.VISIBLE
        binding.liveDot.visibility = View.VISIBLE
        binding.engineChip.text = engine
        binding.engineChip.visibility = if (engine == "MPV") View.VISIBLE else View.GONE
        binding.brightnessSlider.progress = brightness
        binding.volumeSlider.progress = volume
        binding.brightnessLabel.text = "$brightness%"
        binding.volumeLabel.text = "$volume%"
        binding.seekRow.visibility = View.VISIBLE
        binding.positionText.text = "12:04"
        binding.durationText.text = "1:58:30"
        binding.seekBar.durationMs = 7_110_000L
        binding.seekBar.positionMs = when (seekAt) {
            "start" -> 0L
            "end" -> 7_110_000L
            else -> 724_000L
        }
        binding.seekBar.bufferedMs = 2_900_000L
        if (live) {
            binding.seekRow.visibility = View.GONE
            binding.back15Group.visibility = View.GONE
            binding.forward15Group.visibility = View.GONE
            binding.prevChannel.visibility = View.VISIBLE
            binding.nextChannel.visibility = View.VISIBLE
            binding.channelsButton.visibility = View.VISIBLE
            binding.guideButton.visibility = View.VISIBLE
            if (noNeighbour) {
                // No adjacent channel at all: the pair stays on screen, dimmed, not removed.
                binding.prevChannel.alpha = 0.35f
                binding.nextChannel.alpha = 0.35f
                binding.prevChannel.isEnabled = false
                binding.nextChannel.isEnabled = false
            }
            binding.programmeText.visibility = if (livePaused) View.GONE else View.VISIBLE
            binding.liveStateText.visibility = if (livePaused) View.VISIBLE else View.GONE
            binding.playPause.setImageResource(
                if (livePaused) R.drawable.ic_play else R.drawable.ic_pause
            )
            if (livePaused) binding.liveDot.visibility = View.GONE
        } else {
            binding.guideButton.visibility = View.GONE
        }
        if (series) {
            binding.nextEpisodeButton.visibility = View.VISIBLE
            binding.episodesButton.visibility = View.VISIBLE
        }
        binding.back15Text.text = "15"
        binding.forward15Text.text = "15"
        if (dragging) binding.seekBar.previewDrag(4_320_000L)
        if (jumped) {
            binding.jumpLayer.visibility = View.VISIBLE
            binding.jumpIcon.setImageResource(R.drawable.ic_forward)
            binding.jumpText.text = activity.getString(R.string.player_seconds, 15)
            binding.jumpTime.text = "12:19"
            val params = binding.jumpIndicator.layoutParams as android.widget.FrameLayout.LayoutParams
            params.gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
            binding.jumpIndicator.layoutParams = params
        }
        binding.controlsContent.applySafeInsets()
        playerInsets(binding.root, metrics.density)

        if (locked) {
            // The panel is gone; the way out lives above it and must still be on the screen.
            binding.controlsOverlay.visibility = View.GONE
            binding.unlockButton.visibility = View.VISIBLE
            binding.unlockHint.visibility = View.VISIBLE
        } else {
            binding.controlsOverlay.visibility = View.VISIBLE
            binding.unlockButton.visibility = View.GONE
            binding.unlockHint.visibility = View.GONE
        }

        if (channelSheet != null) {
            binding.controlsOverlay.visibility = View.GONE
            val sheetView = activity.layoutInflater.inflate(
                R.layout.panel_channels, binding.root as android.view.ViewGroup, false
            )
            val channels = listOf(
                LiveChannel("1001", "beIN SPORTS 3 SD", null, "1", null, num = 1),
                LiveChannel("1002", "beIN SPORTS 1 HD", null, "1", null, num = 2),
                LiveChannel("1003", "beIN SPORTS 2 HD", null, "1", null, num = 3),
                LiveChannel("1004", "OSN MOVIES FHD", null, "1", null, num = 4),
                LiveChannel("1005", "OSN SERIES HD", null, "1", null, num = 5),
                LiveChannel("1006", "MBC 2", null, "1", null, num = 6),
                LiveChannel("1007", "Rotana Cinema", null, "1", null, num = 7),
                LiveChannel("1008", "Al Jazeera", null, "1", null, num = 8),
                LiveChannel("1009", "Sky News Arabia", null, "1", null, num = 9)
            )
            val recycler = sheetView.findViewById<RecyclerView>(R.id.channelRecycler)
            val adapter = com.kiralcodes.megaplayer.ui.ChannelSheetAdapter { }
            recycler.layoutManager = LinearLayoutManager(activity)
            recycler.adapter = adapter
            val query = channelSheet.orEmpty()
            val shown = if (query.isEmpty()) channels
            else channels.filter { it.name.contains(query, ignoreCase = true) }
            adapter.submit(shown, "1001")
            sheetView.findViewById<android.widget.TextView>(R.id.channelCount).text =
                activity.getString(R.string.player_channels_count, shown.size)
            sheetView.findViewById<android.widget.EditText>(R.id.channelSearch).setText(query)
            sheetView.findViewById<View>(R.id.channelEmpty).visibility =
                if (shown.isEmpty()) View.VISIBLE else View.GONE
            // The panel comes in from the end edge, so the picture keeps the rest of the width.
            val panelWidth = (w * 0.42f).toInt()
            // End edge: right in English, left in Arabic. Gravity.END resolves it per direction.
            val gravity = android.view.Gravity.END
            (binding.root as android.view.ViewGroup).addView(
                sheetView,
                android.widget.FrameLayout.LayoutParams(
                    panelWidth,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    gravity
                )
            )
            // The list only knows how tall it is once the sheet has been laid out, so give it one
            // real pass before the capture instead of photographing a half-built list.
            binding.root.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            binding.root.layout(0, 0, w, h)
            flush(6)
        }

        if (sheet) {
            val sheetView = activity.layoutInflater.inflate(
                R.layout.sheet_player, binding.root as android.view.ViewGroup, false
            )
            val list = sheetView.findViewById<android.widget.LinearLayout>(R.id.trackList)
            fun section(text: String) {
                val view = activity.layoutInflater.inflate(R.layout.item_sheet_section, list, false)
                view.findViewById<android.widget.TextView>(R.id.sectionName).text = text
                list.addView(view)
            }
            fun row(label: String, checked: Boolean) {
                val view = activity.layoutInflater.inflate(R.layout.item_track_row, list, false)
                view.findViewById<android.widget.TextView>(R.id.trackName).text = label
                view.findViewById<View>(R.id.trackCheck).visibility =
                    if (checked) View.VISIBLE else View.INVISIBLE
                list.addView(view)
            }
            section("Audio")
            row("English 5.1", true)
            row("Arabic", false)
            section("Subtitles")
            row("Off", true)
            row("English", false)
            (binding.root as android.widget.FrameLayout).addView(
                sheetView,
                android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.BOTTOM
                )
            )
        }
        flush()
        capture(name, binding.root, drawSystemBars = false)
        return binding
    }

    /** The safe area the player really has in landscape: the cutout on one side, the gesture bar. */
    private fun playerInsets(root: View, density: Float) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(
                WindowInsetsCompat.Type.systemGestures(),
                Insets.of(0, 0, 0, (14 * density).toInt())
            )
            .setInsets(
                WindowInsetsCompat.Type.displayCutout(),
                Insets.of(0, 0, (22 * density).toInt(), 0)
            )
            .build()
        ViewCompat.dispatchApplyWindowInsets(root, insets)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerOverlayBright() {
        playerScreen("30-player-overlay")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerOverlaySheet() {
        playerScreen("31-player-sheet", sheet = true)
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h360dp-xhdpi")
    fun playerOverlayArabic() {
        playerScreen("32-player-overlay-ar", programme = "الدوري الإنجليزي · 67:10")
    }

    /**
     * The panel's geometry must not move with the picture: the sliders, their labels and the row
     * below sit at the same place on a bright frame, a dark frame and a pillarboxed channel.
     */
    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerGeometryIsTheSameInEveryState() {
        fun bounds(scene: String): List<Int> {
            val binding = playerScreen("39-geometry-$scene", scene = scene)
            val slider = binding.sliderColumn
            val label = binding.brightnessLabel
            val row = binding.seekRow
            val buttons = binding.playerActions
            // Absolute positions, so a child's own top is not confused with the screen's.
            val labelAt = IntArray(2).also { label.getLocationOnScreen(it) }
            val rowAt = IntArray(2).also { row.getLocationOnScreen(it) }
            return listOf(
                slider.top, slider.height,
                labelAt[1], labelAt[1] + label.height,
                rowAt[1], row.height,
                buttons.height
            )
        }
        val bright = bounds("bright")
        val dark = bounds("dark")
        val pillar = bounds("pillar")
        println("GEOMETRY bright=$bright dark=$dark pillar=$pillar")
        assertEquals("a dark picture must not move the panel", bright, dark)
        assertEquals("a pillarboxed channel must not move the panel", bright, pillar)
        // The labels clear the row below them by a real gap, never drawn on top of it.
        assertTrue(
            "the percentage labels sit above the timeline: label ends at ${bright[3]}, " +
                "the row starts at ${bright[4]}",
            // The spec asks for at least 8dp between a rail label and the row below it.
            bright[3] + (8 * 2) < bright[4]
        )
    }

    /**
     * The watched part must sit between the knob and the end playback began at, in both
     * directions: to the left of the knob in English, to the right of it in Arabic. This is read
     * off the drawn pixels, so a mirrored knob with a fill left behind fails here.
     */
    private fun assertFillFollowsKnob(expectFillRightOfKnob: Boolean) {
        val binding = playerScreen("40-timeline-fill")
        val bar = binding.seekBar
        assertTrue("the timeline was not laid out", bar.width > 0 && bar.height > 0)
        val bitmap = Bitmap.createBitmap(bar.width, bar.height, Bitmap.Config.ARGB_8888)
        bar.draw(Canvas(bitmap))

        fun isAmber(c: Int): Boolean {
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
            return r > 200 && g in 130..215 && b < 90
        }

        // The track's own row: the one carrying the most amber, so the pill above it is ignored.
        var row = -1
        var best = 0
        for (y in 0 until bitmap.height) {
            var count = 0
            for (x in 0 until bitmap.width) if (isAmber(bitmap.getPixel(x, y))) count++
            if (count > best) { best = count; row = y }
        }
        assertTrue("no watched part was drawn at all", row >= 0 && best > 20)

        var amberLeft = bitmap.width
        var amberRight = -1
        var knobSum = 0
        var knobCount = 0
        for (x in 0 until bitmap.width) {
            val c = bitmap.getPixel(x, row)
            if (isAmber(c)) {
                if (x < amberLeft) amberLeft = x
                if (x > amberRight) amberRight = x
            }
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
            if (r > 235 && g > 235 && b > 235) { knobSum += x; knobCount++ }
        }
        assertTrue("the knob was not found on the track row", knobCount > 0)
        val knobX = knobSum / knobCount

        if (expectFillRightOfKnob) {
            assertTrue(
                "in Arabic the watched part must start at the knob and run to the right edge: " +
                    "amber $amberLeft..$amberRight, knob at $knobX",
                amberLeft >= knobX - 12 && amberRight > knobX
            )
            var amberLeftOfKnob = 0
            for (x in 0 until maxOf(0, knobX - 20)) if (isAmber(bitmap.getPixel(x, row))) amberLeftOfKnob++
            assertEquals("Arabic must not fill the unwatched side", 0, amberLeftOfKnob)
        } else {
            assertTrue(
                "in English the watched part must start at the left edge and end at the knob: " +
                    "amber $amberLeft..$amberRight, knob at $knobX",
                amberLeft < knobX && amberRight <= knobX + 12
            )
            var amberRightOfKnob = 0
            for (x in (knobX + 20) until bitmap.width) if (isAmber(bitmap.getPixel(x, row))) amberRightOfKnob++
            assertEquals("English must not fill the unwatched side", 0, amberRightOfKnob)
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun timelineFillSitsLeftOfTheKnobInEnglish() {
        assertFillFollowsKnob(expectFillRightOfKnob = false)
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h360dp-xhdpi")
    fun timelineFillSitsRightOfTheKnobInArabic() {
        assertFillFollowsKnob(expectFillRightOfKnob = true)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerOverWhitePicture() {
        playerScreen("42-player-white", scene = "white")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerOverRealFrame() {
        playerScreen("43-player-photo", scene = "photo", brightness = 50, volume = 73)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerLiveChannel() {
        playerScreen("47-player-live", live = true)
    }

    /** The seek knob at both ends of the range: a circle on the track, never a flat edge. */
    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerSeekThumbAtStart() {
        playerScreen("58-thumb-start", seekAt = "start")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerSeekThumbAtMiddle() {
        playerScreen("59-thumb-mid", seekAt = "mid")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerSeekThumbAtEnd() {
        playerScreen("60-thumb-end", seekAt = "end")
    }

    /**
     * The series screen with the provider's real title format: one header per season, one line per
     * episode, and the episode he stopped in marked with how far he got.
     */
    private fun seriesScreen(name: String) {
        val activity = host()
        val binding = com.kiralcodes.megaplayer.databinding.ActivitySeriesDetailBinding
            .inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.cover.setImageBitmap(artwork())
        binding.titleText.text = "Breaking Bad ( عائلي )"
        binding.metaText.text = "Drama, Crime · 2008 · ★ 9.0 · Episodes: 7"
        binding.plotText.text = "A chemistry teacher with a quiet life and a modest family " +
            "discovers he is ill, and decides to secure his family's future before his time runs out."
        val episodes = listOf(
            episode("1", 1, 1, "Episode 1"),
            episode("2", 1, 2, "Cat's in the Bag"),
            episode("3", 1, 3, "And the Bag's in the River"),
            episode("4", 1, 4, "Cancer Man"),
            episode("5", 2, 1, "Seven Thirty-Seven"),
            episode("6", 2, 2, "Grilled"),
            episode("7", 2, 3, "Bit by a Dead Bee")
        )
        val progress = { episode: com.kiralcodes.megaplayer.data.Episode ->
            if (episode.id == "3") com.kiralcodes.megaplayer.data.UserDataStore
                .Progress(1_140_000L, 2_880_000L) else null
        }
        // Season 1 open on the episode he stopped in, season 2 closed: the shape he asked for.
        val rows = com.kiralcodes.megaplayer.ui.episodeRows(episodes, setOf(1), progress)
        val adapter = com.kiralcodes.megaplayer.ui.EpisodeAdapter(onClick = { })
        binding.episodesRecycler.layoutManager = LinearLayoutManager(activity)
        binding.episodesRecycler.adapter = adapter
        adapter.submitList(rows)
        binding.resumeButton.text = activity.getString(
            R.string.resume_episode,
            activity.getString(R.string.season_episode, "1", "3"),
            activity.resources.getQuantityString(R.plurals.minutes_left, 29, "29")
        )
        binding.resumeButton.visibility = View.VISIBLE
        flush()
        capture(name, binding.root)
    }

    private fun episode(id: String, season: Int, number: Int, title: String) =
        com.kiralcodes.megaplayer.data.Episode(
            id = id,
            title = String.format(
                java.util.Locale.US,
                "Breaking Bad ( عائلي ) - S%02dE%02d - %s",
                season,
                number,
                title
            ),
            season = season,
            number = number,
            containerExtension = "mp4",
            plot = null,
            duration = "00:48:00"
        )

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun seriesEpisodesEnglish() {
        seriesScreen("68-series-episodes")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun seriesEpisodesArabic() {
        seriesScreen("69-series-episodes-ar")
    }

    /** The Movies home as it reads now: the chart row, then one shelf per category with its count. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun homeTrendShelves() {
        trendShelves("71-home-trend")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun homeTrendShelvesArabic() {
        trendShelves("72-home-trend-ar")
    }

    private fun trendShelves(name: String) {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        hero.heroTopRow.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)
        hero.accountChip.text = "kira20262"
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE
        binding.bottomNav.selectedItemId = R.id.tab_movies
        artworkHero(hero, "حريم السلطان - مترجم", "2011 · دراما، حركة ومغامرة")

        val adapter = HomeAdapter(
            onChannel = {},
            onPoster = {},
            onResume = {},
            onSeeAll = {},
            onBack = {},
            isFavourite = { false },
            onFavourite = {}
        )
        binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
        binding.contentRecycler.adapter = adapter

        // The chart's own posters, filtered to titles this catalogue holds.
        val chart = listOf(
            com.kiralcodes.megaplayer.ui.TrendCard(
                "Shelter", 2026, null, false,
                listOf(PosterItem("1", "Shelter (2026)", null, "2026", false, "box"))
            ),
            com.kiralcodes.megaplayer.ui.TrendCard(
                "The Rainmaker", 1997, null, false,
                listOf(PosterItem("2", "The Rainmaker", null, "1997", false, "drama"))
            ),
            com.kiralcodes.megaplayer.ui.TrendCard(
                "Dune", 2021, null, false,
                listOf(PosterItem("3", "Dune", null, "2021", false, "box"))
            ),
            com.kiralcodes.megaplayer.ui.TrendCard(
                "Home Alone", 1990, null, false,
                listOf(PosterItem("4", "Home Alone", null, "1990", false, "cartoon"))
            )
        )
        adapter.submit(
            listOf(
                HomeItem.Header(activity.getString(R.string.trend_now), null),
                HomeItem.PosterRow(chart.map { it.poster }),
                HomeItem.Header(activity.getString(R.string.top_rated), null, 24),
                HomeItem.PosterRow(posters(6, series = false)),
                HomeItem.Header("BOX OFFICE MOVIES", null, 701),
                HomeItem.PosterRow(posters(6, series = false)),
                HomeItem.Header("MARVEL CINEMA", null, 72),
                HomeItem.PosterRow(posters(6, series = false))
            )
        )
        flush()
        val art = artwork()
        for (i in 0 until binding.contentRecycler.childCount) {
            val row = binding.contentRecycler.getChildAt(i)
            val list = row.findViewById<RecyclerView>(R.id.rowRecycler) ?: continue
            for (j in 0 until list.childCount) {
                val cell = list.getChildAt(j)
                (cell.findViewById<android.widget.ImageView>(R.id.image)
                    ?: cell.findViewById<android.widget.ImageView>(R.id.poster))
                    ?.setImageBitmap(art)
            }
        }
        flush()
        capture(name, binding.root)
    }

    /** The chooser: one chart title, every catalogue entry that answers to it, with its category. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun trendChooserEnglish() {
        chooser("73-trend-chooser")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun trendChooserArabic() {
        chooser("74-trend-chooser-ar")
    }

    private fun chooser(name: String) {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        hero.heroTopRow.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)
        hero.accountChip.text = "kira20262"
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE
        artworkHero(hero, "حريم السلطان - مترجم", "2011 · دراما، حركة ومغامرة")

        val adapter = HomeAdapter(
            onChannel = {},
            onPoster = {},
            onResume = {},
            onSeeAll = {},
            onBack = {},
            isFavourite = { false },
            onFavourite = {}
        )
        binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
        binding.contentRecycler.adapter = adapter
        adapter.submit(
            listOf(
                HomeItem.Header(activity.getString(R.string.trend_now), null),
                HomeItem.PosterRow(
                    listOf(
                        com.kiralcodes.megaplayer.ui.TrendCard(
                            "Shelter", 2026, null, false,
                            listOf(PosterItem("1", "Shelter (2026)", null, "2026", false, "box"))
                        ).poster
                    )
                )
            )
        )
        flush()

        // The app's own chooser, built by the same function the screen calls.
        val choices = listOf(
            com.kiralcodes.megaplayer.ui.TrendChoice("Shelter (2026)", "BOX OFFICE MOVIES"),
            com.kiralcodes.megaplayer.ui.TrendChoice("Take Shelter · 2011", "ENGLISH 2001-2016"),
            com.kiralcodes.megaplayer.ui.TrendChoice("Gimme Shelter · 2013", "MOVIES DRAMA"),
            com.kiralcodes.megaplayer.ui.TrendChoice("Shelter in Place 2021", "HORROR MOVIES"),
            com.kiralcodes.megaplayer.ui.TrendChoice("Shelter in Place SD", "HORROR MOVIES"),
            com.kiralcodes.megaplayer.ui.TrendChoice("Shelter in Place HD", "HORROR MOVIES")
        )
        val dialog = com.kiralcodes.megaplayer.ui.trendChooser(activity, choices.size, choices) { }

        val metrics = activity.resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        binding.root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        binding.root.layout(0, 0, width, height)
        flush(4)

        val panel = dialog.window!!.decorView
        // The dialog's list arrives with a height taken from a window it has not been laid out in;
        // let it wrap its rows so the capture shows every match.
        panel.findViewById<android.widget.ListView>(android.R.id.list)?.let { list ->
            list.layoutParams = list.layoutParams.also {
                it.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            }
        }
        panel.measure(
            View.MeasureSpec.makeMeasureSpec((width * 0.94f).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((height * 0.8f).toInt(), View.MeasureSpec.AT_MOST)
        )
        panel.layout(0, 0, panel.measuredWidth, panel.measuredHeight)
        flush(4)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        binding.root.draw(canvas)
        canvas.drawColor(0x99000000.toInt())
        canvas.save()
        canvas.translate((width - panel.measuredWidth) / 2f, (height - panel.measuredHeight) / 2.6f)
        panel.draw(canvas)
        canvas.restore()

        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name -> ${File(dir, "$name.png").absolutePath}")
        dialog.dismiss()
    }

    /** The Series tab: the Continue watching card opens the show, so it carries no play badge. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun seriesContinueRow() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        // The hero is the list's first item in the app; here it is attached above the list so the
        // captures keep showing it.
        val hero = com.kiralcodes.megaplayer.databinding.ViewHomeHeroBinding
            .inflate(activity.layoutInflater)
        (binding.contentRecycler.parent as? android.view.ViewGroup)?.addView(hero.root)
        binding.root.applySystemBarInsets(includeTop = false, includeBottom = false)
        hero.heroTopRow.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)
        hero.accountChip.text = "kira20262"
        binding.progress.visibility = View.GONE
        hero.countText.visibility = View.GONE
        binding.bottomNav.selectedItemId = R.id.tab_series
        artworkHero(hero, "حريم السلطان - مترجم", "2011 · دراما، حركة ومغامرة")

        val adapter = HomeAdapter(
            onChannel = {},
            onPoster = {},
            onResume = {},
            onSeeAll = {},
            onBack = {},
            isFavourite = { false },
            onFavourite = {}
        )
        binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
        binding.contentRecycler.adapter = adapter
        adapter.submit(
            listOf(
                HomeItem.Header("Continue watching", "continue"),
                HomeItem.Resumes(
                    listOf(
                        WideCard(
                            type = "episode",
                            id = "3",
                            ext = "mp4",
                            title = "Breaking Bad ( عائلي )",
                            subtitle = "S1 E1 · 40 min left",
                            image = null,
                            progress = 0.15f,
                            showProgress = true,
                            seriesId = "1396"
                        )
                    )
                ),
                HomeItem.Header("Recently added", "recent"),
                HomeItem.PosterRow(posters(6, series = true))
            )
        )
        flush()
        // The artwork itself is a stand-in; the card's controls are the real ones.
        val art = artwork()
        for (i in 0 until binding.contentRecycler.childCount) {
            binding.contentRecycler.getChildAt(i)
                .findViewById<android.widget.ImageView>(R.id.image)
                ?.setImageBitmap(art)
        }
        flush()
        capture("70-continue-row", binding.root)
    }

    /** The sheet again, in Arabic, with a saved position on the row so the time left is proven. */
    private fun playerEpisodesSheetWithProgress(name: String) {
        val binding = playerScreen("55-player-episodes", series = true)
        val activity = host()
        val sheetView = activity.layoutInflater.inflate(
            R.layout.sheet_player, binding.root as android.view.ViewGroup, false
        )
        sheetView.findViewById<android.widget.TextView>(R.id.sheetTitle).text =
            activity.getString(R.string.player_episodes)
        val list = sheetView.findViewById<android.widget.LinearLayout>(R.id.trackList)
        val episodes = listOf(
            com.kiralcodes.megaplayer.data.Episode("1", "Show - S01E01 - The Long Way Round", 1, 1, "mp4", null),
            com.kiralcodes.megaplayer.data.Episode("2", "Show - S01E02 - Two Kinds of Silence", 1, 2, "mp4", null),
            com.kiralcodes.megaplayer.data.Episode("3", "Show - S01E03 - Episode 3", 1, 3, "mp4", null),
            com.kiralcodes.megaplayer.data.Episode("4", "Show - S02E01 - A Door Left Open", 2, 1, "mp4", null)
        )
        com.kiralcodes.megaplayer.ui.episodeRows(
            episodes,
            progress = { episode ->
                if (episode.id == "2") com.kiralcodes.megaplayer.data.UserDataStore
                    .Progress(1_140_000L, 2_880_000L)
                else null
            }
        ).forEach { episodeRow ->
            if (episodeRow is com.kiralcodes.megaplayer.ui.EpisodeRow.Season) {
                val view = activity.layoutInflater.inflate(R.layout.item_sheet_section, list, false)
                view.findViewById<android.widget.TextView>(R.id.sectionName).text =
                    activity.getString(R.string.season_header, com.kiralcodes.megaplayer.ui.num(episodeRow.season))
                list.addView(view)
            } else {
                val item = episodeRow as com.kiralcodes.megaplayer.ui.EpisodeRow.Item
                val view = activity.layoutInflater.inflate(R.layout.item_track_row, list, false)
                view.findViewById<android.widget.TextView>(R.id.trackName).text =
                    com.kiralcodes.megaplayer.ui.episodeSheetLine(activity, item)
                view.findViewById<View>(R.id.trackCheck).visibility =
                    if (item.episode.id == "2") View.VISIBLE else View.INVISIBLE
                list.addView(view)
            }
        }
        (binding.root as android.widget.FrameLayout).addView(
            sheetView,
            android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM
            )
        )
        flush()
        capture(name, binding.root, drawSystemBars = false)
    }

    /** The screen Kira sees instead of a silent close, and the report it offers to share. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    fun crashScreen() {
        val activity = host()
        val binding = com.kiralcodes.megaplayer.databinding.ActivityCrashBinding
            .inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        val reportText = listOf(
            "Mega Player crash report",
            "",
            "When: 2026-12-20 08:19:46 UTC",
            "App: 0.7.3 (23)",
            "Android: Android 15 (API 35)",
            "Device: TECNO TECNO KM7k",
            "Error: android.view.ViewRootImpl\$CalledFromWrongThreadException",
            "Where:",
            "  android.view.ViewRootImpl.checkThread (ViewRootImpl.java:11592)",
            "  android.view.ViewRootImpl.requestLayout (ViewRootImpl.java:2653)",
            "  android.view.View.requestLayout (View.java:28226)",
            "  android.view.View.requestLayout (View.java:28226)",
            "  com.kiralcodes.megaplayer.ui.PlayerActivity.setupChannelStepping (PlayerActivity.kt:1012)",
            "  com.kiralcodes.megaplayer.ui.PlayerActivity.applyLineup (PlayerActivity.kt:988)",
            "  com.kiralcodes.megaplayer.ui.PlayerActivity.access\$applyLineup (PlayerActivity.kt:120)",
            "  com.kiralcodes.megaplayer.ui.PlayerActivity\$loadChannelLineup\$1.invokeSuspend (PlayerActivity.kt:975)",
            "  com.kiralcodes.megaplayer.ui.MpvEngine\$observer\$1.event (MpvEngine.kt:40)"
        ).joinToString("\n")
        val metrics = activity.resources.displayMetrics
        val indent = (14 * metrics.density).toInt()
        binding.reportText.text =
            com.kiralcodes.megaplayer.crash.CrashScreen.withHangingIndent(reportText, indent)
        binding.crashNote.visibility = View.GONE
        binding.root.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
        )
        binding.root.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        com.kiralcodes.megaplayer.crash.CrashScreen.fit(
            binding.reportScroll,
            binding.reportText,
            (metrics.heightPixels * com.kiralcodes.megaplayer.crash.CrashScreen.MAX_HEIGHT_FRACTION).toInt()
        )
        flush()
        capture("65-crash-screen", binding.root)
    }

    /** A channel with nothing beside it keeps both chevrons, dimmed: the control never vanishes. */
    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerLiveNoNeighbour() {
        playerScreen("64-live-no-neighbour", live = true, noNeighbour = true)
    }

    /** The live channel list over the picture, empty search first and then with a name typed. */
    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerChannelSheet() {
        playerScreen("61-channel-sheet", live = true, channelSheet = "")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerChannelSheetSearched() {
        playerScreen("62-channel-sheet-search", live = true, channelSheet = "OSN")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h360dp-xhdpi")
    fun playerChannelSheetArabic() {
        playerScreen("63-channel-sheet-ar", live = true, channelSheet = "beIN")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerLivePaused() {
        playerScreen("48-player-live-paused", live = true, livePaused = true)
    }

    /**
     * In Arabic the start is the right side, so previous and next must point opposite ways. A
     * chevron that keeps its left-to-right direction makes the two buttons look identical.
     */
    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h360dp-xhdpi")
    fun channelChevronsMirrorInArabic() {
        val activity = host()
        val prev = activity.getDrawable(R.drawable.ic_chevron_back)
        val next = activity.getDrawable(R.drawable.ic_channel_next)
        assertTrue("the previous-channel chevron does not mirror", prev != null && prev.isAutoMirrored)
        assertTrue("the next-channel chevron does not mirror", next != null && next.isAutoMirrored)
    }

    /** Which physical side each skip sits on, printed so the Arabic order can be read. */
    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h360dp-xhdpi")
    fun skipPositionsInArabic() {
        val binding = playerScreen("53-skip-order-ar")
        val back = IntArray(2).also { binding.back15Group.getLocationOnScreen(it) }
        val forward = IntArray(2).also { binding.forward15Group.getLocationOnScreen(it) }
        println("SKIPORDER back=${back[0]} forward=${forward[0]} width=${binding.transport.width}")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun skipPositionsInEnglish() {
        val binding = playerScreen("54-skip-order-en")
        val back = IntArray(2).also { binding.back15Group.getLocationOnScreen(it) }
        val forward = IntArray(2).also { binding.forward15Group.getLocationOnScreen(it) }
        println("SKIPORDER back=${back[0]} forward=${forward[0]} width=${binding.transport.width}")
    }

    /** The Episodes sheet, drawn with the same rows the player builds at runtime. */
    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerEpisodesSheet() {
        val binding = playerScreen("55-player-episodes", series = true)
        val activity = host()
        val sheetView = activity.layoutInflater.inflate(
            R.layout.sheet_player, binding.root as android.view.ViewGroup, false
        )
        sheetView.findViewById<android.widget.TextView>(R.id.sheetTitle).text = "Episodes"
        val list = sheetView.findViewById<android.widget.LinearLayout>(R.id.trackList)
        fun section(text: String) {
            val view = activity.layoutInflater.inflate(R.layout.item_sheet_section, list, false)
            view.findViewById<android.widget.TextView>(R.id.sectionName).text = text
            list.addView(view)
        }
        val episodes = listOf(
            com.kiralcodes.megaplayer.data.Episode("1", "Show - S01E01 - The Long Way Round", 1, 1, "mp4", null),
            com.kiralcodes.megaplayer.data.Episode("2", "Show - S01E02 - Two Kinds of Silence", 1, 2, "mp4", null),
            com.kiralcodes.megaplayer.data.Episode("3", "Show - S01E03 - Episode 3", 1, 3, "mp4", null),
            com.kiralcodes.megaplayer.data.Episode("4", "Show - S02E01 - A Door Left Open", 2, 1, "mp4", null),
            com.kiralcodes.megaplayer.data.Episode("5", "Show - S02E02 - Episode 2", 2, 2, "mp4", null)
        )
        com.kiralcodes.megaplayer.ui.episodeRows(
            episodes,
            progress = { episode ->
                if (episode.id == "2") com.kiralcodes.megaplayer.data.UserDataStore
                    .Progress(1_140_000L, 2_880_000L)
                else null
            }
        ).forEach { episodeRow ->
            if (episodeRow is com.kiralcodes.megaplayer.ui.EpisodeRow.Season) {
                section(activity.getString(R.string.season_header, com.kiralcodes.megaplayer.ui.num(episodeRow.season)))
            } else {
                val item = episodeRow as com.kiralcodes.megaplayer.ui.EpisodeRow.Item
                val view = activity.layoutInflater.inflate(R.layout.item_track_row, list, false)
                view.findViewById<android.widget.TextView>(R.id.trackName).text =
                    com.kiralcodes.megaplayer.ui.episodeSheetLine(activity, item)
                view.findViewById<View>(R.id.trackCheck).visibility =
                    if (item.episode.id == "2") View.VISIBLE else View.INVISIBLE
                list.addView(view)
            }
        }
        (binding.root as android.widget.FrameLayout).addView(
            sheetView,
            android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM
            )
        )
        flush()
        capture("55-player-episodes", binding.root, drawSystemBars = false)
    }

    /**
     * Which arc is which, proved rather than described: back is tinted red and forward green, so
     * the Arabic capture shows at a glance which side each one physically took.
     */
    private fun skipOrderProof(name: String) {
        val binding = playerScreen(name)
        binding.back15.setImageTintList(android.content.res.ColorStateList.valueOf(Color.RED))
        binding.forward15.setImageTintList(android.content.res.ColorStateList.valueOf(Color.GREEN))
        flush()
        capture(name, binding.root, drawSystemBars = false)
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h360dp-xhdpi")
    fun skipOrderProofArabic() {
        skipOrderProof("56-skip-order-ar")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun skipOrderProofEnglish() {
        skipOrderProof("57-skip-order-en")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerLiveOverWhite() {
        playerScreen("51-player-live-white", live = true, scene = "white")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h360dp-xhdpi")
    fun playerLiveChannelArabic() {
        playerScreen("49-player-live-ar", live = true, programme = "الدوري الإنجليزي · 67:10")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerSeriesWithNext() {
        playerScreen("50-player-series", series = true)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerAfterDoubleTap() {
        playerScreen("46-player-jump", scene = "white", jumped = true)
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h360dp-xhdpi")
    fun playerOverWhitePictureArabic() {
        playerScreen("44-player-white-ar", scene = "white", programme = "الدوري الإنجليزي · 67:10")
    }

    /** A label must show the whole number, at the largest font scale the system can hand us. */
    private fun assertLabelsFitAtLargeFont() {
        val binding = playerScreen("45-player-font-scale")
        // The four values the release gate names, at whatever the largest font scale is.
        for (value in listOf(0, 3, 73, 100)) {
            binding.brightnessLabel.text = "$value%"
            binding.volumeLabel.text = "$value%"
            flush()
            listOf(
                "brightness" to binding.brightnessLabel,
                "volume" to binding.volumeLabel
            ).forEach { (name, label) ->
                val needed = label.paint.measureText(label.text.toString()) +
                    label.paddingStart + label.paddingEnd
                assertTrue(
                    "$name label at $value% is narrower than its text: needs $needed, " +
                        "has ${label.width}",
                    label.width + 0.5f >= needed
                )
                assertEquals("$name label at $value% is ellipsized", 0, label.layout.getEllipsisCount(0))
                assertEquals("$name label at $value% wrapped", 1, label.layout.lineCount)
            }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun labelsFitAtTheLargestFontScale() {
        RuntimeEnvironment.setFontScale(2.0f)
        try {
            assertLabelsFitAtLargeFont()
        } finally {
            RuntimeEnvironment.setFontScale(1.0f)
        }
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w800dp-h360dp-xhdpi")
    fun labelsFitAtTheLargestFontScaleInArabic() {
        RuntimeEnvironment.setFontScale(2.0f)
        try {
            assertLabelsFitAtLargeFont()
        } finally {
            RuntimeEnvironment.setFontScale(1.0f)
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerOverlayDark() {
        playerScreen("33-player-dark", scene = "dark")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerOverlayPillar() {
        playerScreen("34-player-pillar", scene = "pillar")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerOverlayLocked() {
        playerScreen("35-player-locked", locked = true)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun playerOverlayDragging() {
        playerScreen("36-player-drag", dragging = true)
    }

    @Test
    fun channelInfo() {
        val activity = host()
        val binding = com.kiralcodes.megaplayer.databinding.ActivityChannelInfoBinding
            .inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.channelRoot.applySystemBarInsets(includeTop = true, includeBottom = true)
        simulateBars(binding.root)

        binding.channelTitle.text = "LBC International"
        binding.channelCategory.text = "Lebanon"
        binding.channelLogo.setImageResource(R.drawable.ic_channel)
        binding.channelBackdrop.setImageBitmap(artwork())
        binding.nowTitle.text = "نشرة الأخبار المسائية"
        binding.nowTime.text = "20:00 - 21:00"
        binding.nowProgress.progress = 460
        binding.progress.visibility = View.GONE

        val programmes = listOf(
            "19:00" to "ساعة وناس",
            "20:00" to "نشرة الأخبار المسائية",
            "21:00" to "بلا رقابة",
            "22:00" to "الفيلم: الطريق الطويل",
            "00:15" to "ملفات الليل"
        )
        val inflater = android.view.LayoutInflater.from(activity)
        programmes.forEachIndexed { index, (time, title) ->
            val row = inflater.inflate(R.layout.item_epg_programme, binding.scheduleList, false)
            row.findViewById<android.widget.TextView>(R.id.programmeTime).text = time
            row.findViewById<android.widget.TextView>(R.id.programmeTitle).text = title
            if (index == 1) {
                row.findViewById<View>(R.id.programmeNow).visibility = View.VISIBLE
                row.findViewById<android.widget.TextView>(R.id.programmeTitle)
                    .setTextColor(activity.getColor(R.color.accent))
            }
            binding.scheduleList.addView(row)
        }
        flush()
        capture("14-channel-info", binding.root)
    }


    @Test
    fun live() {
        val binding = mainScreen(R.id.tab_live, 14)
        capture("02-live", binding.root)
    }

    @Test
    fun movies() {
        val binding = mainScreen(R.id.tab_movies, 12)
        capture("03-movies", binding.root)
    }

    @Test
    fun series() {
        val binding = mainScreen(R.id.tab_series, 12)
        capture("04-series", binding.root)
    }

    @Test
    fun login() {
        val activity = host()
        val binding = ActivityLoginBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = true)
        simulateBars(binding.root)
        binding.serverInput.setText("http://provider.example:8080")
        binding.usernameInput.setText("kira")
        capture("01-login", binding.root)
    }

    @Test
    fun settings() {
        val activity = host()
        val binding = ActivitySettingsBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = true)
        simulateBars(binding.root)
        binding.serverValue.text = "http://provider.example:8080"
        binding.usernameValue.text = "kira"
        binding.expiresValue.text = "Expires · 13/12/2029"
        binding.versionText.text = BuildConfig.VERSION_NAME
        binding.cacheValue.text = "18.4 MB"
        binding.languageGroup.check(R.id.langSystem)
        binding.engineValue.text = "Automatic"
        binding.seekValue.text = "10 s"
        binding.switchAutoPlayNext.isChecked = true
        binding.switchPip.isChecked = true
        binding.switchHardware.isChecked = true
        binding.switchSsa.isChecked = true
        binding.switchPassthrough.isChecked = false
        capture("05-settings", binding.root)
    }

    private data class DrawerRow(val id: String, val name: String, val count: Int)

    /** Each tab has its own categories from its own endpoint; these are deliberately different sets. */
    private fun rowsFor(section: Int): List<DrawerRow> = when (section) {
        R.id.tab_live -> listOf(
            DrawerRow("", "All", 12_480),
            DrawerRow("1", "Lebanon", 1_204),
            DrawerRow("2", "Sports", 612),
            DrawerRow("3", "News", 88),
            DrawerRow("4", "Cinema", 2_340),
            DrawerRow("5", "Kids", 45),
            DrawerRow("6", "Music", 310),
            DrawerRow("7", "Documentary", 122),
            DrawerRow("8", "النوات الرياضية العربية المباشرة والبطولات", 148),
            DrawerRow("9", "مسلسلات وبرامج التلفزيون العربي والمنوعات", 530),
            DrawerRow("10", "أفلام وثائقية باللغة العربية", 94)
        )

        R.id.tab_movies -> listOf(
            DrawerRow("", "All", 48_884),
            DrawerRow("101", "Action & Thriller", 6_410),
            DrawerRow("102", "Comedy", 5_220),
            DrawerRow("103", "Drama", 4_870),
            DrawerRow("104", "Horror", 2_140),
            DrawerRow("105", "Sci-Fi & Fantasy", 1_980),
            DrawerRow("106", "Kids & Animation", 1_150),
            DrawerRow("107", "Romance", 940),
            DrawerRow("108", "أفلام عربية حديثة", 1_830),
            DrawerRow("109", "أفلام عربية كلاسيكية", 620)
        )

        else -> listOf(
            DrawerRow("", "All", 9_730),
            DrawerRow("201", "Drama", 3_120),
            DrawerRow("202", "Crime & Mystery", 870),
            DrawerRow("203", "Comedy", 1_240),
            DrawerRow("204", "Sci-Fi", 410),
            DrawerRow("205", "Documentary", 320),
            DrawerRow("206", "Turkish Dramas", 960),
            DrawerRow("207", "مسلسلات عربية درامية", 1_280),
            DrawerRow("208", "مسلسلات تركية مدبلجة", 640)
        )
    }

    private fun drawerScreen(section: Int, title: String, selected: String, query: String = ""): ActivityMainBinding {
        val binding = mainScreen(section, 12)
        (binding.contentRecycler.parent as? android.view.ViewGroup)
            ?.findViewById<android.widget.TextView>(R.id.headerTitle)?.text = title
        binding.drawerTitle.text = title
        binding.drawerContainer.visibility = View.VISIBLE
        binding.drawerScrim.alpha = 1f
        val density = binding.root.context.resources.displayMetrics.density
        binding.drawerPanel.layoutParams = binding.drawerPanel.layoutParams.also {
            it.width = (binding.root.context.resources.displayMetrics.widthPixels * 0.86f).toInt()
        }
        val adapter = DrawerCategoryAdapter {}
        binding.drawerRecycler.layoutManager = LinearLayoutManager(binding.root.context)
        binding.drawerRecycler.adapter = adapter
        val rows = rowsFor(section)
        val all = rows.map { Category(it.id, it.name) }
        val counts = rows.associate { it.id to it.count }
        val shown = if (query.isBlank()) all else all.filter { it.name.contains(query, true) }
        adapter.submit(shown, selected, counts)
        binding.drawerSearch.setText(query)
        binding.drawerSearch.hint = if (query.isBlank()) "Search categories…" else null
        flush()
        return binding
    }

    @Test
    fun liveDrawer() {
        val binding = drawerScreen(R.id.tab_live, "Live", "2")
        capture("06-live-drawer", binding.root)
    }

    @Test
    fun moviesDrawer() {
        val binding = drawerScreen(R.id.tab_movies, "Movies", "103")
        capture("07-movies-drawer", binding.root)
    }

    @Test
    fun seriesDrawer() {
        val binding = drawerScreen(R.id.tab_series, "Series", "207")
        capture("08-series-drawer", binding.root)
    }

    @Test
    fun drawerSearch() {
        val binding = drawerScreen(R.id.tab_live, "Live", "2", query = "رياض")
        capture("09-drawer-search", binding.root)
    }
}
