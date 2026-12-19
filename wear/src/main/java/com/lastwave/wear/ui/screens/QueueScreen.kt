package com.lastwave.wear.ui.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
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
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.ui.theme.LastWaveWearTheme

@Composable
fun QueueScreen(
    queue: WearQueuePayload,
    connected: Boolean = true,
    onRetry: () -> Unit = {},
    onSelectIndex: (Int) -> Unit,
    standalone: Boolean = false,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    LaunchedEffect(queue.currentIndex) {
        if (queue.currentIndex in queue.tracks.indices) {
            listState.scrollToItem(queue.currentIndex + 1)
        }
    }

    WatchScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                WatchListHeader(
                    text = queue.sourceLabel.ifBlank { "Queue" },
                    transformationSpec = transformationSpec,
                )
            }

            if (!connected && !standalone) {
                item { WatchAction("Phone not connected", "Retry connection", transformationSpec, onRetry) }
            }
            if (queue.tracks.isEmpty()) {
                item { WatchMessage("Nothing in queue", transformationSpec) }
            } else {
                itemsIndexed(queue.tracks, key = { idx, t -> "${idx}_${t.id}" }) { index, track ->
                    val isCurrent = index == queue.currentIndex
                    Button(
                        onClick = { onSelectIndex(index) },
                        enabled = connected || standalone,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        colors = if (isCurrent) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        } else {
                            ButtonDefaults.filledTonalButtonColors()
                        },
                        icon = {
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = "Playing",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                            } else if (!track.artworkUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context).data(track.artworkUrl).size(72).build(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(ButtonDefaults.IconSize)
                                        .clip(CircleShape),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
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
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
internal fun QueueScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            QueueScreen(
                queue = WearQueuePayload(
                    currentIndex = 1,
                    sourceLabel = "Liked Songs",
                    tracks = listOf(
                        WearTrackItem(id = "1", title = "Intro", artist = "M83"),
                        WearTrackItem(id = "2", title = "Midnight City", artist = "M83"),
                        WearTrackItem(id = "3", title = "Reunion", artist = "M83"),
                    ),
                ),
                onSelectIndex = {},
            )
        }
    }
}
