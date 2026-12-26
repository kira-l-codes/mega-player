package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.data.XtreamParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The panel's detail call carries a film's wide picture for some films, as a list on some and as a
 * plain string on others, and carries nothing for the rest.
 */
class FilmBackdropTest {

    private fun body(backdrop: String) = """
        {"movie_data":{"stream_id":7,"container_extension":"mp4","direct_source":""},
         "info":{"plot":"A film","backdrop_path":$backdrop}}
    """.trimIndent()

    @Test
    fun aListGivesItsFirstPicture() {
        val info = XtreamParser.parseVodInfo(body("""["https://x/wide.jpg","https://x/wide2.jpg"]"""))
        assertEquals("https://x/wide.jpg", info?.backdrop)
    }

    @Test
    fun aPlainStringIsKept() {
        val info = XtreamParser.parseVodInfo(body(""""https://x/wide.jpg""""))
        assertEquals("https://x/wide.jpg", info?.backdrop)
    }

    @Test
    fun noFieldIsNothing() {
        val info = XtreamParser.parseVodInfo(body("null"))
        assertNull(info?.backdrop)
    }
}
