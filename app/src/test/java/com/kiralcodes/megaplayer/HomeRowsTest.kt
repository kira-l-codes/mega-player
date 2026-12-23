package com.kiralcodes.megaplayer

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Recent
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

/**
 * The home rows on the browse screen: their order, the resume bar, See All opening the full list,
 * search inside the current category, and two accounts never reading each other's data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HomeRowsTest {

    private lateinit var server: MockWebServer
    private lateinit var accountId: String

    private fun json(action: String): String = when (action) {
        "get_live_categories" -> """[{"category_id":"1","category_name":"Lebanon"},{"category_id":"2","category_name":"Sports"}]"""
        "get_vod_categories" -> """[{"category_id":"10","category_name":"Cinema"},{"category_id":"11","category_name":"Drama"}]"""
        "get_series_categories" -> """[{"category_id":"20","category_name":"Drama"}]"""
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

        "get_vod_streams" -> {
            val body = StringBuilder("[")
            for (i in 1..30) {
                if (i > 1) body.append(',')
                body.append(
                    """{"num":$i,"name":"Movie $i","stream_id":$i,"stream_icon":"","rating":"${5 + (i % 5)}.5","added":"${1_700_000_000 + i * 1000}","category_id":"10","container_extension":"mp4","year":"2020"}"""
                )
            }
            body.append(']').toString()
        }

        "get_series" -> {
            val body = StringBuilder("[")
            for (i in 1..12) {
                if (i > 1) body.append(',')
                body.append(
                    """{"num":$i,"name":"Series $i","series_id":$i,"cover":"","genre":"Drama","releaseDate":"2019-01-01","rating":"${6 + (i % 4)}.0","last_modified":"${1_700_000_000 + i * 1000}","category_id":"20"}"""
                )
            }
            body.append(']').toString()
        }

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
        val context: Context = ApplicationProvider.getApplicationContext()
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

    private fun waitFor(what: String, timeoutMs: Long = 25_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            idle()
            if (condition()) return
            Thread.sleep(20)
        }
        fail("timed out waiting for $what")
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
        val adapter = recycler.adapter as? HomeAdapter ?: return emptyList()
        return (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
    }

    private fun seedResume(context: Context, id: String, title: String, position: Long, duration: Long) {
        UserDataStore(context, accountId).touch(
            Recent(
                key = "movie:$id",
                type = "movie",
                id = id,
                title = title,
                subtitle = null,
                image = null,
                ext = "mp4",
                positionMs = position,
                durationMs = duration,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    @Test
    fun homeRowsComeInOrderWithTheSectionUnderneath() {
        val context: Context = ApplicationProvider.getApplicationContext()
        seedResume(context, "3", "Movie 3", 900_000L, 3_600_000L)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        layout(activity.findViewById(R.id.rootView))
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("movies") { items(activity).any { it is HomeItem.PosterCell } }
        idle()

        val headers = items(activity).filterIsInstance<HomeItem.Header>().map { it.title }
        assertEquals(
            listOf("Continue watching", "Recently added", "Top rated", "Movies"),
            headers
        )

        val resume = items(activity).filterIsInstance<HomeItem.Resumes>().first()
        assertEquals(1, resume.items.size)
        assertEquals("Movie 3", resume.items[0].title)
        assertTrue("bar shows the saved fraction", resume.items[0].progress in 0.24f..0.26f)
        assertTrue(resume.items[0].showProgress)
        assertEquals(900_000L, UserDataStore(context, accountId).position("movie:3"))

        val top = items(activity).filterIsInstance<HomeItem.PosterRow>().last()
        val ratings = top.items.mapNotNull { it.rating }
        assertEquals(ratings.sortedDescending(), ratings)
    }

    @Test
    fun seeAllOpensTheFullList() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        layout(activity.findViewById(R.id.rootView))
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("movies") { items(activity).any { it is HomeItem.PosterCell } }

        val recycler = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        layout(recycler)
        val position = items(activity).indexOfFirst {
            it is HomeItem.Header && it.seeAllKey == "recent"
        }
        assertTrue("no Recently added header", position >= 0)
        val row = recycler.findViewHolderForAdapterPosition(position)?.itemView
        assertTrue("header not laid out", row != null)
        row!!.findViewById<TextView>(R.id.seeAll).performClick()
        idle()

        val after = items(activity)
        assertTrue(after.first() is HomeItem.Back)
        val cells = after.filterIsInstance<HomeItem.PosterCell>()
        assertEquals("See All shows the whole row, not the capped one", 30, cells.size)
    }

    @Test
    fun searchFindsMatchesInEveryKind() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        layout(activity.findViewById(R.id.rootView))
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("movies") { items(activity).any { it is HomeItem.PosterCell } }

        activity.findViewById<EditText>(R.id.searchField).setText("Movie 7")
        idle()
        val shown = items(activity)
        // One search covers the channels, the movies and the series, each under its own heading,
        // so a name is never missed because it sat in another tab.
        assertTrue("the matching kind gets its heading", shown.any { it is HomeItem.Header })
        val cells = shown.filterIsInstance<HomeItem.PosterCell>()
        assertTrue(cells.isNotEmpty())
        assertTrue(cells.all { it.poster.title.contains("Movie 7") })
        assertTrue(
            "nothing that does not match is listed",
            shown.filterIsInstance<HomeItem.ChannelLine>()
                .all { it.channel.name.contains("Movie 7") }
        )
        // A kind with no match gets no heading either: the section only exists when it has rows.
        assertTrue(
            "no Channels heading when no channel matches",
            shown.filterIsInstance<HomeItem.Header>().none { it.title == "Channels" }
        )
    }

    @Test
    fun aFinishedTitleDropsOutOfContinueWatching() {
        val context: Context = ApplicationProvider.getApplicationContext()
        seedResume(context, "5", "Movie 5", 3_550_000L, 3_600_000L)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        layout(activity.findViewById(R.id.rootView))
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.tab_movies
        waitFor("movies") { items(activity).any { it is HomeItem.PosterCell } }
        idle()
        val headers = items(activity).filterIsInstance<HomeItem.Header>().map { it.title }
        assertFalse(headers.contains("Continue watching"))
    }

    @Test
    fun profileMenuOpensTheAccountsScreen() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        layout(activity.findViewById(R.id.rootView))
        waitFor("channels") {
            items(activity).any { it is HomeItem.ChannelLine || it is HomeItem.ChannelTile }
        }

        activity.findViewById<View>(R.id.accountChip).performClick()
        idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue("no profile sheet", dialog != null && dialog.isShowing)
        val manage = dialog.findViewById<View>(R.id.rowManage)
        assertTrue("the menu as drawn is missing its rows", manage != null)
        assertTrue(dialog.findViewById<View>(R.id.rowSwitch) != null)
        assertTrue(dialog.findViewById<View>(R.id.rowRefresh) != null)
        assertTrue(dialog.findViewById<View>(R.id.rowSettings) != null)

        manage.performClick()
        idle()
        val next = shadowOf(activity).nextStartedActivity
        assertEquals("com.kiralcodes.megaplayer.ui.AccountsActivity", next?.component?.className)
    }

    @Test
    fun twoAccountsKeepTheirOwnLists() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val first = UserDataStore(context, "account-one")
        val second = UserDataStore(context, "account-two")
        first.clear()
        second.clear()

        first.toggleFavourite("movie:1")
        seedResumeFor(first, "1")

        assertTrue(first.isFavourite("movie:1"))
        assertFalse(second.isFavourite("movie:1"))
        assertEquals(1, first.recents().size)
        assertEquals(0, second.recents().size)
        assertEquals(1_200_000L, first.position("movie:1"))
        assertEquals(0L, second.position("movie:1"))

        val accounts = AccountStore(context)
        assertEquals(accountId, accounts.active()?.id)
    }

    private fun seedResumeFor(store: UserDataStore, id: String) {
        store.touch(
            Recent(
                key = "movie:$id",
                type = "movie",
                id = id,
                title = "Movie $id",
                subtitle = null,
                image = null,
                ext = "mp4",
                positionMs = 1_200_000L,
                durationMs = 3_600_000L,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}
