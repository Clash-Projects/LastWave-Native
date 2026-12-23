@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.lastwave.app.data.local.AppLanguage
import com.lastwave.app.data.local.nativeDisplayName
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.ExternalPlaylistImportViewModel
import com.lastwave.app.ui.settings.ImportTab
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.YouTubePlaylistImportViewModel

@Composable
internal fun TvIntegrationsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf("YouTube sync") }
    var languageDialog by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportBackup(uri, BuildConfig.VERSION_NAME)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.handleRestorePicked(uri)
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.handleCsvPicked(uri)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading("Sync, backup and language")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.focusRestorer()) {
            items(listOf("YouTube sync", "Backup", "Language")) { label ->
                TvButton(label, { section = label }, selected = section == label)
            }
        }
        LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            state.toastMessage?.let { message -> item(key = "native_notice") { TvMessage(message); TvButton("Dismiss", viewModel::dismissToast) } }
            notice?.let { message -> item(key = "notice") { TvMessage(message); TvButton("Dismiss", { notice = null }) } }
            when (section) {
                "YouTube sync" -> item(key = "youtube_sync") { TvYouTubeSyncSettings(viewModel) }
                "Backup" -> {
                    item(key = "backup_help") { TvMessage("Backups contain account credentials and app preferences. Choose a private document location.") }
                    item(key = "export") { TvButton("Export backup", {
                        try { backup.launch("LastWave-backup.json") }
                        catch (_: android.content.ActivityNotFoundException) { notice = "No document provider is installed. Install a compatible file manager to export a backup." }
                    }) }
                    item(key = "restore") { TvButton("Restore backup or playlist mirror", {
                        try { restore.launch(arrayOf("application/json", "text/plain", "*/*")) }
                        catch (_: android.content.ActivityNotFoundException) { notice = "No document provider is installed. Install a compatible file manager to restore a backup." }
                    }) }
                    item(key = "playlist_file") { TvButton("Import playlist file", {
                        try { importFile.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }
                        catch (_: android.content.ActivityNotFoundException) { notice = "A file picker is unavailable on this TV." }
                    }) }
                    item(key = "playlist_links") { TvButton("Import playlist links", { onNavigate(Screen.ExternalPlaylistImport.route) }) }
                    item(key = "clear_all") { TvButton("Clear all app data", viewModel::requestClearAllData) }
                }
                "Language" -> {
                    item(key = "language") { TvSettingRow("Language", AppLanguage.fromTag(misc.appLanguageTag).nativeDisplayName(), { languageDialog = true }) }
                }
            }
        }
    }
    if (languageDialog) TvPlayerDialog("App language", { languageDialog = false }) {
        items(AppLanguage.SELECTABLE, key = { it.tag }) { language ->
            TvButton(language.nativeDisplayName(), { viewModel.setAppLanguage(language); languageDialog = false }, Modifier.fillMaxWidth())
        }
    }
    if (state.showRestoreConfirm) TvPlayerDialog("Restore ${state.pendingRestorePlaylistCount ?: 0} playlists and saved preferences?", viewModel::dismissRestoreConfirm) {
        item { TvButton("Restore", { viewModel.confirmRestore { onNavigate(Screen.MainShell.route) } }) }
    }
    if (state.showClearAllConfirm) TvPlayerDialog("Clear all LastWave app data?", viewModel::dismissClearAllConfirm) {
        item { TvMessage("This removes local app preferences, accounts and playlists.") }
        item { TvButton("Clear all data", { viewModel.confirmClearAllData { onNavigate(Screen.Login.route) } }) }
    }
}

