package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.ui.MainActivity
import com.kiralcodes.megaplayer.ui.PosterItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The outside source makes the nicer picture, so it leads in the hero. The panel's own wide picture
 * and its poster stay behind it, so a title the outside source has nothing for draws exactly as it
 * did before: nothing here may leave a hero blank.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HeroPriorityTest {

    private fun activity(): MainActivity =
        Robolectric.buildActivity(MainActivity::class.java).setup().get()

    private fun featured(
        image: String? = null,
        backdrop: String? = null,
        poster: String? = null,
        fanart: String? = null
    ): MainActivity.Featured = MainActivity.Featured(
        title = "Die Hard",
        meta = "1988",
        image = image,
        isLive = false,
        channel = null,
        poster = PosterItem(
            id = "7",
            title = "Die Hard",
            image = poster,
            subtitle = null,
            isSeries = false,
            categoryId = "10",
            backdrop = backdrop
        ),
        fanart = fanart
    )

    @Test
    fun theOutsidePictureLeadsWhenThereIsOne() {
        val art = activity().heroArtFor(
            featured(
                image = "https://panel/wide.jpg",
                backdrop = "https://panel/backdrop.jpg",
                poster = "https://panel/poster.jpg",
                fanart = "https://fanart/wide.jpg"
            )
        )
        assertEquals("https://fanart/wide.jpg", art)
    }

    @Test
    fun thePanelWidePictureIsTheFallback() {
        val art = activity().heroArtFor(
            featured(
                image = "https://panel/wide.jpg",
                backdrop = "https://panel/backdrop.jpg",
                poster = "https://panel/poster.jpg"
            )
        )
        assertEquals("https://panel/backdrop.jpg", art)
    }

    @Test
    fun thePosterIsStillTheLastResort() {
        val art = activity().heroArtFor(featured(poster = "https://panel/poster.jpg"))
        assertEquals("https://panel/poster.jpg", art)
    }

    @Test
    fun nothingAtAllIsStillNothing() {
        assertNull(activity().heroArtFor(featured()))
    }
}
