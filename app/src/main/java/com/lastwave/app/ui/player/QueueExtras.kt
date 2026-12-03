package com.lastwave.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.behind.Annotation
import com.lastwave.app.data.behind.Behind
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.behind.BehindViewModel
import kotlinx.coroutines.flow.StateFlow

private val CardShape = RoundedCornerShape(22.dp)
private val CardBg = Color.White.copy(alpha = 0.09f)

@Composable
private fun GlassCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(CardBg)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
    ) { content() }
}

/** The next few songs in play order, with "View more" when there are others lined up behind them. */
@Composable
internal fun UpNextCard(state: MusicPlayerState, player: MusicPlayer, onMore: () -> Unit) {
    val total = (state.queue.size - state.currentIndex - 1).coerceAtLeast(0)
    val upcoming = remember(state.queue, state.currentIndex, state.shuffleEnabled, state.repeatMode) {
        val fromPlayer = if (state.shuffleEnabled) runCatching { player.peekUpcomingIndices(3) }.getOrDefault(emptyList()) else emptyList()
        fromPlayer.filter { it in state.queue.indices && it != state.currentIndex }.ifEmpty {
            ((state.currentIndex + 1) until state.queue.size).take(3).toList()
        }
    }
    GlassCard {
        Text(if (state.shuffleEnabled) "Up next in shuffle order" else "Up next", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.Bold)
        if (upcoming.isEmpty()) {
            Text("Nothing queued after this song.", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(top = 6.dp))
        }
        upcoming.forEachIndexed { order, qi ->
            val item = state.queue[qi]
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).clickable { player.seekToQueueItem(qi) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${order + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(20.dp))
                PlayerArtwork(item, Modifier.size(42.dp), 8.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.95f))
                    Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f))
                }
            }
        }
        val more = total - upcoming.size
        if (more > 0 || total > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                if (more > 0) "View more ($more)" else "View queue",
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onMore).padding(vertical = 6.dp, horizontal = 2.dp),
            )
        }
    }
}

/** Story, lyrics (following the song) and the people behind it, as separate cards under the queue. */
@Composable
internal fun BehindCards(
    track: PlayableTrack,
    lyricsState: LyricsUiState,
    progress: StateFlow<PlaybackProgressState>?,
    viewModel: BehindViewModel = hiltViewModel(),
) {
    var data by remember(track.title, track.artist) { mutableStateOf<Behind?>(null) }
    var loading by remember(track.title, track.artist) { mutableStateOf(true) }
    LaunchedEffect(track.title, track.artist) {
        loading = true
        viewModel.repo.cached(track)?.let { data = it }
        data = viewModel.repo.load(track) ?: data
        loading = false
    }
    val uri = LocalUriHandler.current
    val d = data
    Text("Behind the song", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(top = 4.dp, start = 4.dp))
    if (loading && d == null) {
        GlassCard { Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
            Spacer(Modifier.width(10.dp))
            Text("Looking this up…", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f))
        } }
    }
    d?.story?.let { s ->
        GlassCard {
            Text("The story", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(s.text, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.88f))
            val link = s.url
            Text(
                "From ${s.source}" + if (link != null) "  ·  Read more" else "",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp).then(if (link != null) Modifier.clickable { runCatching { uri.openUri(link) } } else Modifier),
            )
        }
    }
    LyricsCard(lyricsState, progress, d?.annotations.orEmpty())
    if (d != null && d.credits.isNotEmpty()) {
        GlassCard {
            Text("The people", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
            d.credits.groupBy { it.role }.forEach { (role, list) ->
                Text(role, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(top = 10.dp))
                Text(list.joinToString(", ") { c -> if (c.detail != null) "${c.name} (${c.detail})" else c.name }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.92f))
            }
        }
    }
    if (!loading && d != null && d.isEmpty) {
        Text("Nothing found about this song yet.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(start = 4.dp))
    }
}

private class TimedNote(val timeMs: Long, val note: Annotation)

private fun normLyric(s: String) = s.lowercase().replace(Regex("[^a-z0-9 ]"), "").replace(Regex("\\s+"), " ").trim()

/** Pins each Genius annotation to the lyric line it quotes (its time, or its place in the song when the lyrics aren't timed). */
private fun timeNotes(notes: List<Annotation>, texts: List<String>, times: List<Long>?, durationMs: Long): List<TimedNote> {
    if (notes.isEmpty() || texts.isEmpty()) return emptyList()
    val norm = texts.map { normLyric(it) }
    // All the lyrics as one string, so a quote that starts mid-line or runs over several lines still lands on its line.
    val starts = IntArray(norm.size)
    val joined = StringBuilder()
    norm.forEachIndexed { i, l -> starts[i] = joined.length; joined.append(l).append(' ') }
    val text = joined.toString()
    return notes.mapNotNull { n ->
        val frag = normLyric(n.fragment)
        if (frag.length < 3) return@mapNotNull null
        var at = -1
        for (len in intArrayOf(70, 45, 28, 16, 8)) {
            val key = frag.take(len).trim()
            if (key.length < 3) continue
            at = text.indexOf(key)
            if (at >= 0) break
        }
        if (at < 0 && frag.length > 20) at = text.indexOf(frag.takeLast(20).trim()).let { if (it >= 0) it else -1 }
        if (at < 0) {
            // Words in common, for when the spelling differs a little from Genius's copy.
            val words = frag.split(' ').filter { it.length > 2 }.toSet()
            if (words.size < 3) return@mapNotNull null
            val best = norm.indices.maxByOrNull { i -> norm[i].split(' ').count { it in words } } ?: return@mapNotNull null
            if (norm[best].split(' ').count { it in words } * 2 < words.size.coerceAtMost(norm[best].split(' ').size)) return@mapNotNull null
            at = starts[best]
        }
        val idx = starts.indexOfLast { it <= at }.coerceAtLeast(0)
        val t = times?.getOrNull(idx) ?: (durationMs * idx / texts.size.coerceAtLeast(1))
        TimedNote(t, n)
    }.sortedBy { it.timeMs }.distinctBy { it.timeMs }
}

