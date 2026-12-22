package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.ui.MainActivity
import com.kiralcodes.megaplayer.ui.MovieDetailActivity
import com.kiralcodes.megaplayer.ui.SeriesDetailActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The floating bar: one capsule over the page, four labelled destinations with real tap targets, the
 * active state moving with the tap, the page keeping room for it so nothing hides behind it, and the
 * fade above it covering what passes under.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class NavBarTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun px(dp: Int) = (dp * 2f).toInt() // xhdpi

    @Before
    fun setUp() {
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
            key, "MOVIES",
            listOf(com.kiralcodes.megaplayer.data.Category("1", "Films")),
            (1..20).map { i ->
                CatalogueStore.Item(
                    id = "m$i", name = "Film $i (2023)", image = "", extra = null, categoryId = "1",
                    added = 1600000000L, container = "mp4", rating = 7.0, year = "2023",
                    genre = "Drama", plot = "Plot."
                )
            }
        )
        store.save(
            key, "SERIES",
            listOf(com.kiralcodes.megaplayer.data.Category("2", "Shows")),
            (1..20).map { i ->
                CatalogueStore.Item(
                    id = "s$i", name = "Show $i (2022)", image = "", extra = null, categoryId = "2",
                    added = 1600000000L, container = "mp4", rating = 7.0, year = "2022",
                    genre = "Drama", plot = "Plot."
                )
            }
        )
        store.save(
            key, "LIVE",
            listOf(com.kiralcodes.megaplayer.data.Category("3", "Channels")),
            (1..20).map { i ->
                CatalogueStore.Item(
                    id = "c$i", name = "Channel $i", image = "", extra = null, categoryId = "3",
                    added = 1600000000L, container = "m3u8", rating = null, year = null,
                    genre = null, plot = null
                )
            }
        )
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
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/nav/$name")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun theBarFloatsOverThePageWithRealTargetsAndRoomUnderIt() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        val root = activity.findViewById<View>(R.id.rootView)
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)
        val host = activity.findViewById<View>(R.id.navHost)
        val fade = activity.findViewById<View>(R.id.navFade)
        val list = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        capture(root, "194-nav-floating.png")

        println("NAV bar h=" + nav.height + " expected=" + px(64) + " host h=" + host.height +
            " listBottom=" + list.bottom + " hostTop=" + host.top +
            " listPaddingBottom=" + list.paddingBottom + " fadeH=" + fade.height)

        assertTrue("the capsule is at least the height the design asks for",
            nav.height >= px(64))
        assertTrue("the capsule is inset from the sides",
            nav.left >= px(16) - 2 && nav.right <= root.width - px(16) + 2)
        assertTrue("and it floats above the bottom edge", host.bottom - nav.bottom >= px(12) - 2)
        assertTrue("the page runs under it", list.bottom >= host.top)
        assertTrue("the page keeps room for it", list.paddingBottom >= nav.height)
        assertNotNull("there is a fade above it", fade.background)
        assertTrue("and it is deep enough to cover what passes under", fade.height >= px(20))

        val menu = nav.menu
        assertEquals("four destinations", 4, menu.size())
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val view = nav.findViewById<View>(item.itemId)
            assertNotNull("the item view exists", view)
            assertTrue("target " + item.title + " is at least 48 dp", view.height >= px(48))
            assertTrue("target " + item.title + " is wide enough", view.width >= px(48))
            assertTrue("it has a label", (item.title ?: "").isNotEmpty())
        }

        // Movies and Series are pages of this screen, so the selection moves to them.
        for (id in listOf(R.id.tab_movies, R.id.tab_series)) {
            nav.selectedItemId = id
            repeat(20) { idle(); Thread.sleep(10) }
            println("NAV selected=" + id + " nav=" + nav.selectedItemId)
            assertEquals("the tap selects the destination", id, nav.selectedItemId)
        }
        // Settings opens its own screen, so the bar stays where it was and the screen comes up.
        nav.selectedItemId = R.id.tab_settings
        repeat(10) { idle(); Thread.sleep(10) }
        val opened = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        println("NAV settings opened=" + (opened?.component?.className ?: "nothing"))
        assertNotNull("the Settings destination opens Settings", opened)
        assertTrue("and it is the Settings screen",
            opened.component?.className?.contains("SettingsActivity") == true)
        assertEquals("the bar keeps its selection when a screen opens over it",
            R.id.tab_series, nav.selectedItemId)

        // See All is the page that really scrolls, so the reselect is checked there.
        nav.selectedItemId = R.id.tab_live
        repeat(20) { idle(); Thread.sleep(10) }
        var openedSeeAll = false
        for (i in 0 until list.childCount) {
            val labels = ArrayList<android.widget.TextView>()
            fun walk(view: View) {
                if (view is android.widget.TextView) labels.add(view)
                if (view is android.view.ViewGroup) {
                    for (j in 0 until view.childCount) walk(view.getChildAt(j))
                }
            }
            walk(list.getChildAt(i))
            val seeAll = labels.firstOrNull { it.text?.toString() == "See All" }
            if (seeAll != null) { seeAll.performClick(); openedSeeAll = true; break }
        }
        repeat(20) { idle(); Thread.sleep(10) }
        println("NAV seeAll=" + openedSeeAll + " items=" + (list.adapter?.itemCount ?: -1))
        list.scrollBy(0, 600)
        repeat(5) { idle() }
        val before = list.computeVerticalScrollOffset()
        nav.selectedItemId = R.id.tab_live
        repeat(30) { idle(); Thread.sleep(10) }
        println("NAV reselect offset before=" + before + " after=" +
            list.computeVerticalScrollOffset())
        assertTrue("the page really scrolled before the reselect", before > 0)
        assertEquals("re-tapping the current tab returns to the top", 0,
            list.computeVerticalScrollOffset())
    }

    @Test
    fun theDetailsPagesKeepRoomForTheBar() {
        val series = Robolectric.buildActivity(
            SeriesDetailActivity::class.java,
            android.content.Intent(
                ApplicationProvider.getApplicationContext(),
                SeriesDetailActivity::class.java
            ).putExtra("series_id", "1").putExtra("series_name", "A Show")
        ).setup().get()
        idle()
        val seriesContent = series.findViewById<View>(R.id.detailContent)
        capture(series.findViewById(R.id.detailRoot), "195-series-nav-room.png")
        println("NAV series bottomPadding=" + seriesContent.paddingBottom)
        assertTrue("the series page keeps room for the bar",
            seriesContent.paddingBottom >= px(64 + 12))

        val movie = Robolectric.buildActivity(
            MovieDetailActivity::class.java,
            android.content.Intent(
                ApplicationProvider.getApplicationContext(),
                MovieDetailActivity::class.java
            ).putExtra("movie_id", "1").putExtra("movie_title", "A Film")
        ).setup().get()
        idle()
        val movieRoot = movie.findViewById<View>(R.id.detailRoot)
        println("NAV film bottomPadding=" + movieRoot.paddingBottom)
        assertTrue("the film page keeps room for the bar",
            movieRoot.paddingBottom >= px(64 + 12))
    }
}
