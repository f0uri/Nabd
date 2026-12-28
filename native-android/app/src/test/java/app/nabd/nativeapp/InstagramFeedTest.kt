package app.nabd.nativeapp

import app.nabd.nativeapp.data.InstagramFeed
import app.nabd.nativeapp.data.InstagramTrouble
import app.nabd.nativeapp.data.InstagramTopics
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The Instagram source is read literally: the answers below are the shapes the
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

    private fun feed() = InstagramFeed(InstagramFeed.defaultClient(), server.url("/").toString().trimEnd('/'), 0L)

    /** The popular page: it sets the csrf cookie and carries the lsd token. */
    private fun page() = MockResponse()
        .setResponseCode(200)
        .addHeader("Set-Cookie", "csrftoken=testcsrf; Path=/")
        .setBody("""<html><body><script>{"require":[["LSD",[],{"token":"testlsd"}]]}</script></body></html>""")

    private fun answer(body: String, code: Int = 200) = MockResponse().setResponseCode(code).setBody(body)

    private fun node(pk: String, code: String, user: String, caption: String) =
        """{"node":{"__typename":"XIGPolarisVideoMedia","id":"$pk","code":"$code","display_uri":"https://cdn.example/$code.jpg",""" +
            """"caption":{"text":"$caption"},"user":{"username":"$user"},"video_versions":[{"url":"https://cdn.example/$code.mp4","type":101}]}}"""

    private fun envelope(edges: List<String>, cursor: String? = "CURSOR-1", more: Boolean = true): String {
        val cursorJson = if (cursor == null) "null" else "\"$cursor\""
        return """{"data":{"xig_logged_out_popular_search_media_info":{"edges":[""" +
            edges.joinToString(",") +
            """],"page_info":{"start_cursor":null,"end_cursor":$cursorJson,"has_next_page":$more}}},"extensions":{"is_final":true}}"""
    }

    @Test fun readsOnePageOfArabicReels() = runBlocking {
        server.enqueue(page())
        server.enqueue(answer(envelope(listOf(
            node("3901", "Dalo7xCOmBV", "travel_moroccan", "ماتش عمرها تطفي شمعة بلاد"),
            node("3902", "DTVvP0pEYYK", "visitmorocco86", "Welcome to Morocco")
        ))))
        val result = feed().posts("المغرب")
        assertNull(result.trouble)
        assertEquals(2, result.clips.size)
        assertEquals("ig:3901", result.clips[0].id)
        assertEquals("https://www.instagram.com/reel/Dalo7xCOmBV/", result.clips[0].url)
        assertEquals("https://cdn.example/Dalo7xCOmBV.mp4", result.clips[0].play)
        assertEquals("travel_moroccan", result.clips[0].author)
        assertEquals("المغرب", result.clips[0].theme)
        assertEquals("CURSOR-1", result.cursor)
        assertTrue(result.hasMore)
    }

    /** The friendly name and the cursor are the two things the route will not do without. */
    @Test fun sendsTheFriendlyNameAndTheCursor() = runBlocking {
        server.enqueue(page())
        server.enqueue(answer(envelope(listOf(node("1", "AAA", "a", "x")))))
        server.enqueue(answer(envelope(listOf(node("2", "BBB", "b", "y")), cursor = "CURSOR-2")))
        val source = feed()
        source.posts("المغرب")
        val first = server.takeRequest()
        assertEquals("/popular/%D8%A7%D9%84%D9%85%D8%BA%D8%B1%D8%A8/", first.path)
        val asked = server.takeRequest()
        assertEquals("/api/graphql", asked.path)
        val body = asked.body.readUtf8()
        assertTrue(body.contains("fb_api_req_friendly_name=xig_logged_out_popular_search_media_info"))
        assertTrue(body.contains("doc_id=27319959457629526"))
        assertTrue(body.contains("lsd=testlsd"))
        assertEquals("same-origin", asked.getHeader("Sec-Fetch-Site"))
        assertEquals("testcsrf", asked.getHeader("X-CSRFToken"))
        source.posts("المغرب", "CURSOR-1")
        val paged = server.takeRequest().body.readUtf8()
        assertTrue(paged.contains("CURSOR-1"))
    }

    /** A topic with nothing in it answered cleanly: that is the honest empty, not a failure. */
    @Test fun anEmptyTopicIsNotAFailure() = runBlocking {
        server.enqueue(page())
        server.enqueue(answer(envelope(emptyList(), cursor = null, more = false)))
        val result = feed().posts("كازا")
        assertNull(result.trouble)
        assertTrue(result.empty)
        assertEquals("", result.cursor)
    }

    /** A photo post is not a reel, and a page of them is still not a failure. */
    @Test fun aPhotoPostIsSkipped() = runBlocking {
        server.enqueue(page())
        server.enqueue(answer("""{"data":{"xig_logged_out_popular_search_media_info":{"edges":[{"node":{"code":"PHOTO1","id":"9","caption":{"text":"صورة"}}}],"page_info":{"end_cursor":"C","has_next_page":true}}}}"""))
        val result = feed().posts("المغرب")
        assertNull(result.trouble)
        assertTrue(result.empty)
    }

    /** A refused session is worth one rebuilt session, and then it is the source being down. */
    @Test fun aRefusedSessionIsTheSourceBeingDown() = runBlocking {
        server.enqueue(page())
        server.enqueue(answer("{\"message\":\"Please wait a few minutes\",\"require_login\":true}", 401))
        server.enqueue(page())
        server.enqueue(answer("{\"message\":\"Please wait a few minutes\",\"require_login\":true}", 401))
        val result = feed().posts("المغرب")
        assertEquals(InstagramTrouble.BLOCKED, result.trouble)
    }

    /** An HTML shell instead of JSON is never an empty feed. */
    @Test fun aShellInsteadOfJsonIsATrouble() = runBlocking {
        server.enqueue(page())
        server.enqueue(answer("<html><body>Instagram</body></html>"))
        server.enqueue(page())
        server.enqueue(answer("<html><body>Instagram</body></html>"))
        val result = feed().posts("المغرب")
        assertEquals(InstagramTrouble.BLOCKED, result.trouble)
        assertTrue(result.clips.isEmpty())
    }

    /** A body that answered 200 without the envelope is the shape moving, not an empty topic. */
    @Test fun aBodyWithoutTheEnvelopeIsATrouble() = runBlocking {
        server.enqueue(page())
        server.enqueue(answer("{\"data\":{}}"))
        server.enqueue(page())
        server.enqueue(answer("{\"data\":{}}"))
        val result = feed().posts("المغرب")
        assertEquals(InstagramTrouble.PAYLOAD, result.trouble)
    }

    /** No answer at all is the network, not the source. */
    @Test fun noAnswerIsTheNetwork() = runBlocking {
        val source = feed()
        server.shutdown()
        val result = source.posts("المغرب")
        assertEquals(InstagramTrouble.DEAD, result.trouble)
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
