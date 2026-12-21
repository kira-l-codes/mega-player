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
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.TrendSource
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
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
 * The drawer's own four rows on the real browse screen: Favorites List, Trend Now, Recently Added
 * and Recently Watched, each with its own count, each opening its own list. They sit above All and
 * the panel's categories, and they belong to the account on the phone, not to the panel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DrawerPinnedTest {

    private lateinit var server: MockWebServer

    private fun moviesJson(): String {
        val names = listOf("Dune (2021)", "Shelter (2021)", "The Rainmaker (2021)")
        return names.mapIndexed { index, name ->
            """{"num":${index + 1},"name":"$name","stream_type":"movie","stream_id":${index + 1},"stream_icon":"","rating":"7.1","rating_5based":3.5,"added":"1600000000","category_id":"1","container_extension":"mp4","year":"2021"}"""
        }.joinToString(",", "[", "]")
    }

    private fun seriesJson(): String =
        """[{"num":1,"name":"Severance (2021)","series_id":9,"cover":"","plot":"","cast":"","director":"","genre":"Drama","releaseDate":"2021-01-01","last_modified":"","rating":"8.1","rating_5based":4.0,"backdrop_path":[],"youtube_trailer":"","episode_run_time":"45","category_id":"1"}]"""

    private fun chartJson(titles: List<String>): String {
        val entries = titles.joinToString(",") { title ->
            """{"im:name":{"label":"$title"},"im:releaseDate":{"label":"2021-01-01T00:00:00-07:00"},"im:image":[{"label":"https://example.invalid/$title.jpg"}]}"""
        }
        return """{"feed":{"entry":[$entries]}}"""
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.contains("/rss/")) {
                    return MockResponse().setBody(
                        if (path.contains("toptvseasons")) {
                            chartJson(listOf("Severance"))
                        } else {
                            chartJson(listOf("Dune", "Shelter"))
                        }
                    )
                }
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val body = when (action) {
                    "get_live_categories" -> """[{"category_id":"1","category_name":"Lebanon","parent_id":0}]"""
                    "get_vod_categories" -> """[{"category_id":"1","category_name":"Box Office","parent_id":0}]"""
                    "get_series_categories" -> """[{"category_id":"1","category_name":"Drama","parent_id":0}]"""
                    "get_live_streams" -> "[]"
                    "get_vod_streams" -> moviesJson()
                    "get_series" -> seriesJson()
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
    }

    @After
    fun tearDown() {
        TrendSource.host = "https://itunes.apple.com"
        runCatching { server.shutdown() }
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitFor(what: String, timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle()
            if (condition()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for $what")
    }

    private fun layout(view: View, width: Int = 620, height: Int = 1400) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        idle()
    }

    private fun items(recycler: RecyclerView): List<HomeItem> {
        val adapter = recycler.adapter as? HomeAdapter ?: return emptyList()
        return (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
    }

    private fun openDrawer(activity: MainActivity): RecyclerView {
        activity.findViewById<View>(R.id.menuButton).performClick()
        idle()
        val drawer = activity.findViewById<RecyclerView>(R.id.drawerRecycler)
        layout(drawer)
        return drawer
    }

    private fun rowName(drawer: RecyclerView, position: Int): String =
        drawer.findViewHolderForAdapterPosition(position)
            ?.itemView?.findViewById<TextView>(R.id.drawerName)?.text?.toString().orEmpty()

    private fun rowCount(drawer: RecyclerView, position: Int): String =
        drawer.findViewHolderForAdapterPosition(position)
            ?.itemView?.findViewById<TextView>(R.id.drawerCount)?.text?.toString().orEmpty()

    private fun clickRow(drawer: RecyclerView, position: Int) {
        val holder = drawer.findViewHolderForAdapterPosition(position)
            ?: fail("no drawer row at $position").let { return }
        holder.itemView.performClick()
        idle()
    }


    /** The drawer is laid out while hidden, so every view is forced through a real pass first. */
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
        FileOutputStream(file).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT " + name + " -> " + file.absolutePath)
    }

    private fun seed(activity: MainActivity) {
        val account = AccountStore(ApplicationProvider.getApplicationContext()).active()!!
        val user = UserDataStore(activity, account.id)
        user.toggleFavourite("movie:1")
        user.toggleFavourite("movie:2")
        user.touch(
            Recent(
                key = "movie:3",
                type = "movie",
                id = "3",
                title = "The Rainmaker",
                subtitle = "2021",
                image = null,
                ext = "mp4",
                positionMs = 120_000,
                durationMs = 600_000,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun waitForTrendRow(activity: MainActivity, content: RecyclerView) {
        waitFor("the movies catalogue") { items(content).any { it is HomeItem.PosterRow } }
        waitFor("the trend posters") {
            items(content).any {
                it is HomeItem.PosterRow && it.items.firstOrNull()?.id?.startsWith("trend:") == true
            }
        }
    }

    private fun showDrawer(activity: MainActivity) {
        openDrawer(activity)
        activity.findViewById<View>(R.id.drawerPanel).translationX = 0f
        activity.findViewById<View>(R.id.drawerScrim).alpha = 1f
        idle()
    }

    @Test
    fun captureDrawer() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitForTrendRow(activity, content)
        showDrawer(activity)
        capture(activity, "81-drawer-four-rows")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureDrawerArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitForTrendRow(activity, content)
        showDrawer(activity)
        capture(activity, "82-drawer-four-rows-ar")
    }

    @Test
    fun captureHomeTrendRow() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitForTrendRow(activity, content)
        capture(activity, "83-home-trend-row")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureHomeTrendRowArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitForTrendRow(activity, content)
        capture(activity, "85-home-trend-row-ar")
    }

    @Test
    fun captureTrendFailureLine() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path.orEmpty().contains("/rss/")) {
                    return MockResponse().setResponseCode(500)
                }
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val body = when (action) {
                    "get_vod_categories" -> """[{"category_id":"1","category_name":"Box Office","parent_id":0}]"""
                    "get_series_categories" -> """[{"category_id":"1","category_name":"Drama","parent_id":0}]"""
                    "get_vod_streams" -> moviesJson()
                    "get_series" -> seriesJson()
                    "get_live_categories" -> """[{"category_id":"1","category_name":"Lebanon","parent_id":0}]"""
                    "get_live_streams" -> "[]"
                    else -> "{}"
                }
                return MockResponse().setBody(body)
            }
        }
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        val title = activity.getString(R.string.trend_now)
        waitFor("the failure line") {
            val list = items(content)
            val at = list.indexOfFirst { it is HomeItem.Header && it.title == title }
            at >= 0 && (list.getOrNull(at + 1) as? HomeItem.Note)?.retryKey != null
        }
        capture(activity, "84-trend-failure-line")
    }

    private fun openContinueWatching(activity: MainActivity, content: RecyclerView) {
        waitFor("the continue watching row") {
            items(content).any { it is HomeItem.Resumes }
        }
        val header = items(content).indexOfFirst {
            it is HomeItem.Header && it.seeAllKey == "continue"
        }
        if (header < 0) fail("no continue watching header")
        layout(content)
        val seeAll = content.findViewHolderForAdapterPosition(header)
            ?.itemView?.findViewById<TextView>(R.id.seeAll)
        seeAll?.performClick()
        idle()
        waitFor("the continue watching list") {
            items(content).firstOrNull() is HomeItem.Back
        }
    }

    private fun seedWatching(activity: MainActivity) {
        val account = AccountStore(ApplicationProvider.getApplicationContext()).active()!!
        val user = UserDataStore(activity, account.id)
        val now = System.currentTimeMillis()
        user.touch(
            Recent(
                key = "movie:1", type = "movie", id = "1", title = "Dune", subtitle = "2021",
                image = null, ext = "mp4", positionMs = 60_000, durationMs = 600_000,
                updatedAt = now
            )
        )
        user.touch(
            Recent(
                key = "movie:2", type = "movie", id = "2", title = "Shelter", subtitle = "2021",
                image = null, ext = "mp4", positionMs = 120_000, durationMs = 600_000,
                updatedAt = now - 1000
            )
        )
        user.touch(
            Recent(
                key = "movie:3", type = "movie", id = "3", title = "The Rainmaker",
                subtitle = "2021", image = null, ext = "mp4", positionMs = 30_000,
                durationMs = 600_000, updatedAt = now - 2000
            )
        )
    }

    @Test
    fun captureHomeWithStrip() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seedWatching(activity)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitForTrendRow(activity, content)
        capture(activity, "91-home-strip")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureHomeWithStripArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seedWatching(activity)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitForTrendRow(activity, content)
        capture(activity, "92-home-strip-ar")
    }

    @Test
    fun captureContinueWatching() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seedWatching(activity)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("the movies catalogue") { items(content).any { it is HomeItem.Resumes } }
        openContinueWatching(activity, content)
        capture(activity, "93-continue-watching")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureContinueWatchingArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seedWatching(activity)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("the movies catalogue") { items(content).any { it is HomeItem.Resumes } }
        openContinueWatching(activity, content)
        capture(activity, "94-continue-watching-ar")
    }

    @Test
    fun captureCategoryStripSection() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitForTrendRow(activity, content)
        val strip = activity.findViewById<RecyclerView>(R.id.categoryStrip)
        layout(strip, 720, 120)
        strip.findViewHolderForAdapterPosition(1)?.itemView?.performClick()
        idle()
        waitFor("the category list") { items(content).any { it is HomeItem.PosterCell } }
        capture(activity, "95-category-from-strip")
    }

    @Test
    fun theFourRowsSitAboveAllWithTheirOwnCounts() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val account = AccountStore(ApplicationProvider.getApplicationContext()).active()!!
        val user = UserDataStore(activity, account.id)
        user.toggleFavourite("movie:1")
        user.toggleFavourite("movie:2")
        user.touch(
            Recent(
                key = "movie:1",
                type = "movie",
                id = "1",
                title = "Dune",
                subtitle = "2021",
                image = null,
                ext = "mp4",
                positionMs = 60_000,
                durationMs = 600_000,
                updatedAt = System.currentTimeMillis()
            )
        )
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("the movies catalogue") { items(content).any { it is HomeItem.PosterRow } }

        val drawer = openDrawer(activity)
        assertEquals(activity.getString(R.string.pin_favourites), rowName(drawer, 0))
        assertEquals("2", rowCount(drawer, 0))
        assertEquals(activity.getString(R.string.pin_trend), rowName(drawer, 1))
        assertEquals(activity.getString(R.string.pin_recent), rowName(drawer, 2))
        assertEquals(activity.getString(R.string.pin_watched), rowName(drawer, 3))
        assertEquals("1", rowCount(drawer, 3))
        assertEquals(activity.getString(R.string.all_categories), rowName(drawer, 4))
        assertEquals("Box Office", rowName(drawer, 5))
    }

    @Test
    fun eachRowOpensItsOwnScreen() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val account = AccountStore(ApplicationProvider.getApplicationContext()).active()!!
        val user = UserDataStore(activity, account.id)
        user.toggleFavourite("movie:2")
        user.touch(
            Recent(
                key = "movie:3",
                type = "movie",
                id = "3",
                title = "The Rainmaker",
                subtitle = "2021",
                image = null,
                ext = "mp4",
                positionMs = 120_000,
                durationMs = 600_000,
                updatedAt = System.currentTimeMillis()
            )
        )
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("the movies catalogue") { items(content).any { it is HomeItem.PosterRow } }

        // Favorites List: the one title he kept.
        var drawer = openDrawer(activity)
        clickRow(drawer, 0)
        waitFor("the favourites screen") {
            val list = items(content)
            list.firstOrNull() is HomeItem.Back &&
                (list.first() as HomeItem.Back).title == activity.getString(R.string.pin_favourites)
        }
        waitFor("the favourite poster") { items(content).any { it is HomeItem.PosterCell } }
        val favourite = items(content).filterIsInstance<HomeItem.PosterCell>().map { it.poster.title }
        assertEquals(listOf("Shelter (2021)"), favourite)

        // Trend Now: the chart, filtered to what he has.
        drawer = openDrawer(activity)
        clickRow(drawer, 1)
        waitFor("the trend screen") {
            items(content).filterIsInstance<HomeItem.PosterCell>().map { it.poster.title }
                .containsAll(listOf("Dune", "Shelter"))
        }
        assertEquals(
            activity.getString(R.string.pin_trend),
            (items(content).first() as HomeItem.Back).title
        )

        // Recently Added: the newest titles in the catalogue.
        drawer = openDrawer(activity)
        clickRow(drawer, 2)
        waitFor("the recently added screen") {
            items(content).filterIsInstance<HomeItem.ResumeCell>().isNotEmpty()
        }
        assertEquals(
            activity.getString(R.string.pin_recent),
            (items(content).first() as HomeItem.Back).title
        )

        // Recently Watched: where he stopped, even a title that is not resumable.
        drawer = openDrawer(activity)
        clickRow(drawer, 3)
        waitFor("the recently watched screen") {
            items(content).filterIsInstance<HomeItem.ResumeCell>().isNotEmpty()
        }
        val watched = items(content).filterIsInstance<HomeItem.ResumeCell>().map { it.card.title }
        assertTrue("watched holds the title he played", watched.contains("The Rainmaker"))

        // And the way back leaves the pinned screen for the section's own list.
        val back = content.findViewHolderForAdapterPosition(0)
            ?: fail("no back row").let { return }
        back.itemView.performClick()
        idle()
        waitFor("the section list again") { items(content).firstOrNull() is HomeItem.Header }
    }
}
