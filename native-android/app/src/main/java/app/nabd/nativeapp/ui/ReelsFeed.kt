package app.nabd.nativeapp.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ModeComment
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.onSizeChanged
import app.nabd.nativeapp.BuildConfig
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.nabd.nativeapp.data.Person
import app.nabd.nativeapp.data.formatCount
import app.nabd.nativeapp.data.REEL_SOURCE_TIKTOK
import app.nabd.nativeapp.data.REEL_SOURCE_INSTAGRAM
import app.nabd.nativeapp.data.REELS_SOURCE
import app.nabd.nativeapp.data.ReelsSource
import app.nabd.nativeapp.data.InstagramTopics
import app.nabd.nativeapp.data.TikTokClip
import app.nabd.nativeapp.data.ReelComment
import app.nabd.nativeapp.data.ReelItem
import app.nabd.nativeapp.data.ReelLibrary
import app.nabd.nativeapp.data.ReelPreview
import app.nabd.nativeapp.data.TikTokLibrary
import app.nabd.nativeapp.data.TikTokPreview
import app.nabd.nativeapp.data.findReel
import app.nabd.nativeapp.data.findTikTok
import app.nabd.nativeapp.data.publishedReelKey
import android.content.Intent

private val REEL_STAGE = Color(0xFF05070D)

/** One page of the tab: a reel published inside نبض, or a clip chosen from TikTok. */
private data class ReelPage(val item: ReelItem, val clip: TikTokClip? = null)

/**
 * The reels tab: one clip per screen, snapped vertically, playing only the one
 * that is in front of the eyes. Every number on it is a real نبض number — a clip
 * nobody pulsed shows zero, never a borrowed figure.
 */
