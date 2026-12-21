package com.kiralcodes.megaplayer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.OmdbClient
import com.kiralcodes.megaplayer.data.OmdbInfo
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
 * The film and show details screens, drawn from the real activities against a mock panel, so the
 * pictures sent with a release show what the app renders: the panel's own words, and OMDb filling
 * only what the panel left empty.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1600dp-xhdpi")
class DetailScreensTest {

    private lateinit var server: MockWebServer
    private lateinit var accountId: String

    private val panelPlot =
        "Paul Atreides unites with Chani and the Fremen while on a warpath of revenge against " +
            "the conspirators who destroyed his family."

    private fun body(action: String): String = when (action) {
        "get_vod_info" -> """
            {"info":{"plot":"$panelPlot",
                     "cast":"Timothée Chalamet, Zendaya, Rebecca Ferguson, Javier Bardem, Josh Brolin",
                     "genre":"Sci-Fi, Adventure",
                     "duration":"2h 46m","releasedate":"2024-02-27","rating":"8.5","tmdb_id":"693134"},
             "movie_data":{"stream_id":1,"name":"Dune: Part Two","container_extension":"mp4"}}
        """.trimIndent()

        "get_series_info" -> """
            {"info":{"plot":"In Japan in the year 1600, Lord Yoshii Toranaga fights for his life as his enemies unite against him.",
                     "cover":"","genre":"Drama, History","releaseDate":"2024-02-27","rating":"8.7","tmdb_id":"126308"},
             "episodes":{"1":[
               {"id":"101","title":"Anjin","episode_num":1,"season":1,"container_extension":"mp4","info":{"duration":"1h 10m","releasedate":"2024-02-27","plot":"A ship washes ashore near a fishing village, and its lone survivor is taken prisoner by the local lord.","movie_image":"STILL"}},
               {"id":"102","title":"Servants of Two Masters","episode_num":2,"season":1,"container_extension":"mp4","info":{"duration":"1h 2m","releasedate":"2024-02-27","plot":"Toranaga weighs whether the Englishman can be trusted, while his rivals move against him."}},
               {"id":"103","title":"Tomorrow Is Tomorrow","episode_num":3,"season":1,"container_extension":"mp4","info":{"duration":"58m","releasedate":"2024-03-05"}},
               {"id":"104","title":"The Eightfold Fence","episode_num":4,"season":1,"container_extension":"mp4","info":{"duration":"1h 1m"}}
             ]}}
        """.trimIndent()

        // A film the panel knows only by name: no plot, no rating, no cast.
        "get_vod_info_empty" -> """
            {"info":{"plot":"","cast":"","genre":"","duration":"","releasedate":"","rating":""},
             "movie_data":{"stream_id":2,"name":"Interstellar","container_extension":"mp4"}}
        """.trimIndent()

        "get_vod_streams" -> {
            val names = listOf("Dune: Part Two", "Interstellar", "Heat", "Arrival", "Sicario")
            val out = StringBuilder("[")
            names.forEachIndexed { index, name ->
                if (index > 0) out.append(',')
                out.append(
                    """{"num":${index + 1},"name":"$name","stream_id":${index + 1},"stream_icon":"","rating":"8.0","added":"${1_700_000_000 + index * 10_000}","category_id":"10","container_extension":"mp4","year":"2021"}"""
                )
            }
            out.append(']').toString()
        }

        else -> "{}"
    }

