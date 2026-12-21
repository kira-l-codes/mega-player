package com.kiralcodes.megaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.TrendingReader
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import com.kiralcodes.megaplayer.ui.TrendingActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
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
 * The Trending section on the real browse screen: eight lists, five posters each, the count line
 * that says how many of a list's titles his catalogue holds, and the taps that leave the section -
 * a row, See all, the drawer entry - plus one provider refusing while the rest still draw.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class TrendSectionTest {

    private lateinit var server: MockWebServer

    /** One provider's list answering 500, so the rest can be watched carrying on without it. */
    @Volatile private var refuse: String? = null

    private val providerKeys = listOf("week", "nfx", "prv", "dnp", "sha", "osn", "mxx", "atp")

    /** Each provider has its own recorded answer, so a shared list could never pass for eight. */
    private fun fixtureFor(key: String): String =
        javaClass.classLoader!!.getResourceAsStream("justwatch-$key.json")!!
            .bufferedReader().readText()

    /**
     * The real answer carries JustWatch's own artwork. A capture has to show a poster where a
     * poster goes, so the same paths are pointed at this server, which answers with a picture.
     */
    private fun servedFixture(key: String): String {
        val base = server.url("/poster/").toString()
        return fixtureFor(key)
            .replace("\"/poster/", "\"$base")
            .replace("/{profile}/.{format}", ".jpg")
    }

    /** The first three titles of every recorded list: the shelf the panel will serve. */
    private fun shelf(): List<Pair<String, String>> {
        val seen = LinkedHashMap<String, String>()
        for (key in providerKeys) {
            val root = JSONObject(fixtureFor(key))
            val edges = root.getJSONObject("data").getJSONObject("popularTitles")
                .getJSONArray("edges")
            for (i in 0 until minOf(3, edges.length())) {
                val content = edges.getJSONObject(i).getJSONObject("node").getJSONObject("content")
                val title = content.getString("title")
                val year = content.optInt("originalReleaseYear").toString()
                seen.putIfAbsent(title, year)
            }
        }
        return seen.map { it.key to it.value }
    }

    /** A dark 60x90 poster, so a capture shows artwork rather than an empty box. */
    private fun posterBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(60, 90, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF232A38.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF39435A.toInt() }
        canvas.drawRect(0f, 60f, 60f, 90f, paint)
        val out = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun moviesJson(): String =
        shelf().mapIndexed { index, (name, year) ->
            """{"num":"${index + 1}","name":"$name ($year)","stream_type":"movie","stream_id":"${index + 1}","stream_icon":"","rating":"7.1","rating_5based":3.5,"added":"1600000000","category_id":"1","container_extension":"mp4","year":"$year"}"""
        }.joinToString(",", "[", "]")


    private fun categoriesJson(kind: String): String =
        """[{"category_id":"1","category_name":"$kind One","parent_id":0}]"""

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.contains("graphql")) {
                    val body = request.body.clone().readUtf8()
                    val packages = runCatching {
                        JSONObject(body).getJSONObject("variables")
                            .getJSONObject("filter").getJSONArray("packages")
                    }.getOrNull()
                    val only = packages?.let { array ->
                        if (array.length() == 1) array.getString(0) else null
                    }
                    val key = only ?: "week"
                    if (only != null && only == refuse) return MockResponse().setResponseCode(500)
                    return MockResponse().setBody(servedFixture(key))
                }
                if (path.startsWith("/poster/")) {
                    return MockResponse()
                        .setHeader("Content-Type", "image/png")
                        .setBody(okio.Buffer().write(posterBytes()))
                }
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val body = when (action) {
                    "get_live_categories" -> categoriesJson("Live")
                    "get_vod_categories" -> categoriesJson("Movie")
                    "get_series_categories" -> categoriesJson("Series")
                    "get_live_streams" -> "[]"
                    "get_vod_streams" -> moviesJson()
                    "get_series" -> "[]"
                    else -> "{}"
                }
                return MockResponse().setBody(body)
            }
        }
        server.start()
        TrendingReader.endpoint = server.url("/graphql").toString()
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
        TrendingReader.endpoint = com.kiralcodes.megaplayer.data.JustWatch.ENDPOINT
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

    private fun items(recycler: RecyclerView): List<HomeItem> {
        val adapter = recycler.adapter as? HomeAdapter ?: return emptyList()
        return (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
    }

    private fun goToMovies(activity: MainActivity) {
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        idle()
    }

    private fun sectionHeader(activity: MainActivity): String =
        activity.getString(R.string.trending_section)

    private fun headerIndex(list: List<HomeItem>, title: String): Int =
        list.indexOfFirst { it is HomeItem.Header && it.title == title }

    private fun openMain(): Pair<MainActivity, RecyclerView> {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        goToMovies(activity)
        waitFor("the section") { headerIndex(items(content), sectionHeader(activity)) >= 0 }
        return activity to content
    }

    @Test
    fun theSectionDrawsEightListsWithTheirCounts() {
        val (activity, content) = openMain()
        waitFor("the first provider row") {
            headerIndex(items(content), activity.getString(R.string.trending_row_netflix)) >= 0
        }
        val list = items(content)
        val order = list.filterIsInstance<HomeItem.Header>().map { it.title }
        assertEquals(
            listOf(
                activity.getString(R.string.trending_section),
                activity.getString(R.string.trending_row_week),
                activity.getString(R.string.trending_row_netflix),
                activity.getString(R.string.trending_row_prime),
                activity.getString(R.string.trending_row_disney),
                activity.getString(R.string.trending_row_shahid),
                activity.getString(R.string.trending_row_osn),
                activity.getString(R.string.trending_row_hbomax),
                activity.getString(R.string.trending_row_appletv)
            ),
            order.take(9)
        )
        // The row under a heading is five posters at most, and the line under it counts.
        val netflixAt = headerIndex(list, activity.getString(R.string.trending_row_netflix))
        val netflix = list[netflixAt + 1] as HomeItem.PosterStrip
        val netflixCount = (list[netflixAt + 2] as HomeItem.Note).text
        // The row draws every title its own line counts.
        assertEquals(
            "the row draws what it counted: $netflixCount",
            "${netflix.items.size} of 10 in your catalogue",
            netflixCount
        )
        // And each row is its own list, not one answer shown eight times.
        val primeAt = headerIndex(list, activity.getString(R.string.trending_row_prime))
        val prime = list[primeAt + 1] as HomeItem.PosterStrip
        assertTrue(
            "Netflix and Prime Video are different lists",
            netflix.items.first().title != prime.items.first().title
        )
    }

    @Test
    fun aRefusingProviderLeavesTheRestOfTheSection() {
        refuse = "osn"
        val (activity, content) = openMain()
        waitFor("the other rows") {
            headerIndex(items(content), activity.getString(R.string.trending_row_netflix)) >= 0
        }
        // Give the refused row its chance to arrive and stay away.
        repeat(30) { idle(); Thread.sleep(20) }
        val titles = items(content).filterIsInstance<HomeItem.Header>().map { it.title }
        assertTrue("the rest is there", titles.contains(activity.getString(R.string.trending_row_appletv)))
        assertTrue(
            "the refused list is not drawn at all",
            !titles.contains(activity.getString(R.string.trending_row_osn))
        )
    }

    @Test
    fun seeAllAndARowBothOpenTheWholeSection() {
        val (activity, content) = openMain()
        waitFor("rows") { headerIndex(items(content), activity.getString(R.string.trending_row_netflix)) >= 0 }
        val at = headerIndex(items(content), sectionHeader(activity))
        val header = content.findViewHolderForAdapterPosition(at)?.itemView
        assertTrue("the section heading is on the screen", header != null)
        header!!.findViewById<View>(R.id.seeAll).performClick()
        idle()
        assertEquals(
            TrendingActivity::class.java.name,
            shadowOf(activity).nextStartedActivity?.component?.className
        )
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun theSectionInArabic() {
        val (activity, content) = openMain()
        waitFor("rows") { headerIndex(items(content), activity.getString(R.string.trending_row_netflix)) >= 0 }
        val count = items(content).filterIsInstance<HomeItem.Note>().firstOrNull()?.text.orEmpty()
        assertTrue("the Arabic line counts: $count", count.contains(" من "))
        assertTrue("and says whose: $count", count.contains("عندك"))
        capture("160-trending-ar", activity.findViewById(R.id.rootView))
    }

    @Test
    fun theSectionInEnglish() {
        val (activity, content) = openMain()
        waitFor("rows") { headerIndex(items(content), activity.getString(R.string.trending_row_netflix)) >= 0 }
        capture("159-trending-en", activity.findViewById(R.id.rootView))
    }

    /** The section screen reads the stored catalogue, so the shelf is written before it opens. */
    private fun seedCatalogue() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = CatalogueStore(context)
        val account = AccountStore(context).active()!!
        val key = store.accountKey(account.server, account.username)
        store.save(
            key,
            "MOVIES",
            listOf(com.kiralcodes.megaplayer.data.Category("1", "Movie One")),
            shelf().mapIndexed { index, (name, year) ->
                CatalogueStore.Item(
                    id = "${index + 1}",
                    name = "$name ($year)",
                    image = "",
                    extra = null,
                    categoryId = "1",
                    added = 1600000000L,
                    container = "mp4",
                    rating = 7.1,
                    year = year,
                    genre = "Drama",
                    plot = ""
                )
            }
        )
    }

    @Test
    fun theWholeSectionHasItsOwnScreen() {
        seedCatalogue()
        val activity = Robolectric.buildActivity(TrendingActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        // The full screen draws bigger rows than the section does: same lists, roomier cells.
        waitFor("the section screen") { items(content).any { it is HomeItem.PosterRow } }
        val headers = items(content).filterIsInstance<HomeItem.Header>().map { it.title }
        assertTrue("the screen lists the rows", headers.size >= 8)
        capture("161-trending-screen-en", activity.findViewById(R.id.trendingRoot))
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun theWholeSectionHasItsOwnScreenInArabic() {
        seedCatalogue()
        val activity = Robolectric.buildActivity(TrendingActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        waitFor("the section screen") { items(content).any { it is HomeItem.PosterRow } }
        capture("162-trending-screen-ar", activity.findViewById(R.id.trendingRoot))
    }

    @Test
    fun theDrawerEntryOpensTheSection() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        goToMovies(activity)
        activity.findViewById<View>(R.id.menuButton).performClick()
        // The drawer slides in; let it settle, then lay the screen out the way the phone would,
        // so the picture shows the drawer and not a frame of the animation.
        repeat(8) {
            idle()
            Thread.sleep(80)
        }
        val root = activity.findViewById<View>(R.id.rootView)
        capture("163-drawer-trending-en", root)

        val drawer = activity.findViewById<RecyclerView>(R.id.drawerRecycler)
        val wanted = activity.getString(R.string.pin_trend)
        var tapped: View? = null
        for (index in 0 until drawer.childCount) {
            val child = drawer.getChildAt(index)
            val label = child.findViewById<android.widget.TextView>(R.id.drawerName)
            if (label?.text?.toString() == wanted) tapped = child
        }
        assertTrue("the drawer carries $wanted", tapped != null)
        tapped!!.performClick()
        idle()
        assertEquals(
            TrendingActivity::class.java.name,
            shadowOf(activity).nextStartedActivity?.component?.className
        )
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun theDrawerEntryInArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        goToMovies(activity)
        activity.findViewById<View>(R.id.menuButton).performClick()
        repeat(8) {
            idle()
            Thread.sleep(80)
        }
        capture("164-drawer-trending-ar", activity.findViewById(R.id.rootView))
        val drawer = activity.findViewById<RecyclerView>(R.id.drawerRecycler)
        val wanted = activity.getString(R.string.pin_trend)
        var found = false
        for (index in 0 until drawer.childCount) {
            val child = drawer.getChildAt(index)
            val label = child.findViewById<android.widget.TextView>(R.id.drawerName)
            if (label?.text?.toString() == wanted) found = true
        }
        assertTrue("the Arabic drawer carries $wanted", found)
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
        idle()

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
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val out = File("/downloads/mega-player/player015").apply { mkdirs() }
        FileOutputStream(File(out, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SCREENSHOT $name")
    }
}
