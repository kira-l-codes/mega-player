package com.kiralcodes.megaplayer

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.ui.DownloadService
import com.kiralcodes.megaplayer.ui.DownloadsActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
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
 * Downloads: a film comes down whole, a killed one is reported as stopped instead of looking
 * finished, deleting frees the file, the screen still knows the list after a restart, and a
 * downloaded film opens from this phone rather than from the panel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DownloadsTest {

    private lateinit var server: MockWebServer
    private lateinit var context: Context
    private lateinit var accountId: String
    private lateinit var store: DownloadStore
    private val body = ByteArray(180_000) { (it % 251).toByte() }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.endsWith(".mp4") == true) {
                    return MockResponse().setBody(Buffer().write(body))
                }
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

    private fun film(): Download = Download(
        key = "movie:7",
        kind = "movie",
        id = "7",
        title = "A Film",
        subtitle = "2021",
        image = null,
        url = server.url("/movie/kira/secret/7.mp4").toString(),
        ext = "mp4"
    )

    private fun waitFor(what: String, timeoutMs: Long = 20_000, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle()
            if (condition()) return true
            Thread.sleep(20)
        }
        return false
    }

    @Test
    fun aFilmDownloadsToCompletion() {
        val d = film()
        store.save(d)
        val controller = Robolectric.buildService(
            DownloadService::class.java,
            Intent(context, DownloadService::class.java)
                .setAction(DownloadService.ACTION_START)
                .putExtra(DownloadService.EXTRA_KEY, d.key)
        )
        controller.create().startCommand(0, 0)
        assertTrue(
            "the download finished",
            waitFor("done") { store.find(d.key)?.state == DownloadState.DONE }
        )
        val file = store.file(store.find(d.key)!!)
        assertTrue("the file is on the phone", file.exists())
        assertEquals("and it is whole", body.size.toLong(), file.length())
        assertFalse("nothing is left half-written", store.partFile(store.find(d.key)!!).exists())
        controller.destroy()
    }

    @Test
    fun aKilledDownloadIsReportedAsStopped() {
        val d = film()
        store.save(d.copy(state = DownloadState.RUNNING, bytes = 40_000L, total = body.size.toLong()))
        store.partFile(d).parentFile?.mkdirs()
        store.partFile(d).writeBytes(body.copyOf(40_000))

        val after = store.reconcile(serviceAlive = false)
        val item = after.first { it.key == d.key }
        assertEquals("a killed download says it stopped", DownloadState.INTERRUPTED, item.state)
        assertFalse("and the half file is not offered as a film", store.file(item).exists())
    }

    @Test
    fun deletingADownloadFreesTheFile() {
        val d = film()
        store.save(d.copy(state = DownloadState.DONE, bytes = body.size.toLong()))
        store.file(d).parentFile?.mkdirs()
        store.file(d).writeBytes(body)
        assertTrue(store.file(d).exists())

        store.remove(d.key)
        assertFalse("the file is gone", store.file(d).exists())
        assertTrue("and so is the row", store.all().none { it.key == d.key })
    }

    @Test
    fun theScreenStillKnowsTheListAfterARestart() {
        val done = film()
        store.save(done.copy(state = DownloadState.DONE, bytes = body.size.toLong(), total = body.size.toLong()))
        store.file(done).parentFile?.mkdirs()
        store.file(done).writeBytes(body)
        val stopped = Download(
            key = "episode:9",
            kind = "episode",
            id = "9",
            title = "A Show",
            subtitle = "S1 E2",
            image = null,
            url = server.url("/series/kira/secret/9.mp4").toString(),
            ext = "mp4",
            state = DownloadState.INTERRUPTED,
            error = "the app was closed"
        )
        store.save(stopped)

        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val recycler = activity.findViewById<RecyclerView>(R.id.downloadRecycler)
        recycler.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1600, android.view.View.MeasureSpec.EXACTLY)
        )
        recycler.layout(0, 0, 720, 1600)
        idle()
        // Sections now head the list, so the rows are found by what they say, not by index.
        val titles = ArrayList<String>()
        for (i in 0 until recycler.childCount) {
            recycler.getChildAt(i).findViewById<android.widget.TextView>(R.id.title)
                ?.text?.toString()?.let { titles.add(it) }
        }
        assertTrue("both rows are there after a restart: $titles", titles.contains("A Film"))
        assertTrue("the show is there too: $titles", titles.contains("A Show"))
        assertTrue(
            "the stopped one says why",
            store.find(stopped.key)?.state == DownloadState.INTERRUPTED
        )
    }

    @Test
    fun aDownloadedFilmOpensFromThisPhone() {
        val d = film()
        store.save(d.copy(state = DownloadState.DONE, bytes = body.size.toLong(), total = body.size.toLong()))
        store.file(d).parentFile?.mkdirs()
        store.file(d).writeBytes(body)

        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val recycler = activity.findViewById<RecyclerView>(R.id.downloadRecycler)
        recycler.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1600, android.view.View.MeasureSpec.EXACTLY)
        )
        recycler.layout(0, 0, 720, 1600)
        idle()
        // The play control belongs to the finished row, whichever position the sections put it in.
        var play: android.view.View? = null
        for (i in 0 until recycler.childCount) {
            val candidate = recycler.getChildAt(i).findViewById<android.view.View>(R.id.play)
            if (candidate != null && candidate.visibility == android.view.View.VISIBLE) {
                play = candidate
                break
            }
        }
        assertTrue("a finished row with a play control is drawn", play != null)
        play!!.performClick()
        idle()

        val next = shadowOf(activity).nextStartedActivity
        assertEquals(
            "com.kiralcodes.megaplayer.ui.PlayerActivity",
            next?.component?.className
        )
        val url = next?.getStringExtra("url").orEmpty()
        assertTrue("it plays the file on the phone, not the panel", url.startsWith("file://"))
        assertTrue(url.contains(store.folder().absolutePath))
    }
}
