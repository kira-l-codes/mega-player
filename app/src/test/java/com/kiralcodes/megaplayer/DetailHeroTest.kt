package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.ui.MovieDetailActivity
import com.kiralcodes.megaplayer.ui.SeriesDetailActivity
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
 * The details pages as the home page now behaves: the backdrop is part of the page, so it leaves with
 * the rows, and the bar takes the top the moment its bottom edge goes off the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DetailHeroTest {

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
        java.io.FileOutputStream(java.io.File("/downloads/mega-player/player019/$name")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }


    /** A page long enough to scroll: with no network the real rows are absent and the page is short. */
    private fun lengthen(
        activity: android.app.Activity,
        scroll: androidx.core.widget.NestedScrollView
    ) {
        val content = scroll.getChildAt(0) as android.widget.LinearLayout
        content.addView(View(activity).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 3000
            )
        })
        idle()
    }

    @Test
    fun theSeriesPageScrollsItsBackdropAndTheBarCrossesAtItsBottom() {
        val intent = android.content.Intent(
            ApplicationProvider.getApplicationContext(),
            SeriesDetailActivity::class.java
        ).putExtra("series_id", "1").putExtra("series_name", "Story Starts from Bed")
        val activity = Robolectric.buildActivity(SeriesDetailActivity::class.java, intent).setup().get()
        idle()
        val root = activity.findViewById<View>(R.id.detailRoot)
        val hero = activity.findViewById<View>(R.id.heroBox)
        val bar = activity.findViewById<View>(R.id.stickyBar)
        val scroll = activity.findViewById<androidx.core.widget.NestedScrollView>(R.id.detailScroll)
        lengthen(activity, scroll)
        capture(root, "189-series-detail-rest.png")
        val heroPx = hero.height
        println("DETAIL series rest hero=" + heroPx + " bar=" + bar.visibility + " scrollY=" + scroll.scrollY)
        assertTrue("the backdrop has a height", heroPx > 200)
        assertEquals("no bar at rest", View.GONE, bar.visibility)

        // 120 px of the backdrop still on the page: the bar stays away.
        scroll.scrollTo(0, heroPx - 120)
        idle()
        activity.updateBar()
        println("DETAIL series nearEdge scrollY=" + scroll.scrollY + " heroTop=" + hero.top +
            " bar=" + bar.visibility)
        assertEquals("no bar while the backdrop is still on screen", View.GONE, bar.visibility)

        // Past its bottom: the bar takes the top, and the backdrop went with the page.
        scroll.scrollTo(0, heroPx + 40)
        idle()
        activity.updateBar()
        capture(root, "190-series-detail-bar.png")
        println("DETAIL series pastEdge scrollY=" + scroll.scrollY + " heroTop=" + hero.top +
            " bar=" + bar.visibility + " alpha=" + bar.alpha)
        assertEquals("the bar takes over", View.VISIBLE, bar.visibility)
        assertEquals("and it is drawn", 1f, bar.alpha, 0.01f)
        assertTrue("the backdrop is inside the scrolling page", hero.top - scroll.scrollY < 0)
    }

    @Test
    fun theFilmPageDoesTheSame() {
        val intent = android.content.Intent(
            ApplicationProvider.getApplicationContext(),
            MovieDetailActivity::class.java
        ).putExtra("movie_id", "1").putExtra("movie_title", "A Film")
        val activity = Robolectric.buildActivity(MovieDetailActivity::class.java, intent).setup().get()
        idle()
        val scroll = activity.findViewById<androidx.core.widget.NestedScrollView>(R.id.detailScroll)
        // The film page's own root is its scrolling content; the page is the scroll view's parent.
        val root = scroll.parent as View
        val hero = activity.findViewById<View>(R.id.heroBox)
        val bar = activity.findViewById<View>(R.id.stickyBar)
        lengthen(activity, scroll)
        capture(root, "191-film-detail-rest.png")
        val heroPx = hero.height
        println("DETAIL film rest hero=" + heroPx + " bar=" + bar.visibility)
        assertEquals("no bar at rest", View.GONE, bar.visibility)

        scroll.scrollTo(0, heroPx - 120)
        idle()
        activity.updateBar()
        assertEquals("no bar while the backdrop is still on screen", View.GONE, bar.visibility)

        scroll.scrollTo(0, heroPx + 40)
        idle()
        activity.updateBar()
        println("DETAIL film pastEdge scrollY=" + scroll.scrollY + " contentH=" +
            scroll.getChildAt(0).height + " viewportH=" + scroll.height +
            " bar=" + bar.visibility + " alpha=" + bar.alpha)
        capture(root, "192-film-detail-bar.png")
        assertEquals("the bar takes over", View.VISIBLE, bar.visibility)
        assertEquals("and it is drawn", 1f, bar.alpha, 0.01f)
    }
}
