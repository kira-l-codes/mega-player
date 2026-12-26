package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.data.XtreamParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * His panel sends a show's wide picture as a list of URLs on some entries and as one string on
 * others, and sends nothing at all on the rest. All three shapes have to land in the same field.
 */
class SeriesBackdropTest {

    private val body = """
        [
          {"series_id":"1","name":"Show A","cover":"https://x/a.jpg",
           "backdrop_path":["https://x/a-wide.jpg","https://x/a-wide2.jpg"]},
          {"series_id":"2","name":"Show B","cover":"https://x/b.jpg",
           "backdrop_path":"https://x/b-wide.jpg"},
          {"series_id":"3","name":"Show C","cover":"https://x/c.jpg","backdrop_path":[]}
        ]
    """.trimIndent()

    @Test
    fun aListBecomesItsFirstPicture() {
        val shows = XtreamParser.parseSeries(body)
        assertEquals("https://x/a-wide.jpg", shows[0].backdrop)
    }

    @Test
    fun aPlainStringIsKeptAsItIs() {
        val shows = XtreamParser.parseSeries(body)
        assertEquals("https://x/b-wide.jpg", shows[1].backdrop)
    }

    @Test
    fun anEmptyListIsNothing() {
        val shows = XtreamParser.parseSeries(body)
        assertNull(shows[2].backdrop)
        assertEquals("https://x/c.jpg", shows[2].cover)
    }
}