@Composable internal fun ReelsScreen(
    me: Person, reels: List<ReelItem>, clips: List<TikTokClip>, pulses: Map<String, Int>,
    comments: Map<String, List<ReelComment>>, myPulses: Map<String, String>, busy: Boolean, loading: Boolean,
    modifier: Modifier = Modifier, error: String? = null,
    query: String? = null, note: String? = null, searching: Boolean = false,
    onSearch: (String) -> Unit = {}, onClearSearch: () -> Unit = {},
    onPulse: (ReelItem) -> Unit, onComment: (ReelItem, String) -> Unit, onShare: (ReelItem) -> Unit,
    onPublish: () -> Unit, onRefresh: () -> Unit,
    onMore: () -> Unit = {}, onDropClip: (String) -> Unit = {}
) {
    val pages = remember(reels, clips, pulses, comments, myPulses) {
        val discovery = clips.map { clip ->
            val key = publishedReelKey(clip.id)
            // A discovery clip carries the id prefix of the source it came from.
            val source = if (clip.id.startsWith("ig:")) REEL_SOURCE_INSTAGRAM else REEL_SOURCE_TIKTOK
            ReelPage(ReelItem(key, source, clip.url, "", clip.thumbnail, clip.author, null, clip.title,
                "", pulses[key] ?: 0, myPulses[key], comments[key].orEmpty()), clip)
        }
        reels.map { ReelPage(it) } + discovery
    }
    var active by remember { mutableStateOf(true) }
    var searchOpen by remember { mutableStateOf(false) }
    // A search that resolved closes its sheet; one that found nothing keeps it open with the reason.
    LaunchedEffect(query) { if (query != null) searchOpen = false }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val watch = LifecycleEventObserver { _, event ->
            active = when (event) { Lifecycle.Event.ON_RESUME -> true; Lifecycle.Event.ON_PAUSE -> false; else -> active }
        }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch) }
    }
    Box(modifier.fillMaxSize().background(REEL_STAGE).testTag("reels-screen")) {
        if (pages.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    loading -> ShimmerBlock(Modifier.fillMaxSize(), 0)
                    // A source that refused says so in Arabic and offers the retry; it is never a blank tab.
                    error != null -> EmptyState(Icons.Outlined.LocalFireDepartment, "الريلزات ما وصلوش", error,
                        modifier = Modifier.padding(horizontal = 20.dp),
                        action = { PillButton("عاود المحاولة", onRefresh, brush = null, height = 42.dp, fontSize = 13, icon = Icons.Outlined.Refresh) })
                    else -> EmptyState(Icons.Outlined.LocalFireDepartment,
                        if (query != null) "ما كايناش مقاطع فـ«$query»" else "ما كايناش ريلزات دابا",
                        if (query != null) "جرّب موضوع آخر، ولا رجع للريلزات." else
                            if (REELS_SOURCE == ReelsSource.INSTAGRAM)
                                "الريلزات اللي كينشروها الناس غيبانو هنا، ومعاهم مقاطع من إنستغرام."
                            else "الريلزات اللي كينشروها الناس غيبانو هنا، ومعاهم مقاطع من تيك توك.",
                        modifier = Modifier.padding(horizontal = 20.dp))
                }
            }
        } else {
            val pager = rememberPagerState { pages.size }
            // The next page is fetched before the last one is reached, so the swipe never waits on the network.
            LaunchedEffect(pager.currentPage, pages.size) {
                if (pages.isNotEmpty() && pager.currentPage >= pages.size - 2) onMore()
            }
            // A clip that dies leaves the list while the pager is showing it, so an index is
            // read defensively: a shrinking list must never index past its end.
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { index -> pages.getOrNull(index)?.item?.key ?: "page-$index" }) { index ->
                val page = pages.getOrNull(index)
                if (page != null) ReelStage(page = page, me = me, playing = active && index == pager.currentPage, busy = busy,
                    onPulse = onPulse, onComment = onComment, onShare = onShare,
                    onDead = { page.clip?.let { clip -> onDropClip(clip.id) } })
            }
        }
        Row(Modifier.padding(top = 34.dp, start = 14.dp, end = 14.dp).align(Alignment.TopStart),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (query != null) PillButton(query, onClearSearch, brush = null, height = 38.dp, fontSize = 12, icon = Icons.Outlined.Close)
            else PillButton("ريلز جديد", onPublish, brush = null, height = 38.dp, fontSize = 12, icon = Icons.Outlined.Add)
            GlassCircle(Icons.Outlined.Refresh, "تحديث الريلزات", onRefresh, enabled = !busy, size = 38.dp)
            GlassCircle(Icons.Outlined.Search, "بحث فالريلزات", { searchOpen = true }, size = 38.dp)
        }
    }
    if (searchOpen) ReelSearchSheet(searching, note, query, close = { searchOpen = false },
        submit = { onSearch(it) }, clear = { onClearSearch(); searchOpen = false })
}

/**
 * The media stream this tab asks for: music and movie, at full gain, with the
 * listener that tells the player when another app took the sound away.
 */
private fun soundRequest(listener: AudioManager.OnAudioFocusChangeListener): AudioFocusRequest =
    AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build())
        .setOnAudioFocusChangeListener(listener)
        .build()

/** A prepare that has not answered by now is a failure, not a shimmer that stays for ever. */
private const val PREPARE_TIMEOUT_MS = 12_000L

/**
 * One clip, streamed straight from the link it was published with: no copy is
 * ever made, it plays at full volume from the first frame, and it loops for as
 * long as it is in front of the eyes. While it plays it holds the media stream,
 * so another app's sound is not left running underneath it, and it stops the
 * moment that stream is taken away instead of playing silently.
 *
 * 2.9.29: the media is opened only once the surface exists and has a size. It used
 * to be opened inside the view factory, i.e. against a view that had not been laid
 * out yet — and the first page of the tab is the one page that is always composed
 * during the first layout of the screen. A clip that still cannot play after one
 * automatic retry is reported dead, so the tab moves on instead of leaving a
 * broken page at the top.
 */
