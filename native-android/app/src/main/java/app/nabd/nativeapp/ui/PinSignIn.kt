package app.nabd.nativeapp.ui

import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/**
 * الدخول لبينترست: مرة وحدة، فصفحة بينترست نفسها داخل التطبيق.
 *
 * المستخدم كيدخل بحسابو هو؛ حنا ما كنشوفوش كلمة السر، وكنقراو غير الكوكيز من
 * بعد ما يسالي، وكنحفظوها مشفرة فهاد التليفون ([app.nabd.nativeapp.data.PinSession]).
 * الكوكيز ما كتتطبعش، وما كتتصيفطش لحتى سيرڤور، وكتتحيد بالخروج.
 */
@Composable internal fun PinSignInSheet(onSignedIn: (String) -> Unit, onClose: () -> Unit) {
    var handed by remember { mutableStateOf(false) }
    /** بلاصة الراس: الـWebView كيبدا من تحتها، فما كيغطيهاش. */
    val HEADER_HEIGHT = 64.dp
    /** شريط الحالة: الراس كينزل تحتو، ما كيتقطعش عليه. */
    val STATUS_TOP = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().coerceAtLeast(24.dp)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Canvas).padding(top = STATUS_TOP)) {
            // الـWebView كياخد الشاشة بلا الراس: الراس كيتحسب فالمساحة، فالـWebView
            // ما كيغطيهش (الـWebView كيرسم فوق محتوى Compose إلا كانو فوق بعضهم).
            AndroidView(
                modifier = Modifier.fillMaxSize().padding(top = HEADER_HEIGHT).testTag("pin-signin-webview"),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = WebViewClient()
                        loadUrl("https://www.pinterest.com/login/")
                    }
                }
            )
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth().height(HEADER_HEIGHT).background(Canvas)
                .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassCircle(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "رجع", onClose, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text("الدخول لبينترست", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Black)
                    Text("مرة وحدة. الجلسة كتبقى فهاد التليفون مشفرة.", color = Muted, fontSize = 11.sp, maxLines = 1)
                }
            }
            // الكوكيز كتتقرى من جرة النظام: ملي كتدخل جلسة، كنعطيوه وكنسدّو.
            LaunchedEffect(Unit) {
                while (!handed) {
                    val cookie = runCatching { CookieManager.getInstance().getCookie("https://www.pinterest.com") }.getOrNull().orEmpty()
                    if (cookie.contains("_auth=") || cookie.contains("_pinterest_sess=")) {
                        handed = true
                        onSignedIn(cookie)
                        onClose()
                        return@LaunchedEffect
                    }
                    delay(700)
                }
            }
        }
    }
}
