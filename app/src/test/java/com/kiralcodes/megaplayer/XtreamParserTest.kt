package com.kiralcodes.megaplayer

import com.kiralcodes.megaplayer.data.XtreamParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XtreamParserTest {

    @Test
    fun `accepts a good login`() {
        val body = """
            {"user_info":{"username":"kira","password":"x","auth":1,"status":"Active",
            "exp_date":"1798761600","max_connections":"2","active_cons":"0"},"server_info":{}}
        """.trimIndent()
        val account = XtreamParser.parseAccount(body)
        assertNotNull(account)
        assertEquals("kira", account!!.username)
        assertEquals("Active", account.status)
        assertEquals(1798761600L, account.expiresAt)
        assertEquals("2", account.maxConnections)
    }

    @Test
    fun `rejects a refused login`() {
        val body = """{"user_info":{"auth":0}}"""
        assertNull(XtreamParser.parseAccount(body))
    }

    @Test
    fun `treats a missing expiry as none`() {
        val body = """{"user_info":{"username":"a","auth":"1","exp_date":null}}"""
        val account = XtreamParser.parseAccount(body)
        assertNotNull(account)
        assertNull(account!!.expiresAt)
    }

    @Test
    fun `parses categories`() {
        val body = """[{"category_id":"1","category_name":"News","parent_id":0},
            {"category_id":"2","category_name":"Sports"}]"""
        val categories = XtreamParser.parseCategories(body)
        assertEquals(2, categories.size)
        assertEquals("News", categories[0].name)
        assertEquals("2", categories[1].id)
    }

    @Test
    fun `parses live channels with mixed id types`() {
        val body = """[{"num":1,"name":"LBC","stream_type":"live","stream_id":101,
            "stream_icon":"http://x/lbc.png","epg_channel_id":"lbc","category_id":"4"},
            {"num":2,"name":"MTV","stream_type":"live","stream_id":"202","stream_icon":null,
            "category_id":"4"}]"""
        val channels = XtreamParser.parseLiveChannels(body)
        assertEquals(2, channels.size)
        assertEquals("101", channels[0].id)
        assertEquals("http://x/lbc.png", channels[0].icon)
        assertEquals("202", channels[1].id)
        assertNull(channels[1].icon)
    }

    @Test
    fun `parses movies and keeps the container extension`() {
        val body = """[{"num":1,"name":"Heat","stream_type":"movie","stream_id":55,
            "stream_icon":"http://x/heat.jpg","rating":"8.3","year":"1995",
            "container_extension":"mkv","category_id":"9"}]"""
        val movies = XtreamParser.parseMovies(body)
        assertEquals(1, movies.size)
        assertEquals("Heat", movies[0].name)
        assertEquals("mkv", movies[0].containerExtension)
        assertEquals("8.3", movies[0].rating)
    }

    @Test
    fun `drops a zero rating`() {
        val body = """[{"stream_id":1,"name":"A","rating":"0","container_extension":"mp4"}]"""
        assertNull(XtreamParser.parseMovies(body)[0].rating)
    }

    @Test
    fun `parses series list`() {
        val body = """[{"num":1,"name":"Breaking Bad","series_id":7,
            "cover":"http://x/bb.jpg","plot":"Chemistry","genre":"Drama",
            "releaseDate":"2008-01-20","rating":"9.5","category_id":"3"}]"""
        val series = XtreamParser.parseSeries(body)
        assertEquals(1, series.size)
        assertEquals("7", series[0].id)
        assertEquals("2008", series[0].year)
        assertEquals("Drama", series[0].genre)
    }

    @Test
    fun `parses seasons and episodes in order`() {
        val body = """
        {"seasons":[{"season_number":1,"name":"Season 1"}],
         "info":{"plot":"A story","genre":"Drama","releaseDate":"2019-05-01","rating":"7.4",
                 "cover":"http://x/c.jpg"},
         "episodes":{
           "2":[{"id":"20","episode_num":1,"title":"Later","season":2,
                 "container_extension":"mkv","info":{"plot":"second season"}}],
           "1":[{"id":"10","episode_num":2,"title":"Second","season":1,
                 "container_extension":"mp4","info":{}},
                {"id":"9","episode_num":1,"title":"First","season":1,
                 "container_extension":"mp4","info":{}}]
         }}
        """.trimIndent()
        val detail = XtreamParser.parseSeriesDetail(body)
        assertNotNull(detail)
        assertEquals("A story", detail!!.plot)
        assertEquals(3, detail.episodes.size)
        assertEquals(listOf(1, 1, 2), detail.episodes.map { it.season })
        assertEquals(listOf(1, 2, 1), detail.episodes.map { it.number })
        assertEquals("First", detail.episodes[0].title)
        assertEquals("mkv", detail.episodes[2].containerExtension)
    }

    @Test
    fun `reads the EPG with base64 titles and plain ones`() {
        val nowTitle = java.util.Base64.getEncoder()
            .encodeToString("Evening News".toByteArray())
        val nowDesc = java.util.Base64.getEncoder()
            .encodeToString("The day's headlines".toByteArray())
        val body = """
        {"epg_listings":[
          {"title":"$nowTitle","description":"$nowDesc","start_timestamp":"1700003600",
           "stop_timestamp":"1700007200","now_playing":"1"},
          {"title":"Movie Night","description":"","start":"1700007200","end":"1700010800"}
        ]}
        """.trimIndent()
        val programmes = XtreamParser.parseEpg(body)
        assertEquals(2, programmes.size)
        assertEquals("Evening News", programmes[0].title)
        assertEquals("The day's headlines", programmes[0].description)
        assertTrue(programmes[0].nowPlaying)
        assertEquals(1700003600L, programmes[0].start)
        assertEquals("Movie Night", programmes[1].title)
        assertNull(programmes[1].description)
        assertFalse(programmes[1].nowPlaying)
    }

    @Test
    fun `a channel with no EPG reads as an empty schedule`() {
        assertTrue(XtreamParser.parseEpg("""{"epg_listings":[]}""").isEmpty())
        assertTrue(XtreamParser.parseEpg("""{"info":{}}""").isEmpty())
        assertTrue(XtreamParser.parseEpg("").isEmpty())
        assertTrue(
            XtreamParser.parseEpg(
                """{"epg_listings":[{"title":"Broken","start_timestamp":"10","stop_timestamp":"5"}]}"""
            ).isEmpty()
        )
    }

    @Test
    fun `returns nothing for an error body instead of crashing`() {
        assertTrue(XtreamParser.parseCategories("""{"error":"nope"}""").isEmpty())
        assertTrue(XtreamParser.parseLiveChannels("").isEmpty())
        assertTrue(XtreamParser.parseMovies("<html>oops</html>").isEmpty())
        assertFalse(XtreamParser.parseSeries("[]").isNotEmpty())
        assertNull(XtreamParser.parseSeriesDetail("{}"))
    }
}
