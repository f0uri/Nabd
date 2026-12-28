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
 * صورة من بينترست، مقروحة من البحث العام بلا حساب.
 *
 * **ماشي منشور ديال نبض**: ما كتكتبش فالنسخة، وما كتعدّل، وما كتقبل تعليق.
 */
data class PinItem(
    val id: String,
    val title: String,
    /** الصورة اللي كتعرض فالفيد: نسخة مصغّرة، ماشي الأصلية. */
    val image: String?,
    /** الأصلية: هي اللي كتتحمّل، وهي اللي كتعرض فالمعرض. */
    val full: String,
    /** صفحة الصورة فبينترست: المرجع، ماشي وجهة الضغطة. */
    val link: String,
    /** الكلمة اللي جابت هاد الصورة. */
    val boardName: String,
)

/** علاش صفحة بينترست ما جابتش صور. */
enum class PinTrouble {
    /** ما كاين حتى جواب: الشبكة، ولا الوقت. */
    DEAD,

    /** جاوب بستاتوس ماشي ناجح. */
    HTTP,

    /** جاوب بحاجة ماشي هي اللي كنعرفو. */
    PAYLOAD
}

/** جملة بالدارجة، باش المصدر اللي واقف ما يبقاش بلاصة خاوية. */
fun pinTroubleMessage(trouble: PinTrouble): String = when (trouble) {
    PinTrouble.DEAD -> "ما وصلناش لصور بينترست: ما كاينش اتصال دابا."
    PinTrouble.HTTP -> "بينترست ما جاوبش مزيان، فالصور ما وصلوش دابا."
    PinTrouble.PAYLOAD -> "بينترست ردّ بحاجة ما فهمناهاش، فالصور ما وصلوش دابا."
}

/** صفحة وحدة: الصور، ولا علاش ما كانوش. */
data class PinPage(val pins: List<PinItem>, val trouble: PinTrouble? = null)

/**
 * الكلمات اللي كدور عليها الصور. البحث العام ديال بينترست ما عندوش تصفح،
 * إذن كل كلمة هي صفحة، والكلمات كيتبدلو وحدة بوحدة.
 *
 * مقيس نهار 28 دجنبر 2026 من جلسة بلا حساب: كل كلمة جاوبت بـ17 ولا 18 نتيجة،
 * وكل نتيجة فيها صورة أصلية، والصورة المصغّرة 736x موجودة فحال ما كانت.
 */
object PinKeywords {
    val WORDS: List<String> = listOf("ديكور المنزل", "أزياء", "طبخ مغربي", "طبيعة", "سفر", "رياضة")
}

/**
 * بينترست بلا حساب: البحث العام ديال الصور.
 *
 * - `GET /resource/BaseSearchResource/get/` مع `X-Pinterest-PWS-Handler:
 *   www/search/pins.js` كيجاوب بلا تسجيل الدخول.
 * - الصور من `images.orig` (الأصلية) و`images.736x` (المصغّرة).
 * - ما كاين حتى تصفح فهاد النطاق: كل كلمة صفحة وحدة، والكلمات كتدور.
 */
class PinFeed(
    private val client: OkHttpClient = defaultClient(),
    private val base: String = DEFAULT_BASE,
    private val paceMs: Long = PACE_MS,
    private val clock: () -> Long = System::currentTimeMillis
) {
    companion object {
        const val DEFAULT_BASE = "https://www.pinterest.com"
        const val HANDLER = "www/search/pins.js"

        /** طلب كل ~1.2 ثانية: البحث العام ما كيحملش أكثر من هادشي. */
        const val PACE_MS = 1_200L

        const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(18, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        /** جسم الطلب اللي كيتبعت فـ `data`: JSON مضغوط ومشفّر فالمسار. */
        fun requestData(word: String): String = JSONObject()
            .put("options", JSONObject()
                .put("query", word)
                .put("scope", "pins")
                .put("bookmarks", org.json.JSONArray()))
            .put("context", JSONObject())
            .toString()

        fun url(base: String, word: String): String =
            base.trimEnd('/') + "/resource/BaseSearchResource/get/?source_url=%2Fsearch%2Fpins%2F&data=" +
                URLEncoder.encode(requestData(word), "UTF-8")

        fun https(url: String?): String = when {
            url.isNullOrBlank() -> ""
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://") -> "https://" + url.removePrefix("http://")
            else -> url
        }

        /** صورة وحدة من نتيجة. اللي ما عندهاش صورة ما كتزادش. */
        fun pinOf(result: JSONObject, word: String): PinItem? {
            val id = result.optString("id").trim()
            if (id.isEmpty()) return null
            val images = result.optJSONObject("images") ?: return null
            val full = https(images.optJSONObject("orig")?.optString("url"))
            val thumb = https(images.optJSONObject("736x")?.optString("url"))
                .ifEmpty { https(images.optJSONObject("474x")?.optString("url")) }
                .ifEmpty { full }
            if (thumb.isEmpty()) return null
            val title = listOf("title", "grid_title", "description")
                .map { result.optString(it).replace(Regex("\\s+"), " ").trim() }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
            return PinItem(
                id = id,
                title = title,
                image = thumb,
                full = full.ifEmpty { thumb },
                link = "https://www.pinterest.com/pin/$id/",
                boardName = word
            )
        }

        /**
         * جواب كامل، بحال ما جا. 200 بلا نتائج ماشي غلطة: هي كلمة ما جابتش صور.
         */
        fun pageOf(status: Int, body: String, word: String): PinPage {
            if (status < 200 || status > 299) return PinPage(emptyList(), PinTrouble.HTTP)
            val root = runCatching { JSONObject(body) }.getOrNull()
                ?: return PinPage(emptyList(), PinTrouble.PAYLOAD)
            val response = root.optJSONObject("resource_response")
                ?: return PinPage(emptyList(), PinTrouble.PAYLOAD)
            val results = response.optJSONObject("data")?.optJSONArray("results")
                ?: return PinPage(emptyList(), PinTrouble.PAYLOAD)
            val pins = ArrayList<PinItem>(results.length())
            val ids = HashSet<String>()
            for (index in 0 until results.length()) {
                val pin = results.optJSONObject(index)?.let { pinOf(it, word) } ?: continue
                if (ids.add(pin.id)) pins.add(pin)
            }
            return PinPage(pins, null)
        }
    }

    private val gate = Mutex()
    private var lastAt = 0L

    private suspend fun <T> paced(work: suspend () -> T): T = gate.withLock {
        val wait = paceMs - (clock() - lastAt)
        if (wait > 0) delay(wait)
        lastAt = clock()
        work()
    }

    /** صور كلمة وحدة. */
    suspend fun search(word: String): PinPage {
        val clean = word.trim()
        if (clean.isEmpty()) return PinPage(emptyList(), PinTrouble.PAYLOAD)
        val answer = paced {
            withContext(Dispatchers.IO) {
                runCatching {
                    client.newCall(
                        Request.Builder()
                            .url(url(base, clean))
                            .header("User-Agent", UA)
                            .header("X-Pinterest-PWS-Handler", HANDLER)
                            .header("X-Requested-With", "XMLHttpRequest")
                            .header("Accept", "application/json")
                            .header("Accept-Language", "ar,en;q=0.9")
                            .header("Referer", base.trimEnd('/') + "/search/pins/?q=" + URLEncoder.encode(clean, "UTF-8"))
                            .build()
                    ).execute().use { response -> response.code to response.body?.string().orEmpty() }
                }.getOrNull()
            }
        } ?: return PinPage(emptyList(), PinTrouble.DEAD)
        return pageOf(answer.first, answer.second, clean)
    }
}
