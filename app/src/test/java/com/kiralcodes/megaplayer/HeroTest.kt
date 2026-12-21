package com.kiralcodes.megaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.PlayerSettings
import com.kiralcodes.megaplayer.data.Recent
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.TrendSource
import com.kiralcodes.megaplayer.ui.MainActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * The artwork hero: full bleed under the header, the title, the rating chip, the facts, two lines
 * of synopsis, Play and Details, the resume hairline, the dots. It turns on its own, and a swipe
 * turns it by hand.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HeroTest {

    private lateinit var server: MockWebServer
    private var noArtFirst = false

    private fun posterBytes(seed: Int): ByteArray {
        val width = 480
        val height = 720
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        val top = Color.HSVToColor(floatArrayOf((seed * 47 % 360).toFloat(), 0.5f, 0.45f))
        val bottom = Color.HSVToColor(floatArrayOf(((seed * 47 + 30) % 360).toFloat(), 0.7f, 0.12f))
        paint.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(), top, bottom, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun movies(): String {
        fun movie(id: Int, name: String, year: String, rating: String, added: Long, art: Boolean): String {
            val icon = if (art) server.url("/art/$id.png").toString() else ""
            return """{"num":$id,"name":"$name","stream_type":"movie","stream_id":$id,"stream_icon":"$icon","rating":"$rating","rating_5based":3.5,"added":"$added","category_id":"1","container_extension":"mp4","year":"$year"}"""
        }
        val artAdded = 1_600_000_000L
        val bare = if (noArtFirst) 1_900_000_000L else 1_500_000_000L
        return "[" + listOf(
            movie(1, "Dune", "2021", "7.1", artAdded, true),
            movie(2, "Shelter", "2021", "6.4", artAdded - 10, true),
            movie(3, "Arrival", "2016", "7.9", artAdded - 20, true),
            movie(4, "The Quiet Hour", "2019", "5.5", bare, false)
        ).joinToString(",") + "]"
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.startsWith("/art/")) {
                    val seed = path.removePrefix("/art/").substringBefore('.').toIntOrNull() ?: 1
                    return MockResponse()
                        .setHeader("Content-Type", "image/png")
                        .setBody(Buffer().write(posterBytes(seed)))
                }
                if (path.contains("/rss/")) return MockResponse().setBody("""{"feed":{"entry":[]}}""")
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val body = when (action) {
                    "get_live_categories" -> """[{"category_id":"1","category_name":"Lebanon","parent_id":0}]"""
                    "get_vod_categories" -> """[{"category_id":"1","category_name":"Box Office","parent_id":0}]"""
                    "get_series_categories" -> """[{"category_id":"1","category_name":"Drama","parent_id":0}]"""
                    "get_live_streams" -> "[]"
                    "get_vod_streams" -> movies()
                    "get_series" -> "[]"
                    "get_vod_info" -> {
                        val id = request.requestUrl?.queryParameter("vod_id").orEmpty()
                        val name = when (id) {
                            "2" -> "Shelter"
                            "3" -> "Arrival"
                            "4" -> "The Quiet Hour"
                            else -> "Dune"
                        }
                        """{"info":{"plot":"Paul Atreides, heir to a noble family, is thrown into a deadly desert world where the only way out is through.","genre":"Sci-Fi","duration":"02:35:00","name":"$name"},"movie_data":{"container_extension":"mp4"}}"""
                    }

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
        // The hero does not turn on its own during a capture: one slide, held still.
        PlayerSettings(ApplicationProvider.getApplicationContext()).heroMotion = false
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

    private fun openMovies(activity: MainActivity) {
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("the movies home") {
            val adapter = activity.findViewById<RecyclerView>(R.id.contentRecycler).adapter
            (adapter?.itemCount ?: 0) > 0
        }
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end) {
            idle()
            val plot = activity.findViewById<TextView>(R.id.heroPlot).text.toString()
            if (plot.isNotEmpty()) break
            Thread.sleep(20)
        }
        val plot = activity.findViewById<TextView>(R.id.heroPlot).text.toString()
        val meta = activity.findViewById<TextView>(R.id.heroMeta).text.toString()
        if (plot.isEmpty() && !meta.contains("min")) {
            fail("the hero never learned its facts. title=" + title(activity) + " meta=" + meta + " plot=" + plot + " items=" + (activity.findViewById<View>(R.id.heroDots) as android.view.ViewGroup).childCount)
        }
        idle()
    }

    /** A title he is halfway through, so the hero shows Continue and the hairline bar. */
    private fun seedResume(positionMinutes: Int, durationMinutes: Int) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = UserDataStore(context, AccountStore.idFor(server.url("/").toString(), "kira"))
        store.touch(
            Recent(
                key = "movie:1",
                type = "movie",
                id = "1",
                title = "Dune",
                subtitle = "2021 · 7.1",
                image = server.url("/art/1.png").toString(),
                ext = "mp4",
                positionMs = positionMinutes * 60_000L,
                durationMs = durationMinutes * 60_000L,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * A real drag through the window, not a call into the hero: the event goes to the decor view
     * and travels the same path a finger's would, through the page's scroller and the hero's own
     * children.
     */
    private fun drag(activity: MainActivity, fromX: Float, y: Float, toX: Float, steps: Int = 8) {
        val decor = activity.window.decorView
        val down = SystemClock.uptimeMillis()
        fun event(action: Int, x: Float, at: Long): MotionEvent =
            MotionEvent.obtain(down, down + at, action, x, y, 0)

        decor.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, fromX, 0))
        for (step in 1..steps) {
            val x = fromX + (toX - fromX) * step / steps
            decor.dispatchTouchEvent(event(MotionEvent.ACTION_MOVE, x, step * 16L))
        }
        decor.dispatchTouchEvent(event(MotionEvent.ACTION_UP, toX, (steps + 1) * 16L))
        idle()
    }

    /** Lays the screen out so a child's position on screen is real, then taps it. */
    private fun tap(activity: MainActivity, view: View) {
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
        val where = IntArray(2)
        view.getLocationOnScreen(where)
        val x = where[0] + view.width / 2f
        val y = where[1] + view.height / 2f
        val down = SystemClock.uptimeMillis()
        root.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0))
        root.dispatchTouchEvent(MotionEvent.obtain(down, down + 60, MotionEvent.ACTION_UP, x, y, 0))
        idle()
    }

    private fun swipe(activity: MainActivity, towardsEnd: Boolean = true) {
        val hero = activity.findViewById<View>(R.id.hero)
        val down = SystemClock.uptimeMillis()
        val from = if (towardsEnd) 300f else 60f
        val to = if (towardsEnd) 60f else 300f
        fun event(action: Int, x: Float, at: Long): MotionEvent =
            MotionEvent.obtain(down, down + at, action, x, 300f, 0)

        hero.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, from, 0))
        hero.dispatchTouchEvent(event(MotionEvent.ACTION_MOVE, (from + to) / 2f, 20))
        hero.dispatchTouchEvent(event(MotionEvent.ACTION_MOVE, to, 40))
        hero.dispatchTouchEvent(event(MotionEvent.ACTION_UP, to, 60))
        idle()
    }

    private fun title(activity: MainActivity) =
        activity.findViewById<TextView>(R.id.headerTitle).text.toString()

    @Test
    fun theHeroCarriesTheRatingTheFactsTheSynopsisAndTwoActions() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        assertEquals("Dune", title(activity))
        val chip = activity.findViewById<TextView>(R.id.heroRating)
        assertEquals(View.VISIBLE, chip.visibility)
        assertEquals("7.1", chip.text.toString())
        val facts = activity.findViewById<TextView>(R.id.heroMeta).text.toString()
        assertTrue("the facts read: " + facts, facts.contains("2021") && facts.contains("Sci-Fi"))
        assertTrue("the running time is in the facts: " + facts, facts.contains("2h 35m"))
        val plot = activity.findViewById<TextView>(R.id.heroPlot).text.toString()
        assertTrue("the synopsis is there: " + plot, plot.startsWith("Paul Atreides"))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.playButton).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.detailsButton).visibility)
        assertEquals("Play", activity.findViewById<TextView>(R.id.playButton).text.toString())
        assertEquals(View.GONE, activity.findViewById<View>(R.id.heroProgressBar).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.heroDots).visibility)
    }

    @Test
    fun swipingTheHeroTurnsTheSlide() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        val before = title(activity)
        swipe(activity)
        assertNotEquals("a swipe turned the slide", before, title(activity))
        swipe(activity, towardsEnd = false)
        assertEquals("a swipe back returns to the first slide", before, title(activity))
    }

    @Test
    fun theHeroTurnsItselfAndTheDotsFollow() {
        PlayerSettings(ApplicationProvider.getApplicationContext()).heroMotion = true
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        val first = title(activity)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(7))
        idle()
        assertNotEquals("the hero moved on by itself", first, title(activity))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.heroDots).visibility)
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
    fun captureHero() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        capture(activity, "120-hero")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureHeroArabic() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        capture(activity, "121-hero-ar")
    }

    @Test
    fun captureSecondSlide() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        swipe(activity)
        assertNotEquals("the second slide is showing", "Dune", title(activity))
        capture(activity, "122-hero-second-slide")
    }

    /** A sideways drag that starts on the artwork turns the slide. */
    @Test
    fun aSwipeOnTheArtworkTurnsTheSlide() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        val first = title(activity)
        drag(activity, fromX = 300f, y = 200f, toX = 60f)
        assertNotEquals("a drag on the artwork turned the slide", first, title(activity))
    }

    /** And so does one that starts on the title text. */
    @Test
    fun aSwipeOnTheTitleTurnsTheSlide() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        val first = title(activity)
        drag(activity, fromX = 300f, y = 350f, toX = 60f)
        assertNotEquals("a drag on the title turned the slide", first, title(activity))
    }

    /** And one that starts low, over the buttons. */
    @Test
    fun aSwipeOverTheButtonsTurnsTheSlide() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        val first = title(activity)
        drag(activity, fromX = 300f, y = 595f, toX = 60f)
        assertNotEquals("a drag over the buttons turned the slide", first, title(activity))
    }

    /** Back the other way returns the first slide. */
    @Test
    fun aSwipeBackReturnsTheFirstSlide() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        val first = title(activity)
        drag(activity, fromX = 300f, y = 200f, toX = 60f)
        val second = title(activity)
        assertNotEquals(first, second)
        drag(activity, fromX = 60f, y = 200f, toX = 300f)
        assertEquals("a drag back returns the first slide", first, title(activity))
    }

    /** A vertical drag on the hero is not a swipe: the slide stays where it is. */
    @Test
    fun aVerticalDragDoesNotTurnTheSlide() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        val first = title(activity)
        val decor = activity.window.decorView
        val down = SystemClock.uptimeMillis()
        fun event(action: Int, y: Float, at: Long): MotionEvent =
            MotionEvent.obtain(down, down + at, action, 200f, y, 0)

        decor.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, 400f, 0))
        for (step in 1..8) {
            decor.dispatchTouchEvent(event(MotionEvent.ACTION_MOVE, 400f - step * 20f, step * 16L))
        }
        decor.dispatchTouchEvent(event(MotionEvent.ACTION_UP, 240f, 9 * 16L))
        idle()
        assertEquals("a vertical drag leaves the slide alone", first, title(activity))
    }

    /** Before and after a real drag through the window: the evidence that a gesture turns it. */
    /** A tap is not a swipe: Play still reaches the button and opens the player. */
    @Test
    fun aTapOnPlayOpensThePlayer() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        tap(activity, activity.findViewById(R.id.playButton))
        val started = shadowOf(activity).nextStartedActivity
        assertNotNull("a tap on Play opened something", started)
        assertEquals(
            "the player opened",
            com.kiralcodes.megaplayer.ui.PlayerActivity::class.java.name,
            started.component?.className
        )
    }

    /** And a tap on Details still opens the title's own page. */
    @Test
    fun aTapOnDetailsOpensTheTitlePage() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        tap(activity, activity.findViewById(R.id.detailsButton))
        val started = shadowOf(activity).nextStartedActivity
        assertNotNull("a tap on Details opened something", started)
        assertEquals(
            "the title's page opened",
            com.kiralcodes.megaplayer.ui.MovieDetailActivity::class.java.name,
            started.component?.className
        )
    }

    /** A tap on the artwork has no action of its own and must not turn the slide either. */
    @Test
    fun aTapOnTheArtworkDoesNothing() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        val first = title(activity)
        val root = activity.window.decorView
        val down = SystemClock.uptimeMillis()
        root.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, 300f, 200f, 0))
        root.dispatchTouchEvent(MotionEvent.obtain(down, down + 60, MotionEvent.ACTION_UP, 300f, 200f, 0))
        idle()
        assertNull("a tap on the artwork opened nothing", shadowOf(activity).nextStartedActivity)
        assertEquals("a tap on the artwork left the slide alone", first, title(activity))
    }

    @Test
    fun captureBeforeAndAfterARealSwipe() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        capture(activity, "126-hero-before-swipe")
        drag(activity, fromX = 300f, y = 200f, toX = 60f)
        assertNotEquals("the drag turned the slide", "Dune", title(activity))
        capture(activity, "127-hero-after-swipe")
    }

    @Test
    fun captureResume() {
        seedResume(positionMinutes = 25, durationMinutes = 155)
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        val label = activity.findViewById<TextView>(R.id.playButton).text.toString()
        assertTrue("the button says Continue with the time left: " + label, label.startsWith("Continue"))
        assertTrue("the time left is on it: " + label, label.contains("2h 10m"))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.heroProgressBar).visibility)
        capture(activity, "124-hero-resume")
    }

    @Test
    @Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
    fun captureResumeArabic() {
        seedResume(positionMinutes = 25, durationMinutes = 155)
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.heroProgressBar).visibility)
        capture(activity, "125-hero-resume-ar")
    }

    @Test
    fun captureNoArtwork() {
        noArtFirst = true
        CatalogueStore(ApplicationProvider.getApplicationContext()).clear()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openMovies(activity)
        capture(activity, "123-hero-no-art")
    }
}
