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
            Text("A countdown, a guessing game and a few surprises. Tap to play.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
        }
    }
    if (open) ReverbStory { open = false }
}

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
    val shown = remember { intArrayOf(0) }
    DisposableEffect(Unit) { onDispose { if (started[0]) runCatching { player.pause() } } }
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
            } else {
                val pager = rememberPagerState { story.cards.size }
                // The song a card is about plays behind it, from your own library.
                LaunchedEffect(pager.currentPage, muted) {
                    shown[0] = pager.currentPage
                    if (muted) { if (started[0]) runCatching { player.pause() }; lastKey[0] = null; return@LaunchedEffect }
                    val song = story.cards[pager.currentPage].song ?: return@LaunchedEffect
                    val k = keyOf(song)
                    if (k == lastKey[0]) return@LaunchedEffect
                    val t = found[k] ?: withContext(Dispatchers.IO) {
                        runCatching {
                            val repo = EntryPointAccessors.fromApplication(context.applicationContext, JellyRepoEntry::class.java).repo()
                            val nt = TasteEngine.norm(song.title); val na = TasteEngine.norm(song.artist)
                            val same = repo.searchSongs(song.title, 30).filter { TasteEngine.norm(it.title) == nt }
                            same.firstOrNull { val a = TasteEngine.norm(it.artist); a.contains(na) || na.contains(a) } ?: same.firstOrNull()
                        }.getOrNull()
                    }?.also { found[k] = it } ?: return@LaunchedEffect
                    lastKey[0] = k; started[0] = true
                    runCatching { player.playQueue(listOf(t), 0, "Reverb") }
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
                    CardPage(story.cards[page], page, on, story, taps, { s -> s?.let { found[keyOf(it)]?.artworkUrl } }, onClose)
                }
                Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    story.cards.indices.forEach { i ->
                        Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i <= pager.currentPage) 0.95f else 0.28f)))
                    }
                }
            }
            Row(Modifier.statusBarsPadding().align(Alignment.TopEnd).padding(top = 14.dp, end = 4.dp)) {
                loaded.second?.let { st ->
                    IconButton(onClick = { muted = !muted }) { Icon(Icons.Filled.MusicNote, if (muted) "Music off" else "Music on", tint = Color.White.copy(alpha = if (muted) 0.35f else 1f)) }
                    IconButton(onClick = {
                        val c = st.cards.getOrNull(shown[0]) ?: return@IconButton
                        val target = if (c.kind == Kind.WRAP) st.share else (c.share ?: c)
                        scope.launch { withContext(Dispatchers.IO) { ReverbImage.share(context, target, st.year, st.summary) } }
                    }) { Icon(Icons.Filled.Share, "Share this card as a picture", tint = Color.White) }
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
            }
        }
    }
}

private fun fam(f: Int) = when (f) { 1 -> FontFamily.Serif; 2 -> FontFamily.Monospace; 3 -> FontFamily.Cursive; else -> FontFamily.Default }

@Composable
private fun Eyebrow(t: String) = Text(t, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = Color.White.copy(alpha = 0.8f))

@Composable
private fun Big(text: String, font: Int, size: androidx.compose.ui.unit.TextUnit? = null, align: TextAlign = TextAlign.Start, maxLines: Int = 3) {
    val s = size ?: when { text.length <= 8 -> 68.sp; text.length <= 14 -> 46.sp; text.length <= 24 -> 34.sp; else -> 26.sp }
    Text(
        text, fontSize = s, lineHeight = s * 1.05f, fontFamily = fam(font), textAlign = align,
        fontWeight = if (font == 3) FontWeight.Bold else FontWeight.Black, fontStyle = if (font == 1) FontStyle.Italic else FontStyle.Normal,
        color = Color.White, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun counted(big: String, active: Boolean): Pair<String, String> {
    val m = remember(big) { Regex("^([\\d,]+)(.*)$").find(big) }
    val target = m?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
    val v by animateIntAsState(if (active && target != null) target else 0, tween(1500, easing = FastOutSlowInEasing), label = "count")
    return if (m != null && target != null) java.text.NumberFormat.getIntegerInstance().format(v) to m.groupValues[2] else "" to big
}

// ---------------------------------------------------------------------------------------------------------------------

@Composable
private fun CardPage(card: Reverb.Card, page: Int, on: Float, story: Reverb.Story, taps: HashMap<Int, (Offset) -> Boolean>, artFor: (Reverb.Song?) -> String?, onClose: () -> Unit) {
    val active = on > 0.99f
    val t = rememberInfiniteTransition(label = "p")
    val drift by t.animateFloat(0f, TAU, infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart), label = "drift")
    var fire by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(card.a), Color(card.b)), Offset.Zero, Offset.Infinite))) {
        Backdrop(card, drift)
        if (card.kind == Kind.RECORD) {
            val u = card.cover ?: artFor(card.song)
            if (u != null) CoverImage(u, RoundedCornerShape(0.dp), Modifier.fillMaxSize().alpha(0.22f).blur(36.dp))
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 56.dp)
                .graphicsLayer { alpha = on; translationY = (1f - on) * 60f },
            verticalArrangement = Arrangement.Center,
        ) {
            when (card.kind) {
                Kind.INTRO -> IntroCard(card, active, drift)
                Kind.RING -> RingCard(card, active, drift)
                Kind.COUNTDOWN -> CountdownCard(card, page, active, taps) { fire++ }
                Kind.GUESS -> GuessCard(card, page, active, taps) { fire++ }
                Kind.RECORD -> RecordCard(card, card.cover ?: artFor(card.song))
                Kind.CLOCK -> ClockCard(card, active)
                Kind.HEAT -> HeatCard(card, active)
                Kind.BUBBLES -> BubblesCard(card, drift)
                Kind.WRAP -> WrapCard(card, page, active, story, taps) { fire++ }
                Kind.STAT -> StatCard(card, active)
            }
        }
        Confetti(fire)
    }
}

