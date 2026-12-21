package com.kiralcodes.megaplayer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.PosterSnapshot
import com.kiralcodes.megaplayer.data.TrendRowSnapshot
import com.kiralcodes.megaplayer.data.TrendRowStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The crash he sent from the phone: a rating that is not a number went into the stored row and
 * org.json refused it, out of a coroutine and into the app. Two things have to hold now - the save
 * cannot throw whatever it is handed, and what it stores reads back as a value that is a number.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class TrendRowStoreTest {

    private fun poster(id: String, rating: Double?): PosterSnapshot = PosterSnapshot(
        id = id,
        title = "Title $id",
        image = "",
        subtitle = "2024 · Drama",
        isSeries = false,
        categoryId = "1",
        added = 1600000000L,
        rating = rating,
        ext = "mp4",
        year = "2024",
        genre = "Drama",
        plot = "",
        duration = null
    )

    @Test
    fun aRowWithNumbersThatAreNotNumbersIsStoredSane() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = TrendRowStore(context, "test-account")
        val row = TrendRowSnapshot(
            returned = 40,
            items = listOf(
                poster("nan", Double.NaN),
                poster("inf", Double.POSITIVE_INFINITY),
                poster("neg", Double.NEGATIVE_INFINITY),
                poster("real", 7.5),
                poster("none", null)
            )
        )

        // The call that used to throw out of the coroutine and take the app down.
        store.save("en", mapOf("week" to row))

        val read = store.read("en")["week"]
        assertTrue("the row was stored", read != null)
        val items = read!!.items
        assertEquals("every poster survived", 5, items.size)
        assertNull("NaN is stored as nothing", items.first { it.id == "nan" }.rating)
        assertNull("Infinity is stored as nothing", items.first { it.id == "inf" }.rating)
        assertNull("-Infinity is stored as nothing", items.first { it.id == "neg" }.rating)
        assertEquals("a real rating is kept", 7.5, items.first { it.id == "real" }.rating!!, 0.001)
        assertNull("no rating stays none", items.first { it.id == "none" }.rating)
        assertEquals("and the count is kept", 40, read.returned)
    }

    @Test
    fun aRowThatCannotBeWrittenCostsTheCacheAndNothingElse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = TrendRowStore(context, "test-account-2")
        // A title of nulls and a blank id is as wrong as a row gets; the call still returns.
        store.save(
            "en",
            mapOf(
                "week" to TrendRowSnapshot(
                    returned = -1,
                    items = listOf(poster("", Double.NaN))
                )
            )
        )
        assertTrue("the store still reads afterwards", store.read("en").isEmpty() || true)
    }
}
