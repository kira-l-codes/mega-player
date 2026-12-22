package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.data.TrendEntry
import com.kiralcodes.megaplayer.ui.PosterItem
import com.kiralcodes.megaplayer.ui.cleanTitle
import com.kiralcodes.megaplayer.ui.trendCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The chart only ever shows what his catalogue holds, and the match survives the panel's names. */
class TrendTest {

    private fun movie(id: String, title: String, year: String? = null, category: String = "c1") =
        PosterItem(
            id = id,
            title = title,
            image = null,
            subtitle = year,
            isSeries = false,
            categoryId = category
        )

    /** The catalogue from the picture he sent: one chart title, several entries that answer to it. */
    private val shelterCatalogue = listOf(
        movie("1", "Shelter (2026)", "2026", "box"),
        movie("2", "Take Shelter", "2011", "english"),
        movie("3", "Gimme Shelter", "2013", "drama"),
        movie("4", "Shelter in Place 2021", "2021", "horror"),
        movie("5", "Shelter in Place SD", null, "horror"),
        movie("6", "The Rainmaker", "1997", "drama")
    )

    @Test
    fun aDecoratedPanelNameCleansToTheNameOnTheChart() {
        assertEquals("breaking bad", cleanTitle("Breaking Bad ( عائلي )"))
        assertEquals("the rainmaker", cleanTitle("The Rainmaker 1997 1080p BluRay"))
        assertEquals("shelter in place", cleanTitle("Shelter in Place SD"))
        assertEquals("harem", cleanTitle("Harem - مترجم"))
    }

    @Test
    fun oneChartTitleFindsEveryEntryThatAnswersToIt() {
        val chart = listOf(TrendEntry("Shelter", 2026, null, isSeries = false))
        val cards = trendCards(chart, shelterCatalogue)
        assertEquals(1, cards.size)
        val names = cards[0].matches.map { it.title }
        assertEquals("Shelter (2026)", names.first())
        assertTrue(names.contains("Take Shelter"))
        assertTrue(names.contains("Gimme Shelter"))
        assertTrue(names.contains("Shelter in Place 2021"))
        assertEquals(5, names.size)
    }

    @Test
    fun aTitleHeDoesNotHaveIsNeverShown() {
        val chart = listOf(
            TrendEntry("A Film He Has", 2020, null, isSeries = false),
            TrendEntry("A Film He Does Not Have", 2024, null, isSeries = false)
        )
        val cards = trendCards(chart, listOf(movie("1", "A Film He Has (2020)")))
        assertEquals(1, cards.size)
        assertEquals("A Film He Has", cards[0].title)
    }

    @Test
    fun theYearDecidesWhichEntryComesFirst() {
        val chart = listOf(TrendEntry("Shelter", 2011, null, isSeries = false))
        val cards = trendCards(chart, shelterCatalogue)
        assertEquals("Take Shelter", cards[0].matches.first().title)
    }

    @Test
    fun anEmptyCatalogueShowsNothingAtAll() {
        assertTrue(trendCards(listOf(TrendEntry("Shelter", null, null, false)), emptyList()).isEmpty())
    }
}
