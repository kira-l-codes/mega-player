package com.kiralcodes.megaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.RefreshSettings
import com.kiralcodes.megaplayer.data.TrendSource
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.MainActivity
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
import java.io.File
import java.io.FileOutputStream

/**
 * The refresh icon opens a menu: when the catalogue was last read, one primary action, and the
 * interval he picks. One setting for the app, hourly by default.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class RefreshMenuTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.contains("/rss/")) {
                    return MockResponse().setBody("""{"feed":{"entry":[]}}""")
                }
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val body = when (action) {
                    "get_live_categories" -> """[{"category_id":"1","category_name":"Lebanon","parent_id":0}]"""
                    "get_vod_categories" -> """[{"category_id":"1","category_name":"Box Office","parent_id":0}]"""
                    "get_series_categories" -> """[{"category_id":"1","category_name":"Drama","parent_id":0}]"""
                    "get_live_streams" -> """[{"num":1,"name":"LBC","stream_type":"live","stream_id":1,"stream_icon":"","epg_channel_id":"","category_id":"1"}]"""
                    "get_vod_streams" -> """[{"num":1,"name":"Dune (2021)","stream_type":"movie","stream_id":1,"stream_icon":"","rating":"7.1","rating_5based":3.5,"added":"1600000000","category_id":"1","container_extension":"mp4","year":"2021"},{"num":2,"name":"Shelter (2021)","stream_type":"movie","stream_id":2,"stream_icon":"","rating":"7.1","rating_5based":3.5,"added":"1600000000","category_id":"1","container_extension":"mp4","year":"2021"}]"""
                    "get_series" -> "[]"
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
        RefreshSettings(ApplicationProvider.getApplicationContext()).apply {
            interval = RefreshSettings.HOURLY
            lastRefreshAt = System.currentTimeMillis() - 5 * 60_000L
        }
    }

    @After
    fun tearDown() {
        TrendSource.host = "https://itunes.apple.com"
        runCatching { server.shutdown() }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitFor(what: String, timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle()
            if (condition()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for $what")
    }

    private fun open(activity: MainActivity) {
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("the movies home") {
            val adapter = activity.findViewById<RecyclerView>(R.id.contentRecycler).adapter
            (adapter?.itemCount ?: 0) > 0
        }
    }

    private fun openMenu(activity: MainActivity) {
        activity.findViewById<View>(R.id.refreshButton).performClick()
        idle()
    }

    @Test
    fun theMenuShowsTheTimeTheActionAndTheIntervals() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        open(activity)
        openMenu(activity)
        val host = activity.findViewById<View>(R.id.menuHost)
        assertEquals(View.VISIBLE, host.visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.menuScrim).visibility)
        // The app refreshes once at launch when nothing is saved, so the line says just now.
        val line = activity.findViewById<TextView>(R.id.lastUpdated).text.toString()
        assertTrue(
            "the line reads the last update, not: " + line,
            line.contains("5 min ago") || line.contains("just now")
        )
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.checkHourly).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.checkDaily).visibility)

        // the icon again closes it without changing anything
        openMenu(activity)
        assertEquals(View.GONE, host.visibility)
        assertEquals(RefreshSettings.HOURLY, RefreshSettings(activity).interval)
    }

    @Test
    fun pickingAnIntervalKeepsIt() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        open(activity)
        openMenu(activity)
        activity.findViewById<View>(R.id.intervalDaily).performClick()
        idle()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.menuHost).visibility)
        assertEquals(RefreshSettings.DAILY, RefreshSettings(activity).interval)
        assertEquals(RefreshSettings.DAY_MS, RefreshSettings(activity).intervalMs())
    }

    private fun forceAll(view: View) {
        view.forceLayout()
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) forceAll(view.getChildAt(i))
        }
    }

    private fun capture(activity: MainActivity, name: String) {
        val root = activity.window.decorView
        val width = activity.resources.displayMetrics.widthPixels
        val height = activity.resources.displayMetrics.heightPixels
        forceAll(root)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        idle()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        val dir = File("build/screenshots").apply { mkdirs() }
        val file = File(dir, name + ".png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SCREENSHOT " + name + " -> " + file.absolutePath)
    }

    @Test
    fun captureMenu() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        open(activity)
        openMenu(activity)
        capture(activity, "110-refresh-menu")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureMenuArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        open(activity)
        openMenu(activity)
        capture(activity, "111-refresh-menu-ar")
    }

    @Test
    fun captureMenuClosed() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        open(activity)
        capture(activity, "112-menu-closed")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureMenuClosedArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        open(activity)
        capture(activity, "113-menu-closed-ar")
    }
}
