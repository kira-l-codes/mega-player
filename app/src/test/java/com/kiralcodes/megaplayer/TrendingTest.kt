package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.data.JustWatch
import com.kiralcodes.megaplayer.data.WatchTitle
import com.kiralcodes.megaplayer.ui.PosterItem
import com.kiralcodes.megaplayer.ui.matchTrends
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The trending section's two pieces that can be wrong without a screen: what the list says, and
 * which of its titles his own catalogue actually holds.
 */
class TrendingTest {

    private fun fixture(): String =
        javaClass.classLoader!!.getResourceAsStream("justwatch-netflix-lb.json")!!
            .bufferedReader().readText()

    @Test
    fun theListIsReadAsTheProviderRankedIt() {
        val titles = JustWatch.parse(fixture())
        assertEquals(8, titles.size)
        assertEquals("FROM", titles[0].title)
        assertEquals(2022, titles[0].year)
        assertTrue("a show is a series", titles[0].isSeries)
        assertEquals(124364L, titles[0].tmdbId)
        // The answer carries a template, not a picture: the row needs a URL it can load.
        val poster = titles[0].poster
        assertTrue("poster is a real address: $poster", poster != null && poster.startsWith("https://"))
        assertFalse("no placeholder is left in the address", poster!!.contains("{"))
    }

    @Test
    fun theRequestAsksForTheRightList() {
        val body = JustWatch.body(listOf("nfx", "prv"), "LB", "ar", 40)
        val root = JSONObject(body)
        val variables = root.getJSONObject("variables")
        assertEquals("LB", variables.getString("country"))
        assertEquals("ar", variables.getString("language"))
        assertEquals(40, variables.getInt("first"))
        val packages = variables.getJSONObject("filter").getJSONArray("packages")
        assertEquals(2, packages.length())
        assertEquals("nfx", packages.getString(0))
        val query = root.getString("query")
        assertTrue("the ranking is asked for, not left to the default", query.contains("sortBy: TRENDING"))
        assertTrue("films and series are told apart per node", query.contains("objectType"))
        assertTrue("the id used for matching is asked for", query.contains("tmdbId"))
    }

    @Test
    fun anEnglishTitleFindsThePanelNameWithItsDecoration() {
        val row = matchTrends(
            listOf(WatchTitle("MobLand", "MobLand", 2025, 247718L, true, null)),
            listOf(
                poster("101", "MobLand (2025) [مترجم]", "2025"),
                poster("102", "Something Else", "2024")
            )
        )
        assertEquals(1, row.items.size)
        assertEquals("101", row.items[0].id)
        assertEquals("the count keeps the whole list, not just the matches", 1, row.returned)
    }

    @Test
    fun anArabicTitleFindsTheArabicPanelName() {
        val row = matchTrends(
            listOf(WatchTitle("أرض العصابات", "MobLand", 2025, 247718L, true, null)),
            listOf(
                poster("201", "أرض العصابات - مدبلج", "2025"),
                poster("202", "MobLand", null)
            )
        )
        assertEquals(1, row.items.size)
        assertEquals("201", row.items[0].id)
    }

    @Test
    fun aYearTwoApartIsAnotherTitle() {
        val row = matchTrends(
            listOf(WatchTitle("Dune", "Dune", 2021, 438631L, false, null)),
            listOf(poster("301", "Dune", "1984"))
        )
        assertTrue("a remake is not the same title", row.items.isEmpty())
        assertEquals("the row still knows how many titles it was given", 1, row.returned)
    }

    @Test
    fun aYearOneApartStillMatches() {
        val row = matchTrends(
            listOf(WatchTitle("Dune", "Dune", 2021, 438631L, false, null)),
            listOf(poster("401", "Dune", "2020"))
        )
        assertEquals(1, row.items.size)
    }

    @Test
    fun aTitleHisCatalogueDoesNotHoldIsNoCard() {
        val row = matchTrends(
            listOf(
                WatchTitle("A Show Nobody Has", null, 2024, null, true, null),
                WatchTitle("FROM", "FROM", 2022, 124364L, true, null)
            ),
            listOf(poster("501", "FROM", "2022"))
        )
        assertEquals(1, row.items.size)
        assertEquals("501", row.items[0].id)
        assertEquals(2, row.returned)
    }

    private fun poster(id: String, title: String, year: String?) = PosterItem(
        id = id,
        title = title,
        image = null,
        subtitle = year,
        isSeries = true,
        categoryId = ""
    )
}
