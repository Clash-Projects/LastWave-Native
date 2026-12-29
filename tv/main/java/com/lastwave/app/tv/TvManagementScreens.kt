@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.app.Activity
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lastwave.app.data.addon.AddonHealth
import com.lastwave.app.data.download.SafTreeFiles
import com.lastwave.app.data.jam.ChatMessagePayload
import com.lastwave.app.data.jam.JamProtocolConstants
import com.lastwave.app.data.jam.JamStations
import com.lastwave.app.data.jam.parseJamCode
import com.lastwave.app.data.local.DownloadFolderStructure
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.ui.jam.LastWaveJamViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.LocalAddToPlaylist
import com.lastwave.app.ui.settings.*
import kotlinx.coroutines.delay

/** A question to confirm before [run]. */
private class TvAsk(val question: String, val detail: String?, val action: String, val run: () -> Unit)

@Composable
private fun TvAskDialog(ask: TvAsk, onDismiss: () -> Unit) = TvConfirmDialog(ask.question, ask.detail, ask.action, onDismiss, ask.run)

private val TvPageRows = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp)

@Composable
internal fun TvDownloadsScreen(onNavigate: (String) -> Unit, viewModel: DownloadsViewModel = hiltViewModel(), storage: StorageViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val menu = LocalTvMenu.current
    val tracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
    val artists by viewModel.downloadedArtists.collectAsStateWithLifecycle()
    val albums by viewModel.downloadedAlbums.collectAsStateWithLifecycle()
    val bytes by viewModel.totalBytes.collectAsStateWithLifecycle()
    val songSort by viewModel.songSort.collectAsStateWithLifecycle()
    val artistSort by viewModel.artistSort.collectAsStateWithLifecycle()
    val albumSort by viewModel.albumSort.collectAsStateWithLifecycle()
    // Progress ticks many times a second: only the row it belongs to reads it.
    val active = viewModel.activeDownloads.collectAsStateWithLifecycle()
    val transfers by remember(active) { derivedStateOf { active.value.values.filter { !it.isFinished }.map { it.key } } }
    val addToPlaylist = LocalAddToPlaylist.current
    var tab by rememberSaveable { mutableStateOf("Songs") }
    var query by rememberSaveable { mutableStateOf("") }
    var losslessOnly by rememberSaveable { mutableStateOf(false) }
    var lyricsOnly by rememberSaveable { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    // The artist or album that is open, and the one to put the focus back on when it closes.
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var closed by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var consentTrack by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<TvAsk?>(null) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(800); settled = true }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        consentTrack?.let { viewModel.onDeleteConsentResult(it, result.resultCode == Activity.RESULT_OK) }
        consentTrack = null
    }
    LaunchedEffect(viewModel) {
        viewModel.deleteEvents.collect { event -> when (event) {
            is DownloadsViewModel.DeleteEvent.NeedsConsent -> {
                consentTrack = event.track
                runCatching { consent.launch(IntentSenderRequest.Builder(event.request).build()) }.onFailure {
                    consentTrack = null
                    message = "The TV could not ask for permission to delete. The file was kept."
                }
            }
            DownloadsViewModel.DeleteEvent.Failed -> message = "Could not delete the file."
        } }
    }
    TvStorageEvents(storage) { working = null; message = it }
    message?.let { TvNoticeDialog(it) { message = null } }
    ask?.let { TvAskDialog(it) { ask = null } }

    BackHandler(options && !menu.inUse) { options = false }
    if (options) {
        TvDownloadOptions(viewModel, working, { message = it }) { deleteFiles ->
            ask = if (deleteFiles) TvAsk("Delete all downloads?", "This deletes the music files from this TV.", "Delete all") {
                if (working == null) { working = "Deleting…"; storage.deleteDownloadedMusic() }
            } else TvAsk("Forget all downloads?", "The music files stay on this TV, but they leave this list.", "Forget all") { viewModel.clearHistoryOnly() }
        }
        return
    }

    BackHandler(opened != null && !menu.inUse) { closed = opened; opened = null }
    val artist = artists.firstOrNull { "artist:${it.name}" == opened }
    val album = albums.firstOrNull { "album:${it.title}|${it.artist}" == opened }
    val songs = remember(tracks, artist, album, opened, query, losslessOnly, lyricsOnly, songSort) {
        val shown = if (opened == null) tracks else (artist?.tracks ?: album?.tracks).orEmpty()
        shown.filter {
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
    val inSongs = tab == "Songs" || opened != null
    val songKeys = remember(songs) { songs.map { it.id } }
    val deletion = rememberTvDeletion(songKeys)
    val closedRow = remember { FocusRequester() }
    LaunchedEffect(opened) {
        if (opened != null || closed == null) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        closedRow.requestFocus()
        closed = null
    }
    val places = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading(artist?.name ?: album?.title ?: "Downloads")
        Text(
            if (opened != null) tvCount(songs.size, "song") else "${tvCount(tracks.size, "song")} · ${Formatter.formatFileSize(context, bytes ?: 0L)}",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (opened == null) TvPillRow(tvChoices(listOf("Songs", "Artists", "Albums"), tab, { it }) { tab = it })
        places.SaveableStateProvider(opened ?: tab) {
            LazyColumn(Modifier.weight(1f).focusRestorer(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = TvPageRows) {
                if (opened == null && transfers.isNotEmpty()) {
                    item("active_title") { TvHeading("Downloading now") }
                    items(transfers, key = { "active:$it" }) { key ->
                        active.value[key]?.let { transfer ->
                            val progress = if (transfer.error != null) "Failed" else if (transfer.isWaitingForConnection) "Waiting for network" else "${transfer.progressPercent}%"
                            TvSettingRow(transfer.title, "$progress · Cancel", { viewModel.cancelDownload(key) })
                        }
                    }
                    if (transfers.size > 1) item("cancel_all") { TvButton("Cancel all", viewModel::cancelAllDownloads) }
                }
                item("actions") {
                    val play = if (!inSongs || songs.isEmpty()) emptyList<TvOption>() else listOf(
                        tvAction("Play all") { viewModel.playTracks(songs); onNavigate("tv_player") },
                        tvAction("Shuffle") { viewModel.playTracks(songs, startShuffled = true); onNavigate("tv_player") },
                    )
                    val filters = if (!inSongs) emptyList<TvOption>() else listOf(
                        TvOption("Lossless only", losslessOnly) { losslessOnly = !losslessOnly },
                        TvOption("With lyrics", lyricsOnly) { lyricsOnly = !lyricsOnly },
                    )
                    val pages = if (opened != null) emptyList<TvOption>() else listOf(
                        tvAction("Download settings") { options = true },
                        tvAction("Storage") { onNavigate(Screen.Storage.route) },
                    )
                    TvPillRow(play + tvAction("Sort") { sorting = true } + filters + pages)
                }
                item("search") { TvTextField(query, { query = it }, "Search downloads", icon = Icons.Rounded.Search) }
                val empty = if (inSongs) songs.isEmpty() else if (tab == "Artists") orderedArtists.isEmpty() else orderedAlbums.isEmpty()
                if (empty) item("empty") {
                    when {
                        tracks.isEmpty() && !settled -> TvLoading("Loading downloads")
                        tracks.isEmpty() -> TvMessage("No downloads yet. Hold OK on a song to download it. If your files are missing, allow “Music on this TV” in Settings › App › Permissions.")
                        else -> TvMessage("Nothing here matches.")
                    }
                }
                when {
                    inSongs -> items(songs, key = { it.id }) { track ->
                        TvTrackRow(track.title, "${track.artist} · ${track.formatBadge}", track.artworkUrl, {
                            viewModel.playTrack(track, songs); onNavigate("tv_player")
                        }, deletion.mark(track.id), onHold = { selected = track })
                    }
                    tab == "Artists" -> items(orderedArtists, key = { "artist:${it.name}" }) { item ->
                        val key = "artist:${item.name}"
                        TvTrackRow(item.name, "${tvCount(item.tracks.size, "song")} · ${tvCount(item.albumCount, "album")}", item.artworkUrl, { opened = key }, if (key == closed) Modifier.focusRequester(closedRow) else Modifier)
                    }
                    // Two albums can share their name and artist, so the place in the list is the key.
                    else -> itemsIndexed(orderedAlbums, key = { index, _ -> "album:$index" }) { _, item ->
                        val key = "album:${item.title}|${item.artist}"
                        TvTrackRow(item.title, "${item.artist} · ${tvCount(item.tracks.size, "song")}", item.artworkUrl, { opened = key }, if (key == closed) Modifier.focusRequester(closedRow) else Modifier)
                    }
                }
            }
        }
    }
    if (sorting) TvOptionsDialog("Sort by", when {
        inSongs -> tvChoices(SongSortOption.entries, songSort, { it.label }) { viewModel.setSongSort(it) }
        tab == "Artists" -> tvChoices(ArtistSortOption.entries, artistSort, { it.label }) { viewModel.setArtistSort(it) }
        else -> tvChoices(AlbumSortOption.entries, albumSort, { it.label }) { viewModel.setAlbumSort(it) }
    }) { sorting = false }
    selected?.let { track -> TvPlayerDialog(track.title, { selected = null }) {
        val wide = Modifier.fillMaxWidth()
        item { TvButton("Play next", { selected = null; viewModel.playNext(track) }, wide) }
        item { TvButton("Add to queue", { selected = null; viewModel.addToQueue(track) }, wide) }
        item { TvButton("Add to playlist", { selected = null; addToPlaylist(track.toPlayableTrack()) }, wide) }
        item { TvButton("Delete the file", {
            selected = null
            ask = TvAsk("Delete “${track.title}”?", "This deletes the music file from this TV.", "Delete") { deletion.start(songKeys, track.id); viewModel.deleteTrack(track) }
        }, wide) }
        item { TvButton("Forget, but keep the file", {
            selected = null
            ask = TvAsk("Forget “${track.title}”?", "The file stays on this TV, but it leaves this list.", "Forget") { deletion.start(songKeys, track.id); viewModel.deleteHistoryRecordOnly(track) }
        }, wide) }
    } }
}

@Composable
private fun TvDownloadOptions(viewModel: DownloadsViewModel, working: String?, onMessage: (String) -> Unit, onClear: (deleteFiles: Boolean) -> Unit) {
    val context = LocalContext.current
    val lyrics by viewModel.downloadLyrics.collectAsStateWithLifecycle()
    val folder by viewModel.downloadFolder.collectAsStateWithLifecycle()
    val tree by viewModel.downloadTreeUri.collectAsStateWithLifecycle()
    val structure by viewModel.downloadStructure.collectAsStateWithLifecycle()
    val albumArtist by viewModel.useAlbumArtistForFolders.collectAsStateWithLifecycle()
    val primaryArtist by viewModel.primaryArtistOnly.collectAsStateWithLifecycle()
    var name by remember(folder) { mutableStateOf(folder) }
    val location = rememberLauncherForActivityResult(PersistableOpenDocumentTree()) { uri ->
        if (uri != null) {
            if (SafTreeFiles.takePersistedAccess(context, uri)) viewModel.setDownloadTreeUri(uri.toString())
            else onMessage("The TV did not allow that folder. Choose another one.")
        }
    }
    // Asks the system, so not on every redraw.
    val place = remember(tree, folder) { viewModel.describeCustomLocation() ?: "Music/$folder" }
    val titles = DownloadFolderStructure.entries.associateWith { stringResource(it.titleRes) }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = TvPageRows) {
        item("title") { TvHeading("Download settings") }
        if (working != null) item("working") { TvWorkLine(working) }
        item("lyrics") { TvPreferenceRow(tvToggle("Download lyrics too", lyrics) { viewModel.setDownloadLyrics(it) }) }
        item("folders") { TvHeading("Folders") }
        item("location") {
            TvPreferenceRow(tvLink("Save music in", place) {
                runCatching { location.launch(null) }.onFailure { onMessage(TV_NO_FILE_APP) }
            })
        }
        if (tree.isNotBlank()) item("reset_location") { TvPreferenceRow(tvLink("Use the Music folder again") { viewModel.clearDownloadTreeUri() }) }
        item("folder") { TvTextField(name, { name = it }, "Folder name", onDone = { if (name.isNotBlank()) viewModel.setDownloadFolder(name) }) }
        if (name != folder && name.isNotBlank()) item("save_folder") { TvButton("Save folder name", { viewModel.setDownloadFolder(name) }) }
        item("structure") { TvPreferenceRow(tvChoice("Sort files into", structure, DownloadFolderStructure.entries, { titles.getValue(it) }) { viewModel.setDownloadStructure(it) }) }
        item("album_artist") { TvPreferenceRow(tvToggle("Name folders after the album's artist", albumArtist) { viewModel.setUseAlbumArtistForFolders(it) }) }
        item("primary_artist") { TvPreferenceRow(tvToggle("Use only the first artist's name", primaryArtist) { viewModel.setPrimaryArtistOnly(it) }) }
        item("clear") { TvHeading("Clear") }
        item("clear_history") { TvPreferenceRow(tvLink("Forget all downloads", hint = "Keeps the music files.") { onClear(false) }) }
        item("clear_files") { TvPreferenceRow(tvLink("Delete all downloads", hint = "Deletes the music files.") { onClear(true) }) }
    }
}

@Composable
internal fun TvStorageScreen(onNavigate: (String) -> Unit, viewModel: StorageViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<TvAsk?>(null) }
    fun size(bytes: Long): String = Formatter.formatFileSize(context, bytes)
    fun start(label: String, job: () -> Unit) { if (working == null) { working = label; job() } }
    TvStorageEvents(viewModel) { working = null; message = it }
    LaunchedEffect(viewModel) { viewModel.refreshCacheUsage() }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = TvPageRows) {
        item("title") { TvHeading("Storage") }
        item("working") { working?.let { TvWorkLine(it) } }
        item("cache") { TvHeading("Temporary files") }
        item("limit") {
            TvPreferenceRow(tvChoice("Most space to use", state.cacheLimitMb, listOf(128, 192, 256, 320, 512, 768, 1024, 1536, 2048, 3072, 4000), { "$it MB" }, "Covers and played songs are kept here so they open faster.") { viewModel.setCacheLimit(it) })
        }
        item("clear") {
            val cleared = if (state.lastCacheClearAtEpochMs <= 0L) "" else
                " · Last cleared ${java.text.DateFormat.getDateInstance().format(java.util.Date(state.lastCacheClearAtEpochMs))}, ${size(state.lastCacheClearFreedBytes)} freed"
            TvPreferenceRow(tvLink("Clear temporary files", size(state.cacheBytes), "Covers ${size(state.artworkCacheBytes)} · Songs ${size(state.streamedAudioCacheBytes)}$cleared") {
                ask = TvAsk("Clear temporary files?", "Your downloaded music is kept.", "Clear") { start("Clearing…", viewModel::clearCache) }
            })
        }
        item("downloads_title") { TvHeading("Downloads") }
        item("downloads") { TvPreferenceRow(tvLink("Downloaded music", "${tvCount(state.downloadCount, "song")} · ${size(state.downloadBytes)}") { onNavigate(Screen.Downloads.route) }) }
        if (state.downloadCount > 0) item("delete") {
            TvPreferenceRow(tvLink("Delete downloaded music") {
                ask = TvAsk("Delete all downloaded music?", "This deletes ${tvCount(state.downloadCount, "song")} from this TV.", "Delete all") { start("Deleting…", viewModel::deleteDownloadedMusic) }
            })
        }
    }
    ask?.let { TvAskDialog(it) { ask = null } }
    message?.let { TvNoticeDialog(it) { message = null } }
}

