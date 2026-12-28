package app.nabd.nativeapp.data

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What the reels tab remembers between launches: every clip it already showed,
 * where each hashtag had got to, and which hashtag is next.
 *
 * The clip list is what stops a reel from coming back after a restart, and the
 * cursors are what let the feed continue instead of starting the same page again.
 * It is bounded: the oldest ids fall out once the list is full, so the file can
 * never grow without end.
 */
data class ReelState(
    val seen: List<String> = emptyList(),
    val cursors: Map<String, Long> = emptyMap(),
    val turn: Int = 0
) {
    companion object {
        /** Roughly a few thousand reels of history: far more than one session, and still small. */
        const val SEEN_CAP = 4000

        /** The stored file, read literally. Anything that is not ours is an empty state, never a crash. */
        fun parse(text: String): ReelState? = try {
            val root = JSONObject(text)
            if (root.optInt("v") != 1) null else {
                val ids = LinkedHashSet<String>()
                root.optJSONArray("seen")?.let { array ->
                    for (index in 0 until array.length()) {
                        val id = array.optString(index).trim()
                        if (id.isNotEmpty()) ids.add(id)
                    }
                }
                val cursors = LinkedHashMap<String, Long>()
                root.optJSONObject("cursors")?.let { map ->
                    map.keys().forEach { name -> cursors[name] = map.optLong(name, 0L) }
                }
                ReelState(cap(ids.toList()), cursors, root.optInt("turn", 0))
            }
        } catch (_: Exception) {
            null
        }

        fun encode(state: ReelState): String = JSONObject()
            .put("v", 1)
            .put("seen", JSONArray(cap(state.seen)))
            .put("cursors", JSONObject().apply { state.cursors.forEach { (name, cursor) -> put(name, cursor) } })
            .put("turn", state.turn)
            .toString()

        /** The newest ids, at most [SEEN_CAP] of them. */
        fun cap(ids: List<String>): List<String> = if (ids.size <= SEEN_CAP) ids else ids.subList(ids.size - SEEN_CAP, ids.size)
    }
}

/** The state on disk. A file that cannot be written is a cache miss, never a broken feed. */
object ReelStateStore {
    private const val FILE = "nabd-reel-state.json"

    fun read(context: Context): ReelState = try {
        val file = File(context.filesDir, FILE)
        if (!file.isFile) ReelState() else ReelState.parse(file.readText()) ?: ReelState()
    } catch (_: Exception) {
        ReelState()
    }

    fun write(context: Context, state: ReelState) {
        try {
            val file = AtomicFile(File(context.filesDir, FILE))
            val stream = file.startWrite()
            stream.write(ReelState.encode(state).toByteArray())
            file.finishWrite(stream)
        } catch (_: Exception) {
            try { File(context.filesDir, FILE).delete() } catch (_: Exception) { }
        }
    }
}
