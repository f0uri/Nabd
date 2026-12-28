package app.nabd.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nabd.nativeapp.data.PinItem

/**
 * بلاطة صورة فالفيد: الصورة بنسبتها الحقيقية، اللون الغالب وراها، والعنوان فوق
 * سكريم فالقاع غير إلا كان. ما كاين حتى زر فوق البلاطة: الضغطة كتحل التفاصيل.
 */
@Composable internal fun PinTile(pin: PinItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val behind = if (pin.color != 0L) Color(pin.color) else Raised
    Box(modifier.fillMaxWidth().aspectRatio(1f / pin.ratio).clip(RoundedCornerShape(18.dp)).background(behind)
        .clickable(role = Role.Button, onClick = onClick).testTag("pin-tile")) {
        NabdImage(pin.image, pin.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        // شعار صغير: هادي هي الإحالة للمصدر، ماشي زر.
        Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { PinterestGlyph(size = 14.dp) }
        if (pin.title.isNotBlank()) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                .padding(horizontal = 8.dp, vertical = 7.dp)) {
                Text(pin.title, color = Color.White, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** هيكل عظمي فبلاصت البلاطة: الفيد كيبان عامر وهو كيحمل، ماشي نص «زيد من Pinterest». */
@Composable internal fun PinSkeleton(modifier: Modifier = Modifier, ratio: Float = 1.25f) {
    Box(modifier.fillMaxWidth().aspectRatio(1f / ratio).clip(RoundedCornerShape(18.dp)).background(Raised)) {
        ShimmerBlock(Modifier.fillMaxSize(), 0)
    }
}

/** جوج هياكل عظميين: سطر كامل فالفيد وهو كيحمل. */
@Composable internal fun PinSkeletonRow(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PinSkeleton(Modifier.weight(1f), 1.2f)
        PinSkeleton(Modifier.weight(1f), 1.45f)
    }
}

/** صف المصدر فالتفاصيل: الشعار، واللوحة ولا الكلمة، والرابط. */
@Composable internal fun PinSourceRow(pin: PinItem, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PinterestGlyph(size = 18.dp)
        Text(pin.boardName.ifBlank { "بينترست" }, color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(pin.width.toString() + "×" + pin.height, color = Muted, fontSize = 11.sp)
    }
}

/** مساحة صغيرة كتفصل بين الشعار والنص فالتفاصيل. */
@Composable internal fun PinGlyphSpace() = Box(Modifier.size(0.dp))
