package app.nabd.nativeapp.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * One clip of the reels tab: a real TikTok video, the page it was published on,
 * and the Arabic hashtag it was found under. Only the social layer is ours; the
 * file itself stays on TikTok's CDN and is never copied, stored or re-broadcast.
 */
data class TikTokClip(
    val id: String,
    /** The public TikTok page: the one thing shared or opened outside the app. */
    val url: String,
    /** The Arabic hashtag this clip came from. */
    val theme: String,
    val author: String,
    val thumbnail: String,
    val title: String,
    /**
     * The signed CDN url of the file. It expires, so it lives in memory for the
     * session only and is never written to disk.
     */
    val play: String = "",
    val duration: Int = 0
)

/**
 * Why a page carried no clips. These are separate on purpose: a source that
 * refuses a network is not an empty feed, and it must not look like one.
 */
enum class TikTokTrouble {
    /** Cloudflare answered instead of the API: the host is refusing this network. */
    CHALLENGE,

    /** No answer at all: no network, DNS, TLS, timeout. */
    DEAD,

    /** Answered, but not with a success status. */
    HTTP,

    /** Answered with JSON that carried no usable video. */
    PAYLOAD
}

/** One page of a hashtag, with the cursor that continues it. */
data class TikTokPage(val clips: List<TikTokClip>, val cursor: Long, val hasMore: Boolean, val trouble: TikTokTrouble? = null)

/** The Arabic line of a state, so a failure never shows as a blank screen. */
fun tiktokTroubleMessage(trouble: TikTokTrouble): String = when (trouble) {
    TikTokTrouble.CHALLENGE -> "تيك توك ما كيردّش على هاد الشبكة دابا. جرّب من بعد شوية."
    TikTokTrouble.DEAD -> "ما كاينش اتصال بالإنترنت. تحقق من الشبكة وعاود."
    TikTokTrouble.HTTP -> "السيرفر ديال تيك توك ما جاوبش مزيان. عاود المحاولة."
    TikTokTrouble.PAYLOAD -> "ما لقيناش مقاطع دابا. عاود المحاولة."
}

/**
 * The Arabic hashtags the reels tab rotates through, with the ids the source
 * resolves them to. Kept here so the first page does not spend a call resolving
 * a name before it can show a video; [TikTokFeed.resolve] is only for a name
 * that is not in this list.
 *
 * Verified on 28 December 2026: every id below answered with videos whose
 * titles are Arabic script.
 */
object TikTokTags {
    val IDS: Map<String, String> = linkedMapOf(
        "المغرب" to "14815474",
        "مراكش" to "12442982",
        "درب" to "28162287",
        "كازا" to "1594961730890758",
        "مغربية" to "27625910",
        "اكسبلور" to "41104849"
    )

    val NAMES: List<String> get() = IDS.keys.toList()
}

/**
 * TikTok short video through tikwm: no key, no account, no token, and nothing
 * signed by us. Two endpoints do the work.
 *
 * - `challenge/search` turns a hashtag name into its id.
 * - `challenge/posts` returns that hashtag's videos, cursor paged.
 *
 * Measured on 28 December 2026 on challenge 14815474 (المغرب): 20 then 18
 * videos across cursors 0 and 20, hasMore true, 38 distinct ids, every title
 * Arabic, durations 15 to 191 seconds, and every `play` url serving 206
 * video/mp4 with no headers at all.
 */
