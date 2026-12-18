package com.kiralcodes.megaplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.ui.AccountsActivity
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Draws the real screens, with real data from a mock panel, to build/screenshots. These are the
 * pictures sent with a release: they show what the app renders, not a mock-up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class AppScreensTest {

    private lateinit var server: MockWebServer
    private lateinit var accountId: String

    private fun body(action: String): String = when (action) {
        "get_live_categories" ->
            """[{"category_id":"1","category_name":"Lebanon"},{"category_id":"2","category_name":"Sports"},{"category_id":"3","category_name":"Cinema"}]"""

        "get_vod_categories" ->
            """[{"category_id":"10","category_name":"Cinema"},{"category_id":"11","category_name":"Drama"}]"""

        "get_series_categories" -> """[{"category_id":"20","category_name":"Drama"}]"""
        "get_live_streams" -> {
            val names = listOf(
                "LBC International", "MTV Lebanon", "Al Jadeed", "beIN Sports 1 HD",
                "beIN Sports 2 HD", "Sky News Arabia", "Al Jazeera", "MBC 1",
                "Rotana Cinema", "National Geographic Abu Dhabi", "AD Sports 1 Premium",
                "SSC 1 HD", "Al Kass One HD", "OTV", "Future TV", "Tele Liban"
            )
            val out = StringBuilder("[")
            names.forEachIndexed { index, name ->
                if (index > 0) out.append(',')
                out.append(
                    """{"num":${index + 1},"name":"$name","stream_id":${index + 1},"stream_icon":"","category_id":"${(index % 3) + 1}","added":"${1_700_000_000 + index * 1000}"}"""
                )
            }
            out.append(']').toString()
        }

        "get_vod_streams" -> {
            val names = listOf(
                "Dune: Part Two", "The Batman", "Oppenheimer", "Gladiator II", "Interstellar",
                "Blade Runner 2049", "Heat", "The Godfather", "Casino", "Pulp Fiction",
                "Se7en", "Whiplash", "Arrival", "Sicario", "Prisoners", "Nightcrawler"
            )
            val out = StringBuilder("[")
            names.forEachIndexed { index, name ->
                if (index > 0) out.append(',')
                out.append(
                    """{"num":${index + 1},"name":"$name","stream_id":${index + 1},"stream_icon":"","rating":"${7 + (index % 3)}.${index % 9}","added":"${1_700_000_000 + index * 10_000}","category_id":"10","container_extension":"mp4","year":"2021"}"""
                )
            }
            out.append(']').toString()
        }

        "get_series" -> {
            val names = listOf(
                "Shogun", "Fallout", "The Bear", "Succession", "The Last of Us", "Severance",
                "Breaking Bad", "The Wire", "Dark"
            )
            val out = StringBuilder("[")
            names.forEachIndexed { index, name ->
                if (index > 0) out.append(',')
                out.append(
                    """{"num":${index + 1},"name":"$name","series_id":${index + 1},"cover":"","genre":"Drama","releaseDate":"2019-01-01","rating":"${8 + (index % 2)}.0","last_modified":"${1_700_000_000 + index * 10_000}","category_id":"20"}"""
                )
            }
            out.append(']').toString()
        }

        else -> "{}"
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                return MockResponse().setBody(body(action))
            }
        }
        server.start()
        val context: Context = ApplicationProvider.getApplicationContext()
        CatalogueStore(context).clear()
        val url = server.url("/").toString()
        accountId = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(
            Account(accountId, url, "kira", "secret", "kira", 1_893_456_000L, System.currentTimeMillis())
        )
        accounts.save(
            Account(
                AccountStore.idFor(url, "living"),
                url,
                "living",
                "secret",
                "Kira Living",
                null,
                System.currentTimeMillis()
            )
        )
        accounts.setActive(accountId)
        val user = UserDataStore(context, accountId)
        user.clear()
        user.toggleFavourite("live:4")
        user.touch(
            Recent("movie:1", "movie", "1", "Dune: Part Two", null, null, "mp4",
                2_100_000L, 9_000_000L, System.currentTimeMillis())
        )
        user.touch(
            Recent("movie:3", "movie", "3", "Oppenheimer", null, null, "mp4",
                600_000L, 10_800_000L, System.currentTimeMillis() - 60_000L)
        )
        user.touch(
            Recent("episode:1", "episode", "1", "Shogun", "S1 E4", null, "mp4",
                900_000L, 3_600_000L, System.currentTimeMillis() - 120_000L)
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun idle(times: Int = 30) {
        repeat(times) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun waitFor(timeoutMs: Long = 25_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle(2)
            if (condition()) return
            Thread.sleep(20)
        }
    }

    private fun capture(name: String, root: View) {
        val metrics = root.context.resources.displayMetrics
        val density = metrics.density
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        idle(6)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)

        val statusHeight = (28 * density).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 12 * density
            alpha = 220
        }
        canvas.drawText("20:45", 14 * density, statusHeight * 0.72f, paint)
        val right = width - 14 * density
        canvas.drawRect(
            right - 26 * density, statusHeight * 0.42f,
            right - 4 * density, statusHeight * 0.72f, paint
        )
        val navPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 90
        }
        val barTop = height - (10 * density)
        canvas.drawRoundRect(
            width / 2f - 50 * density, barTop, width / 2f + 50 * density, barTop + 3 * density,
            2 * density, 2 * density, navPaint
        )

        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name -> ${File(dir, "$name.png").absolutePath}")
    }

    private fun openMain(tab: Int): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val root = activity.findViewById<View>(R.id.rootView)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        if (tab != R.id.tab_live) {
            activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = tab
        }
        val recycler = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        waitFor {
            val adapter = recycler.adapter as? HomeAdapter
            adapter != null && (0 until adapter.itemCount).any {
                adapter.item(it) is HomeItem.PosterCell || adapter.item(it) is HomeItem.ChannelLine
            }
        }
        idle(20)
        return activity
    }

    @Test
    fun liveHome() {
        val activity = openMain(R.id.tab_live)
        capture("10-live-home", activity.findViewById(R.id.rootView))
    }

    @Test
    fun moviesHome() {
        val activity = openMain(R.id.tab_movies)
        capture("11-movies-home", activity.findViewById(R.id.rootView))
    }

    @Test
    fun seriesHome() {
        val activity = openMain(R.id.tab_series)
        capture("12-series-home", activity.findViewById(R.id.rootView))
    }

    @Test
    fun accountsScreen() {
        val activity = Robolectric.buildActivity(AccountsActivity::class.java).setup().get()
        capture("13-accounts", activity.findViewById(R.id.accountsRoot))
    }
}
