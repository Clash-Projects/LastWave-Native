package com.lastwave.app.ui.stats

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.platform.LocalConfiguration
import kotlin.math.pow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Shape
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lastwave.app.data.taste.Reverb
import com.lastwave.app.data.taste.Reverb.Kind
import com.lastwave.app.data.taste.TasteEngine
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.ArtistImage
import com.lastwave.app.ui.common.JellyRepoEntry
import com.lastwave.app.ui.library.CoverImage
import com.lastwave.app.ui.player.LocalMusicPlayer
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val TAU = 6.2832f

/** The card on the Listening Stats screen / home feed that opens Reverb (December and January only). */
@Composable
fun ReverbEntry(modifier: Modifier = Modifier) {
    if (!Reverb.visible()) return
    var open by remember { mutableStateOf(false) }
    val year = remember { Reverb.year() }
    val drift by rememberInfiniteTransition(label = "e").animateFloat(0f, 1f, infiniteRepeatable(tween(5000, easing = LinearEasing), RepeatMode.Reverse), label = "d")
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2B1B7A), Color(0xFF7B2FF7), Color(0xFFF107A3)), Offset(0f, 0f), Offset(900f * (0.6f + drift), 500f)))
            .clickable { open = true }.padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column {
            Text("REVERB $year", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, color = Color.White.copy(alpha = 0.8f))
            Text("Your year in sound", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = Color.White)
            Text("Chapters, a countdown, a guessing game and a few surprises. Tap to play.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
        }
    }
    if (open) ReverbStory { open = false }
}

/** Looks a song's cover up in your library when the cover in the play history is missing or won't load. */
private object ReverbArt {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val none = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    private val gate = Semaphore(3)

    suspend fun lookup(context: android.content.Context, s: Reverb.Song): String? {
        val k = TasteEngine.norm(s.title) + "|" + TasteEngine.norm(s.artist)
        cache[k]?.let { return it }
        if (k in none) return null
        val r = gate.withPermit {
            withContext(Dispatchers.IO) {
                runCatching {
                    val repo = EntryPointAccessors.fromApplication(context.applicationContext, JellyRepoEntry::class.java).repo()
                    val nt = TasteEngine.norm(s.title); val na = TasteEngine.norm(s.artist)
                    val same = repo.searchSongs(s.title, 30).filter { TasteEngine.norm(it.title) == nt }
                    (same.firstOrNull { val a = TasteEngine.norm(it.artist); a.contains(na) || na.contains(a) } ?: same.firstOrNull())?.artworkUrl
                }.getOrNull()
            }
        }
        if (r != null) cache[k] = r else none.add(k)
        return r
    }
}

@Composable
private fun RCover(url: String?, shape: Shape, modifier: Modifier, song: Reverb.Song? = null) {
    val context = LocalContext.current
    var failed by remember(url) { mutableStateOf(false) }
    val alt by produceState<String?>(null, url, failed, song) {
        value = if ((url.isNullOrBlank() || failed) && song != null) ReverbArt.lookup(context, song) else null
    }
    val shown = if (!url.isNullOrBlank() && !failed) url else alt
    Box(modifier.clip(shape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(32.dp))
        if (shown != null) coil.compose.AsyncImage(
            model = shown, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onError = { if (shown == url) failed = true },
        )
    }
}

private val ROMAN = listOf("", "I", "II", "III", "IV", "")
private val TONE_ACCENT = listOf(Color(0xFFC8F169), Color(0xFFF5978E), Color(0xFFA3A3F5), Color(0xFFFFC8A2))
private val INK = Color(0xFF14121C)

/** The colour a card's headline text takes (aurora and ember cards); white on the gradient ones. */
private val LocalAccent = compositionLocalOf { Color.White }

