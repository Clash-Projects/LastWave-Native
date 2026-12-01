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
fun HomeScreen(connected: Boolean, onRetry: () -> Unit, onNowPlaying: () -> Unit,
    onPlaylists: () -> Unit, onQueue: () -> Unit) {
    WatchList("LastWave") {
        if (!connected) item { WatchAction("Phone not connected", "Retry connection", onRetry) }
        item { WatchAction("Now Playing", "Control your phone", onNowPlaying) }
        item { WatchAction("Playlists", "Chosen on your phone", onPlaylists) }
        item { WatchAction("Queue", "Upcoming tracks", onQueue) }
    }
}

@Composable
fun BrowseScreen(playlists: List<WearPlaylistItem>, connected: Boolean,
    onRetry: () -> Unit, onOpenPlaylist: (WearPlaylistItem) -> Unit) {
    WatchList("Playlists") {
        if (!connected) item { WatchAction("Phone not connected", "Retry connection", onRetry) }
        if (playlists.isEmpty()) item { WatchMessage("Choose playlists in LastWave phone settings > Wear OS") }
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
