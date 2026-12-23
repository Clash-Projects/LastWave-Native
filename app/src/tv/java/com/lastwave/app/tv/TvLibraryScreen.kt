@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.playlist.ExportFormat
import com.lastwave.app.ui.playlist.PlaylistSortMode
import com.lastwave.app.ui.playlist.PlaylistViewModel

@Composable
fun TvLibraryScreen(onNavigate: (String) -> Unit, viewModel: PlaylistViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<SavedPlaylist?>(null) }
    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose { }
    }
    val message = state.toastMessage ?: when {
        state.isLoading && state.playlists.isEmpty() -> "Loading library…"
        !state.isLoading && state.playlists.isEmpty() && state.spotifyPlaylists.isEmpty() -> "Create or import a playlist to start your library."
        else -> null
    }
    val cards = state.playlists.map { playlist ->
        TvLibraryCard(
            "playlist:${playlist.id}", playlist.title, "${playlist.remoteTrackCount ?: playlist.tracks.size} songs",
            playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
            { selected = playlist },
        ) { onNavigate(Screen.PlaylistDetail.createRoute(playlist.id)) }
    } + if (!state.isSpotifySyncEnabled) emptyList() else state.spotifyPlaylists.map { playlist ->
        TvLibraryCard(
            "spotify:${playlist.id}", playlist.name, playlist.trackCount?.let { "$it songs · Spotify" } ?: "Spotify", playlist.artworkUrl, null,
        ) { onNavigate(Screen.FeedPlaylistDetail.createRoute("sp_${playlist.id}")) }
    }
    TvLibraryLayout(
        cards = cards,
        message = message,
        actions = listOf(
            TvPageAction("Downloads", Icons.Rounded.Download) { onNavigate(Screen.Downloads.route) },
            TvPageAction("Device music", Icons.Rounded.FolderOpen) { onNavigate("tv_local_music") },
            TvPageAction("New playlist", Icons.Rounded.Add) { viewModel.openCreateDialog() },
            TvPageAction("Import", Icons.AutoMirrored.Rounded.Input) { onNavigate(Screen.ExternalPlaylistImport.route) },
            TvPageAction("Refresh", Icons.Rounded.Refresh) { viewModel.load() },
        ),
        sorts = PlaylistSortMode.entries.map { mode -> TvOption(mode.name.tvLabel(), state.sortMode == mode) { viewModel.setSortMode(mode) } },
    )
    selected?.let { playlist -> TvPlaylistActions(playlist, viewModel, { selected = null }, onNavigate) }
    TvPlaylistDialogs(viewModel)
}

internal class TvLibraryCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val onHold: (() -> Unit)?,
    val onOpen: () -> Unit,
)

@Composable
internal fun TvLibraryLayout(cards: List<TvLibraryCard>, message: String?, actions: List<TvPageAction>, sorts: List<TvOption>) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(152.dp),
        modifier = Modifier.fillMaxSize().focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp),
    ) {
        item(key = "top", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TvHeading("Library")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.focusRestorer(), contentPadding = PaddingValues(4.dp)) {
                    items(actions, key = { it.label }) { action -> TvButton(action.label, action.onClick, icon = action.icon) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Playlists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f).focusRestorer(), contentPadding = PaddingValues(4.dp)) {
                        items(sorts, key = { it.label }) { sort -> TvButton(sort.label, sort.choose, selected = sort.selected) }
                    }
                    if (cards.isNotEmpty()) Text("Hold OK for options", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (message != null) TvMessage(message)
            }
        }
        items(cards, key = { it.id }) { card ->
            TvCard(card.title, card.subtitle, card.artwork, card.onOpen, Modifier.fillMaxWidth(), onHold = card.onHold)
        }
    }
}

