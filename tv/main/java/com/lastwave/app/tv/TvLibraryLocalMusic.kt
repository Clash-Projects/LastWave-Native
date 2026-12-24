@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.playlist.LocalMusicHubViewModel
import com.lastwave.app.ui.playlist.LocalSortMemory
import com.lastwave.app.ui.playlist.LocalSortMode
import com.lastwave.app.ui.playlist.PlaylistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class TvLocalGroup(val id: String, val title: String, val tracks: List<GeneratedTrack>)

/** What the list shows for one [tab] and, once a group is open, one [groupId]: [groups] if there are any, else [songs]. Play always plays [songs]. */
internal class TvLocalView(val tab: String, val groupId: String?, val groups: List<TvLocalGroup>?, val group: TvLocalGroup?, val songs: List<GeneratedTrack>)

/** Grouping, filtering and sorting. A library can hold thousands of songs, so this never runs on the main thread. */
internal fun tvLocalView(
    tracks: List<GeneratedTrack>,
    tab: String,
    groupId: String?,
    folderNames: Map<String, String>,
    trackFolders: Map<String, String>,
    liked: Set<String>,
    playlists: List<LocalOfflineRepository.OfflinePlaylist>,
    sort: LocalSortMode,
    ascending: Boolean,
    query: String,
): TvLocalView {
    val groups = when (tab) {
        "Albums" -> tracks.groupBy { "${it.albumArtist ?: it.artist}\u0000${it.album.orEmpty()}" }.map { (id, songs) ->
            TvLocalGroup(id, "${songs.first().album?.takeIf(String::isNotBlank) ?: "Unknown album"} · ${songs.first().albumArtist ?: songs.first().artist}",
                songs.sortedWith(compareBy({ it.discNumber ?: Int.MAX_VALUE }, { it.trackNumber ?: Int.MAX_VALUE }, { it.name.lowercase() })))
        }
        "Artists" -> tracks.groupBy { it.albumArtist ?: it.artist }.map { (artist, songs) -> TvLocalGroup(artist, artist.ifBlank { "Unknown artist" }, songs) }
        "Folders" -> {
            val grouped = tracks.groupBy { trackFolders[it.url] ?: it.url.substringBeforeLast('/', "Device music") }.toMutableMap()
            folderNames.keys.forEach { grouped.putIfAbsent(it, emptyList()) }
            grouped.map { (id, songs) -> TvLocalGroup(id, folderNames[id] ?: id.substringAfterLast('/'), songs) }
        }
        "Playlists" -> {
            val byUrl = tracks.associateBy { LocalOfflineRepository.normalizeUrl(it.url) }
            playlists.map { playlist -> TvLocalGroup(playlist.id, playlist.name,
                playlist.trackUrls.mapNotNull { byUrl[LocalOfflineRepository.normalizeUrl(it)] }) }
        }
        else -> null
    }
    val group = groups?.firstOrNull { it.id == groupId }
    val source = group?.tracks ?: if (tab == "Liked") tracks.filter { LocalOfflineRepository.normalizeUrl(it.url) in liked } else tracks
    val filtered = source.filter { query.isBlank() || it.name.contains(query, true) || it.artist.contains(query, true) || it.album.orEmpty().contains(query, true) }
    val sorted = if (tab == "Albums" && group != null && sort == LocalSortMode.TITLE && ascending) filtered else when (sort) {
        LocalSortMode.TITLE -> filtered.sortedWith(compareBy({ it.name.lowercase() }, { it.artist.lowercase() }))
        LocalSortMode.ARTIST -> filtered.sortedWith(compareBy({ it.artist.lowercase() }, { it.name.lowercase() }))
        LocalSortMode.ALBUM -> filtered.sortedWith(compareBy({ it.album.orEmpty().lowercase() }, { it.discNumber ?: Int.MAX_VALUE }, { it.trackNumber ?: Int.MAX_VALUE }))
        LocalSortMode.TRACK_NUMBER -> filtered.sortedWith(compareBy({ it.discNumber ?: Int.MAX_VALUE }, { it.trackNumber ?: Int.MAX_VALUE }, { it.name.lowercase() }))
        LocalSortMode.DURATION -> filtered.sortedBy { it.durationMs ?: 0L }
        LocalSortMode.ADDED -> filtered
        LocalSortMode.FORMAT -> filtered.sortedWith(compareBy({ it.url.substringAfterLast('.', "").lowercase() }, { it.name.lowercase() }))
    }
    val shown = if (group == null) groups?.filter { query.isBlank() || it.title.contains(query, true) } else null
    return TvLocalView(tab, groupId, shown, group, if (ascending) sorted else sorted.reversed())
}

