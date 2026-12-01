package com.lastwave.wear.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Watch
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
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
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
import com.lastwave.core.sync.WearPlaylistItem
import com.lastwave.wear.data.OutputMode
import com.lastwave.wear.ui.theme.LastWaveWearTheme

@Composable
fun BrowseScreen(
    outputMode: OutputMode,
    isPhoneConnected: Boolean,
    queueSize: Int,
    playlists: List<WearPlaylistItem>,
    onToggleOutputMode: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenPlaylist: (WearPlaylistItem) -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    LaunchedEffect(Unit) {
        if (playlists.isEmpty()) onRefresh()
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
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
                    Text("Library")
                }
            }

            item {
                FilledTonalButton(
                    onClick = onOpenSearch,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text("Search", maxLines = 1) },
                    secondaryLabel = { Text("Stream over Wi-Fi / LTE", maxLines = 1) },
                )
            }

            item {
                FilledTonalButton(
                    onClick = onToggleOutputMode,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = if (outputMode == OutputMode.WATCH) Icons.Rounded.Watch else Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                        )
                    },
                    label = {
                        Text(
                            text = if (outputMode == OutputMode.WATCH) "Playing on Watch" else "Playing on Phone",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = if (isPhoneConnected) "Tap to switch target" else "Phone disconnected",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }

            item {
                Button(
                    onClick = onOpenQueue,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                        )
                    },
                    label = { Text("Active Queue", maxLines = 1) },
                    secondaryLabel = {
                        Text(
                            text = if (queueSize > 0) "$queueSize tracks" else "Empty",
                            maxLines = 1,
                        )
                    },
                )
            }

            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                ) {
                    Text("Playlists & Mixes")
                }
            }

            if (playlists.isEmpty()) {
                item {
                    Text(
                        text = if (isPhoneConnected) {
                            "No synced playlists yet • Use Search to stream standalone"
                        } else {
                            "Phone offline • Use Search to stream over Wi-Fi / LTE"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                item {
                    FilledTonalButton(
                        onClick = onRefresh,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        icon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        label = { Text("Sync from Phone") },
                    )
                }
            } else {
                items(playlists, key = { it.id }) { playlist ->
                    FilledTonalButton(
                        onClick = { onOpenPlaylist(playlist) },
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        icon = {
                            if (!playlist.artworkUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context).data(playlist.artworkUrl).size(72).build(),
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
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (playlist.isRadio) Icons.Rounded.Radio else Icons.Rounded.LibraryMusic,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        },
                        label = {
                            Text(
                                text = playlist.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        secondaryLabel = if (playlist.subtitle.isNotBlank()) {
                            {
                                Text(
                                    text = playlist.subtitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else null,
                    )
                }
            }

            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                ) {
                    Text("More")
                }
            }

            item {
                FilledTonalButton(
                    onClick = onOpenSettings,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("Watch Settings") },
                )
            }
        }
    }
}

@WearPreviewDevices
@Composable
internal fun BrowseScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            BrowseScreen(
                outputMode = OutputMode.PHONE,
                isPhoneConnected = true,
                queueSize = 18,
                playlists = listOf(
                    WearPlaylistItem(id = "liked_songs", title = "Liked Songs", subtitle = "42 tracks"),
                    WearPlaylistItem(id = "downloaded_songs", title = "Downloaded", subtitle = "12 tracks offline"),
                    WearPlaylistItem(id = "radio_mix", title = "Quick Mix Radio", subtitle = "Endless mix", isRadio = true),
                ),
                onToggleOutputMode = {},
                onOpenSearch = {},
                onOpenQueue = {},
                onOpenPlaylist = {},
                onOpenSettings = {},
                onRefresh = {},
            )
        }
    }
}
