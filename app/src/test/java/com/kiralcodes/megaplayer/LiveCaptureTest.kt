package com.kiralcodes.megaplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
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
 * The Live screen as it is actually drawn, on the real activity against a panel, so the grid can be
 * looked at instead of trusted: even tiles, hearts on the artwork, names not clipped, and the
 * picker reading as part of the heading.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class LiveCaptureTest {

    private lateinit var server: MockWebServer
    private lateinit var accountId: String
    private lateinit var context: Context

    private fun json(action: String): String = when (action) {
        "get_live_categories" ->
            """[{"category_id":"1","category_name":"Lebanon"},{"category_id":"2","category_name":"Sports"},{"category_id":"3","category_name":"News"}]"""
        "get_live_streams" -> {
            val body = StringBuilder("[")
            for (i in 1..24) {
                if (i > 1) body.append(',')
                body.append(
                    """{"num":$i,"name":"Channel $i HD","stream_id":$i,"stream_icon":"","category_id":"${(i % 3) + 1}","added":"${1_700_000_000 + i * 1000}"}"""
                )
            }
            body.append(']').toString()
        }

        else -> "[]"
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                return MockResponse().setBody(json(action))
            }
        }
        server.start()
        context = ApplicationProvider.getApplicationContext()
        CatalogueStore(context).clear()
        val url = server.url("/").toString()
        accountId = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(
            Account(accountId, url, "kira", "secret", "kira", null, System.currentTimeMillis())
        )
        accounts.setActive(accountId)
        val user = UserDataStore(context, accountId)
        user.clear()
        user.touch(
            Recent(
                key = "live:2",
                type = "live",
                id = "2",
                title = "Channel 2 HD",
                subtitle = null,
                image = null,
                ext = "m3u8",
                positionMs = 0L,
                durationMs = 0L,
                updatedAt = System.currentTimeMillis()
            )
        )
        user.toggleFavourite("live:4")
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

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

    private fun items(activity: MainActivity): List<HomeItem> {
        val adapter = activity.findViewById<RecyclerView>(R.id.contentRecycler).adapter as HomeAdapter
        return (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
    }

    @Test
    fun theLiveScreenAsDrawn() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val root = activity.findViewById<View>(R.id.rootView)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        val end = System.currentTimeMillis() + 25_000
        while (System.currentTimeMillis() < end) {
            idle()
            if (items(activity).any { it is HomeItem.ChannelTile }) break
            Thread.sleep(20)
        }
        capture("live-grid", root)

        // A tall viewport, so the whole grid is seen at once: rows, hearts and names together.
        capture("live-grid-tall", root, 2600)
    }
}
