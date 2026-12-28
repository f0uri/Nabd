package app.nabd.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.nabd.nativeapp.data.PinItem

/**
 * تفاصيل الصورة: هيرو، صف المصدر، حفظ، تحميل، مشاركة، والصور المشابهة.
 *
 * الحفظ كيدخل فـ«محفوظاتي» فالتليفون، والتحميل كيحيّد الأصلية، والمشاركة كتشارك
 * الرابط: الصورة كتبقى عند بينترست.
 */
@Composable internal fun PinDetailScreen(pin: PinItem, saved: Boolean, related: List<PinItem>,
    onSave: () -> Unit, onDownload: () -> Unit, onShare: () -> Unit, onOpen: (PinItem) -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Canvas)) {
            LazyVerticalStaggeredGrid(columns = StaggeredGridCells.Fixed(2), modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalItemSpacing = 8.dp) {
                // الهيرو والصفحة كاملة فسطر واحد فوق البلاطات.
                item(span = androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan.FullLine, key = "hero") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f / pin.ratio.coerceIn(0.7f, 1.4f))
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (pin.color != 0L) androidx.compose.ui.graphics.Color(pin.color) else Raised)) {
                            NabdImage(pin.full.ifEmpty { pin.image }, pin.title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                        PinSourceRow(pin)
                        if (pin.title.isNotBlank()) Text(pin.title, color = TextMain, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(if (saved) "محفوظة ✓" else "حفظ", onSave, modifier = Modifier.weight(1f),
                                brush = null, height = 44.dp, fontSize = 13, testTag = "pin-save")
                            PillButton("تحميل", onDownload, modifier = Modifier.weight(1f), height = 44.dp, fontSize = 13,
                                icon = Icons.Outlined.Download, testTag = "pin-detail-download")
                            PillButton("مشاركة", onShare, modifier = Modifier.weight(1f), brush = null, height = 44.dp, fontSize = 13,
                                icon = Icons.Outlined.Share, testTag = "pin-detail-share")
                        }
                        Text("صور مشابهة", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Black)
                    }
                }
                items(related.filter { it.id != pin.id }, key = { it.id }) { other ->
                    PinTile(other, onClick = { onOpen(other) })
                }
            }
            Box(Modifier.padding(14.dp)) {
                GlassCircle(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "رجع", onClose, size = 40.dp)
            }
        }
    }
}
