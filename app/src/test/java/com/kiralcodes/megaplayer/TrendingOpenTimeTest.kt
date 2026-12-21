package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.JustWatch
import com.kiralcodes.megaplayer.data.TrendingReader
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import com.kiralcodes.megaplayer.ui.TREND_PROVIDERS
import com.kiralcodes.megaplayer.ui.TrendSession
import com.kiralcodes.megaplayer.ui.TrendingActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The section's own open, on the live lists at the size of his catalogue, in the two states that
 * matter: the one he actually has - Home has just built it - and the cold one, from nothing.
 *
 * It also holds the section to its own arithmetic: the line under a row counts the posters in that
 * row, so eight rows saying "20 of 40" while their titles differ is a failure, not a coincidence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class TrendingOpenTimeTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        CatalogueStore(context).clear()
        TrendSession.clear()
        val accounts = AccountStore(context)
        val account = Account(
            id = AccountStore.idFor("http://panel.invalid/", "kira"),
            server = "http://panel.invalid/",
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
        TrendingReader.endpoint = JustWatch.ENDPOINT
    }

    private fun catalogue(context: android.content.Context) {
        val live = runBlocking {
            TREND_PROVIDERS.flatMap { provider ->
                TrendingReader.read(provider, "en").getOrThrow().take(8)
            }.distinctBy { it.title }
        }
        println("OPEN liveTitles=" + live.size)
        val store = CatalogueStore(context)
        val account = AccountStore(context).active()!!
        val items = ArrayList<CatalogueStore.Item>()
        live.forEachIndexed { index, title ->
            items.add(
                CatalogueStore.Item(
                    id = "t${index + 1}",
                    name = title.title + (title.year?.let { " ($it)" } ?: ""),
                    image = "",
                    extra = null,
                    categoryId = "1",
                    added = 1600000000L,
                    container = "mp4",
                    rating = 7.0,
                    year = title.year?.toString(),
                    genre = "Drama",
                    plot = ""
                )
            )
        }
        for (i in 1..6000) {
            items.add(
                CatalogueStore.Item(
                    id = "f$i",
                    name = "Fillum $i (200${(i % 9) + 1})",
                    image = "",
                    extra = null,
                    categoryId = "2",
                    added = 1500000000L,
                    container = "mp4",
                    rating = 6.0,
                    year = "200${(i % 9) + 1}",
                    genre = "Drama",
                    plot = ""
                )
            )
        }
        store.save(
            store.accountKey(account.server, account.username),
            "MOVIES",
            listOf(
                com.kiralcodes.megaplayer.data.Category("1", "Movies"),
                com.kiralcodes.megaplayer.data.Category("2", "Other")
            ),
            items
        )
    }

    /** Opens the section and returns the milliseconds until eight rows are on it. */
    private fun openSection(): Pair<Long, List<HomeItem>> {
        val started = System.currentTimeMillis()
        val activity = Robolectric.buildActivity(TrendingActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val end = System.currentTimeMillis() + 40_000
        var rows = 0
        var items = emptyList<HomeItem>()
        while (System.currentTimeMillis() < end) {
            idle()
            items = (content.adapter as? HomeAdapter)?.let { adapter ->
                (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
            }.orEmpty()
            rows = items.count { it is HomeItem.PosterRow }
            if (rows >= 8) break
            Thread.sleep(20)
        }
        val elapsed = System.currentTimeMillis() - started
        println("OPEN rows=" + rows + " in " + elapsed + "ms")
        assertTrue("the section drew its rows", rows >= 1)
        return elapsed to items
    }

    @Test
    fun theSectionOpensFromWhatHomeAlreadyBuilt() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        catalogue(context)

        // The path he takes: Home first, which is where the work happens, then the section.
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val home = controller.setup().get()
        val homeList = home.findViewById<RecyclerView>(R.id.contentRecycler)
        home.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        val end = System.currentTimeMillis() + 40_000
        var strips = 0
        while (System.currentTimeMillis() < end) {
            idle()
            strips = (homeList.adapter as? HomeAdapter)?.let { adapter ->
                (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
            }.orEmpty().count { it is HomeItem.PosterStrip }
            if (strips >= 8) break
            Thread.sleep(50)
        }
        println("OPEN homeStrips=" + strips)

        // The tab switch he describes: Movies, then Series, then back to Movies.
        fun items(): List<HomeItem> = (homeList.adapter as? HomeAdapter)?.let { adapter ->
            (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
        }.orEmpty()
        fun count() = items().count { it is HomeItem.PosterStrip }
        fun notes() = items().filterIsInstance<HomeItem.Note>().map { it.text }

        val head = home.findViewById<android.widget.TextView>(R.id.headerTitle)
        println("TAB movies=" + count() + " head=" + head.text + " notes=" + notes().size)
        home.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_series
        repeat(20) { idle(); Thread.sleep(50) }
        println("TAB series=" + count() + " head=" + head.text + " notes=" + notes().size)
        home.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        repeat(20) { idle(); Thread.sleep(50) }
        println("TAB moviesAgain=" + count() + " head=" + head.text + " notes=" + notes().size)
        println("TAB countsAgain=" + notes())
        assertTrue("the section survives a tab switch", count() >= 1)
        controller.pause().stop().destroy()

        val (warm, items) = openSection()
        println("OPEN warm=" + warm + "ms")

        // Every row's line counts that row's own posters.
        var checked = 0
        var index = 0
        while (index < items.size) {
            val row = items[index] as? HomeItem.PosterRow
            val note = items.getOrNull(index + 1) as? HomeItem.Note
            if (row != null && note != null) {
                val said = Regex("(\\d+) of (\\d+)").find(note.text)?.groupValues?.get(1)?.toInt()
                assertEquals("the line under a row counts that row's posters", row.items.size, said)
                println("OPEN row" + checked + " cards=" + row.items.size + " said=" + note.text)
                checked++
            }
            index++
        }
        assertTrue("the section has rows to check", checked >= 1)

        // Capture the screen as he sees it.
        val last = org.robolectric.Robolectric.buildActivity(TrendingActivity::class.java).setup().get()
        val content = last.findViewById<RecyclerView>(R.id.contentRecycler)
        val until = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < until) {
            idle()
            val n = (content.adapter as? HomeAdapter)?.let { adapter ->
                (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
            }.orEmpty().count { it is HomeItem.PosterRow }
            if (n >= 3) break
            Thread.sleep(20)
        }
        val root = last.findViewById<View>(R.id.trendingRoot)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        val bitmap = android.graphics.Bitmap.createBitmap(720, 1600, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/player017/173-section-open.png")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun theSectionOpensFromNothingToo() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        catalogue(context)
        TrendSession.clear()
        val (cold, _) = openSection()
        println("OPEN cold=" + cold + "ms")
    }
}
