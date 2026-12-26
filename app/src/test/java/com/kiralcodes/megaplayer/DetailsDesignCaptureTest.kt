package com.kiralcodes.megaplayer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.View
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.OmdbClient
import com.kiralcodes.megaplayer.data.OmdbInfo
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.ui.MovieDetailActivity
import com.kiralcodes.megaplayer.ui.SeriesDetailActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
 * The two details screens, drawn from the real activities with a real saved position: the film with
 * where he stopped, and the show with the episode he is inside. The pictures are the same ones the
 * app fetches, decoded into the view because this test machine cannot run the image loader.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2000dp-xhdpi")
class DetailsDesignCaptureTest {

    private lateinit var server: MockWebServer
    private lateinit var accountId: String
    private lateinit var context: Context

    private val filmPlot =
        "New York cop John McClane flies in for his wife's office party on Christmas Eve, and ends " +
            "up the only man inside a Los Angeles tower when a group of armed men seal it off. " +
            "Barefoot, outnumbered and cut off from the police outside, he works his way up floor " +
            "by floor, one group at a time, with nothing but a radio and his own nerve."

    private val showPlot =
        "A high school chemistry teacher in Albuquerque is diagnosed with terminal cancer and " +
            "turns to cooking methamphetamine to leave his family provided for. What starts as a " +
            "short-term plan pulls him further in than he meant to go."

    private fun body(action: String): String = when (action) {
        "get_vod_info" -> """
            {"info":{"plot":"$filmPlot",
                     "cast":"Bruce Willis, Alan Rickman, Bonnie Bedelia, Reginald VelJohnson, William Atherton",
                     "genre":"Action, Thriller","duration":"2h 12m","releasedate":"1988-07-15",
                     "rating":"8.2","director":"John McTiernan","youtube_trailer":"jaJuwKCmJbY"},
             "movie_data":{"stream_id":1,"name":"Die Hard","container_extension":"mp4"}}
        """.trimIndent()

        "get_series_info" -> """
            {"info":{"name":"Breaking Bad","cover":"","plot":"$showPlot",
                     "cast":"Bryan Cranston, Aaron Paul, Anna Gunn, Dean Norris, Betsy Brandt",
                     "director":"Vince Gilligan","genre":"Crime, Drama","releaseDate":"2008-01-20",
                     "rating":"9.5","youtube_trailer":"HhesaQXLuRY","episode_run_time":"47"},
             "episodes":{
               "1":[
                 {"id":"101","title":"Breaking Bad S01E01","episode_num":1,"season":1,"container_extension":"mp4","info":{"duration":"58:00"}},
                 {"id":"102","title":"Breaking Bad S01E02","episode_num":2,"season":1,"container_extension":"mp4","info":{"duration":"48:00"}}
               ],
               "2":[
                 {"id":"201","title":"Breaking Bad S02E01","episode_num":1,"season":2,"container_extension":"mp4","info":{"duration":"47:00"}},
                 {"id":"202","title":"Breaking Bad S02E02","episode_num":2,"season":2,"container_extension":"mp4","info":{"duration":"48:00"}},
                 {"id":"203","title":"Breaking Bad S02E03","episode_num":3,"season":2,"container_extension":"mp4","info":{"duration":"47:00"}},
                 {"id":"204","title":"Breaking Bad S02E04","episode_num":4,"season":2,"container_extension":"mp4","info":{"duration":"47:00"}},
                 {"id":"205","title":"Breaking Bad S02E05","episode_num":5,"season":2,"container_extension":"mp4","info":{"duration":"48:00"}}
               ]}}
        """.trimIndent()

        "get_vod_streams" -> {
            val names = listOf("Die Hard", "Die Hard 2", "Heat", "Sicario", "Prisoners")
            val out = StringBuilder("[")
            names.forEachIndexed { index, name ->
                if (index > 0) out.append(',')
                out.append(
                    """{"num":${index + 1},"name":"$name","stream_id":${index + 1},"stream_icon":"","rating":"8.0","added":"1700000000","category_id":"10","container_extension":"mp4","year":"1988"}"""
                )
            }
            out.append(']').toString()
        }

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
        accountId = AccountStore.idFor(url, "kira")
        AccountStore(context).save(
            Account(accountId, url, "kira", "secret", "kira", null, System.currentTimeMillis())
        )
        AccountStore(context).setActive(accountId)
        val data = UserDataStore(context, accountId)
        data.clear()
        // The film, forty-seven minutes in.
        data.touch(
            Recent(
                key = "movie:1", type = "movie", id = "1", title = "Die Hard", subtitle = "1988",
                image = null, ext = "mp4",
                positionMs = 47L * 60_000L, durationMs = 132L * 60_000L,
                updatedAt = System.currentTimeMillis()
            )
        )
        // The show: three episodes finished, the fourth half watched.
        listOf("201", "202", "203").forEachIndexed { index, id ->
            data.touch(
                Recent(
                    key = "episode:$id", type = "episode", id = id, title = "Breaking Bad S02E0${index + 1}",
                    subtitle = null, image = null, ext = "mp4",
                    positionMs = 47L * 60_000L, durationMs = 47L * 60_000L,
                    updatedAt = System.currentTimeMillis() - (10 - index) * 60_000L,
                    seriesId = "7"
                )
            )
        }
        data.touch(
            Recent(
                key = "episode:204", type = "episode", id = "204", title = "Breaking Bad S02E04",
                subtitle = null, image = null, ext = "mp4",
                positionMs = 29L * 60_000L, durationMs = 47L * 60_000L,
                updatedAt = System.currentTimeMillis(), seriesId = "7"
            )
        )
        val catalogue = CatalogueStore(context)
        catalogue.save(
            catalogue.accountKey(url, "kira"), "movies", emptyList(),
            listOf("Die Hard", "Die Hard 2", "Heat", "Sicario", "Prisoners").mapIndexed { i, name ->
                CatalogueStore.Item(
                    id = "${i + 1}", name = name, image = null, extra = null, categoryId = "10",
                    container = "mp4", rating = 8.0, year = "1988"
                )
            }
        )
    }

