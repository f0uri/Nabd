package app.nabd.nativeapp.data

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * «محفوظاتي»: مجموعة وحدة ضمنية فالتليفون، بلا لوحات فهاد النسخة.
 *
 * كتبقى فالتليفون غير الأسماء (المعرّفات)، ماشي الصور: الصورة كتبقى عند بينترست،
 * والتحميل هو اللي كيحيّدها للمعرض.
 */
class PinSavedStore(context: Context) {
    private val file = File(context.filesDir, "nabd-pin-saved.json")

    fun read(): Set<String> = try {
        if (!file.isFile) emptySet() else decode(file.readText()) ?: emptySet()
    } catch (_: Exception) {
        emptySet()
    }

    fun write(ids: Set<String>) {
        try {
            val target = AtomicFile(file)
            val stream = target.startWrite()
            stream.write(encode(ids).toByteArray())
            target.finishWrite(stream)
        } catch (_: Exception) {
            runCatching { file.delete() }
        }
    }

    companion object {
        /** أقصى عدد: المحفوظات قائمة، ماشي أرشيف. */
        const val MAX = 500

        fun decode(text: String): Set<String>? = try {
            val root = JSONObject(text)
            if (root.optInt("v") != 1) null else {
                val array = root.optJSONArray("ids") ?: JSONArray()
                val ids = LinkedHashSet<String>()
                for (index in 0 until array.length()) {
                    val id = array.optString(index).trim()
                    if (id.isNotEmpty()) ids.add(id)
                }
                ids
            }
        } catch (_: Exception) {
            null
        }

        fun encode(ids: Set<String>): String = JSONObject()
            .put("v", 1)
            .put("ids", JSONArray(ids.toList().takeLast(MAX)))
            .toString()
    }
}
