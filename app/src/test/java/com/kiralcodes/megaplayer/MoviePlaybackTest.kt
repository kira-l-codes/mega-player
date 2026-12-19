package com.kiralcodes.megaplayer

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.media3.common.PlaybackException
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.VodInfo
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import com.kiralcodes.megaplayer.ui.MovieDetailActivity
import com.kiralcodes.megaplayer.ui.MovieSource
import com.kiralcodes.megaplayer.ui.PlaybackFailure
import com.kiralcodes.megaplayer.ui.PlaybackMedia
import com.kiralcodes.megaplayer.ui.SeriesDetailActivity
import com.kiralcodes.megaplayer.ui.classifyPlaybackError
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
 * Movies and episodes must play with the container the provider gives for that title: mkv stays
 * mkv, mp4 stays mp4, and a movie saved with the wrong extension corrects itself from the panel's
 * own VOD info instead of staying broken.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class MoviePlaybackTest {

    private lateinit var server: MockWebServer
    private lateinit var base: String

    private fun body(action: String): String = when (action) {
        "get_vod_categories" -> """[{"category_id":"10","category_name":"Cinema"}]"""
        "get_series_categories" -> """[{"category_id":"20","category_name":"Drama"}]"""
        "get_live_categories" -> """[{"category_id":"1","category_name":"Lebanon"}]"""
        "get_live_streams" -> "[]"
        "get_vod_streams" -> """[
            {"num":1,"name":"الجواهرجي","stream_id":101,"stream_icon":"","rating":"8.0","added":"1700000000","category_id":"10","container_extension":"mkv","year":"2024"},
            {"num":2,"name":"Dune: Part Two","stream_id":102,"stream_icon":"","rating":"9.0","added":"1700000001","category_id":"10","container_extension":"mp4","year":"2024"}
        ]"""
        "get_series" -> """[
            {"num":1,"name":"Shogun","series_id":201,"cover":"","genre":"Drama","releaseDate":"2024-01-01","rating":"9.0","last_modified":"1700000002","category_id":"20"}
        ]"""
        "get_series_info" -> """{
            "seasons":[],
            "info":{"name":"Shogun","cover":"","plot":"","genre":"Drama"},
            "episodes":{"1":[
                {"id":"9001","episode_num":1,"title":"Anjin","season":1,"container_extension":"mkv","info":{"plot":""}},
                {"id":"9002","episode_num":2,"title":"Servants of Two Masters","season":1,"container_extension":"mp4","info":{"plot":""}}
            ]}
        }"""
        "get_vod_info" -> """{
            "info":{"name":"الجواهرجي"},
            "movie_data":{"stream_id":101,"name":"الجواهرجي","container_extension":"mkv","direct_source":""}
        }"""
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
        base = server.url("/").toString().trimEnd('/')
        val context: Context = ApplicationProvider.getApplicationContext()
        CatalogueStore(context).clear()
        val id = AccountStore.idFor(base, "kira")
        val accounts = AccountStore(context)
        accounts.save(Account(id, base, "kira", "secret", "kira", null, System.currentTimeMillis()))
        accounts.setActive(id)
        UserDataStore(context, id).clear()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitFor(what: String, timeoutMs: Long = 25_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle()
            if (condition()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for $what")
    }

    private fun items(activity: MainActivity): List<HomeItem> {
        val recycler = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val adapter = recycler.adapter as? HomeAdapter ?: return emptyList()
        return (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
    }

    private fun openMovies(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val root = activity.findViewById<View>(R.id.rootView)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("movies") { items(activity).any { it is HomeItem.PosterCell } }
        return activity
    }

    private fun clickPoster(activity: MainActivity, title: String) {
        val recycler = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        recycler.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        recycler.layout(0, 0, 720, 1600)
        idle()
        val position = items(activity).indexOfFirst {
            it is HomeItem.PosterCell && it.poster.title == title
        }
        assertTrue("no poster for $title", position >= 0)
        val view = recycler.findViewHolderForAdapterPosition(position)?.itemView
        assertTrue("poster not laid out", view != null)
        view!!.performClick()
        idle()
    }

    @Test
    fun anMkvMovieIsOpenedAsMkv() {
        val activity = openMovies()
        clickPoster(activity, "الجواهرجي")
        // The poster now opens the movie's own screen, which keeps the panel's container
        // extension; Play there starts the stream with that extension.
        val detail = shadowOf(activity).nextStartedActivity
        assertEquals(MovieDetailActivity::class.java.name, detail?.component?.className)
        assertEquals("mkv", detail?.getStringExtra("movie_ext"))
        val screen = Robolectric.buildActivity(MovieDetailActivity::class.java, detail).setup().get()
        screen.findViewById<View>(R.id.playButton).performClick()
        val started = shadowOf(screen).nextStartedActivity
        assertEquals("mkv", started?.getStringExtra("ext"))
        assertEquals("$base/movie/kira/secret/101.mkv", started?.getStringExtra("url"))
    }

    @Test
    fun anMp4MovieStaysMp4() {
        val activity = openMovies()
        clickPoster(activity, "Dune: Part Two")
        val detail = shadowOf(activity).nextStartedActivity
        assertEquals(MovieDetailActivity::class.java.name, detail?.component?.className)
        val screen = Robolectric.buildActivity(MovieDetailActivity::class.java, detail).setup().get()
        screen.findViewById<View>(R.id.playButton).performClick()
        val started = shadowOf(screen).nextStartedActivity
        assertEquals("mp4", started?.getStringExtra("ext"))
        assertEquals("$base/movie/kira/secret/102.mp4", started?.getStringExtra("url"))
    }

    @Test
    fun aSeriesEpisodeUsesItsOwnExtension() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), SeriesDetailActivity::class.java)
            .putExtra("series_id", "201")
            .putExtra("series_name", "Shogun")
        val activity = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent).setup().get()
        val recycler = activity.findViewById<RecyclerView>(R.id.episodesRecycler)
        waitFor("episodes") { (recycler.adapter?.itemCount ?: 0) > 0 }
        recycler.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        recycler.layout(0, 0, 720, 1600)
        idle()
        recycler.findViewHolderForAdapterPosition(0)?.itemView?.performClick()
        idle()
        val started = shadowOf(activity).nextStartedActivity
        assertEquals("mkv", started?.getStringExtra("ext"))
        assertEquals("$base/series/kira/secret/9001.mkv", started?.getStringExtra("url"))
    }

    @Test
    fun aStaleExtensionCorrectsItselfFromThePanel() {
        val api = XtreamApi(base, "kira", "secret")
        val source = MovieSource(api) { id, ext -> api.movieUrl(id, ext) }
        val stale = PlaybackMedia(
            type = "movie",
            id = "101",
            ext = "mp4",
            title = "الجواهرجي",
            subtitle = null,
            image = null,
            url = "$base/movie/kira/secret/101.mp4"
        )
        val fixed = runBlocking { source.resolve(stale) }
        assertEquals("mkv", fixed?.ext)
        assertEquals("$base/movie/kira/secret/101.mkv", fixed?.url)

        val alreadyRight = stale.copy(ext = "mkv", url = "$base/movie/kira/secret/101.mkv")
        assertEquals(null, source.corrected(alreadyRight, VodInfo("mkv", null)))
    }

    @Test
    fun aDeadLinkIsReportedAsNoLinkNotAsAFormatProblem() {
        val dead = PlaybackException("404", null, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
        assertEquals(PlaybackFailure.NO_LINK, classifyPlaybackError(dead))
        val codec = PlaybackException("codec", null, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)
        assertEquals(PlaybackFailure.FORMAT, classifyPlaybackError(codec))
        val other = PlaybackException("other", null, PlaybackException.ERROR_CODE_UNSPECIFIED)
        assertEquals(PlaybackFailure.OTHER, classifyPlaybackError(other))
    }
}
