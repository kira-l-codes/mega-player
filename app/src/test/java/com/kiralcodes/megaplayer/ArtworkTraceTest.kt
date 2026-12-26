package com.kiralcodes.megaplayer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.ArtworkTrace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The diagnostic line is written step by step and always describes the last attempt, so what the
 * screen shows is what actually happened.
 */
@RunWith(RobolectricTestRunner::class)
class ArtworkTraceTest {

    @Test
    fun stepsAreAppendedInOrder() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ArtworkTrace.write(context, "\"Die Hard\" (1988) -> search \"Die Hard\"")
        ArtworkTrace.append(context, "OMDb id tt0095016")
        ArtworkTrace.append(context, "fanart.tv: backdrop found")
        ArtworkTrace.append(context, "image loaded")
        val line = ArtworkTrace.read(context)
        assertTrue(line.contains("Die Hard"))
        assertTrue(line.contains("tt0095016"))
        assertEquals(4, line.split("->").size - 1)
        assertTrue("the last step is the image", line.endsWith("image loaded"))
    }

    @Test
    fun aFreshAttemptReplacesTheOldLine() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ArtworkTrace.write(context, "old attempt")
        ArtworkTrace.write(context, "new attempt")
        assertEquals("new attempt", ArtworkTrace.read(context))
    }
}
