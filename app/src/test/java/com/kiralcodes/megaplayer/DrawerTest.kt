package com.kiralcodes.megaplayer

import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import com.kiralcodes.megaplayer.data.Category
import com.kiralcodes.megaplayer.ui.DrawerCategoryAdapter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The drawer has to stay usable on a source with a very large number of categories. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DrawerTest {

    @Test
    fun rowDirectionFollowsTheLabel() {
        assertTrue(DrawerCategoryAdapter.isRtl("النوات الرياضية العربية المباشرة والبطولات"))
        assertFalse(DrawerCategoryAdapter.isRtl("Cinema"))
        assertFalse(DrawerCategoryAdapter.isRtl("beIN Sports 1 HD"))
    }

    @Test
    fun fiftyThousandCategoriesOpenAndFilterFast() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_MegaPlayer)

        val categories = (0 until 50_000).map { index ->
            Category(
                id = "c$index",
                name = if (index % 7 == 0) "قسم عربي طويل جداً رقم $index" else "Category $index"
            )
        }
        val counts = categories.associate { it.id to 120 }

        val parent = RecyclerView(activity)
        parent.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(activity)
        val adapter = DrawerCategoryAdapter {}

        val submitStart = System.currentTimeMillis()
        adapter.submit(categories, "c0", counts)
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(holder, 0)
        adapter.onBindViewHolder(holder, 49_999)
        val submitMs = System.currentTimeMillis() - submitStart

        val filterStart = System.currentTimeMillis()
        val filtered = categories.filter { it.name.contains("قسم", ignoreCase = true) }
        adapter.submit(filtered, "c0", counts)
        val filterMs = System.currentTimeMillis() - filterStart

        println("DRAWER 50k submit=$submitMs ms filter=$filterMs ms hits=${filtered.size}")
        assertTrue("submit took $submitMs ms", submitMs < 1_500)
        assertTrue("filter took $filterMs ms", filterMs < 1_500)
        assertTrue(filtered.size > 7_000)
    }
}
