package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.playback.isLocalTrack
import com.lastwave.app.ui.player.PlayerViewModel

@Composable
fun TvTrackActionsButton(track: PlayableTrack, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    TvButton("Actions", { open = true }, modifier)
    if (open) TvTrackActions(track, { open = false })
}

@Composable
fun TvTrackActions(
    track: PlayableTrack,
    onDismiss: () -> Unit,
    viewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel(),
) {
    val extras: TvPlayerViewModel = hiltViewModel()
    val keys by extras.likedKeys.collectAsStateWithLifecycle()
    val downloads by extras.downloadProgress.collectAsStateWithLifecycle()
    val download = downloads.values.firstOrNull { it.title == track.title && it.artist == track.artist }
    var addToPlaylist by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(false) }
    TvPlayerDialog(track.title, onDismiss) {
        item { Text(track.artist, style = MaterialTheme.typography.titleMedium) }
        item { TvButton("Play next", { viewModel.player.playNext(track); onDismiss() }, Modifier.fillMaxWidth()) }
        item { TvButton("Add to queue", { viewModel.player.addToQueue(track); onDismiss() }, Modifier.fillMaxWidth()) }
        item { TvButton(if (extras.isLiked(track, keys)) "Unlike" else "Like", { viewModel.toggleLiked(track); onDismiss() }, Modifier.fillMaxWidth()) }
        item { TvButton("Add to playlist", { addToPlaylist = true }, Modifier.fillMaxWidth()) }
        if (!track.isLocalTrack()) {
            if (download != null && !download.isFinished && download.error == null) {
                item { Text("Downloading ${download.progressPercent}%", style = MaterialTheme.typography.bodyLarge) }
                item { TvButton("Cancel download", { extras.cancelDownload(track); onDismiss() }, Modifier.fillMaxWidth()) }
            } else {
                item { TvButton("Download quality", { quality = true }, Modifier.fillMaxWidth()) }
            }
        }
    }
    if (quality) TvPlayerDialog("Download quality", { quality = false }) {
        item { TvButton("Use download settings", { extras.download(track); onDismiss() }, Modifier.fillMaxWidth()) }
        listOf(
            LosslessMusicApi.QUALITY_DOLBY_ATMOS to "Dolby Atmos",
            LosslessMusicApi.QUALITY_MAX_HI_RES to "Hi-Res · 24-bit / 192 kHz",
            LosslessMusicApi.QUALITY_HI_RES_96 to "Hi-Res · 24-bit / 96 kHz",
            LosslessMusicApi.QUALITY_CD_LOSSLESS to "CD lossless",
            LosslessMusicApi.QUALITY_MP3_320 to "Standard · 320 kbps",
            LosslessMusicApi.QUALITY_DATA_SAVER to "Data saver",
            LosslessMusicApi.QUALITY_YOUTUBE to "YouTube Music",
        ).forEach { (tier, label) ->
            item { TvButton(label, { extras.download(track, tier); onDismiss() }, Modifier.fillMaxWidth()) }
        }
    }
    if (addToPlaylist) TvAddToPlaylistDialog(track, { addToPlaylist = false }, viewModel)
}

@Composable
fun TvAddToPlaylistDialog(
    track: PlayableTrack,
    onDismiss: () -> Unit,
    viewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel(),
) {
    val playlists by viewModel.customPlaylists.collectAsStateWithLifecycle()
    val offline by viewModel.offlinePlaylists.collectAsStateWithLifecycle()
    var title by remember { mutableStateOf("") }
    LaunchedEffect(viewModel) { viewModel.prepareCustomPlaylists() }
    TvPlayerDialog("Add to playlist", onDismiss) {
        item {
            OutlinedTextField(title, { title = it }, label = { Text("New playlist name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (title.isNotBlank()) item {
            TvButton("Create playlist and add", {
                if (track.isLocalTrack()) viewModel.createOfflinePlaylistAndAdd(title, track)
                else viewModel.createPlaylistAndAdd(title, track)
                onDismiss()
            }, Modifier.fillMaxWidth())
        }
        if (track.isLocalTrack()) {
            items(offline, key = { it.id }) { playlist ->
                TvButton(playlist.name, {
                    viewModel.addToOfflinePlaylists(setOf(playlist.id), track)
                    onDismiss()
                }, Modifier.fillMaxWidth())
            }
        } else {
            items(playlists, key = { it.id }) { playlist ->
                TvButton(playlist.title, {
                    // Native repository keeps its duplicate policy; selecting a playlist never silently permits duplicates.
                    viewModel.addToPlaylists(setOf(playlist.id), emptySet(), track)
                    onDismiss()
                }, Modifier.fillMaxWidth())
            }
        }
        if (playlists.isEmpty() && (!track.isLocalTrack() || offline.isEmpty())) {
            item { Text("Create a playlist above to save this track.", style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

@Composable
internal fun TvPlayerDialog(title: String, onDismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = 680.dp).fillMaxWidth(0.85f).fillMaxHeight(0.9f), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TvHeading(title)
                TvButton("Close", onDismiss, Modifier.focusRequester(first))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            }
        }
        LaunchedEffect(Unit) { first.requestFocus() }
    }
}
