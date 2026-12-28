package app.nabd.nativeapp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.ParcelFileDescriptor
import android.util.Base64
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import app.nabd.nativeapp.data.FeedPost
import app.nabd.nativeapp.data.Person
import app.nabd.nativeapp.data.PinItem
import app.nabd.nativeapp.data.Snapshot
import app.nabd.nativeapp.data.isoDate
import app.nabd.nativeapp.ui.Canvas as NabdCanvas
import app.nabd.nativeapp.ui.FeedContent
import app.nabd.nativeapp.ui.HomeDock
import app.nabd.nativeapp.ui.HomeHeader
import app.nabd.nativeapp.ui.NabdTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * The home grid as the app actually draws it, on a device, with a fixed fixture.
 *
 * This is the frame the design is judged on: it is the real composables, real
 * stagger, real aspect ratios and the real full-width post, not a mock. The frame
 * is written to /data/local/tmp and the CI job pulls it.
 */
class PinGridVisualTest {
    @get:Rule val compose = createComposeRule()

    /** A flat picture in one colour, so the fixture never depends on the network. */
    private fun swatch(red: Int, green: Int, blue: Int, label: String): String {
        val bitmap = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(red, green, blue))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 42f; textAlign = Paint.Align.CENTER }
        canvas.drawText(label, 60f, 96f, paint)
        val bytes = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        bitmap.recycle()
        return "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }

    private fun pins(): List<PinItem> = listOf(
        PinItem("p1", "صالون صغير بلون هادي", swatch(58, 74, 62, "1"), swatch(58, 74, 62, "1"), "https://www.pinterest.com/pin/p1/", "ديكور المنزل", 236, 314, 0xFF3A4A3E),
        PinItem("p2", "نباتات فالدار", swatch(96, 120, 88, "2"), swatch(96, 120, 88, "2"), "https://www.pinterest.com/pin/p2/", "نباتات", 236, 236, 0xFF607858),
        PinItem("p3", "", swatch(150, 120, 90, "3"), swatch(150, 120, 90, "3"), "https://www.pinterest.com/pin/p3/", "ديكور المنزل", 236, 354, 0xFF96785A),
        PinItem("p4", "مطبخ خشب", swatch(120, 96, 70, "4"), swatch(120, 96, 70, "4"), "https://www.pinterest.com/pin/p4/", "طبخ مغربي", 236, 295, 0xFF78604A),
        PinItem("p5", "ضوء طبيعي", swatch(200, 190, 170, "5"), swatch(200, 190, 170, "5"), "https://www.pinterest.com/pin/p5/", "طبيعة", 236, 354, 0xFFC8BEAE),
        PinItem("p6", "سفرة صغيرة", swatch(70, 90, 110, "6"), swatch(70, 90, 110, "6"), "https://www.pinterest.com/pin/p6/", "ديكور المنزل", 236, 200, 0xFF465A6E),
    )

    private fun render() {
        val me = Person("a".repeat(32), "حساب اختبار", "visual_test", "", swatch(40, 73, 64, "ن"), false)
        val post = FeedPost("b".repeat(32), me, "منشور كامل العرض كيبقى بحال ما كان: التفاعلات والتعليقات والقائمة.",
            isoDate(System.currentTimeMillis() - 7200000), null, 1f, "love", 3, emptyList())
        compose.setContent {
            NabdTheme {
                Scaffold(containerColor = NabdCanvas,
                    topBar = { HomeHeader(false, null, false, "", {}, {}, {}, {}, {}) },
                    bottomBar = { HomeDock("home") {} }) { padding ->
                    FeedContent(
                        snapshot = Snapshot(me, listOf(post), listOf(me), emptyList()),
                        stories = emptyList(), busy = false, filter = "all", search = "",
                        modifier = Modifier.padding(padding),
                        onFilter = {}, onCompose = {}, onRefresh = {}, onNewStory = {}, onStory = {},
                        onLike = {}, onComments = {}, onDelete = {}, onReact = { _, _ -> }, onShare = {},
                        pins = pins(), savedPins = setOf("p2"), onOpenPin = {}, onDownloadPin = {})
                }
            }
        }
    }

    private fun capture(name: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("screencap -p /data/local/tmp/$name")).use { it.readBytes() }
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("cat /data/local/tmp/$name")).use {
            val signature = ByteArray(8)
            java.io.DataInputStream(it).readFully(signature)
            assertArrayEquals(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10), signature)
        }
    }

    @Test fun theGridDrawsPinsAndAFullWidthPostAndCapturesTheFrame() {
        render()
        // The top of the feed: stories, the composer, and the full-width post.
        compose.onNodeWithTag("native-feed").assertIsDisplayed()
        capture("pin-grid-post.png")
        // Then the grid itself: the staggered tiles are below the fold on a phone.
        compose.onNodeWithTag("native-feed").performScrollToNode(hasTestTag("pin-tile"))
        compose.waitUntil(15000) { compose.onAllNodesWithTag("pin-tile").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag("pin-tile")[0].assertIsDisplayed()
        capture("pin-grid.png")
    }
}
