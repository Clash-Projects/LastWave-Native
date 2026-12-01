@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.app.Activity
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.download.SafTreeFiles
import com.lastwave.app.data.local.DownloadFolderStructure
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.LocalAddToPlaylist
import com.lastwave.app.ui.settings.*
import kotlinx.coroutines.flow.collect

@Composable
internal fun TvDownloadsScreen(onNavigate: (String) -> Unit, viewModel: DownloadsViewModel = hiltViewModel(), storage: StorageViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val tracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
    val artists by viewModel.downloadedArtists.collectAsStateWithLifecycle()
    val albums by viewModel.downloadedAlbums.collectAsStateWithLifecycle()
    val active by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val bytes by viewModel.totalBytes.collectAsStateWithLifecycle()
    val lyrics by viewModel.downloadLyrics.collectAsStateWithLifecycle()
    val songSort by viewModel.songSort.collectAsStateWithLifecycle()
    val artistSort by viewModel.artistSort.collectAsStateWithLifecycle()
    val albumSort by viewModel.albumSort.collectAsStateWithLifecycle()
    val folder by viewModel.downloadFolder.collectAsStateWithLifecycle()
    val tree by viewModel.downloadTreeUri.collectAsStateWithLifecycle()
    val structure by viewModel.downloadStructure.collectAsStateWithLifecycle()
    val albumArtist by viewModel.useAlbumArtistForFolders.collectAsStateWithLifecycle()
    val primaryArtist by viewModel.primaryArtistOnly.collectAsStateWithLifecycle()
    val addToPlaylist = LocalAddToPlaylist.current
    var tab by rememberSaveable { mutableStateOf("Songs") }
    var query by rememberSaveable { mutableStateOf("") }
    var losslessOnly by rememberSaveable { mutableStateOf(false) }
    var lyricsOnly by rememberSaveable { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    var folderInput by remember(folder) { mutableStateOf(folder) }
    var artistName by rememberSaveable { mutableStateOf<String?>(null) }
    var albumKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var consentTrack by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        consentTrack?.let { viewModel.onDeleteConsentResult(it, result.resultCode == Activity.RESULT_OK) }
        consentTrack = null
    }
    val location = rememberLauncherForActivityResult(PersistableOpenDocumentTree()) { uri ->
        if (uri != null && SafTreeFiles.takePersistedAccess(context, uri)) viewModel.setDownloadTreeUri(uri.toString())
    }
    LaunchedEffect(viewModel) {
        viewModel.deleteEvents.collect { event -> when (event) {
            is DownloadsViewModel.DeleteEvent.NeedsConsent -> {
                consentTrack = event.track
                runCatching { consent.launch(IntentSenderRequest.Builder(event.request).build()) }.onFailure {
                    consentTrack = null
                    message = "The system couldn't open deletion approval. The file was kept."
                }
            }
            DownloadsViewModel.DeleteEvent.Failed -> message = "Couldn't delete the file."
        } }
    }
    ManagementStorageEvents(storage) { message = it }
    val detailTracks = artistName?.let { name -> artists.firstOrNull { it.name == name }?.tracks }
        ?: albumKey?.let { key -> albums.firstOrNull { "${it.title}|${it.artist}" == key }?.tracks }
    BackHandler(artistName != null || albumKey != null) { artistName = null; albumKey = null }
    val songs = remember(tracks, detailTracks, query, losslessOnly, lyricsOnly, songSort) {
        (detailTracks ?: tracks).filter {
            (query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)) &&
                (!losslessOnly || it.isLossless) && (!lyricsOnly || it.hasLyrics)
        }.let { list -> when (songSort) {
            SongSortOption.RECENT -> list.sortedByDescending { it.downloadedAtMillis }
            SongSortOption.OLDEST -> list.sortedBy { it.downloadedAtMillis }
            SongSortOption.TITLE_AZ -> list.sortedBy { it.title.lowercase() }
            SongSortOption.ARTIST_AZ -> list.sortedBy { it.artist.lowercase() }
            SongSortOption.SIZE_DESC -> list.sortedByDescending { it.fileSizeBytes }
        } }
    }
    val orderedArtists = remember(artists, artistSort, query) { artists.filter { it.name.contains(query, true) }.let { list -> when (artistSort) {
                ArtistSortOption.NAME_AZ -> list.sortedBy { it.name.lowercase() }
                ArtistSortOption.MOST_SONGS -> list.sortedByDescending { it.tracks.size }
                ArtistSortOption.STORAGE_SIZE -> list.sortedByDescending { it.totalSizeBytes }
            } } }
    val orderedAlbums = remember(albums, albumSort, query) { albums.filter { it.title.contains(query, true) || it.artist.contains(query, true) }.let { list -> when (albumSort) {
                AlbumSortOption.TITLE_AZ -> list.sortedBy { it.title.lowercase() }
                AlbumSortOption.ARTIST_AZ -> list.sortedBy { it.artist.lowercase() }
                AlbumSortOption.MOST_TRACKS -> list.sortedByDescending { it.tracks.size }
                AlbumSortOption.RECENT -> list.sortedByDescending { it.tracks.maxOfOrNull { track -> track.downloadedAtMillis } ?: 0L }
            } } }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading(artistName ?: albumKey?.substringBefore('|') ?: "Downloads") }
        item("summary") { Text("${tracks.size} songs · ${Formatter.formatFileSize(context, bytes ?: 0L)}", style = MaterialTheme.typography.titleMedium) }
        item("search") { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search downloads") }, singleLine = true) }
        item("options") { ManagementActions("Download options" to { options = !options }, "Storage" to { onNavigate(Screen.Storage.route) }) }
        if (options) {
            item("lyrics") { TvButton("Download lyrics: ${if (lyrics) "On" else "Off"}", { viewModel.setDownloadLyrics(!lyrics) }) }
            item("folder") { OutlinedTextField(folderInput, { folderInput = it }, Modifier.fillMaxWidth(), label = { Text("Music subfolder name") }, singleLine = true) }
            item("location") {
                Text(viewModel.describeCustomLocation() ?: "Music/$folder")
                ManagementActions("Save folder name" to { viewModel.setDownloadFolder(folderInput) }, "Choose folder" to {
                    runCatching { location.launch(null) }.onFailure { message = "No folder picker is installed on this TV." }
                }, "Open folder" to viewModel::openInFileManager)
            }
            if (tree.isNotBlank()) item("reset_location") { TvButton("Use default Music folder", viewModel::clearDownloadTreeUri) }
            item("structure") { ManagementChoices(DownloadFolderStructure.entries, structure, viewModel::setDownloadStructure) { stringResource(it.titleRes) } }
            item("folder_artists") { ManagementActions(
                "Album artist folders: ${if (albumArtist) "On" else "Off"}" to { viewModel.setUseAlbumArtistForFolders(!albumArtist) },
                "Primary artist only: ${if (primaryArtist) "On" else "Off"}" to { viewModel.setPrimaryArtistOnly(!primaryArtist) },
            ) }
            item("clear") { ManagementActions(
                "Clear history only" to { confirm = "Remove download history while keeping the audio files?" to viewModel::clearHistoryOnly },
                "Delete all downloads" to { confirm = "Delete all downloaded music files?" to storage::deleteDownloadedMusic },
            ) }
        }
        if (artistName != null || albumKey != null) item("back") { TvButton("Back to downloads", { artistName = null; albumKey = null }) }
        else item("tabs") { ManagementChoices(listOf("Songs", "Artists", "Albums"), tab, { tab = it }) { it } }
        val inSongs = tab == "Songs" || artistName != null || albumKey != null
        if (inSongs) {
            item("sort") { ManagementChoices(SongSortOption.entries, songSort, viewModel::setSongSort) { it.label } }
            item("filters") { ManagementActions(
                "Lossless only: ${if (losslessOnly) "On" else "Off"}" to { losslessOnly = !losslessOnly },
                "With lyrics only: ${if (lyricsOnly) "On" else "Off"}" to { lyricsOnly = !lyricsOnly },
            ) }
            if (songs.isNotEmpty()) item("play") { ManagementActions(
                "Play all" to { viewModel.playTracks(songs); onNavigate("tv_player") },
                "Shuffle all" to { viewModel.playTracks(songs, startShuffled = true); onNavigate("tv_player") },
            ) }
            if (songs.isEmpty()) item("empty") { TvMessage("No downloaded songs match. Grant media access in Permissions if files are missing.") }
            items(songs, key = { it.id }) { track ->
                TvTrackRow(track.title, "${track.artist} · ${track.formatBadge}", track.artworkUrl, {
                    viewModel.playTrack(track, songs); onNavigate("tv_player")
                }, trailing = { TvButton("Actions", { selected = track }) })
            }
        } else if (tab == "Artists") {
            item("sort") { ManagementChoices(ArtistSortOption.entries, artistSort, viewModel::setArtistSort) { it.label } }
            items(orderedArtists, key = { it.name }) { artist -> TvTrackRow(artist.name, "${artist.tracks.size} songs · ${artist.albumCount} albums", artist.artworkUrl, { artistName = artist.name }) }
        } else {
            item("sort") { ManagementChoices(AlbumSortOption.entries, albumSort, viewModel::setAlbumSort) { it.label } }
            items(orderedAlbums, key = { "${it.title}|${it.artist}" }) { album -> TvTrackRow(album.title, "${album.artist} · ${album.tracks.size} songs", album.artworkUrl, { albumKey = "${album.title}|${album.artist}" }) }
        }
        val transfers = active.values.filter { !it.isFinished }
        if (transfers.isNotEmpty()) {
            item("active_title") { TvHeading("Active downloads") }
            item("cancel_all") { TvButton("Cancel all downloads", viewModel::cancelAllDownloads) }
            items(transfers, key = { "active:${it.key}" }) { transfer ->
                TvButton("${transfer.title} · ${transfer.error ?: if (transfer.isWaitingForConnection) "Waiting for network" else "${transfer.progressPercent}%"} · Cancel", { viewModel.cancelDownload(transfer.key) }, Modifier.fillMaxWidth())
            }
        }
    }
    selected?.let { track -> TvPlayerDialog(track.title, { selected = null }) {
        item { TvButton("Play next", { selected = null; viewModel.playNext(track) }) }
        item { TvButton("Add to queue", { selected = null; viewModel.addToQueue(track) }) }
        item { TvButton("Add to playlist", { selected = null; addToPlaylist(track.toPlayableTrack()) }) }
        item { TvButton("Delete audio file", { selected = null; confirm = "Delete ${track.title} from this device?" to { viewModel.deleteTrack(track) } }) }
        item { TvButton("Remove history only", { selected = null; confirm = "Remove ${track.title} from history while keeping its file?" to { viewModel.deleteHistoryRecordOnly(track) } }) }
    } }
    confirm?.let { ManagementConfirmation(it.first, { confirm = null }) { it.second(); confirm = null } }
    message?.let { TvNoticeDialog(it) { message = null } }
}