private fun accentOf(card: Reverb.Card) =
    if (card.bg == Reverb.Bg.AURORA || card.bg == Reverb.Bg.EMBER) TONE_ACCENT[card.tone % TONE_ACCENT.size] else Color.White

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReverbStory(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = LocalMusicPlayer.current
    val started = remember { booleanArrayOf(false) }
    val lastKey = remember { arrayOfNulls<String>(1) }
    val found = remember { mutableStateMapOf<String, PlayableTrack>() }
    val taps = remember { HashMap<Int, (Offset) -> Boolean>() }
    var muted by remember { mutableStateOf(false) }
    /** A song the person picked by tapping on a card (page, song); it plays instead of the card's own song. */
    var pick by remember { mutableStateOf<Pair<Int, Reverb.Song>?>(null) }
    val fullVol = remember { runCatching { player.state.value.appVolume }.getOrDefault(1f) }
    val vol = remember { floatArrayOf(fullVol) }
    val prevRepeat = remember { runCatching { player.state.value.repeatMode }.getOrDefault(0) }
    suspend fun ramp(to: Float, ms: Long) {
        val from = vol[0]; val steps = (ms / 40).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            val t = i / steps.toFloat(); val e = t * t * (3 - 2 * t)
            vol[0] = from + (to - from) * e
            runCatching { player.setSpeechVolume(vol[0]) }
            delay(40)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (started[0]) runCatching { player.pause(); player.setRepeatMode(prevRepeat); player.setSpeechVolume(fullVol) }
        }
    }
    val loaded by produceState<Pair<Boolean, Reverb.Story?>>(false to null) {
        value = true to withContext(Dispatchers.IO) { runCatching { Reverb.build(context) }.getOrNull() }
    }
    fun keyOf(s: Reverb.Song) = s.title + "|" + s.artist
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF14121C))) {
            val story = loaded.second
            if (story == null) {
                if (!loaded.first) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                else Text("Not enough listening this year yet. Come back after a few more songs.", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(32.dp))
                IconButton(onClick = onClose, Modifier.align(Alignment.TopEnd).statusBarsPadding()) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
            } else {
                val pager = rememberPagerState { story.cards.size }
                val cur = pager.currentPage
                val curCard = story.cards[cur]
                val playing: Reverb.Song? = pick?.takeIf { it.first == cur }?.second ?: curCard.song
                // The song a card is about plays behind it, from your own library.
                LaunchedEffect(cur, muted, pick) {
                  try {
                    if (muted) {
                        if (started[0]) { ramp(0f, 500); runCatching { player.pause() } }
                        lastKey[0] = null; return@LaunchedEffect
                    }
                    val song = (pick?.takeIf { it.first == cur }?.second ?: story.cards[cur].song) ?: return@LaunchedEffect
                    val k = keyOf(song)
                    if (k == lastKey[0]) return@LaunchedEffect
                    if (pick?.first == cur) delay(250)
                    val t = found[k] ?: withContext(Dispatchers.IO) {
                        runCatching {
                            val repo = EntryPointAccessors.fromApplication(context.applicationContext, JellyRepoEntry::class.java).repo()
                            val nt = TasteEngine.norm(song.title); val na = TasteEngine.norm(song.artist)
                            val same = repo.searchSongs(song.title, 30).filter { TasteEngine.norm(it.title) == nt }
                            same.firstOrNull { val a = TasteEngine.norm(it.artist); a.contains(na) || na.contains(a) } ?: same.firstOrNull()
                        }.getOrNull()
                    }?.also { found[k] = it } ?: return@LaunchedEffect
                    // Crossfade: ease the old song out, start the new one silent, ease it in. The song repeats if it ends first.
                    if (started[0] && vol[0] > 0.02f) ramp(0f, 600)
                    vol[0] = 0f; runCatching { player.setSpeechVolume(0f) }
                    lastKey[0] = k; started[0] = true
                    runCatching { player.playQueue(listOf(t), 0, "Reverb") }
                    runCatching { player.setRepeatMode(1) }
                    ramp(fullVol, 1100)
                  } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("Reverb", "music step failed", e) }
                }
                HorizontalPager(
                    pager, Modifier.fillMaxSize().pointerInput(story) {
                        detectTapGestures { o ->
                            if (taps[pager.currentPage]?.invoke(o) == true) return@detectTapGestures
                            val target = if (o.x < size.width / 3f) pager.currentPage - 1 else pager.currentPage + 1
                            if (target in 0 until story.cards.size) scope.launch { pager.animateScrollToPage(target) }
                        }
                    },
                ) { page ->
                    val on by animateFloatAsState(if (pager.currentPage == page) 1f else 0f, label = "in")
                    CardPage(story.cards[page], page, on, story, taps, { s -> s?.let { found[keyOf(it)]?.artworkUrl } }, playing, { s -> pick = page to s }, { scope.launch { pager.animateScrollToPage(page + 1) } })
                }
                // Chapter progress and label, tunesimo style: one bar per card in the current chapter.
                val idxs = story.cards.indices.filter { story.cards[it].chapter == curCard.chapter }
                val label = if (curCard.chapter in 1..4) "CHAPTER ${ROMAN[curCard.chapter]} · ${story.chapters[curCard.chapter]}" else story.chapters[curCard.chapter]
                Column(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        idxs.forEach { i -> Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i <= cur) 0.95f else 0.28f))) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontSize = 12.sp, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { muted = !muted }, Modifier.size(40.dp)) { Icon(Icons.Filled.MusicNote, if (muted) "Music off" else "Music on", tint = Color.White.copy(alpha = if (muted) 0.35f else 1f)) }
                        IconButton(onClick = onClose, Modifier.size(40.dp)) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
                    }
                }
                // Share and Next.
                val acc = accentOf(curCard)
                val canShare = curCard.kind != Kind.TEASE && curCard.kind != Kind.CHAPTER
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (canShare) Text(
                        "SHARE", fontWeight = FontWeight.Black, color = INK, letterSpacing = 1.sp,
                        modifier = Modifier.clip(CircleShape).background(acc).clickable {
                            val target = if (curCard.kind == Kind.WRAP) story.share else (curCard.share ?: curCard)
                            scope.launch { withContext(Dispatchers.IO) { ReverbImage.share(context, target, story.year, story.summary) } }
                        }.padding(horizontal = 26.dp, vertical = 14.dp),
                    ) else Spacer(Modifier.width(90.dp))
                    Text("reverb", fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = Color.White.copy(alpha = 0.8f))
                    Text(
                        if (cur == story.cards.size - 1) "DONE" else "NEXT", fontWeight = FontWeight.Black, color = INK, letterSpacing = 1.sp,
                        modifier = Modifier.clip(CircleShape).background(Color.White).clickable {
                            if (cur < story.cards.size - 1) scope.launch { pager.animateScrollToPage(cur + 1) } else onClose()
                        }.padding(horizontal = 26.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}

private fun fam(f: Int) = when (f) { 1 -> FontFamily.Serif; 2 -> FontFamily.Monospace; 3 -> FontFamily.Cursive; else -> FontFamily.Default }

@Composable
private fun Eyebrow(t: String) = Text(t, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = LocalAccent.current.copy(alpha = 0.9f))

@Composable
private fun Big(text: String, font: Int, size: androidx.compose.ui.unit.TextUnit? = null, align: TextAlign = TextAlign.Start, maxLines: Int = 3) {
    val s = size ?: when { text.length <= 8 -> 68.sp; text.length <= 14 -> 46.sp; text.length <= 24 -> 34.sp; else -> 26.sp }
    Text(
        text, fontSize = s, lineHeight = s * 1.05f, fontFamily = fam(font), textAlign = align,
        fontWeight = if (font == 3) FontWeight.Bold else FontWeight.Black, fontStyle = if (font == 1) FontStyle.Italic else FontStyle.Normal,
        color = LocalAccent.current, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun counted(big: String, active: Boolean): Pair<String, String> {
    val m = remember(big) { Regex("^([\\d,]+)(.*)$").find(big) }
    val target = m?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
    val v by animateIntAsState(if (active && target != null) target else 0, tween(1500, easing = FastOutSlowInEasing), label = "count")
    return if (m != null && target != null) java.text.NumberFormat.getIntegerInstance().format(v) to m.groupValues[2] else "" to big
}

/** The Reverb look: whatever is on screen sends out fading copies of itself, like a sound reflecting. */
@Composable
private fun Echo(content: @Composable () -> Unit) {
    val t by rememberInfiniteTransition(label = "echo").animateFloat(0f, 1f, infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart), label = "e")
    Box(contentAlignment = Alignment.Center) {
        for (k in 0 until 3) {
            Box(Modifier.graphicsLayer { val q = (t + k / 3f) % 1f; val s = 1f + q * 0.45f; scaleX = s; scaleY = s; alpha = (1f - q) * 0.30f }) { content() }
        }
        content()
    }
}

/** Fine film grain over everything, the thing that makes the gradients feel printed. */
private val grain: ShaderBrush by lazy {
    val sz = 128; val px = IntArray(sz * sz); val r = java.util.Random(7)
    for (i in px.indices) { val v = r.nextInt(256); px[i] = android.graphics.Color.argb(r.nextInt(40) + 8, v, v, v) }
    val bmp = android.graphics.Bitmap.createBitmap(px, sz, sz, android.graphics.Bitmap.Config.ARGB_8888)
    ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

private val AURORA: List<List<Color>> = listOf(
    listOf(0xFFBDF6FF, 0xFF4D7CFF, 0xFF8B6BFF, 0xFFFF5B4D, 0xFF3C8F2E),
    listOf(0xFFE6FBFF, 0xFF36C6D8, 0xFF5B63FF, 0xFFFF5A5A, 0xFF2F8F2F),
    listOf(0xFFC9B8FF, 0xFF8A63F0, 0xFF5037C8, 0xFF2A1B7A),
    listOf(0xFFFFE0A8, 0xFFFF9A4D, 0xFFE0482A, 0xFF7A1E12),
).map { l -> l.map { Color(it) } }

private fun DrawScope.blob(c: Offset, r: Float, sx: Float, rot: Float, stops: List<Color>) {
    withTransform({ rotate(rot, c); scale(sx, 1f, c) }) {
        drawCircle(Brush.radialGradient(stops + stops.last().copy(alpha = 0f), c, r), r, c)
    }
}

// ---------------------------------------------------------------------------------------------------------------------

@Composable
private fun CardPage(
    card: Reverb.Card, page: Int, on: Float, story: Reverb.Story, taps: HashMap<Int, (Offset) -> Boolean>, artFor: (Reverb.Song?) -> String?,
    playing: Reverb.Song?, onPick: (Reverb.Song) -> Unit, next: () -> Unit,
) {
    val active = on > 0.99f
    val t = rememberInfiniteTransition(label = "p")
    val driftState = t.animateFloat(0f, TAU, infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart), label = "drift")
    val drift: () -> Float = { driftState.value }
    var fire by remember { mutableIntStateOf(0) }
    val base = when (card.bg) {
        Reverb.Bg.AURORA -> Brush.verticalGradient(listOf(Color(0xFF1C1C1E), Color(0xFF151516)))
        Reverb.Bg.EMBER -> Brush.verticalGradient(listOf(Color(0xFF5C3414), Color(0xFF2B130C), Color(0xFF0E0707)))
        else -> Brush.linearGradient(listOf(Color(card.a), Color(card.b)), Offset.Zero, Offset.Infinite)
    }
    Box(Modifier.fillMaxSize().background(base)) {
        Backdrop(card, drift)
        if (card.kind == Kind.RECORD) {
            val u = card.cover ?: artFor(card.song)
            if (u != null) RCover(u, RoundedCornerShape(0.dp), Modifier.fillMaxSize().alpha(0.22f).blur(36.dp))
        }
        Canvas(Modifier.fillMaxSize()) { drawRect(grain) }
        CompositionLocalProvider(LocalAccent provides accentOf(card)) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 28.dp, end = 28.dp, top = 76.dp, bottom = 92.dp)
                    .graphicsLayer { alpha = on; translationY = (1f - on) * 60f },
                verticalArrangement = Arrangement.Center,
            ) {
                when (card.kind) {
                    Kind.INTRO -> IntroCard(card, active, drift)
                    Kind.TEASE -> TeaseCard(card, active)
                    Kind.CHAPTER -> ChapterCard(card, active)
                    Kind.NUMBER -> NumberCard(card, active)
                    Kind.RING -> RingCard(card, active, drift)
                    Kind.LINE -> LineCard(card, active) { fire++ }
                    Kind.COUNTDOWN -> CountdownCard(card, page, active, taps) { fire++ }
                    Kind.GUESS -> GuessCard(card, page, active, taps, next) { fire++ }
                    Kind.RECORD -> RecordCard(card, card.cover ?: artFor(card.song))
                    Kind.CLOCK -> ClockCard(card, active)
                    Kind.HEAT -> HeatCard(card, active)
                    Kind.BUBBLES -> BubblesCard(card, drift)
                    Kind.MISSED -> MissedCard(card, drift)
                    Kind.AREA -> AreaCard(card, active)
                    Kind.RANSOM -> RansomCard(card, active)
                    Kind.DUEL -> DuelCard(card, page, taps, playing, onPick)
                    Kind.BOARD -> BoardCard(card, page, active, taps, playing, onPick)
                    Kind.PERSONA -> PersonaCard(card, active, drift)
                    Kind.WRAP -> WrapCard(card, page, active, story, taps) { fire++ }
                    Kind.STAT -> StatCard(card, active)
                }
            }
        }
        Confetti(fire)
    }
}

