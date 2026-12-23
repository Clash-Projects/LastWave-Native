@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.playback.PlayableTrack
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
    var opened by remember { mutableStateOf(false) }
    if (playlist != null) SideEffect { opened = true }
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    LaunchedEffect(playlist == null, state.isDetailLoading) {
        // It was just deleted from here.
        if (opened && playlist == null && !state.isDetailLoading) back?.onBackPressed()
    }
    if (playlist == null) {
        Box(Modifier.tvPage()) {
            if (state.isDetailLoading || opened) TvLoading("Loading playlist", TvLoadingShape.DETAIL)
            else TvMessage("Playlist unavailable.") { viewModel.loadDetail(playlistId) }
        }
        return
    }
    if (playlist.mode == LOCAL_SONGS_MODE) {
        Box(Modifier.fillMaxSize().tvPage()) { TvLocalMusicScreen(onNavigate, library = viewModel) }
        return
    }
    fun play(index: Int, shuffled: Boolean = false) {
        if (playlist.tracks.isEmpty()) return
        player.playQueue(playlist.tracks.map(GeneratedTrack::toPlayableTrack), index,
            sourceLabel = playlist.title, startShuffled = shuffled)
        onNavigate("tv_player")
    }
    var songOptions by remember { mutableStateOf<PlayableTrack?>(null) }
    TvDetailLayout(
        title = playlist.title,
        subtitle = "${playlist.remoteTrackCount ?: playlist.tracks.size} songs",
        artworkUrl = playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
        onPlay = { play(0) },
        actions = listOf(
            TvPageAction("Shuffle", Icons.Rounded.Shuffle) { play(0, true) },
            TvPageAction("Playlist options", Icons.Rounded.MoreHoriz) { actions = true },
            TvPageAction("Refresh", Icons.Rounded.Refresh) { viewModel.loadDetail(playlistId) },
        ),
    ) {
        state.toastMessage?.let { message -> item(key = "message") { TvMessage(message) } }
        if (state.isDetailLoading) item(key = "loading") { TvLoading("Loading tracks") }
        if (!state.isDetailLoading && playlist.tracks.isEmpty()) item(key = "empty") { TvMessage("This playlist has no tracks yet.") }
        itemsIndexed(playlist.tracks, key = { index, track -> "$index:${track.key}" }) { index, track ->
            TvTrackRow(track.name, track.artist, track.artworkUrl, { play(index) }, onHold = { trackActions = index to track })
        }
    }
    songOptions?.let { track -> TvTrackActions(track, { songOptions = null }) }
    if (actions) TvPlaylistActions(playlist, viewModel, { actions = false }, onNavigate)
    TvPlaylistDialogs(viewModel)
    trackActions?.let { (index, track) ->
        val dismiss = { trackActions = null }
        val wide = Modifier.fillMaxWidth()
        TvPlayerDialog(track.name, dismiss) {
            item { TvButton("Song options", { songOptions = track.toPlayableTrack(); dismiss() }, wide, Icons.Rounded.MoreHoriz) }
            if (!playlist.isYouTubeOnly) {
                if (index > 0) item { TvButton("Move up", { viewModel.moveTrack(playlistId, index, index - 1); dismiss() }, wide, Icons.Rounded.ArrowUpward) }
                if (index < playlist.tracks.lastIndex) item { TvButton("Move down", { viewModel.moveTrack(playlistId, index, index + 1); dismiss() }, wide, Icons.Rounded.ArrowDownward) }
            }
            item { TvButton("Remove from playlist", { viewModel.removeTrack(playlistId, index); dismiss() }, wide, Icons.Rounded.Delete) }
        }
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
        FeedPlaylistDetailUiState.Loading -> Box(Modifier.tvPage()) { TvLoading("Loading playlist", TvLoadingShape.DETAIL) }
        is FeedPlaylistDetailUiState.Error -> Box(Modifier.tvPage()) { TvMessage(current.message) { viewModel.load(playlistId, true) } }
        is FeedPlaylistDetailUiState.Success -> {
            val playlist = current.playlist
            TvDetailLayout(
                title = playlist.title,
                subtitle = listOfNotNull(playlist.author, "${maxOf(playlist.trackCount, playlist.tracks.size)} songs").joinToString(" · "),
                artworkUrl = playlist.artworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
                onPlay = { viewModel.playFrom(0); onNavigate(TV_PLAYER_ROUTE) },
                actions = listOfNotNull(
                    TvPageAction("Shuffle", Icons.Rounded.Shuffle) { viewModel.shuffle(); onNavigate(TV_PLAYER_ROUTE) },
                    if (current.savedToLibrary) null
                    else TvPageAction(if (current.isSaving) "Saving…" else "Save to library", Icons.Rounded.LibraryAdd, viewModel::saveToLibrary),
                    TvPageAction("Refresh", Icons.Rounded.Refresh) { viewModel.load(playlistId, true) },
                ),
            ) {
                current.saveError?.let { error -> item(key = "save_error") { TvMessage(error, viewModel::saveToLibrary) } }
                current.loadError?.let { error -> item(key = "load_error") { TvMessage(error) { viewModel.load(playlistId, true) } } }
                if (current.isLoadingMore) item(key = "loading_more") { TvLoading("Loading remaining tracks", TvLoadingShape.LINE) }
                if (playlist.tracks.isEmpty()) item(key = "empty") { TvMessage("No playable tracks available.") }
                itemsIndexed(playlist.tracks, key = { index, track -> "$index:${track.videoId}" }) { index, track ->
                    TvTrackRow(track.title, track.artist, track.artworkUrl, {
                        viewModel.playFrom(index)
                        onNavigate("tv_player")
                    }, track = track.toPlayableTrack())
                }
            }
        }
    }
}
