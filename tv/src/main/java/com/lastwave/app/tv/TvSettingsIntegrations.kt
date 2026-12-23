@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.content.ActivityNotFoundException
import android.provider.OpenableColumns
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.playlist.ExternalPlaylistSource
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.ytmusic.YtSyncState
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.ExternalPlaylistImportViewModel
import com.lastwave.app.ui.settings.ImportTab
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.YouTubePlaylistImportViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val TV_NO_FILE_APP = "This TV has no app to choose files with. Install a file manager first."

@Composable
internal fun TvIntegrationsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }
    // The view model tells only how a job ended, so the page remembers which one it started.
    var working by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.toastMessage, state.showRestoreConfirm) {
        if (state.toastMessage != null || state.showRestoreConfirm) working = null
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) { working = "Saving the backup…"; viewModel.exportBackup(uri, BuildConfig.VERSION_NAME) }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { working = "Reading the backup…"; viewModel.handleRestorePicked(uri) }
    }
    fun start(job: () -> Unit) {
        if (working != null) return
        try { job() } catch (_: ActivityNotFoundException) { notice = TV_NO_FILE_APP }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading("Sync and backup")
        working?.let { TvWorkLine(it) }
        LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "youtube") { TvYouTubeSync(viewModel, onNavigate) { notice = it } }
            item(key = "backup_title") { TvHeading("Backup") }
            item(key = "export") {
                TvPreferenceRow(tvLink("Save a backup", hint = "It also holds your sign-in, so keep the file private.") { start { backup.launch("LastWave-backup.json") } })
            }
            item(key = "restore") {
                TvPreferenceRow(tvLink("Restore a backup") { start { restore.launch(arrayOf("application/json", "text/plain", "*/*")) } })
            }
            item(key = "import") { TvPreferenceRow(tvLink("Import playlists") { onNavigate(Screen.ExternalPlaylistImport.route) }) }
            item(key = "clear_title") { TvHeading("Start over") }
            item(key = "clear_all") { TvPreferenceRow(tvLink("Clear all app data") { start(viewModel::requestClearAllData) }) }
        }
    }
    if (state.showRestoreConfirm) {
        val count = state.pendingRestorePlaylistCount ?: 0
        TvConfirmDialog("Restore this backup?", "It holds ${tvCount(count, "playlist")}. Settings saved in it replace the ones on this TV.", "Restore", viewModel::dismissRestoreConfirm) {
            working = "Restoring…"
            viewModel.confirmRestore { onNavigate(Screen.MainShell.route) }
        }
    }
    if (state.showClearAllConfirm) {
        TvConfirmDialog("Clear all app data?", "This removes your settings, accounts and playlists from this TV. It cannot be undone.", "Clear all data", viewModel::dismissClearAllConfirm) {
            working = "Clearing…"
            viewModel.confirmClearAllData { onNavigate(Screen.Login.route) }
        }
    }
    (state.toastMessage ?: notice)?.let { message -> TvNoticeDialog(message) { viewModel.dismissToast(); notice = null } }
}

internal fun tvCount(count: Int, thing: String): String = if (count == 1) "1 $thing" else "$count ${thing}s"

