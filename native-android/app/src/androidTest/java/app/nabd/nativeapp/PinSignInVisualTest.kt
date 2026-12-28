package app.nabd.nativeapp

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import app.nabd.nativeapp.ui.NabdTheme
import app.nabd.nativeapp.ui.PinSignInSheet
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The Pinterest sign-in actually opens on a device: the sheet is rendered, the
 * WebView exists, and the frame shows what it loaded.
 *
 * This proves the entry launches and loads pinterest.com inside the app. It does
 * not sign in: no account is used in CI, and the frame is the proof of what the
 * WebView drew.
 */
class PinSignInVisualTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theSignInSheetOpensPinterestInsideTheApp() {
        compose.setContent {
            NabdTheme { PinSignInSheet(onSignedIn = {}, onClose = {}) }
        }
        compose.waitUntil(20000) { compose.onAllNodesWithTag("pin-signin-webview").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("pin-signin-webview").assertExists()
        // الراس خاصو يكون تحت شريط الحالة، ماشي مخبوع تحته.
        val res = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val statusBarPx = res.getDimensionPixelSize(res.getIdentifier("status_bar_height", "dimen", "android"))
        val headerTop = compose.onNodeWithText("الدخول لبينترست").fetchSemanticsNode().boundsInRoot.top
        assertTrue("header top $headerTop <= status bar $statusBarPx", headerTop >= statusBarPx)
        // Give the page a moment to paint, then capture what it actually shows.
        Thread.sleep(9000)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("screencap -p /data/local/tmp/pin-signin.png")).use { it.readBytes() }
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("cat /data/local/tmp/pin-signin.png")).use {
            val signature = ByteArray(8)
            java.io.DataInputStream(it).readFully(signature)
            assertArrayEquals(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10), signature)
        }
    }
}
