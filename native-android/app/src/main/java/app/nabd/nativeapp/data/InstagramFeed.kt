package app.nabd.nativeapp.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Why an Instagram page carried no clips. These are separate on purpose: a topic
 * with nothing in it is not a source that is down, and neither is a feed that
 * silently falls back to another source.
 */
enum class InstagramTrouble {
    /** No answer at all: no network, DNS, TLS, timeout. */
    DEAD,

    /** Answered, but not with a success status. */
    HTTP,

    /** Answered with something that is not our envelope: the shape moved or the session was refused. */
    PAYLOAD,

    /** Refused the request outright: a login wall, a challenge or a rate limit. */
    BLOCKED
}

/** One page of a topic, with the cursor that continues it. */
data class InstagramPage(
    val clips: List<TikTokClip>,
    val cursor: String = "",
    val hasMore: Boolean = false,
    val trouble: InstagramTrouble? = null
) {
    /** Answered cleanly and had nothing: the honest empty, never a failure. */
    val empty: Boolean get() = trouble == null && clips.isEmpty()
}

/** The Arabic line of a state, so a source that is down never shows as a blank screen. */
fun instagramTroubleMessage(trouble: InstagramTrouble): String = when (trouble) {
    InstagramTrouble.DEAD -> "ما كاينش اتصال بالإنترنت. تحقق من الشبكة وعاود."
    InstagramTrouble.HTTP -> "إنستغرام ما جاوبش مزيان. المصدر واقف دابا، عاود من بعد شوية."
    InstagramTrouble.PAYLOAD -> "إنستغرام ردّ بحاجة ما فهمناهاش. المصدر واقف دابا، ماشي الفيد خاوي."
    InstagramTrouble.BLOCKED -> "إنستغرام كيرفض هاد الشبكة دابا. المصدر واقف، جرّب من بعد شوية."
}

/** The line of a source that answered every topic with nothing at all. */
const val INSTAGRAM_EMPTY_MESSAGE = "ما لقيناش مقاطع فهاد المواضيع دابا. عاود من بعد شوية."

/**
 * The topics the reels tab rotates through. Instagram's logged-out popular feed
 * is a set of curated topics, not a keyword search, so a word that is not one of
 * these has nothing behind it.
 *
 * Measured on 28 December 2026 from a guest session: every name below answered
 * with 8 video edges, 8 of 8 carrying Arabic captions and a next page. Names that
 * are not topics (كازا، مغربية) answered with an empty envelope, which is why
 * they are not here.
 */
object InstagramTopics {
    val NAMES: List<String> = listOf("المغرب", "مراكش", "اكسبلور", "طبخ", "كورة")

    /** The topic a typed word really is, or null when the source has nothing behind it. */
    fun match(raw: String): String? {
        val clean = raw.trim().trimStart('#').trim()
        if (clean.isEmpty()) return null
        return NAMES.firstOrNull { it == clean } ?: NAMES.firstOrNull { it.equals(clean, ignoreCase = true) }
    }
}

/**
 * Instagram reels through the logged-out popular feed: no key, no account, no
 * token, and nothing signed by us.
 *
 * The route, measured on 28 December 2026:
 * - `GET /popular/` sets `csrftoken` and carries the `lsd` token in its HTML.
 * - `POST /api/graphql` with `doc_id` 27319959457629526 and
 *   `fb_api_req_friendly_name=xig_logged_out_popular_search_media_info` answers
 *   `data.xig_logged_out_popular_search_media_info.edges`, 8 clips a page, each
 *   with three renditions of a signed CDN url, and a `page_info.end_cursor`.
 *
 * Two things are load bearing and were the reason a bare client got an HTML
 * shell back: the friendly name has to be in the body, and the request has to
 * carry the `sec-fetch-*` trio of a same-origin page request. The media urls are
 * signed and expire, so they live in memory for the session and are never
 * written to disk.
 */
