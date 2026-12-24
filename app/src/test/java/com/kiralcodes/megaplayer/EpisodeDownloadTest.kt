package com.kiralcodes.megaplayer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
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
import com.kiralcodes.megaplayer.ui.DownloadService
import com.kiralcodes.megaplayer.ui.DownloadsActivity
import com.kiralcodes.megaplayer.ui.SeriesDetailActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 * The episode row's own download control: tapping the second episode queues the second episode,
 * the Downloads screen shows it while it runs, and the finished row plays the file on the phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class EpisodeDownloadTest {

    private lateinit var server: MockWebServer
    private lateinit var context: Context
    private lateinit var accountId: String
    private lateinit var store: DownloadStore
    private val body = ByteArray(150_000) { (it % 241).toByte() }

    private val seriesJson = """
        {"info":{"name":"Northern Lights","plot":"A show about ice.","cover":"",
          "genre":"Drama","releaseDate":"2020-02-02","rating":"7.9","cast":"A Actor, B Actor"},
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
                if (request.path?.endsWith(".mp4") == true) {
                    // Slow enough that the row is seen mid-transfer, the way a real film is.
                    return MockResponse().setBody(Buffer().write(body)).throttleBody(40_000, 1, java.util.concurrent.TimeUnit.SECONDS)
                }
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
        store.folder().deleteRecursively()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitFor(timeoutMs: Long = 25_000, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle()
            if (condition()) return true
            Thread.sleep(20)
        }
        return false
    }

    private fun series(): SeriesDetailActivity {
        val intent = Intent(context, SeriesDetailActivity::class.java)
            .putExtra("series_id", "77")
            .putExtra("series_name", "Northern Lights")
        val activity = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent).setup().get()
        idle()
        val recycler = activity.findViewById<RecyclerView>(R.id.episodesRecycler)
        assertTrue("the episodes never arrived", waitFor { (recycler.adapter?.itemCount ?: 0) >= 3 })
        recycler.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        recycler.layout(0, 0, 720, 1600)
        idle()
        return activity
    }

    /** The row whose number badge reads 2, so the test taps the episode he would tap. */
    private fun secondEpisodeRow(activity: SeriesDetailActivity): View? {
        val recycler = activity.findViewById<RecyclerView>(R.id.episodesRecycler)
        for (i in 0 until recycler.childCount) {
            val child = recycler.getChildAt(i)
            val number = child.findViewById<TextView>(R.id.number) ?: continue
            if (number.text.toString() == "2") return child
        }
        return null
    }

    @Test
    fun theSecondEpisodeRowDownloadsTheSecondEpisode() {
        val activity = series()
        val row = secondEpisodeRow(activity)
        assertNotNull("no second episode row on the page", row)
        val control = row!!.findViewById<View>(R.id.download)
        assertNotNull("the episode row has no download control", control)
        control.performClick()
        idle()

        val queued = store.all()
        assertEquals("exactly one download was queued", 1, queued.size)
        val item = queued.first()
        assertEquals("it is the second episode", "episode:502", item.key)
        assertTrue("with its own season and episode", item.subtitle.orEmpty().contains("E2"))
        assertFalse(
            "and not the first row's episode",
            store.find("episode:501") != null
        )
        assertTrue(
            "it points at the second episode's own stream",
            item.url.endsWith("/series/kira/secret/502.mp4")
        )

        // The screen asked for the service; run it here the way the system would.
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val started = shadowOf(app).nextStartedService
        assertNotNull("the screen never asked the service to start", started)
        val controller = Robolectric.buildService(DownloadService::class.java, started)
        controller.create().startCommand(0, 0)

        // While it runs the Downloads screen says so with a percentage, not a stalled bar.
        DownloadService.alive = true
        val downloads = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val running = waitFor { store.find(item.key)?.state == DownloadState.RUNNING }
        assertTrue("the transfer started", running)
        val list = downloads.findViewById<RecyclerView>(R.id.downloadRecycler)
        list.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 720, 1600)
        idle()
        val state = list.getChildAt(0)?.findViewById<TextView>(R.id.state)?.text?.toString().orEmpty()
        assertTrue("the row shows its progress, not a stuck bar: $state", state.contains("%"))

        // And when it is whole, the row plays the file from this phone.
        assertTrue(
            "the download finished",
            waitFor(40_000) { store.find(item.key)?.state == DownloadState.DONE }
        )
        val done = store.find(item.key)!!
        assertEquals("the file is whole", body.size.toLong(), store.file(done).length())
        val doneScreen = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val doneList = doneScreen.findViewById<RecyclerView>(R.id.downloadRecycler)
        doneList.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        doneList.layout(0, 0, 720, 1600)
        idle()
        doneList.getChildAt(0).findViewById<View>(R.id.play).performClick()
        idle()
        val next = shadowOf(doneScreen).nextStartedActivity
        assertEquals(
            "com.kiralcodes.megaplayer.ui.PlayerActivity",
            next?.component?.className
        )
        val url = next?.getStringExtra("url").orEmpty()
        assertTrue("it plays the file on the phone", url.startsWith("file://"))
        assertTrue("the second episode's file", url.contains("episode-502"))
        DownloadService.alive = false
        controller.destroy()
    }

    @Test
    fun theEpisodePageAsDrawn() {
        val activity = series()
        val root = activity.findViewById<View>(R.id.detailScroll)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        val bitmap = Bitmap.createBitmap(720, 1600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "series-episodes.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT series-episodes -> ${File(dir, "series-episodes.png").absolutePath}")
    }
}