// ---- backgrounds ------------------------------------------------------------------------------------------------------

@Composable
private fun Backdrop(card: Reverb.Card, drift: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height; val ph = drift / TAU
        val white = { a: Float -> Color.White.copy(alpha = a) }
        when (card.bg) {
            Reverb.Bg.ORBS -> {
                val dx = sin(drift) * w * 0.06f; val dy = cos(drift) * h * 0.03f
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
                        while (x <= w + 12f) { lineTo(x, base + sin(x / w * TAU * (k + 0.5f) + drift * k) * amp); x += 12f }
                        lineTo(w, h); close()
                    }
                    drawPath(p, white(0.05f + 0.03f * k))
                }
            }
            Reverb.Bg.STARS -> {
                for (i in 0 until 70) {
                    val x = (i * 37 % 100) / 100f * w; val y = (i * 61 % 100) / 100f * h * 0.85f
                    drawCircle(white(0.25f + 0.55f * (0.5f + 0.5f * sin(drift * 2 + i))), 2f + (i % 3) * 1.5f, Offset(x, y))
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
private fun IntroCard(card: Reverb.Card, active: Boolean, drift: Float) {
    val tiles = remember(card) { card.covers.filterNotNull().distinct().take(12) }
    Box(Modifier.fillMaxSize()) {
        if (tiles.size >= 4) Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = -9f; scaleX = 1.15f; scaleY = 1.15f }) {
            Column(Modifier.align(Alignment.Center).alpha(0.30f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.chunked(3).forEachIndexed { r, row ->
                    Row(Modifier.graphicsLayer { translationX = sin(drift + r) * 24f }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { CoverImage(it, RoundedCornerShape(18.dp), Modifier.size(112.dp)) }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Row {
                "REVERB".forEachIndexed { i, ch ->
                    val p by animateFloatAsState(if (active) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 180f), label = "l$i")
                    Text(ch.toString(), fontSize = 54.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 2.sp,
                        modifier = Modifier.graphicsLayer { alpha = p.coerceIn(0f, 1f); translationY = (1f - p) * 220f; scaleX = 0.6f + 0.4f * p; scaleY = 0.6f + 0.4f * p })
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(card.line, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 20.sp, color = Color.White.copy(alpha = 0.92f))
            Spacer(Modifier.height(6.dp))
            Text(card.eyebrow.removePrefix("REVERB "), fontSize = 15.sp, letterSpacing = 6.sp, color = Color.White.copy(alpha = 0.8f), fontWeight = FontWeight.Bold)
        }
        Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp)) {
            val n = 30; val gap = 6f; val bw = (size.width - gap * (n - 1)) / n
            for (i in 0 until n) {
                val v = 0.18f + 0.82f * abs(sin(drift * 3 + i * 0.45f) * cos(drift * 2 + i * 0.2f))
                drawRoundRect(Color.White.copy(alpha = 0.75f), Offset(i * (bw + gap), size.height * (1f - v)), Size(bw, size.height * v), CornerRadius(6f))
            }
        }
    }
}

@Composable
private fun StatCard(card: Reverb.Card, active: Boolean) {
    val (num, rest) = counted(card.big, active)
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(14.dp))
    if (card.artists) { ArtistImage(card.big, Modifier.size(130.dp), CircleShape, card.cover); Spacer(Modifier.height(16.dp)) }
    else if (card.cover != null) { CoverImage(card.cover, RoundedCornerShape(24.dp), Modifier.size(150.dp)); Spacer(Modifier.height(18.dp)) }
    Big(num + rest, card.font)
    if (card.line.isNotBlank()) { Spacer(Modifier.height(12.dp)); Text(card.line, style = MaterialTheme.typography.titleMedium, fontFamily = fam(if (card.font == 2) 2 else 0), color = Color.White.copy(alpha = 0.92f)) }
    if (card.rows.isNotEmpty()) {
        Spacer(Modifier.height(18.dp))
        card.rows.forEachIndexed { i, r ->
            val p by animateFloatAsState(if (active) 1f else 0f, tween(450, delayMillis = 250 + i * 140, easing = FastOutSlowInEasing), label = "row")
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).graphicsLayer { alpha = p; translationX = (1f - p) * 80f }, verticalAlignment = Alignment.CenterVertically) {
                Text(r.left, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun RingCard(card: Reverb.Card, active: Boolean, drift: Float) {
    val (num, rest) = counted(card.big, active)
    val prog by animateFloatAsState(if (active) 1f else 0f, tween(1700, easing = FastOutSlowInEasing), label = "ring")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Eyebrow(card.eyebrow)
        Spacer(Modifier.height(26.dp))
        Box(Modifier.size(290.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 30f; val pad = sw / 2 + 14f
                drawArc(Color.White.copy(alpha = 0.16f), 0f, 360f, false, Offset(pad, pad), Size(size.width - 2 * pad, size.height - 2 * pad), style = Stroke(sw))
                drawArc(Color.White, -90f, 360f * card.frac * prog, false, Offset(pad, pad), Size(size.width - 2 * pad, size.height - 2 * pad), style = Stroke(sw, cap = StrokeCap.Round))
                rotate(drift * 57.3f * 0.5f) { for (i in 0 until 60) rotate(i * 6f) { drawLine(Color.White.copy(alpha = if (i % 5 == 0) 0.5f else 0.2f), Offset(size.width / 2, 0f), Offset(size.width / 2, if (i % 5 == 0) 12f else 6f), strokeWidth = 2f) } }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (num.isNotEmpty()) { Text(num, fontSize = 62.sp, fontWeight = FontWeight.Black, color = Color.White); Text(rest.trim(), fontSize = 22.sp, color = Color.White.copy(alpha = 0.9f)) }
                else Text(rest, fontSize = 34.sp, fontWeight = FontWeight.Black, color = Color.White, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(card.line, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.92f), textAlign = TextAlign.Center)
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
        if (card.artists) ArtistImage(r.left, Modifier.size(dim), shape, card.covers.getOrNull(idx)) else CoverImage(card.covers.getOrNull(idx), shape, Modifier.size(dim))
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
private fun GuessCard(card: Reverb.Card, page: Int, active: Boolean, taps: HashMap<Int, (Offset) -> Boolean>, boom: () -> Unit) {
    var picked by remember { mutableStateOf<Int?>(null) }
    val rects = remember { arrayOfNulls<Rect>(card.rows.size) }
    DisposableEffect(page) { taps[page] = { o -> rects.any { it?.contains(o) == true } }; onDispose { taps.remove(page) } }
    Eyebrow(card.eyebrow)
    Spacer(Modifier.height(12.dp))
    Big(card.big, card.font, 34.sp)
    Spacer(Modifier.height(20.dp))
    card.rows.forEachIndexed { i, r ->
        val chosen = picked == i; val right = i == card.answer; val done = picked != null
        val bg = when { done && right -> Color.White; done && chosen -> Color(0xFFFF4D6D).copy(alpha = 0.85f); else -> Color.White.copy(alpha = 0.16f) }
        val fg = if (done && right) Color(0xFF14121C) else Color.White
        val p by animateFloatAsState(if (active) 1f else 0f, tween(450, delayMillis = 200 + i * 130, easing = FastOutSlowInEasing), label = "opt")
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp).graphicsLayer { alpha = p; translationY = (1f - p) * 60f }
                .clip(RoundedCornerShape(22.dp)).background(bg).border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(22.dp))
                .onGloballyPositioned { rects[i] = it.boundsInRoot() }
                .clickable(enabled = !done) { picked = i; if (i == card.answer) boom() }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (card.artists) ArtistImage(r.left, Modifier.size(64.dp), CircleShape, card.covers.getOrNull(i)) else CoverImage(card.covers.getOrNull(i), RoundedCornerShape(14.dp), Modifier.size(64.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(r.left, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (done) Text(r.right, fontSize = 14.sp, color = fg.copy(alpha = 0.8f))
            }
            if (done && right) Text("#1", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 26.sp, color = fg)
        }
    }
    Spacer(Modifier.height(14.dp))
    picked?.let {
        Text(
            if (it == card.answer) "Nailed it. You know your own taste." else "Close! It was ${card.rows[card.answer].left}. Swipe for the countdown.",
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
                if (art != null) CoverImage(art, CircleShape, Modifier.fillMaxSize())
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
private fun BubblesCard(card: Reverb.Card, drift: Float) {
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
                val c = Offset(spots[i].first * size.width + sin(drift + i * 1.3f) * 10f, spots[i].second * size.height + cos(drift * 1.2f + i) * 10f)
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
    val tiles = remember(card) { card.covers.filterNotNull().distinct().take(6) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Eyebrow(card.eyebrow)
        if (tiles.size >= 3) {
            Spacer(Modifier.height(18.dp))
            tiles.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) { row.forEach { CoverImage(it, RoundedCornerShape(16.dp), Modifier.size(96.dp)) } } }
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