@Composable
internal fun TvPlaylistActions(
    playlist: SavedPlaylist,
    viewModel: PlaylistViewModel,
    onDismiss: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            viewModel.setCustomCover(playlist.id, uri.toString())
        }
        onDismiss()
    }
    fun share(format: ExportFormat) {
        runCatching { viewModel.exportShare(playlist.id, format) }
            .onSuccess { onDismiss() }
            .onFailure { error = "No compatible sharing app is available. Export the playlist instead." }
    }
    val wide = Modifier.fillMaxWidth()
    TvPlayerDialog(playlist.title, onDismiss) {
        error?.let { item { TvMessage(it) } }
        item { TvButton(if (playlist.isPinned) "Unpin" else "Pin", { viewModel.togglePinned(playlist.id); onDismiss() }, wide) }
        if (!playlist.isYouTubeOnly) {
            if (playlist.mode != LIKED_SONGS_MODE) {
                item { TvButton("Rename", { viewModel.requestRename(playlist.id); onDismiss() }, wide) }
            }
            item { TvButton("Change cover", {
                try { coverPicker.launch(arrayOf("image/*")) }
                catch (_: android.content.ActivityNotFoundException) {
                    error = "This TV has no file picker. Install a compatible document provider to select a cover."
                }
            }, wide) }
            if (!playlist.customCoverUri.isNullOrBlank()) item {
                TvButton("Use automatic cover", { viewModel.setCustomCover(playlist.id, null); onDismiss() }, wide)
            }
        }
        item { TvButton("Download", { viewModel.downloadPlaylist(playlist.id); onDismiss() }, wide) }
        item { TvButton("Cancel downloads", { viewModel.cancelPlaylistDownloads(playlist.id); onDismiss() }, wide) }
        if (playlist.isYouTubeOnly) {
            item { TvButton("Make local", { viewModel.makeLocal(playlist.id); onDismiss() }, wide) }
        } else {
            item { TvButton("Toggle YouTube sync", { viewModel.toggleYtSync(playlist.id); onDismiss() }, wide) }
        }
        item { TvButton("Export CSV", { viewModel.exportSave(playlist.id, ExportFormat.CSV); onDismiss() }, wide) }
        item { TvButton("Export M3U", { viewModel.exportSave(playlist.id, ExportFormat.M3U); onDismiss() }, wide) }
        item { TvButton("Share CSV", { share(ExportFormat.CSV) }, wide) }
        item { TvButton("Share M3U", { share(ExportFormat.M3U) }, wide) }
        item { TvButton("Delete", { viewModel.requestDelete(playlist.id); onDismiss() }, wide) }
    }
}

@Composable
internal fun TvPlaylistDialogs(viewModel: PlaylistViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (state.createDialogVisible || state.renamePlaylistId != null) {
        val renameId = state.renamePlaylistId
        val initialTitle = state.playlists.firstOrNull { it.id == renameId }?.title
            ?: state.detailPlaylist?.takeIf { it.id == renameId }?.title.orEmpty()
        var title by remember(state.createDialogVisible, renameId) { mutableStateOf(if (renameId == null) "" else initialTitle) }
        val dismiss = { if (renameId == null) viewModel.dismissCreateDialog() else viewModel.dismissRename() }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { TvHeading(if (renameId == null) "New playlist" else "Rename playlist") },
            text = { OutlinedTextField(title, { title = it }, label = { Text("Playlist name") }, singleLine = true) },
            confirmButton = {
                TvButton("Save", {
                    if (title.isNotBlank()) {
                        if (renameId == null) viewModel.createCustomPlaylist(title) else viewModel.renamePlaylist(title)
                    }
                })
            },
            dismissButton = { TvButton("Cancel", dismiss) },
        )
    }
    if (state.deleteConfirmForPlaylistId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteConfirm,
            title = { TvHeading("Delete playlist?") },
            text = { Text("This removes the playlist from your library.") },
            confirmButton = { TvButton("Delete", viewModel::confirmDelete) },
            dismissButton = { TvButton("Cancel", viewModel::dismissDeleteConfirm) },
        )
    }
}
