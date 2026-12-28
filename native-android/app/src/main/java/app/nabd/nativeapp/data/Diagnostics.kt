package app.nabd.nativeapp.data

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * The app's own stage marks, and the last crash, so a slow start or an app that
 * closes can be read instead of guessed.
 *
 * Every mark goes to logcat under [TAG] and to a small file in the app's own
 * directory, so the trail survives the process. An uncaught exception writes the
 * trail and the stack next to it, and the next launch can show both on screen.
 * File writes happen on one background thread; a mark never touches the disk on
 * the thread that called it.
 */
object Diagnostics {
    const val TAG = "NabdStage"
    private const val TRAIL_FILE = "nabd-stages.txt"
    private const val CRASH_FILE = "nabd-crash.txt"

    /** The trail is bounded: a long session must not grow a file without end. */
    private const val MAX_TRAIL_BYTES = 48_000L
    private const val MAX_LINES = 160

    private val startedAt = SystemClock.elapsedRealtime()
    private val lines = ArrayDeque<String>()
    private val writer = Executors.newSingleThreadExecutor { runnable -> java.lang.Thread(runnable, "nabd-diagnostics").apply { isDaemon = true } }

    @Volatile private var app: Context? = null

    /** The last crash as it was written, or null when the app has not crashed. */
    @Volatile var lastCrash: String? = null
        private set

    private fun stamp(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())

    /** Install the marks and the crash recorder. Called once, before anything else. */
    fun install(context: Context) {
        val dir = context.applicationContext
        if (app != null) return
        app = dir
        lastCrash = runCatching { File(dir.filesDir, CRASH_FILE).takeIf { it.isFile }?.readText() }.getOrNull()
        // java.lang.Thread: this package has its own Thread, the chat thread.
        val previous = java.lang.Thread.getDefaultUncaughtExceptionHandler()
        java.lang.Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val text = buildString {
                append(stamp()).append(" · crash on ").append(thread.name).append('\n')
                append(error.toString()).append('\n')
                append("--- trail ---\n")
                trailLines().forEach { append(it).append('\n') }
                append("--- stack ---\n")
                append(Log.getStackTraceString(error))
            }
            runCatching { File(dir.filesDir, CRASH_FILE).writeText(text) }
            lastCrash = text
            runCatching { Log.e(TAG, "crash " + error, error) }
            if (previous != null) previous.uncaughtException(thread, error)
            else android.os.Process.killProcess(android.os.Process.myPid())
        }
        mark("process")
    }

    /** One stage, with the time since the process started. */
    fun mark(stage: String) {
        val line = "+" + (SystemClock.elapsedRealtime() - startedAt) + " ms · " + stage
        synchronized(lines) {
            lines.addLast(line)
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
        runCatching { Log.i(TAG, line) }
        val dir = app ?: return
        writer.execute {
            runCatching {
                val file = File(dir.filesDir, TRAIL_FILE)
                if (file.length() > MAX_TRAIL_BYTES) file.delete()
                file.appendText(line + "\n")
            }
        }
    }

    /** The marks of this process, newest last. */
    fun trailLines(): List<String> = synchronized(lines) { lines.toList() }

    fun trail(): String = trailLines().joinToString("\n")

    /** Everything a person could send: the trail, and the last crash when there is one. */
    fun report(): String = buildString {
        append("نبض · تشخيص\n")
        append("version ").append(app?.let { runCatching { it.packageManager.getPackageInfo(it.packageName, 0).versionName }.getOrNull() }.orEmpty()).append('\n')
        append("--- frames ---\n").append(frameSummary()).append('\n')
        append("--- stages ---\n")
        append(trail()).append('\n')
        lastCrash?.let { append("--- last crash ---\n").append(it).append('\n') }
    }

    /** Hide the last crash from the app without losing the file on disk. */
    fun dismissCrash() { lastCrash = null }

    // ---- frame timings: smoothness as a number, not a feeling -----------------

    private val frameLock = Any()
    private var frames = 0L
    private var slow16 = 0L
    private var slow32 = 0L
    private var worstNs = 0L

    @Volatile private var screenName = "start"

    /** Which screen the frames below belong to. */
    fun screen(name: String) {
        if (name == screenName) return
        screenName = name
        mark("screen " + name)
    }

    /** Count every frame the window draws, and how many went over a frame or two. */
    fun frames(window: android.view.Window) {
        if (android.os.Build.VERSION.SDK_INT < 24) return
        val thread = android.os.HandlerThread("nabd-frames").apply { start() }
        window.addOnFrameMetricsAvailableListener({ _, metrics, _ ->
            val ns = metrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION)
            synchronized(frameLock) {
                frames += 1
                if (ns > 16_000_000L) slow16 += 1
                if (ns > 32_000_000L) slow32 += 1
                if (ns > worstNs) worstNs = ns
            }
        }, android.os.Handler(thread.looper))
    }

    /** One line of frame numbers for the current screen. */
    fun frameSummary(): String = synchronized(frameLock) {
        "frames " + frames + " · over16ms " + slow16 + " · over32ms " + slow32 + " · worst " + (worstNs / 1_000_000) + " ms · screen " + screenName
    }
}
