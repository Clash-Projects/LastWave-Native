package com.lastwave.wear.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.ui.theme.LastWaveWearTheme

@Composable
fun PlaylistDetailScreen(
    playlistTitle: String,
    tracks: List<WearTrackItem>?,
    onLoadTracks: () -> Unit,
    onPlayAll: () -> Unit,
    onPlayTrackAt: (Int, WearTrackItem) -> Unit,
    hasMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    connected: Boolean = true,
    onRetry: () -> Unit = {},
    contentVersion: Int = 0,
    standalone: Boolean = false,
    isLoading: Boolean = false,
    syncError: String? = null,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    LaunchedEffect(playlistTitle, contentVersion, connected) {
        if (connected) onLoadTracks()
    }

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            if ((connected || standalone) && !tracks.isNullOrEmpty()) {
                EdgeButton(
                    onClick = onPlayAll,
                    buttonSize = EdgeButtonSize.Small,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play All",
                    )
                }
            }
        },
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                ) {
                    Text(
                        text = playlistTitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            when {
                !connected && !standalone -> item { WatchAction("Phone not connected", "Retry connection", onRetry) }
                tracks == null && isLoading -> item { WatchMessage("Loading tracks...") }
                tracks == null && syncError != null -> item { WatchAction(syncError, "Tap to retry", onLoadTracks) }
                tracks == null && standalone -> item { WatchMessage("Tracks are not synced to this watch yet") }
                tracks == null -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            WatchAction("Load tracks", "Tap to retry", onLoadTracks)
                        }
                    }
                }
                tracks.isEmpty() -> {
                    item {
                        Text(
                            text = "No tracks available",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                        )
                    }
                }
                else -> {
                    itemsIndexed(tracks, key = { idx, t -> "${idx}_${t.id}" }) { index, track ->
                        FilledTonalButton(
                            onClick = { onPlayTrackAt(index, track) },
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            icon = {
                                if (!track.artworkUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(track.artworkUrl).size(72).build(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            },
                            label = {
                                Text(
                                    text = track.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            secondaryLabel = {
                                Text(
                                    text = track.artist.ifBlank { "Unknown Artist" },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }
            if (connected && hasMore) item { WatchAction("Load more", onClick = onLoadMore) }
        }
    }
}

@WearPreviewDevices
@Composable
internal fun PlaylistDetailScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            PlaylistDetailScreen(
                playlistTitle = "Liked Songs",
                tracks = listOf(
                    WearTrackItem(id = "1", title = "Midnight City", artist = "M83"),
                    WearTrackItem(id = "2", title = "Resonance", artist = "Home"),
                    WearTrackItem(id = "3", title = "Nightcall", artist = "Kavinsky"),
                ),
                onLoadTracks = {},
                onPlayAll = {},
                onPlayTrackAt = { _, _ -> },
            )
        }
    }
}
