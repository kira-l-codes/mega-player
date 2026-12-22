package com.kiralcodes.megaplayer

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.PosterSnapshot
import com.kiralcodes.megaplayer.data.TrendRowSnapshot
import com.kiralcodes.megaplayer.data.TrendRowStore
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The Trending Now section follows the tab it is on: shows on Series, films on Movies. One chart,
 * read once, filtered where it is drawn.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class TrendingTabTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private lateinit var account: Account

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val accounts = AccountStore(context)
        account = Account(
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

        // A catalogue, so the tab renders its rows instead of an empty state.
        val catalogue = CatalogueStore(context)
        val key = catalogue.accountKey(account.server, account.username)
        catalogue.save(
            key, "MOVIES",
            listOf(com.kiralcodes.megaplayer.data.Category("1", "Films")),
            (1..3).map { i ->
                CatalogueStore.Item(
                    id = "m$i", name = "Film $i", image = "", extra = null, categoryId = "1",
                    added = 1600000000L, container = "mp4", rating = 7.0, year = "2023",
                    genre = "Drama", plot = "Plot."
                )
            }
        )
        catalogue.save(
            key, "SERIES",
            listOf(com.kiralcodes.megaplayer.data.Category("2", "Shows")),
            (1..3).map { i ->
                CatalogueStore.Item(
                    id = "s$i", name = "Show $i", image = "", extra = null, categoryId = "2",
                    added = 1600000000L, container = "mp4", rating = 7.0, year = "2022",
                    genre = "Drama", plot = "Plot."
                )
            }
        )

        // A stored row with one film and one show in it, as the chart really comes: mixed.
        val film = PosterSnapshot(
            id = "m1", title = "A Film", image = null, subtitle = "2023", isSeries = false,
            categoryId = "1", added = null, rating = null, ext = "mp4", year = "2023",
            genre = null, plot = null, duration = null
        )
        val show = PosterSnapshot(
            id = "s1", title = "A Show", image = null, subtitle = "2022", isSeries = true,
            categoryId = "2", added = null, rating = null, ext = "mp4", year = "2022",
            genre = null, plot = null, duration = null
        )
        TrendRowStore(context, key).save(
            "en",
            mapOf("week" to TrendRowSnapshot(returned = 2, items = listOf(film, show)))
        )
    }

    private fun section(activity: MainActivity): List<HomeItem> {
        val adapter = activity.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.contentRecycler)
            .adapter as HomeAdapter
        return (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
    }

    @Test
    fun theSectionShowsFilmsOnMoviesAndShowsOnSeries() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)

        nav.selectedItemId = R.id.tab_movies
        repeat(30) { idle(); Thread.sleep(20) }
        val movies = section(activity)
        val movieHeader = movies.filterIsInstance<HomeItem.Header>()
            .any { it.title == activity.getString(R.string.trending_section) }
        val movieStrips = movies.filterIsInstance<HomeItem.PosterStrip>()
        println("TREND movies header=" + movieHeader + " strips=" + movieStrips.size +
            " kinds=" + movieStrips.flatMap { strip -> strip.items.map { it.isSeries } })
        assertTrue("the section is on the Movies tab", movieHeader)
        val filmCells = movieStrips.flatMap { it.items }
        assertTrue("the film is there", filmCells.any { !it.isSeries })
        assertTrue("and no show is on the Movies tab", filmCells.none { it.isSeries })

        nav.selectedItemId = R.id.tab_series
        repeat(30) { idle(); Thread.sleep(20) }
        val series = section(activity)
        val seriesHeader = series.filterIsInstance<HomeItem.Header>()
            .any { it.title == activity.getString(R.string.trending_section) }
        val seriesStrips = series.filterIsInstance<HomeItem.PosterStrip>()
        println("TREND series header=" + seriesHeader + " strips=" + seriesStrips.size +
            " kinds=" + seriesStrips.flatMap { strip -> strip.items.map { it.isSeries } })
        assertTrue("the section is on the Series tab too", seriesHeader)
        val showCells = seriesStrips.flatMap { it.items }
        assertTrue("the show is there", showCells.any { it.isSeries })
        assertTrue("and no film is on the Series tab", showCells.none { !it.isSeries })
    }
}