@Composable private fun ClipPlayer(url: String, key: String, playing: Boolean, onDead: () -> Unit, modifier: Modifier = Modifier) {
    var attempt by remember(key) { mutableIntStateOf(0) }
    var failed by remember(key, attempt) { mutableStateOf(false) }
    var ready by remember(key, attempt) { mutableStateOf(false) }
    var sized by remember(key, attempt) { mutableStateOf(false) }
    var opened by remember(key, attempt) { mutableStateOf(false) }
    var autoRetried by remember(key) { mutableStateOf(false) }
    var reported by remember(key) { mutableStateOf(false) }
    var view by remember(key) { mutableStateOf<VideoView?>(null) }
    /** Another app took the stream: this clip stops rather than playing without a sound. */
    var silenced by remember(key) { mutableStateOf(false) }
    val host = LocalContext.current
    val audio = remember(host) { host.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val listener = remember(key) { AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> silenced = true
            AudioManager.AUDIOFOCUS_GAIN -> silenced = false
        }
    } }
    val request = remember(listener) { soundRequest(listener) }
    // The surface first, the media second: never the other way round.
    LaunchedEffect(sized, view, opened) {
        val target = view ?: return@LaunchedEffect
        if (!sized || opened) return@LaunchedEffect
        opened = true
        runCatching { target.setVideoURI(Uri.parse(url)) }
    }
    LaunchedEffect(playing, ready, view, failed, silenced) {
        val target = view ?: return@LaunchedEffect
        if (failed) return@LaunchedEffect
        if (playing && ready && !silenced) target.start() else target.pause()
    }
    // Nothing answered in time: that is a failure the card can show and retry.
    LaunchedEffect(key, attempt, playing) {
        if (!playing) return@LaunchedEffect
        delay(PREPARE_TIMEOUT_MS)
        if (!ready && !failed) failed = true
    }
    // One automatic retry, then the clip is reported dead so the feed replaces it.
    LaunchedEffect(failed, attempt) {
        if (!failed) return@LaunchedEffect
        if (!autoRetried) {
            autoRetried = true
            delay(1200)
            attempt += 1
        } else if (!reported) {
            reported = true
            onDead()
        }
    }
    // The clip owns the media stream while it plays and hands it back when it leaves.
    DisposableEffect(audio, request, playing, silenced) {
        val wanted = audio != null && playing && !silenced
        val held = wanted && runCatching {
            audio?.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
        onDispose { if (held) runCatching { audio?.abandonAudioFocusRequest(request) } }
    }
    Box(modifier.fillMaxSize().background(REEL_STAGE)) {
        key(attempt) {
            AndroidView(factory = { context ->
                VideoView(context).apply {
                    setOnPreparedListener { media ->
                        media.isLooping = true
                        // Full volume on creation: the tab has no mute switch any more.
                        media.setVolume(1f, 1f)
                        ready = true
                    }
                    setOnErrorListener { _, what, extra ->
                        // Debug builds keep the reason: a dead link and a dead surface look the same on screen.
                        if (BuildConfig.DEBUG) android.util.Log.i("NabdReel",
                            "media failed what=" + what + " extra=" + extra + " host=" + Uri.parse(url).host)
                        failed = true
                        true
                    }
                }
            }, modifier = Modifier.fillMaxSize().onSizeChanged { if (it.width > 0 && it.height > 0) sized = true },
                update = { created -> view = created })
        }
        DisposableEffect(key, attempt) { onDispose { view?.stopPlayback() } }
        if (!ready && !failed) ShimmerBlock(Modifier.matchParentSize(), 0)
        if (failed) Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("تعذر تشغيل هذا المقطع", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                PillButton("إعادة المحاولة", { autoRetried = false; attempt++ }, brush = null, height = 40.dp, fontSize = 13, icon = Icons.Outlined.Refresh)
            }
        }
    }
}

