package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.data.EpisodeTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The provider's episode titles, taken apart. The formats here are the ones seen in real panels,
 * including the one on Kira's phone that repeated the show name and the number on every row.
 */
class EpisodeTitleTest {

    @Test
    fun theShowNameAndTheMarkersComeOff() {
        val label = EpisodeTitle.label("Breaking Bad ( عائلي ) - S01E01 - Episode 1", 1, 1)
        assertEquals(1, label.season)
        assertEquals(1, label.number)
        assertNull("the provider's placeholder is not a title", label.name)
    }

    @Test
    fun aRealEpisodeNameIsKept() {
        val label = EpisodeTitle.label("Breaking Bad - S02E05 - Over", 2, 5)
        assertEquals(2, label.season)
        assertEquals(5, label.number)
        assertEquals("Over", label.name)
    }

    @Test
    fun theNumberComesFromThePanelNotFromTheTitle() {
        // His panel titles episode 5 "McMafia S01E06": the fields are what count.
        val label = EpisodeTitle.label("McMafia S01E06", 1, 5)
        assertEquals(1, label.season)
        assertEquals(5, label.number)
        assertNull(label.name)
    }

    @Test
    fun aCodeWithARealTitleKeepsTheTitle() {
        val label = EpisodeTitle.label("Some Show S03E07 The Long Way Round", 3, 7)
        assertEquals(3, label.season)
        assertEquals(7, label.number)
        assertEquals("The Long Way Round", label.name)
    }

    @Test
    fun otherSeparatorsWork() {
        val a = EpisodeTitle.label("Show s1e2: Pilot", 1, 2)
        assertEquals(1, a.season)
        assertEquals(2, a.number)
        assertEquals("Pilot", a.name)

        val b = EpisodeTitle.label("Show S01.E09 - Home", 1, 9)
        assertEquals(9, b.number)
        assertEquals("Home", b.name)
    }

    @Test
    fun aTitleWithNoMarkerFallsBackToTheFields() {
        val label = EpisodeTitle.label("The Long Way Round", 4, 3)
        assertEquals(4, label.season)
        assertEquals(3, label.number)
        assertEquals("The Long Way Round", label.name)
    }

    @Test
    fun arabicPlaceholdersAreNotTitles() {
        val label = EpisodeTitle.label("Show S01E03 - الحلقة 3", 1, 3)
        assertNull(label.name)
    }
}
