package com.kiralcodes.megaplayer

import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The saved catalogue has to survive a restart and read back fast enough for an instant start. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class CatalogueStoreTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun roundTripsAFiftyThousandItemCatalogue() {
        val store = CatalogueStore(context)
        store.clear()
        val key = store.accountKey("http://provider.example:8080", "kira")
        val categories = (1..40).map { Category("$it", if (it % 5 == 0) "قسم عربي رقم $it" else "Category $it") }
        val items = (1..50_000).map { index ->
            CatalogueStore.Item(
                id = "m$index",
                name = if (index % 7 == 0) "فيلم عربي طويل الاسم رقم $index" else "Movie $index",
                image = "http://logo/$index.jpg",
                extra = "2019 · ★ 7.1",
                categoryId = "${(index % 40) + 1}"
            )
        }

        val saveStart = System.currentTimeMillis()
        store.save(key, "MOVIES", categories, items)
        val saveMs = System.currentTimeMillis() - saveStart

        assertTrue(store.exists(key, "MOVIES"))
        val loadStart = System.currentTimeMillis()
        val cached = store.load(key, "MOVIES")
        val loadMs = System.currentTimeMillis() - loadStart

        assertNotNull(cached)
        cached!!
        assertEquals(50_000, cached.items.size)
        assertEquals(40, cached.categories.size)
        assertEquals("فيلم عربي طويل الاسم رقم 49994", cached.items[49_993].name)
        println("CATALOGUE 50k save=$saveMs ms load=$loadMs ms")
        assertTrue("save took $saveMs ms", saveMs < 5_000)
        assertTrue("load took $loadMs ms", loadMs < 1_500)
    }

    @Test
    fun aDifferentAccountDoesNotSeeTheOldLists() {
        val store = CatalogueStore(context)
        store.clear()
        val first = store.accountKey("http://a.example:8080", "kira")
        val second = store.accountKey("http://b.example:8080", "kira")
        store.save(first, "LIVE", listOf(Category("1", "Sports")), listOf(CatalogueStore.Item("1", "Ch", null, null, "1")))

        assertTrue(store.exists(first, "LIVE"))
        assertNull(store.load(second, "LIVE"))

        store.keepOnly(second)
        assertNull(store.load(first, "LIVE"))

        store.clear()
        assertNull(store.load(first, "LIVE"))
    }
}