// ---- backgrounds ------------------------------------------------------------------------------------------------------

@Composable
private fun Backdrop(card: Reverb.Card, drift: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height; val d = drift(); val ph = d / TAU
        val white = { a: Float -> Color.White.copy(alpha = a) }
        when (card.bg) {
            Reverb.Bg.AURORA -> {
                // Soft colour bands bleeding in from the corners around a dark middle.
                val stops = AURORA[card.tone % AURORA.size]
                val spots = listOf(Offset(0.05f, 0.08f), Offset(0.98f, 0.04f), Offset(0.02f, 0.96f), Offset(0.96f, 0.92f))
                spots.forEachIndexed { i, s ->
                    val c = Offset(w * s.x + sin(d + i * 1.7f) * w * 0.08f, h * s.y + cos(d * 1.3f + i) * h * 0.035f)
                    blob(c, w * (0.60f + 0.06f * sin(d + i)), 1.4f + 0.3f * (i % 2), (i * 35f - 20f) + sin(d + i) * 12f, stops)
                }
            }
            Reverb.Bg.EMBER -> {
                val c1 = Offset(w * (0.85f + 0.05f * sin(d)), h * (0.10f + 0.03f * cos(d)))
                drawCircle(Brush.radialGradient(listOf(Color(0xFFB8641E).copy(alpha = 0.55f), Color.Transparent), c1, w * 0.9f), w * 0.9f, c1)
                val c2 = Offset(w * (0.10f + 0.05f * cos(d * 0.8f)), h * 0.95f)
                drawCircle(Brush.radialGradient(listOf(Color(0xFF7A4A2A).copy(alpha = 0.35f), Color.Transparent), c2, w * 0.8f), w * 0.8f, c2)
            }
            Reverb.Bg.ORBS -> {
                val dx = sin(d) * w * 0.06f; val dy = cos(d) * h * 0.03f
                drawCircle(white(0.10f), w * 0.7f, Offset(w + dx, h * 0.05f + dy)); drawCircle(white(0.07f), w * 1.0f, Offset(w - dx, h * 0.05f - dy))
                drawCircle(Color.Black.copy(alpha = 0.16f), w * 0.8f, Offset(dx, h * 1.05f + dy))
            }
            Reverb.Bg.STRIPES -> {
                for (i in -2..9) {
                    val x = ((i + ph) * w * 0.24f)
                    val p = Path().apply { moveTo(x, 0f); lineTo(x + w * 0.10f, 0f); lineTo(x + w * 0.10f - h * 0.35f, h); lineTo(x - h * 0.35f, h); close() }
                    drawPath(p, white(if (i % 2 == 0) 0.07f else 0.03f))
                }
            }
            Reverb.Bg.RINGS -> {
                for (i in 0 until 6) {
                    val q = (ph + i / 6f) % 1f
                    drawCircle(white((1f - q) * 0.28f), q * w * 1.15f, Offset(w / 2, h * 0.38f), style = Stroke(width = 3f + (1f - q) * 6f))
                }
            }
            Reverb.Bg.WAVES -> {
                for (k in 1..3) {
                    val base = h * (0.62f + k * 0.1f); val amp = h * 0.02f * k
                    val p = Path().apply {
                        moveTo(0f, h); var x = 0f
                        while (x <= w + 12f) { lineTo(x, base + sin(x / w * TAU * (k + 0.5f) + d * k) * amp); x += 12f }
                        lineTo(w, h); close()
                    }
                    drawPath(p, white(0.05f + 0.03f * k))
                }
            }
            Reverb.Bg.STARS -> {
                for (i in 0 until 70) {
                    val x = (i * 37 % 100) / 100f * w; val y = (i * 61 % 100) / 100f * h * 0.85f
                    drawCircle(white(0.25f + 0.55f * (0.5f + 0.5f * sin(d * 2 + i))), 2f + (i % 3) * 1.5f, Offset(x, y))
                }
                drawCircle(white(0.14f), w * 0.12f, Offset(w * 0.8f, h * 0.12f)); drawCircle(white(0.9f), w * 0.045f, Offset(w * 0.8f, h * 0.12f))
            }
            Reverb.Bg.GRID -> {
                val horizon = h * 0.52f
                for (i in 0 until 9) {
                    val q = ((i + ph * 1f) / 9f) % 1f; val y = horizon + q * q * (h - horizon)
                    drawLine(white(0.05f + q * 0.18f), Offset(0f, y), Offset(w, y), strokeWidth = 2f)
                }
                for (i in -6..6) { drawLine(white(0.12f), Offset(w / 2, horizon), Offset(w / 2 + i * w * 0.28f, h), strokeWidth = 2f) }
            }
            Reverb.Bg.BEAMS -> rotate(ph * 360f * 0.5f, Offset(w / 2, h * 0.3f)) {
                for (i in 0 until 10) rotate(i * 36f, Offset(w / 2, h * 0.3f)) {
                    val p = Path().apply { moveTo(w / 2, h * 0.3f); lineTo(w / 2 - w * 0.12f, -h); lineTo(w / 2 + w * 0.12f, -h); close() }
                    drawPath(p, white(0.06f))
                }
            }
        }
    }
}

@Composable
private fun Confetti(fire: Int) {
    val prog = remember { Animatable(1f) }
    LaunchedEffect(fire) { if (fire > 0) { prog.snapTo(0f); prog.animateTo(1f, tween(2600, easing = LinearEasing)) } }
    val colors = remember { listOf(0xFFFFE066, 0xFFFF5E87, 0xFF7BE0FF, 0xFFB8FF7B, 0xFFFFFFFF, 0xFFFFA64D).map { Color(it) } }
    Canvas(Modifier.fillMaxSize()) {
        val t = prog.value
        if (t >= 1f) return@Canvas
        for (i in 0 until 80) {
            val r = Random(i)
            val x = size.width * (0.5f + (r.nextFloat() - 0.5f) * 0.25f) + (r.nextFloat() - 0.5f) * size.width * 1.5f * t
            val y = size.height * 0.5f - (r.nextFloat() * 0.9f + 0.35f) * size.height * 0.5f * t + size.height * 0.95f * t * t
            val s = 10f + r.nextFloat() * 14f
            rotate(t * 540f * (r.nextFloat() - 0.5f), Offset(x, y)) { drawRect(colors[i % colors.size].copy(alpha = (1f - t).coerceIn(0f, 1f)), Offset(x, y), Size(s, s * 0.5f)) }
        }
    }
}

// ---- cards ------------------------------------------------------------------------------------------------------------