@Composable
fun TvLocalMusicScreen(
    onNavigate: (String) -> Unit,
    viewModel: LocalMusicHubViewModel = hiltViewModel(),
    library: PlaylistViewModel = hiltViewModel(),
) {
    val state by library.uiState.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val trackFolders by viewModel.trackFolders.collectAsStateWithLifecycle()
    val offlineLikes by viewModel.offlineLikedUrls.collectAsStateWithLifecycle()
    val offlinePlaylists by viewModel.offlinePlaylists.collectAsStateWithLifecycle()
    val autoScan by viewModel.autoScanEnabled.collectAsStateWithLifecycle()
    val filterNonMusic by viewModel.filterNonMusicAudio.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val initialSort = remember { LocalSortMemory.load(context) }
    var sort by rememberSaveable { mutableStateOf(initialSort.first) }
    var ascending by rememberSaveable { mutableStateOf(initialSort.second) }
    var tab by rememberSaveable { mutableStateOf("Songs") }
    var query by rememberSaveable { mutableStateOf("") }
    var groupId by rememberSaveable { mutableStateOf<String?>(null) }
    var selection by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var playlistDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var rename by remember { mutableStateOf(false) }
    var removeConfirm by remember { mutableStateOf(false) }
    var playlistDelete by remember { mutableStateOf(false) }
    var addSelection by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) { viewModel.setAutoScanEnabled(true); viewModel.rescan() }
    }
    LifecycleResumeEffect(Unit) { library.load(); onPauseOrDispose { } }
    val tracks = state.playlists.firstOrNull { it.mode == LOCAL_SONGS_MODE }?.tracks.orEmpty()
    val folderNames = remember(folders) { folders.associate { it.toString() to viewModel.folderLabel(it) } }
    val current by produceState<TvLocalView?>(null, tracks, tab, groupId, folderNames, trackFolders, offlineLikes, offlinePlaylists, sort, ascending, query) {
        value = withContext(Dispatchers.Default) {
            tvLocalView(tracks, tab, groupId, folderNames, trackFolders, offlineLikes, offlinePlaylists, sort, ascending, query)
        }
    }
    // The list on screen stays until the next one is ready.
    val view = current
    val ready = view != null && view.tab == tab && view.groupId == groupId && !state.isLoading
    val group = view?.group
    val displayed = view?.songs.orEmpty()
    val currentOffline = offlinePlaylists.firstOrNull { it.id == groupId }
    val groupList = rememberLazyListState()
    val songList = rememberLazyListState()
    // Opening a group goes to its first song, and leaving it goes back to that group.
    val target = remember { FocusRequester() }
    var targetIndex by remember { mutableIntStateOf(-1) }
    var openedIndex by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(view, ready) {
        if (targetIndex < 0 || !ready) return@LaunchedEffect
        for (frame in 1..10) {
            withFrameNanos { }
            if (target.requestFocus()) break
        }
        targetIndex = -1
    }
    var held by remember { mutableStateOf<GeneratedTrack?>(null) }
    var songOptions by remember { mutableStateOf<GeneratedTrack?>(null) }
    fun select(track: GeneratedTrack) {
        selection = if (track.url in selection) selection - track.url else selection + track.url
    }
    val selectedTracks = remember(tracks, selection) { if (selection.isEmpty()) emptyList() else selection.toHashSet().let { urls -> tracks.filter { it.url in urls } } }
    fun closeGroup() { targetIndex = openedIndex; groupId = null }
    // In the side menu, Back belongs to the menu.
    BackHandler((groupId != null || selection.isNotEmpty()) && !LocalTvMenu.current.inUse) {
        if (selection.isNotEmpty()) selection = emptyList() else closeGroup()
    }
    fun play(index: Int, shuffle: Boolean = false) {
        viewModel.playTracks(displayed, index, group?.title ?: "Device music", shuffle)
        if (displayed.isNotEmpty()) onNavigate("tv_player")
    }
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(), if (group == null) groupList else songList,
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "header", contentType = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TvHeading(group?.title ?: "Device music")
                TvTextField(query, { query = it }, "Search device music", icon = Icons.Rounded.Search)
                TvButtonRow {
                    if (groupId != null) item { TvButton("All ${tab.lowercase()}", { closeGroup() }) }
                    items(listOf("Songs", "Albums", "Artists", "Folders", "Playlists", "Liked")) { value ->
                        TvButton(value, { tab = value; groupId = null; selection = emptyList() }, selected = tab == value)
                    }
                }
                TvButtonRow {
                    item { TvButton("Play", { play(0) }) }
                    item { TvButton("Shuffle", { play(0, true) }) }
                    item { TvButton(if (autoScan) "Auto scan: on" else "Auto scan: off", {
                        if (autoScan || viewModel.hasAudioPermission()) viewModel.setAutoScanEnabled(!autoScan)
                        else permission.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
                    }) }
                    item { TvButton(if (filterNonMusic) "Non-music: hidden" else "Non-music: shown", { viewModel.setFilterNonMusicAudio(!filterNonMusic) }) }
                    item { TvButton("New offline playlist", { rename = false; playlistName = ""; playlistDialog = true }) }
                    if (currentOffline != null) {
                        item { TvButton("Rename playlist", { rename = true; playlistName = currentOffline.name; playlistDialog = true }) }
                        item { TvButton("Delete playlist", { playlistDelete = true }) }
                    }
                }
                TvButtonRow {
                    items(LocalSortMode.entries, key = { it.name }) { mode ->
                        TvButton(mode.name.tvLabel(), {
                            sort = mode; LocalSortMemory.save(context, sort, ascending)
                        }, selected = sort == mode)
                    }
                    item { TvButton(if (ascending) "Ascending" else "Descending", {
                        ascending = !ascending; LocalSortMemory.save(context, sort, ascending)
                    }) }
                }
                if (permissionDenied) TvMessage("Audio permission was denied. You can still add folders with the file picker.")
                if (selection.isNotEmpty()) TvButtonRow {
                    item { TvButton("Clear ${selection.size} selected", { selection = emptyList() }) }
                    item { TvButton("Play next", { viewModel.playNext(selectedTracks); selection = emptyList() }) }
                    item { TvButton("Add to queue", { viewModel.addToQueue(selectedTracks); selection = emptyList() }) }
                    item { TvButton("Like selected", { viewModel.setAllOfflineLiked(selectedTracks, true); selection = emptyList() }) }
                    item { TvButton("Add to playlist", { addSelection = true }) }
                    item { TvButton("Remove selected", { removeConfirm = true }) }
                }
            }
        }
        if (tab == "Folders" && groupId == null) item(key = "folders") { TvLocalFoldersPanel() }
        if (view == null || (state.isLoading && tracks.isEmpty())) item(key = "loading") { TvLoading("Loading device music") }
        if (importState is com.lastwave.app.data.localmusic.LocalMusicLibrary.ImportState.Finished) item(key = "finished") {
            TvMessage("Device music scan finished.")
            TvButton("Dismiss", { viewModel.acknowledgeReport(); library.load() })
        }
        val groups = view?.groups
        if (groups != null) {
            if (groups.isEmpty() && ready) item(key = "empty_groups") {
                TvEmptyPage(Icons.Rounded.LibraryMusic, if (query.isBlank()) "No ${tab.lowercase()} yet" else "Nothing found for “${query.trim()}”")
            }
            itemsIndexed(groups, key = { index, _ -> index }, contentType = { _, _ -> "group" }) { index, item ->
                TvTrackRow(item.title, tvSongs(item.tracks.size), item.tracks.firstOrNull()?.artworkUrl, {
                    openedIndex = index
                    targetIndex = 0
                    songList.requestScrollToItem(0)
                    groupId = item.id
                }, if (index == targetIndex) Modifier.focusRequester(target) else Modifier)
            }
        } else {
            if (displayed.isEmpty() && ready) item(key = "empty") {
                if (query.isNotBlank()) TvEmptyPage(Icons.Rounded.Search, "Nothing found for “${query.trim()}”")
                else TvEmptyPage(Icons.Rounded.LibraryMusic, "No songs here", detail = "Add a music folder under Folders, or turn on Auto scan.")
            }
            // Songs are known by their place: after one is removed or the order changes, the focus stays where it is.
            itemsIndexed(displayed, key = { index, _ -> index }, contentType = { _, _ -> "track" }) { index, track ->
                val liked = LocalOfflineRepository.normalizeUrl(track.url) in offlineLikes
                TvTrackRow(track.name, "${track.artist}${if (liked) " · Liked" else ""}${if (track.url in selection) " · Selected" else ""}", track.artworkUrl,
                    { if (selection.isEmpty()) play(index) else select(track) }, if (index == targetIndex) Modifier.focusRequester(target) else Modifier,
                    track = remember(track) { track.toPlayableTrack() }, playing = track.url in selection, onHold = { held = track })
            }
        }
    }
    held?.let { track ->
        val liked = LocalOfflineRepository.normalizeUrl(track.url) in offlineLikes
        val wide = Modifier.fillMaxWidth()
        TvPlayerDialog(track.name, { held = null }) {
            item { TvButton(if (track.url in selection) "Unselect" else "Select", { select(track); held = null }, wide, Icons.Rounded.CheckCircle) }
            item { TvButton(if (liked) "Unlike" else "Like", { viewModel.toggleOfflineLike(track); held = null }, wide, Icons.Rounded.Favorite) }
            item { TvButton("Song options", { songOptions = track; held = null }, wide, Icons.Rounded.MoreHoriz) }
        }
    }
    songOptions?.let { track -> TvTrackActions(track.toPlayableTrack(), { songOptions = null }) }
    if (playlistDialog) TvPlayerDialog(if (rename) "Rename offline playlist" else "New offline playlist", { playlistDialog = false }) {
        item { TvTextField(playlistName, { playlistName = it }, "Playlist name") }
        if (playlistName.isNotBlank()) item { TvButton("Save", {
            if (rename && currentOffline != null) viewModel.renameOfflinePlaylist(currentOffline.id, playlistName)
            else viewModel.createOfflinePlaylist(playlistName, selectedTracks)
            playlistDialog = false
        }) }
    }
    if (addSelection) TvPlayerDialog("Add selected songs", { addSelection = false }) {
        if (offlinePlaylists.isEmpty()) item { TvMessage("Create an offline playlist first.") }
        items(offlinePlaylists, key = { it.id }) { playlist ->
            TvButton(playlist.name, { viewModel.addTracksToOfflinePlaylist(playlist.id, selectedTracks); addSelection = false; selection = emptyList() })
        }
    }
    if (playlistDelete && currentOffline != null) TvPlayerDialog("Delete ${currentOffline.name}?", { playlistDelete = false }) {
        item { TvButton("Delete playlist", { viewModel.deleteOfflinePlaylist(currentOffline.id); playlistDelete = false; groupId = null }) }
    }
    if (removeConfirm) TvPlayerDialog("Remove ${selection.size} songs from ${if (currentOffline == null) "library" else "playlist"}?", { removeConfirm = false }) {
        item { TvButton("Remove", {
            if (currentOffline != null) selectedTracks.forEach { viewModel.removeTrackFromOfflinePlaylist(currentOffline.id, it.url) }
            else viewModel.removeTracksFromLibrary(selectedTracks)
            removeConfirm = false; selection = emptyList()
        }) }
    }
}

private fun tvSongs(count: Int): String = if (count == 1) "1 song" else "$count songs"
