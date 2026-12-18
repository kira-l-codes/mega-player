package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.data.XtreamApi
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A real provider can list thousands of items. This stands up a mock Xtream server with a
 * large catalogue and checks the client parses it correctly and quickly.
 */
class LargeSourceTest {

    private fun channelsJson(count: Int): String {
        val body = StringBuilder(count * 90)
        body.append('[')
        for (i in 0 until count) {
            if (i > 0) body.append(',')
            body.append("""{"num":$i,"name":"Channel $i HD","stream_type":"live","stream_id":$i,"stream_icon":"http://logo/$i.png","epg_channel_id":"ch$i","category_id":"1"}""")
        }
        body.append(']')
        return body.toString()
    }

    @Test
    fun `parses a large channel list`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(channelsJson(6000)))
        server.start()
        try {
            val api = XtreamApi(server.url("/").toString(), "kira", "secret")
            val started = System.currentTimeMillis()
            val channels = api.liveChannels()
            val elapsed = System.currentTimeMillis() - started

            assertEquals(6000, channels.size)
            assertEquals("Channel 5999 HD", channels.last().name)
            println("6000 channels parsed in ${elapsed}ms")
            assertTrue("parsing 6000 channels took ${elapsed}ms", elapsed < 5000)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `builds the endpoints per media type`() {
        val server = MockWebServer()
        repeat(4) { server.enqueue(MockResponse().setBody("[]")) }
        server.start()
        try {
            val api = XtreamApi(server.url("/").toString(), "kira", "secret")
            api.liveCategories()
            api.movies()
            api.series()
            api.liveChannels()

            val paths = (0 until 4).map { server.takeRequest().path.orEmpty() }
            assertTrue(paths[0].contains("action=get_live_categories"))
            assertTrue(paths[1].contains("action=get_vod_streams"))
            assertTrue(paths[2].contains("action=get_series"))
            assertTrue(paths[3].contains("action=get_live_streams"))
        } finally {
            server.shutdown()
        }
    }
}