@Composable
private fun IntroCard(card: Reverb.Card, active: Boolean, drift: () -> Float) {
    val tiles = remember(card) { card.covers.indices.map { card.covers[it] to card.coverSongs.getOrNull(it) }.filter { it.first != null || it.second != null }.distinctBy { it.first ?: it.second?.title }.take(12) }
    Box(Modifier.fillMaxSize()) {
        if (tiles.size >= 4) Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = -9f; scaleX = 1.15f; scaleY = 1.15f }) {
            Column(Modifier.align(Alignment.Center).alpha(0.26f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(3).forEachIndexed { r, row ->
                    Row(Modifier.graphicsLayer { translationX = sin(drift() + r) * 24f }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { RCover(it.first, RoundedCornerShape(18.dp), Modifier.size(112.dp), it.second) }
                    }
                }
            }
        }
        // Ripples spreading out from the word, the reverb tail.
        Canvas(Modifier.fillMaxSize()) {
            val ph = drift() / TAU
            for (i in 0 until 5) {
                val q = (ph * 6f + i / 5f) % 1f
                drawCircle(Color.White.copy(alpha = (1f - q) * 0.35f), q * size.width * 0.95f, Offset(size.width / 2, size.height * 0.46f), style = Stroke(2f + (1f - q) * 4f))
            }
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Echo {
                Row {
                    "REVERB".forEachIndexed { i, ch ->
                        val p by animateFloatAsState(if (active) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 180f), label = "l$i")
                        Text(ch.toString(), fontSize = 54.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 2.sp,
                            modifier = Modifier.graphicsLayer { alpha = p.coerceIn(0f, 1f); translationY = (1f - p) * 220f; scaleX = 0.6f + 0.4f * p; scaleY = 0.6f + 0.4f * p })
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(card.line, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 20.sp, color = Color.White.copy(alpha = 0.92f))
            Spacer(Modifier.height(6.dp))
            Text(card.eyebrow.removePrefix("REVERB "), fontSize = 15.sp, letterSpacing = 6.sp, color = TONE_ACCENT[2], fontWeight = FontWeight.Bold)
        }
        Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(70.dp)) {
            val d = drift()
            val n = 30; val gap = 6f; val bw = (size.width - gap * (n - 1)) / n
            for (i in 0 until n) {
                val v = 0.18f + 0.82f * abs(sin(d * 3 + i * 0.45f) * cos(d * 2 + i * 0.2f))
                drawRoundRect(Color.White.copy(alpha = 0.7f), Offset(i * (bw + gap), size.height * (1f - v)), Size(bw, size.height * v), CornerRadius(6f))
            }
        }
    }
}

/** The buildup: a line or two on a quiet screen before the reveal. */
@Composable
private fun TeaseCard(card: Reverb.Card, active: Boolean) {
    val acc = LocalAccent.current
    val a by animateFloatAsState(if (active) 1f else 0f, tween(900), label = "tease")
    val b by animateFloatAsState(if (active) 1f else 0f, tween(900, delayMillis = 700), label = "tease2")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(card.big, fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Black, color = acc, textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { alpha = a; translationY = (1f - a) * 40f })
        Spacer(Modifier.height(16.dp))
        Text(card.line, fontSize = 22.sp, color = acc, textAlign = TextAlign.Center, modifier = Modifier.graphicsLayer { alpha = b; translationY = (1f - b) * 30f })
    }
}

@Composable
private fun ChapterCard(card: Reverb.Card, active: Boolean) {
    val acc = LocalAccent.current
    val a by animateFloatAsState(if (active) 1f else 0f, tween(800), label = "chap")
    val b by animateFloatAsState(if (active) 1f else 0f, tween(800, delayMillis = 600), label = "chap2")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(card.eyebrow, fontFamily = FontFamily.Monospace, fontSize = 15.sp, letterSpacing = 4.sp, color = acc, modifier = Modifier.graphicsLayer { alpha = a })
        Spacer(Modifier.height(8.dp))
        Echo { Text(card.eyebrow.removePrefix("CHAPTER "), fontSize = 130.sp, fontWeight = FontWeight.Black, color = acc, modifier = Modifier.graphicsLayer { alpha = a; scaleX = 0.7f + 0.3f * a; scaleY = 0.7f + 0.3f * a }) }
        Spacer(Modifier.height(8.dp))
        Text(card.big, fontSize = 38.sp, fontWeight = FontWeight.Black, color = acc, textAlign = TextAlign.Center, letterSpacing = 2.sp, modifier = Modifier.graphicsLayer { alpha = b; translationY = (1f - b) * 30f })
        Spacer(Modifier.height(12.dp))
        Text(card.line, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 22.sp, color = Color.White.copy(alpha = 0.92f), textAlign = TextAlign.Center, modifier = Modifier.graphicsLayer { alpha = b })
    }
}

/** A big count-up number with its echo. */
@Composable
private fun NumberCard(card: Reverb.Card, active: Boolean) {
    val acc = LocalAccent.current
    val (num, rest) = counted(card.big, active)
    val l1 = card.line.substringBefore('\n'); val l2 = card.line.substringAfter('\n', "")
    val text = num + rest
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(card.eyebrow, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = acc)
        Spacer(Modifier.height(26.dp))
        Echo { Text(text, fontSize = if (card.big.length > 6) 70.sp else 88.sp, fontWeight = FontWeight.Black, color = acc, maxLines = 1, softWrap = false) }
        Spacer(Modifier.height(26.dp))
        Text(l1, fontSize = 30.sp, fontWeight = FontWeight.Black, color = acc, textAlign = TextAlign.Center)
        if (l2.isNotBlank()) { Spacer(Modifier.height(14.dp)); Text(l2, fontSize = 17.sp, color = acc.copy(alpha = 0.85f), textAlign = TextAlign.Center) }
    }
}

@Composable
private fun StatCard(card: Reverb.Card, active: Boolean) {
    val (num, rest) = counted(card.big, active)
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(14.dp))
    val collage = card.covers.indices.filter { card.covers[it] != null || card.coverSongs.getOrNull(it) != null }.take(5)
    if (collage.size >= 3) {
        Big(num + rest, card.font, 30.sp, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        val spots = listOf(Triple(0, 0, -3f), Triple(112, 14, 5f), Triple(30, 110, -4f), Triple(140, 128, 3f), Triple(210, 80, -2f))
        val sizes = listOf(128, 126, 112, 104, 96)
        Box(Modifier.fillMaxWidth().height(250.dp)) {
            collage.forEachIndexed { i, ci ->
                val p by animateFloatAsState(if (active) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 200f), label = "col$i")
                RCover(card.covers[ci], RoundedCornerShape(6.dp), Modifier.offset(spots[i].first.dp, spots[i].second.dp).size(sizes[i].dp)
                    .graphicsLayer { rotationZ = spots[i].third * p; scaleX = 0.5f + 0.5f * p; scaleY = 0.5f + 0.5f * p; alpha = p.coerceIn(0f, 1f) }, card.coverSongs.getOrNull(ci))
            }
        }
    } else {
        if (card.artists) { ArtistImage(card.big, Modifier.size(130.dp), CircleShape, card.cover); Spacer(Modifier.height(16.dp)) }
        else if (card.cover != null) { RCover(card.cover, RoundedCornerShape(24.dp), Modifier.size(150.dp), card.song); Spacer(Modifier.height(18.dp)) }
        Big(num + rest, card.font)
    }
    if (card.line.isNotBlank()) { Spacer(Modifier.height(12.dp)); Text(card.line, style = MaterialTheme.typography.titleMedium, fontFamily = fam(if (card.font == 2) 2 else 0), color = Color.White.copy(alpha = 0.92f)) }
    if (card.rows.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        card.rows.forEachIndexed { i, r ->
            val p by animateFloatAsState(if (active) 1f else 0f, tween(450, delayMillis = 250 + i * 140, easing = FastOutSlowInEasing), label = "row")
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).graphicsLayer { alpha = p; translationX = (1f - p) * 80f }, verticalAlignment = Alignment.CenterVertically) {
                Text(r.left, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = LocalAccent.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(r.right, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = Color.White.copy(alpha = 0.85f))
            }
        }
    }
    if (card.bars.isNotEmpty()) {
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            card.bars.forEachIndexed { i, v0 ->
                val v by animateFloatAsState(if (active) v0 else 0f, tween(600, delayMillis = i * 40, easing = FastOutSlowInEasing), label = "bar")
                Box(Modifier.weight(1f).fillMaxHeight(v.coerceIn(0.04f, 1f)).clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = 0.88f)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            card.barLabels.forEach { l -> Box(Modifier.weight(1f)) { Text(l, fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f), softWrap = false, modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true)) } }
        }
    }
}