@Composable
private fun TvYouTubeSync(viewModel: SettingsViewModel, onNavigate: (String) -> Unit, onNotice: (String) -> Unit) {
    val connection by viewModel.ytConnection.collectAsStateWithLifecycle()
    val sync by viewModel.ytSyncEnabled.collectAsStateWithLifecycle()
    val history by viewModel.ytHistorySyncEnabled.collectAsStateWithLifecycle()
    val progress by viewModel.ytSyncState.collectAsStateWithLifecycle()
    val lastSync by viewModel.ytLastSyncAt.collectAsStateWithLifecycle()
    val synced by viewModel.syncedPlaylistIds.collectAsStateWithLifecycle()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val remote by viewModel.ytAccountPlaylists.collectAsStateWithLifecycle()
    val hidden by viewModel.hiddenYtLibraryPlaylistIds.collectAsStateWithLifecycle()
    val channels by viewModel.ytChannels.collectAsStateWithLifecycle()
    val loading by viewModel.ytChannelsLoading.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<TvSyncDialog?>(null) }
    val running = progress as? YtSyncState.Running
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TvHeading("YouTube Music")
        if (!connection.isConnected) {
            TvPreferenceRow(tvLink("YouTube Music account", "Not connected", "Connect it to sync your playlists.") { onNavigate("tv_youtube_account") })
            return@Column
        }
        TvPreferenceRow(tvToggle("Sync playlists with YouTube", sync) { viewModel.setYtSyncEnabled(it) })
        TvPreferenceRow(tvToggle("Sync history with YouTube", history) { viewModel.setYtHistorySyncEnabled(it) })
        TvPreferenceRow(tvLink("Sync now", if (running != null) "Syncing…" else tvLastSync(lastSync), when (val now = progress) {
            is YtSyncState.Running -> if (now.total > 0) "${now.label} · ${now.current} of ${now.total}" else now.label
            is YtSyncState.Completed -> "Last time: ${tvCount(now.syncedPlaylists, "playlist")} synced" + (if (now.failedPlaylists > 0) ", ${now.failedPlaylists} failed" else "") +
                (if (now.unmatchedTracks > 0) ", ${tvCount(now.unmatchedTracks, "song")} not found" else "")
            is YtSyncState.Failed -> now.message
            else -> null
        }) {
            when {
                !sync -> onNotice("Turn on “Sync playlists with YouTube” first.")
                running == null -> viewModel.syncYouTubeNow()
            }
        })
        TvPreferenceRow(tvLink("Playlists to sync", if (synced == null) "All" else "${synced.orEmpty().size}") { dialog = TvSyncDialog.SYNC })
        TvPreferenceRow(tvLink("Account playlists in the library", "${remote.count { it.id !in hidden }} of ${remote.size}") { dialog = TvSyncDialog.LIBRARY })
        TvPreferenceRow(tvLink("Channel", connection.accountName) { viewModel.loadYtChannels(); dialog = TvSyncDialog.CHANNEL })
    }
    val close = { dialog = null }
    when (dialog) {
        null -> Unit
        TvSyncDialog.SYNC -> TvPlayerDialog("Playlists to sync", close) {
            tvAllOrNone(viewModel::selectAllPlaylistsForSync)
            itemsIndexed(playlists, key = { index, playlist -> "$index:${playlist.id}" }) { _, playlist ->
                val checked = synced == null || playlist.id in synced.orEmpty()
                TvCheckRow(playlist.title, checked) { viewModel.togglePlaylistSync(playlist.id, !checked) }
            }
        }
        TvSyncDialog.LIBRARY -> TvPlayerDialog("Show in the library", close) {
            tvAllOrNone(viewModel::setAllYtLibraryPlaylistsVisible)
            itemsIndexed(remote, key = { index, playlist -> "$index:${playlist.id}" }) { _, playlist ->
                val visible = playlist.id !in hidden
                TvCheckRow(playlist.title, visible) { viewModel.setYtLibraryPlaylistVisible(playlist.id, !visible) }
            }
        }
        TvSyncDialog.CHANNEL -> TvPlayerDialog("Channel", close, channels.indexOfFirst { it.isActive }.coerceAtLeast(0)) {
            if (channels.isEmpty()) item(key = "none") {
                if (loading) TvLoading("Loading channels") else TvMessage("No channels came back.", viewModel::loadYtChannels)
            }
            itemsIndexed(channels, key = { index, _ -> index }) { _, channel ->
                TvCheckRow(channel.accountName, channel.isActive) { viewModel.selectYtChannel(channel); dialog = null }
            }
        }
    }
}

private enum class TvSyncDialog { SYNC, LIBRARY, CHANNEL }

private fun tvLastSync(at: Long): String =
    if (at <= 0) "Never" else DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

private fun LazyListScope.tvAllOrNone(set: (Boolean) -> Unit) {
    item(key = "all") { TvPillRow(listOf(tvAction("All") { set(true) }, tvAction("None") { set(false) })) }
}

