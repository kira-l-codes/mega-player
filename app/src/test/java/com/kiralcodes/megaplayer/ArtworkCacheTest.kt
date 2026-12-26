package com.kiralcodes.megaplayer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.FanartClient
import com.kiralcodes.megaplayer.data.FanartKeyStore
import com.kiralcodes.megaplayer.data.KeyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Pasting a key has to take effect on the next open. Remembered answers are filed under both keys,
 * so changing either one means the old answers are not consulted at all.
 */
@RunWith(RobolectricTestRunner::class)
class ArtworkCacheTest {

    @Test
    fun theSameKeysShareTheirAnswers() {
        assertEquals(
            FanartClient.cacheFolder("abc123", "0000"),
            FanartClient.cacheFolder(" abc123 ", "0000")
        )
    }

    @Test
    fun aNewKeyStartsWithNoRememberedAnswers() {
        val before = FanartClient.cacheFolder("old-key", "omdb-key")
        assertNotEquals(before, FanartClient.cacheFolder("new-key", "omdb-key"))
        assertNotEquals(before, FanartClient.cacheFolder("old-key", "another-omdb-key"))
    }

    @Test
    fun whatAServiceAnswerMeans() {
        assertEquals(KeyCheck.OK, FanartClient.classify(200, "{\"moviebackground\":[]}"))
        assertEquals(KeyCheck.REJECTED, FanartClient.classify(401, ""))
        assertEquals(KeyCheck.REJECTED, FanartClient.classify(403, ""))
        assertEquals(KeyCheck.NO_ANSWER, FanartClient.classify(503, ""))
        assertEquals(KeyCheck.REJECTED, FanartClient.classify(200, "Invalid API key"))
    }

    @Test
    fun aMissingKeyIsSaidSo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        FanartKeyStore(context).key = ""
        assertEquals(KeyCheck.MISSING, FanartClient(context).check())
    }
}
