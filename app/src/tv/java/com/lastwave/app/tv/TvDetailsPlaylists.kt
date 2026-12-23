@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.feed.FeedPlaylistDetailUiState
import com.lastwave.app.ui.feed.FeedPlaylistDetailViewModel
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.playlist.LocalSongsViewModel
import com.lastwave.app.ui.playlist.PlaylistViewModel

@Composable
fun TvPlaylistDetailScreen(playlistId: Long, onNavigate: (String) -> Unit, viewModel: PlaylistViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    var actions by remember { mutableStateOf(false) }
    var trackActions by remember { mutableStateOf<Pair<Int, GeneratedTrack>?>(null) }
    LaunchedEffect(playlistId) { viewModel.loadDetail(playlistId) }
    val playlist = state.detailPlaylist?.takeIf { it.id == playlistId } ?: state.playlists.firstOrNull { it.id == playlistId }
    if (playlist == null) {
        TvMessage(if (state.isDetailLoading) "Loading playlist…" else "Playlist unavailable.") { viewModel.loadDetail(playlistId) }
        return
    }
    if (playlist.mode == LOCAL_SONGS_MODE) {
        TvLocalMusicScreen(onNavigate, library = viewModel)
        return
    }
    fun play(index: Int, shuffled: Boolean = false) {
        if (playlist.tracks.isEmpty()) return
        player.playQueue(playlist.tracks.map(GeneratedTrack::toPlayableTrack), index,
            sourceLabel = playlist.title, startShuffled = shuffled)
        onNavigate("tv_player")
    }
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(8.dp),
    ) {
        item(key = "title") { TvHeading(playlist.title) }
        item(key = "controls") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item { TvButton("Play", { play(0) }) }
                item { TvButton("Shuffle", { play(0, true) }) }
                item { TvButton("Playlist actions", { actions = true }) }
                item { TvButton("Refresh", { viewModel.loadDetail(playlistId) }) }
            }
        }
        state.toastMessage?.let { message -> item(key = "message") { TvMessage(message) } }
        if (state.isDetailLoading) item(key = "loading") { TvMessage("Loading tracks…") }
        if (!state.isDetailLoading && playlist.tracks.isEmpty()) item(key = "empty") { TvMessage("This playlist has no tracks yet.") }
        itemsIndexed(playlist.tracks, key = { index, track -> "$index:${track.key}" }) { index, track ->
            TvTrackRow(track.name, track.artist, track.artworkUrl, { play(index) }, trailing = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvTrackActionsButton(track.toPlayableTrack())
                    TvButton("Playlist options", { trackActions = index to track })
                }
            })
        }
    }
    if (actions) TvPlaylistActions(playlist, viewModel, { actions = false }, onNavigate)
    TvPlaylistDialogs(viewModel)
    trackActions?.let { (index, track) ->
        val dismiss = { trackActions = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { TvHeading(track.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!playlist.isYouTubeOnly) {
                        if (index > 0) TvButton("Move up", { viewModel.moveTrack(playlistId, index, index - 1); dismiss() })
                        if (index < playlist.tracks.lastIndex) TvButton("Move down", { viewModel.moveTrack(playlistId, index, index + 1); dismiss() })
                    }
                    TvButton("Remove from playlist", { viewModel.removeTrack(playlistId, index); dismiss() })
                }
            },
            confirmButton = { TvButton("Close", dismiss) },
        )
    }
}

@Composable
internal fun TvLocalFoldersPanel(viewModel: LocalSongsViewModel = hiltViewModel()) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addFolder(uri)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading("Device music")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            item { TvButton("Add folder", {
                try { folderPicker.launch(null) } catch (_: android.content.ActivityNotFoundException) {
                    error = "This TV has no file picker. Install a compatible document provider to select USB or device music."
                }
            }) }
            item { TvButton("Rescan folders", viewModel::rescan) }
        }
        folders.forEach { folder ->
            TvTrackRow(viewModel.label(folder), "Imported folder", null, { viewModel.rescan() }, trailing = {
                TvButton("Forget", { viewModel.forget(folder) })
            })
        }
        if (importState is com.lastwave.app.data.localmusic.LocalMusicLibrary.ImportState.Scanning ||
            importState is com.lastwave.app.data.localmusic.LocalMusicLibrary.ImportState.Copying) TvMessage("Importing device music…")
        error?.let { TvMessage(it) }
    }
}

@Composable
fun TvFeedPlaylistScreen(playlistId: String, onNavigate: (String) -> Unit, viewModel: FeedPlaylistDetailViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(playlistId) { viewModel.load(playlistId) }
    when (val current = state) {
        FeedPlaylistDetailUiState.Loading -> TvMessage("Loading playlist…")
        is FeedPlaylistDetailUiState.Empty -> TvMessage(current.message) { viewModel.load(playlistId, true) }
        is FeedPlaylistDetailUiState.Error -> TvMessage(current.message) { viewModel.load(playlistId, true) }
        is FeedPlaylistDetailUiState.Success -> {
            val playlist = current.playlist
            LazyColumn(
                Modifier.fillMaxSize().focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(8.dp),
            ) {
                item(key = "title") { TvHeading(playlist.title) }
                item(key = "controls") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        item { TvButton("Play", { viewModel.playFrom(0); onNavigate("tv_player") }) }
                        item { TvButton("Shuffle", { viewModel.shuffle(); onNavigate("tv_player") }) }
                        if (!current.savedToLibrary) item {
                            TvButton(if (current.isSaving) "Saving…" else "Save to library", viewModel::saveToLibrary)
                        }
                        item { TvButton("Refresh", { viewModel.load(playlistId, true) }) }
                    }
                }
                current.saveError?.let { error -> item(key = "save_error") { TvMessage(error, viewModel::saveToLibrary) } }
                current.loadError?.let { error -> item(key = "load_error") { TvMessage(error) { viewModel.load(playlistId, true) } } }
                if (current.isLoadingMore) item(key = "loading_more") { TvMessage("Loading remaining tracks…") }
                if (playlist.tracks.isEmpty()) item(key = "empty") { TvMessage("No playable tracks available.") }
                itemsIndexed(playlist.tracks, key = { index, track -> "$index:${track.videoId}" }) { index, track ->
                    TvTrackRow(track.title, track.artist, track.artworkUrl, {
                        viewModel.playFrom(index)
                        onNavigate("tv_player")
                    }, trailing = { TvTrackActionsButton(track.toPlayableTrack()) })
                }
            }
        }
    }
}
