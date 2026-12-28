package app.nabd.nativeapp.data

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** كلمة من كلمات بينترست، وواش داخلة فالدوران. */
data class PinKeyword(val word: String, val active: Boolean = true)

/**
 * الكلمات اللي كدور عليها صور بينترست.
 *
 * البحث العام ديال بينترست ما عندوش تصفح، إذن كل كلمة صفحة، والكلمات كيتبدلو
 * وحدة بوحدة. المستخدم كيزيد وكينقص من هاد اللائحة، واللائحة كتبقى فالتليفون.
 *
 * مقيس نهار 28 دجنبر 2026: كل كلمة من [DEFAULTS] جاوبت بـ17 ولا 18 صورة،
 * وكل صورة فيها الأصلية والمصغّرة 736x.
 */
object PinKeywords {
    val DEFAULTS: List<String> = listOf("ديكور المنزل", "أزياء", "طبخ مغربي", "طبيعة", "سفر", "رياضة")

    /** أقصى عدد: لائحة طويلة كتخلي الصور ما تتشافش. */
    const val MAX = 24

    /** كلمة نظيفة، ولا null إلا ما كانتش صالحة. */
    fun clean(raw: String): String? {
        val word = raw.trim().replace(Regex("\\s+"), " ").take(40)
        return word.ifEmpty { null }
    }
}

/**
 * لائحة الكلمات فالتليفون: ملف صغير، وقراية/كتابة محصّنة.
 * ملف ما كيتقراش = الكلمات الأصلية، ماشي لائحة خاوية.
 */
class PinKeywordStore(context: Context) {
    private val file = File(context.filesDir, "nabd-pin-keywords.json")

    fun read(): List<PinKeyword> = try {
        if (!file.isFile) PinKeywords.DEFAULTS.map { PinKeyword(it) }
        else decode(file.readText()) ?: PinKeywords.DEFAULTS.map { PinKeyword(it) }
    } catch (_: Exception) {
        PinKeywords.DEFAULTS.map { PinKeyword(it) }
    }

    fun write(words: List<PinKeyword>) {
        try {
            val target = AtomicFile(file)
            val stream = target.startWrite()
            stream.write(encode(words).toByteArray())
            target.finishWrite(stream)
        } catch (_: Exception) {
            runCatching { file.delete() }
        }
    }

    companion object {
        /** اللائحة المحفوظة، ولا null إلا كان الملف ماشي ديالنا. */
        fun decode(text: String): List<PinKeyword>? = try {
            val root = JSONObject(text)
            if (root.optInt("v") != 1) null else {
                val array = root.optJSONArray("words") ?: JSONArray()
                val words = ArrayList<PinKeyword>(array.length())
                for (index in 0 until array.length()) {
                    val entry = array.optJSONObject(index) ?: continue
                    val word = PinKeywords.clean(entry.optString("w")) ?: continue
                    if (words.any { it.word.equals(word, ignoreCase = true) }) continue
                    words.add(PinKeyword(word, entry.optBoolean("a", true)))
                }
                if (words.isEmpty()) null else words
            }
        } catch (_: Exception) {
            null
        }

        fun encode(words: List<PinKeyword>): String = JSONObject()
            .put("v", 1)
            .put("words", JSONArray().apply {
                words.forEach { put(JSONObject().put("w", it.word).put("a", it.active)) }
            })
            .toString()
    }
}

/**
 * الكلمات اللي كتستعمل دابا: اللي مفعّلين. إلا طفّى كلشي، كنرجعو للكلمات الأصلية
 * باش الصور ما يغبروش من الفيد بضغطة وحدة.
 */
fun activePinKeywords(words: List<PinKeyword>): List<String> =
    words.filter { it.active }.map { it.word }.ifEmpty { PinKeywords.DEFAULTS }
