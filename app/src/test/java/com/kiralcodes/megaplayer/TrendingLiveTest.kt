package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.JustWatch
import com.kiralcodes.megaplayer.data.TrendingReader
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.TREND_PROVIDERS
import com.kiralcodes.megaplayer.ui.TrendingActivity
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

/** The section screen on the live lists, at their real size: the phone's own conditions. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class TrendingLiveTest {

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
    fun theSectionOpensOnTheLiveLists() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val shelf = runBlocking {
            TREND_PROVIDERS.flatMap { provider ->
                TrendingReader.read(provider, "en").getOrThrow().take(6)
            }.distinctBy { it.title }
        }
        println("LIVE shelf=" + shelf.size)
        val store = CatalogueStore(context)
        val account = AccountStore(context).active()!!
        store.save(
            store.accountKey(account.server, account.username),
            "MOVIES",
            listOf(com.kiralcodes.megaplayer.data.Category("1", "Movies")),
            shelf.mapIndexed { index, title ->
                CatalogueStore.Item(
                    id = "${index + 1}",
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
            }
        )
        val activity = Robolectric.buildActivity(TrendingActivity::class.java).setup().get()
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val end = System.currentTimeMillis() + 30_000
        var rows = 0
        while (System.currentTimeMillis() < end) {
            idle()
            val items = (content.adapter as? HomeAdapter)?.let { adapter ->
                (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
            }.orEmpty()
            rows = items.count { it is HomeItem.PosterRow }
            if (rows >= 8) break
            Thread.sleep(50)
        }
        println("LIVE rows=" + rows)
        assertTrue("the section opened on live lists", rows >= 1)
        val root = activity.findViewById<View>(R.id.trendingRoot)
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
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/player015/170-trending-live.png")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
