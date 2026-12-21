package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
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

/**
 * Drives the real browse screen against a mock panel with a large catalogue: thousands of items,
 * forty categories and long Arabic names. Checks the drawer on every tab, that a category switch is
 * immediate, and that each category comes back to the scroll position it was left at.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class MainFlowTest {

    private lateinit var server: MockWebServer
    @Volatile private var requestCount = 0
    private val arabic = "النوات الرياضية العربية المباشرة والبطولات والقنوات الوثائقية"

    private fun categoriesJson(kind: String, total: Int): String {
        val body = StringBuilder("[")
        for (id in 1..total) {
            if (id > 1) body.append(',')
            val name = when {
                kind == "Live" && id == 1 -> "Lebanon"
                kind == "Live" && id == 2 -> "Sports"
                kind == "Live" && id == 3 -> "News"
                kind == "Live" && id == 4 -> "Cinema"
                kind == "Live" && id == 5 -> arabic
                id % 5 == 0 -> "قسم عربي طويل جداً رقم $id للاختبار"
                else -> "$kind Category $id"
            }
            body.append("""{"category_id":"$id","category_name":"$name","parent_id":0}""")
        }
        return body.append(']').toString()
    }

    private fun liveJson(): String {
        val body = StringBuilder("[")
        for (i in 1..6000) {
            if (i > 1) body.append(',')
            body.append("""{"num":$i,"name":"Channel $i HD","stream_type":"live","stream_id":$i,"stream_icon":"","epg_channel_id":"","category_id":"${(i % 40) + 1}"}""")
        }
        return body.append(']').toString()
    }

    private fun moviesJson(): String {
        val body = StringBuilder("[")
        for (i in 1..3000) {
            if (i > 1) body.append(',')
            body.append("""{"num":$i,"name":"Movie $i","stream_type":"movie","stream_id":$i,"stream_icon":"","rating":"7.1","rating_5based":3.5,"added":"1600000000","category_id":"${(i % 30) + 1}","container_extension":"mp4","year":"2019"}""")
        }
        return body.append(']').toString()
    }

    private fun seriesJson(): String {
        val body = StringBuilder("[")
        for (i in 1..2000) {
            if (i > 1) body.append(',')
            body.append("""{"num":$i,"name":"Series $i","series_id":$i,"cover":"","plot":"","cast":"","director":"","genre":"Drama","releaseDate":"2019-01-01","last_modified":"","rating":"8.1","rating_5based":4.0,"backdrop_path":[],"youtube_trailer":"","episode_run_time":"45","category_id":"${(i % 20) + 1}"}""")
        }
        return body.append(']').toString()
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestCount++
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val body = when (action) {
                    "get_live_categories" -> categoriesJson("Live", 40)
                    "get_vod_categories" -> categoriesJson("Movie", 30)
                    "get_series_categories" -> categoriesJson("Series", 20)
                    "get_live_streams" -> liveJson()
                    "get_vod_streams" -> moviesJson()
                    "get_series" -> seriesJson()
                    else -> "{}"
                }
                return MockResponse().setBody(body)
            }
        }
        server.start()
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

    private var serverGone = false

    @After
    fun tearDown() {
        if (!serverGone) server.shutdown()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitFor(what: String, timeoutMs: Long = 25_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle()
            if (condition()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for $what")
    }

    private fun channelCount(recycler: RecyclerView): Int {
        val adapter = recycler.adapter as? HomeAdapter ?: return 0
        var count = 0
        for (i in 0 until adapter.itemCount) {
            if (adapter.item(i) is HomeItem.ChannelLine) count++
        }
        return count
    }

    private fun posterCount(recycler: RecyclerView): Int {
        val adapter = recycler.adapter as? HomeAdapter ?: return 0
        var count = 0
        for (i in 0 until adapter.itemCount) {
            // With no category picked the screen reads as shelves, so a poster row counts too.
            when (adapter.item(i)) {
                is HomeItem.PosterCell -> count++
                is HomeItem.PosterRow -> count += (adapter.item(i) as HomeItem.PosterRow).items.size
                else -> Unit
            }
        }
        return count
    }

    private fun layout(view: View, width: Int = 720, height: Int = 1600) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        idle()
    }

    private fun clickRow(drawer: RecyclerView, position: Int): Long {
        layout(drawer, 620, 1400)
        val holder = drawer.findViewHolderForAdapterPosition(position)
        if (holder == null) {
            fail("no drawer row at $position")
            return 0
        }
        val started = System.currentTimeMillis()
        holder.itemView.performClick()
        val elapsed = System.currentTimeMillis() - started
        idle()
        return elapsed
    }

    @Test
    fun drawerOnEveryTab() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<View>(R.id.rootView)
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val header = activity.findViewById<TextView>(R.id.headerTitle)
        val drawer = activity.findViewById<RecyclerView>(R.id.drawerRecycler)
        val drawerBox = activity.findViewById<View>(R.id.drawerContainer)
        val drawerTitle = activity.findViewById<TextView>(R.id.drawerTitle)
        val menu = activity.findViewById<View>(R.id.menuButton)
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)
        layout(root)

        waitFor("live catalogue") { channelCount(content) > 0 }
        assertTrue("the hero names a title or the section", header.text.isNotEmpty())

        menu.performClick()
        idle()
        assertEquals(View.VISIBLE, drawerBox.visibility)
        layout(drawer, 620, 1400)
        assertEquals(45, drawer.adapter?.itemCount)
        assertEquals("Live", drawerTitle.text.toString())
        assertEquals("Lebanon", drawer.findViewHolderForAdapterPosition(5)?.itemView?.findViewById<TextView>(R.id.drawerName)?.text.toString())

        val switchMs = clickRow(drawer, 9)
        assertTrue("the hero follows the category", header.text.isNotEmpty())
        assertEquals(120, channelCount(content))
        println("SWITCH ms=$switchMs")
        assertTrue("category switch took $switchMs ms", switchMs < 400)
        assertEquals(View.GONE, drawerBox.visibility)

        layout(content)
        (content.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(100, 0)
        layout(content)
        val before = (content.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
        menu.performClick(); idle(); clickRow(drawer, 6)
        assertTrue("the hero shows a channel from the new category", header.text.isNotEmpty())
        menu.performClick(); idle(); clickRow(drawer, 9)
        layout(content)
        val after = (content.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
        println("SCROLL before=$before after=$after")
        assertEquals(before, after)

        nav.selectedItemId = R.id.tab_movies
        waitFor("movies catalogue") { posterCount(content) > 0 }
        assertTrue("the hero shows the featured movie", header.text.contains("Movie"))
        menu.performClick(); idle()
        assertEquals(View.VISIBLE, drawerBox.visibility)
        assertEquals("Movies", drawerTitle.text.toString())
        layout(drawer, 620, 1400)
        assertEquals(35, drawer.adapter?.itemCount)
        assertEquals("Movie Category 1", drawer.findViewHolderForAdapterPosition(5)?.itemView?.findViewById<TextView>(R.id.drawerName)?.text.toString())
        clickRow(drawer, 5)
        assertEquals(View.GONE, drawerBox.visibility)

        nav.selectedItemId = R.id.tab_series
        waitFor("series catalogue") { posterCount(content) > 0 }
        assertTrue("the hero shows the featured series", header.text.isNotEmpty())
        menu.performClick(); idle()
        assertEquals("Series", drawerTitle.text.toString())
        layout(drawer, 620, 1400)
        assertEquals(25, drawer.adapter?.itemCount)
        assertEquals("Series Category 1", drawer.findViewHolderForAdapterPosition(5)?.itemView?.findViewById<TextView>(R.id.drawerName)?.text.toString())

        val search = activity.findViewById<EditText>(R.id.drawerSearch)
        search.setText("قسم")
        idle()
        val filtered = drawer.adapter?.itemCount ?: 0
        println("SEARCH hits=$filtered")
        assertTrue("search returned $filtered rows", filtered in 5..44)
    }

    /**
     * Search is its own screen: a back arrow and a field pinned under the status bar, then the
     * results underneath with a count on every heading. A result is one card in a three-across
     * grid, never a poster stretched across the phone, whichever tab the search was opened from.
     */
    @Test
    fun theSearchIconOpensTheSearchScreen() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<View>(R.id.rootView)
        layout(root)
        waitFor("live catalogue") { channelCount(activity.findViewById(R.id.contentRecycler)) > 0 }

        val searchRow = activity.findViewById<View>(R.id.searchRow)
        val field = activity.findViewById<EditText>(R.id.searchField)
        val hero = activity.findViewById<View>(R.id.hero)
        val header = activity.findViewById<View>(R.id.searchHeader)
        val back = activity.findViewById<View>(R.id.searchBack)
        val recycler = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        assertEquals(View.GONE, header.visibility)

        activity.findViewById<View>(R.id.searchButton).performClick()
        idle()
        layout(root)
        idle()

        val nav = activity.findViewById<View>(R.id.bottomNav)
        assertEquals("the header must be on the screen", View.VISIBLE, header.visibility)
        assertEquals("the hero steps aside so the field sits at the top", View.GONE, hero.visibility)
        assertEquals("the bottom bar gets out of the keyboard's way", View.GONE, nav.visibility)
        assertEquals("the field must be on the screen", View.VISIBLE, searchRow.visibility)
        assertEquals("the back arrow leaves the search", View.VISIBLE, back.visibility)
        assertTrue("the field must be focused", field.hasFocus())
        println("SEARCH row=" + searchRow.height + " field=" + field.height + " shown=" + field.isShown)
        assertTrue("the field must have room", field.isShown && searchRow.height > 0)
        assertEquals("the header starts at the top of the window", 0, header.top)
        assertTrue(
            "the field sits under the status bar, not under the hero",
            searchRow.top < header.paddingTop + 60
        )
        assertEquals("the search screen starts empty", 0, recycler.adapter?.itemCount ?: 0)

        field.setText("Movie 7")
        idle()
        layout(root)
        // The other kinds are read from the phone, or from the provider, the first time a search opens.
        waitFor("search results") { posterCount(recycler) > 0 }
        assertEquals("a channel that does not match is not listed", 0, channelCount(recycler))

        // One result is one card in the grid, never a poster across the whole phone.
        val manager = recycler.layoutManager as GridLayoutManager
        assertEquals("results are three across", 3, manager.spanCount)
        layout(root)
        idle()
        val poster = (0 until recycler.childCount)
            .map { recycler.getChildAt(it) }
            .firstOrNull { child ->
                (child.layoutParams as? GridLayoutManager.LayoutParams)?.spanSize == 1
            }
        assertTrue("a poster result must be on the screen", poster != null)
        println("SEARCH poster=${poster!!.width} of ${recycler.width}")
        assertTrue(
            "a poster result is one column, not the full width",
            poster.width <= recycler.width / 3 + 2
        )

        // Each heading says how many matches it has.
        var moviesHeading = -1
        var seeAllLeft = false
        val adapter = recycler.adapter as? HomeAdapter
        for (i in 0 until (adapter?.itemCount ?: 0)) {
            val item = adapter?.item(i)
            if (item is HomeItem.Header) {
                if (item.title == "Movies") moviesHeading = item.count ?: -1
                if (item.seeAllKey != null) seeAllLeft = true
            }
        }
        println("SEARCH movies=$moviesHeading shown=" + posterCount(recycler))
        assertTrue(
            "the heading counts every match, not only the ones drawn",
            moviesHeading >= posterCount(recycler) && moviesHeading > 0
        )
        assertTrue("a search draws the first few of a kind", posterCount(recycler) in 1..8)
        assertTrue("a search heading never carries See All", !seeAllLeft)

        back.performClick()
        idle()
        layout(root)
        assertEquals("the back arrow leaves the search", View.GONE, header.visibility)
        assertEquals("the home comes back", View.VISIBLE, hero.visibility)
        assertEquals("the bottom bar comes back", View.VISIBLE, nav.visibility)
        waitFor("the home is back") { channelCount(recycler) > 0 }
    }

    @Test
    fun warmStartShowsTheSavedCatalogueWithoutTheServer() {
        val coldStart = System.currentTimeMillis()
        var controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        var activity = controller.get()
        var content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        layout(activity.findViewById<View>(R.id.rootView))
        waitFor("live catalogue") { channelCount(content) > 0 }
        println("COLD ms=" + (System.currentTimeMillis() - coldStart))

        val store = CatalogueStore(ApplicationProvider.getApplicationContext())
        val key = store.accountKey(server.url("/").toString(), "kira")
        waitFor("saved catalogue") { store.exists(key, "LIVE") }
        controller.pause().stop().destroy()

        server.shutdown()
        serverGone = true
        val requestsBefore = requestCount

        val started = System.currentTimeMillis()
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        activity = controller.get()
        content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        layout(activity.findViewById<View>(R.id.rootView))
        waitFor("cached live catalogue") { channelCount(content) > 0 }
        val warmMs = System.currentTimeMillis() - started
        println("WARM ms=$warmMs rows=${content.adapter?.itemCount} requests=$requestCount")
        assertEquals("a warm start must not call the server", requestsBefore, requestCount)
        assertEquals(120, channelCount(content))
        assertTrue("warm start took $warmMs ms", warmMs < 3_000)
    }
}
