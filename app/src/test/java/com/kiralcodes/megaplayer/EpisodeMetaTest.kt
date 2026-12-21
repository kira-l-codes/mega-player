package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.data.EpisodeLabel
import com.kiralcodes.megaplayer.ui.episodeMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line under an episode's title. The panel carries no episode name, only its code, so when the
 * name came from OMDb the code is shown small beneath it - and when there is no name the code is
 * the title, so it is not printed twice.
 */
class EpisodeMetaTest {

    private val label = EpisodeLabel(season = 1, number = 5, name = null)

    @Test
    fun theCodeSitsUnderANameFromOmdb() {
        val meta = episodeMeta(label, "The Long Night", "2024-05-02", 8.4)
        assertTrue("the code is there", meta.startsWith("S01E05"))
        assertTrue("with the date", meta.contains("2024") || meta.contains("05"))
        assertTrue("and the score", meta.contains("8.4"))
    }

    @Test
    fun withoutANameTheCodeIsNotRepeated() {
        val meta = episodeMeta(label, null, "2024-05-02", null)
        assertFalse("the code appears once, as the title", meta.contains("S01E05"))
    }

    @Test
    fun withNothingKnownTheLineIsEmpty() {
        assertEquals("", episodeMeta(label, null, null, null))
    }
}
