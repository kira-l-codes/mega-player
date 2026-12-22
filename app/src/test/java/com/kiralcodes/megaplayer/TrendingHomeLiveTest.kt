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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Home on live data with a catalogue the size of his: does the hero draw, does the section draw. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ar-rSA-ldrtl-w360dp-h800dp-xhdpi")
class TrendingHomeLiveTest {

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

    @Test
    fun homeDrawsItsHeroAndTheSectionOnLiveLists() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val live = runBlocking {
            TREND_PROVIDERS.flatMap { provider ->
                TrendingReader.read(provider, "ar").getOrThrow().take(8)
            }.distinctBy { it.title }
        }
        println("LIVE liveTitles=" + live.size)
        val store = CatalogueStore(context)
        val account = AccountStore(context).active()!!
        val key = store.accountKey(account.server, account.username)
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
        // The rest of a real catalogue: a few thousand titles the lists do not carry.
        for (i in 1..6000) {
            items.add(
                CatalogueStore.Item(
                    id = "f$i",
                    name = "Fillum $i (200${
                        (i % 9) + 1
                    })",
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
            key,
            "MOVIES",
            listOf(
                com.kiralcodes.megaplayer.data.Category("1", "أفلام"),
                com.kiralcodes.megaplayer.data.Category("2", "أخرى")
            ),
            items
        )
        val started = System.currentTimeMillis()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        val end = System.currentTimeMillis() + 40_000
        var headers = 0
        while (System.currentTimeMillis() < end) {
            idle()
            val list = (content.adapter as? HomeAdapter)?.let { adapter ->
                (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
            }.orEmpty()
            headers = list.count { it is HomeItem.PosterStrip }
            if (headers >= 8) break
            Thread.sleep(50)
        }
        println("LIVE strips=" + headers + " after " + (System.currentTimeMillis() - started) + "ms")
        val heroTitle = activity.findViewById<android.widget.TextView>(R.id.headerTitle)
        println("LIVE hero='" + heroTitle.text + "'")
        assertTrue("the section drew on Home", headers >= 1)
        assertTrue("the hero has a title", heroTitle.text.isNotBlank())
        val root = activity.findViewById<View>(R.id.rootView)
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
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/player015/171-home-live-ar.png")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
