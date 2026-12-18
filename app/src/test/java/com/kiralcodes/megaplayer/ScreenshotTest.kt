package com.kiralcodes.megaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.data.LiveChannel
import com.kiralcodes.megaplayer.ui.CategoryAdapter
import com.kiralcodes.megaplayer.ui.Row
import com.kiralcodes.megaplayer.ui.RowAdapter
import com.kiralcodes.megaplayer.databinding.ActivityLoginBinding
import com.kiralcodes.megaplayer.databinding.ActivityMainBinding
import com.kiralcodes.megaplayer.databinding.ActivitySettingsBinding
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Renders the real layouts with sample data so we can look at the screens without a device.
 * Run: gradle :app:testDebugUnitTest --tests '*ScreenshotTest*'
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class ScreenshotTest {

    private fun host(): AppCompatActivity {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MegaPlayer)
        return controller.setup().get()
    }

    private fun flush(times: Int = 40) {
        repeat(times) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun capture(name: String, root: View) {
        val metrics = root.context.resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        flush(5)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name -> ${File(dir, "$name.png").absolutePath}")
    }

    @Test
    fun login() {
        val activity = host()
        val binding = ActivityLoginBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.serverInput.setText("http://provider.example:8080")
        binding.usernameInput.setText("kira")
        capture("01-login", binding.root)
    }

    private fun categories(): List<Category> = listOf(
        Category("", "All"),
        Category("1", "Lebanon"),
        Category("2", "Sports"),
        Category("3", "News"),
        Category("4", "Movies"),
        Category("5", "Kids")
    )

    private fun liveRows(): List<Row> = listOf(
        "LBC", "MTV", "Al Jadeed", "Future TV", "OTV", "Tele Liban",
        "beIN Sports 1", "beIN Sports 2", "Sky News Arabia", "Al Jazeera"
    ).mapIndexed { index, name ->
        Row.Channel(LiveChannel("$index", name, null, "1", null))
    }

    private fun posterRows(series: Boolean): List<Row> {
        val names = if (series) {
            listOf("Breaking Bad", "The Wire", "Succession", "Dark", "Severance", "The Bear",
                "Chernobyl", "Fargo", "Better Call Saul")
        } else {
            listOf("Heat", "The Godfather", "Goodfellas", "Casino", "Pulp Fiction", "Se7en",
                "The Departed", "Sicario", "Prisoners")
        }
        return names.mapIndexed { index, name ->
            Row.Poster(
                id = "$index",
                title = name,
                image = null,
                subtitle = if (series) "2019 · Drama" else "1995 · ★ 8.3",
                isSeries = series
            )
        }
    }

    @Test
    fun live() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.accountChip.text = "kira"
        binding.progress.visibility = View.GONE
        binding.bottomNav.selectedItemId = R.id.tab_live

        val categoryAdapter = CategoryAdapter {}
        binding.categoriesRecycler.layoutManager =
            LinearLayoutManager(activity, androidx.recyclerview.widget.RecyclerView.HORIZONTAL, false)
        binding.categoriesRecycler.adapter = categoryAdapter
        categoryAdapter.submit(categories(), "")

        val rowAdapter = RowAdapter {}
        binding.contentRecycler.layoutManager = LinearLayoutManager(activity)
        binding.contentRecycler.adapter = rowAdapter
        rowAdapter.submitList(liveRows())
        flush()
        capture("02-live", binding.root)
    }

    @Test
    fun movies() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.accountChip.text = "kira"
        binding.progress.visibility = View.GONE
        binding.bottomNav.selectedItemId = R.id.tab_movies

        val categoryAdapter = CategoryAdapter {}
        binding.categoriesRecycler.layoutManager =
            LinearLayoutManager(activity, androidx.recyclerview.widget.RecyclerView.HORIZONTAL, false)
        binding.categoriesRecycler.adapter = categoryAdapter
        categoryAdapter.submit(categories(), "")

        val rowAdapter = RowAdapter {}
        binding.contentRecycler.layoutManager = GridLayoutManager(activity, 3)
        binding.contentRecycler.adapter = rowAdapter
        rowAdapter.submitList(posterRows(false))
        flush()
        capture("03-movies", binding.root)
    }

    @Test
    fun series() {
        val activity = host()
        val binding = ActivityMainBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.accountChip.text = "kira"
        binding.progress.visibility = View.GONE
        binding.bottomNav.selectedItemId = R.id.tab_series

        val categoryAdapter = CategoryAdapter {}
        binding.categoriesRecycler.layoutManager =
            LinearLayoutManager(activity, androidx.recyclerview.widget.RecyclerView.HORIZONTAL, false)
        binding.categoriesRecycler.adapter = categoryAdapter
        categoryAdapter.submit(categories(), "")

        val rowAdapter = RowAdapter {}
        binding.contentRecycler.layoutManager = GridLayoutManager(activity, 3)
        binding.contentRecycler.adapter = rowAdapter
        rowAdapter.submitList(posterRows(true))
        flush()
        capture("04-series", binding.root)
    }

    @Test
    fun settings() {
        val activity = host()
        val binding = ActivitySettingsBinding.inflate(activity.layoutInflater)
        activity.setContentView(binding.root)
        binding.serverValue.text = "Server: http://provider.example:8080"
        binding.usernameValue.text = "Username: kira"
        binding.expiresValue.text = "Expires: 13/12/2029"
        binding.versionText.text = "Version 0.1.2"
        binding.languageGroup.check(R.id.langSystem)
        capture("05-settings", binding.root)
    }
}