@Composable
private fun RingCard(card: Reverb.Card, active: Boolean, drift: () -> Float) {
    val acc = LocalAccent.current
    val (num, rest) = counted(card.big, active)
    val prog by animateFloatAsState(if (active) 1f else 0f, tween(1700, easing = FastOutSlowInEasing), label = "ring")
    val withSong = card.rows.isNotEmpty()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Eyebrow(card.eyebrow)
        Spacer(Modifier.height(if (withSong) 16.dp else 26.dp))
        Box(Modifier.size(if (withSong) 250.dp else 290.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 30f; val pad = sw / 2 + 14f
                drawArc(Color.White.copy(alpha = 0.16f), 0f, 360f, false, Offset(pad, pad), Size(size.width - 2 * pad, size.height - 2 * pad), style = Stroke(sw))
                drawArc(acc, -90f, 360f * card.frac * prog, false, Offset(pad, pad), Size(size.width - 2 * pad, size.height - 2 * pad), style = Stroke(sw, cap = StrokeCap.Round))
                rotate(drift() * 57.3f * 0.5f) { for (i in 0 until 60) rotate(i * 6f) { drawLine(Color.White.copy(alpha = if (i % 5 == 0) 0.5f else 0.2f), Offset(size.width / 2, 0f), Offset(size.width / 2, if (i % 5 == 0) 12f else 6f), strokeWidth = 2f) } }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (num.isNotEmpty()) { Text(num, fontSize = 62.sp, fontWeight = FontWeight.Black, color = acc); Text(rest.trim().uppercase(), fontSize = 18.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.9f)) }
                else Text(rest, fontSize = 34.sp, fontWeight = FontWeight.Black, color = acc, textAlign = TextAlign.Center)
            }
        }
        if (withSong) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                RCover(card.cover, RoundedCornerShape(10.dp), Modifier.size(54.dp), card.song)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(card.rows[0].left.uppercase(), fontWeight = FontWeight.Black, fontSize = 17.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(card.rows[0].right, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(if (withSong) 12.dp else 24.dp))
        Text(card.line, style = MaterialTheme.typography.titleMedium, fontFamily = if (withSong) FontFamily.Serif else FontFamily.Default, color = Color.White.copy(alpha = 0.92f), textAlign = if (withSong) TextAlign.Start else TextAlign.Center)
    }
}

/**
 * The streak as a line. It starts zoomed right in, full width, then zooms out past the round milestones below your streak
 * until the whole line is your streak. Then it catches fire.
 */
@Composable
private fun LineCard(card: Reverb.Card, active: Boolean, boom: () -> Unit) {
    val acc = LocalAccent.current
    val best = remember(card) { card.big.takeWhile { it.isDigit() }.toIntOrNull()?.coerceAtLeast(1) ?: 1 }
    val t = remember(card) { Animatable(0f) }
    val flame = remember(card) { Animatable(0f) }
    LaunchedEffect(active) {
        if (active) {
            t.snapTo(0f); flame.snapTo(0f)
            delay(400)
            t.animateTo(1f, tween(5600, easing = FastOutSlowInEasing))
            boom()
            flame.animateTo(1f, tween(800))
        }
    }
    val fl by rememberInfiniteTransition(label = "flame").animateFloat(0f, TAU, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "f")
    val milestones = remember(best) { listOf(7, 14, 30, 60, 100, 150, 200, 250, 300, 365, 500, 1000).filter { it < best } }
    val v0 = minOf(best, 5).toFloat()
    val screenW = LocalConfiguration.current.screenWidthDp.dp
    val l1 = card.line.substringBefore('\n'); val l2 = card.line.substringAfter('\n', "")
    val day = (v0 * (best / v0).pow(t.value)).toInt().coerceIn(1, best)
    Column(Modifier.fillMaxWidth()) {
        Eyebrow(card.eyebrow)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$day", fontSize = 92.sp, fontWeight = FontWeight.Black, color = acc)
            Text(if (day == 1) "day" else "days", Modifier.padding(start = 10.dp, bottom = 16.dp), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.9f))
        }
        Spacer(Modifier.height(10.dp))
        Canvas(Modifier.offset(x = (-28).dp).requiredWidth(screenW).height(230.dp)) {
            val w = size.width; val h = size.height
            val x0 = 28f; val x1 = w - 28f; val cy = h * 0.68f; val th = 22f
            val vw = v0 * (best / v0).pow(t.value)
            fun xOf(d: Float) = x0 + d / vw * (x1 - x0)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; typeface = android.graphics.Typeface.MONOSPACE; textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true }
            // the line is the streak
            drawRoundRect(acc.copy(alpha = 0.25f), Offset(x0, cy - th / 2 - 8f), Size(x1 - x0, th + 16f), CornerRadius(th))
            drawRoundRect(acc, Offset(x0, cy - th / 2), Size(x1 - x0, th), CornerRadius(th / 2))
            // a tick for every day (or every few days when zoomed out)
            val step = listOf(1, 2, 5, 10, 20, 50, 100, 200, 500, 1000).first { vw / it <= 16f }
            var d = step
            while (d <= vw) { val x = xOf(d.toFloat()); drawLine(Color.White.copy(alpha = 0.35f), Offset(x, cy + th / 2 + 8f), Offset(x, cy + th / 2 + 20f), strokeWidth = 2f); d += step }
            // round milestones slide past as it zooms out
            milestones.forEach { m ->
                val x = xOf(m.toFloat())
                if (x > x1 + 2f) return@forEach
                val a = ((x1 - x) / 70f).coerceIn(0f, 1f)
                drawLine(Color.White.copy(alpha = a), Offset(x, cy - th / 2 - 8f), Offset(x, cy + th / 2 + 34f), strokeWidth = 4f)
                paint.color = android.graphics.Color.argb((255 * a).toInt(), 255, 255, 255)
                drawIntoCanvas { it.nativeCanvas.drawText("$m", x, cy + th / 2 + 68f, paint) }
            }
            paint.color = android.graphics.Color.argb(170, 255, 255, 255); paint.isFakeBoldText = false; paint.textSize = 26f
            drawIntoCanvas { it.nativeCanvas.drawText("DAY 0", x0 + 30f, cy + th / 2 + 68f, paint) }
            // the front of the line
            drawCircle(Color.White, 20f, Offset(x1, cy)); drawCircle(acc, 11f, Offset(x1, cy))
            // fire
            val fa = flame.value
            if (fa > 0f) {
                val n = 12; val base = cy - th / 2 + 4f
                for (i in 0 until n) {
                    val x = x0 + (x1 - x0) * (i + 0.5f) / n
                    val fh = (62f + 52f * (0.5f + 0.5f * sin(fl * (1 + i % 3) + i * 1.7f))) * fa
                    val fw = 24f; val sway = sin(fl + i) * 9f
                    val outer = Path().apply { moveTo(x, base); quadraticBezierTo(x - fw, base - fh * 0.45f, x + sway, base - fh); quadraticBezierTo(x + fw, base - fh * 0.45f, x, base); close() }
                    drawPath(outer, Brush.verticalGradient(listOf(Color(0xFFFFE066), Color(0xFFFF8A2A), Color(0xFFE8341C)), startY = base - fh, endY = base))
                    val ih = fh * 0.55f; val iw = fw * 0.5f
                    val inner = Path().apply { moveTo(x, base); quadraticBezierTo(x - iw, base - ih * 0.45f, x + sway * 0.5f, base - ih); quadraticBezierTo(x + iw, base - ih * 0.45f, x, base); close() }
                    drawPath(inner, Color(0xFFFFF4B0).copy(alpha = 0.9f))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(l1, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        if (l2.isNotBlank()) Text(l2, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 20.sp, color = Color.White.copy(alpha = 0.9f))
    }
}

/** tunesimo's missed call: the artist you left on read. */
@Composable
private fun MissedCard(card: Reverb.Card, drift: () -> Float) {
    val acc = LocalAccent.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Eyebrow(card.eyebrow)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.size(270.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val ph = drift() / TAU
                for (i in 0 until 3) {
                    val q = (ph * 5f + i / 3f) % 1f
                    drawCircle(acc.copy(alpha = (1f - q) * 0.40f), size.width * (0.36f + q * 0.14f), style = Stroke(3f))
                }
            }
            ArtistImage(card.big, Modifier.size(190.dp), CircleShape, card.cover)
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 34.dp, bottom = 40.dp).size(46.dp).clip(CircleShape).background(acc), contentAlignment = Alignment.Center) { Text("↙", fontSize = 22.sp, color = INK, fontWeight = FontWeight.Black) }
        }
        Text(card.big.uppercase(), fontSize = 30.sp, fontWeight = FontWeight.Black, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Text(card.pill, Modifier.clip(RoundedCornerShape(50)).background(acc).padding(horizontal = 14.dp, vertical = 6.dp), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = INK)
        Spacer(Modifier.height(14.dp))
        Text(card.line, fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            card.rows.forEach { r ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(r.left, fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.7f))
                    Text(r.right, fontSize = 32.sp, fontWeight = FontWeight.Black, color = acc)
                }
            }
        }
    }
}

