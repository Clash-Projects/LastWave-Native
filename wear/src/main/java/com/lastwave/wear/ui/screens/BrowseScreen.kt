package com.lastwave.wear.ui.screens

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.core.sync.WearPlaylistItem
import com.lastwave.wear.ui.theme.LastWaveWearTheme

/** Covers are squares: a circle would cut their corners off. */
internal val CoverShape = RoundedCornerShape(5.dp)

@Composable
fun HomeScreen(
    connected: Boolean,
    outputOnWatch: Boolean,
    onRetry: () -> Unit,
    onNowPlaying: () -> Unit,
    onPlaylists: () -> Unit,
    onQueue: () -> Unit,
    onSettings: () -> Unit,
    newVersion: String? = null,
    onUpdate: () -> Unit = {},
) {
    WatchList("LastWave") { spec ->
        if (newVersion != null) {
            item { WatchAction("Version $newVersion is out", "Tap to update", spec, onUpdate) }
        }
        if (!connected && !outputOnWatch) {
            item { WatchAction("Phone not connected", "Retry connection", spec, onRetry) }
        }
        item {
            WatchAction(
                "Now Playing",
                if (outputOnWatch) "On this watch" else "On your phone",
                spec,
                onNowPlaying,
            )
        }
        item { WatchAction("Playlists", "Synced for your watch", spec, onPlaylists) }
        item { WatchAction("Queue", "Upcoming songs", spec, onQueue) }
        item { WatchAction("Settings", transformationSpec = spec, onClick = onSettings) }
    }
}

@Composable
fun SettingsScreen(
    newVersion: String?,
    onUpdate: () -> Unit,
    sentryEnabled: Boolean = com.lastwave.wear.WearApp.instance.isSentryEnabled,
    onToggleSentry: (Boolean) -> Unit = { com.lastwave.wear.WearApp.instance.setSentryEnabled(it) },
) {
    WatchList("Settings") { spec ->
        item {
            WatchAction("App update", newVersion?.let { "Version $it is out" } ?: "Version ${com.lastwave.wear.BuildConfig.VERSION_NAME}", spec, onUpdate)
        }
        item {
            var reporting by remember(sentryEnabled) { mutableStateOf(sentryEnabled) }
            WatchAction(
                "Crash reporting",
                if (reporting) "On: tap to turn off" else "Off: tap to turn on",
                spec,
            ) {
                reporting = !reporting
                onToggleSentry(reporting)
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
    WatchList("Playlists") { spec ->
        if (!connected && !standalone) {
            item { WatchAction("Phone not connected", "Retry connection", spec, onRetry) }
        }
        if (syncError != null) {
            item { WatchAction("Sync issue", syncError, spec, onRefresh) }
        }
        when {
            playlists.isEmpty() && isSyncing -> item { WatchMessage("Loading playlists from phone...") }
            playlists.isEmpty() && syncError == null -> item {
                WatchMessage("No playlists synced yet. Choose playlists in LastWave phone settings > Wear OS")
            }
        }
        items(playlists, key = { it.id }) { playlist ->
            FilledTonalButton(
                onClick = { onOpenPlaylist(playlist) },
                transformation = SurfaceTransformation(spec),
                modifier = Modifier
                    .fillMaxWidth()
                    .transformedHeight(this, spec)
                    .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                icon = if (playlist.artworkUrl == null) {
                    null
                } else {
                    {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(playlist.artworkUrl)
                                .size(64)
                                .build(),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .size(ButtonDefaults.IconSize)
                                .clip(CoverShape),
                        )
                    }
                },
                label = { Text(playlist.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                secondaryLabel = { Text("${playlist.trackCount} tracks", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
internal fun WatchScreenScaffold(
    scrollState: TransformingLazyColumnState,
    modifier: Modifier = Modifier,
    edgeButton: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    val scrollIndicator: @Composable BoxScope.() -> Unit = {
        if (!LocalScrollCaptureInProgress.current) {
            ScrollIndicator(
                state = scrollState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
    if (edgeButton != null) {
        ScreenScaffold(
            scrollState = scrollState,
            edgeButton = edgeButton,
            modifier = modifier,
            scrollIndicator = scrollIndicator,
            content = content,
        )
    } else {
        ScreenScaffold(
            scrollState = scrollState,
            modifier = modifier,
            scrollIndicator = scrollIndicator,
            content = content,
        )
    }
}

@Composable
internal fun WatchList(
    title: String,
    content: TransformingLazyColumnScope.(TransformationSpec) -> Unit,
) {
    val state = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    WatchScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(
            state = state,
            contentPadding = padding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item { WatchListHeader(title, transformationSpec) }
            content(transformationSpec)
        }
    }
}

@Composable
internal fun TransformingLazyColumnItemScope.WatchListHeader(
    text: String,
    transformationSpec: TransformationSpec,
) {
    ListHeader(
        modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, transformationSpec)
            .minimumVerticalContentPadding(ListHeaderDefaults.minimumTopListContentPadding),
        transformation = SurfaceTransformation(transformationSpec),
    ) {
        Text(
            text = text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun TransformingLazyColumnItemScope.WatchAction(
    title: String,
    subtitle: String = "",
    transformationSpec: TransformationSpec,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        transformation = SurfaceTransformation(transformationSpec),
        modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, transformationSpec)
            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
        label = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = if (subtitle.isBlank()) null else {
            { Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        },
    )
}

@Composable
internal fun WatchMessage(text: String) {
    Text(
        text = text,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
internal fun HomeScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            HomeScreen(
                connected = true,
                outputOnWatch = false,
                onRetry = {},
                onNowPlaying = {},
                onPlaylists = {},
                onQueue = {},
                onSettings = {},
            )
        }
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
internal fun BrowseScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            BrowseScreen(
                playlists = listOf(
                    WearPlaylistItem("1", "Liked Songs", trackCount = 128),
                    WearPlaylistItem("2", "Late Night Synthwave", trackCount = 42),
                ),
                connected = true,
                onRetry = {},
                onOpenPlaylist = {},
            )
        }
    }
}
