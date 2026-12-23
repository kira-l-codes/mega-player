package com.kiralcodes.megaplayer

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * The Live screen: one category at a time as a three-across grid, the picker beside the heading,
 * search that stays inside the category he is in, a heart that sticks, and a tile that plays.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class LiveGridTest {

    private lateinit var server: MockWebServer
    private lateinit var accountId: String
    private lateinit var context: Context

    private fun json(action: String): String = when (action) {
        "get_live_categories" ->
            """[{"category_id":"1","category_name":"Lebanon"},{"category_id":"2","category_name":"Sports"}]"""
        "get_vod_categories" -> """[]"""
        "get_series_categories" -> """[]"""
        "get_live_streams" -> {
            val body = StringBuilder("[")
            for (i in 1..20) {
                if (i > 1) body.append(',')
                body.append(
                    """{"num":$i,"name":"Channel $i HD","stream_id":$i,"stream_icon":"","category_id":"${(i % 2) + 1}","added":"${1_700_000_000 + i * 1000}"}"""
                )
            }
            body.append(']').toString()
        }

        "get_vod_streams" -> "[]"
        "get_series" -> "[]"
        else -> "{}"
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                return MockResponse().setBody(json(action))
            }
        }
        server.start()
        context = ApplicationProvider.getApplicationContext()
        CatalogueStore(context).clear()
        val url = server.url("/").toString()
        accountId = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(
            Account(accountId, url, "kira", "secret", "kira", null, System.currentTimeMillis())
        )
        accounts.setActive(accountId)
        UserDataStore(context, accountId).clear()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun layout(view: View, width: Int = 720, height: Int = 1600) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        idle()
    }

    private fun items(activity: MainActivity): List<HomeItem> {
        val recycler = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val adapter = recycler.adapter as HomeAdapter
        return (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
    }

    private fun live(activity: MainActivity): MainActivity {
        layout(activity.findViewById(R.id.rootView))
        val end = System.currentTimeMillis() + 25_000
        while (System.currentTimeMillis() < end) {
            idle()
            if (items(activity).any { it is HomeItem.ChannelTile }) break
            Thread.sleep(20)
        }
        layout(activity.findViewById<RecyclerView>(R.id.contentRecycler))
        return activity
    }

    private fun tiles(activity: MainActivity): List<HomeItem.ChannelTile> =
        items(activity).filterIsInstance<HomeItem.ChannelTile>()

    /** "Channel 7 HD" is channel 7, so a test can say which category a tile belongs to. */
    private fun numberOf(name: String): Int =
        name.removePrefix("Channel ").substringBefore(' ').toIntOrNull() ?: 0

    /** The laid-out view of the first item of a kind, so a control can actually be tapped. */
    private fun viewOf(activity: MainActivity, match: (HomeItem) -> Boolean): View? {
        val recycler = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val position = items(activity).indexOfFirst(match)
        if (position < 0) return null
        recycler.scrollToPosition(position)
        layout(recycler)
        return recycler.findViewHolderForAdapterPosition(position)?.itemView
    }

    @Test
    fun liveShowsOneCategoryAsAThreeAcrossGrid() {
        UserDataStore(context, accountId).touch(
            com.kiralcodes.megaplayer.data.Recent(
                key = "live:2",
                type = "live",
                id = "2",
                title = "Channel 2 HD",
                subtitle = null,
                image = null,
                ext = "m3u8",
                positionMs = 0L,
                durationMs = 0L,
                updatedAt = System.currentTimeMillis()
            )
        )
        val activity = live(Robolectric.buildActivity(MainActivity::class.java).setup().get())

        val shown = items(activity)
        assertTrue("the hero still leads", shown.firstOrNull() is HomeItem.Hero)
        val bars = shown.filterIsInstance<HomeItem.LiveBar>()
        assertEquals("one heading with one picker, not a row per category", 1, bars.size)
        assertEquals("Lebanon", bars[0].categoryName)

        val tiles = tiles(activity)
        assertEquals("the first category's channels only", 10, tiles.size)
        assertTrue(
            "every tile is a channel of the category on screen",
            tiles.all { numberOf(it.channel.name) % 2 == 0 }
        )
        val manager = activity.findViewById<RecyclerView>(R.id.contentRecycler).layoutManager
        assertTrue("the channels are a grid", manager is GridLayoutManager)
        assertEquals("three to a row", 3, (manager as GridLayoutManager).spanCount)

        // The heading sits above the grid, under the rows he already had.
        val headingAt = shown.indexOfFirst { it is HomeItem.LiveBar }
        val firstTileAt = shown.indexOfFirst { it is HomeItem.ChannelTile }
        assertTrue("the heading comes before the grid", headingAt in 0 until firstTileAt)
        val watchedAt = shown.indexOfFirst {
            it is HomeItem.Header && it.title == activity.getString(R.string.pin_watched)
        }
        assertTrue("recently watched is above the heading", watchedAt in 0 until headingAt)
    }

    @Test
    fun thePickerSwitchesCategoryAndKeepsEachPlace() {
        val activity = live(Robolectric.buildActivity(MainActivity::class.java).setup().get())
        val recycler = activity.findViewById<RecyclerView>(R.id.contentRecycler)

        // Read a few channels into the first category, then leave it.
        layout(recycler, 720, 620)
        recycler.scrollToPosition(4)
        layout(recycler, 720, 620)
        val left = (recycler.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
        assertTrue("scrolled into the grid", left > 0)

        val picker = viewOf(activity, { it is HomeItem.LiveBar })?.findViewById<View>(R.id.liveCategory)
        assertTrue("no category picker on the heading", picker != null)
        layout(recycler, 720, 620)
        recycler.scrollToPosition(4)
        layout(recycler, 720, 620)
        picker!!.performClick()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
        assertTrue("no category list", dialog != null && dialog.isShowing)
        dialog!!.listView.performItemClick(null, 1, 1)
        idle()
        layout(recycler, 720, 620)

        val second = tiles(activity)
        assertEquals("the other category's channels", 10, second.size)
        assertTrue(
            "the grid changed with the picker",
            second.all { numberOf(it.channel.name) % 2 == 1 }
        )
        assertEquals(
            "the heading names the category on screen",
            "Sports",
            items(activity).filterIsInstance<HomeItem.LiveBar>()[0].categoryName
        )

        // Back to the first one: it is where he left it, not at the top.
        val picker2 = viewOf(activity, { it is HomeItem.LiveBar })?.findViewById<View>(R.id.liveCategory)
        picker2!!.performClick()
        idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 0, 0)
        idle()
        layout(recycler, 720, 620)
        assertEquals("Lebanon again", 10, tiles(activity).size)
        val back = (recycler.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
        assertTrue("the first category kept its place", back > 0)
    }

    @Test
    fun searchStaysInsideTheCategory() {
        val activity = live(Robolectric.buildActivity(MainActivity::class.java).setup().get())

        // Search from the heading, the way a thumb would.
        val search = viewOf(activity, { it is HomeItem.LiveBar })?.findViewById<View>(R.id.liveSearch)
        assertTrue("no search control on the heading", search != null)
        search!!.performClick()
        idle()

        // Channel 3 is in Sports, which is not the category on screen.
        activity.findViewById<EditText>(R.id.searchField).setText("Channel 3 HD")
        idle()
        val shown = items(activity)
        assertTrue(
            "a channel from another category is not offered",
            shown.filterIsInstance<HomeItem.ChannelTile>()
                .none { it.channel.name == "Channel 3 HD" } &&
                shown.filterIsInstance<HomeItem.ChannelLine>()
                    .none { it.channel.name == "Channel 3 HD" }
        )
        assertTrue(
            "and no Channels heading when nothing in this category matches",
            shown.filterIsInstance<HomeItem.Header>()
                .none { it.title == activity.getString(R.string.search_channels) }
        )

        // A channel of the category on screen is still found.
        activity.findViewById<EditText>(R.id.searchField).setText("Channel 2 HD")
        idle()
        assertTrue(
            "the category's own channel is found",
            items(activity).filterIsInstance<HomeItem.ChannelLine>()
                .any { it.channel.name == "Channel 2 HD" }
        )
    }

    @Test
    fun theHeartTogglesAndSurvivesARestart() {
        val activity = live(Robolectric.buildActivity(MainActivity::class.java).setup().get())
        val first = tiles(activity).first()
        assertFalse("nothing is a favourite to start with", first.favourite)

        val heart = viewOf(activity, { it is HomeItem.ChannelTile })
            ?.findViewById<View>(R.id.tileHeart)
        assertTrue("no heart on the tile", heart != null)
        heart!!.performClick()
        idle()

        assertTrue(
            "the heart writes the same store the rows use",
            UserDataStore(context, accountId).isFavourite("live:" + first.channel.id)
        )
        assertTrue("and the tile shows it", tiles(activity).first().favourite)

        // A restart reads it back from the store, not from memory.
        val again = live(Robolectric.buildActivity(MainActivity::class.java).setup().get())
        assertTrue("the heart survived the restart", tiles(again).first().favourite)
    }

    @Test
    fun aTileOpensTheChannel() {
        val activity = live(Robolectric.buildActivity(MainActivity::class.java).setup().get())
        val body = viewOf(activity, { it is HomeItem.ChannelTile })?.findViewById<View>(R.id.tileBody)
        assertTrue("no tile to tap", body != null)
        body!!.performClick()
        idle()
        val next = shadowOf(activity).nextStartedActivity
        assertEquals(
            "com.kiralcodes.megaplayer.ui.PlayerActivity",
            next?.component?.className
        )
    }
}