/** tunesimo's burnt-out beat: a song's rise and fall over the year. */
@Composable
private fun AreaCard(card: Reverb.Card, active: Boolean) {
    val acc = LocalAccent.current
    val prog by animateFloatAsState(if (active) 1f else 0f, tween(2200, easing = FastOutSlowInEasing), label = "area")
    val l1 = card.line.substringBefore('\n'); val l2 = card.line.substringAfter('\n', "")
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(8.dp))
    Text(l1, fontFamily = FontFamily.Serif, fontSize = 24.sp, lineHeight = 28.sp, color = Color.White)
    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        RCover(card.cover, RoundedCornerShape(12.dp), Modifier.size(70.dp), card.song)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(card.big, fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(card.rows.firstOrNull()?.left.orEmpty(), fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Spacer(Modifier.height(10.dp))
    Canvas(Modifier.fillMaxWidth().height(220.dp)) {
        val w = size.width; val h = size.height; val n = card.bars.size
        if (n < 2) return@Canvas
        val lastIdx = (card.frac * n - 0.5f).toInt().coerceIn(0, n - 1)
        val base = h - 6f
        fun px(i: Int) = (i + 0.5f) / n * w
        val all = ArrayList<Offset>()
        all += Offset(0f, base)
        for (i in 0..lastIdx) all += Offset(px(i), base - card.bars[i] * (h - 50f))
        all += Offset(px(lastIdx) + w / n * 0.5f, base)
        val path = Path().apply {
            moveTo(all[0].x, all[0].y)
            for (i in 1 until all.size - 1) {
                val m = Offset((all[i].x + all[i + 1].x) / 2f, (all[i].y + all[i + 1].y) / 2f)
                quadraticBezierTo(all[i].x, all[i].y, m.x, m.y)
            }
            lineTo(all.last().x, all.last().y)
        }
        clipRect(right = w * prog) {
            drawPath(path, acc.copy(alpha = 0.30f))
            drawPath(path, acc, style = Stroke(6f, cap = StrokeCap.Round))
        }
        val peak = card.bars.indices.maxByOrNull { card.bars[it] } ?: 0
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; typeface = android.graphics.Typeface.MONOSPACE; isFakeBoldText = true; color = 0xFF14121C.toInt() }
        if (prog > 0.5f && card.pill.isNotBlank()) {
            val tw = paint.measureText(card.pill); val cx = (px(peak)).coerceIn(tw / 2 + 16f, w - tw / 2 - 16f); val py = (base - card.bars[peak] * (h - 50f) - 54f).coerceAtLeast(4f)
            drawRoundRect(acc, Offset(cx - tw / 2 - 16f, py), Size(tw + 32f, 46f), CornerRadius(23f))
            drawIntoCanvas { it.nativeCanvas.drawText(card.pill, cx - tw / 2, py + 33f, paint) }
        }
        if (lastIdx < n - 2) {
            val sx = px(lastIdx) + w / n * 0.6f
            drawLine(Color.White.copy(alpha = 0.55f * prog), Offset(sx, base), Offset(w, base), strokeWidth = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 14f)))
            drawCircle(Color.White.copy(alpha = prog), 9f, Offset(px(lastIdx) + w / n * 0.5f, base))
            paint.color = android.graphics.Color.argb((200 * prog).toInt(), 255, 255, 255); paint.isFakeBoldText = false; paint.textSize = 28f
            drawIntoCanvas { it.nativeCanvas.drawText("…and then never again", sx + 14f, base - 22f, paint) }
        }
    }
    Row(Modifier.fillMaxWidth()) { card.barLabels.forEach { Text(it, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontSize = 12.sp, textAlign = TextAlign.Center, color = Color.White.copy(alpha = 0.7f)) } }
    if (l2.isNotBlank()) { Spacer(Modifier.height(10.dp)); Text(l2, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 22.sp, color = Color.White) }
}

/** The most random song, cut out of the newspaper. */
@Composable
private fun RansomCard(card: Reverb.Card, active: Boolean) {
    val acc = LocalAccent.current
    val words = remember(card) { card.big.take(30).split(' ').filter { it.isNotBlank() }.flatMap { w -> w.chunked(9) } }
    val fonts = listOf(FontFamily.Default, FontFamily.Serif, FontFamily.Monospace)
    val fills = listOf(Color.White, acc, Color(0xFF111111))
    val spin by rememberInfiniteTransition(label = "wob").animateFloat(-3f, 3f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "w")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Eyebrow(card.eyebrow)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(210.dp), contentAlignment = Alignment.Center) {
            RCover(card.cover, RoundedCornerShape(10.dp), Modifier.size(190.dp).graphicsLayer { rotationZ = -5f + spin }, card.song)
            Box(Modifier.align(Alignment.CenterEnd).size(96.dp).graphicsLayer { rotationZ = -12f + spin * 2 }.clip(CircleShape).background(acc), contentAlignment = Alignment.Center) {
                Text(card.pill, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 15.sp, color = INK, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(18.dp))
        var idx = 0
        words.forEach { w ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                w.forEach { ch ->
                    val i = idx++
                    val p by animateFloatAsState(if (active) 1f else 0f, tween(350, delayMillis = i * 35), label = "t$i")
                    val fill = fills[(i * 7 + 1) % 3]
                    Box(
                        Modifier.graphicsLayer { rotationZ = ((i * 37) % 9 - 4).toFloat(); alpha = p; translationY = (1f - p) * -60f }.background(fill).padding(horizontal = 5.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(ch.uppercase(), fontFamily = fonts[i % 3], fontWeight = FontWeight.Black, fontSize = 24.sp, color = if (fill == Color(0xFF111111)) Color.White else Color(0xFF111111), fontStyle = if (i % 3 == 1) FontStyle.Italic else FontStyle.Normal)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(card.line, fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = Color.White.copy(alpha = 0.75f))
        Spacer(Modifier.height(16.dp))
        Text("Now what does this say about you?", fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 22.sp, color = Color.White)
    }
}

/** Morning song against night song. Tap a side to hear it. */
@Composable
private fun DuelCard(card: Reverb.Card, page: Int, taps: HashMap<Int, (Offset) -> Boolean>, current: Reverb.Song?, onPick: (Reverb.Song) -> Unit) {
    val acc = LocalAccent.current
    val rects = remember { arrayOfNulls<Rect>(2) }
    DisposableEffect(page) { taps[page] = { o -> rects.any { it?.contains(o) == true } }; onDispose { taps.remove(page) } }
    fun isOn(i: Int) = card.songs.getOrNull(i)?.let { s -> current != null && s.title == current.title && s.artist == current.artist } == true
    @Composable
    fun half(i: Int, label: String, emoji: String, end: Boolean) {
        val r = card.rows.getOrNull(i) ?: return
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).onGloballyPositioned { rects[i] = it.boundsInRoot() }
                .clickable { card.songs.getOrNull(i)?.let(onPick) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (end) Text(emoji, fontSize = 44.sp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp), horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
                Text(label + if (isOn(i)) "  ♪" else "", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, color = acc)
                Text(r.left.uppercase(), fontSize = 28.sp, lineHeight = 30.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = if (end) TextAlign.End else TextAlign.Start)
                Text(r.right, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!end) Text(emoji, fontSize = 44.sp)
        }
    }
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(8.dp))
    Text(card.big, fontFamily = FontFamily.Serif, fontSize = 26.sp, lineHeight = 30.sp, color = Color.White)
    Spacer(Modifier.height(14.dp))
    half(0, "YOUR MORNING SONG", "🌞", false)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(Color.White.copy(alpha = 0.3f)))
        Text("VS", Modifier.padding(horizontal = 10.dp).clip(RoundedCornerShape(50)).background(acc).padding(horizontal = 14.dp, vertical = 4.dp), fontWeight = FontWeight.Black, fontSize = 15.sp, color = INK)
        Box(Modifier.weight(1f).height(1.dp).background(Color.White.copy(alpha = 0.3f)))
    }
    half(1, "YOUR NIGHT SONG", "🌚", true)
    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
        RCover(card.covers.getOrNull(0), RoundedCornerShape(12.dp), Modifier.offset((-58).dp, 0.dp).size(124.dp).graphicsLayer { rotationZ = -6f }, card.coverSongs.getOrNull(0))
        RCover(card.covers.getOrNull(1), RoundedCornerShape(12.dp), Modifier.offset(58.dp, 6.dp).size(124.dp).graphicsLayer { rotationZ = 5f }, card.coverSongs.getOrNull(1))
    }
    Text(card.line.substringBefore('\n'), fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 20.sp, color = Color.White)
}