class TikTokFeed(
    private val client: OkHttpClient = defaultClient(),
    private val base: String = DEFAULT_BASE,
    private val paceMs: Long = PACE_MS,
    private val clock: () -> Long = System::currentTimeMillis
) {
    companion object {
        const val DEFAULT_BASE = "https://www.tikwm.com/api"
        const val PAGE = 20

        /** The free host answers about one request a second; more than that is a ban, not a feed. */
        const val PACE_MS = 1000L

        /** Anything shorter is a broken clip; anything longer is a video, not a reel. */
        const val MIN_SECONDS = 3
        const val MAX_SECONDS = 300

        /** A current mobile Chrome identity: the host answers a browser and challenges a bare client. */
        const val UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"

        /** Where the host expects the request to have been sent from. */
        const val REFERER = "https://www.tikwm.com/"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        /** The host hands back protocol-relative and plain-http media urls; both become https. */
        fun https(url: String?): String = when {
            url.isNullOrBlank() -> ""
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://") -> "https://" + url.removePrefix("http://")
            else -> url
        }

        /** One video of a page, read literally. A promoted clip or a broken entry is not a reel. */
        fun clipOf(video: JSONObject, theme: String): TikTokClip? {
            // is_ad comes back as a boolean on some pages and as 0/1 on others.
            if (video.optBoolean("is_ad") || video.optInt("is_ad") == 1) return null
            val id = video.optString("video_id").trim()
            val play = https(video.optString("play"))
            if (id.isEmpty() || !play.startsWith("https://")) return null
            val seconds = video.optInt("duration")
            if (seconds < MIN_SECONDS || seconds > MAX_SECONDS) return null
            val author = video.optJSONObject("author") ?: JSONObject()
            val handle = author.optString("unique_id").trim()
            val nickname = author.optString("nickname").replace(Regex("\\s+"), " ").trim()
            return TikTokClip(
                id = id,
                url = if (handle.isEmpty()) "" else "https://www.tiktok.com/@" + handle + "/video/" + id,
                theme = theme,
                author = nickname.ifEmpty { handle }.ifEmpty { "تيك توك" },
                thumbnail = https(video.optString("cover")),
                title = video.optString("title").replace(Regex("\\s+"), " ").trim(),
                play = play,
                duration = seconds
            )
        }

        /**
         * A whole answer, with its status. A refusal, a dead host, a wrong status
         * and an empty page are four different states, never one empty list.
         */
        fun pageOf(status: Int, body: String, cursor: Long, theme: String): TikTokPage {
            val text = body.trimStart()
            if (status == 403 || status == 503 || text.startsWith("<")) {
                return TikTokPage(emptyList(), cursor, false, TikTokTrouble.CHALLENGE)
            }
            if (status < 200 || status > 299) return TikTokPage(emptyList(), cursor, false, TikTokTrouble.HTTP)
            val root = runCatching { JSONObject(body) }.getOrNull()
                ?: return TikTokPage(emptyList(), cursor, false, TikTokTrouble.PAYLOAD)
            if (root.optInt("code") != 0) return TikTokPage(emptyList(), cursor, false, TikTokTrouble.PAYLOAD)
            val data = root.optJSONObject("data")
                ?: return TikTokPage(emptyList(), cursor, false, TikTokTrouble.PAYLOAD)
            val videos = data.optJSONArray("videos")
                ?: return TikTokPage(emptyList(), cursor, false, TikTokTrouble.PAYLOAD)
            val clips = ArrayList<TikTokClip>(videos.length())
            val ids = HashSet<String>()
            for (index in 0 until videos.length()) {
                val clip = videos.optJSONObject(index)?.let { clipOf(it, theme) } ?: continue
                if (ids.add(clip.id)) clips.add(clip)
            }
            if (clips.isEmpty()) return TikTokPage(emptyList(), cursor, false, TikTokTrouble.PAYLOAD)
            return TikTokPage(clips, data.optLong("cursor", cursor), data.optBoolean("hasMore"), null)
        }

        /**
         * The id of a hashtag name. With [exact] only a name that really is the
         * term counts, which is what a search needs: a word that matches nothing
         * must say so instead of showing the closest hashtag.
         */
        fun tagOf(body: String, term: String, exact: Boolean = false): String? {
            val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
            if (root.optInt("code") != 0) return null
            val list = root.optJSONObject("data")?.optJSONArray("challenge_list") ?: return null
            val wanted = term.trim()
            var first: String? = null
            for (index in 0 until list.length()) {
                val entry = list.optJSONObject(index) ?: continue
                val id = entry.optString("id").trim()
                if (id.isEmpty()) continue
                if (entry.optString("cha_name").trim().equals(wanted, ignoreCase = true)) return id
                if (first == null) first = id
            }
            return if (exact) null else first
        }

        /** The clips of a page that were never on the tab: no video appears twice in a session. */
        fun fresh(clips: List<TikTokClip>, shown: Collection<String>): List<TikTokClip> =
            clips.filter { it.id.isNotBlank() && it.id !in shown }.distinctBy { it.id }
    }

    private val gate = Mutex()
    private var lastAt = 0L

    /** One call, never closer to the previous one than [paceMs]. */
    private suspend fun <T> paced(work: suspend () -> T): T = gate.withLock {
        val wait = paceMs - (clock() - lastAt)
        if (wait > 0) delay(wait)
        lastAt = clock()
        work()
    }

    /** The status and the body, or null when there was no answer at all. */
    private suspend fun call(url: String): Pair<Int, String>? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(
                Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Referer", REFERER)
                    .header("Accept", "application/json")
                    .build()
            ).execute().use { response -> response.code to response.body?.string().orEmpty() }
        }.getOrNull()
    }

    /**
     * The id behind a hashtag name. A leading # is not his problem, and a name
     * that resolves to nothing comes back as null rather than as an error.
     */
    suspend fun resolve(term: String, exact: Boolean = false): String? {
        val clean = term.trim().trimStart('#').trim()
        if (clean.isEmpty()) return null
        val answer = paced { call("$base/challenge/search?keywords=" + URLEncoder.encode(clean, "UTF-8") + "&count=10&cursor=0") }
            ?: return null
        if (answer.first < 200 || answer.first > 299) return null
        return tagOf(answer.second, clean, exact)
    }

    /** One hashtag's videos, paged by that hashtag's own cursor. */
    suspend fun posts(id: String, cursor: Long, theme: String, count: Int = PAGE): TikTokPage {
        if (id.isBlank()) return TikTokPage(emptyList(), cursor, false, TikTokTrouble.PAYLOAD)
        val answer = paced { call("$base/challenge/posts?challenge_id=" + id + "&count=" + count + "&cursor=" + cursor) }
            ?: return TikTokPage(emptyList(), cursor, false, TikTokTrouble.DEAD)
        return pageOf(answer.first, answer.second, cursor, theme)
    }
}
