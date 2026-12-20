package com.kiralcodes.megaplayer

import android.app.Activity
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import com.kiralcodes.megaplayer.ui.MovieDetailActivity
import com.kiralcodes.megaplayer.ui.PlayerActivity
import com.kiralcodes.megaplayer.ui.ResumeAdapter
import com.kiralcodes.megaplayer.ui.SeriesDetailActivity
import com.kiralcodes.megaplayer.ui.WideCard
import com.kiralcodes.megaplayer.ui.WideTap
import com.kiralcodes.megaplayer.ui.startWideTap
import com.kiralcodes.megaplayer.ui.wideTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A tap in Continue watching goes to the title's own page, not into playback. The card is the
 * real one the row builds and the tap is a real click on it; the assertion is the screen the
 * phone would open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class ContinueTapTest {

    private fun host(): AppCompatActivity {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MegaPlayer)
        return controller.setup().get()
    }

    /** Clicks one card the way the row does and reports the screen it started, if any. */
    private fun click(
        card: WideCard,
        seriesIdOf: (String) -> String? = { null }
    ): android.content.Intent? {
        val activity = host()
        val container = FrameLayout(activity)
        activity.setContentView(container)
        val adapter = ResumeAdapter(onClick = { tapped ->
            if (startWideTap(activity, wideTap(tapped, seriesIdOf))) return@ResumeAdapter
            // What the screen does when there is no page: it plays. Marked so the test can see it.
            activity.startActivity(android.content.Intent(activity, PlayerActivity::class.java))
        })
        adapter.setItems(listOf(card))
        val holder = adapter.onCreateViewHolder(container, 0)
        adapter.onBindViewHolder(holder, 0)
        container.addView(holder.itemView)
        holder.itemView.performClick()
        return shadowOf(activity).nextStartedActivity
    }

    private fun episodeCard(seriesId: String?) = WideCard(
        type = "episode",
        id = "9021",
        ext = "mp4",
        title = "Breaking Bad ( عائلي )",
        subtitle = "S1 E1 · 40 min left",
        image = null,
        progress = 0.15f,
        showProgress = true,
        seriesId = seriesId
    )

    @Test
    fun anEpisodeCardOpensItsShowAndDoesNotPlay() {
        val started = click(episodeCard("1396"))
        assertEquals(SeriesDetailActivity::class.java.name, started?.component?.className)
        assertEquals("1396", started?.getStringExtra("series_id"))
        assertEquals("Breaking Bad ( عائلي )", started?.getStringExtra("series_name"))
    }

    @Test
    fun anEpisodeCardSavedBeforeTheShowIdWasStoredFindsTheShowByName() {
        val started = click(episodeCard(null)) { name ->
            if (name == "Breaking Bad ( عائلي )") "1396" else null
        }
        assertEquals(SeriesDetailActivity::class.java.name, started?.component?.className)
        assertEquals("1396", started?.getStringExtra("series_id"))
    }

    @Test
    fun aMovieCardOpensTheMoviePage() {
        val card = WideCard(
            type = "movie",
            id = "4411",
            ext = "mkv",
            title = "The Rainmaker",
            subtitle = "Drama, Mystery · 87 min left",
            image = null,
            progress = 0.3f,
            showProgress = true
        )
        val started = click(card)
        assertEquals(MovieDetailActivity::class.java.name, started?.component?.className)
        assertEquals("4411", started?.getStringExtra("movie_id"))
        // The card's own line carries a time left; the page's line must not repeat it.
        assertEquals("Drama, Mystery", started?.getStringExtra("movie_meta"))
    }

    @Test
    fun aLiveCardStillPlays() {
        val card = WideCard(
            type = "live",
            id = "77",
            ext = "m3u8",
            title = "beIN SPORTS 3 SD",
            subtitle = null,
            image = null,
            progress = 0f,
            showProgress = false
        )
        assertEquals(WideTap.Play, wideTap(card))
        assertEquals(PlayerActivity::class.java.name, click(card)?.component?.className)
    }

    /** The play badge only sits on a card that actually plays. */
    @Test
    fun onlyAPlayingCardCarriesThePlayBadge() {
        assertTrue(wideTap(episodeCard("1396")) is WideTap.Series)
        assertEquals(false, episodeCard("1396").playsOnTap)
        assertEquals(true, WideCard("live", "77", "m3u8", "Ch", null, null, 0f, false).playsOnTap)
        assertNull(null)
    }
}