/** Per-genre top songs; tap a genre to hear its #1. */
@Composable
private fun BoardCard(card: Reverb.Card, page: Int, active: Boolean, taps: HashMap<Int, (Offset) -> Boolean>, current: Reverb.Song?, onPick: (Reverb.Song) -> Unit) {
    val acc = LocalAccent.current
    val rects = remember { arrayOfNulls<Rect>(card.sections.size) }
    DisposableEffect(page) { taps[page] = { o -> rects.any { it?.contains(o) == true } }; onDispose { taps.remove(page) } }
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(6.dp))
    Text(card.big, fontFamily = FontFamily.Serif, fontSize = 30.sp, color = Color.White)
    Spacer(Modifier.height(10.dp))
    card.sections.forEachIndexed { i, s ->
        val p by animateFloatAsState(if (active) 1f else 0f, tween(500, delayMillis = 150 + i * 160, easing = FastOutSlowInEasing), label = "sec$i")
        val on = s.song != null && current != null && s.song.title == current.title && s.song.artist == current.artist
        Column(
            Modifier.fillMaxWidth().padding(vertical = 5.dp).graphicsLayer { alpha = p; translationY = (1f - p) * 60f }
                .clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = if (on) 0.20f else 0.11f))
                .onGloballyPositioned { rects[i] = it.boundsInRoot() }.clickable { s.song?.let(onPick) }.padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.name, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Black, color = acc, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (on) "♪ PLAYING" else "TAP TO PLAY", fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.7f))
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RCover(s.cover, RoundedCornerShape(10.dp), Modifier.size(54.dp), s.song)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("1  " + s.rows[0].left.uppercase(), fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.rows[0].right, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            s.rows.drop(1).take(3).forEachIndexed { j, r ->
                Text("${j + 2}  ${r.left} · ${r.right}", Modifier.padding(top = 4.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The sound status, Spotify's big finale: who you were this year. */
@Composable
private fun PersonaCard(card: Reverb.Card, active: Boolean, drift: () -> Float) {
    val acc = LocalAccent.current
    val a by animateFloatAsState(if (active) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 140f), label = "per")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Eyebrow(card.eyebrow)
        Spacer(Modifier.height(6.dp))
        Text(card.big, fontSize = 40.sp, lineHeight = 42.sp, fontWeight = FontWeight.Black, color = acc, textAlign = TextAlign.Center, modifier = Modifier.graphicsLayer { alpha = a })
        Box(Modifier.size(250.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = 0.55f), Color.Transparent), c, size.width * 0.5f), size.width * 0.5f, c)
                val ph = drift() / TAU
                for (i in 0 until 3) { val q = (ph * 5f + i / 3f) % 1f; drawCircle(acc.copy(alpha = (1f - q) * 0.5f), size.width * (0.22f + q * 0.28f), c, style = Stroke(3f)) }
            }
            Text(card.pill, fontSize = 110.sp, modifier = Modifier.graphicsLayer { translationY = sin(drift() * 2f) * 12f; rotationZ = sin(drift() * 3f) * 6f; scaleX = a; scaleY = a })
        }
        Text(card.line, fontSize = 18.sp, lineHeight = 24.sp, color = acc, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            card.rows.forEach { r ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(r.left, fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.7f))
                    Text(r.right, fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun CountdownCard(card: Reverb.Card, page: Int, active: Boolean, taps: HashMap<Int, (Offset) -> Boolean>, boom: () -> Unit) {
    val n = card.rows.size
    var step by remember { mutableIntStateOf(0) }
    DisposableEffect(page) { taps[page] = { if (step < n) { step++; true } else false }; onDispose { taps.remove(page) } }
    LaunchedEffect(active) { if (active) { while (step < n) { delay(1700); if (step < n) step++ } } }
    LaunchedEffect(step) { if (step == n) boom() }
    val pop = remember(step) { Animatable(0.5f) }
    LaunchedEffect(step) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f)) }
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(10.dp))
    if (step == 0) {
        Big("Ready?", card.font, 64.sp)
        Spacer(Modifier.height(10.dp))
        Text("Counting down your top $n. Tap to speed up.", style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.9f))
        return
    }
    val idx = n - step
    val r = card.rows[idx]
    Column(Modifier.fillMaxWidth().graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = pop.value.coerceIn(0f, 1f) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("#${idx + 1}", fontSize = if (idx == 0) 120.sp else 96.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, color = Color.White)
        Spacer(Modifier.height(10.dp))
        val shape = if (card.artists) CircleShape else RoundedCornerShape(26.dp)
        val dim = if (idx == 0) 190.dp else 150.dp
        if (card.artists) ArtistImage(r.left, Modifier.size(dim), shape, card.covers.getOrNull(idx)) else RCover(card.covers.getOrNull(idx), shape, Modifier.size(dim), card.coverSongs.getOrNull(idx))
        Spacer(Modifier.height(14.dp))
        Big(r.left, card.font, if (r.left.length > 20) 28.sp else 36.sp, TextAlign.Center, 2)
        Text(r.right, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.9f))
    }
    if (step > 1) {
        Spacer(Modifier.height(18.dp))
        for (j in (idx + 1) until n) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).alpha(0.85f)) {
            Text("#${j + 1}", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.width(42.dp))
            Text(card.rows[j].left, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(card.rows[j].right.substringBefore(" ·").takeIf { card.artists } ?: "", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun GuessCard(card: Reverb.Card, page: Int, active: Boolean, taps: HashMap<Int, (Offset) -> Boolean>, advance: () -> Unit, boom: () -> Unit) {
    var picked by remember { mutableStateOf<Int?>(null) }
    // A wrong guess says so, then moves straight on to the countdown.
    LaunchedEffect(picked) { val p = picked; if (p != null && p != card.answer) { delay(1800); advance() } }
    val rects = remember { arrayOfNulls<Rect>(card.rows.size) }
    DisposableEffect(page) { taps[page] = { o -> rects.any { it?.contains(o) == true } }; onDispose { taps.remove(page) } }
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(12.dp))
    Big(card.big, card.font, 34.sp)
    Spacer(Modifier.height(20.dp))
    card.rows.forEachIndexed { i, r ->
        val chosen = picked == i; val right = i == card.answer; val done = picked != null; val won = done && picked == card.answer
        val bg = when { won && right -> Color.White; done && chosen && !won -> Color(0xFFFF4D6D).copy(alpha = 0.85f); else -> Color.White.copy(alpha = 0.16f) }
        val fg = if (won && right) Color(0xFF14121C) else Color.White
        val p by animateFloatAsState(if (active) 1f else 0f, tween(450, delayMillis = 200 + i * 130, easing = FastOutSlowInEasing), label = "opt")
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp).graphicsLayer { alpha = p; translationY = (1f - p) * 60f }
                .clip(RoundedCornerShape(22.dp)).background(bg).border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(22.dp))
                .onGloballyPositioned { rects[i] = it.boundsInRoot() }
                .clickable(enabled = !done) { picked = i; if (i == card.answer) boom() }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (card.artists) ArtistImage(r.left, Modifier.size(64.dp), CircleShape, card.covers.getOrNull(i)) else RCover(card.covers.getOrNull(i), RoundedCornerShape(14.dp), Modifier.size(64.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(r.left, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (won) Text(r.right, fontSize = 14.sp, color = fg.copy(alpha = 0.8f))
            }
            if (won && right) Text("#1", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 26.sp, color = fg)
        }
    }
    Spacer(Modifier.height(14.dp))
    picked?.let {
        Text(
            if (it == card.answer) "Nailed it. You know your own taste." else "Not quite…",
            style = MaterialTheme.typography.titleMedium, color = Color.White,
        )
    } ?: Text("Tap one. No peeking at your stats.", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
}

@Composable
private fun RecordCard(card: Reverb.Card, art: String?) {
    val spin by rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart), label = "s")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Eyebrow(card.eyebrow)
        Spacer(Modifier.height(22.dp))
        Box(Modifier.size(250.dp).graphicsLayer { rotationZ = spin }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Color(0xFF0B0A10), size.width / 2)
                for (i in 1..9) drawCircle(Color.White.copy(alpha = 0.06f), size.width / 2 * (0.42f + i * 0.06f), style = Stroke(1.5f))
                drawArc(Color.White.copy(alpha = 0.12f), 200f, 40f, false, Offset(14f, 14f), Size(size.width - 28f, size.height - 28f), style = Stroke(6f, cap = StrokeCap.Round))
            }
            Box(Modifier.size(118.dp).clip(CircleShape).background(Color(card.b))) {
                if (art != null) RCover(art, CircleShape, Modifier.fillMaxSize(), card.song)
                else if (card.artists) ArtistImage(card.big, Modifier.fillMaxSize(), CircleShape)
            }
            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(0xFF14121C)))
        }
        Spacer(Modifier.height(22.dp))
        Big(card.big, card.font, null, TextAlign.Center, 2)
        Spacer(Modifier.height(10.dp))
        Text(card.line, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.92f), textAlign = TextAlign.Center)
    }
}