@Composable
private fun TvCheckRow(label: String, checked: Boolean, onClick: () -> Unit) =
    TvButton(label, onClick, Modifier.fillMaxWidth(), Icons.Rounded.Check.takeIf { checked }, checked)

@Composable
internal fun TvExternalImportScreen(onNavigate: (String) -> Unit, viewModel: ExternalPlaylistImportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val matched by viewModel.matchProgress.collectAsStateWithLifecycle()
    // The TV takes Apple Music links only; the shared view model knows more services.
    val known = remember(state.link) { viewModel.detectSource() == ExternalPlaylistSource.APPLE_MUSIC }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "title") { TvHeading("Import playlists") }
        item(key = "youtube") { TvPreferenceRow(tvLink("From YouTube Music or a file") { onNavigate(Screen.YouTubeImport.route) }) }
        item(key = "apple") { TvHeading("From Apple Music") }
        item(key = "link") { TvTextField(state.link, viewModel::onLinkChange, "Apple Music playlist link", onDone = { if (known && !state.isLoading) viewModel.loadPreview() }) }
        item(key = "status") {
            when {
                state.isImporting -> TvImportLine("Finding the songs", matched?.done, matched?.total)
                state.isLoading -> TvWorkLine("Reading the playlist…")
                state.errorMessage != null -> Text(state.errorMessage.orEmpty(), Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                state.link.isNotBlank() && !known -> Text("That is not an Apple Music playlist link.", Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.bodyLarge)
                state.lastResult != null -> Text(state.progress.orEmpty(), Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        val preview = state.preview
        // The same button all the way, so the focus stays on it.
        if (known) item(key = "action") {
            TvButton(
                when {
                    state.isImporting -> "Importing…"
                    state.isLoading -> "Reading…"
                    preview == null -> "Look it up"
                    else -> "Add to library"
                },
                {
                    if (preview == null) { if (!state.isLoading) viewModel.loadPreview() }
                    else viewModel.import { saved -> onNavigate(Screen.PlaylistDetail.createRoute(saved.id)) }
                },
            )
        }
        if (preview != null) item(key = "preview") {
            Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TvHeading(preview.title)
                TvSongLines(preview.rows.map { "${it.title} · ${it.artist}" })
            }
        }
    }
}

/** The first songs of a playlist, enough to know it is the right one. */
@Composable
private fun TvSongLines(songs: List<String>) {
    songs.take(PREVIEW_SONGS).forEach { Text(it, style = MaterialTheme.typography.bodyLarge, maxLines = 1) }
    if (songs.size > PREVIEW_SONGS) Text("and ${songs.size - PREVIEW_SONGS} more", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private const val PREVIEW_SONGS = 8

@Composable
private fun TvImportLine(text: String, done: Int?, total: Int?) =
    if (done == null || total == null || total == 0) TvWorkLine("$text… Press Back to stop.")
    else TvWorkLine("$text · $done of $total. Press Back to stop.", done.toFloat() / total)

@Composable
internal fun TvYouTubeImportScreen(onNavigate: (String) -> Unit, viewModel: YouTubePlaylistImportViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val matched by viewModel.matchProgress.collectAsStateWithLifecycle()
    val busy = state.isImporting || state.isCsvImporting
    val onImported: (List<SavedPlaylist>) -> Unit = { saved ->
        if (saved.isEmpty()) viewModel.showError("Nothing was imported. Those playlists are empty or private.")
        else onNavigate(saved.singleOrNull()?.id?.let(Screen.PlaylistDetail::createRoute) ?: Screen.Playlist.route)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                // A file from a network drive can be slow to open.
                val (stream, name) = withContext(Dispatchers.IO) {
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: "Imported playlist.csv"
                    context.contentResolver.openInputStream(uri) to name
                }
                if (stream == null) viewModel.showError("Could not open that file.")
                else viewModel.importCsv(stream, name) { onImported(listOf(it)) }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { viewModel.showError("Could not read that file. Choose it again.") }
        }
    }
    val playlists = when (state.selectedTab) {
        ImportTab.LIBRARY -> state.libraryPlaylists
        ImportTab.SEARCH -> state.searchResults
        else -> emptyList()
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading("Import from YouTube Music or a file")
        TvPillRow(ImportTab.entries.map { tab -> TvOption(stringResource(tab.titleRes), state.selectedTab == tab) { viewModel.selectTab(tab) } })
        // Above the list, where it is seen however far that is scrolled.
        when {
            state.isCsvImporting -> TvImportLine("Finding the songs", matched?.done, matched?.total)
            state.isImporting -> TvImportLine(state.importProgress?.trimEnd('.') ?: "Importing", null, null)
            state.isPreviewLoading -> TvWorkLine("Opening the playlist…")
            state.errorMessage != null -> Text(state.errorMessage.orEmpty(), Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
        }
        LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (state.selectedTab) {
                ImportTab.LIBRARY -> if (!state.ytConnected) item(key = "connect") { TvButton("Connect YouTube Music", { onNavigate("tv_youtube_account") }) }
                ImportTab.SEARCH -> item(key = "search_field") {
                    TvTextField(state.query, viewModel::onQueryChange, "Find YouTube playlists", icon = Icons.Rounded.Search, action = ImeAction.Search, onDone = { viewModel.search() })
                }
                ImportTab.LINK -> {
                    item(key = "link") { TvTextField(state.directLink, viewModel::onDirectLinkChange, "YouTube Music playlist link", onDone = { if (!busy) viewModel.resolveDirectLink() }) }
                    if (state.directLink.isNotBlank()) item(key = "open_link") { TvButton("Look it up", { if (!busy && !state.isPreviewLoading) viewModel.resolveDirectLink() }) }
                }
                ImportTab.CSV -> item(key = "file_picker") {
                    TvButton("Choose a playlist file", {
                        if (!busy) try { picker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }
                        catch (_: ActivityNotFoundException) { viewModel.showError(TV_NO_FILE_APP) }
                    })
                }
            }
            val chosen = state.selectedPlaylistIds.size
            if (playlists.isNotEmpty()) item(key = "actions") {
                TvPillRow(listOf(
                    tvAction(if (state.isImporting) "Importing…" else if (chosen == 0) "Import chosen" else "Import $chosen chosen") {
                        if (chosen == 0) viewModel.showError("Choose one or more playlists first.") else if (!busy) viewModel.importSelected(onImported)
                    },
                    tvAction("Choose all") { viewModel.selectAll(true) },
                    tvAction("Choose none") { viewModel.selectAll(false) },
                ) + if (state.selectedTab == ImportTab.LIBRARY) listOf(tvAction("Refresh") { viewModel.loadLibrary(true) }) else emptyList<TvOption>())
            } else if (state.isSearching || (state.isLoadingLibrary && state.selectedTab == ImportTab.LIBRARY)) item(key = "loading") {
                TvLoading("Loading playlists")
            } else if (state.selectedTab == ImportTab.LIBRARY && state.ytConnected) item(key = "none") {
                TvMessage("No playlists in this account.") { viewModel.loadLibrary(true) }
            }
            itemsIndexed(playlists, key = { index, playlist -> "playlist:$index:${playlist.id}" }) { _, playlist ->
                TvTrackRow(playlist.title, playlist.author, playlist.artworkUrl, { if (!busy) viewModel.loadPreview(playlist.id) }, trailing = {
                    val selected = playlist.id in state.selectedPlaylistIds
                    TvButton(if (selected) "Chosen" else "Choose", { viewModel.togglePlaylistSelection(playlist.id) }, selected = selected)
                })
            }
        }
    }
    state.previewPlaylist?.let { preview ->
        TvPlayerDialog(preview.title, viewModel::dismissPreview) {
            item { TvButton("Add to library", { viewModel.importPreview(onImported); viewModel.dismissPreview() }, Modifier.fillMaxWidth()) }
            item {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TvSongLines(preview.tracks.map { "${it.title} · ${it.artist}" })
                }
            }
        }
    }
}
