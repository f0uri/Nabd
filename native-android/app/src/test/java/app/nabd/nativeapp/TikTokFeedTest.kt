package app.nabd.nativeapp

import app.nabd.nativeapp.data.TikTokClip
import app.nabd.nativeapp.data.TikTokFeed
import app.nabd.nativeapp.data.TikTokTrouble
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
 * The reels source is read literally and every failure is a state: no network
 * here, the answers are the fixtures, and nothing is invented when they break.
 */
class TikTokFeedTest {

    private lateinit var server: MockWebServer

    @Before fun start() {
        server = MockWebServer()
        server.start()
    }

    @After fun stop() {
        server.shutdown()
    }

    private fun feed(pace: Long = 0L) =
        TikTokFeed(TikTokFeed.defaultClient(), server.url("/api").toString(), pace)

    private fun answer(body: String) = server.enqueue(MockResponse().setResponseCode(200).setBody(body))

    private val first = """{"video_id":"7723342021729045793","title":"  المغرب   كيتجهز 2030 ","cover":"//p16-common-sign.tiktokcdn-us.com/cover.jpg","play":"https://v16m-perf.tiktokcdn-us.com/video.mp4","duration":31,"is_ad":false,"author":{"unique_id":"younes_moroco_you","nickname":"يونس.محسين"}}"""

    private val second = """{"video_id":"7723342021729045794","title":"مراكش","cover":"https://p16-common-sign.tiktokcdn-us.com/c2.jpg","play":"https://v16m-perf.tiktokcdn-us.com/v2.mp4","duration":45,"author":{"unique_id":"foodi.ma","nickname":"Foodi"}}"""

    /** A challenge/search answer, built from the pairs so the JSON is never hand-quoted. */
    private fun challenges(entries: List<Pair<String, String>>): String {
        val list = entries.joinToString(",") { (id, name) ->
            "{\"id\":\"" + id + "\",\"cha_name\":\"" + name + "\"}"
        }
        return "{\"code\":0,\"data\":{\"challenge_list\":[" + list + "]}}"
    }

    private fun page(vararg videos: String, cursor: Long = 20, more: Boolean = true) =
        """{"code":0,"msg":"success","data":{"videos":[""" + videos.joinToString(",") +
            """],"cursor":$cursor,"hasMore":$more}}"""

    @Test fun readsOnePageOfArabicVideos() = runBlocking {
        answer(page(first, second))
        val result = feed().posts("14815474", 0L, "المغرب")
        assertNull(result.trouble)
        assertEquals(2, result.clips.size)
        assertEquals(20L, result.cursor)
        assertTrue(result.hasMore)
        val clip = result.clips[0]
        assertEquals("7723342021729045793", clip.id)
        assertEquals("المغرب كيتجهز 2030", clip.title)
        assertEquals("يونس.محسين", clip.author)
        assertEquals("المغرب", clip.theme)
        assertEquals(31, clip.duration)
        assertEquals("https://p16-common-sign.tiktokcdn-us.com/cover.jpg", clip.thumbnail)
        assertEquals("https://v16m-perf.tiktokcdn-us.com/video.mp4", clip.play)
        assertEquals("https://www.tiktok.com/@younes_moroco_you/video/7723342021729045793", clip.url)
    }

    @Test fun theRequestCarriesTheCursorAndABrowserIdentity() = runBlocking {
        answer(page(first))
        feed().posts("14815474", 20L, "المغرب")
        val sent = server.takeRequest()
        assertTrue(sent.path!!.contains("challenge_id=14815474"))
        assertTrue(sent.path!!.contains("cursor=20"))
        assertTrue(sent.getHeader("User-Agent")!!.contains("Mozilla"))
        assertEquals("https://www.tikwm.com/", sent.getHeader("Referer"))
    }

    @Test fun dropsPromotedBrokenAndEndlessClips() = runBlocking {
        val ad = first.replace("\"is_ad\":false", "\"is_ad\":true")
        val numericAd = first.replace("\"is_ad\":false", "\"is_ad\":1")
        val tooShort = first.replace("\"duration\":31", "\"duration\":2")
        val tooLong = first.replace("\"duration\":31", "\"duration\":301")
        val noPlay = first.replace("\"play\":\"https://v16m-perf.tiktokcdn-us.com/video.mp4\"", "\"play\":\"\"")
        val noId = first.replace("\"video_id\":\"7723342021729045793\"", "\"video_id\":\"\"")
        answer(page(ad, numericAd, tooShort, tooLong, noPlay, noId, second))
        val result = feed().posts("14815474", 0L, "المغرب")
        assertEquals(listOf("7723342021729045794"), result.clips.map { it.id })
    }

