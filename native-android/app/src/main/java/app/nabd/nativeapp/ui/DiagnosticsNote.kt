package app.nabd.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nabd.nativeapp.data.Diagnostics

/**
 * The last crash, on screen, where it can be read and sent.
 *
 * A build that closes on someone is unusable and silent; this note names the
 * exception and carries the stage marks with it, so the next report is a
 * screenshot instead of another round of guessing. It draws nothing at all when
 * the app has not crashed.
 */
@Composable internal fun CrashNote(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val reported = remember { Diagnostics.lastCrash }
    var shown by remember { mutableStateOf(reported != null) }
    if (!shown || reported == null) return
    val first = remember(reported) { reported.lineSequence().drop(1).firstOrNull { it.isNotBlank() }.orEmpty() }
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AccentLight.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("التطبيق خرج آخر مرة", color = AccentLight, fontSize = 12.5.sp, fontWeight = FontWeight.Black)
                Text(first.ifBlank { "بلا تفصيل" }, color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            PillButton("نسخ", {
                clipboard.setText(AnnotatedString(Diagnostics.report()))
                android.widget.Toast.makeText(context, "تنسخ التشخيص", android.widget.Toast.LENGTH_SHORT).show()
            }, brush = null, height = 34.dp, fontSize = 12)
            PillButton("خبي", { shown = false; Diagnostics.dismissCrash() }, brush = null, height = 34.dp, fontSize = 12)
        }
    }
}
