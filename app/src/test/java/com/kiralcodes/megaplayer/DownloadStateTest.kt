package com.kiralcodes.megaplayer

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.ui.DownloadsActivity
import com.kiralcodes.megaplayer.ui.MovieDetailActivity
import com.kiralcodes.megaplayer.ui.SeriesDetailActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Download state where he is looking: the film's own page and each episode row say whether the
 * file is here, on its way, or not downloaded, and a running download shows its speed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DownloadStateTest {

    private lateinit var server: MockWebServer
    private lateinit var context: Context
    private lateinit var accountId: String
    private lateinit var store: DownloadStore

    private val seriesJson = """
        {"info":{"name":"Northern Lights","plot":"Ice.","cover":"","genre":"Drama",
          "releaseDate":"2020-02-02","rating":"7.9"},
         "episodes":{"1":[
           {"id":"501","episode_num":1,"title":"EP01","container_extension":"mp4"},
           {"id":"502","episode_num":2,"title":"EP02","container_extension":"mp4"}
         ]}}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                if (action == "get_series_info") return MockResponse().setBody(seriesJson)
                return MockResponse().setBody("[]")
            }
        }
        server.start()
        context = ApplicationProvider.getApplicationContext()
        val url = server.url("/").toString()
        accountId = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(Account(accountId, url, "kira", "secret", "kira", null, System.currentTimeMillis()))
        accounts.setActive(accountId)
        store = DownloadStore(context, accountId)
        store.all().forEach { store.remove(it.key) }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun episode(id: String, state: DownloadState, speed: Long = 0L) = Download(
        key = "episode:$id",
        kind = "episode",
        id = id,
        title = "Northern Lights",
        subtitle = "S1 E$id",
        image = null,
        url = server.url("/series/kira/secret/$id.mp4").toString(),
        ext = "mp4",
        bytes = 400_000L,
        total = 1_000_000L,
        speedBps = speed,
        state = state
    )

    @Test
    fun theDownloadsRowShowsItsSpeedOnlyWhileItRuns() {
        store.save(episode("502", DownloadState.RUNNING, speed = 1_572_864L))
        store.save(episode("501", DownloadState.DONE))
        com.kiralcodes.megaplayer.ui.DownloadService.alive = true

        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val list = activity.findViewById<RecyclerView>(R.id.downloadRecycler)
        list.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 720, 1600)
        idle()

        // Rows are ordered by when they last changed, so find each by its own subtitle.
        var running = ""
        var done = ""
        for (i in 0 until list.childCount) {
            val child = list.getChildAt(i)
            val subtitle = child.findViewById<TextView>(R.id.subtitle)?.text?.toString().orEmpty()
            val state = child.findViewById<TextView>(R.id.state)?.text?.toString().orEmpty()
            if (subtitle.endsWith("502")) running = state
            if (subtitle.endsWith("501")) done = state
        }
        assertTrue("the running row shows a speed: $running", running.contains("MB/s"))
        assertTrue("and its percentage: $running", running.contains("40%"))
        assertFalse("a finished row keeps no speed: $done", done.contains("/s"))
        assertTrue("it says it is downloaded: $done", done.contains("Downloaded"))
        com.kiralcodes.megaplayer.ui.DownloadService.alive = false
    }

    @Test
    fun theFilmPageSaysWhetherTheFilmIsHere() {
        store.save(
            Download(
                key = "movie:7", kind = "movie", id = "7", title = "A Film",
                subtitle = null, image = null,
                url = server.url("/movie/kira/secret/7.mp4").toString(), ext = "mp4",
                state = DownloadState.DONE, bytes = 1000L, total = 1000L
            )
        )
        val intent = Intent(context, MovieDetailActivity::class.java)
            .putExtra("movie_id", "7")
            .putExtra("movie_title", "A Film")
        val activity = Robolectric.buildActivity(MovieDetailActivity::class.java, intent).setup().get()
        idle()
        val button = activity.findViewById<View>(R.id.downloadButton)
        assertEquals(
            "the film page says it is downloaded",
            "Downloaded",
            button.contentDescription.toString()
        )
    }

    @Test
    fun eachEpisodeRowSaysWhereItsOwnDownloadStands() {
        store.save(episode("501", DownloadState.DONE))
        store.save(episode("502", DownloadState.RUNNING))

        val intent = Intent(context, SeriesDetailActivity::class.java)
            .putExtra("series_id", "77")
            .putExtra("series_name", "Northern Lights")
        val activity = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent).setup().get()
        idle()
        val list = activity.findViewById<RecyclerView>(R.id.episodesRecycler)
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end && (list.adapter?.itemCount ?: 0) < 3) {
            idle()
            Thread.sleep(20)
        }
        list.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 720, 1600)
        idle()

        val byNumber = HashMap<String, String>()
        for (i in 0 until list.childCount) {
            val child = list.getChildAt(i)
            val number = child.findViewById<TextView>(R.id.number) ?: continue
            val control = child.findViewById<View>(R.id.download) ?: continue
            byNumber[number.text.toString()] = control.contentDescription.toString()
        }
        assertEquals("the first episode is here", "Downloaded", byNumber["1"])
        assertEquals("the second is on its way", "Downloading", byNumber["2"])
    }
}
