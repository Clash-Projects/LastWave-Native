@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TvHeading("Library")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.focusRestorer()) {
            item { TvButton("New playlist", viewModel::openCreateDialog) }
            item { TvButton("Import", { onNavigate(Screen.ExternalPlaylistImport.route) }) }
            item { TvButton("Generate mix", { onNavigate(Screen.Create.route) }) }
            item { TvButton("Downloads", { onNavigate(Screen.Downloads.route) }) }
            item { TvButton("Device music", { onNavigate("tv_local_music") }) }
            item { TvButton("Refresh", { viewModel.load() }) }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.focusRestorer()) {
            items(PlaylistSortMode.entries, key = { it.name }) { mode ->
                TvButton((if (state.sortMode == mode) "✓ " else "") + mode.name.lowercase().replace('_', ' '),
                    { viewModel.setSortMode(mode) })
            }
        }
        if (state.isLoading) TvMessage("Loading library…")
        state.toastMessage?.let { TvMessage(it) }
        if (!state.isLoading && state.playlists.isEmpty() && state.spotifyPlaylists.isEmpty()) {
            TvMessage("Create or import a playlist to start your library.")
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(180.dp),
            modifier = Modifier.weight(1f).focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(8.dp),
        ) {
            items(state.playlists, key = { "playlist:${it.id}" }) { playlist ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvCard(playlist.title, "${playlist.remoteTrackCount ?: playlist.tracks.size} tracks",
                        playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
                        { onNavigate(Screen.PlaylistDetail.createRoute(playlist.id)) }, Modifier.fillMaxWidth())
                    TvButton("Actions", { selected = playlist }, Modifier.fillMaxWidth())
                }
            }
            if (state.isSpotifySyncEnabled) {
                items(state.spotifyPlaylists, key = { "spotify:${it.id}" }) { playlist ->
                    TvCard(playlist.name, playlist.trackCount?.let { "$it tracks • Spotify" } ?: "Spotify",
                        playlist.artworkUrl, { onNavigate(Screen.FeedPlaylistDetail.createRoute("sp_${playlist.id}")) },
                        Modifier.fillMaxWidth())
                }
            }
        }
    }
    selected?.let { playlist -> TvPlaylistActions(playlist, viewModel, { selected = null }) }
    TvPlaylistDialogs(viewModel)
}

@Composable
internal fun TvPlaylistActions(playlist: SavedPlaylist, viewModel: PlaylistViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { TvHeading(playlist.title) },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { TvButton(if (playlist.isPinned) "Unpin" else "Pin", { viewModel.togglePinned(playlist.id); onDismiss() }) }
                item { TvButton("Rename", { viewModel.requestRename(playlist.id); onDismiss() }) }
                item { TvButton("Download", { viewModel.downloadPlaylist(playlist.id); onDismiss() }) }
                item { TvButton("Cancel downloads", { viewModel.cancelPlaylistDownloads(playlist.id); onDismiss() }) }
                if (playlist.isYouTubeOnly) {
                    item { TvButton("Make local", { viewModel.makeLocal(playlist.id); onDismiss() }) }
                } else {
                    item { TvButton("Toggle YouTube sync", { viewModel.toggleYtSync(playlist.id); onDismiss() }) }
                }
                item { TvButton("Export CSV", { viewModel.exportSave(playlist.id, ExportFormat.CSV); onDismiss() }) }
                item { TvButton("Export M3U", { viewModel.exportSave(playlist.id, ExportFormat.M3U); onDismiss() }) }
                item { TvButton("Delete", { viewModel.requestDelete(playlist.id); onDismiss() }) }
            }
        },
        confirmButton = { TvButton("Close", onDismiss) },
    )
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