/**
 * The lyrics card. When the song has Genius annotations it shows each one, in time with the song, under the lyric it is
 * about; each stays up long enough to read (with a line counting it down) and the next waits its turn. In between it
 * shows the synced lyrics. Tap for all the lyrics.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsCard(lyricsState: LyricsUiState, progress: StateFlow<PlaybackProgressState>?, annotations: List<Annotation>) {
    val ok = lyricsState as? LyricsUiState.Success ?: return
    if (ok.isInstrumental) return
    var all by remember { mutableStateOf(false) }
    val pos by (progress ?: remember { kotlinx.coroutines.flow.MutableStateFlow(PlaybackProgressState()) }).collectAsStateWithLifecycle()
    val lines = ok.lines.filter { it.text.isNotBlank() }
    val plain = ok.plainLyrics?.lines()?.filter { it.isNotBlank() }.orEmpty()
    if (lines.isEmpty() && plain.isEmpty()) return
    val texts = if (lines.isNotEmpty()) lines.map { it.text } else plain
    val synced = ok.isSynced && lines.isNotEmpty()
    val timed = remember(annotations, texts, synced, pos.durationMs) { timeNotes(annotations, texts, if (synced) lines.map { it.timeMs } else null, pos.durationMs) }
    val cur = if (synced) lines.indexOfLast { it.timeMs <= pos.positionMs }.coerceAtLeast(0) else 0

    // Which annotation is up: the latest one that's due, but each stays for a readable stretch before the next replaces it.
    val dueCount = timed.count { it.timeMs <= pos.positionMs }
    var shownIdx by remember(timed) { mutableStateOf(-1) }
    var expired by remember(timed) { mutableStateOf(true) }
    var shownAt by remember(timed) { mutableStateOf(0L) }
    fun dwellOf(i: Int): Long {
        val n = timed.getOrNull(i) ?: return 0L
        val gap = timed.getOrNull(i + 1)?.let { it.timeMs - n.timeMs } ?: 0L
        return maxOf(9_000L, minOf(24_000L, maxOf(gap, n.note.text.length * 55L)))
    }
    LaunchedEffect(dueCount, timed) {
        if (dueCount - 1 < shownIdx) { shownIdx = dueCount - 1; expired = shownIdx < 0; shownAt = android.os.SystemClock.elapsedRealtime() } // seeked back
        while (shownIdx < dueCount - 1) {
            val wait = if (shownIdx < 0 || expired) 0L else (dwellOf(shownIdx) - (android.os.SystemClock.elapsedRealtime() - shownAt)).coerceAtLeast(0L)
            if (wait > 0) kotlinx.coroutines.delay(wait)
            // Far behind (a skip ahead): jump near the latest instead of replaying every note.
            shownIdx = if (dueCount - 1 - shownIdx > 2) dueCount - 2 else shownIdx + 1
            shownAt = android.os.SystemClock.elapsedRealtime(); expired = false
        }
    }
    LaunchedEffect(shownIdx) {
        if (shownIdx >= 0) { expired = false; kotlinx.coroutines.delay(dwellOf(shownIdx)); expired = true }
    }
    val active = timed.getOrNull(shownIdx)?.takeIf { !expired }

    GlassCard(onClick = { all = true }) {
        if (active != null) {
            Text(if (active.note.verified) "Lyric annotation  \u2713" else "Lyric annotation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(8.dp))
            Text("\u201C" + active.note.fragment.trim().lines().filter { it.isNotBlank() }.take(3).joinToString(" / ") + "\u201D",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text(active.note.text, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.88f), maxLines = 9, overflow = TextOverflow.Ellipsis)
            val bar = remember(shownIdx) { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(shownIdx) { bar.snapTo(0f); bar.animateTo(1f, androidx.compose.animation.core.tween(dwellOf(shownIdx).toInt(), easing = androidx.compose.animation.core.LinearEasing)) }
            Spacer(Modifier.height(12.dp))
            androidx.compose.material3.LinearProgressIndicator(progress = { 1f - bar.value }, modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)), color = MaterialTheme.colorScheme.primary, trackColor = Color.White.copy(alpha = 0.12f))
            Text("Tap for all lyrics", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        } else {
            Text("Lyrics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(8.dp))
            texts.getOrNull(cur - 1)?.takeIf { synced }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Text(texts.getOrElse(cur) { "" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(vertical = 2.dp))
            texts.getOrNull(cur + 1)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Text("Tap to see all lyrics", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        }
    }
    if (all) {
        ModalBottomSheet(onDismissRequest = { all = false }, containerColor = MaterialTheme.colorScheme.surface) {
            val list = rememberLazyListState()
            LaunchedEffect(Unit) { if (synced) runCatching { list.scrollToItem((cur - 2).coerceAtLeast(0)) } }
            LazyColumn(state = list, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(texts) { i, t ->
                    val activeLine = synced && i == cur
                    Text(
                        t, style = MaterialTheme.typography.titleMedium, fontWeight = if (activeLine) FontWeight.Bold else FontWeight.Normal,
                        color = if (activeLine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = if (synced) 0.75f else 0.9f),
                    )
                }
            }
        }
    }
}