    @After
    fun tearDown() {
        OmdbClient.testAnswer = null
        OmdbClient.testEpisodeAnswer = null
        server.shutdown()
    }

    private fun idle(times: Int = 30) {
        repeat(times) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun waitFor(timeoutMs: Long = 20_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle(2)
            if (condition()) return
            Thread.sleep(20)
        }
    }

    /** The real picture, decoded here because this machine cannot run the app's image loader. */
    private fun picture(name: String): Bitmap? = runCatching {
        BitmapFactory.decodeFile(File("src/test/resources/$name").absolutePath)
    }.getOrNull()

    private fun capture(name: String, root: View) {
        val metrics = root.context.resources.displayMetrics
        val density = metrics.density
        val width = metrics.widthPixels
        val tallest = metrics.heightPixels
        // The page is as tall as its content, so the picture shows the whole page and no empty floor.
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(tallest, View.MeasureSpec.AT_MOST)
        )
        val contentHeight = root.measuredHeight.coerceAtMost(tallest)
        val height = contentHeight + (24 * density).toInt()
        root.layout(0, 0, width, contentHeight)
        idle(8)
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
        val navPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = 90 }
        val barTop = height - (10 * density)
        canvas.drawRoundRect(
            width / 2f - 50 * density, barTop, width / 2f + 50 * density, barTop + 3 * density,
            2 * density, 2 * density, navPaint
        )

        val out = File("/downloads/mega-player/player014").apply { mkdirs() }
        FileOutputStream(File(out, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name -> " + File(out, "$name.png").absolutePath)
    }

    @Test
    fun filmDetailsWithResume() {
        val intent = Intent(context, MovieDetailActivity::class.java)
            .putExtra("movie_id", "1")
            .putExtra("movie_title", "Die Hard")
            .putExtra("movie_image", "")
            .putExtra("movie_meta", "1988 · Action · Thriller")
            .putExtra("movie_category", "10")
            .putExtra("movie_ext", "mp4")
        val activity = Robolectric.buildActivity(MovieDetailActivity::class.java, intent).setup().get()
        waitFor { activity.findViewById<View>(R.id.progress).visibility == View.GONE }
        idle(10)
        assertEquals(
            "the film says where he stopped",
            View.VISIBLE,
            activity.findViewById<View>(R.id.resumeCard).visibility
        )
        picture("fanart_real.jpg")?.let {
            activity.findViewById<ImageView>(R.id.hero).setImageBitmap(it)
        }
        capture("150-details-film", activity.findViewById(R.id.detailRoot))
    }

    private fun stubOmdb() {
        com.kiralcodes.megaplayer.data.OmdbKeyStore(context).key = "test-key"
        OmdbClient.testAnswer = { type, title, _ ->
            if (type == "series" && title.orEmpty().contains("Breaking Bad", true)) OmdbInfo(
                imdbId = "tt0903747", title = "Breaking Bad", plot = null,
                genres = listOf("Crime", "Drama"), year = "2008", released = null,
                runtime = null, rating = 9.5, votes = null, country = "United States",
                director = "Vince Gilligan", writers = emptyList(), actors = emptyList(),
                poster = null, awards = null
            ) else null
        }
        OmdbClient.testEpisodeAnswer = { id, season, number ->
            if (id == "tt0903747" && season == 2) when (number) {
                1 -> com.kiralcodes.megaplayer.data.OmdbEpisode("Seven Thirty-Seven", "08 Mar 2009", null, 8.6)
                2 -> com.kiralcodes.megaplayer.data.OmdbEpisode("Grilled", "15 Mar 2009", null, 8.9)
                3 -> com.kiralcodes.megaplayer.data.OmdbEpisode("Bit by a Dead Bee", "22 Mar 2009", null, 8.4)
                4 -> com.kiralcodes.megaplayer.data.OmdbEpisode("Down", "29 Mar 2009", null, 8.8)
                5 -> com.kiralcodes.megaplayer.data.OmdbEpisode("Breakage", "05 Apr 2009", null, 8.3)
                else -> null
            } else null
        }
    }

    @Test
    fun seriesDetailsWithProgress() {
        stubOmdb()
        val intent = Intent(context, SeriesDetailActivity::class.java)
            .putExtra("series_id", "7")
            .putExtra("series_name", "Breaking Bad")
            .putExtra("series_cover", "")
        val activity = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent).setup().get()
        waitFor { activity.findViewById<View>(R.id.progress).visibility == View.GONE }
        idle(10)
        assertTrue(
            "the show says where he is",
            activity.findViewById<View>(R.id.resumeCard).visibility == View.VISIBLE
        )
        picture("backdrop_real.jpg")?.let {
            activity.findViewById<ImageView>(R.id.cover).setImageBitmap(it)
        }
        capture("151-details-series", activity.findViewById(R.id.detailContent))
    }
}
