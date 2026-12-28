package app.nabd.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.nabd.nativeapp.data.PinKeywords
import app.nabd.nativeapp.data.PinKeyword

/**
 * كلمات بينترست: اللائحة اللي كيدور عليها الفيد، بيد المستخدم.
 *
 * الصور اللي كتجي فالفيد كتجي من هاد الكلمات، وكل كلمة هي صفحة وحدة فالبحث
 * العام ديال بينترست (ما كاين حتى تصفح). الكلمة الجديدة كتدخل نيشان، واللي
 * كتحيّد كتخرج نيشان، وكلشي كتبقى فالتليفون من بعد ما يسد التطبيق.
 */
@Composable internal fun PinKeywordsScreen(keywords: List<PinKeyword>, busy: Boolean,
    onAdd: (String) -> Unit, onRemove: (String) -> Unit, onToggle: (String) -> Unit, onClose: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    val active = keywords.count { it.active }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Canvas)) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassCircle(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "رجع", onClose, size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text("كلمات بينترست", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Black)
                        Text("الصور اللي كتزيد فالفيد كتجي من هاد الكلمات.", color = Muted, fontSize = 11.5.sp)
                    }
                }
                GlassCard(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NabdField(draft, { draft = it }, "كلمة جديدة (بحال: نباتات)", Modifier.weight(1f),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Done))
                        PillButton("زيد", {
                            val word = PinKeywords.clean(draft)
                            if (word != null) { onAdd(word); draft = "" }
                        }, enabled = draft.isNotBlank() && !busy && keywords.size < PinKeywords.MAX, height = 44.dp, fontSize = 13,
                            icon = Icons.Outlined.Search, testTag = "pin-keyword-add")
                    }
                }
                if (keywords.size >= PinKeywords.MAX) {
                    Text("وصلتي للحد: " + PinKeywords.MAX + " كلمة.", color = Muted, fontSize = 11.5.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
                }
                // كل الكلمات مطفيين: الفيد كيرجع للكلمات الأصلية، وهادشي مكتوب هنا ماشي مخبّي.
                if (active == 0) {
                    Text("كل الكلمات مطفيين، فالفيد كيستعمل الكلمات الأصلية: " + PinKeywords.DEFAULTS.joinToString("، ") + ".",
                        color = AccentLight, fontSize = 11.5.sp, lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
                }
                if (keywords.isEmpty()) {
                    EmptyState(Icons.Outlined.Search, "ما كاينة حتى كلمة",
                        "زيد كلمة وحدة على الأقل باش الصور ترجع للفيد.",
                        modifier = Modifier.padding(horizontal = 12.dp))
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 6.dp, bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(keywords, key = { it.word }) { keyword ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).background(Raised, androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(keyword.word, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text(if (keyword.active) "فالدوران" else "مطفي", color = if (keyword.active) Accent else Muted, fontSize = 11.sp)
                                }
                                PillButton(if (keyword.active) "طفّي" else "شعّل", { onToggle(keyword.word) },
                                    brush = null, height = 34.dp, fontSize = 12, testTag = "pin-keyword-toggle")
                                GlassCircle(Icons.Outlined.Close, "حيّد " + keyword.word, { onRemove(keyword.word) }, size = 34.dp, tint = Muted)
                            }
                        }
                    }
                }
            }
        }
    }
}
