package com.kiralcodes.megaplayer

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.FanartClient
import com.kiralcodes.megaplayer.data.FanartKeyStore
import com.kiralcodes.megaplayer.data.OmdbClient
import com.kiralcodes.megaplayer.data.OmdbKeyStore
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.ui.DetailArt
import com.kiralcodes.megaplayer.ui.MovieDetailActivity
import com.kiralcodes.megaplayer.ui.SeriesDetailActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The picture at the top of a details page follows the same order as the home hero: the outside
 * source's wide picture, then the panel's own wide picture, then its poster. These check the order
 * itself, and that a real details screen ends up drawing the outside picture when one is offered.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1600dp-xhdpi")
class DetailArtTest {

    private lateinit var server: MockWebServer
    private lateinit var context: Context

    private val outside = "https://assets.fanart.tv/fanart/die-hard-519ca39683361.jpg"

    private fun body(action: String): String = when (action) {
        "get_vod_info" -> """
            {"info":{"plot":"x","cast":"Bruce Willis","genre":"Action","duration":"2h 12m",
                     "releasedate":"1988-07-15","rating":"8.2","backdrop_path":"panel-wide.jpg"},
             "movie_data":{"stream_id":1,"name":"Die Hard","container_extension":"mp4"}}
        """.trimIndent()

        "get_series_info" -> """
            {"info":{"name":"Breaking Bad","cover":"panel-poster.jpg","plot":"x",
                     "genre":"Crime","releaseDate":"2008-01-20","rating":"9.5",
                     "backdrop_path":["panel-wide-show.jpg"]},
             "episodes":{"1":[{"id":"101","title":"Breaking Bad S01E01","episode_num":1,"season":1,"container_extension":"mp4","info":{"duration":"58:00"}}]}}
        """.trimIndent()

        else -> "{}"
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                return MockResponse().setBody(body(action))
            }
        }
        server.start()
        CatalogueStore(context).clear()
        val url = server.url("/").toString()
        val id = AccountStore.idFor(url, "kira")
        AccountStore(context).save(
            Account(id, url, "kira", "secret", "kira", null, System.currentTimeMillis())
        )
        AccountStore(context).setActive(id)
        UserDataStore(context, id).clear()
    }

    @After
    fun tearDown() {
        FanartClient.testAnswer = null
        OmdbClient.testAnswer = null
        FanartKeyStore(context).key = ""
        OmdbKeyStore(context).key = ""
        server.shutdown()
    }

    @Test
    fun theOutsidePictureLeads() {
        assertEquals(outside, DetailArt.order(outside, "panel-wide", "poster"))
    }

    @Test
    fun thePanelsWidePictureIsTheFallback() {
        assertEquals("panel-wide", DetailArt.order(null, "panel-wide", "poster"))
    }

    @Test
    fun thePosterIsTheLastResort() {
        assertEquals("poster", DetailArt.order(null, null, "poster"))
    }

    @Test
    fun nothingAtAllStaysNothing() {
        assertNull(DetailArt.order(null, "", " "))
    }

    @Test
    fun theFilmDrawsTheOutsidePictureWhenItIsOffered() {
        FanartKeyStore(context).key = "fanart-key"
        OmdbKeyStore(context).key = "omdb-key"
        FanartClient.testAnswer = { _, _, _ -> outside }
        val intent = Intent(context, MovieDetailActivity::class.java)
            .putExtra("movie_id", "1")
            .putExtra("movie_title", "Die Hard")
            .putExtra("movie_meta", "1988 · Action")
        val activity = Robolectric.buildActivity(MovieDetailActivity::class.java, intent).setup().get()
        waitFor { activity.heroArt() == outside }
        assertEquals("the outside picture leads on the page", outside, activity.heroArt())
        activity.finish()
    }

    @Test
    fun withoutAnOutsideAnswerThePanelsPictureStays() {
        val intent = Intent(context, MovieDetailActivity::class.java)
            .putExtra("movie_id", "1")
            .putExtra("movie_title", "Die Hard")
            .putExtra("movie_meta", "1988 · Action")
        val activity = Robolectric.buildActivity(MovieDetailActivity::class.java, intent).setup().get()
        waitFor { activity.heroArt() == "panel-wide.jpg" }
        assertEquals("the panel's wide picture is still the one drawn", "panel-wide.jpg", activity.heroArt())
        activity.finish()
    }

    @Test
    fun theShowTakesItsOwnWidePictureFromThePanel() {
        val intent = Intent(context, SeriesDetailActivity::class.java)
            .putExtra("series_id", "7")
            .putExtra("series_name", "Breaking Bad")
        val activity = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent).setup().get()
        waitFor { activity.heroArt() == "panel-wide-show.jpg" }
        assertEquals("a list-shaped backdrop_path is read too", "panel-wide-show.jpg", activity.heroArt())
        activity.finish()
    }

    private fun waitFor(timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(20)
        }
    }
}
