package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.data.FanartClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The outside source sends several pictures per title. The hero takes one: English first, then the
 * most liked. Nothing usable means nothing, never a guess at a URL.
 */
class FanartBackdropTest {

    private fun body(vararg pairs: Pair<String, String>): JSONObject =
        JSONObject().apply { pairs.forEach { (k, v) -> put(k, org.json.JSONArray(v)) } }

    private fun item(url: String, lang: String, likes: String): String =
        """{"url":"$url","lang":"$lang","likes":"$likes"}"""

    @Test
    fun anEnglishBackgroundBeatsAMoreLikedForeignOne() {
        val json = body(
            "showbackground" to
                "[${item("https://a/de.jpg", "de", "90")},${item("https://a/en.jpg", "en", "2")}]"
        )
        assertEquals("https://a/en.jpg", FanartClient.bestBackdrop(json, "series"))
    }

    @Test
    fun withNoEnglishTheMostLikedWins() {
        val json = body(
            "moviebackground" to
                "[${item("https://a/fr1.jpg", "fr", "4")},${item("https://a/fr2.jpg", "fr", "31")}]"
        )
        assertEquals("https://a/fr2.jpg", FanartClient.bestBackdrop(json, "movie"))
    }

    @Test
    fun aFilmWithOnlyAPosterStillHasSomethingWide() {
        val json = body("movieposter" to "[${item("https://a/p.jpg", "en", "1")}]")
        assertEquals("https://a/p.jpg", FanartClient.bestBackdrop(json, "movie"))
    }

    @Test
    fun anEmptyAnswerIsNoArtwork() {
        assertNull(FanartClient.bestBackdrop(JSONObject(), "series"))
        assertNull(FanartClient.bestBackdrop(null, "movie"))
    }
}