    @Test fun aPageOfNothingButJunkIsAState() = runBlocking {
        answer(page(first.replace("\"duration\":31", "\"duration\":2")))
        val result = feed().posts("14815474", 0L, "المغرب")
        assertTrue(result.clips.isEmpty())
        assertEquals(TikTokTrouble.PAYLOAD, result.trouble)
    }

    @Test fun theSameVideoNeverAppearsTwiceOnOnePage() = runBlocking {
        answer(page(first, first))
        val result = feed().posts("14815474", 0L, "المغرب")
        assertEquals(1, result.clips.size)
    }

    @Test fun aChallengeIsItsOwnStateAndNotAnEmptyFeed() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setBody("<html>Just a moment</html>"))
        assertEquals(TikTokTrouble.CHALLENGE, feed().posts("14815474", 0L, "المغرب").trouble)
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html>checking your browser</html>"))
        assertEquals(TikTokTrouble.CHALLENGE, feed().posts("14815474", 0L, "المغرب").trouble)
    }

    @Test fun aWrongStatusIsNotAChallenge() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"code":-1}"""))
        assertEquals(TikTokTrouble.HTTP, feed().posts("14815474", 0L, "المغرب").trouble)
    }

    @Test fun aBrokenPayloadIsNotSilence() = runBlocking {
        answer("not json at all")
        assertEquals(TikTokTrouble.PAYLOAD, feed().posts("14815474", 0L, "المغرب").trouble)
        answer("""{"code":-1,"msg":"failed"}""")
        assertEquals(TikTokTrouble.PAYLOAD, feed().posts("14815474", 0L, "المغرب").trouble)
        answer("""{"code":0,"data":{"videos":[]}}""")
        assertEquals(TikTokTrouble.PAYLOAD, feed().posts("14815474", 0L, "المغرب").trouble)
    }

    @Test fun noAnswerAtAllIsItsOwnState() = runBlocking {
        val offline = TikTokFeed(TikTokFeed.defaultClient(), "http://127.0.0.1:1/api", 0L)
        assertEquals(TikTokTrouble.DEAD, offline.posts("14815474", 0L, "المغرب").trouble)
    }

    @Test fun aHashtagNameResolvesToTheExactId() = runBlocking {
        answer(challenges(listOf("1616112859455494" to "المغرب🇲🇦", "14815474" to "المغرب")))
        assertEquals("14815474", feed().resolve("#المغرب"))
        assertTrue(server.takeRequest().path!!.contains("challenge/search"))
    }

    @Test fun aSearchTakesOnlyTheHashtagItAskedFor() {
        val answer = challenges(listOf("1616112859455494" to "مراكش_2026", "12442982" to "مراكش"))
        assertEquals("12442982", TikTokFeed.tagOf(answer, "مراكش", exact = true))
        // A word that is not a hashtag is nothing, never the closest one.
        assertNull(TikTokFeed.tagOf(answer, "طبخ", exact = true))
        assertEquals("1616112859455494", TikTokFeed.tagOf(answer, "طبخ"))
    }

    @Test fun anUnknownNameFallsBackToTheBestTheSearchOffers() = runBlocking {
        answer("""{"code":0,"data":{"challenge_list":[{"id":"28162287","cha_name":"درب"}]}}""")
        assertEquals("28162287", feed().resolve("درب_كازا"))
    }

    @Test fun anEmptyNameCostsNoCall() = runBlocking {
        assertNull(feed().resolve("   #  "))
        assertEquals(0, server.requestCount)
    }

    @Test fun aRefusedSearchIsNullRatherThanAnId() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setBody("<html>nope</html>"))
        assertNull(feed().resolve("المغرب"))
        answer("""{"code":-1}""")
        assertNull(feed().resolve("المغرب"))
    }

    @Test fun callsArePaced() = runBlocking {
        answer(page(first))
        answer(page(second))
        val paced = feed(pace = 80L)
        val start = System.currentTimeMillis()
        paced.posts("14815474", 0L, "المغرب")
        paced.posts("14815474", 20L, "المغرب")
        val elapsed = System.currentTimeMillis() - start
        assertTrue("two paced calls took $elapsed ms", elapsed >= 80L)
    }

    @Test fun onlyVideosTheTabDoesNotCarrySurvive() {
        val a = TikTokClip("1", "", "", "", "", "")
        val b = TikTokClip("2", "", "", "", "", "")
        val c = TikTokClip("3", "", "", "", "", "")
        val fresh = TikTokFeed.fresh(listOf(a, b, b, c), listOf("2"))
        assertEquals(listOf("1", "3"), fresh.map { it.id })
    }
}
