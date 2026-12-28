package app.nabd.nativeapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.nabd.nativeapp.data.PinItem

private val PinterestRed = Color(0xFFE60023)

/**
 * شعار Pinterest: دائرة حمرا وحرف P أبيض. مرسوم بـ Canvas —
 * ما كيحتاج حتى صورة، وهو **العلامة الوحيدة** ديال Pinterest فالواجهة:
 * ما كاين لا راس كبير، لا زر كبير، لا علامة مائية على الصور.
 */
@Composable
fun PinterestGlyph(modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        drawCircle(color = PinterestRed, radius = w / 2f)
        // الساق + الكأس: بجوج بيض، والاتحاد ديالهوم كيعطي حرف P.
        val path = Path()
        path.addRect(Rect(Offset(w * 0.36f, w * 0.24f), Size(w * 0.10f, w * 0.54f)))
        path.addOval(Rect(Offset(w * 0.335f, w * 0.21f), Size(w * 0.33f, w * 0.31f)))
        drawPath(path = path, color = Color.White)
    }
}

/**
 * صورة فالفيد: الصورة والعنوان، وتحتها شعار Pinterest صغير هو **الإحالة للمصدر**.
 * الضغطة على الصورة كتحل المعرض داخل التطبيق، و«تحميل» كتحيّد الأصلية.
 */
@Composable
fun PinCard(pin: PinItem, saved: Boolean, onOpen: () -> Unit, onDownload: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            .background(Raised, RoundedCornerShape(24.dp))
            .testTag("pin-card"),
    ) {
        if (!pin.image.isNullOrBlank()) {
            // الصورة البعيدة كتدوز من NabdImage: نفس الكاش ديال باقي الصور.
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f)
                    .clickable(role = Role.Button, onClick = onOpen),
            ) {
                NabdImage(pin.image, pin.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(pin.title, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // العلامة الوحيدة ديال Pinterest: شعار صغير تحت الصورة.
                PinterestGlyph(modifier = Modifier.testTag("pin-source-logo"), size = 16.dp)
                Text(pin.boardName.ifBlank { "Pinterest" }, color = Muted, fontSize = 12.sp,
                    maxLines = 1, modifier = Modifier.weight(1f))
                Text(
                    if (saved) "تحيّدات ✓" else "تحميل",
                    color = if (saved) Gold else TextMain,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(enabled = !saved, role = Role.Button, onClick = onDownload)
                        .padding(horizontal = 8.dp, vertical = 4.dp).testTag("pin-download"),
                )
            }
        }
    }
}

/**
 * معرض الصور: كيتحل من الضغطة على صورة، وكيدور على الصور اللي فالفيد —
 * ماشي على وحدة براسها. التحميل كيحيّد الأصلية، والسد كيرجع للفيد.
 */
@Composable
internal fun PinViewer(pins: List<PinItem>, startId: String, saved: Set<String>,
    onDownload: (PinItem) -> Unit, onClose: () -> Unit) {
    if (pins.isEmpty()) return
    val start = pins.indexOfFirst { it.id == startId }.takeIf { it >= 0 } ?: 0
    val pager = rememberPagerState(initialPage = start) { pins.size }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xF2000000))) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(),
                key = { index -> pins.getOrNull(index)?.id ?: "pin-$index" }) { index ->
                val pin = pins.getOrNull(index)
                if (pin != null) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 56.dp), contentAlignment = Alignment.Center) {
                        NabdImage(pin.full.ifEmpty { pin.image }, pin.title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(14.dp)) {
                GlassCircle(Icons.Outlined.Close, "سد المعرض", onClose, size = 40.dp)
            }
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text((pager.currentPage + 1).toString() + " / " + pins.size, color = Color(0xCCFFFFFF), fontSize = 12.sp)
                val current = pins.getOrNull(pager.currentPage)
                if (current != null) {
                    PillButton(if (current.id in saved) "تحيّدات ✓" else "تحميل الصورة",
                        { onDownload(current) }, enabled = current.id !in saved, height = 44.dp, fontSize = 13,
                        testTag = "pin-viewer-download")
                }
                current?.title?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = Color(0xAAFFFFFF), fontSize = 11.5.sp, textAlign = TextAlign.Center,
                        maxLines = 2, modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp))
                }
            }
        }
    }
}