@Composable
internal fun TvModulesScreen(@Suppress("UNUSED_PARAMETER") onNavigate: (String) -> Unit, viewModel: ModulesViewModel = hiltViewModel()) {
    val modules by viewModel.modules.collectAsStateWithLifecycle()
    val addons by viewModel.httpAddons.collectAsStateWithLifecycle()
    val health by viewModel.addonHealthMap.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var managing by remember { mutableStateOf<String?>(null) }
    // The addon whose address is being typed; blank for a new one.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var url by rememberSaveable { mutableStateOf("") }
    var phone by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<TvAsk?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.install(uri) }
    LaunchedEffect(addons.filter { it.enabled }.map { it.id }) { viewModel.refreshAddonStatuses() }
    val keys = addons.map { "addon:${it.id}" } + modules.map { "module:${it.manifest.id}" }
    val deletion = rememberTvDeletion(keys)
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = TvPageRows) {
        item("title") { TvHeading("Addons") }
        item("about") { Text("Addons give LastWave more places to find songs.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item("busy") { if (busy) TvWorkLine("Working…") }
        item("phone") { TvPreferenceRow(tvLink("Add from your phone", hint = "Scan a QR code and paste all your addons at once.") { if (!busy) phone = true }) }
        item("add") { TvPreferenceRow(tvLink("Add an addon by its address") { if (!busy) { url = ""; editing = "" } }) }
        item("install") {
            TvPreferenceRow(tvLink("Install an addon from a file") {
                if (!busy) runCatching { picker.launch(arrayOf("*/*")) }.onFailure { message = TV_NO_FILE_APP }
            })
        }
        if (addons.isEmpty() && modules.isEmpty()) item("none") { TvMessage("No addons yet.") }
        else item("installed") { TvHeading("Your addons") }
        items(addons, key = { "addon:${it.id}" }) { addon ->
            TvPreferenceRow(tvLink(addon.name.ifBlank { addon.url }, tvAddonStatus(addon.enabled, health[addon.id])) { managing = "addon:${addon.id}" }, deletion.mark("addon:${addon.id}"))
        }
        items(modules, key = { "module:${it.manifest.id}" }) { module ->
            TvPreferenceRow(
                tvLink(module.manifest.name.ifBlank { module.manifest.id }, tvAddonStatus(module.enabled, null)) { managing = "module:${module.manifest.id}" },
                deletion.mark("module:${module.manifest.id}"),
            )
        }
    }
    val close = { managing = null }
    val wide = Modifier.fillMaxWidth()
    addons.firstOrNull { "addon:${it.id}" == managing }?.let { addon ->
        val name = addon.name.ifBlank { addon.url }
        val problem = when (val result = health[addon.id]) {
            is AddonHealth.Rejected -> result.reason
            is AddonHealth.Unreachable -> result.reason
            else -> null
        }
        TvPlayerDialog(name, close) {
            item { TvButton(if (addon.enabled) "Turn off" else "Turn on", { viewModel.toggleAddon(addon.id, !addon.enabled); close() }, wide) }
            item { TvButton("Test the connection", { if (!busy) viewModel.testAddon(addon.id); close() }, wide) }
            item { TvButton("Change the address", { url = addon.url; editing = addon.id; close() }, wide) }
            item { TvButton("Remove", {
                close()
                ask = TvAsk("Remove $name?", null, "Remove") { deletion.start(keys, "addon:${addon.id}"); viewModel.removeAddon(addon.id) }
            }, wide) }
            item { Text(listOfNotNull(addon.url, problem).joinToString("\n\n"), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium) }
        }
    }
    modules.firstOrNull { "module:${it.manifest.id}" == managing }?.let { module ->
        val manifest = module.manifest
        val name = manifest.name.ifBlank { manifest.id }
        TvPlayerDialog(name, close) {
            item { TvButton(if (module.enabled) "Turn off" else "Turn on", { viewModel.setEnabled(manifest.id, !module.enabled); close() }, wide) }
            item { TvButton("Remove", {
                close()
                ask = TvAsk("Remove $name?", null, "Remove") { deletion.start(keys, "module:${manifest.id}"); viewModel.remove(manifest.id) }
            }, wide) }
            item { Text("Version ${manifest.version} · ${manifest.author}\n\n${manifest.description}", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium) }
        }
    }
    if (phone) TvPhoneAddonsDialog({ phone = false }) { phone = false; viewModel.saveAddons(it) }
    editing?.let { id ->
        val save = {
            if (url.isNotBlank() && !busy) {
                viewModel.saveAddon(id.ifBlank { null }, url)
                editing = null
            }
        }
        TvPlayerDialog(if (id.isBlank()) "New addon" else "Addon address", { editing = null }) {
            item { TvTextField(url, { url = it }, "Addon address", onDone = save) }
            item { TvButton("Save", save, wide) }
        }
    }
    ask?.let { TvAskDialog(it) { ask = null } }
    (notice ?: message)?.let { TvNoticeDialog(it) { viewModel.clearNotice(); message = null } }
}

// Never "On" or "Off": a row shows those as a switch, and these open a panel.
private fun tvAddonStatus(enabled: Boolean, health: AddonHealth?): String = when {
    !enabled -> "Turned off"
    health is AddonHealth.Ok -> "Connected"
    health is AddonHealth.Rejected -> "Refused"
    health is AddonHealth.Unreachable -> "No answer"
    else -> "In use"
}

@Composable
internal fun TvJamScreen(onNavigate: (String) -> Unit, initialCode: String? = null, viewModel: LastWaveJamViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val chats by viewModel.chatMessages.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val cooldown by viewModel.cooldownUntilMs.collectAsStateWithLifecycle()
    val counts by viewModel.roomCounts.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current
    var section by rememberSaveable { mutableStateOf("Player") }
    var chatInput by rememberSaveable { mutableStateOf("") }
    var roomInput by rememberSaveable { mutableStateOf(initialCode.orEmpty()) }
    // Coming back to this page must not join again a room the viewer has left.
    var invited by rememberSaveable { mutableStateOf(!initialCode.isNullOrBlank()) }
    var reply by remember { mutableStateOf<ChatMessagePayload?>(null) }
    var selectedChat by remember { mutableStateOf<ChatMessagePayload?>(null) }
    var managing by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val join: (String) -> Unit = { code ->
        if (code.isBlank()) message = "Type a room code or an invite link first."
        else {
            viewModel.setPendingCode(code)
            viewModel.joinJamSession(code)
        }
    }
    LaunchedEffect(Unit) {
        if (invited) { invited = false; join(parseJamCode(initialCode.orEmpty())) }
    }
    LaunchedEffect(state.isConnected, lifecycle) {
        if (!state.isConnected) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.refreshRoomCounts()
                delay(15_000L)
            }
        }
    }
    val send = {
        if (chatInput.isNotBlank()) {
            viewModel.sendChat(chatInput, reply?.id)
            chatInput = ""
            reply = null
        }
    }
    val canControl = state.isHost || state.roomMode == JamProtocolConstants.MODE_COLLABORATIVE
    val modes = listOf(JamProtocolConstants.MODE_COLLABORATIVE, JamProtocolConstants.MODE_HOST_ONLY)
    val modeLabel: (String) -> String = { if (it == JamProtocolConstants.MODE_COLLABORATIVE) "Everyone" else "Only the host" }
    // Newest first, so a new message is in view without scrolling.
    val messages = remember(chats) { chats.asReversed() }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = TvPageRows) {
        item("title") { TvHeading(if (state.isConnected) state.roomName.ifBlank { "Room ${state.roomCode}" } else "Listen together") }
        state.errorMessage?.let { error -> item("error") { Text(error, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error) } }
        if (state.isConnecting) {
            item("connecting") { TvWorkLine("Connecting to the room…") }
            item("cancel") { TvButton("Cancel", viewModel::leaveSession) }
        } else if (!state.isConnected) {
            item("about") { Text("Hear the same songs at the same time as other people.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item("stations") {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    JamStations.forEach { station ->
                        TvAction(station.title, { join(station.code) }, Modifier.weight(1f).heightIn(min = 104.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(station.title, style = MaterialTheme.typography.titleLarge)
                                Text(counts[station.code]?.let { "$it listening now" } ?: "Always open", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            item("name") { TvTextField(state.pendingDisplayName, viewModel::setPendingDisplayName, "Your name in the room") }
            item("join_title") { TvHeading("Join a room") }
            item("code") { TvTextField(roomInput, { roomInput = it }, "Room code or invite link", onDone = { join(parseJamCode(roomInput)) }) }
            item("join") { TvButton("Join room", { join(parseJamCode(roomInput)) }) }
            item("create_title") { TvHeading("Start your own room") }
            item("modes") { TvPreferenceRow(tvChoice("Who controls the music", state.roomMode, modes, modeLabel) { viewModel.setPendingRoomMode(it) }) }
            item("create") { TvButton("Start a room", { viewModel.startJamSession() }) }
        } else {
            item("room") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (!state.isRadio) Text("Room code: ${state.roomCode}", style = MaterialTheme.typography.titleLarge)
                    TvButton("Leave room", viewModel::leaveSession)
                }
            }
            item("sections") { TvPillRow(tvChoices(listOf("Player", "Chat", "People", "Queue"), section, { it }) { section = it }) }
            when (section) {
                "Player" -> {
                    val playing = state.currentTrackTitle.isNotBlank()
                    item("track") {
                        TvTrackRow(state.currentTrackTitle.ifBlank { "Nothing playing" }, state.currentTrackArtist.ifBlank { "Press OK to find music" }, state.currentArtworkUrl, {
                            onNavigate(if (playing) "tv_player" else Screen.Search.createRoute())
                        })
                    }
                    if (canControl) item("controls") {
                        TvPillRow(listOf(
                            tvAction("Previous") { viewModel.skipPrevious() },
                            tvAction(if (state.isPlaying) "Pause" else "Play") { viewModel.togglePlayback() },
                            tvAction("Next") { viewModel.skipNext() },
                            tvAction("Back 10 s") { viewModel.seekTo((viewModel.progress.value.positionMs - 10_000L).coerceAtLeast(0L)) },
                            tvAction("Forward 10 s") {
                                val progress = viewModel.progress.value
                                val target = progress.positionMs + 10_000L
                                viewModel.seekTo(if (progress.durationMs > 0) target.coerceAtMost(progress.durationMs) else target)
                            },
                        ))
                    } else item("host_only") { Text("The host controls the music.", style = MaterialTheme.typography.bodyLarge) }
                    if (cooldown > 0L) item("cooldown") {
                        Text("Someone just changed the song. Pause and skip work again at ${java.text.DateFormat.getTimeInstance().format(java.util.Date(cooldown))}.", style = MaterialTheme.typography.bodyLarge)
                    }
                    if (state.isHost && !state.isRadio) item("modes") {
                        TvPreferenceRow(tvChoice("Who controls the music", state.roomMode, modes, modeLabel) { viewModel.changeActiveRoomMode(it) })
                    }
                    item("find") { TvButton("Find music", { onNavigate(Screen.Search.createRoute()) }) }
                }
                "Chat" -> {
                    reply?.let { target -> item("reply") { TvPreferenceRow(tvLink("Replying to ${target.userName}", "Cancel", target.text) { reply = null }) } }
                    item("input") { TvTextField(chatInput, { chatInput = it }, "Message", onDone = send) }
                    item("send") { TvButton("Send", send) }
                    if (messages.isEmpty()) item("empty_chat") { TvMessage("No messages yet.") }
                    itemsIndexed(messages, key = { index, _ -> "chat:$index" }) { index, chat ->
                        TvAction("chat:$index", { selectedChat = chat }, Modifier.fillMaxWidth(), focusScale = 1.015f, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                                Text(chat.userName, style = MaterialTheme.typography.labelLarge)
                                Text(chat.text, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                "People" -> itemsIndexed(state.participants, key = { index, _ -> "person:$index" }) { _, person ->
                    val role = when { person.isCoHost -> "Second host"; person.isHost -> "Host"; else -> "" }
                    TvSettingRow(person.name + if (person.userId == state.myUserId) " (you)" else "", role, {
                        if (state.isMainHost && person.userId != state.myUserId) managing = person.userId
                    })
                }
                "Queue" -> {
                    if (state.queue.isEmpty()) item("empty_queue") { TvMessage("Nothing is up next.") }
                    itemsIndexed(state.queue, key = { index, _ -> "queue:$index" }) { _, track ->
                        TvTrackRow(track.title, track.artist, track.artworkUrl, { onNavigate("tv_player") })
                    }
                }
            }
        }
    }
    selectedChat?.let { chat -> TvPlayerDialog(chat.userName, { selectedChat = null }) {
        item { TvButton("Reply", { reply = chat; selectedChat = null }, Modifier.fillMaxWidth()) }
        item { Text(chat.text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge) }
    } }
    state.participants.firstOrNull { it.userId == managing }?.let { person ->
        val label = when {
            state.isRadio -> "Give them control of the station"
            person.isCoHost -> "Stop them being a host"
            state.coHostId.isEmpty() -> "Make them a host too"
            else -> "There is already a second host"
        }
        TvPlayerDialog(person.name, { managing = null }) {
            item {
                TvButton(label, {
                    when {
                        state.isRadio -> viewModel.makeAdmin(person.userId)
                        person.isCoHost -> viewModel.revokeHost(person.userId)
                        state.coHostId.isEmpty() -> viewModel.grantHost(person.userId)
                    }
                    managing = null
                }, Modifier.fillMaxWidth())
            }
        }
    }
    notice?.let { TvNoticeDialog(it.message, viewModel::clearNotice) }
    message?.let { TvNoticeDialog(it) { message = null } }
}

/** Reports how clearing or deleting ended, also when the viewer says no to the TV's own question. */
@Composable
private fun TvStorageEvents(viewModel: StorageViewModel, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val message by rememberUpdatedState(onMessage)
    var pending by remember { mutableStateOf<List<DownloadedTrackEntity>?>(null) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val approved = result.resultCode == Activity.RESULT_OK
        pending?.let { viewModel.onDeleteDownloadedMusicConsentResult(it, approved) }
        pending = null
        if (!approved) message("The remaining files were kept.")
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event -> when (event) {
            is StorageViewModel.Event.Message -> message(context.getString(event.stringRes))
            is StorageViewModel.Event.DeleteConsentRequired -> {
                pending = event.tracks
                runCatching { consent.launch(IntentSenderRequest.Builder(event.request).build()) }.onFailure {
                    pending = null; message("The TV could not ask for permission to delete. The remaining files were kept.")
                }
            }
        } }
    }
}
