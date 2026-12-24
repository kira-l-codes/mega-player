package com.kiralcodes.megaplayer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
 * The three screens this round touches, as drawn with a real status bar height: the Downloads list
 * with a speed on the running row, a series where one episode is here and one is on its way, and a
 * film whose button already says it is downloaded.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DownloadVisualsTest {

    private lateinit var server: MockWebServer
    private lateinit var context: Context
    private lateinit var store: DownloadStore
    private lateinit var accountId: String

    private val seriesJson = """
        {"info":{"name":"Northern Lights","plot":"A show about ice.","cover":"","genre":"Drama",
          "releaseDate":"2020-02-02","rating":"7.9","cast":"A Actor, B Actor"},
         "episodes":{"1":[
           {"id":"501","episode_num":1,"title":"EP01","container_extension":"mp4",
            "info":{"duration":"00:42:00","plot":"First one.","releasedate":"2020-02-02"}},
           {"id":"502","episode_num":2,"title":"EP02","container_extension":"mp4",
            "info":{"duration":"00:44:00","plot":"Second one.","releasedate":"2020-02-09"}}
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

    private fun statusBar(view: View) {
        val density = context.resources.displayMetrics.density
        val bars = WindowInsetsCompat.Builder()
            .setInsets(
                WindowInsetsCompat.Type.systemBars(),
                Insets.of(0, (24 * density).toInt(), 0, (24 * density).toInt())
            )
            .build()
        ViewCompat.dispatchApplyWindowInsets(view, bars)
        idle()
    }

    private fun capture(name: String, root: View, height: Int = 1600) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, height)
        idle()
        val bitmap = Bitmap.createBitmap(720, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name -> ${File(dir, "$name.png").absolutePath}")
    }

    private fun download(
        key: String,
        kind: String,
        id: String,
        title: String,
        subtitle: String,
        state: DownloadState,
        bytes: Long = 0L,
        total: Long = -1L,
        speed: Long = 0L,
        error: String? = null
    ) = Download(
        key = key, kind = kind, id = id, title = title, subtitle = subtitle, image = null,
        url = server.url("/$kind/kira/secret/$id.mp4").toString(), ext = "mp4",
        bytes = bytes, total = total, speedBps = speed, state = state, error = error
    )

    @Test
    fun theDownloadsScreenWithAStatusBar() {
        store.save(
            download("movie:11", "movie", "11", "The Long Road", "2021 · Drama",
                DownloadState.DONE, bytes = 24_117_000L, total = 24_117_000L)
        )
        store.save(
            download("episode:31", "episode", "31", "Northern Lights", "S2 E4 · The Crossing",
                DownloadState.RUNNING, bytes = 830_000_000L, total = 1_000_000_000L,
                speed = 1_572_864L)
        )
        store.save(
            download("episode:32", "episode", "32", "Northern Lights", "S2 E5 · White Water",
                DownloadState.INTERRUPTED, error = "the app was closed")
        )
        store.file(store.find("movie:11")!!).parentFile?.mkdirs()
        store.file(store.find("movie:11")!!).writeBytes(ByteArray(1024))
        com.kiralcodes.megaplayer.ui.DownloadService.alive = true

        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val root = activity.findViewById<View>(R.id.downloadsRoot)
        statusBar(root)
        capture("downloads-inset", root)
        com.kiralcodes.megaplayer.ui.DownloadService.alive = false
    }

    @Test
    fun theSeriesPageWithMixedDownloadStates() {
        store.save(
            download("episode:501", "episode", "501", "Northern Lights", "S1 E1",
                DownloadState.DONE, bytes = 700_000_000L, total = 700_000_000L)
        )
        store.save(
            download("episode:502", "episode", "502", "Northern Lights", "S1 E2",
                DownloadState.RUNNING, bytes = 200_000_000L, total = 800_000_000L,
                speed = 1_048_576L)
        )
        val intent = Intent(context, SeriesDetailActivity::class.java)
            .putExtra("series_id", "77")
            .putExtra("series_name", "Northern Lights")
        val activity = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent).setup().get()
        idle()
        Thread.sleep(400)
        idle()
        val root = activity.findViewById<View>(R.id.detailScroll)
        capture("series-download-states", root, 1900)
    }

    @Test
    fun theFilmPageWithADownloadedFilm() {
        store.save(
            download("movie:7", "movie", "7", "Northern Lights: The Film", "2022 · Drama",
                DownloadState.DONE, bytes = 1_400_000_000L, total = 1_400_000_000L)
        )
        val intent = Intent(context, MovieDetailActivity::class.java)
            .putExtra("movie_id", "7")
            .putExtra("movie_title", "Northern Lights: The Film")
        val activity = Robolectric.buildActivity(MovieDetailActivity::class.java, intent).setup().get()
        idle()
        Thread.sleep(400)
        idle()
        capture("movie-downloaded", activity.findViewById<View>(R.id.detailScroll))
    }
}
