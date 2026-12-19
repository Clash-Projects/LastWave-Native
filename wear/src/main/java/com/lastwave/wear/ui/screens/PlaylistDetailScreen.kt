package com.lastwave.wear.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberOverscrollEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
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

    WatchScreenScaffold(
        scrollState = listState,
        edgeButton = if ((connected || standalone) && !tracks.isNullOrEmpty()) {
            {
                EdgeButton(
                    onClick = onPlayAll,
                    buttonSize = EdgeButtonSize.Small,
                    modifier = Modifier.scrollable(
                        listState,
                        orientation = Orientation.Vertical,
                        reverseDirection = true,
                        overscrollEffect = rememberOverscrollEffect(),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play All",
                    )
                }
            }
        } else {
            null
        },
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item { WatchListHeader(playlistTitle, transformationSpec) }

            when {
                !connected && !standalone -> {
                    item { WatchAction("Phone not connected", "Retry connection", transformationSpec, onRetry) }
                }
                tracks == null && isLoading -> {
                    item { WatchMessage("Loading tracks...", transformationSpec) }
                }
                tracks == null && syncError != null -> {
                    item { WatchAction(syncError, "Tap to retry", transformationSpec, onLoadTracks) }
                }
                tracks == null && standalone -> {
                    item { WatchMessage("Tracks are not synced to this watch yet", transformationSpec) }
                }
                tracks == null -> {
                    item { WatchAction("Load tracks", "Tap to retry", transformationSpec, onLoadTracks) }
                }
                tracks.isEmpty() -> {
                    item { WatchMessage("No tracks available", transformationSpec) }
                }
                else -> {
                    itemsIndexed(tracks, key = { idx, t -> "${idx}_${t.id}" }) { index, track ->
                        FilledTonalButton(
                            onClick = { onPlayTrackAt(index, track) },
                            transformation = SurfaceTransformation(transformationSpec),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                                .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                            icon = {
                                if (!track.artworkUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(track.artworkUrl).size(72).build(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(ButtonDefaults.IconSize)
                                            .clip(CircleShape),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(ButtonDefaults.IconSize)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            modifier = Modifier.size(ButtonDefaults.SmallIconSize),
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
            if (connected && hasMore) {
                item { WatchAction("Load more", transformationSpec = transformationSpec, onClick = onLoadMore) }
            }
        }
    }
}

@WearPreviewDevices
@WearPreviewFontScales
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
