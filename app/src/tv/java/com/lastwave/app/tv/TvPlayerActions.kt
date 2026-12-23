package com.lastwave.app.tv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.isLocalTrack
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.common.DownloadMenuViewModel
import com.lastwave.app.ui.common.GenreRowViewModel
import com.lastwave.app.ui.common.LocalArtworkViewModel
import com.lastwave.app.ui.common.RecommendationExclusionMenuViewModel
import com.lastwave.app.ui.common.StartMixMenuViewModel
import com.lastwave.app.ui.common.TrackDownloadStatus
import com.lastwave.app.ui.common.TrackLinkViewModel
import com.lastwave.app.ui.common.extractYouTubeVideoId
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.util.FileExportHelper
import kotlinx.coroutines.CancellationException

@Composable
fun TvTrackActions(
    track: PlayableTrack,
    onDismiss: () -> Unit,
    viewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel(),
) {
    val extras: TvPlayerViewModel = hiltViewModel()
    val mixes: StartMixMenuViewModel = hiltViewModel()
    val links: TrackLinkViewModel = hiltViewModel()
    val genres: GenreRowViewModel = hiltViewModel()
    val exclusions: RecommendationExclusionMenuViewModel = hiltViewModel()
    val downloadMenu: DownloadMenuViewModel = hiltViewModel()
    val artwork: ArtworkViewModel = LocalArtworkViewModel.current ?: hiltViewModel()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val keys by extras.likedKeys.collectAsStateWithLifecycle()
    val downloads by extras.downloadProgress.collectAsStateWithLifecycle()
    val download = downloads.values.firstOrNull { it.title == track.title && it.artist == track.artist }
    var addToPlaylist by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf(false) }
    var customMinutes by remember { mutableStateOf("") }
    var genre by remember(track) { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var downloadStatus by remember(track) { mutableStateOf(TrackDownloadStatus.NOT_DOWNLOADED) }
    val song = track.mediaType == MediaType.SONG
    LaunchedEffect(track, song) {
        if (song) {
            genre = try { genres.resolve(track.title, track.artist).takeUnless { it.isBlank() || it.equals("unknown", true) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        }
    }
    LaunchedEffect(track, downloads) {
        downloadStatus = try { downloadMenu.checkStatus(track.title, track.artist) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { TrackDownloadStatus.NOT_DOWNLOADED }
    }
    fun download(quality: Int?) {
        downloadMenu.download(track.title, track.artist, track.album, track.artworkUrl, videoId = track.videoId, durationMs = track.durationMs, qualityOverride = quality)
        onDismiss()
    }
    TvPlayerDialog(track.title, onDismiss) {
        item { Text(track.artist, style = MaterialTheme.typography.titleMedium) }
        status?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
        item { TvButton("Play now", { viewModel.player.play(track); onDismiss() }, Modifier.fillMaxWidth(), Icons.Rounded.PlayArrow) }
        if (song) item { TvButton("Start mix with this song", { mixes.startMix(track); onDismiss() }, Modifier.fillMaxWidth(), Icons.Rounded.AutoAwesome) }
        item { TvButton("Play next", { viewModel.player.playNext(track); onDismiss() }, Modifier.fillMaxWidth(), Icons.AutoMirrored.Rounded.PlaylistPlay) }
        item { TvButton("Add to queue", { viewModel.player.addToQueue(track); onDismiss() }, Modifier.fillMaxWidth(), Icons.AutoMirrored.Rounded.QueueMusic) }
        item { TvButton(if (extras.isLiked(track, keys)) "Unlike" else "Like", { viewModel.toggleLiked(track); onDismiss() }, Modifier.fillMaxWidth(), Icons.Rounded.Favorite) }
        item { TvButton("Add to playlist", { addToPlaylist = true }, Modifier.fillMaxWidth(), Icons.AutoMirrored.Rounded.PlaylistAdd) }
        if (!track.isLocalTrack()) {
            if (download != null && !download.isFinished && download.error == null) {
                item { Text("Downloading ${download.progressPercent}%", style = MaterialTheme.typography.bodyLarge) }
                item { TvButton("Cancel download", { extras.cancelDownload(track); onDismiss() }, Modifier.fillMaxWidth(), Icons.Rounded.Close) }
            } else if (downloadStatus == TrackDownloadStatus.DOWNLOADED) {
                item { Text("Downloaded", style = MaterialTheme.typography.bodyLarge) }
            } else {
                item { TvButton("Download quality", { quality = true }, Modifier.fillMaxWidth(), Icons.Rounded.Download) }
            }
        }
        if (track.artist.isNotBlank()) item { TvButton("Go to artist", { viewModel.openArtist(track.artist); onDismiss() }, Modifier.fillMaxWidth(), Icons.Rounded.Person) }
        if (song) item { TvButton("Go to album", { viewModel.openAlbum(track.album?.takeIf(String::isNotBlank) ?: track.title, track.artist); onDismiss() }, Modifier.fillMaxWidth(), Icons.Rounded.Album) }
        genre?.let { value -> item { TvButton("Explore genre: $value", { viewModel.genreExplorer.explore(value); onDismiss() }, Modifier.fillMaxWidth(), Icons.Rounded.Category) } }
        if (song && !track.isLocalTrack()) item {
            TvButton("Don't recommend this song", { exclusions.exclude(track); onDismiss() }, Modifier.fillMaxWidth(), Icons.Rounded.Block)
        }
        item { TvButton("Refresh artwork", { artwork.refresh(track.title, track.artist); status = "Refreshing cover art…" }, Modifier.fillMaxWidth(), Icons.Rounded.Refresh) }
        item { TvButton("Copy song", {
            clipboard.setText(AnnotatedString("${track.title} — ${track.artist}"))
            status = "Song copied"
        }, Modifier.fillMaxWidth(), Icons.Rounded.ContentCopy) }
        item { TvButton("Copy YouTube link", { links.copyYouTubeLink(track.title, track.artist, track.videoId, track.playbackUrl) }, Modifier.fillMaxWidth(), Icons.Rounded.Link) }
        item { TvButton("Share song", {
            try {
                val id = track.videoId?.takeIf(String::isNotBlank) ?: extractYouTubeVideoId(track.playbackUrl)
                val text = "${track.title} — ${track.artist}" + (id?.let { "\nhttps://music.youtube.com/watch?v=$it" } ?: "")
                FileExportHelper(context.applicationContext).shareText(text, track.title)
            } catch (_: Exception) { status = "No compatible sharing app is installed on this TV." }
        }, Modifier.fillMaxWidth(), Icons.Rounded.Share) }
        item { TvButton("Audio details and metadata", { details = true }, Modifier.fillMaxWidth(), Icons.Rounded.Info) }
        item { TvButton("Sleep timer", { timer = true }, Modifier.fillMaxWidth(), Icons.Rounded.Bedtime) }
    }
    if (quality) TvPlayerDialog("Download quality", { quality = false }) {
        item { TvButton("Use download settings", { download(null) }, Modifier.fillMaxWidth()) }
        listOf(
            LosslessMusicApi.QUALITY_DOLBY_ATMOS to "Dolby Atmos",
            LosslessMusicApi.QUALITY_MAX_HI_RES to "Hi-Res · 24-bit / 192 kHz",
            LosslessMusicApi.QUALITY_HI_RES_96 to "Hi-Res · 24-bit / 96 kHz",
            LosslessMusicApi.QUALITY_CD_LOSSLESS to "CD lossless",
            LosslessMusicApi.QUALITY_MP3_320 to "Standard · 320 kbps",
            LosslessMusicApi.QUALITY_DATA_SAVER to "Data saver",
            LosslessMusicApi.QUALITY_YOUTUBE to "YouTube Music",
        ).forEach { (tier, label) ->
            item { TvButton(label, { download(tier) }, Modifier.fillMaxWidth()) }
        }
    }
    if (addToPlaylist) TvAddToPlaylistDialog(track, { addToPlaylist = false }, viewModel)
    if (details) TvPlayerTrackDetailsDialog(track, { details = false })
    if (timer) TvPlayerDialog("Sleep timer", { timer = false }) {
        listOf(0, 15, 30, 60).forEach { minutes -> item {
            TvButton(if (minutes == 0) "Cancel timer" else "$minutes minutes", { viewModel.player.setSleepTimerMinutes(minutes); timer = false }, Modifier.fillMaxWidth())
        } }
        item { OutlinedTextField(customMinutes, { customMinutes = it }, singleLine = true, label = { Text("Custom minutes") }, modifier = Modifier.fillMaxWidth()) }
        val minutes = customMinutes.toIntOrNull()?.takeIf { it > 0 }
        if (minutes != null) item { TvButton("Set $minutes minute timer", { viewModel.player.setSleepTimerMinutes(minutes); timer = false }, Modifier.fillMaxWidth()) }
    }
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
            item { Text("Create a playlist below to save this track.", style = MaterialTheme.typography.bodyLarge) }
        }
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
    }
}

/** Options open as a panel on the right, so what they belong to stays in view. Back closes it. */
@Composable
internal fun TvPlayerDialog(title: String, onDismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    val list = remember { FocusRequester() }
    val close = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                Modifier.width(440.dp).fillMaxHeight().onFocusChanged { hasFocus = it.hasFocus },
                shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(Modifier.padding(start = 24.dp, end = 40.dp, top = 28.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        TvIconButton(Icons.Rounded.Close, "Close", onDismiss, Modifier.focusRequester(close), size = 48.dp)
                    }
                    LazyColumn(
                        Modifier.weight(1f).focusRequester(list).focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp), content = content,
                    )
                }
            }
        }
        LaunchedEffect(Unit) {
            // The rows exist one frame after the panel does.
            withFrameNanos { }
            withFrameNanos { }
            list.requestFocus()
            withFrameNanos { }
            if (!hasFocus) close.requestFocus()
        }
    }
}
