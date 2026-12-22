package com.kiralcodes.megaplayer

import android.os.Looper
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.PosterSnapshot
import com.kiralcodes.megaplayer.data.TrendRowSnapshot
import com.kiralcodes.megaplayer.data.TrendRowStore
import com.kiralcodes.megaplayer.data.TrendingReader
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import com.kiralcodes.megaplayer.ui.TREND_PROVIDERS
import com.kiralcodes.megaplayer.ui.TrendingActivity
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The cold start he complained about: the app opens, the section is there. The network is dead in
 * this test - every request is pointed at a closed port - so anything the section shows came off
 * the disk, and it came before any request could have answered.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class TrendColdStartTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private lateinit var key: String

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
        key = CatalogueStore(context).accountKey(account.server, account.username)

        // His catalogue, already on the phone: Home cannot draw without one.
        CatalogueStore(context).save(
            key,
            "MOVIES",
            listOf(com.kiralcodes.megaplayer.data.Category("1", "Movies")),
            (1..12).map { index ->
                CatalogueStore.Item(
                    id = "c$index",
                    name = "Catalogue Title $index (2023)",
                    image = "",
                    extra = null,
                    categoryId = "1",
                    added = 1600000000L,
                    container = "mp4",
                    rating = 6.5,
                    year = "2023",
                    genre = "Drama",
                    plot = ""
                )
            }
        )

        // The section as the last run left it on the disk.
        val provider = TREND_PROVIDERS.first()
        val posters = (1..5).map { index ->
            PosterSnapshot(
                id = "s$index",
                title = "Stored Title $index",
                image = "",
                subtitle = "2024 · Drama",
                isSeries = false,
                categoryId = "1",
                added = 1600000000L,
                rating = 7.0,
                ext = "mp4",
                year = "2024",
                genre = "Drama",
                plot = "",
                duration = null
            )
        }
        TrendRowStore(context, key).save(
            "en",
            mapOf(provider.key to TrendRowSnapshot(returned = 40, items = posters))
        )
        // Nothing can be read from the network: whatever the section shows, it already had.
        TrendingReader.endpoint = "http://127.0.0.1:1/"
    }

    @After
    fun tearDown() {
        TrendingReader.endpoint = com.kiralcodes.megaplayer.data.JustWatch.ENDPOINT
    }

    @Test
    fun homeShowsTheSectionFromTheDiskBeforeAnyRequest() {
        val started = System.currentTimeMillis()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val end = System.currentTimeMillis() + 20_000
        var strips = 0
        var note = ""
        while (System.currentTimeMillis() < end) {
            idle()
            val items = (content.adapter as? HomeAdapter)?.let { adapter ->
                (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
            }.orEmpty()
            strips = items.count { it is HomeItem.PosterStrip }
            note = items.filterIsInstance<HomeItem.Note>().firstOrNull()?.text.orEmpty()
            if (strips >= 1) break
            Thread.sleep(20)
        }
        println("COLD strips=" + strips + " in " + (System.currentTimeMillis() - started) + "ms note='" + note + "'")
        assertTrue("the section is there with the network dead", strips >= 1)
        assertTrue("and it is the stored row", note.contains("5 of 40"))
    }

    @Test
    fun theSectionScreenOpensOnTheSameStoredRow() {
        val activity = Robolectric.buildActivity(TrendingActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val end = System.currentTimeMillis() + 20_000
        var rows = 0
        while (System.currentTimeMillis() < end) {
            idle()
            rows = (content.adapter as? HomeAdapter)?.let { adapter ->
                (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
            }.orEmpty().count { it is HomeItem.PosterRow }
            if (rows >= 1) break
            Thread.sleep(20)
        }
        println("COLD sectionRows=" + rows)
        assertTrue("the section screen opened on the stored row", rows >= 1)
    }
}