@Composable
internal fun TvStorageScreen(onNavigate: (String) -> Unit, viewModel: StorageViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    ManagementStorageEvents(viewModel) { message = it }
    LaunchedEffect(viewModel) { viewModel.refreshCacheUsage() }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading("Storage") }
        item("refresh") { TvButton("Refresh usage", viewModel::refreshCacheUsage) }
        item("cache") { TvMessage("Artwork: ${Formatter.formatFileSize(context, state.artworkCacheBytes)}\nStreamed audio: ${Formatter.formatFileSize(context, state.streamedAudioCacheBytes)}\nDownloads: ${state.downloadCount} songs · ${Formatter.formatFileSize(context, state.downloadBytes)}") }
        item("limit_title") { TvHeading("Cache limit: ${state.cacheLimitMb} MB") }
        item("limit") { ManagementChoices(listOf(128, 192, 256, 320, 512, 768, 1024, 1536, 2048, 3072, 4000), state.cacheLimitMb, viewModel::setCacheLimit) { "$it MB" } }
        item("clear") { TvButton("Clear artwork and audio cache", { confirm = "Clear cached artwork and streamed audio? Downloaded music will be kept." to viewModel::clearCache }) }
        if (state.lastCacheClearAtEpochMs > 0L) item("history") { Text("Last cleared: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(state.lastCacheClearAtEpochMs))} · Freed ${Formatter.formatFileSize(context, state.lastCacheClearFreedBytes)}") }
        item("downloads") { TvButton("Manage downloads", { onNavigate(Screen.Downloads.route) }) }
        if (state.downloadCount > 0) item("delete") { TvButton("Delete downloaded music", { confirm = "Delete all ${state.downloadCount} downloaded songs from this device?" to viewModel::deleteDownloadedMusic }) }
    }
    confirm?.let { ManagementConfirmation(it.first, { confirm = null }) { it.second(); confirm = null } }
    message?.let { TvNoticeDialog(it) { message = null } }
}

