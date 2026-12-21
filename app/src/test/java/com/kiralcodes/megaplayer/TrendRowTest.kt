package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.TrendEntry
import com.kiralcodes.megaplayer.data.TrendSource
import com.kiralcodes.megaplayer.data.TrendStore
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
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
 * The trending row on the real browse screen, against a mock panel and a mock chart. The row is
 * meant to be there on Movies and on Series from the first catalogue load, whatever the feed does:
 * a chart that is slow, refused, empty or full of titles he does not have leaves a line on the
 * screen, never a hole where the row should be.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class TrendRowTest {

    private lateinit var server: MockWebServer

    /** What the chart answers: a body, or a code that makes the read fail. */
    @Volatile private var movieChart: String = ""
    @Volatile private var seriesChart: String = ""
    @Volatile private var movieCode: Int = 200
    @Volatile private var seriesCode: Int = 200
    @Volatile private var chartOffline: Boolean = false
    @Volatile private var chartRequests: Int = 0

    private val movieTitles = listOf("Dune", "Shelter", "The Rainmaker")
    private val seriesTitles = listOf("Severance", "The Bear")

    private fun chartJson(titles: List<String>, year: Int = 2021): String {
        val entries = titles.joinToString(",") { title ->
            """{"im:name":{"label":"$title"},"im:releaseDate":{"label":"$year-01-01T00:00:00-07:00"},"im:image":[{"label":"https://example.invalid/$title.jpg"}]}"""
        }
        return """{"feed":{"entry":[$entries]}}"""
    }

    private fun moviesJson(): String {
        val names = listOf("Dune (2021)", "Shelter (2021)", "The Rainmaker (2021)", "Elsewhere (2019)")
        return names.mapIndexed { index, name ->
            """{"num":${index + 1},"name":"$name","stream_type":"movie","stream_id":${index + 1},"stream_icon":"","rating":"7.1","rating_5based":3.5,"added":"1600000000","category_id":"1","container_extension":"mp4","year":"2021"}"""
        }.joinToString(",", "[", "]")
    }

    private fun seriesJson(): String {
        val names = listOf("Severance (2021)", "The Bear (2021)", "Elsewhere Series (2019)")
        return names.mapIndexed { index, name ->
            """{"num":${index + 1},"name":"$name","series_id":${index + 1},"cover":"","plot":"","cast":"","director":"","genre":"Drama","releaseDate":"2021-01-01","last_modified":"","rating":"8.1","rating_5based":4.0,"backdrop_path":[],"youtube_trailer":"","episode_run_time":"45","category_id":"1"}"""
        }.joinToString(",", "[", "]")
    }

    private fun categoriesJson(kind: String): String =
        """[{"category_id":"1","category_name":"$kind One","parent_id":0}]"""

    @Before
    fun setUp() {
        movieChart = chartJson(movieTitles)
        seriesChart = chartJson(seriesTitles)
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.contains("/rss/")) {
                    chartRequests++
                    if (chartOffline) {
                        return MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
                    }
                    return if (path.contains("toptvseasons")) {
                        MockResponse().setResponseCode(seriesCode).setBody(seriesChart)
                    } else {
                        MockResponse().setResponseCode(movieCode).setBody(movieChart)
                    }
                }
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val body = when (action) {
                    "get_live_categories" -> categoriesJson("Live")
                    "get_vod_categories" -> categoriesJson("Movie")
                    "get_series_categories" -> categoriesJson("Series")
                    "get_live_streams" -> "[]"
                    "get_vod_streams" -> moviesJson()
                    "get_series" -> seriesJson()
                    else -> "{}"
                }
                return MockResponse().setBody(body)
            }
        }
        server.start()
        TrendSource.host = server.url("/").toString()
        CatalogueStore(ApplicationProvider.getApplicationContext()).clear()
        val url = server.url("/").toString()
        val accounts = AccountStore(ApplicationProvider.getApplicationContext())
        val account = Account(
            id = AccountStore.idFor(url, "kira"),
            server = url,
            username = "kira",
            password = "secret",
            label = "kira",
            expiresAt = null,
            addedAt = System.currentTimeMillis()
        )
        accounts.save(account)
        accounts.setActive(account.id)
    }

    @After
    fun tearDown() {
        TrendSource.host = "https://itunes.apple.com"
        runCatching { server.shutdown() }
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitFor(what: String, timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle()
            if (condition()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for $what")
    }

    private fun items(recycler: RecyclerView): List<HomeItem> {
        val adapter = recycler.adapter as? HomeAdapter ?: return emptyList()
        return (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
    }

    private fun trendHeaderIndex(list: List<HomeItem>, title: String): Int =
        list.indexOfFirst { it is HomeItem.Header && it.title == title }

    private fun trendPosterRow(list: List<HomeItem>, headerAt: Int): HomeItem.PosterRow? =
        list.getOrNull(headerAt + 1) as? HomeItem.PosterRow

    private fun trendNote(list: List<HomeItem>, headerAt: Int): HomeItem.Note? =
        list.getOrNull(headerAt + 1) as? HomeItem.Note

    private fun open(activity: MainActivity): RecyclerView =
        activity.findViewById<RecyclerView>(R.id.contentRecycler)

    private fun goToMovies(activity: MainActivity) {
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        idle()
    }

    private fun goToSeries(activity: MainActivity) {
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_series
        idle()
    }

    @Test
    fun theRowIsThereOnMoviesWithoutEverOpeningSeries() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = open(activity)
        goToMovies(activity)
        val title = activity.getString(R.string.trend_now)
        waitFor("the trending row on Movies") { trendHeaderIndex(items(content), title) >= 0 }
        val list = items(content)
        val at = trendHeaderIndex(list, title)
        val row = trendPosterRow(list, at)
        assertTrue("the row carries posters", row != null && row.items.isNotEmpty())
        val names = row!!.items.map { it.title }
        assertEquals(listOf("Dune", "Shelter", "The Rainmaker"), names)
    }

    @Test
    fun aRefusedChartLeavesALineAndTheTapReadsAgain() {
        movieCode = 500
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = open(activity)
        goToMovies(activity)
        val title = activity.getString(R.string.trend_now)
        waitFor("the line under the trending row") {
            val list = items(content)
            trendNote(list, trendHeaderIndex(list, title))?.retryKey != null
        }
        val list = items(content)
        val at = trendHeaderIndex(list, title)
        assertTrue("the row is still there", at >= 0)
        val note = trendNote(list, at)!!
        assertTrue("the line says it could not read", note.text.contains("HTTP 500"))
        assertTrue("the line offers a tap", note.retryKey != null)

        // The feed comes back, and the tap reads it again.
        movieCode = 200
        val holder = content.findViewHolderForAdapterPosition(at + 1)
            ?: fail("no note on screen").let { return }
        holder.itemView.findViewById<TextView>(R.id.noteText).performClick()
        waitFor("the posters after the retry") {
            trendPosterRow(items(content), trendHeaderIndex(items(content), title))?.items?.isNotEmpty() == true
        }
        val after = items(content)
        val posters = trendPosterRow(after, trendHeaderIndex(after, title))!!
        assertEquals(listOf("Dune", "Shelter", "The Rainmaker"), posters.items.map { it.title })
    }

    @Test
    fun aChartWithNothingOfHisShowsTheLineAndPadsNothing() {
        movieChart = chartJson(listOf("A Film He Does Not Have", "Another One"))
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = open(activity)
        goToMovies(activity)
        val title = activity.getString(R.string.trend_now)
        waitFor("the line about no matches") {
            val list = items(content)
            val note = trendNote(list, trendHeaderIndex(list, title))
            note != null && note.retryKey == null && note.text != activity.getString(R.string.trend_reading)
        }
        val list = items(content)
        val at = trendHeaderIndex(list, title)
        assertEquals(activity.getString(R.string.trend_none_match), trendNote(list, at)!!.text)
        assertEquals(null, trendPosterRow(list, at))
    }

    @Test
    fun noConnectionStillLeavesTheRow() {
        chartOffline = true
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = open(activity)
        goToMovies(activity)
        val title = activity.getString(R.string.trend_now)
        waitFor("the line about the failed read", 60_000) {
            val list = items(content)
            trendNote(list, trendHeaderIndex(list, title))?.retryKey != null
        }
        val list = items(content)
        val note = trendNote(list, trendHeaderIndex(list, title))!!
        assertTrue(
            "the line names the connection, not: " + note.text,
            note.text.contains(activity.getString(R.string.reason_offline))
        )
    }

    @Test
    fun seriesReadsTheSeriesChart() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = open(activity)
        goToSeries(activity)
        val title = activity.getString(R.string.trend_now)
        waitFor("the trending row on Series") { trendHeaderIndex(items(content), title) >= 0 }
        waitFor("the series posters") {
            val list = items(content)
            trendPosterRow(list, trendHeaderIndex(list, title))?.items?.isNotEmpty() == true
        }
        val list = items(content)
        val row = trendPosterRow(list, trendHeaderIndex(list, title))!!
        assertEquals(listOf("Severance", "The Bear"), row.items.map { it.title })
    }

    @Test
    fun aSavedChartShowsBeforeTheNetworkAnswers() {
        val accounts = AccountStore(ApplicationProvider.getApplicationContext())
        val account = accounts.active()!!
        TrendStore(ApplicationProvider.getApplicationContext(), account.id).save(
            isSeries = false,
            entries = listOf(
                TrendEntry("Dune", 2021, null, isSeries = false),
                TrendEntry("Shelter", 2021, null, isSeries = false)
            )
        )
        chartOffline = true
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = open(activity)
        goToMovies(activity)
        val title = activity.getString(R.string.trend_now)
        waitFor("the saved chart on the row") {
            val list = items(content)
            trendPosterRow(list, trendHeaderIndex(list, title))?.items?.isNotEmpty() == true
        }
        val list = items(content)
        val row = trendPosterRow(list, trendHeaderIndex(list, title))!!
        assertEquals(listOf("Dune", "Shelter"), row.items.map { it.title })
    }
}
