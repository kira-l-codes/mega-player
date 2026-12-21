package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.ui.MovieDetailActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The details backdrop giving its room to the page: the same screen at rest, half way and fully
 * collapsed, drawn from the running activity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class MovieDetailHeroTest {

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val accounts = AccountStore(context)
        val account = Account(
            id = AccountStore.idFor("http://panel.invalid/", "kira"),
            server = "http://panel.invalid/",
            username = "kira",
            password = "secret",
            label = "kira",
            expiresAt = null,
            addedAt = System.currentTimeMillis()
        )
        accounts.save(account)
        accounts.setActive(account.id)
    }

    private fun capture(root: View, name: String) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 720, 1600)
        idle()
        val bitmap = android.graphics.Bitmap.createBitmap(720, 1600, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(0xFF0B0D12.toInt())
        root.draw(canvas)
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/player018/$name")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun theFilmBackdropGivesItsRoomToThePage() {
        val intent = android.content.Intent(
            ApplicationProvider.getApplicationContext(),
            MovieDetailActivity::class.java
        ).putExtra("movie_id", "1")
            .putExtra("movie_title", "The Seven Dogs")
            .putExtra("movie_meta", "2026 · Action")
        val activity = Robolectric.buildActivity(MovieDetailActivity::class.java, intent).setup().get()
        idle()
        val root = activity.findViewById<View>(R.id.detailRoot)
        val hero = activity.findViewById<View>(R.id.heroBox)
        val bar = activity.findViewById<View>(R.id.stickyBar)
        capture(root, "180-film-rest.png")
        val full = hero.height
        println("DETAIL rest hero=" + full + " bar=" + bar.visibility)

        activity.applyHeroCollapse(0.5f)
        capture(root, "181-film-half.png")
        println("DETAIL half hero=" + hero.height + " alpha=" + hero.alpha + " bar=" + bar.visibility)

        activity.applyHeroCollapse(1f)
        capture(root, "182-film-collapsed.png")
        println("DETAIL collapsed hero=" + hero.height + " alpha=" + hero.alpha + " bar=" + bar.visibility)

        assertTrue("the backdrop gave up its room", hero.height < full / 2)
        assertEquals("the bar holds the top", View.VISIBLE, bar.visibility)
        activity.applyHeroCollapse(0f)
        assertEquals("and it goes again", View.GONE, bar.visibility)
    }
}