@Composable
private fun ManagementStorageEvents(viewModel: StorageViewModel, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val message by rememberUpdatedState(onMessage)
    var pending by remember { mutableStateOf<List<DownloadedTrackEntity>?>(null) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        pending?.let { viewModel.onDeleteDownloadedMusicConsentResult(it, result.resultCode == Activity.RESULT_OK) }
        pending = null
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event -> when (event) {
            is StorageViewModel.Event.Message -> message(context.getString(event.stringRes))
            is StorageViewModel.Event.DeleteConsentRequired -> {
                pending = event.tracks
                runCatching { consent.launch(IntentSenderRequest.Builder(event.request).build()) }.onFailure {
                    pending = null; message("The system couldn't open deletion approval. The remaining files were kept.")
                }
            }
        } }
    }
}

@Composable
private fun ManagementConfirmation(message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    TvPlayerDialog("Confirm", onDismiss) {
        item { Text(message, style = MaterialTheme.typography.bodyLarge) }
        item { TvButton("Confirm", onConfirm) }
    }
}

@Composable
private fun ManagementActions(vararg actions: Pair<String, () -> Unit>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
        itemsIndexed(actions.toList()) { _, action -> TvButton(action.first, action.second) }
    }
}

@Composable
private fun <T> ManagementChoices(options: List<T>, selected: T, select: (T) -> Unit, label: @Composable (T) -> String) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
        itemsIndexed(options) { _, option ->
            val text = label(option)
            TvButton(if (option == selected) "Selected: $text" else text, { select(option) })
        }
    }
}
