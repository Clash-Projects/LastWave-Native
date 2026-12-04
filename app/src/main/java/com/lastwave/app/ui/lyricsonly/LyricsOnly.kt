package com.lastwave.app.ui.lyricsonly

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.lastwave.app.data.jellyfin.JellyLyrics
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.lyrics.LyricsRepository
import com.lastwave.app.data.lyrics.LyricsResult
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.player.LocalMusicPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Lyrics-only mode: read a song's lyrics full screen without playing it. Opened from a song's menu ("View lyrics"), or by
 * tapping a song in the library while Settings > Player look > "Tap a song to read its lyrics" is on. Lyrics come from the
 * same places as in the player (saved next to downloads, embedded, Jellyfin, LRCLIB), so downloaded songs work offline.
 */
object JwLyricsOnly {
    /** The song being shown, or null. */
    var request by mutableStateOf<PlayableTrack?>(null)
    fun open(track: PlayableTrack) { request = track }
}

@HiltViewModel
class LyricsOnlyViewModel @Inject constructor(
    private val jellyLyrics: JellyLyrics,
    private val repo: LyricsRepository,
    private val settings: SettingsPreferences,
) : ViewModel() {
    /** null while loading, empty when none was found. */
    suspend fun load(track: PlayableTrack): String {
        val lrc = runCatching { jellyLyrics.pathFor(track) }.getOrNull()
        val result = runCatching {
            repo.getLyrics(
                title = track.title, artist = track.artist, album = track.album,
                durationSeconds = track.durationMs?.takeIf { it > 0 }?.let { (it / 1000).toInt() },
                wordByWord = false, videoId = track.videoId, localLrcPath = lrc,
                localAudioUrl = track.playbackUrl?.takeIf { it.startsWith("file://") || it.startsWith("content://") },
            )
        }.getOrNull()
        return when (result) {
            is LyricsResult.Success -> when {
                result.isInstrumental -> "Instrumental"
                result.lines.isNotEmpty() -> result.lines.joinToString("\n") { it.text.trim() }
                else -> result.plainLyrics.orEmpty()
            }
            else -> ""
        }.trim()
    }
}

@Composable
fun LyricsOnlyHost() {
    val track = JwLyricsOnly.request ?: return
    val vm = hiltViewModel<LyricsOnlyViewModel>()
    val player = LocalMusicPlayer.current
    var text by androidx.compose.runtime.remember(track) { mutableStateOf<String?>(null) }
    LaunchedEffect(track) { text = vm.load(track) }
    Dialog(onDismissRequest = { JwLyricsOnly.request = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { JwLyricsOnly.request = null }) { Icon(Icons.Filled.Close, "Close") }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = { player.playQueue(listOf(track), sourceLabel = "Lyrics"); JwLyricsOnly.request = null }) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Text("Play")
                }
            }
            val t = text
            when {
                t == null -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator() }
                t.isEmpty() -> Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No lyrics found for this song.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Text(t, fontSize = 22.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(48.dp))
                }
            }
        }
    }
}
