package com.lastwave.wear.ui.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.*
import com.lastwave.core.sync.WearPlaylistItem

@Composable
fun HomeScreen(connected: Boolean, outputOnWatch: Boolean, onRetry: () -> Unit, onNowPlaying: () -> Unit,
    onToggleOutput: () -> Unit, onPlaylists: () -> Unit, onQueue: () -> Unit) {
    WatchList("LastWave") {
        if (!connected && !outputOnWatch) item { WatchAction("Phone not connected", "Retry connection", onRetry) }
        item { WatchAction("Now Playing", if (outputOnWatch) "Play independently" else "Control playback", onNowPlaying) }
        item { WatchAction(if (outputOnWatch) "Playing on this watch" else "Playing on your phone",
            if (outputOnWatch) "Tap to switch to phone" else "Tap to play independently", onToggleOutput) }
        item { WatchAction("Playlists", "Synced for your watch", onPlaylists) }
        item { WatchAction("Queue", "Upcoming tracks", onQueue) }
        item {
            var reporting by remember { mutableStateOf(com.lastwave.wear.WearApp.instance.isSentryEnabled) }
            WatchAction("Crash reporting", if (reporting) "On: tap to turn off" else "Off: tap to turn on") {
                reporting = !reporting
                com.lastwave.wear.WearApp.instance.setSentryEnabled(reporting)
            }
        }
    }
}

@Composable
fun BrowseScreen(
    playlists: List<WearPlaylistItem>,
    connected: Boolean,
    onRetry: () -> Unit,
    onOpenPlaylist: (WearPlaylistItem) -> Unit,
    standalone: Boolean = false,
    isSyncing: Boolean = false,
    syncError: String? = null,
    onRefresh: () -> Unit = onRetry,
) {
    LaunchedEffect(connected, playlists.isEmpty()) {
        if (connected && playlists.isEmpty()) onRefresh()
    }
    WatchList("Playlists") {
        if (!connected && !standalone) item { WatchAction("Phone not connected", "Retry connection", onRetry) }
        if (syncError != null) item { WatchAction("Sync issue", syncError, onRefresh) }
        when {
            playlists.isEmpty() && isSyncing -> item { WatchMessage("Loading playlists from phone...") }
            playlists.isEmpty() && syncError == null ->
                item { WatchMessage("No playlists synced yet. Choose playlists in LastWave phone settings > Wear OS") }
        }
        items(playlists, key = { it.id }) { playlist ->
            FilledTonalButton(onClick = { onOpenPlaylist(playlist) }, modifier = Modifier.fillMaxWidth(),
                icon = if (playlist.artworkUrl == null) null else { {
                    AsyncImage(model = ImageRequest.Builder(LocalContext.current).data(playlist.artworkUrl).size(64).build(),
                        contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(32.dp).clip(CircleShape))
                } },
                label = { Text(playlist.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                secondaryLabel = { Text("${playlist.trackCount} tracks") })
        }
    }
}

@Composable
internal fun WatchList(title: String, content: androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope.() -> Unit) {
    val state = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxSize()) {
            item { ListHeader { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
            content()
        }
    }
}

@Composable
internal fun WatchAction(title: String, subtitle: String = "", onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth(),
        label = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = if (subtitle.isBlank()) null else {
            { Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        })
}

@Composable
internal fun WatchMessage(text: String) {
    Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().padding(16.dp))
}
