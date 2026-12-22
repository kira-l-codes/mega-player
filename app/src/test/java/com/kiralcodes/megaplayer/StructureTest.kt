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
 * The structure on the real browse screen: the tab's Home (what he left off in, trending, recently
 * added), a category as a branch off it (its heading, the same row, then its own titles), and the
 * drawer (Favorites List, Recently watched, then the categories, and nothing called All).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class StructureTest {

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
                    "get_live_streams" -> """[{"num":1,"name":"LBC","stream_type":"live","stream_id":1,"stream_icon":"","epg_channel_id":"","category_id":"1"},{"num":2,"name":"MTV","stream_type":"live","stream_id":2,"stream_icon":"","epg_channel_id":"","category_id":"1"}]"""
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

    private fun seed(activity: MainActivity) {
        val account = AccountStore(ApplicationProvider.getApplicationContext()).active()!!
        val user = UserDataStore(activity, account.id)
        user.toggleFavourite("movie:1")
        val now = System.currentTimeMillis()
        user.touch(
            Recent(
                key = "movie:2", type = "movie", id = "2", title = "Shelter", subtitle = "2021",
                image = null, ext = "mp4", positionMs = 120_000, durationMs = 600_000,
                updatedAt = now
            )
        )
        user.touch(
            Recent(
                key = "movie:3", type = "movie", id = "3", title = "The Rainmaker",
                subtitle = "2021", image = null, ext = "mp4", positionMs = 30_000,
                durationMs = 600_000, updatedAt = now - 1000
            )
        )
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

    private fun openMoviesHome(activity: MainActivity, content: RecyclerView) {
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("the movies home") { items(content).any { it is HomeItem.PosterRow } }
    }

    @Test
    fun homeIsTheRowsAndACategoryIsItsOwnScreen() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        openMoviesHome(activity, content)
        val home = items(content)
        assertTrue("home opens with the row he left off in", home.any { it is HomeItem.Resumes })
        assertTrue("home carries trending", home.any { it is HomeItem.PosterRow })
        assertTrue(
            "home carries recently added",
            home.filterIsInstance<HomeItem.Header>().any { it.title == activity.getString(R.string.recently_added) }
        )

        val drawer = openDrawer(activity)
        assertEquals(activity.getString(R.string.pin_favourites), rowName(drawer, 0))
        assertEquals(activity.getString(R.string.pin_watched), rowName(drawer, 1))
        assertEquals("Box Office", rowName(drawer, 2))
        assertEquals("1", rowCount(drawer, 0))
        clickRow(drawer, 2)

        waitFor("the category screen") {
            items(content).any { it is HomeItem.PosterCell }
        }
        val category = items(content)
        val heading = category.firstOrNull() as? HomeItem.Header
        assertEquals("Box Office", heading?.title)
        assertTrue("the category keeps the row he left off in", category.any { it is HomeItem.Resumes })
        assertEquals(
            listOf("Dune (2021)", "Shelter (2021)", "The Rainmaker (2021)"),
            category.filterIsInstance<HomeItem.PosterCell>().map { it.poster.title }
        )
    }

    @Test
    fun thereIsNoAllAnywhere() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        openMoviesHome(activity, content)
        val drawer = openDrawer(activity)
        val names = (0 until (drawer.adapter?.itemCount ?: 0)).map { rowName(drawer, it) }
        assertTrue("no row called All", names.none { it.equals("All", ignoreCase = true) })
        assertEquals(3, names.size)
    }

    private fun openContinueList(activity: MainActivity, content: RecyclerView) {
        waitFor("the continue row") { items(content).any { it is HomeItem.Resumes } }
        val at = items(content).indexOfFirst { it is HomeItem.Header && it.seeAllKey == "continue" }
        if (at < 0) fail("no continue header")
        layout(content)
        content.findViewHolderForAdapterPosition(at)?.itemView
            ?.findViewById<TextView>(R.id.seeAll)?.performClick()
        idle()
        waitFor("the continue list") { items(content).firstOrNull() is HomeItem.Back }
        layout(content)
    }

    @Test
    fun captureContinueList() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        openMoviesHome(activity, content)
        openContinueList(activity, content)
        capture(activity, "102-continue-list")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureContinueListArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        openMoviesHome(activity, content)
        openContinueList(activity, content)
        capture(activity, "103-continue-list-ar")
    }

    @Test
    fun captureHome() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        openMoviesHome(activity, content)
        capture(activity, "96-home")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureHomeArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        openMoviesHome(activity, content)
        capture(activity, "97-home-ar")
    }

    @Test
    fun captureCategory() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        openMoviesHome(activity, content)
        val drawer = openDrawer(activity)
        clickRow(drawer, 2)
        waitFor("the category screen") { items(content).any { it is HomeItem.PosterCell } }
        capture(activity, "98-category")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureCategoryArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        openMoviesHome(activity, content)
        val drawer = openDrawer(activity)
        clickRow(drawer, 2)
        waitFor("the category screen") { items(content).any { it is HomeItem.PosterCell } }
        capture(activity, "99-category-ar")
    }

    @Test
    fun captureDrawer() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        openMoviesHome(activity, content)
        openDrawer(activity)
        activity.findViewById<View>(R.id.drawerPanel).translationX = 0f
        activity.findViewById<View>(R.id.drawerScrim).alpha = 1f
        idle()
        capture(activity, "100-drawer")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureDrawerArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        seed(activity)
        openMoviesHome(activity, content)
        openDrawer(activity)
        activity.findViewById<View>(R.id.drawerPanel).translationX = 0f
        activity.findViewById<View>(R.id.drawerScrim).alpha = 1f
        idle()
        capture(activity, "101-drawer-ar")
    }
}
