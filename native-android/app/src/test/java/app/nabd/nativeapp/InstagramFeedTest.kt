package app.nabd.nativeapp

import app.nabd.nativeapp.data.InstagramFeed
import app.nabd.nativeapp.data.InstagramTrouble
import app.nabd.nativeapp.data.InstagramTopics
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The Instagram source is read literally. The answers below are the shapes the
 * live route returned on 28 December 2026, and every failure stays a state.
 */
class InstagramFeedTest {

    private lateinit var server: MockWebServer

    @Before fun start() {
        server = MockWebServer()
        server.start()
    }

    @After fun stop() {
        server.shutdown()
    }

    private fun source() = InstagramFeed(InstagramFeed.defaultClient(), server.url("/").toString().trimEnd('/'), 0L)

    /** The popular page: it sets the csrf cookie and carries the lsd token. */
    private val html = """<html><body><script>{"require":[["LSD",[],{"token":"testlsd"}]]}</script></body></html>"""

    /** One route per path, so a test never depends on the order the calls happen in. */
    private fun routes(body: String, code: Int = 200) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().startsWith("/popular/")) {
                    MockResponse().setResponseCode(200)
                        .addHeader("Set-Cookie", "csrftoken=testcsrf; Path=/")
                        .setBody(html)
                } else {
                    MockResponse().setResponseCode(code).setBody(body)
                }
        }
    }

    private fun node(pk: String, code: String, user: String, caption: String) =
        """{"node":{"__typename":"XIGPolarisVideoMedia","id":"$pk","code":"$code","display_uri":"https://cdn.example/$code.jpg",""" +
            """"caption":{"text":"$caption"},"user":{"username":"$user"},"video_versions":[{"url":"https://cdn.example/$code.mp4","type":101}]}}"""

    private fun envelope(edges: List<String>, cursor: String? = "CURSOR-1", more: Boolean = true): String {
        val cursorJson = if (cursor == null) "null" else "\"$cursor\""
        return """{"data":{"xig_logged_out_popular_search_media_info":{"edges":[""" +
            edges.joinToString(",") +
            """],"page_info":{"start_cursor":null,"end_cursor":$cursorJson,"has_next_page":$more}}},"extensions":{"is_final":true}}"""
    }

    private val twoClips = envelope(listOf(
        node("3901", "Dalo7xCOmBV", "travel_moroccan", "ماتش عمرها تطفي شمعة بلاد"),
        node("3902", "DTVvP0pEYYK", "visitmorocco86", "Welcome to Morocco")
    ))

    @Test fun readsOnePageOfArabicReels() = runBlocking {
        routes(twoClips)
        val feed = source()
        val result = feed.posts("المغرب")
        assertEquals("transport: " + feed.lastError, null, result.trouble)
        assertEquals(2, result.clips.size)
        assertEquals("ig:3901", result.clips[0].id)
        assertEquals("https://www.instagram.com/reel/Dalo7xCOmBV/", result.clips[0].url)
        assertEquals("https://cdn.example/Dalo7xCOmBV.mp4", result.clips[0].play)
        assertEquals("travel_moroccan", result.clips[0].author)
        assertEquals("المغرب", result.clips[0].theme)
        assertEquals("CURSOR-1", result.cursor)
        assertTrue(result.hasMore)
    }

    /** The friendly name, the doc id and the cursor are what the route will not do without. */
    @Test fun sendsTheSessionTheFriendlyNameAndTheCursor() = runBlocking {
        routes(twoClips)
        val feed = source()
        feed.posts("المغرب")
        val page = server.takeRequest()
        assertEquals("/popular/", page.path)
        val asked = server.takeRequest()
        assertEquals("/api/graphql", asked.path)
        val body = asked.body.readUtf8()
        assertTrue(body, body.contains("fb_api_req_friendly_name=xig_logged_out_popular_search_media_info"))
        assertTrue(body, body.contains("doc_id=27319959457629526"))
        assertTrue(body, body.contains("lsd=testlsd"))
        assertEquals("same-origin", asked.getHeader("Sec-Fetch-Site"))
        assertEquals("cors", asked.getHeader("Sec-Fetch-Mode"))
        assertEquals("testcsrf", asked.getHeader("X-CSRFToken"))
        assertTrue(asked.getHeader("Referer").orEmpty().endsWith("/popular/%D8%A7%D9%84%D9%85%D8%BA%D8%B1%D8%A8/"))
        feed.posts("المغرب", "CURSOR-1")
        val paged = server.takeRequest().body.readUtf8()
        assertTrue(paged, paged.contains("CURSOR-1"))
    }

    /** A topic with nothing in it answered cleanly: that is the honest empty, not a failure. */
    @Test fun anEmptyTopicIsNotAFailure() = runBlocking {
        routes(envelope(emptyList(), cursor = null, more = false))
        val feed = source()
        val result = feed.posts("كازا")
        assertNull("transport: " + feed.lastError, result.trouble)
        assertTrue(result.empty)
        assertEquals("", result.cursor)
    }

    /** A photo post is not a reel, and a page of them is still not a failure. */
    @Test fun aPhotoPostIsSkipped() = runBlocking {
        routes("""{"data":{"xig_logged_out_popular_search_media_info":{"edges":[{"node":{"code":"PHOTO1","id":"9","caption":{"text":"صورة"}}}],"page_info":{"end_cursor":"C","has_next_page":true}}}}""")
        val result = source().posts("المغرب")
        assertNull(result.trouble)
        assertTrue(result.empty)
    }

    /** A refused session is worth one rebuilt session, and then it is the source being down. */
    @Test fun aRefusedSessionIsTheSourceBeingDown() = runBlocking {
        routes("""{"message":"Please wait a few minutes","require_login":true}""", 401)
        assertEquals(InstagramTrouble.BLOCKED, source().posts("المغرب").trouble)
    }

    /** An HTML shell instead of JSON is never an empty feed. */
    @Test fun aShellInsteadOfJsonIsATrouble() = runBlocking {
        routes("<html><body>Instagram</body></html>")
        assertEquals(InstagramTrouble.BLOCKED, source().posts("المغرب").trouble)
    }

    /** A body that answered 200 without the envelope is the shape moving, not an empty topic. */
    @Test fun aBodyWithoutTheEnvelopeIsATrouble() = runBlocking {
        routes("""{"data":{}}""")
        val feed = source()
        assertEquals("transport: " + feed.lastError, InstagramTrouble.PAYLOAD, feed.posts("المغرب").trouble)
    }

    /** A wrong status is its own state, not a dead network. */
    @Test fun aWrongStatusIsNotTheNetwork() = runBlocking {
        routes("oops", 500)
        assertEquals(InstagramTrouble.HTTP, source().posts("المغرب").trouble)
    }

    /** No answer at all is the network, not the source. */
    @Test fun noAnswerIsTheNetwork() = runBlocking {
        val feed = source()
        server.shutdown()
        assertEquals(InstagramTrouble.DEAD, feed.posts("المغرب").trouble)
    }

    /** The parser on its own, with the field names the live answer carried. */
    @Test fun readsTheLiveShapeWithoutTheNetwork() {
        val live = """for (;;);{"data":{"xig_logged_out_popular_search_media_info":{"edges":[{"node":{"__typename":"XIGPolarisVideoMedia","code":"Dalo7xCOmBV","__isXIGPolarisMedia":"XIGPolarisVideoMedia","caption":{"text":"  ماتش   عمرها تطفي شمعة بلاد  "},"id":"3901","display_uri":"https://scontent.cdninstagram.com/v/t51/cover.jpg","play_count":41000,"user":{"username":"travel_moroccan"},"video_versions":[{"url":"https://scontent.cdninstagram.com/o1/v/t16/video.mp4","type":101}]}}],"page_info":{"start_cursor":"AQHT","end_cursor":"AQHT-end","has_next_page":true}}},"extensions":{"is_final":true}}"""
        val page = InstagramFeed.pageOf(200, live, "المغرب")
        assertNull(page.trouble)
        assertEquals(1, page.clips.size)
        assertEquals("ماتش عمرها تطفي شمعة بلاد", page.clips[0].title)
        assertEquals("AQHT-end", page.cursor)
        assertTrue(page.hasMore)
    }

    /** A word that is not a topic has nothing behind it, so it is not offered as one. */
    @Test fun onlyTheMeasuredTopicsAreTopics() {
        assertEquals("المغرب", InstagramTopics.match("  #المغرب "))
        assertEquals("كورة", InstagramTopics.match("كورة"))
        assertNull(InstagramTopics.match("كازا"))
        assertNull(InstagramTopics.match("coffee"))
        assertNull(InstagramTopics.match("  "))
    }
}
