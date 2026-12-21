package com.kiralcodes.megaplayer

import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.TrendSource
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.ui.EpisodeAdapter
import com.kiralcodes.megaplayer.ui.EpisodeRow
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import com.kiralcodes.megaplayer.ui.SeriesDetailActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A show he is a few episodes into is one card in Continue watching, and opening the show shows
 * where he got to: the episode he stopped in, the one after it, and the ones already watched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class SeriesProgressTest {

    private lateinit var server: MockWebServer
    private lateinit var accountId: String

    private val episodeOne = "101"
    private val episodeTwo = "102"
    private val episodeThree = "103"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().contains("/rss/")) {
                    return MockResponse().setBody("""{"feed":{"entry":[]}}""")
                }
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val body = when (action) {
                    "get_series_categories" ->
                        """[{"category_id":"1","category_name":"Drama","parent_id":0}]"""

                    "get_series" ->
                        """[{"num":1,"name":"McMafia","series_id":7,"cover":"","plot":"","genre":"","rating":"","rating_5based":0,"year":"2018","added":"1600000000","category_id":"1"}]"""

                    "get_series_info" -> """{"info":{"plot":"","genre":"","cover":"","year":"2018"},"episodes":{"1":[""" +
                        """{"id":"$episodeOne","episode_num":1,"title":"Episode 1","container_extension":"mp4","info":{"duration":"00:50:00"}},""" +
                        """{"id":"$episodeTwo","episode_num":2,"title":"Episode 2","container_extension":"mp4","info":{"duration":"00:52:00"}},""" +
                        """{"id":"$episodeThree","episode_num":3,"title":"Episode 3","container_extension":"mp4","info":{"duration":"00:48:00"}}]}}"""

                    else -> "[]"
                }
                return MockResponse().setBody(body)
            }
        }
        server.start()
        TrendSource.host = server.url("/").toString()
        CatalogueStore(ApplicationProvider.getApplicationContext()).clear()
        val url = server.url("/").toString()
        val accounts = AccountStore(ApplicationProvider.getApplicationContext())
        accountId = AccountStore.idFor(url, "kira")
        accounts.save(
            Account(
                id = accountId,
                server = url,
                username = "kira",
                password = "secret",
                label = "kira",
                expiresAt = null,
                addedAt = System.currentTimeMillis()
            )
        )
        accounts.setActive(accountId)
        seed()
    }

    /** Two episodes of one show: the first ran to the credits, the second is 26 minutes in. */
    private fun seed() {
        val store = UserDataStore(ApplicationProvider.getApplicationContext(), accountId)
        val now = System.currentTimeMillis()
        store.touch(
            Recent(
                key = "episode:$episodeOne",
                type = "episode",
                id = episodeOne,
                title = "McMafia",
                subtitle = "S1 E1",
                image = null,
                ext = "mp4",
                positionMs = 49 * 60_000L + 30_000L,
                durationMs = 50 * 60_000L,
                updatedAt = now - 3 * 60 * 60_000L,
                seriesId = "7"
            )
        )
        store.touch(
            Recent(
                key = "episode:$episodeTwo",
                type = "episode",
                id = episodeTwo,
                title = "McMafia",
                subtitle = "S1 E2",
                image = null,
                ext = "mp4",
                positionMs = 26 * 60_000L,
                durationMs = 52 * 60_000L,
                updatedAt = now - 60 * 60_000L,
                seriesId = "7"
            )
        )
    }

    @After
    fun tearDown() {
        TrendSource.host = "https://itunes.apple.com"
        runCatching { server.shutdown() }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitFor(what: String, timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle()
            if (condition()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for $what")
    }

    @Test
    fun theRowHoldsOneCardForAShow() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_series
        waitFor("the series home") {
            val adapter = activity.findViewById<RecyclerView>(R.id.contentRecycler).adapter
            (adapter?.itemCount ?: 0) > 0
        }
        val shown = (activity.findViewById<RecyclerView>(R.id.contentRecycler).adapter as HomeAdapter).shown()
        val cards = shown.filterIsInstance<HomeItem.Resumes>().flatMap { it.items }
        assertEquals("one card for the show, not one per episode", 1, cards.size)
        val card = cards.first()
        assertEquals("the card is the episode he watched last", episodeTwo, card.id)
        assertTrue(
            "its line names that episode: " + card.subtitle,
            card.subtitle.orEmpty().contains("E2")
        )
        assertEquals("its progress is that episode's", 0.5f, card.progress, 0.02f)
    }

    @Test
    fun openingTheShowShowsWhereHeGotTo() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), SeriesDetailActivity::class.java)
            .putExtra("series_id", "7")
            .putExtra("series_name", "McMafia")
        val detail = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent).setup().get()
        waitFor("the resume control") {
            detail.findViewById<View>(R.id.resumeButton).visibility == View.VISIBLE
        }
        val resume = detail.findViewById<TextView>(R.id.resumeButton).text.toString()
        assertTrue("the resume control names the episode he stopped in: " + resume, resume.contains("E2"))
        val adapter = detail.findViewById<RecyclerView>(R.id.episodesRecycler).adapter as EpisodeAdapter
        val rows = adapter.currentList.filterIsInstance<EpisodeRow.Item>()
        assertNotNull("the episode list arrived", rows)
        val first = rows.first { it.episode.id == episodeOne }
        val second = rows.first { it.episode.id == episodeTwo }
        val third = rows.first { it.episode.id == episodeThree }
        assertTrue("the episode that ran to the credits reads as watched", first.finished)
        assertNotNull("the episode he stopped in carries its progress", second.progress)
        assertTrue("the one after it is marked next", third.next)
    }

    private fun forceAll(view: View) {
        view.forceLayout()
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) forceAll(view.getChildAt(i))
        }
    }

    private fun capture(activity: android.app.Activity, name: String) {
        val root = activity.window.decorView
        val width = activity.resources.displayMetrics.widthPixels
        val height = activity.resources.displayMetrics.heightPixels
        forceAll(root)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        idle()
        val bitmap = android.graphics.Bitmap.createBitmap(
            width,
            height,
            android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        val dir = java.io.File("build/screenshots").apply { mkdirs() }
        val file = java.io.File(dir, name + ".png")
        java.io.FileOutputStream(file).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT " + name + " -> " + file.absolutePath)
    }

    @Test
    fun captureTheSeriesRow() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_series
        waitFor("the series home") {
            val adapter = activity.findViewById<RecyclerView>(R.id.contentRecycler).adapter
            (adapter?.itemCount ?: 0) > 0
        }
        // The show's own facts are read once from the panel; wait for them so the capture shows
        // the finished line rather than the first frame.
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end) {
            idle()
            val meta = activity.findViewById<TextView>(R.id.heroMeta).text.toString()
            if (meta.contains("episode")) break
            Thread.sleep(20)
        }
        capture(activity, "130-series-row-one-card")
    }

    @Test
    fun captureTheShowPage() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), SeriesDetailActivity::class.java)
            .putExtra("series_id", "7")
            .putExtra("series_name", "McMafia")
        val detail = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent).setup().get()
        waitFor("the episodes") {
            detail.findViewById<View>(R.id.resumeButton).visibility == View.VISIBLE
        }
        capture(detail, "131-series-where-he-got-to")
    }
}
