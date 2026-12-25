package com.kiralcodes.megaplayer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiralcodes.megaplayer.data.FanartClient
import com.kiralcodes.megaplayer.data.FanartKeyStore
import com.kiralcodes.megaplayer.data.OmdbKeyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * No key in the build, so both keys come from Settings. With neither set the outside source is off
 * and the hero keeps its band, with no error; each key alone is not enough.
 */
@RunWith(RobolectricTestRunner::class)
class FanartKeyTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FanartKeyStore(context).key = ""
        OmdbKeyStore(context).key = ""
    }

    @Test
    fun withNoKeysTheOutsideSourceIsOff() {
        val client = FanartClient(context)
        assertFalse("off with no keys", client.enabled)
        assertNull("no backdrop, no error", client.backdrop("series", "Breaking Bad", "2008"))
    }

    @Test
    fun oneKeyAloneIsNotEnough() {
        FanartKeyStore(context).key = "abcdef0123456789abcdef0123456789"
        assertFalse("the id still has to come from somewhere", FanartClient(context).enabled)
        FanartKeyStore(context).key = ""
        OmdbKeyStore(context).key = "0000"
        assertFalse("no artwork source without its own key", FanartClient(context).enabled)
    }

    @Test
    fun bothKeysTurnItOn() {
        FanartKeyStore(context).key = "abcdef0123456789abcdef0123456789"
        OmdbKeyStore(context).key = "0000"
        assertTrue("both halves present", FanartClient(context).enabled)
        assertEquals("abcdef0123456789abcdef0123456789", FanartKeyStore(context).key)
    }
}