@Composable private fun ReelStage(page: ReelPage, me: Person, playing: Boolean, busy: Boolean,
    onPulse: (ReelItem) -> Unit, onComment: (ReelItem, String) -> Unit, onShare: (ReelItem) -> Unit,
    onDead: () -> Unit) {
    val item = page.item
    var commentsOpen by remember(item.key) { mutableStateOf(false) }
    var sharing by remember(item.key) { mutableStateOf(false) }
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(REEL_STAGE)) {
        when {
            page.clip != null -> if (page.clip.play.startsWith("https://")) ClipPlayer(page.clip.play, item.key, playing, onDead)
                else TikTokPlayer(page.clip.id, Modifier.fillMaxSize())
            item.video.startsWith("https://") -> ClipPlayer(item.video, item.key, playing, onDead)
            findTikTok(item.ref) != null -> findTikTok(item.ref)?.let { ref ->
                val id by produceState<String?>(null, ref.raw) { value = runCatching { TikTokLibrary.resolve(ref) }.getOrNull() }
                if (id == null) ReelPoster(item) else TikTokPlayer(id!!, Modifier.fillMaxSize())
            }
            findReel(item.ref) != null -> findReel(item.ref)?.let { ref -> ReelPlayer(ref, Modifier.fillMaxSize()) }
            else -> ReelPoster(item)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x66000000), Color.Transparent, Color.Transparent, Color(0x99000000)))))
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 118.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            RailAction(Icons.Outlined.LocalFireDepartment, item.pulses, "نبضة", item.pulse != null) { onPulse(item) }
            RailAction(Icons.Outlined.ModeComment, item.comments.size, "تعليق", false) { commentsOpen = true }
            RailAction(Icons.AutoMirrored.Outlined.Send, 0, "مشاركة", false) { sharing = true }
        }
    }
    if (commentsOpen) ReelCommentsSheet(item, me, busy, close = { commentsOpen = false }, send = { onComment(item, it) })
    if (sharing) ReelShareSheet(item, close = { sharing = false }, open = {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.ref)).addCategory(Intent.CATEGORY_BROWSABLE)) } })
}

/**
 * One action of the side rail. The stage is dark in every theme, so the circle is a
 * dark scrim with a white glyph: it used to take the theme's raised surface, which is
 * near white in light mode, and a white icon on a near-white circle is invisible.
 */
@Composable private fun RailAction(icon: androidx.compose.ui.graphics.vector.ImageVector, count: Int, label: String,
    active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val press = rememberPress()
        // 55% black: white stays legible even over a white video (about 4.4:1), and it is
        // still a scrim rather than a plate.
        Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0x8C000000))
            .border(1.dp, Color(0x40FFFFFF), CircleShape)
            .pressClick(press = press, onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = if (active) Color(0xFFFF4D6D) else Color.White, modifier = Modifier.size(23.dp))
        }
        Text(if (count > 0) formatCount(count.toLong()) else "", color = Color.White, fontSize = 11.5.sp,
            fontWeight = FontWeight.Black,
            style = TextStyle(shadow = Shadow(color = Color(0xCC000000), blurRadius = 8f)))
    }
}