class InstagramFeed(
    private val client: OkHttpClient = defaultClient(),
    private val base: String = DEFAULT_BASE,
    private val paceMs: Long = PACE_MS,
    private val docId: String = DOC_ID,
    private val clock: () -> Long = System::currentTimeMillis
) {
    companion object {
        const val DEFAULT_BASE = "https://www.instagram.com"

        /**
         * The persisted query id of the logged-out popular feed. Instagram rotates
         * these; when the envelope stops coming back, this is the value to
         * recapture from the page's own request.
         */
        const val DOC_ID = "27319959457629526"

        /** The friendly name is part of the contract, not decoration: without it the answer is an HTML shell. */
        const val FRIENDLY = "xig_logged_out_popular_search_media_info"

        /** The web app id Instagram's own page sends. */
        const val APP_ID = "936619743392459"

        /** Eight clips a page is what the source answers with. */
        const val PAGE = 8

        /** About one request a second: this is a guest session and a ban is worse than a slow feed. */
        const val PACE_MS = 900L

        /**
         * A desktop identity. The logged-out popular route answers a desktop
         * browser and refuses a bare or mobile client.
         */
        const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"

        /** The lsd token as the page carries it. */
        private val LSD = Regex("\"LSD\",\\[\\],\\{\"token\":\"([^\"]+)\"")

        /**
         * A bounded budget: a phone on a slow network must see the failure in
         * seconds, not sit in a two-minute load. Eight to connect, twelve to read,
         * eighteen for the whole call, and one retry at most on a rebuilt session.
         */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(18, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        fun https(url: String?): String = when {
            url.isNullOrBlank() -> ""
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://") -> "https://" + url.removePrefix("http://")
            else -> url
        }

        /**
         * One clip of an edge. A photo post is not a reel, and an entry without a
         * playable rendition is not one either, so both are dropped rather than
         * shown as a broken card.
         */
        fun clipOf(node: JSONObject, topic: String): TikTokClip? {
            val code = node.optString("code").trim()
            if (code.isEmpty()) return null
            val versions = node.optJSONArray("video_versions") ?: return null
            var play = ""
            for (index in 0 until versions.length()) {
                val url = https(versions.optJSONObject(index)?.optString("url"))
                if (url.startsWith("https://")) { play = url; break }
            }
            if (play.isEmpty()) return null
            val pk = node.optString("id").trim().ifEmpty { code }
            val user = node.optJSONObject("user")?.optString("username").orEmpty().trim()
            return TikTokClip(
                id = "ig:$pk",
                url = "https://www.instagram.com/reel/$code/",
                theme = topic,
                author = user.ifEmpty { "إنستغرام" },
                thumbnail = https(node.optString("display_uri")),
                title = node.optJSONObject("caption")?.optString("text").orEmpty().replace(Regex("\\s+"), " ").trim(),
                play = play,
                duration = 0
            )
        }

        /**
         * A whole answer, with its status. A refusal, a dead host, a wrong status
         * and an empty topic are four different states, never one empty list.
         */
        fun pageOf(status: Int, body: String, topic: String): InstagramPage {
            if (status == 401 || status == 403 || status == 429) return InstagramPage(emptyList(), trouble = InstagramTrouble.BLOCKED)
            if (status < 200 || status > 299) return InstagramPage(emptyList(), trouble = InstagramTrouble.HTTP)
            val text = body.trimStart().removePrefix("for (;;);")
            if (text.startsWith("<")) return InstagramPage(emptyList(), trouble = InstagramTrouble.BLOCKED)
            val root = runCatching { JSONObject(text) }.getOrNull()
                ?: return InstagramPage(emptyList(), trouble = InstagramTrouble.PAYLOAD)
            val node = root.optJSONObject("data")?.optJSONObject(FRIENDLY)
                ?: return InstagramPage(emptyList(), trouble = InstagramTrouble.PAYLOAD)
            val edges = node.optJSONArray("edges")
                ?: return InstagramPage(emptyList(), trouble = InstagramTrouble.PAYLOAD)
            val clips = ArrayList<TikTokClip>(edges.length())
            val ids = HashSet<String>()
            for (index in 0 until edges.length()) {
                val clip = edges.optJSONObject(index)?.optJSONObject("node")?.let { clipOf(it, topic) } ?: continue
                if (ids.add(clip.id)) clips.add(clip)
            }
            val info = node.optJSONObject("page_info")
            val cursor = info?.optString("end_cursor").orEmpty().takeUnless { it.isEmpty() || it == "null" }.orEmpty()
            val more = info?.optBoolean("has_next_page") == true && cursor.isNotEmpty()
            return InstagramPage(clips, cursor, more, null)
        }
    }

    /** The guest session: the csrf cookie and the lsd token the page carries. */
    private data class Session(val csrf: String, val lsd: String)

    private val cookies = object : CookieJar {
        private val kept = LinkedHashMap<String, Cookie>()
        override fun saveFromResponse(url: HttpUrl, list: List<Cookie>) { list.forEach { kept[it.name] = it } }
        override fun loadForRequest(url: HttpUrl): List<Cookie> = kept.values.toList()
        fun value(name: String): String? = kept[name]?.value
    }

    /**
     * The client that carries this session's cookies. The jar has to be attached
     * to the client that makes the calls: without it the csrftoken the page hands
     * out is never kept, and every call comes back without a session.
     */
    private val http = client.newBuilder().cookieJar(cookies).build()

    private val gate = Mutex()
    private var lastAt = 0L
    @Volatile private var guest: Session? = null

    /** The last transport failure, so a test or a log can say what actually broke. */
    @Volatile var lastError: Throwable? = null
        private set

    /** One call, never closer to the previous one than [paceMs]. */
    private suspend fun <T> paced(work: suspend () -> T): T = gate.withLock {
        val wait = paceMs - (clock() - lastAt)
        if (wait > 0) delay(wait)
        lastAt = clock()
        work()
    }

    /** The popular page of a topic, as the page itself asks for it. */
    private fun pageUrl(topic: String): String =
        base.trimEnd('/') + "/popular/" + java.net.URLEncoder.encode(topic, "UTF-8") + "/"

    private suspend fun get(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(
                Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                    .header("Accept-Language", "ar,en;q=0.9")
                    .header("Sec-Fetch-Site", "none")
                    .header("Sec-Fetch-Mode", "navigate")
                    .header("Sec-Fetch-Dest", "document")
                    .header("Upgrade-Insecure-Requests", "1")
                    .build()
            ).execute().use { response -> if (response.isSuccessful) response.body?.string() else null }
        }.onFailure { lastError = it }.getOrNull()
    }

    /** A fresh guest session, or null when the page would not hand one over. */
    private suspend fun refresh(): Session? = paced {
        val html = get(base.trimEnd('/') + "/popular/") ?: return@paced null
        val lsd = LSD.find(html)?.groupValues?.get(1) ?: return@paced null
        val csrf = cookies.value("csrftoken") ?: return@paced null
        Session(csrf, lsd).also { guest = it; Diagnostics.mark("ig_session") }
    }

    private suspend fun session(): Session? = guest ?: refresh()

    /** One page of a topic, asked with the session's own lsd and csrf. */
    private suspend fun ask(open: Session, topic: String, cursor: String): InstagramPage {
        val referer = pageUrl(topic)
        val variables = JSONObject()
            .put("keyword", topic)
            .put("media_count", PAGE)
            .put("after", if (cursor.isEmpty()) JSONObject.NULL else cursor)
            .put("debug", JSONObject.NULL)
            .toString()
        val body = FormBody.Builder()
            .add("av", "0")
            .add("__d", "www")
            .add("__user", "0")
            .add("__a", "1")
            .add("lsd", open.lsd)
            .add("fb_api_caller_class", "RelayModern")
            .add("fb_api_req_friendly_name", FRIENDLY)
            .add("server_timestamps", "true")
            .add("variables", variables)
            .add("doc_id", docId)
            .build()
        val answer = paced {
            withContext(Dispatchers.IO) {
                runCatching {
                    http.newCall(
                        Request.Builder()
                            .url(base.trimEnd('/') + "/api/graphql")
                            .header("User-Agent", UA)
                            .header("Accept", "*/*")
                            .header("Accept-Language", "ar,en;q=0.9")
                            .header("X-CSRFToken", open.csrf)
                            .header("X-FB-LSD", open.lsd)
                            .header("X-IG-App-ID", APP_ID)
                            .header("Sec-Fetch-Site", "same-origin")
                            .header("Sec-Fetch-Mode", "cors")
                            .header("Sec-Fetch-Dest", "empty")
                            .header("Origin", base.trimEnd('/'))
                            .header("Referer", referer)
                            .post(body)
                            .build()
                    ).execute().use { response -> response.code to response.body?.string().orEmpty() }
                }.onFailure { lastError = it }.getOrNull()
            }
        } ?: return InstagramPage(emptyList(), trouble = InstagramTrouble.DEAD)
        return pageOf(answer.first, answer.second, topic)
    }

    /**
     * One page of a topic. A shell or a refused session is worth exactly one more
     * try on a rebuilt session, because a guest token does go stale; anything
     * else is reported as it is.
     */
    suspend fun posts(topic: String, cursor: String = ""): InstagramPage {
        val name = topic.trim().trimStart('#').trim()
        if (name.isEmpty()) return InstagramPage(emptyList(), trouble = InstagramTrouble.PAYLOAD)
        val open = session() ?: return InstagramPage(emptyList(), trouble = InstagramTrouble.DEAD)
        val first = ask(open, name, cursor)
        val trouble = first.trouble
        if (trouble == InstagramTrouble.PAYLOAD || trouble == InstagramTrouble.BLOCKED) {
            guest = null
            val again = refresh() ?: return first
            return ask(again, name, cursor)
        }
        return first
    }
}
