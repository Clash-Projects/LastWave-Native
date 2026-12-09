package com.lastwave.app.ui.stats

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.player.LocalMusicPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lastwave.app.data.taste.PlayStats
import com.lastwave.app.data.taste.Reverb
import com.lastwave.app.data.taste.TasteEngine
import com.lastwave.app.ui.common.JellyRepoEntry
import com.lastwave.app.ui.library.CoverImage
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The card on the Listening Stats screen that opens Reverb. */
@Composable
fun ReverbEntry(modifier: Modifier = Modifier) {
    if (!Reverb.visible()) return
    var open by remember { mutableStateOf(false) }
    val year = remember { Reverb.year() }
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2B1B7A), Color(0xFF7B2FF7), Color(0xFFF107A3))))
            .clickable { open = true }.padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column {
            Text("REVERB $year", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, color = Color.White.copy(alpha = 0.8f))
            Text("Your year in sound", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = Color.White)
            Text("Tops, firsts, skips and a few surprises. Tap to play your story.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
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
    val found = remember { HashMap<String, PlayableTrack?>() }
    val shown = remember { intArrayOf(0) }
    DisposableEffect(Unit) { onDispose { if (started[0]) runCatching { player.pause() } } }
    val loaded by produceState<Pair<Boolean, Reverb.Story?>>(false to null) {
        value = true to withContext(Dispatchers.IO) { runCatching { Reverb.build(context) }.getOrNull() }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF14121C))) {
            val story = loaded.second
            if (story == null) {
                if (!loaded.first) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                else Text("Not enough listening this year yet. Come back after a few more songs.", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(32.dp))
            } else {
                val pager = rememberPagerState { story.cards.size }
                // Music from your own library behind each card: the song that card is about, when it is on your server.
                LaunchedEffect(pager.currentPage) {
                    shown[0] = pager.currentPage
                    val song = story.cards[pager.currentPage].song ?: return@LaunchedEffect
                    val k = song.title + "|" + song.artist
                    if (k == lastKey[0]) return@LaunchedEffect
                    val t = found.getOrPut(k) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val repo = EntryPointAccessors.fromApplication(context.applicationContext, JellyRepoEntry::class.java).repo()
                                repo.searchSongs("${song.title} ${song.artist}", 6).firstOrNull { TasteEngine.norm(it.title) == TasteEngine.norm(song.title) }
                            }.getOrNull()
                        }
                    } ?: return@LaunchedEffect
                    lastKey[0] = k; started[0] = true
                    player.playQueue(listOf(t), 0, "Reverb")
                }
                HorizontalPager(
                    pager, Modifier.fillMaxSize().pointerInput(story) {
                        detectTapGestures { o ->
                            val target = if (o.x < size.width / 3f) pager.currentPage - 1 else pager.currentPage + 1
                            if (target in 0 until story.cards.size) scope.launch { pager.animateScrollToPage(target) }
                        }
                    },
                ) { page ->
                    val on by animateFloatAsState(if (pager.currentPage == page) 1f else 0f, label = "in")
                    CardPage(story.cards[page], on, last = page == story.cards.size - 1, story = story, onClose = onClose)
                }
                Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    story.cards.indices.forEach { i ->
                        Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i <= pager.currentPage) 0.95f else 0.28f)))
                    }
                }
            }
            Row(Modifier.statusBarsPadding().align(Alignment.TopEnd).padding(top = 14.dp, end = 4.dp)) {
                loaded.second?.let { st ->
                    IconButton(onClick = {
                        val card = st.cards.getOrNull(shown[0]) ?: return@IconButton
                        scope.launch { withContext(Dispatchers.IO) { ReverbImage.share(context, if (shown[0] == st.cards.size - 1) st.share else card, st.year, st.summary) } }
                    }) { Icon(Icons.Filled.Share, "Share this card as a picture", tint = Color.White) }
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
            }
        }
    }
}

