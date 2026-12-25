package com.kiralcodes.megaplayer

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.Download
import com.kiralcodes.megaplayer.data.DownloadState
import com.kiralcodes.megaplayer.data.DownloadStore
import com.kiralcodes.megaplayer.ui.DownloadsActivity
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
 * The shape of the Downloads screen: what is moving sits above what is here, a show is one row with
 * its episodes under it, and the headings carry the totals.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DownloadsLayoutTest {

    private lateinit var context: Context
    private lateinit var store: DownloadStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val url = "http://panel.invalid/"
        val id = AccountStore.idFor(url, "kira")
        val accounts = AccountStore(context)
        accounts.save(Account(id, url, "kira", "secret", "kira", null, System.currentTimeMillis()))
        accounts.setActive(id)
        store = DownloadStore(context, id)
        store.all().forEach { store.remove(it.key) }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun episode(id: String, subtitle: String, state: DownloadState, bytes: Long = 700_000_000L) =
        Download(
            key = "episode:$id", kind = "episode", id = id, title = "Northern Lights",
            subtitle = subtitle, image = null,
            url = "http://panel.invalid/series/kira/secret/$id.mp4", ext = "mp4",
            seriesId = "77", bytes = bytes, total = bytes, state = state
        )

    private fun film(id: String, title: String) = Download(
        key = "movie:$id", kind = "movie", id = id, title = title, subtitle = "2021",
        image = null, url = "http://panel.invalid/movie/kira/secret/$id.mp4", ext = "mp4",
        bytes = 1_400_000_000L, total = 1_400_000_000L, state = DownloadState.DONE
    )

    private var activity: DownloadsActivity? = null

    private fun screen(): RecyclerView {
        val a = activity ?: Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
            .also { activity = it }
        idle()
        val list = a.findViewById<RecyclerView>(R.id.downloadRecycler)
        list.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY)
        )
        list.layout(0, 0, 720, 2000)
        idle()
        return list
    }

    private fun sections(list: RecyclerView): List<String> {
        val out = ArrayList<String>()
        for (i in 0 until list.childCount) {
            val title = list.getChildAt(i).findViewById<TextView>(R.id.sectionTitle) ?: continue
            out.add(title.text.toString())
        }
        return out
    }

    private fun rowTitles(list: RecyclerView): List<String> {
        val out = ArrayList<String>()
        for (i in 0 until list.childCount) {
            val title = list.getChildAt(i).findViewById<TextView>(R.id.title) ?: continue
            out.add(title.text.toString())
        }
        return out
    }

    @Test
    fun whatIsMovingComesFirstAndTheShowIsOneRow() {
        store.save(episode("501", "S1 E1 · First", DownloadState.DONE))
        store.save(episode("502", "S1 E2 · Second", DownloadState.DONE))
        store.save(episode("503", "S1 E3 · Third", DownloadState.RUNNING, bytes = 200_000_000L))
        store.save(film("11", "The Long Road"))
        com.kiralcodes.megaplayer.ui.DownloadService.alive = true

        val list = screen()
        assertEquals(
            "two headings, in-progress first",
            listOf("In progress", "Downloaded"),
            sections(list)
        )

        val titles = rowTitles(list)
        assertEquals("the running episode is the first row", "Northern Lights", titles.first())
        assertTrue("the film is listed too", titles.contains("The Long Road"))

        // The finished show is a single row, not one per episode.
        assertEquals(
            "the show appears once among the finished rows",
            1,
            titles.drop(1).count { it == "Northern Lights" }
        )
        var groupDetail = ""
        for (i in 0 until list.childCount) {
            val subtitle = list.getChildAt(i).findViewById<TextView>(R.id.subtitle) ?: continue
            if (subtitle.text.toString().contains("episodes")) groupDetail = subtitle.text.toString()
        }
        assertTrue("the show row counts its episodes: $groupDetail", groupDetail.startsWith("2 episodes"))
        com.kiralcodes.megaplayer.ui.DownloadService.alive = false
    }

    @Test
    fun aShowOpensToItsEpisodesAndClosesAgain() {
        store.save(episode("501", "S1 E1 · First", DownloadState.DONE))
        store.save(episode("502", "S1 E2 · Second", DownloadState.DONE))

        activity = null
        val list = screen()
        assertEquals("the show is one row while closed", listOf("Northern Lights"), rowTitles(list))

        // Tap the show row.
        for (i in 0 until list.childCount) {
            val title = list.getChildAt(i).findViewById<TextView>(R.id.title) ?: continue
            if (title.text.toString() == "Northern Lights") {
                list.getChildAt(i).performClick()
                break
            }
        }
        idle()
        val open = screen()
        val opened = rowTitles(open)
        assertEquals("the show row plus its two episodes", 3, opened.size)
        assertEquals("the show is named once", 1, opened.count { it == "Northern Lights" })
        assertTrue("each episode keeps its own line", opened.contains("S1 E1 · First"))
        assertTrue("each episode keeps its own line", opened.contains("S1 E2 · Second"))

        // And closes again on the same tap.
        for (i in 0 until open.childCount) {
            val title = open.getChildAt(i).findViewById<TextView>(R.id.title) ?: continue
            if (title.text.toString() == "Northern Lights") {
                open.getChildAt(i).performClick()
                break
            }
        }
        idle()
        assertEquals("closed back to one row", 1, rowTitles(screen()).size)
    }

    @Test
    fun anEmptyListSaysWhatToDo() {
        val activity = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        idle()
        val empty = activity.findViewById<TextView>(R.id.emptyText)
        assertEquals(View.VISIBLE, empty.visibility)
        assertTrue(empty.text.toString().contains("Download"))
        assertFalse(activity.findViewById<View>(R.id.downloadRecycler).isShown)
    }
}
