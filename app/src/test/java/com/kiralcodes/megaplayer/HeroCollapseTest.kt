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
 * The hero giving its room to the rows: the same screen at rest, half way and fully collapsed,
 * captured from the running activity so the three states can be looked at rather than assumed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HeroCollapseTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        CatalogueStore(context).clear()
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

    private fun capture(root: View, name: String) {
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
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/player018/$name")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** The fault he hit: scrolling changed the hero's height, relaid the screen out mid-gesture. */
    @Test
    fun scrollingTheListLeavesTheHeroAlone() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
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
        val store = CatalogueStore(context)
        val key = store.accountKey(account.server, account.username)
        store.save(
            key,
            "MOVIES",
            listOf(com.kiralcodes.megaplayer.data.Category("1", "Movies")),
            (1..60).map { index ->
                CatalogueStore.Item(
                    id = "m$index",
                    name = "Film $index (2023)",
                    image = "",
                    extra = null,
                    categoryId = "1",
                    added = 1600000000L,
                    container = "mp4",
                    rating = 7.0,
                    year = "2023",
                    genre = "Drama",
                    plot = ""
                )
            }
        )
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val root = activity.findViewById<View>(R.id.rootView)
        val hero = activity.findViewById<View>(R.id.hero)
        val bar = activity.findViewById<View>(R.id.stickyBar)
        repeat(40) { idle(); Thread.sleep(20) }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        val heightAtRest = hero.layoutParams.height
        val alphaAtRest = hero.alpha
        content.scrollBy(0, 600)
        repeat(10) { idle() }
        println("SCROLL rest=" + heightAtRest + " after=" + hero.layoutParams.height +
            " alpha=" + hero.alpha + " bar=" + bar.visibility)
        assertEquals("scrolling does not resize the hero", heightAtRest, hero.layoutParams.height)
        assertEquals("nor fade it", alphaAtRest, hero.alpha, 0.001f)
        assertEquals("nor raise the bar", View.GONE, bar.visibility)
    }

    @Test
    fun theHeroGivesItsRoomToTheRows() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val live = runBlocking {
            TREND_PROVIDERS.flatMap { provider ->
                TrendingReader.read(provider, "en").getOrThrow().take(6)
            }.distinctBy { it.title }
        }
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
                    plot = "A plot line long enough to draw the hero's own body text."
                )
            )
        }
        for (i in 1..40) {
            items.add(
                CatalogueStore.Item(
                    id = "f$i",
                    name = "Fillum $i (202${i % 9})",
                    image = "",
                    extra = null,
                    categoryId = "2",
                    added = 1500000000L,
                    container = "mp4",
                    rating = 6.0,
                    year = "202${i % 9}",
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

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val end = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < end) {
            idle()
            val list = (content.adapter as? HomeAdapter)?.let { adapter ->
                (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
            }.orEmpty()
            if (list.any { it is HomeItem.PosterStrip }) break
            Thread.sleep(50)
        }
        val root = activity.findViewById<View>(R.id.rootView)
        val homeNav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)
        val hero = activity.findViewById<View>(R.id.hero)
        val bar = activity.findViewById<View>(R.id.stickyBar)

        activity.applyHeroCollapse(0f)
        capture(root, "174-hero-rest.png")
        val fullHeight = hero.height
        println("HERO rest height=" + fullHeight + " bar=" + bar.visibility)
        assertEquals("at rest the hero is whole and the bar is away", View.GONE, bar.visibility)

        activity.applyHeroCollapse(0.5f)
        capture(root, "175-hero-half.png")
        println("HERO half height=" + hero.height + " alpha=" + hero.alpha + " bar=" + bar.visibility)

        activity.applyHeroCollapse(1f)
        capture(root, "176-hero-collapsed.png")
        println("HERO collapsed height=" + hero.height + " alpha=" + hero.alpha + " bar=" + bar.visibility)
        assertTrue("the hero gave up its room", hero.height < fullHeight / 2)
        assertEquals("the bar stays while the hero is gone", View.VISIBLE, bar.visibility)

        activity.applyHeroCollapse(0f)
        assertEquals("and it comes back on the way up", View.GONE, bar.visibility)
        assertEquals("the hero is whole again", fullHeight, hero.layoutParams.height)

        // The path he complained about: scroll all the way down, then all the way back to the top.
        val restAlpha = hero.alpha
        val restTranslation = hero.translationY
        activity.heroScrolled(4000)
        assertEquals("down: the bar is there", View.VISIBLE, bar.visibility)
        assertTrue("down: the hero gave its room", hero.height < fullHeight / 2)
        activity.heroScrolled(-4000)
        activity.heroSettled(atTop = true)
        capture(root, "183-hero-back-at-top.png")
        println("HERO backAtTop height=" + hero.height + " alpha=" + hero.alpha +
            " translation=" + hero.translationY + " bar=" + bar.visibility)
        assertEquals("up: the hero is whole again", fullHeight, hero.height)
        assertEquals("up: its drawing is back", restAlpha, hero.alpha, 0.001f)
        assertEquals("up: it is not moved", restTranslation, hero.translationY, 0.001f)
        assertEquals("up: the bar is gone", View.GONE, bar.visibility)

        // The Series tab, where the list can run out before the collapse distance is reached: the
        // hero still has to end with no room at all, and the content flush under the bar.
        homeNav.selectedItemId = R.id.tab_series
        repeat(20) { idle(); Thread.sleep(30) }
        activity.heroScrolled(4000)
        activity.heroSettled(atTop = false, atBottom = true)
        capture(root, "184-series-collapsed.png")
        println("HERO seriesCollapsed height=" + hero.layoutParams.height + " bar=" + bar.visibility)
        assertEquals("series: the hero keeps no room", 0, hero.layoutParams.height)
        assertEquals("series: the bar holds the top", View.VISIBLE, bar.visibility)

        activity.heroScrolled(-4000)
        activity.heroSettled(atTop = true)
        capture(root, "185-series-back-at-top.png")
        println("HERO seriesBack height=" + hero.layoutParams.height + " alpha=" + hero.alpha +
            " bar=" + bar.visibility)
        assertEquals("series: back to the rest state", fullHeight, hero.layoutParams.height)
        assertEquals("series: the bar is gone again", View.GONE, bar.visibility)
    }
}