@Composable
private fun ClockCard(card: Reverb.Card, active: Boolean) {
    val prog by animateFloatAsState(if (active) 1f else 0f, tween(1800, easing = FastOutSlowInEasing), label = "clock")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Eyebrow(card.eyebrow)
        Spacer(Modifier.height(16.dp))
        Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height / 2); val inner = size.width * 0.27f; val maxLen = size.width * 0.21f
                drawCircle(Color.White.copy(alpha = 0.12f), inner - 8f, c, style = Stroke(2f))
                card.bars.forEachIndexed { i, v ->
                    val a = (i / 24f) * TAU - TAU / 4
                    val p = (prog * 26f - i).coerceIn(0f, 1f)
                    val len = (10f + maxLen * v) * p
                    drawLine(Color.White.copy(alpha = 0.55f + 0.45f * v), Offset(c.x + cos(a) * inner, c.y + sin(a) * inner), Offset(c.x + cos(a) * (inner + len), c.y + sin(a) * (inner + len)), strokeWidth = 15f, cap = StrokeCap.Round)
                }
            }
            Text("12 am", Modifier.align(Alignment.TopCenter), fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
            Text("6 am", Modifier.align(Alignment.CenterEnd), fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
            Text("12 pm", Modifier.align(Alignment.BottomCenter), fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
            Text("6 pm", Modifier.align(Alignment.CenterStart), fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
            Text(card.big, Modifier.width(150.dp), fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Black, fontSize = 24.sp, color = Color.White, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(14.dp))
        Text(card.line, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.92f))
    }
}

@Composable
private fun HeatCard(card: Reverb.Card, active: Boolean) {
    val prog by animateFloatAsState(if (active) 1f else 0f, tween(2600, easing = LinearEasing), label = "heat")
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(10.dp))
    Big(card.big, card.font, 34.sp)
    Spacer(Modifier.height(18.dp))
    Canvas(Modifier.fillMaxWidth().height(330.dp)) {
        val labelW = 34f; val cell = (size.width - labelW) / 31f; val gap = 3f
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(200, 255, 255, 255); textSize = cell * 0.9f }
        "JFMAMJJASOND".forEachIndexed { r, ch -> drawIntoCanvas { it.nativeCanvas.drawText(ch.toString(), 2f, r * (size.height / 12f) + size.height / 24f + paint.textSize / 3f, paint) } }
        val ch = size.height / 12f
        card.bars.forEachIndexed { idx, v ->
            if (v < 0f) return@forEachIndexed
            val r = idx / 31; val c = idx % 31
            if (idx / 372f > prog) return@forEachIndexed
            drawRoundRect(Color.White.copy(alpha = 0.10f + 0.90f * v), Offset(labelW + c * cell + gap / 2, r * ch + (ch - cell) / 2 + gap / 2), Size(cell - gap, cell - gap), CornerRadius(4f))
        }
    }
    Spacer(Modifier.height(14.dp))
    Text(card.line, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = Color.White.copy(alpha = 0.92f))
}

@Composable
private fun BubblesCard(card: Reverb.Card, drift: () -> Float) {
    val spots = remember { listOf(0.5f to 0.5f, 0.2f to 0.26f, 0.8f to 0.3f, 0.24f to 0.78f, 0.8f to 0.76f, 0.5f to 0.1f, 0.52f to 0.92f) }
    val appear = remember(card) { Animatable(0f) }
    LaunchedEffect(card) { appear.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth().aspectRatioSquare()) {
        Canvas(Modifier.fillMaxSize()) {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true }
            card.rows.forEachIndexed { i, r ->
                if (i >= spots.size) return@forEachIndexed
                val rad = (0.075f + 0.17f * card.bars[i]) * size.width * appear.value
                val c = Offset(spots[i].first * size.width + sin(drift() + i * 1.3f) * 10f, spots[i].second * size.height + cos(drift() * 1.2f + i) * 10f)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.14f)), c, rad), rad, c)
                drawCircle(Color.White.copy(alpha = 0.6f), rad, c, style = Stroke(2f))
                paint.textSize = (rad * 0.34f).coerceIn(22f, 46f)
                val name = if (r.left.length > 11) r.left.take(10) + "…" else r.left
                drawIntoCanvas { it.nativeCanvas.drawText(name, c.x, c.y + paint.textSize / 3, paint) }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Big(card.big, card.font, 40.sp)
    Text(card.line, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.9f))
}

private fun Modifier.aspectRatioSquare(): Modifier = this.then(Modifier.height(340.dp))

@Composable
private fun WrapCard(card: Reverb.Card, page: Int, active: Boolean, story: Reverb.Story, taps: HashMap<Int, (Offset) -> Boolean>, boom: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val rects = remember { arrayOfNulls<Rect>(2) }
    DisposableEffect(page) { taps[page] = { o -> rects.any { it?.contains(o) == true } }; onDispose { taps.remove(page) } }
    LaunchedEffect(active) { if (active) boom() }
    val tiles = remember(card) { card.covers.indices.map { card.covers[it] to card.coverSongs.getOrNull(it) }.filter { it.first != null || it.second != null }.distinctBy { it.first ?: it.second?.title }.take(6) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Eyebrow(card.eyebrow)
        if (tiles.size >= 3) {
            Spacer(Modifier.height(18.dp))
            tiles.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) { row.forEach { RCover(it.first, RoundedCornerShape(16.dp), Modifier.size(96.dp), it.second) } } }
        }
        Spacer(Modifier.height(16.dp))
        Big(card.big, 3, 84.sp, TextAlign.Center, 1)
        Text(card.line, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.92f))
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(if (saving) "Saving…" else "Save top songs", Modifier.onGloballyPositioned { rects[0] = it.boundsInRoot() }) {
                if (saving) return@Pill
                saving = true
                scope.launch {
                    val n = withContext(Dispatchers.IO) { runCatching { saveTops(context, story) }.getOrDefault(0) }
                    saving = false
                    Toast.makeText(context, if (n > 0) "Saved \"Reverb ${story.year}\" with $n songs" else "Couldn't match them on your server", Toast.LENGTH_LONG).show()
                }
            }
            Pill("Share picture", Modifier.onGloballyPositioned { rects[1] = it.boundsInRoot() }) {
                scope.launch { withContext(Dispatchers.IO) { ReverbImage.share(context, story.share, story.year, story.summary) } }
            }
        }
    }
}

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text, fontWeight = FontWeight.Bold, color = Color(0xFF14121C),
        modifier = modifier.clip(CircleShape).background(Color.White).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

private suspend fun saveTops(context: android.content.Context, story: Reverb.Story): Int {
    val repo = EntryPointAccessors.fromApplication(context.applicationContext, JellyRepoEntry::class.java).repo()
    val ids = ArrayList<String>()
    for (s in story.topSongs) {
        val nt = TasteEngine.norm(s.title)
        val hit = runCatching { repo.searchSongs(s.title, 30) }.getOrDefault(emptyList()).filter { TasteEngine.norm(it.title) == nt }
            .let { m -> m.firstOrNull { TasteEngine.norm(it.artist).contains(TasteEngine.norm(s.artist)) } ?: m.firstOrNull() } ?: continue
        hit.internalTrackId?.let { if (it !in ids) ids += it }
    }
    if (ids.isNotEmpty()) repo.createPlaylist("Reverb ${story.year}", ids)
    return ids.size
}
