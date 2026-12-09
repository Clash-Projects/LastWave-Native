@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.local.AppLanguage
import com.lastwave.app.data.local.nativeDisplayName
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.ExternalPlaylistImportViewModel
import com.lastwave.app.ui.settings.YouTubePlaylistImportViewModel
import com.lastwave.app.ui.settings.ImportTab
import com.lastwave.app.ui.home.HomeViewModel
import com.lastwave.app.ui.home.FriendProfileTab
import com.lastwave.app.ui.home.FriendProfileViewModel
import com.lastwave.app.playback.PlayableTrack

@Composable
internal fun TvIntegrationsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val lastFmConnected by viewModel.isLastFmConnected.collectAsStateWithLifecycle()
    val hasKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val authUrl by viewModel.lastFmAuthUrl.collectAsStateWithLifecycle()
    val connecting by viewModel.lastFmConnecting.collectAsStateWithLifecycle()
    val scrobbler by viewModel.scrobbler.collectAsStateWithLifecycle()
    val discord by viewModel.discordPresenceEnabled.collectAsStateWithLifecycle()
    val spotify by viewModel.spotifyConnected.collectAsStateWithLifecycle()
    val spotifyCanvas by viewModel.spotifyCanvasEnabled.collectAsStateWithLifecycle()
    val preferSpotifyCanvas by viewModel.spotifyPreferCanvas.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf("Accounts") }
    var keysDialog by remember { mutableStateOf(false) }
    var languageDialog by remember { mutableStateOf(false) }
    var credentialKey by remember { mutableStateOf("") }
    var credentialSecret by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    fun confirm(title: String, action: () -> Unit) { confirmation = title to action }
    fun open(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: android.content.ActivityNotFoundException) { notice = "This TV has no browser. Connect through a supported browser or restore an account backup." }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportBackup(uri, BuildConfig.VERSION_NAME)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.handleRestorePicked(uri)
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.handleCsvPicked(uri)
    }
    LaunchedEffect(authUrl) { authUrl?.let(::open) }
    LifecycleResumeEffect(Unit) { viewModel.onReturnedFromBrowser(); onPauseOrDispose { } }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading("Accounts & integrations")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.focusRestorer()) {
            items(listOf("Accounts", "Scrobbling", "YouTube sync", "Backup", "Language")) { label ->
                TvButton((if (section == label) "✓ " else "") + label, { section = label })
            }
        }
        LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            state.toastMessage?.let { message -> item(key = "native_notice") { TvMessage(message); TvButton("Dismiss", viewModel::dismissToast) } }
            notice?.let { message -> item(key = "notice") { TvMessage(message); TvButton("Dismiss", { notice = null }) } }
            when (section) {
                "Accounts" -> {
                    item(key = "lastfm") {
                        TvHeading("Last.fm")
                        Text(if (lastFmConnected) "Connected as ${session.username}" else "Optional account for stats and scrobbling.", style = MaterialTheme.typography.bodyLarge)
                    }
                    if (!lastFmConnected) item(key = "connect_lastfm") { TvButton("Connect Last.fm", viewModel::beginLastFmConnect) }
                    else item(key = "disconnect_lastfm") { TvButton("Disconnect Last.fm", { confirm("Disconnect Last.fm?", viewModel::disconnectLastFm) }) }
                    item(key = "lastfm_keys") { TvButton(if (hasKey) "Change Last.fm API credentials" else "Add Last.fm API credentials", { keysDialog = true }) }
                    if (hasKey) item(key = "remove_lastfm_key") { TvButton("Remove Last.fm API credentials", { confirm("Remove Last.fm API credentials?", viewModel::clearApiKey) }) }
                    item(key = "lastfm_create") { TvButton("Create a Last.fm API key", { open("https://www.last.fm/api/account/create") }) }
                    if (authUrl != null || connecting) item(key = "pending_lastfm") {
                        TvMessage(if (connecting) "Connecting Last.fm…" else "Approve LastWave in the browser, then return here.")
                        TvButton("Cancel sign-in", viewModel::cancelLastFmConnect)
                    }
                    item(key = "youtube_account") { TvButton("YouTube Music account", { onNavigate("tv_youtube_account") }) }
                    item(key = "spotify_account") { TvButton(if (spotify) "Spotify: connected" else "Connect Spotify", { onNavigate("tv_spotify_account") }) }
                    if (spotify) {
                        item(key = "spotify_sync") { TvButton("Spotify playlist sync: ${enabled(misc.spotifyPlaylistsSyncEnabled)}", { viewModel.setSpotifyPlaylistsSyncEnabled(!misc.spotifyPlaylistsSyncEnabled) }) }
                        item(key = "spotify_canvas") { TvButton("Spotify Canvas: ${enabled(spotifyCanvas)}", { viewModel.setSpotifyCanvasEnabled(!spotifyCanvas) }) }
                        item(key = "prefer_canvas") { TvButton("Prefer Spotify Canvas: ${enabled(preferSpotifyCanvas)}", { viewModel.setSpotifyPreferCanvas(!preferSpotifyCanvas) }) }
                        item(key = "disconnect_spotify") { TvButton("Disconnect Spotify", { confirm("Disconnect Spotify?", viewModel::disconnectSpotify) }) }
                    }
                    item(key = "providers") { TvButton("Provider modules & HTTP addons", { onNavigate(Screen.ProviderModules.route) }) }
                    item(key = "discord") { TvButton("Discord Rich Presence: ${enabled(discord)}", { viewModel.setDiscordPresenceEnabled(!discord) }) }
                    item(key = "jam") { TvButton("Listen Together", { onNavigate(Screen.Jam.createRoute()) }) }
                }
                "Scrobbling" -> {
                    item(key = "master") { TvButton("Scrobbling: ${enabled(scrobbler.enabled)}", { viewModel.setScrobblerEnabled(!scrobbler.enabled) }) }
                    item(key = "now_playing") { TvButton("Submit Now Playing: ${enabled(scrobbler.submitNowPlaying)}", { viewModel.setSubmitNowPlaying(!scrobbler.submitNowPlaying) }) }
                    item(key = "threshold") {
                        TvMessage("Scrobble after ${scrobbler.scrobblePercent}% of a track")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            item { TvButton("Earlier", { viewModel.setScrobblePercent(scrobbler.scrobblePercent - 5) }) }
                            item { TvButton("Later", { viewModel.setScrobblePercent(scrobbler.scrobblePercent + 5) }) }
                        }
                    }
                    item(key = "notification_access") { TvButton("Android notification listener access", {
                        try { context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                        catch (_: android.content.ActivityNotFoundException) { notice = "Notification listener settings are unavailable on this TV." }
                    }) }
                    item(key = "listenbrainz") { TvScrobblerAccount(ExtraService.LISTENBRAINZ, viewModel) }
                    item(key = "librefm") { TvScrobblerAccount(ExtraService.LIBREFM, viewModel) }
                }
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
                    item(key = "language") { TvButton("Language: ${AppLanguage.fromTag(misc.appLanguageTag).nativeDisplayName()}", { languageDialog = true }) }
                    item(key = "home_sections") { TvButton("Home sections", { onNavigate(Screen.HomeSections.route) }) }
                    item(key = "excluded") { TvButton("Excluded songs", { onNavigate(Screen.ExcludedSongs.route) }) }
                }
            }
        }
    }
    if (keysDialog) TvPlayerDialog("Last.fm API credentials", { keysDialog = false; credentialKey = ""; credentialSecret = "" }) {
        item { TvSecretInput("API key", credentialKey, { credentialKey = it }) }
        item { TvSecretInput("API secret", credentialSecret, { credentialSecret = it }) }
        item { TvButton("Save", {
            viewModel.saveApiCredentials(credentialKey, credentialSecret)
            credentialKey = ""; credentialSecret = ""; keysDialog = false
        }) }
    }
    if (state.showSessionKeyDialog) TvPlayerDialog("Enable Last.fm scrobbling", { viewModel.dismissSessionKeyDialog(); password = "" }) {
        item { TvSecretInput("Last.fm password", password, { password = it }) }
        if (!state.sessionKeyLoading) item { TvButton("Connect", { viewModel.submitPassword(password); password = "" }) }
        state.sessionKeyError?.let { error -> item { TvMessage(error) } }
    }
    if (languageDialog) TvPlayerDialog("App language", { languageDialog = false }) {
        items(AppLanguage.SELECTABLE, key = { it.tag }) { language ->
            TvButton(language.nativeDisplayName(), { viewModel.setAppLanguage(language); languageDialog = false }, Modifier.fillMaxWidth())
        }
    }
    confirmation?.let { (title, action) -> TvPlayerDialog(title, { confirmation = null }) {
        item { TvButton("Confirm", { action(); confirmation = null }) }
    } }
    if (state.showRestoreConfirm) TvPlayerDialog("Restore ${state.pendingRestorePlaylistCount ?: 0} playlists and saved preferences?", viewModel::dismissRestoreConfirm) {
        item { TvButton("Restore", { viewModel.confirmRestore { onNavigate(Screen.MainShell.route) } }) }
    }
    if (state.showClearAllConfirm) TvPlayerDialog("Clear all LastWave app data?", viewModel::dismissClearAllConfirm) {
        item { TvMessage("This removes local app preferences, accounts and playlists.") }
        item { TvButton("Clear all data", { viewModel.confirmClearAllData { onNavigate(Screen.Login.route) } }) }
    }
}

