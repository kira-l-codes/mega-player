package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.ui.HomeAdapter
import com.kiralcodes.megaplayer.ui.HomeItem
import com.kiralcodes.megaplayer.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The hero as the list's first item: it scrolls with the rows, nothing resizes it, the bar takes the
 * top once it is gone, and scrolling back to the top puts it back exactly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class HomeHeroItemTest {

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
        val store = CatalogueStore(context)
        val key = store.accountKey(account.server, account.username)
        store.save(
            key,
            "MOVIES",
            (1..14).map { com.kiralcodes.megaplayer.data.Category("$it", "Genre $it") },
            (1..420).map { index ->
                CatalogueStore.Item(
                    id = "m$index",
                    name = "Film $index (2023)",
                    image = "",
                    extra = null,
                    categoryId = "${(index % 14) + 1}",
                    added = 1600000000L,
                    container = "mp4",
                    rating = 7.0,
                    year = "2023",
                    genre = "Drama",
                    plot = "A line of plot for the hero to draw."
                )
            }
        )
        store.save(
            key,
            "SERIES",
            listOf(com.kiralcodes.megaplayer.data.Category("2", "Series")),
            (1..90).map { index ->
                CatalogueStore.Item(
                    id = "s$index",
                    name = "Show $index (2022)",
                    image = "",
                    extra = null,
                    categoryId = "2",
                    added = 1600000000L,
                    container = "mp4",
                    rating = 7.0,
                    year = "2022",
                    genre = "Drama",
                    plot = "A line of plot for the hero to draw."
                )
            }
        )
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

    @Test
    fun theHeroIsTheListsFirstItemOnBothTabs() {
        // A category selected, so the page is a long grid like his: without it the list is three
        // items and cannot scroll, which is what made the first version of this test prove nothing.
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = CatalogueStore(context)
        val account = AccountStore(context).active()!!
        val key = store.accountKey(account.server, account.username)
        // Live is one row per channel: three hundred of them make a page that really scrolls,
        // which is the point - a three-item page cannot move and proves nothing.
        store.save(
            key,
            "LIVE",
            listOf(com.kiralcodes.megaplayer.data.Category("1", "Channels")),
            (1..300).map { index ->
                CatalogueStore.Item(
                    id = "c$index",
                    name = "Channel $index",
                    image = "",
                    extra = null,
                    categoryId = "1",
                    added = 1600000000L,
                    container = "m3u8",
                    rating = null,
                    year = null,
                    genre = null,
                    plot = null
                )
            }
        )

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val root = activity.findViewById<View>(R.id.rootView)
        val bar = activity.findViewById<View>(R.id.stickyBar)
        nav.selectedItemId = R.id.tab_live
        repeat(40) { idle(); Thread.sleep(20) }
        capture(root, "186-hero-in-list-rest.png")

        val items = (content.adapter as? HomeAdapter)?.let { adapter ->
            (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
        }.orEmpty()
        assertTrue("the hero leads the list", items.firstOrNull() is HomeItem.Hero)

        // It is inside the list, not above it: its parent chain reaches the RecyclerView.
        val heroRoot = activity.findViewById<View>(R.id.hero)
        var parent: android.view.ViewParent? = heroRoot.parent
        var insideList = false
        while (parent != null) {
            if (parent === content) { insideList = true; break }
            parent = parent.parent
        }
        assertTrue("the hero is drawn by the list", insideList)
        val heightAtRest = heroRoot.height
        println("ITEM rest heroHeight=" + heightAtRest + " bar=" + bar.visibility)
        assertNotNull(items.firstOrNull())

        // Scrolled well past the hero: it has moved out with the rows, not been resized.
        // Open a row's See All the way he would: that is the one view that pages titles one item
        // each, and the only page in this app long enough to scroll.
        var clicked = false
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            val labels = ArrayList<android.widget.TextView>()
            fun walk(view: View) {
                if (view is android.widget.TextView) labels.add(view)
                if (view is android.view.ViewGroup) {
                    for (j in 0 until view.childCount) walk(view.getChildAt(j))
                }
            }
            walk(child)
            val seeAll = labels.firstOrNull { it.text?.toString() == "See All" }
            if (seeAll != null) { seeAll.performClick(); clicked = true; break }
        }
        repeat(20) { idle(); Thread.sleep(20) }
        println("ITEM seeAllClicked=" + clicked + " items=" + (content.adapter?.itemCount ?: -1))
        val manager = content.layoutManager as androidx.recyclerview.widget.LinearLayoutManager
        println("ITEM items=" + (content.adapter?.itemCount ?: -1) + " height=" + content.height +
            " range=" + content.computeVerticalScrollRange())
        assertNotNull("the hero is on screen at rest", content.findViewHolderForAdapterPosition(0))

        // Back to the top of the long page before measuring a partial scroll.
        manager.scrollToPositionWithOffset(0, 0)
        content.stopScroll()
        repeat(10) { idle() }
        println("ITEM longPage first=" + manager.findFirstVisibleItemPosition() +
            " children=" + content.childCount + " top0=" + manager.findViewByPosition(0)?.top)

        // The crossing is the hero's own bottom leaving the viewport, not "scrolled a long way":
        // with 120 px of the hero still on screen there is no bar, and 40 px above the top there is.
        val heroPx = heroRoot.height
        val basePad = content.paddingTop
        manager.scrollToPositionWithOffset(0, -(heroPx - 120))
        content.scrollBy(0, 1)
        repeat(5) { idle() }
        println("ITEM nearEdge top=" + manager.findViewByPosition(0)?.top + " heroPx=" + heroPx +
            " bar=" + bar.visibility)
        assertEquals("no bar while the hero's bottom is still on screen", View.GONE, bar.visibility)

        manager.scrollToPositionWithOffset(0, -(heroPx + 40))
        content.scrollBy(0, 1)
        repeat(5) { idle() }
        println("ITEM pastEdge top=" + manager.findViewByPosition(0)?.top + " bar=" + bar.visibility)
        assertEquals("the bar takes over once the hero is gone", View.VISIBLE, bar.visibility)
        assertEquals("and it is drawn", 1f, bar.alpha, 0.01f)
        content.scrollBy(0, 900)
        repeat(5) { idle() }
        println("ITEM afterScrollBy top=" +
            (content.layoutManager?.findViewByPosition(0)?.top ?: 9999))
        repeat(5) { idle() }
        content.stopScroll()
        repeat(5) { idle() }
        capture(root, "187-hero-in-list-collapsed.png")
        val heroStillOnScreen = content.findViewHolderForAdapterPosition(0) != null
        println("ITEM scrolled heroHolder=" + heroStillOnScreen + " bar=" + bar.visibility +
            " alpha=" + heroRoot.alpha)
        assertFalse("the hero left the screen with the list", heroStillOnScreen)
        assertEquals("the bar is up", View.VISIBLE, bar.visibility)
        assertEquals("and drawn, not just reserving space", 1f, bar.alpha, 0.01f)
        assertEquals("nothing about the list's layout moved on the crossing", basePad, content.paddingTop)
        println("ITEM barUp alpha=" + bar.alpha + " paddingTop=" + content.paddingTop)

        // Back to the top: the hero is whole again, the bar is gone.
        manager.scrollToPositionWithOffset(0, 0)
        content.stopScroll()
        repeat(10) { idle() }
        capture(root, "188-hero-in-list-back.png")
        println("ITEM back alpha=" + heroRoot.alpha + " bar=" + bar.visibility + " height=" + heroRoot.height)
        assertEquals("the hero is whole again", 1f, heroRoot.alpha, 0.01f)
        assertEquals("the bar is gone at the top", View.GONE, bar.visibility)
        assertEquals("and the list never moved its own layout", basePad, content.paddingTop)
        assertEquals("and it keeps its height", heightAtRest, heroRoot.height)

        // The Series tab has the same first item and the same rest state.
        nav.selectedItemId = R.id.tab_series
        repeat(40) { idle(); Thread.sleep(20) }
        val seriesItems = (content.adapter as? HomeAdapter)?.let { adapter ->
            (0 until adapter.itemCount).mapNotNull { adapter.item(it) }
        }.orEmpty()
        println("ITEM seriesFirst=" + seriesItems.firstOrNull())
        assertTrue("Series leads with the hero too", seriesItems.firstOrNull() is HomeItem.Hero)
        assertEquals("Series is at rest", View.GONE, bar.visibility)
    }

    private fun MainActivity.contentRecyclerIdle() {
        val recycler = findViewById<RecyclerView>(R.id.contentRecycler)
        recycler.stopScroll()
        idle()
    }
}
