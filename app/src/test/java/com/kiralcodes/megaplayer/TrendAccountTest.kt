package com.kiralcodes.megaplayer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.TrendEntry
import com.kiralcodes.megaplayer.data.TrendSource
import com.kiralcodes.megaplayer.data.TrendStore
import com.kiralcodes.megaplayer.ui.PosterItem
import com.kiralcodes.megaplayer.ui.trendCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The chart belongs to nobody. What he sees is computed on the phone against the active account's
 * own catalogue, so a title that exists only in one account never appears in another's row.
 */
@RunWith(RobolectricTestRunner::class)
class TrendAccountTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun movie(id: String, title: String) = PosterItem(
        id = id,
        title = title,
        image = null,
        subtitle = "2020",
        isSeries = false,
        categoryId = "c"
    )

    private val chart = listOf(
        TrendEntry("Alpha Movie", 2020, null, isSeries = false),
        TrendEntry("Beta Movie", 2020, null, isSeries = false)
    )

    private val catalogueA = listOf(movie("1", "Alpha Movie (2020)"), movie("2", "Shared Film"))
    private val catalogueB = listOf(movie("9", "Beta Movie (2020)"), movie("10", "Shared Film"))

    @Test
    fun eachAccountOnlySeesItsOwnTitles() {
        val a = trendCards(chart, catalogueA).map { it.title }
        val b = trendCards(chart, catalogueB).map { it.title }
        assertEquals(listOf("Alpha Movie"), a)
        assertEquals(listOf("Beta Movie"), b)
        assertFalse(b.contains("Alpha Movie"))
        assertFalse(a.contains("Beta Movie"))
    }

    @Test
    fun theChartRequestCarriesNothingAboutHim() {
        val url = TrendSource.url(isSeries = false)
        assertTrue(url.startsWith("https://itunes.apple.com/"))
        assertFalse(url.contains("?"))
        listOf("username", "password", "account", "server", "user", "token").forEach {
            assertFalse("chart url must not carry $it", url.contains(it, ignoreCase = true))
        }
    }

    @Test
    fun theCachedChartOfOneAccountIsNotTheOthers() {
        val a = TrendStore(context, "account-a")
        val b = TrendStore(context, "account-b")
        a.save(isSeries = false, chart)
        assertEquals(2, a.entries(isSeries = false).size)
        assertTrue(b.entries(isSeries = false).isEmpty())
        assertTrue(b.isStale(isSeries = false))
    }
}