@Composable
private fun TvSecretInput(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}

@Composable
private fun TvScrobblerAccount(service: ExtraService, viewModel: SettingsViewModel) {
    val account by (if (service == ExtraService.LISTENBRAINZ) viewModel.listenBrainzAccount else viewModel.libreFmAccount).collectAsStateWithLifecycle()
    val connections by viewModel.scrobblerConnections.collectAsStateWithLifecycle()
    val connection = connections[service]
    var open by remember { mutableStateOf(false) }
    var disconnect by remember { mutableStateOf(false) }
    var user by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading(service.displayName)
        Text(if (account.connected) "Connected as ${account.user}" else "Disconnected", style = MaterialTheme.typography.bodyLarge)
        if (connection?.busy == true) TvMessage("Connecting…")
        else TvButton(if (account.connected) "Disconnect" else "Connect", {
            if (account.connected) disconnect = true else { server = account.server; open = true }
        })
        connection?.error?.let { TvMessage(it) }
    }
    if (open) TvPlayerDialog(service.displayName, { open = false; secret = "" }) {
        if (service == ExtraService.LIBREFM) item { OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true) }
        item { TvSecretInput(if (service == ExtraService.LISTENBRAINZ) "User token" else "Password", secret, { secret = it }) }
        item { OutlinedTextField(server, { server = it }, label = { Text("Server (blank uses service default)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { TvButton("Connect", {
            if (service == ExtraService.LISTENBRAINZ) viewModel.connectListenBrainz(secret, server)
            else viewModel.connectLibreFm(user, secret, server)
            secret = ""; open = false
        }) }
    }
    if (disconnect) TvPlayerDialog("Disconnect ${service.displayName}?", { disconnect = false }) {
        item { TvButton("Disconnect", { viewModel.disconnectScrobbler(service); disconnect = false }) }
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
        Text(if (connection.isConnected) "Connected as ${connection.accountName}" else "Connect YouTube Music in Accounts first.", style = MaterialTheme.typography.bodyLarge)
        TvButton("Playlist sync: ${enabled(sync)}", { viewModel.setYtSyncEnabled(!sync) })
        TvButton("History sync: ${enabled(history)}", { viewModel.setYtHistorySyncEnabled(!history) })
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
            TvButton("${if (checked) "✓ " else ""}${playlist.title}", { viewModel.togglePlaylistSync(playlist.id, !checked) }, Modifier.fillMaxWidth())
        }
    }
    if (selectVisibility) TvPlayerDialog("Account library visibility", { selectVisibility = false }) {
        item { TvButton("Show all", { viewModel.setAllYtLibraryPlaylistsVisible(true) }) }
        item { TvButton("Hide all", { viewModel.setAllYtLibraryPlaylistsVisible(false) }) }
        items(remote, key = { it.id }) { playlist ->
            val visible = playlist.id !in hidden
            TvButton("${if (visible) "✓ " else ""}${playlist.title}", { viewModel.setYtLibraryPlaylistVisible(playlist.id, !visible) }, Modifier.fillMaxWidth())
        }
    }
    if (selectChannels) TvPlayerDialog("YouTube channel", { selectChannels = false }) {
        if (loading) item { TvMessage("Loading channels…") }
        itemsIndexed(channels, key = { index, channel -> "$index:${channel.channelId}:${channel.pageId}" }) { _, channel ->
            TvButton("${if (channel.isActive) "✓ " else ""}${channel.accountName}", { viewModel.selectYtChannel(channel); selectChannels = false }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun TvExternalImportScreen(onNavigate: (String) -> Unit, viewModel: ExternalPlaylistImportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val connected by viewModel.spotifyConnected.collectAsStateWithLifecycle()
    val playlists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val loading by viewModel.loadingUserPlaylists.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "title") { TvHeading("Import playlists") }
        item(key = "youtube") { TvButton("YouTube Music or playlist file", { onNavigate(Screen.YouTubeImport.route) }) }
        item(key = "link") { OutlinedTextField(state.link, viewModel::onLinkChange, label = { Text("Spotify or Apple Music playlist URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
        if (!state.isLoading && !state.isImporting) item(key = "preview") { TvButton("Preview link", viewModel::loadPreview) }
        if (state.isLoading) item(key = "loading") { TvMessage("Loading playlist…") }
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
        item(key = "spotify_title") { TvHeading("Spotify library") }
        if (!connected) item(key = "connect_spotify") { TvButton("Connect Spotify", { onNavigate("tv_spotify_account") }) }
        else {
            item(key = "liked_songs") { TvButton("Liked songs", viewModel::selectLikedSongs) }
            item(key = "refresh_spotify") { TvButton("Refresh playlists", viewModel::loadUserPlaylists) }
            if (loading) item(key = "spotify_loading") { TvMessage("Loading Spotify playlists…") }
            items(playlists, key = { "spotify:${it.id}" }) { playlist ->
                TvTrackRow(playlist.name, playlist.trackCount?.let { "$it tracks" }, playlist.artworkUrl, { viewModel.selectUserPlaylist(playlist) })
            }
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
                TvButton((if (state.selectedTab == tab) "✓ " else "") + stringResource(tab.titleRes), { viewModel.selectTab(tab) })
            }
        }
        LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
                    item(key = "search_field") { OutlinedTextField(state.query, viewModel::onQueryChange, modifier = Modifier.fillMaxWidth(), label = { Text("Find YouTube playlists") }, singleLine = true) }
                    item(key = "search") { TvButton("Search", { viewModel.search() }) }
                }
                ImportTab.LINK -> {
                    item(key = "link") { OutlinedTextField(state.directLink, viewModel::onDirectLinkChange, modifier = Modifier.fillMaxWidth(), label = { Text("YouTube Music playlist link") }, singleLine = true) }
                    item(key = "open_link") { TvButton("Preview playlist", { viewModel.resolveDirectLink() }) }
                }
                ImportTab.CSV -> item(key = "file_picker") {
                    TvButton("Choose playlist file", {
                        try { picker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }
                        catch (_: android.content.ActivityNotFoundException) { viewModel.showError("A document provider is unavailable on this TV. Use a playlist link instead.") }
                    })
                }
            }
            if (state.isSearching || state.isLoadingLibrary || state.isPreviewLoading) item(key = "loading") { TvMessage("Loading playlists…") }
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
                    TvButton(if (selected) "✓ Selected" else "Select", { viewModel.togglePlaylistSelection(playlist.id) })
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

@Composable
internal fun TvFriendsScreen(onNavigate: (String) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.openFriendsSheet() }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "title") { TvHeading("Friends") }
        if (!state.isLoadingFriends && state.friends.isEmpty()) item(key = "retry") { TvButton("Retry loading friends", viewModel::openFriendsSheet) }
        if (state.isLoadingFriends) item(key = "loading") { TvMessage("Loading friends…") }
        if (!state.isLoadingFriends && state.friends.isEmpty()) item(key = "empty") {
            TvMessage(state.friendsError ?: "Connect Last.fm to see your friends and their music.")
        }
        items(state.sortedFriends, key = { it.name }) { friend ->
            TvTrackRow(friend.displayName, friend.name, friend.avatarUrl, {
                onNavigate(Screen.FriendProfile.createRoute(friend.name, friend.displayName, friend.avatarUrl))
            }, trailing = { TvButton(if (friend.name in state.pinnedFriends) "Unpin" else "Pin", { viewModel.toggleFriendPinned(friend.name) }) })
        }
    }
}

@Composable
internal fun TvFriendProfileScreen(
    username: String,
    displayName: String?,
    avatarUrl: String?,
    onNavigate: (String) -> Unit,
    viewModel: FriendProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(username) { viewModel.loadFriend(username, displayName, avatarUrl) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.pollNowPlaying() }
    }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "title") { TvHeading(state.displayName) }
        item(key = "controls") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item { TvButton("Refresh", viewModel::refresh) }
                item { TvButton(if (state.isPinned) "Unpin friend" else "Pin friend", viewModel::togglePinned) }
                items(FriendProfileTab.entries, key = { it.name }) { tab -> TvButton(stringResource(tab.labelRes), { viewModel.setTab(tab) }) }
            }
        }
        if (state.isLoading || state.isRefreshing) item(key = "loading") { TvMessage("Loading profile…") }
        state.error?.let { error -> item(key = "error") { TvMessage(error, viewModel::refresh) } }
        state.stats?.let { stats -> item(key = "stats") { TvMessage("${stats.scrobbles} scrobbles · ${stats.trackCount} tracks · ${stats.artistCount} artists") } }
        state.nowPlaying?.let { track -> item(key = "now_playing") {
            TvTrackRow("Now playing · ${track.name}", track.artist, track.artworkUrl, {
                viewModel.playTrack(track)
                onNavigate("tv_player")
            })
        } }
        if (state.selectedTab == FriendProfileTab.TOP_TRACKS) item(key = "periods") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(listOf("7day" to "Past week", "1month" to "Past month", "overall" to "All time")) { (period, label) ->
                    TvButton((if (state.selectedPeriod == period) "✓ " else "") + label, { viewModel.setPeriod(period) })
                }
            }
        }
        if (state.selectedTab == FriendProfileTab.TOP_ARTISTS) {
            itemsIndexed(state.topArtists, key = { index, artist -> "$index:${artist.name}" }) { _, artist ->
                TvTrackRow(artist.name, null, artist.artworkUrl, { onNavigate(Screen.ArtistDetail.createRoute(artist.name)) })
            }
        } else {
            val tracks = if (state.selectedTab == FriendProfileTab.RECENT) state.recentTracks else when (state.selectedPeriod) {
                "7day" -> state.topTracks7Days
                "1month" -> state.topTracks30Days
                else -> state.topTracksOverall
            }
            itemsIndexed(tracks, key = { index, track -> "$index:${track.name}:${track.artist}" }) { index, track ->
                TvTrackRow(track.name, track.artist, track.artworkUrl, {
                    viewModel.playQueue(tracks, index)
                    onNavigate("tv_player")
                }, trailing = {
                    TvTrackActionsButton(PlayableTrack(track.name, track.artist, artworkUrl = track.artworkUrl, videoId = track.videoId))
                })
            }
        }
    }
}
