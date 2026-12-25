package com.kiralcodes.megaplayer

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.ui.Bidi
import com.kiralcodes.megaplayer.ui.DownloadsActivity
import com.kiralcodes.megaplayer.ui.MainActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The four things he saw on 0.14.24: a show that says "1 episode", a Latin phrase that cannot be
 * split around the Arabic beside it, an expanded row that names its episode instead of the show
 * again, no sort control on Home, and a hero that still shows something when a title has no wide
 * artwork.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class FixesTest {

    private lateinit var context: Context
    private lateinit var store: DownloadStore
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.requestUrl?.queryParameter("action").orEmpty()
                val poster = server.url("/images/poster.jpg").toString()
                return when (action) {
                    // One film with a poster and no wide artwork at all: the hero has to fall back.
                    "get_vod_streams" -> MockResponse().setBody(
                        "[{\"num\":1,\"name\":\"Only A Poster\",\"stream_id\":1," +
                            "\"stream_icon\":\"" + poster + "\",\"rating\":\"7.0\"," +
                            "\"added\":\"1700000000\",\"category_id\":\"10\"," +
                            "\"container_extension\":\"mp4\",\"year\":\"2021\"}]"
                    )

                    "get_vod_categories" -> MockResponse().setBody(
                        "[{\"category_id\":\"10\",\"category_name\":\"Cinema\"}]"
                    )

                    else -> MockResponse().setBody("[]")
                }
            }
        }
        server.start()
        context = ApplicationProvider.getApplicationContext()
        val url = server.url("/").toString()
        val id = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(Account(id, url, "kira", "secret", "kira", null, System.currentTimeMillis()))
        accounts.setActive(id)
        CatalogueStore(context).clear()
        store = DownloadStore(context, id)
        store.all().forEach { store.remove(it.key) }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun episode(id: String, subtitle: String, state: DownloadState) = Download(
        key = "episode:$id", kind = "episode", id = id, title = "Northern Lights",
        subtitle = subtitle, image = null,
        url = "http://panel.invalid/series/kira/secret/$id.mp4", ext = "mp4",
        seriesId = "77", bytes = 740_000_000L, total = 740_000_000L, state = state
    )

    @Test
    fun oneEpisodeIsSingular() {
        store.save(episode("501", "S1 E1 · First Light", DownloadState.DONE))
        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val list = activity.findViewById<RecyclerView>(R.id.downloadRecycler)
        list.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 720, 1600)
        idle()
        var detail = ""
        for (i in 0 until list.childCount) {
            val subtitle = list.getChildAt(i).findViewById<TextView>(R.id.subtitle) ?: continue
            if (subtitle.text.toString().contains("episode")) detail = subtitle.text.toString()
        }
        assertTrue("one episode is not '1 episodes': $detail", detail.startsWith("1 episode"))
        assertFalse("and it is not plural", detail.startsWith("1 episodes"))
    }

    @Test
    fun aLatinPhraseIsNotSplitAroundTheArabic() {
        val mixed = "Quraan for kids - القرأن الكريم للاطفال"
        val view = TextView(context)
        view.text = mixed
        view.applyBidiForTest()
        val shown = view.text.toString()
        // The Latin run is isolated, and its own spaces are non-breaking, so a line break can only
        // fall before or after the phrase.
        assertTrue("the Latin phrase is isolated", shown.contains('\u2066'))
        assertTrue("its spaces cannot break", shown.contains('\u00A0'))
        assertFalse("no plain space inside the phrase", shown.contains("for kids"))
        assertTrue("the Arabic is untouched", shown.contains("القرأن الكريم للاطفال"))
        assertEquals(View.TEXT_DIRECTION_RTL, view.textDirection)
    }

    @Test
    fun anExpandedRowNamesItsEpisodeNotTheShowAgain() {
        store.save(episode("501", "S1 E1 · First Light", DownloadState.DONE))
        store.save(episode("502", "S1 E2 · The Crossing", DownloadState.DONE))
        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val list = activity.findViewById<RecyclerView>(R.id.downloadRecycler)
        list.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 720, 1600)
        idle()
        // Open the show.
        for (i in 0 until list.childCount) {
            val title = list.getChildAt(i).findViewById<TextView>(R.id.title) ?: continue
            if (title.text.toString() == "Northern Lights") {
                list.getChildAt(i).performClick()
                break
            }
        }
        idle()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 720, 1600)
        idle()
        val titles = ArrayList<String>()
        for (i in 0 until list.childCount) {
            list.getChildAt(i).findViewById<TextView>(R.id.title)?.text?.toString()?.let { titles.add(it) }
        }
        assertEquals("the show row, then each episode by its own line", 3, titles.size)
        assertTrue("episode one is named: $titles", titles.contains("S1 E1 · First Light"))
        assertTrue("episode two is named: $titles", titles.contains("S1 E2 · The Crossing"))
        assertEquals("the show is named once", 1, titles.count { it == "Northern Lights" })
    }

    @Test
    fun homeCarriesNoSortControl() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        val sort = activity.findViewById<View>(R.id.sortButton)
        assertTrue("the sort control exists", sort != null)
        assertEquals("and it is not on Home", View.GONE, sort.visibility)
    }

    @Test
    fun theHeroFallsBackToThePoster() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
        val poster = com.kiralcodes.megaplayer.ui.PosterItem(
            id = "1", title = "Only A Poster", image = "http://panel.invalid/p.jpg",
            subtitle = null, isSeries = false, categoryId = "10"
        )
        val fromPoster = MainActivity.Featured(
            title = "Only A Poster", meta = "", image = null, isLive = false,
            channel = null, poster = poster
        )
        assertEquals(
            "the poster stands in for the missing wide artwork",
            "http://panel.invalid/p.jpg",
            activity.heroArtFor(fromPoster)
        )
        val withArt = fromPoster.copy(image = "http://panel.invalid/wide.jpg")
        assertEquals("http://panel.invalid/wide.jpg", activity.heroArtFor(withArt))
        val bare = fromPoster.copy(poster = null)
        assertEquals(null, activity.heroArtFor(bare))
    }

}

/** The title rule, called the way the screens call it. */
private fun TextView.applyBidiForTest() {
    val mixed = Bidi.arabicLetters(text) > 0 && Bidi.latinLetters(text) > 0
    textDirection = if (Bidi.isRtl(text)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    if (mixed) text = Bidi.isolateLatin(text)
}
