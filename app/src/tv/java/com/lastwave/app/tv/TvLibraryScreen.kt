@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.playlist.PlaylistSortMode
import com.lastwave.app.ui.playlist.PlaylistViewModel
import kotlinx.coroutines.delay

@Composable
fun TvLibraryScreen(onNavigate: (String) -> Unit, viewModel: PlaylistViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<SavedPlaylist?>(null) }
    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose { }
    }
    val cards = remember(state.playlists) {
        state.playlists.map { playlist ->
            TvLibraryCard(
                "playlist:${playlist.id}", playlist.title, "${playlist.remoteTrackCount ?: playlist.tracks.size} songs",
                playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
                { selected = playlist },
            ) { onNavigate(Screen.PlaylistDetail.createRoute(playlist.id)) }
        }
    }
    TvLibraryLayout(
        cards = cards,
        message = if (!state.isLoading && state.playlists.isEmpty()) "Create or import a playlist to start your library" else null,
        loading = state.isLoading && state.playlists.isEmpty(),
        actions = listOf(
            TvPageAction("Downloads", Icons.Rounded.Download) { onNavigate(Screen.Downloads.route) },
            TvPageAction("Device music", Icons.Rounded.FolderOpen) { onNavigate("tv_local_music") },
            TvPageAction("New playlist", Icons.Rounded.Add) { viewModel.openCreateDialog() },
            TvPageAction("Import", Icons.AutoMirrored.Rounded.Input) { onNavigate(Screen.ExternalPlaylistImport.route) },
            TvPageAction("Refresh", Icons.Rounded.Refresh) { viewModel.load() },
        ),
        sorts = PlaylistSortMode.entries.map { mode -> TvOption(mode.tvName(), state.sortMode == mode) { viewModel.setSortMode(mode) } },
    )
    selected?.let { playlist -> TvPlaylistActions(playlist, viewModel, { selected = null }, onNavigate) }
    TvPlaylistDialogs(viewModel)
    TvPlaylistNotice(state.toastMessage, viewModel)
}

private fun PlaylistSortMode.tvName(): String = when (this) {
    PlaylistSortMode.DATE_DESC -> "Newest"
    PlaylistSortMode.DATE_ASC -> "Oldest"
    PlaylistSortMode.NAME -> "Name"
    PlaylistSortMode.TRACK_COUNT -> "Most songs"
}

/** Says for a moment what was just done to a playlist, over the page, so nothing on it moves. */
@Composable
internal fun TvPlaylistNotice(message: String?, viewModel: PlaylistViewModel) {
    if (message == null) return
    LaunchedEffect(message) { delay(4_000); viewModel.dismissToast() }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().padding(bottom = 32.dp), contentAlignment = Alignment.BottomCenter) {
        Text(
            message,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }.background(colors.inverseSurface, RoundedCornerShape(24.dp)).padding(horizontal = 24.dp, vertical = 12.dp),
            style = MaterialTheme.typography.labelLarge, color = colors.inverseOnSurface,
        )
    }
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
internal fun TvLibraryLayout(cards: List<TvLibraryCard>, message: String?, actions: List<TvPageAction>, sorts: List<TvOption>, loading: Boolean = false) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(152.dp),
        modifier = Modifier.fillMaxSize().focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        // Covers have 4 dp of their own, so they line up with the heading.
        contentPadding = PaddingValues(bottom = 40.dp),
    ) {
        item(key = "top", span = { GridItemSpan(maxLineSpan) }, contentType = "top") {
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TvHeading("Library")
                TvButtonRow {
                    items(actions, key = { it.label }) { action -> TvButton(action.label, action.onClick, icon = action.icon) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Playlists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TvButtonRow(Modifier.weight(1f)) {
                        items(sorts, key = { it.label }) { sort -> TvButton(sort.label, sort.choose, selected = sort.selected) }
                    }
                    if (cards.isNotEmpty()) Text("Hold OK for options", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (message != null) TvEmptyPage(Icons.Rounded.LibraryMusic, message)
                if (loading) TvLoading("Loading library", TvLoadingShape.CARDS)
            }
        }
        // Cards are known by their place: after one is deleted or the order changes, the focus stays where it is.
        itemsIndexed(cards, key = { index, _ -> index }, contentType = { _, _ -> "card" }) { _, card ->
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
    val wide = Modifier.fillMaxWidth()
    TvPlayerDialog(playlist.title, onDismiss) {
        item { TvButton(if (playlist.isPinned) "Unpin" else "Pin", { viewModel.togglePinned(playlist.id); onDismiss() }, wide) }
        if (!playlist.isYouTubeOnly) {
            if (playlist.mode != LIKED_SONGS_MODE) {
                item { TvButton("Rename", { viewModel.requestRename(playlist.id); onDismiss() }, wide) }
            }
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
        TvPlayerDialog(if (renameId == null) "New playlist" else "Rename playlist", dismiss) {
            item { TvTextField(title, { title = it }, "Playlist name") }
            if (title.isNotBlank()) item {
                TvButton("Save", { if (renameId == null) viewModel.createCustomPlaylist(title) else viewModel.renamePlaylist(title) }, Modifier.fillMaxWidth())
            }
        }
    }
    if (state.deleteConfirmForPlaylistId != null) {
        TvPlayerDialog("Delete playlist?", viewModel::dismissDeleteConfirm) {
            item { Text("This removes the playlist from your library.", style = MaterialTheme.typography.bodyLarge) }
            item { TvButton("Keep it", viewModel::dismissDeleteConfirm, Modifier.fillMaxWidth()) }
            item { TvButton("Delete playlist", viewModel::confirmDelete, Modifier.fillMaxWidth()) }
        }
    }
}