@Composable
private fun CardPage(card: Reverb.Card, on: Float, last: Boolean, story: Reverb.Story, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val drift by rememberInfiniteTransition(label = "drift").animateFloat(0f, 6.2832f, infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val beat by rememberInfiniteTransition(label = "beat").animateFloat(0.96f, 1.06f, infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(card.a), Color(card.b)), Offset.Zero, Offset.Infinite))) {
        // Slow drifting orbs and soft rings that breathe with a steady beat.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val dx = kotlin.math.sin(drift) * w * 0.06f; val dy = kotlin.math.cos(drift) * h * 0.03f
            drawCircle(Color.White.copy(alpha = 0.10f), w * 0.7f, Offset(w + dx, h * 0.05f + dy))
            drawCircle(Color.White.copy(alpha = 0.07f), w * 1.0f, Offset(w - dx, h * 0.05f - dy))
            drawCircle(Color.Black.copy(alpha = 0.16f), w * 0.8f, Offset(dx, h * 1.05f + dy))
            val c = Offset(w * 0.18f + dy, h * 0.82f)
            for (i in 1..3) drawCircle(Color.White.copy(alpha = 0.10f - i * 0.025f), w * 0.12f * i * beat, c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
            for (i in 0 until 9) {
                val a = drift + i * 0.7f
                drawCircle(Color.White.copy(alpha = 0.18f), 3f + (i % 3) * 2f, Offset(w * ((i * 0.13f + 0.05f) % 1f) + kotlin.math.sin(a) * 20f, h * (0.9f - ((drift / 6.2832f + i * 0.11f) % 1f) * 0.9f)))
            }
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 56.dp)
                .graphicsLayer { alpha = on; translationY = (1f - on) * 60f },
            verticalArrangement = Arrangement.Center,
        ) {
            Text(card.eyebrow, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = Color.White.copy(alpha = 0.8f))
            Spacer(Modifier.height(14.dp))
            if (card.cover != null) {
                CoverImage(card.cover, RoundedCornerShape(24.dp), Modifier.size(150.dp))
                Spacer(Modifier.height(18.dp))
            }
            val m = remember(card.big) { Regex("^([\\d,]+)(.*)$").find(card.big) }
            val target = m?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
            val counted by animateIntAsState(if (on > 0.5f && target != null) target else 0, tween(1500, easing = FastOutSlowInEasing), label = "count")
            val bigText = if (m != null && target != null) java.text.NumberFormat.getIntegerInstance().format(counted) + m.groupValues[2] else card.big
            val size = when { card.big.length <= 8 -> 68.sp; card.big.length <= 14 -> 46.sp; card.big.length <= 24 -> 34.sp; else -> 26.sp }
            Text(bigText, fontSize = size, lineHeight = size * 1.05f, fontWeight = FontWeight.Black, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (card.line.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(card.line, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.92f))
            }
            if (card.rows.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                card.rows.forEachIndexed { i, r ->
                    val p by animateFloatAsState(if (on > 0.99f) 1f else 0f, tween(450, delayMillis = 250 + i * 140, easing = FastOutSlowInEasing), label = "row")
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).graphicsLayer { alpha = p; translationX = (1f - p) * 80f }, verticalAlignment = Alignment.CenterVertically) {
                        Text(r.left, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.right, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = Color.White.copy(alpha = 0.85f))
                    }
                }
            }
            if (card.bars.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                    card.bars.forEachIndexed { i, v0 ->
                        val v by animateFloatAsState(if (on > 0.99f) v0 else 0f, tween(600, delayMillis = i * 30, easing = FastOutSlowInEasing), label = "bar")
                        Box(Modifier.weight(1f).fillMaxHeight(v.coerceIn(0.04f, 1f)).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.88f))) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    card.barLabels.forEach { l -> Box(Modifier.weight(1f)) { Text(l, fontSize = 10.sp, color = Color.White.copy(alpha = 0.8f), softWrap = false, modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true)) } }
                }
            }
            if (last) {
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill(if (saving) "Saving…" else "Save top songs") {
                        if (saving) return@Pill
                        saving = true
                        scope.launch {
                            val n = withContext(Dispatchers.IO) { runCatching { saveTops(context, story) }.getOrDefault(0) }
                            saving = false
                            Toast.makeText(context, if (n > 0) "Saved \"Reverb ${story.year}\" with $n songs" else "Couldn't match them on your server", Toast.LENGTH_LONG).show()
                        }
                    }
                    Pill("Share picture") { scope.launch { withContext(Dispatchers.IO) { ReverbImage.share(context, story.share, story.year, story.summary) } } }
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Text(
        text, fontWeight = FontWeight.Bold, color = Color(0xFF14121C),
        modifier = Modifier.clip(CircleShape).background(Color.White).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

private suspend fun saveTops(context: android.content.Context, story: Reverb.Story): Int {
    val repo = EntryPointAccessors.fromApplication(context.applicationContext, JellyRepoEntry::class.java).repo()
    val ids = ArrayList<String>()
    for (s in story.topSongs) {
        val first = s.artist.split(Regex("[,;&]")).first().trim()
        val hit = runCatching { repo.searchSongs("${s.title} $first", 6) }.getOrDefault(emptyList())
            .firstOrNull { TasteEngine.norm(it.title) == TasteEngine.norm(s.title) } ?: continue
        hit.internalTrackId?.let { if (it !in ids) ids += it }
    }
    if (ids.isNotEmpty()) repo.createPlaylist("Reverb ${story.year}", ids)
    return ids.size
}