@Composable
private fun TvYouTubeSyncSettings(viewModel: SettingsViewModel) {
    val connection by viewModel.ytConnection.collectAsStateWithLifecycle()
    val sync by viewModel.ytSyncEnabled.collectAsStateWithLifecycle()
    val history by viewModel.ytHistorySyncEnabled.collectAsStateWithLifecycle()
    val synced by viewModel.syncedPlaylistIds.collectAsStateWithLifecycle()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val remote by viewModel.ytAccountPlaylists.collectAsStateWithLifecycle()
    val hidden by viewModel.hiddenYtLibraryPlaylistIds.collectAsStateWithLifecycle()
    val channels by viewModel.ytChannels.collectAsStateWithLifecycle()
    val loading by viewModel.ytChannelsLoading.collectAsStateWithLifecycle()
    var selectChannels by remember { mutableStateOf(false) }
    var selectSync by remember { mutableStateOf(false) }
    var selectVisibility by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (connection.isConnected) "Connected as ${connection.accountName}" else "Connect YouTube Music in Settings › Accounts first.", style = MaterialTheme.typography.bodyLarge)
        TvSettingRow("Playlist sync", enabled(sync), { viewModel.setYtSyncEnabled(!sync) })
        TvSettingRow("History sync", enabled(history), { viewModel.setYtHistorySyncEnabled(!history) })
        TvButton("Sync now", viewModel::syncYouTubeNow)
        TvButton("Choose playlists to sync", { selectSync = true })
        TvButton("Choose visible account playlists", { selectVisibility = true })
        TvButton("Switch YouTube channel", { viewModel.loadYtChannels(); selectChannels = true })
    }
    if (selectSync) TvPlayerDialog("Playlist sync", { selectSync = false }) {
        item { TvButton("Select all", { viewModel.selectAllPlaylistsForSync(true) }) }
        item { TvButton("Select none", { viewModel.selectAllPlaylistsForSync(false) }) }
        items(playlists, key = { it.id }) { playlist ->
            val checked = synced == null || playlist.id in synced.orEmpty()
            TvButton(playlist.title, { viewModel.togglePlaylistSync(playlist.id, !checked) }, Modifier.fillMaxWidth(), selected = checked)
        }
    }
    if (selectVisibility) TvPlayerDialog("Account library visibility", { selectVisibility = false }) {
        item { TvButton("Show all", { viewModel.setAllYtLibraryPlaylistsVisible(true) }) }
        item { TvButton("Hide all", { viewModel.setAllYtLibraryPlaylistsVisible(false) }) }
        items(remote, key = { it.id }) { playlist ->
            val visible = playlist.id !in hidden
            TvButton(playlist.title, { viewModel.setYtLibraryPlaylistVisible(playlist.id, !visible) }, Modifier.fillMaxWidth(), selected = visible)
        }
    }
    if (selectChannels) TvPlayerDialog("YouTube channel", { selectChannels = false }) {
        if (loading) item { TvLoading("Loading channels") }
        itemsIndexed(channels, key = { index, channel -> "$index:${channel.channelId}:${channel.pageId}" }) { _, channel ->
            TvButton(channel.accountName, { viewModel.selectYtChannel(channel); selectChannels = false }, Modifier.fillMaxWidth(), selected = channel.isActive)
        }
    }
}

@Composable
internal fun TvExternalImportScreen(onNavigate: (String) -> Unit, viewModel: ExternalPlaylistImportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "title") { TvHeading("Import playlists") }
        item(key = "youtube") { TvButton("YouTube Music or playlist file", { onNavigate(Screen.YouTubeImport.route) }) }
        item(key = "link") { TvTextField(state.link, viewModel::onLinkChange, "Apple Music playlist link") }
        if (!state.isLoading && !state.isImporting && !state.link.contains("spotify", ignoreCase = true)) item(key = "preview") { TvButton("Preview link", viewModel::loadPreview) }
        if (state.isLoading) item(key = "loading") { TvLoading("Loading playlist") }
        if (state.isImporting) item(key = "importing") { TvMessage(state.progress ?: "Importing playlist…") }
        state.errorMessage?.let { message -> item(key = "error") { TvMessage(message) } }
        state.preview?.let { preview ->
            item(key = "preview_title") {
                TvHeading(preview.title)
                Text("${preview.rows.size} tracks · ${preview.source.label}", style = MaterialTheme.typography.bodyLarge)
            }
            if (!state.isImporting && !state.isLoading) item(key = "import") {
                TvButton("Import to library", { viewModel.import { saved -> onNavigate(Screen.PlaylistDetail.createRoute(saved.id)) } })
            }
            itemsIndexed(preview.rows, key = { index, row -> "preview:$index:${row.title}:${row.artist}" }) { index, row ->
                Text("${index + 1}. ${row.title} · ${row.artist}", style = MaterialTheme.typography.bodyLarge)
            }
            item(key = "clear_preview") { TvButton("Close preview", viewModel::clearPreview) }
        }
    }
}