/** A published reel whose video lives on another service: the cover and one open button. */
@Composable private fun ReelPoster(item: ReelItem) {
    Box(Modifier.fillMaxSize().background(REEL_STAGE), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 30.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (item.cover.startsWith("https://")) NabdImage(item.cover, "غلاف الريلز", Modifier.fillMaxWidth().aspectRatio(9f / 16f).clip(RoundedCornerShape(22.dp)))
            else Box(Modifier.size(76.dp).clip(CircleShape).background(Accent.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
                PlayGlyph(Modifier.size(30.dp), Accent)
            }
            Text(item.authorName, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        }
    }
}

/** Comments of one reel, in the same glass sheet the posts use. */
@Composable private fun ReelCommentsSheet(item: ReelItem, me: Person, busy: Boolean, close: () -> Unit, send: (String) -> Unit) {
    var text by remember(item.key) { mutableStateOf("") }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(WindowDim), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(CardFill).border(1.dp, GlassEdge, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("التعليقات", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Black)
                    Text("${formatCount(item.comments.size.toLong())} تعليق", color = Muted, fontSize = 12.sp)
                }
                if (item.comments.isEmpty()) EmptyState(Icons.Outlined.ModeComment, "ما كايناش تعليقات", "كن أول واحد يعلّق على هاد الريلز.",
                    modifier = Modifier.padding(horizontal = 16.dp))
                else LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(item.comments, key = { it.id }) { comment ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Raised).padding(12.dp)
                            .then(if (comment.pending) Modifier.alpha(.7f) else Modifier), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Avatar(comment.author, 26)
                                PersonName(comment.author, size = 13)
                                Text(if (comment.failed) "تعذّر الإرسال" else relativePostDate(comment.date), color = if (comment.failed) AccentLight else Muted, fontSize = 10.5.sp)
                            }
                            Text(comment.text, color = TextMain, fontSize = 13.5.sp, lineHeight = 19.sp)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NabdField(text, { text = it }, "اكتب تعليقاً…", Modifier.weight(1f),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Send))
                    GlassCircle(Icons.AutoMirrored.Outlined.Send, "إرسال",
                        { if (text.isNotBlank()) { send(text); text = "" } }, enabled = text.isNotBlank(), size = 44.dp, tint = Accent)
                }
            }
        }
    }
}

/**
 * Searching the reels: a hashtag, the same source and the same rule as the tab —
 * nothing that was already shown comes back. The answer to a word that matches
 * nothing is a line in this sheet, never an empty screen behind it.
 */
@Composable private fun ReelSearchSheet(searching: Boolean, note: String?, current: String?, close: () -> Unit,
    submit: (String) -> Unit, clear: () -> Unit) {
    var term by remember { mutableStateOf("") }
    Dialog(onDismissRequest = { if (!searching) close() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(WindowDim), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                GlassCard(radius = 26.dp) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("بحث فالريلزات", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Text(
                            if (REELS_SOURCE == ReelsSource.INSTAGRAM)
                                "كتب موضوع (بحال: " + InstagramTopics.NAMES.take(3).joinToString("، ") + ") ونعرضو ليك مقاطعه."
                            else "كتب هاشتاغ (بحال: مراكش، كازا، اكسبلور) ونعرضو ليك مقاطعو.",
                            color = Muted, fontSize = 12.5.sp, lineHeight = 19.sp)
                        NabdField(term, { term = it }, if (REELS_SOURCE == ReelsSource.INSTAGRAM) "الموضوع" else "الهاشتاغ", Modifier.fillMaxWidth(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search))
                        if (searching) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("جارٍ البحث…", color = Muted, fontSize = 12.sp)
                        }
                        if (note != null) Text(note, color = AccentLight, fontSize = 12.sp, lineHeight = 18.sp)
                        if (current != null && note == null && !searching) Text("كنت كتشوف: «$current»", color = Muted, fontSize = 11.5.sp)
                        PillButton("بحث", { submit(term) }, modifier = Modifier.fillMaxWidth(),
                            enabled = term.isNotBlank() && !searching, height = 46.dp, fontSize = 14, icon = Icons.Outlined.Search)
                        if (current != null) PillButton("رجع للريلزات", { if (!searching) clear() }, modifier = Modifier.fillMaxWidth(),
                            brush = null, height = 44.dp, fontSize = 13, icon = Icons.Outlined.Close)
                        PillButton("إغلاق", { if (!searching) close() }, modifier = Modifier.fillMaxWidth(), brush = null, height = 44.dp, fontSize = 13)
                    }
                }
            }
        }
    }
}

