package com.kiralcodes.megaplayer

import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.ui.MainActivity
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
 * Search opened from the bar, after he has scrolled down: the field has to be the thing he sees,
 * above the keyboard, not hidden behind the bar that opened it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class SearchFromScrolledHomeTest {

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
    fun searchFromTheBarShowsTheFieldNotTheBar() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val nav = activity.findViewById<com.google.android.material.bottomnavigation.BottomNavigationView>(R.id.bottomNav)
        val content = activity.findViewById<RecyclerView>(R.id.contentRecycler)
        val root = activity.findViewById<View>(R.id.rootView)
        val bar = activity.findViewById<View>(R.id.stickyBar)
        val header = activity.findViewById<View>(R.id.searchHeader)
        val field = activity.findViewById<View>(R.id.searchField)
        nav.selectedItemId = R.id.tab_live
        repeat(40) { idle(); Thread.sleep(20) }

        // The one page in this app long enough to scroll, opened the way he opens it.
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
        println("SEARCH seeAllClicked=" + clicked + " items=" + (content.adapter?.itemCount ?: -1))
        content.scrollBy(0, 900)
        repeat(5) { idle() }
        content.stopScroll()
        repeat(5) { idle() }
        println("SEARCH scrolled bar=" + bar.visibility + " scrollY=" + content.computeVerticalScrollOffset())
        assertEquals("the bar is up before he taps it", View.VISIBLE, bar.visibility)

        // He taps the search control in the bar, which is what produced the empty screen.
        activity.findViewById<View>(R.id.stickySearch).performClick()
        repeat(10) { idle(); Thread.sleep(20) }
        val loc = IntArray(2)
        field.getLocationInWindow(loc)
        println("SEARCH opened bar=" + bar.visibility + " header=" + header.visibility +
            " fieldH=" + field.height + " fieldTop=" + loc[1] + " fieldBottom=" + (loc[1] + field.height))
        capture(root, "193-search-from-bar.png")

        assertEquals("the bar steps out of the way", View.GONE, bar.visibility)
        assertEquals("the search screen is up", View.VISIBLE, header.visibility)
        assertTrue("the field has a height", field.height > 0)
        assertTrue("and it sits inside the window", loc[1] >= 0 && loc[1] + field.height <= 1600)
        assertTrue("above the keyboard, not under it", loc[1] + field.height < 1600 - 200)
    }
}
