package com.kiralcodes.megaplayer

import android.graphics.Bitmap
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
import com.kiralcodes.megaplayer.ui.PosterAdapter
import com.kiralcodes.megaplayer.ui.PosterItem
import com.kiralcodes.megaplayer.ui.applySystemBarInsets
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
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
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = false)
        simulateBars(binding.root)
        binding.accountChip.text = "kira"
        binding.progress.visibility = View.GONE
        binding.countText.visibility = View.VISIBLE

        binding.headerTitle.text = "Live"

        when (section) {
            R.id.tab_live -> {
                binding.bottomNav.selectedItemId = R.id.tab_live
                binding.countText.text = "12,480 channels"
                val adapter = ChannelAdapter {}
                binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
                binding.contentRecycler.adapter = adapter
                adapter.setItems(channels(items))
            }

            R.id.tab_movies -> {
                binding.bottomNav.selectedItemId = R.id.tab_movies
                binding.countText.text = "3,214 movies"
                val adapter = PosterAdapter {}
                binding.contentRecycler.layoutManager = GridLayoutManager(activity, 3)
                binding.contentRecycler.adapter = adapter
                adapter.setItems(posters(items, series = false))
            }

            else -> {
                binding.bottomNav.selectedItemId = R.id.tab_series
                binding.countText.text = "812 series"
                val adapter = PosterAdapter {}
                binding.contentRecycler.layoutManager = GridLayoutManager(activity, 3)
                binding.contentRecycler.adapter = adapter
                adapter.setItems(posters(items, series = true))
            }
        }
        flush()
        return binding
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
        binding.serverValue.text = "Server: http://provider.example:8080"
        binding.usernameValue.text = "Username: kira"
        binding.expiresValue.text = "Expires: 13/12/2029"
        binding.versionText.text = "Version 0.2.0"
        binding.languageGroup.check(R.id.langSystem)
        capture("05-settings", binding.root)
    }

    private fun drawerCategories(): List<Category> = listOf(
        Category("", "All"),
        Category("1", "Lebanon"),
        Category("2", "Sports"),
        Category("3", "News"),
        Category("4", "Cinema"),
        Category("5", "Kids"),
        Category("6", "Music"),
        Category("7", "Documentary"),
        Category("8", "النوات الرياضية العربية المباشرة والبطولات"),
        Category("9", "مسلسلات وبرامج التلفزيون العربي والمنوعات"),
        Category("10", "أفلام وثائقية باللغة العربية")
    )

    private fun drawerCounts(selected: String): Map<String, Int> {
        val counts = HashMap<String, Int>()
        counts[""] = 12_480
        listOf(1_204, 612, 88, 2_340, 45, 310, 122, 148, 530, 94).forEachIndexed { index, value ->
            counts[(index + 1).toString()] = value
        }
        return counts
    }

    private fun drawerScreen(section: Int, title: String, selected: String, query: String = ""): ActivityMainBinding {
        val binding = mainScreen(section, 12)
        binding.headerTitle.text = title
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
        val all = drawerCategories()
        val shown = if (query.isBlank()) all else all.filter { it.name.contains(query, true) }
        adapter.submit(shown, selected, drawerCounts(selected))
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
        val binding = drawerScreen(R.id.tab_movies, "Movies", "4")
        capture("07-movies-drawer", binding.root)
    }

    @Test
    fun seriesDrawer() {
        val binding = drawerScreen(R.id.tab_series, "Series", "9")
        capture("08-series-drawer", binding.root)
    }

    @Test
    fun drawerSearch() {
        val binding = drawerScreen(R.id.tab_live, "Live", "2", query = "رياض")
        capture("09-drawer-search", binding.root)
    }
}