    /** Two small pictures on disk, one for an episode still and one for the show's backdrop. */
    private fun artwork(name: String, color: Int): String {
        val context: Context = ApplicationProvider.getApplicationContext()
        val file = File(context.filesDir, "$name.png")
        val bitmap = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(color)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE; textSize = 36f }
        canvas.drawText(name, 20f, 100f, paint)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return "file://" + file.absolutePath
    }

    private var stillUrl: String = ""
    private var backdropUrl: String = ""

    @Before
    fun setUp() {
        stillUrl = artwork("still", 0xFF1F3B57.toInt())
        backdropUrl = artwork("backdrop", 0xFF4A2B12.toInt())
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val id = request.requestUrl?.queryParameter("vod_id").orEmpty()
                var answer = if (action == "get_vod_info" && id == "2") body("get_vod_info_empty")
                else body(action)
                answer = answer.replace("STILL", stillUrl).replace("BACKDROP", backdropUrl)
                return MockResponse().setBody(answer)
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
        accounts.setActive(accountId)
        UserDataStore(context, accountId).clear()

        // The row under the film comes from the catalogue already on the phone, so seed it.
        val catalogue = CatalogueStore(context)
        val key = catalogue.accountKey(url, "kira")
        catalogue.save(
            key,
            "movies",
            emptyList(),
            listOf(
                "Dune: Part Two", "Interstellar", "Arrival", "Sicario", "Heat", "Prisoners"
            ).mapIndexed { index, name ->
                CatalogueStore.Item(
                    id = "${index + 1}",
                    name = name,
                    image = null,
                    extra = null,
                    categoryId = "10",
                    container = "mp4",
                    rating = 8.0,
                    year = "2021"
                )
            }
        )
    }

    @After
    fun tearDown() {
        com.kiralcodes.megaplayer.data.OmdbKeyStore(
            ApplicationProvider.getApplicationContext()
        ).key = ""
        OmdbClient.testAnswer = null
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
        val file = File(dir, "$name.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val out = File("/downloads/mega-player/player014").apply { mkdirs() }
        FileOutputStream(File(out, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name -> ${file.absolutePath}")
    }

    private fun movieIntent(id: String, title: String, meta: String?): Intent =
        Intent(ApplicationProvider.getApplicationContext(), MovieDetailActivity::class.java)
            .putExtra("movie_id", id)
            .putExtra("movie_title", title)
            .putExtra("movie_image", "")
            .putExtra("movie_meta", meta)
            .putExtra("movie_category", "10")
            .putExtra("movie_ext", "mp4")

    private fun openMovie(id: String, title: String, meta: String?): MovieDetailActivity {
        val activity = Robolectric.buildActivity(
            MovieDetailActivity::class.java,
            movieIntent(id, title, meta)
        ).setup().get()
        waitFor { activity.findViewById<View>(R.id.progress).visibility == View.GONE }
        idle(10)
        return activity
    }

    @Test
    fun movieDetailsEnglish() {
        val activity = openMovie("1", "Dune: Part Two", "2024 · Sci-Fi · 8.5")
        val plot = activity.findViewById<TextView>(R.id.plotText)
        assertEquals(panelPlot, plot.text.toString())
        assertTrue(activity.findViewById<View>(R.id.trailerButton).visibility == View.VISIBLE)
        val more = activity.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.moreRecycler)
        assertTrue(more.visibility == View.VISIBLE && (more.adapter?.itemCount ?: 0) > 0)
        capture("140-movie-details-en", activity.findViewById(R.id.detailRoot))
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h1600dp-xhdpi")
    fun movieDetailsArabic() {
        val activity = openMovie("1", "Dune: Part Two", "2024 · خيال علمي · 8.5")
        val plot = activity.findViewById<TextView>(R.id.plotText)
        assertEquals(panelPlot, plot.text.toString())
        capture("141-movie-details-ar", activity.findViewById(R.id.detailRoot))
    }

    @Test
    fun seriesDetailsEnglish() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), SeriesDetailActivity::class.java)
            .putExtra("series_id", "1")
            .putExtra("series_name", "Shogun")
            .putExtra("series_cover", backdropUrl)
        val activity = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent)
            .setup().get()
        waitFor { activity.findViewById<View>(R.id.progress).visibility == View.GONE }
        idle(10)
        capture("142-series-details-en", activity.findViewById(R.id.detailRoot))
    }

    /** The Continue control still sits above the episode list with the details block in place. */
    @Test
    fun seriesDetailsWithResume() {
        val context: Context = ApplicationProvider.getApplicationContext()
        UserDataStore(context, accountId).touch(
            com.kiralcodes.megaplayer.data.Recent(
                "episode:102", "episode", "102", "Shogun", "S1 E2", null, "mp4",
                900_000L, 3_720_000L, System.currentTimeMillis()
            )
        )
        val intent = Intent(context, SeriesDetailActivity::class.java)
            .putExtra("series_id", "1")
            .putExtra("series_name", "Shogun")
            .putExtra("series_cover", backdropUrl)
        val activity = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent)
            .setup().get()
        waitFor { activity.findViewById<View>(R.id.progress).visibility == View.GONE }
        idle(10)
        assertTrue(activity.findViewById<View>(R.id.resumeButton).visibility == View.VISIBLE)
        capture("144-series-details-resume", activity.findViewById(R.id.detailRoot))
    }

    /** The panel knows the film by name only; OMDb fills the rest and never overwrites the panel. */
    @Test
    fun movieFilledFromOmdb() {
        // The owner pasted a key in Settings; the storage is what turns the fill on.
        com.kiralcodes.megaplayer.data.OmdbKeyStore(
            ApplicationProvider.getApplicationContext()
        ).key = "test-key"
        OmdbClient.testAnswer = { type, _, _ ->
            if (type == "movie") OmdbInfo(
                imdbId = "tt0816692",
                title = "Interstellar",
                plot = "A team of explorers travel through a wormhole in space in an attempt to " +
                    "ensure humanity's survival.",
                genres = listOf("Adventure", "Drama", "Sci-Fi"),
                year = "2014",
                released = "07 Nov 2014",
                runtime = "169 min",
                rating = 8.7,
                votes = "2,100,000",
                country = "United States, United Kingdom, Canada",
                director = "Christopher Nolan",
                writers = listOf("Jonathan Nolan", "Christopher Nolan"),
                actors = listOf("Matthew McConaughey", "Anne Hathaway", "Jessica Chastain", "Michael Caine"),
                poster = null,
                awards = "Won 1 Oscar."
            ) else null
        }
        val activity = openMovie("2", "Interstellar", null)
        val plot = activity.findViewById<TextView>(R.id.plotText)
        assertEquals(
            "A team of explorers travel through a wormhole in space in an attempt to ensure " +
                "humanity's survival.",
            plot.text.toString()
        )
        assertTrue(activity.findViewById<View>(R.id.castRecycler).visibility == View.VISIBLE)
        assertTrue(activity.findViewById<View>(R.id.factsBox).visibility == View.VISIBLE)
        capture("143-movie-filled-omdb", activity.findViewById(R.id.detailRoot))
    }
}