/** Sharing a reel outside the app, with the link itself as the message. */
@Composable private fun ReelShareSheet(item: ReelItem, close: () -> Unit, open: () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(WindowDim), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                GlassCard(radius = 26.dp) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("مشاركة الريلز", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Text("الفيديو كيبقى عند الخدمة اللي نشراتو؛ نبض كيشارك الرابط فقط.", color = Muted, fontSize = 12.5.sp, lineHeight = 19.sp)
                        PillButton("فتح الرابط", { open(); close() }, modifier = Modifier.fillMaxWidth(), height = 46.dp, fontSize = 14)
                        PillButton("إغلاق", close, modifier = Modifier.fillMaxWidth(), brush = null, height = 46.dp, fontSize = 14)
                    }
                }
            }
        }
    }
}

/**
 * Publishing a reel: the link travels, the video stays with the service that
 * owns it. The bar is honest about what it is — a vault write, not a file upload.
 */
@Composable internal fun ReelComposer(busy: Boolean, close: () -> Unit, publish: (String, String) -> Unit) {
    var link by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<ReelPreview?>(null) }
    var looking by remember { mutableStateOf(false) }
    val ref = remember(link) { findReel(link) }
    val tiktokRef = remember(link) { findTikTok(link) }
    var tiktokId by remember { mutableStateOf<String?>(null) }
    var tiktok by remember { mutableStateOf<TikTokPreview?>(null) }
    LaunchedEffect(link) {
        val target = findReel(link)
        preview = null; tiktok = null; tiktokId = null
        if (target != null) {
            looking = true
            preview = runCatching { ReelLibrary.previews.forId(target.id) }.getOrNull()
            looking = false
        } else findTikTok(link)?.let { short ->
            looking = true
            val id = runCatching { TikTokLibrary.resolve(short) }.getOrNull()
            tiktokId = id
            tiktok = id?.let { runCatching { TikTokLibrary.previews.forId(it) }.getOrNull() }
            looking = false
        }
    }
    val ready = (ref != null && preview != null) || (tiktokId != null && tiktok != null)
    Dialog(onDismissRequest = { if (!busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(WindowDim), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
                GlassCard(radius = 26.dp) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("ريلز جديد", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Black)
                        Text("الصق رابط ريلز من إنستغرام أو تيك توك أو يوتيوب. الفيديو كيبقى عند الخدمة اللي نشراتو، ونبض ما كيرفع حتى ملف.",
                            color = Muted, fontSize = 12.5.sp, lineHeight = 19.sp)
                        NabdField(link, { link = it }, "رابط الريلز", Modifier.fillMaxWidth())
                        if (looking) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("جارٍ قراءة الرابط…", color = Muted, fontSize = 12.sp)
                        }
                        if (ready) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val cover = preview?.thumbnail ?: tiktok?.thumbnail
                            if (cover != null) NabdImage(cover, "غلاف الريلز",
                                Modifier.size(width = 46.dp, height = 66.dp).clip(RoundedCornerShape(12.dp)))
                            Column(Modifier.weight(1f)) {
                                Text(preview?.author ?: tiktok?.author ?: "ريلز", color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("جاهز للنشر", color = Muted, fontSize = 11.sp)
                            }
                        }
                        if (link.isNotBlank() && ref == null && tiktokRef == null) Text("هاد الرابط ماشي رابط ريلز معروف.", color = AccentLight, fontSize = 12.sp)
                        NabdField(caption, { caption = it }, "وصف (اختياري)", Modifier.fillMaxWidth(), maxLines = 3)
                        if (busy) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("جارٍ النشر…", color = Muted, fontSize = 12.sp)
                            androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape))
                        }
                        PillButton("نشر الريلز", { publish(link.trim(), caption.trim()) }, modifier = Modifier.fillMaxWidth(),
                            enabled = ready && !busy, height = 46.dp, fontSize = 14, icon = Icons.Outlined.Add, testTag = "reel-publish")
                        PillButton("إغلاق", { if (!busy) close() }, modifier = Modifier.fillMaxWidth(), brush = null, height = 46.dp, fontSize = 14)
                    }
                }
            }
        }
    }
}