@Composable
internal fun TvYouTubeImportScreen(onNavigate: (String) -> Unit, viewModel: YouTubePlaylistImportViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onImported: (List<com.lastwave.app.data.playlist.SavedPlaylist>) -> Unit = { saved ->
        onNavigate(saved.singleOrNull()?.id?.let(Screen.PlaylistDetail::createRoute) ?: Screen.Playlist.route)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: "Imported playlist.csv"
                val stream = context.contentResolver.openInputStream(uri)
                if (stream == null) viewModel.showError("Couldn't open this file.")
                else viewModel.importCsv(stream, name) { onImported(listOf(it)) }
            } catch (_: Exception) { viewModel.showError("Couldn't read this playlist file. Select it again.") }
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading("YouTube Music import")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(ImportTab.entries, key = { it.name }) { tab ->
                TvButton(stringResource(tab.titleRes), { viewModel.selectTab(tab) }, selected = state.selectedTab == tab)
            }
        }
        LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            state.errorMessage?.let { error -> item(key = "error") { TvMessage(error) } }
            if (state.isImporting || state.isCsvImporting) item(key = "importing") { TvMessage(state.importProgress ?: "Importing…") }
            when (state.selectedTab) {
                ImportTab.LIBRARY -> {
                    if (!state.ytConnected) item(key = "connect") { TvButton("Connect YouTube Music", { onNavigate("tv_youtube_account") }) }
                    item(key = "refresh") { TvButton("Refresh library", { viewModel.loadLibrary(true) }) }
                    item(key = "select_all") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            item { TvButton("Select all", { viewModel.selectAll(true) }) }
                            item { TvButton("Select none", { viewModel.selectAll(false) }) }
                        }
                    }
                }
                ImportTab.SEARCH -> {
                    item(key = "search_field") { TvTextField(state.query, viewModel::onQueryChange, "Find YouTube playlists", icon = Icons.Rounded.Search, action = ImeAction.Search, onDone = { viewModel.search() }) }
                    item(key = "search") { TvButton("Search", { viewModel.search() }) }
                }
                ImportTab.LINK -> {
                    item(key = "link") { TvTextField(state.directLink, viewModel::onDirectLinkChange, "YouTube Music playlist link") }
                    item(key = "open_link") { TvButton("Preview playlist", { viewModel.resolveDirectLink() }) }
                }
                ImportTab.CSV -> item(key = "file_picker") {
                    TvButton("Choose playlist file", {
                        try { picker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }
                        catch (_: android.content.ActivityNotFoundException) { viewModel.showError("A document provider is unavailable on this TV. Use a playlist link instead.") }
                    })
                }
            }
            if (state.isSearching || state.isLoadingLibrary || state.isPreviewLoading) item(key = "loading") { TvLoading("Loading playlists") }
            val playlists = when (state.selectedTab) {
                ImportTab.LIBRARY -> state.libraryPlaylists
                ImportTab.SEARCH -> state.searchResults
                else -> emptyList()
            }
            if (state.selectedPlaylistIds.isNotEmpty() && !state.isImporting) item(key = "import_selected") {
                TvButton("Import ${state.selectedPlaylistIds.size} selected playlists", { viewModel.importSelected(onImported) })
            }
            itemsIndexed(playlists, key = { index, playlist -> "playlist:$index:${playlist.id}" }) { _, playlist ->
                TvTrackRow(playlist.title, playlist.author, playlist.artworkUrl, { viewModel.loadPreview(playlist.id) }, trailing = {
                    val selected = playlist.id in state.selectedPlaylistIds
                    TvButton(if (selected) "Selected" else "Select", { viewModel.togglePlaylistSelection(playlist.id) }, selected = selected)
                })
            }
            state.previewPlaylist?.let { preview ->
                item(key = "preview_title") { TvHeading(preview.title) }
                if (!state.isImporting) item(key = "import_preview") { TvButton("Import this playlist", { viewModel.importPreview(onImported) }) }
                item(key = "dismiss_preview") { TvButton("Close preview", viewModel::dismissPreview) }
                itemsIndexed(preview.tracks, key = { index, track -> "preview:$index:${track.videoId}" }) { _, track ->
                    Text("${track.title} · ${track.artist}", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

