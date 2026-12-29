package com.lastwave.app.ui.playlist

import androidx.compose.material3.Scaffold
import com.lastwave.app.ui.theme.rememberBackdrop
import com.lastwave.app.ui.theme.liquidGlassSource
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCornerShape
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import com.lastwave.app.ui.skin.SkinDropdownMenu as DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.lastwave.app.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistImportManager
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.ui.common.PlaylistCover
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.shell.FloatingNavDefaults
import com.lastwave.app.ui.theme.ExpressivePillShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Faithful port of playlist.js's saved-playlists screen (§4): card list
 * backed by Room via PlaylistViewModel, expand/collapse with lazy track
 * rendering, export bottom sheet (CSV/M3U) and delete — plus the shared track context
 * menu (§1.7) with Copy + Delete Scrobble enabled (this screen's full
 * capability set, matching the original's playlist.js menu exactly).
 */

private enum class PlaylistFilter(@androidx.annotation.StringRes val labelRes: Int) {
    ALL(R.string.pl_filter_all),
    LIKED(R.string.wave_widget_playlist_liked),
    ALBUMS(R.string.pl_filter_albums),
    ARTISTS(R.string.pl_filter_artists),
    GENERATED(R.string.pl_filter_generated),
    YTMUSIC(R.string.pl_filter_ytmusic),
    SPOTIFY(R.string.pl_filter_spotify),
    IMPORTED(R.string.pl_filter_imported),
    PINNED(R.string.pl_filter_pinned),
}

private val GENERATED_MODES = setOf(
    "discover", "generate", "recommendations", "mix", "top", "recent",
    "similar-tracks", "similar-artists", "tag", "never-heard", "library", "radio"
)

@Composable
@ReadOnlyComposable
private fun heroPillShape(
    index: Int,
    count: Int,
    hasItemsBelow: Boolean,
): RoundedCornerShape {
    val outer = 24.dp
    val inner = 6.dp
    if (count == 1) {
        return SkinCornerShape(
            topStart = outer,
            topEnd = outer,
            bottomStart = if (hasItemsBelow) inner else outer,
            bottomEnd = if (hasItemsBelow) inner else outer,
        )
    }
    return SkinCornerShape(
        topStart = if (index == 0) outer else inner,
        topEnd = if (index == count - 1) outer else inner,
        bottomStart = if (index == 0 && !hasItemsBelow) outer else inner,
        bottomEnd = if (index == count - 1 && !hasItemsBelow) outer else inner,
    )
}

@Composable
@ReadOnlyComposable
private fun connectedShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 24.dp
    val inner = 6.dp
    return SkinCornerShape(
        topStart = if (index == 0) outer else inner,
        bottomStart = if (index == 0) outer else inner,
        topEnd = if (index == count - 1) outer else inner,
        bottomEnd = if (index == count - 1) outer else inner,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistScreen(
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenDownloads: () -> Unit,
    onOpenFeedPlaylist: (String) -> Unit = {},
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val textContext = LocalContext.current

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val offlinePlaylists by viewModel.offlinePlaylists.collectAsStateWithLifecycle()
    val savedAlbums by viewModel.savedAlbums.collectAsStateWithLifecycle()
    val savedArtists by viewModel.savedArtists.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val musicPlayer = com.lastwave.app.ui.player.LocalMusicPlayer.current
    val playbackState by musicPlayer.listPlaybackState.collectAsStateWithLifecycle()
    val addToPlaylist = com.lastwave.app.ui.player.LocalAddToPlaylist.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(PlaylistFilter.ALL) }
    val listState = rememberLazyListState()
    var coverEditorPlaylistId by remember { mutableStateOf<Long?>(null) }
    var coverPickerPlaylistId by remember { mutableStateOf<Long?>(null) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val playlistId = coverPickerPlaylistId
        if (uri != null && playlistId != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.setCustomCover(playlistId, uri.toString())
        }
        coverPickerPlaylistId = null
    }
    // M3U8 export goes through the system document picker so the user picks
    // where the file lands; prepareM3u8Export supplies the suggested name.
    val m3u8ExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        viewModel.completeM3u8Export(uri)
    }

    // Re-reads from Room whenever this tab regains visibility — this is how
    // a playlist just saved elsewhere shows up here without polling.
    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose { }
    }

    var menuTarget by remember { mutableStateOf<Pair<Long, GeneratedTrack>?>(null) }
    var selectedPlaylists by remember { mutableStateOf(setOf<Long>()) }
    var showMultipleDeleteConfirm by remember { mutableStateOf(false) }
    var renamingOfflinePlaylist by remember { mutableStateOf<LocalOfflineRepository.OfflinePlaylist?>(null) }
    var deletingOfflinePlaylist by remember { mutableStateOf<LocalOfflineRepository.OfflinePlaylist?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        val backdrop = if (isLiquidGlassBackdropSupported()) rememberBackdrop(MaterialTheme.colorScheme.background) else null
        @Composable
        fun LibraryFilters() {
            val filterEntries = PlaylistFilter.entries
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 6.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                filterEntries.forEach { filter ->
                    val isSelected = selectedFilter == filter
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            if (selectedFilter != filter) {
                                selectedFilter = filter
                                listState.requestScrollToItem(0)
                            }
                        },
                        shape = SkinCornerShape(50),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.height(34.dp),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(filter.labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Search bar matching Downloads tab design
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            textContext.getString(R.string.pl_search_playlists),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = textContext.getString(R.string.wave_widget_search), modifier = Modifier.size(20.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = textContext.getString(R.string.search_clear_cd), modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = SkinCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp),
                )
                FilledTonalIconButton(
                    onClick = { viewModel.shuffleLibrary(context.applicationContext, musicPlayer) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Rounded.Shuffle, stringResource(R.string.library_shuffle_all))
                }
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize().adaptiveContentWidth(maxWidth = 860.dp).align(Alignment.TopCenter),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = {
                Column {
                    var sortMenuExpanded by remember { mutableStateOf(false) }
                    ExpressiveHeader(
                        backdrop = backdrop,
                        bottomContent = if (backdrop != null) { { LibraryFilters() } } else null,
                        title = if (selectedPlaylists.isNotEmpty()) stringResource(R.string.pl_selected_count, selectedPlaylists.size) else stringResource(R.string.pl_title),
                        subtitle = if (selectedPlaylists.isNotEmpty()) {
                            stringResource(R.string.pl_select_more_hint)
                        } else {
                            val totalPlaylistsCount = state.playlists.size +
                                (if (state.isSpotifySyncEnabled) state.spotifyPlaylists.size else 0) +
                                offlinePlaylists.size
                            // A playlist whose remote count is still unknown adds 0 rather than hiding the whole total.
                            val totalTracks = state.playlists.sumOf { it.remoteTrackCount ?: it.tracks.size } +
                                (if (state.isSpotifySyncEnabled) state.spotifyPlaylists.sumOf { it.trackCount ?: 0 } else 0) +
                                offlinePlaylists.sumOf { it.trackUrls.size }
                            stringResource(R.string.pl_count_tracks, totalPlaylistsCount, totalTracks)
                        },
                        actions = {
                            if (selectedPlaylists.isNotEmpty()) {
                                IconButton(
                                    onClick = { showMultipleDeleteConfirm = true },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.pl_delete_selected_cd), tint = MaterialTheme.colorScheme.error)
                                }
                                IconButton(
                                    onClick = { selectedPlaylists = setOf() },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.pl_clear_selection_cd))
                                }
                            } else {
                                IconButton(
                                    onClick = viewModel::openCreateDialog,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.pl_create_cd))
                                }
                                Box {
                                    Surface(
                                        onClick = { sortMenuExpanded = true },
                                        shape = SkinCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        tonalElevation = 1.dp,
                                        modifier = Modifier.heightIn(min = 34.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = stringResource(R.string.pl_sort_cd),
                                                modifier = Modifier.size(15.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                stringResource(R.string.pl_sort_label),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = sortMenuExpanded,
                                        onDismissRequest = { sortMenuExpanded = false },
                                        shape = SkinCornerShape(22.dp),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        tonalElevation = 4.dp,
                                        shadowElevation = 10.dp,
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    ) {
                                        val sortOptions = listOf(
                                            PlaylistSortMode.DATE_DESC to R.string.pl_sort_newest,
                                            PlaylistSortMode.DATE_ASC to R.string.pl_sort_oldest,
                                            PlaylistSortMode.NAME to R.string.pl_sort_name,
                                            PlaylistSortMode.TRACK_COUNT to R.string.pl_sort_track_count,
                                        )
                                        sortOptions.forEach { (mode, labelRes) ->
                                            val selected = state.sortMode == mode
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = stringResource(labelRes),
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    )
                                                },
                                                trailingIcon = if (selected) {
                                                    {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                } else null,
                                                onClick = {
                                                    viewModel.setSortMode(mode)
                                                    sortMenuExpanded = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        },
                    )
                    if (backdrop == null) LibraryFilters()
                }
            },
        ) { headerPadding ->
            val localSongsPlaylist = remember(state.playlists, searchQuery, selectedFilter) {
                if (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.IMPORTED) {
                    state.playlists.firstOrNull {
                        it.mode == LOCAL_SONGS_MODE && it.matchesPlaylistSearch(searchQuery)
                    }
                } else null
            }

            val filteredPlaylists = remember(state.playlists, searchQuery, selectedFilter) {
                state.playlists
                    .filter { it.mode != LOCAL_SONGS_MODE }
                    .filter { pl ->
                        when (selectedFilter) {
                            PlaylistFilter.ALL -> true
                            PlaylistFilter.LIKED -> pl.mode == LIKED_SONGS_MODE || pl.title.equals(textContext.getString(R.string.spotify_liked_songs_title), ignoreCase = true) || pl.remotePlaylistId?.let(PlaylistImportManager::isYtLikedId) == true || pl.remotePlaylistId == "LM"
                            PlaylistFilter.ALBUMS, PlaylistFilter.ARTISTS -> false
                            PlaylistFilter.GENERATED -> pl.mode in GENERATED_MODES || pl.discoverSignature != null
                            PlaylistFilter.YTMUSIC -> pl.isYouTubeOnly || pl.remotePlaylistId != null
                            PlaylistFilter.SPOTIFY -> false
                            PlaylistFilter.IMPORTED -> pl.mode == "imported" || pl.mode == "custom"
                            PlaylistFilter.PINNED -> pl.isPinned
                        }
                    }
                    .filter { it.matchesPlaylistSearch(searchQuery) }
            }

            val filteredSpotifyPlaylists = remember(state.spotifyPlaylists, searchQuery, selectedFilter) {
                if (selectedFilter != PlaylistFilter.ALL && selectedFilter != PlaylistFilter.SPOTIFY && selectedFilter != PlaylistFilter.LIKED) {
                    emptyList()
                } else if (selectedFilter == PlaylistFilter.LIKED) {
                    state.spotifyPlaylists.filter { it.id == "liked" && (searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true)) }
                } else if (searchQuery.isBlank()) {
                    state.spotifyPlaylists
                } else {
                    state.spotifyPlaylists.filter {
                        it.name.contains(searchQuery, ignoreCase = true)
                    }
                }
            }

            val localSongsPlaylistRecord = remember(state.playlists) {
                state.playlists.firstOrNull { it.mode == LOCAL_SONGS_MODE }
            }
            val localTracksByNormUrl = remember(localSongsPlaylistRecord) {
                localSongsPlaylistRecord?.tracks
                    ?.associateBy { LocalOfflineRepository.normalizeUrl(it.url) }
                    .orEmpty()
            }
            val filteredOfflinePlaylists = remember(offlinePlaylists, searchQuery, selectedFilter) {
                if (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.IMPORTED) {
                    offlinePlaylists.filter { pl ->
                        searchQuery.isBlank() || pl.name.contains(searchQuery, ignoreCase = true)
                    }
                } else emptyList()
            }

            val filteredAlbums = remember(savedAlbums, searchQuery, selectedFilter) {
                if (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.ALBUMS) {
                    savedAlbums.filter { album ->
                        searchQuery.isBlank() ||
                            album.title.contains(searchQuery, ignoreCase = true) ||
                            album.artist.contains(searchQuery, ignoreCase = true)
                    }
                } else emptyList()
            }

            val filteredArtists = remember(savedArtists, searchQuery, selectedFilter) {
                if (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.ARTISTS) {
                    savedArtists.filter { artist ->
                        searchQuery.isBlank() || artist.name.contains(searchQuery, ignoreCase = true)
                    }
                } else emptyList()
            }

            val effectiveSpotify = if (state.isSpotifySyncEnabled) filteredSpotifyPlaylists else emptyList()
            val downloadedCount by viewModel.downloadedCount.collectAsStateWithLifecycle()
            // Downloads lives here now (it left the Home/Stats headers): always
            // shown, except while a search for something else is typed.
            val showDownloadsCard = (searchQuery.isBlank() ||
                "downloads".contains(searchQuery.trim(), ignoreCase = true)) &&
                (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.IMPORTED)

            val hasHeroRow = localSongsPlaylist != null || showDownloadsCard
            val heroCardCount = (if (localSongsPlaylist != null) 1 else 0) + (if (showDownloadsCard) 1 else 0)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = if (backdrop == null) headerPadding.calculateTopPadding() else 0.dp)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .liquidGlassSource(backdrop),
            ) {
                when {
                    state.isLoading && state.playlists.isEmpty() -> LoadingState()
                    !hasHeroRow && filteredPlaylists.isEmpty() &&
                        effectiveSpotify.isEmpty() && filteredOfflinePlaylists.isEmpty() &&
                        filteredAlbums.isEmpty() && filteredArtists.isEmpty() -> EmptyState()
                    else -> LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            top = if (backdrop != null) headerPadding.calculateTopPadding() else 0.dp,
                            bottom = FloatingNavDefaults.contentBottomPadding(),
                        ),
                        verticalArrangement = Arrangement.spacedBy(com.lastwave.app.ui.common.GroupGap),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            // A rounded rect, not a path: Skia GL masks every row in software under a path clip.
                            .clip(SkinCornerShape(topStart = 28.dp, topEnd = 28.dp)),
                    ) {
                        if (hasHeroRow) {
                            item(key = "heroes_side_by_side", contentType = "heroes_side_by_side") {
                                Box(modifier = Modifier.animateItem()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (localSongsPlaylist != null) {
                                            Box(Modifier.weight(1f)) {
                                                LocalSongsHeroCard(
                                                    playlist = localSongsPlaylist,
                                                    isPlaying = playbackState.isPlaying,
                                                    playbackSource = playbackState.sourceLabel,
                                                    shape = heroPillShape(
                                                        index = 0,
                                                        count = heroCardCount,
                                                        hasItemsBelow = false,
                                                    ),
                                                    onClick = { onOpenPlaylist(localSongsPlaylist.id) },
                                                    onPlay = {
                                                        musicPlayer.playQueue(
                                                            localSongsPlaylist.tracks.map(GeneratedTrack::toPlayableTrack),
                                                            startIndex = 0,
                                                            sourceLabel = localSongsPlaylist.title,
                                                            enableRadioContinuation = false,
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                        if (showDownloadsCard) {
                                            Box(Modifier.weight(1f)) {
                                                DownloadsHeroCard(
                                                    downloadedCount = downloadedCount,
                                                    shape = heroPillShape(
                                                        index = if (localSongsPlaylist != null) 1 else 0,
                                                        count = heroCardCount,
                                                        hasItemsBelow = false,
                                                    ),
                                                    onClick = onOpenDownloads,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (state.justSavedBannerVisible) {
                            item(key = "banner") {
                                LaunchedEffect(state.justSavedBannerVisible) {
                                    kotlinx.coroutines.delay(3000)
                                    viewModel.dismissJustSavedBanner()
                                }
                                Surface(
                                    shape = SkinCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        textContext.getString(R.string.pl_playlist_saved),
                                        modifier = Modifier.padding(14.dp),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }

                        val playlistsSectionSize = effectiveSpotify.size + filteredPlaylists.size + filteredOfflinePlaylists.size
                        val nonEmptySections = (if (playlistsSectionSize > 0) 1 else 0) +
                            (if (filteredAlbums.isNotEmpty()) 1 else 0) +
                            (if (filteredArtists.isNotEmpty()) 1 else 0)
                        val showSectionHeaders = selectedFilter == PlaylistFilter.ALL && (nonEmptySections > 1 || hasHeroRow)

                        if (playlistsSectionSize > 0) {
                            if (showSectionHeaders) {
                                item(key = "header_playlists", contentType = "section_header") {
                                    LibrarySectionHeader(
                                        title = stringResource(R.string.pl_section_playlists),
                                        count = playlistsSectionSize,
                                        topPadding = if (hasHeroRow) 12.dp else 4.dp,
                                    )
                                }
                            }

                            if (effectiveSpotify.isNotEmpty()) {
                                itemsIndexed(
                                    items = effectiveSpotify,
                                    key = { _, pl -> "sp_${pl.id}" },
                                ) { index, pl ->
                                    Box(Modifier.animateItem()) {
                                        SpotifyPlaylistCard(
                                            playlist = pl,
                                            position = com.lastwave.app.ui.common.groupPositionFor(index, playlistsSectionSize),
                                            onClick = {
                                                val routeId = if (pl.id == "liked") "sp_liked" else "sp_${pl.id}"
                                                onOpenFeedPlaylist(routeId)
                                            },
                                        )
                                    }
                                }
                            }

                            itemsIndexed(
                                items = filteredPlaylists,
                                key = { _, playlist -> "pl_${playlist.id}_${playlist.remotePlaylistId ?: "local"}" },
                            ) { index, playlist ->
                                val isNewest = playlist.id == state.newestId
                                val sectionIndex = effectiveSpotify.size + index
                                Box(Modifier.animateItem()) {
                                    PlaylistCard(
                                        playlist = playlist,
                                        isNewest = isNewest,
                                        position = com.lastwave.app.ui.common.groupPositionFor(sectionIndex, playlistsSectionSize),
                                        currentTrack = playbackState.current,
                                        isPlaying = playbackState.isPlaying,
                                        playbackSource = playbackState.sourceLabel,
                                        onClick = {
                                            if (selectedPlaylists.isNotEmpty()) {
                                                selectedPlaylists = if (selectedPlaylists.contains(playlist.id)) selectedPlaylists - playlist.id else selectedPlaylists + playlist.id
                                            } else {
                                                onOpenPlaylist(playlist.id)
                                            }
                                        },
                                        onExport = { viewModel.openExportSheet(playlist.id) },
                                        onRename = { viewModel.requestRename(playlist.id) },
                                        onEditCover = { coverEditorPlaylistId = playlist.id },
                                        onTogglePin = { viewModel.togglePinned(playlist.id) },
                                        onDownload = { viewModel.downloadPlaylist(playlist.id) },
                                        onDelete = { viewModel.requestDelete(playlist.id) },
                                        onMakeLocal = { viewModel.makeLocal(playlist.id) },
                                        onPlay = {
                                            musicPlayer.playQueue(
                                                playlist.tracks.map(GeneratedTrack::toPlayableTrack),
                                                startIndex = 0,
                                                sourceLabel = playlist.title,
                                            )
                                        },
                                        isSelected = selectedPlaylists.contains(playlist.id),
                                        onLongClick = {
                                            selectedPlaylists = if (selectedPlaylists.contains(playlist.id)) selectedPlaylists - playlist.id else selectedPlaylists + playlist.id
                                        },
                                    )
                                }
                            }

                            if (filteredOfflinePlaylists.isNotEmpty()) {
                                itemsIndexed(
                                    items = filteredOfflinePlaylists,
                                    key = { _, pl -> "offline_pl_${pl.id}" },
                                ) { index, offlinePl ->
                                    val sectionIndex = effectiveSpotify.size + filteredPlaylists.size + index
                                    val firstTrack = offlinePl.trackUrls.firstNotNullOfOrNull {
                                        localTracksByNormUrl[LocalOfflineRepository.normalizeUrl(it)]
                                    }
                                    Box(Modifier.animateItem()) {
                                        OfflinePlaylistCard(
                                            playlist = offlinePl,
                                            firstTrack = firstTrack,
                                            position = com.lastwave.app.ui.common.groupPositionFor(sectionIndex, playlistsSectionSize),
                                            onClick = {
                                                localSongsPlaylistRecord?.id?.let { localId ->
                                                    viewModel.openOfflinePlaylist(localId, offlinePl.id)
                                                }
                                            },
                                            onRename = { renamingOfflinePlaylist = offlinePl },
                                            onDelete = { deletingOfflinePlaylist = offlinePl },
                                        )
                                    }
                                }
                            }
                        }

                        if (filteredAlbums.isNotEmpty()) {
                            if (showSectionHeaders) {
                                item(key = "header_albums", contentType = "section_header") {
                                    LibrarySectionHeader(
                                        title = stringResource(R.string.pl_filter_albums),
                                        count = filteredAlbums.size,
                                        topPadding = 12.dp,
                                    )
                                }
                            }
                            itemsIndexed(
                                items = filteredAlbums,
                                key = { _, album -> "saved_album_${album.id}" },
                            ) { index, album ->
                                Box(Modifier.animateItem()) {
                                    SavedAlbumCard(
                                        album = album,
                                        position = com.lastwave.app.ui.common.groupPositionFor(index, filteredAlbums.size),
                                        onClick = { viewModel.openSavedAlbum(album) },
                                        onRemove = { viewModel.removeSavedAlbum(album) },
                                    )
                                }
                            }
                        }

                        if (filteredArtists.isNotEmpty()) {
                            if (showSectionHeaders) {
                                item(key = "header_artists", contentType = "section_header") {
                                    LibrarySectionHeader(
                                        title = stringResource(R.string.pl_filter_artists),
                                        count = filteredArtists.size,
                                        topPadding = 12.dp,
                                    )
                                }
                            }
                            itemsIndexed(
                                items = filteredArtists,
                                key = { _, artist -> "saved_artist_${artist.id}" },
                            ) { index, artist ->
                                Box(Modifier.animateItem()) {
                                    SavedArtistCard(
                                        artist = artist,
                                        position = com.lastwave.app.ui.common.groupPositionFor(index, filteredArtists.size),
                                        onClick = { viewModel.openSavedArtist(artist) },
                                        onUnfollow = { viewModel.removeSavedArtist(artist) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showMultipleDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showMultipleDeleteConfirm = false },
                title = { Text(stringResource(R.string.pl_delete_multi_title)) },
                text = { Text(stringResource(R.string.pl_delete_multi_text, selectedPlaylists.size)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.deleteMultiple(selectedPlaylists)
                            selectedPlaylists = setOf()
                            showMultipleDeleteConfirm = false
                        }
                    ) {
                        Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showMultipleDeleteConfirm = false }) { Text(stringResource(R.string.common_cancel)) }
                },
            )
        }

        state.toastMessage?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(3000)
                viewModel.dismissToast()
            }
            Surface(
                shape = ExpressivePillShape,
                color = MaterialTheme.colorScheme.inverseSurface,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = FloatingNavDefaults.contentBottomPadding() + 12.dp),
            ) {
                Text(msg, color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }

    // ── Export bottom sheet (§4.6) ──
    state.exportSheetForPlaylistId?.let { id ->
        ExportBottomSheet(
            onDismiss = viewModel::dismissExportSheet,
            onSaveCsv = { viewModel.exportSave(id, ExportFormat.CSV) },
            onSaveM3u = { viewModel.exportSave(id, ExportFormat.M3U) },
            onShareCsv = { viewModel.exportShare(id, ExportFormat.CSV) },
            onShareM3u = { viewModel.exportShare(id, ExportFormat.M3U) },
            onSaveM3u8 = {
                viewModel.prepareM3u8Export(id)?.let { filename ->
                    if (!com.lastwave.app.ui.common.launchSafely(m3u8ExportLauncher, filename, context)) {
                        viewModel.cancelPendingM3u8Export()
                    }
                }
            },
            onShareM3u8 = { viewModel.exportShare(id, ExportFormat.M3U8) },
        )
    }

    // ── Delete confirm dialog ──
    if (state.deleteConfirmForPlaylistId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteConfirm,
            title = { Text(stringResource(R.string.pl_delete_single_title)) },
            text = { Text(stringResource(R.string.pl_delete_undone)) },
            confirmButton = { TextButton(onClick = viewModel::confirmDelete) { Text(stringResource(R.string.common_delete)) } },
            dismissButton = { TextButton(onClick = viewModel::dismissDeleteConfirm) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    // ── Delete-scrobble authorization-required dialog ──
    if (state.createDialogVisible) {
        var title by remember(state.createDialogVisible) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = viewModel::dismissCreateDialog,
            title = { Text(stringResource(R.string.pl_create_title)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.pl_name_label)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.createCustomPlaylist(title) }, enabled = title.isNotBlank()) { Text(stringResource(R.string.common_create)) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissCreateDialog) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    state.renamePlaylistId?.let { playlistId ->
        val playlist = state.playlists.firstOrNull { it.id == playlistId }
        var title by remember(playlistId) { mutableStateOf(playlist?.title.orEmpty()) }
        AlertDialog(
            onDismissRequest = viewModel::dismissRename,
            title = { Text(stringResource(R.string.pl_rename_title)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.pl_name_label)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.renamePlaylist(title) }, enabled = title.isNotBlank()) { Text(stringResource(R.string.common_rename)) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissRename) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    coverEditorPlaylistId?.let { playlistId ->
        state.playlists.firstOrNull { it.id == playlistId }?.let { playlist ->
            AlertDialog(
                onDismissRequest = { coverEditorPlaylistId = null },
                title = { Text(stringResource(R.string.pl_cover_title)) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PlaylistCover(playlist = playlist, modifier = Modifier.size(132.dp), cornerRadius = 26.dp)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            if (playlist.customCoverUri.isNullOrBlank()) {
                                stringResource(R.string.pl_cover_auto_desc)
                            } else {
                                stringResource(R.string.pl_cover_custom_desc)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            coverPickerPlaylistId = playlist.id
                            coverEditorPlaylistId = null
                            com.lastwave.app.ui.common.launchSafely(coverPicker, arrayOf("image/*"), context)
                        },
                    ) {
                        Text(if (playlist.customCoverUri.isNullOrBlank()) stringResource(R.string.pl_choose_image) else stringResource(R.string.pl_change_image))
                    }
                },
                dismissButton = {
                    Row {
                        if (!playlist.customCoverUri.isNullOrBlank()) {
                            TextButton(
                                onClick = {
                                    viewModel.setCustomCover(playlist.id, null)
                                    coverEditorPlaylistId = null
                                },
                            ) { Text(stringResource(R.string.pl_use_automatic)) }
                        }
                        TextButton(onClick = { coverEditorPlaylistId = null }) { Text(stringResource(R.string.common_done)) }
                    }
                },
            )
        }
    }

    if (state.deleteScrobbleAuthRequired) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteScrobbleAuthRequired,
            title = { Text(stringResource(R.string.pl_scrobble_auth_title)) },
            text = { Text(stringResource(R.string.pl_scrobble_auth_text)) },
            confirmButton = { TextButton(onClick = viewModel::dismissDeleteScrobbleAuthRequired) { Text(stringResource(R.string.pl_scrobble_auth_ok)) } },
        )
    }

    renamingOfflinePlaylist?.let { target ->
        var title by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renamingOfflinePlaylist = null },
            title = { Text(stringResource(R.string.local_rename_playlist)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.pl_name_label)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameOfflinePlaylist(target.id, title)
                        renamingOfflinePlaylist = null
                    },
                    enabled = title.isNotBlank(),
                ) { Text(stringResource(R.string.common_rename)) }
            },
            dismissButton = {
                TextButton(onClick = { renamingOfflinePlaylist = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    deletingOfflinePlaylist?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingOfflinePlaylist = null },
            title = { Text(stringResource(R.string.local_delete_playlist)) },
            text = { Text(stringResource(R.string.pl_delete_undone)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteOfflinePlaylist(target.id)
                        deletingOfflinePlaylist = null
                    },
                ) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingOfflinePlaylist = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    // ── Shared track context menu (§1.7) ──
    menuTarget?.let { (playlistId, track) ->
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.name, track.artist, track.url),
            capabilities = TrackMenuCapabilities(showDeleteScrobble = true),
            playbackSourceLabel = state.playlists.firstOrNull { it.id == playlistId }?.title ?: "Playlists",
            onDismiss = { menuTarget = null },
            onDeleteScrobble = { name, artist -> viewModel.deleteScrobble(name, artist) },
            onRefreshArtwork = { viewModel.refreshArtwork(track.name, track.artist) },
        )
    }
}

@Composable
private fun LibrarySectionHeader(
    title: String,
    count: Int,
    topPadding: androidx.compose.ui.unit.Dp,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = topPadding, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        )
    }
}

private fun SavedPlaylist.matchesPlaylistSearch(query: String): Boolean =
    query.isBlank() ||
        title.contains(query, ignoreCase = true) ||
        tracks.any { t ->
            t.name.contains(query, ignoreCase = true) ||
                t.artist.contains(query, ignoreCase = true)
        }
