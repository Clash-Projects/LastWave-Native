package com.lastwave.app.ui.playlist

import com.lastwave.app.ui.theme.controlGlass
import androidx.compose.ui.graphics.Color
import com.lastwave.app.ui.common.roundedViewport
import com.lastwave.app.ui.common.elasticEdges
import com.lastwave.app.data.playlist.SavedLibraryCollections.SavedLibraryAlbum
import com.lastwave.app.data.playlist.SavedLibraryCollections.SavedLibraryArtist
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.Scaffold
import com.lastwave.app.ui.theme.rememberBackdrop
import com.lastwave.app.ui.theme.liquidGlassSource
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import androidx.compose.foundation.layout.IntrinsicSize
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

internal enum class PlaylistFilter(@androidx.annotation.StringRes val labelRes: Int) {
    ALL(R.string.pl_filter_all),
    LIKED(R.string.wave_widget_playlist_liked),
    ALBUMS(R.string.pl_filter_albums),
    ARTISTS(R.string.pl_filter_artists),
    YTMUSIC(R.string.pl_filter_ytmusic),
    SPOTIFY(R.string.pl_filter_spotify),
    IMPORTED(R.string.pl_filter_imported),
    PINNED(R.string.pl_filter_pinned);

    fun albums(items: List<SavedLibraryAlbum>, query: String) = if (this != ALBUMS) emptyList() else
        items.filter { query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) }

    fun artists(items: List<SavedLibraryArtist>, query: String) = if (this != ARTISTS) emptyList() else
        items.filter { query.isBlank() || it.name.contains(query, true) }
}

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
    val localSongsPlaylistRecord = remember(state.playlists) {
        state.playlists.firstOrNull { it.mode == LOCAL_SONGS_MODE }
    }
    val localTracksByNormUrl = remember(localSongsPlaylistRecord) {
        localSongsPlaylistRecord?.tracks
            ?.associateBy { LocalOfflineRepository.normalizeUrl(it.url) }
            .orEmpty()
    }
    val shuffleLabel = stringResource(R.string.library_shuffle_all)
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
            val glass = backdrop != null
            val searchShape = SkinCornerShape(32.dp, 6.dp, 6.dp, 32.dp)
            val shuffleShape = SkinCornerShape(6.dp, 32.dp, 32.dp, 6.dp)
            val filterEntries = PlaylistFilter.entries
            val filterColors = FilledTonalToggleButtonDefaults.filledTonalToggleButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (glass) 0.58f else 1f),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp).padding(top = 6.dp)
                    .clip(SkinCornerShape(50))
                    .then(if (glass) Modifier.controlGlass(backdrop, SkinCornerShape(50), MaterialTheme.colorScheme.surfaceContainerLow)
                        else Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow))
                    .horizontalScroll(rememberScrollState())
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                filterEntries.forEachIndexed { index, filter ->
                    val isSelected = selectedFilter == filter
                    val shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        filterEntries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    }
                    FilledTonalToggleButton(
                        checked = isSelected,
                        onCheckedChange = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            if (selectedFilter != filter) {
                                selectedFilter = filter
                                listState.requestScrollToItem(0)
                            }
                        },
                        shapes = shapes,
                        colors = filterColors,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(38.dp),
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

            // One connected search and shuffle group, with logical corners for RTL.
            Row(
                modifier = Modifier
                    .fillMaxWidth().height(IntrinsicSize.Min)
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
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
                    shape = searchShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = if (glass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = if (glass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .controlGlass(backdrop, searchShape, MaterialTheme.colorScheme.surfaceContainerHigh),
                )
                Surface(
                    onClick = { viewModel.shuffleLibrary(context.applicationContext, musicPlayer, localTracksByNormUrl) },
                    shape = shuffleShape,
                    color = if (glass) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.width(60.dp).fillMaxHeight()
                        .controlGlass(backdrop, shuffleShape, MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Shuffle, shuffleLabel)
                    }
                }
            }
        }

        val filteredAlbums = remember(savedAlbums, searchQuery, selectedFilter) {
            selectedFilter.albums(savedAlbums, searchQuery)
        }
        val filteredArtists = remember(savedArtists, searchQuery, selectedFilter) {
            selectedFilter.artists(savedArtists, searchQuery)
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
                        title = if (selectedPlaylists.isNotEmpty()) stringResource(R.string.pl_selected_count, selectedPlaylists.size) else stringResource(R.string.pl_title),
                        subtitle = if (selectedPlaylists.isNotEmpty()) {
                            stringResource(R.string.pl_select_more_hint)
                        } else if (selectedFilter == PlaylistFilter.ALBUMS || selectedFilter == PlaylistFilter.ARTISTS) {
                            stringResource(selectedFilter.labelRes) + " (" + (filteredAlbums.size + filteredArtists.size) + ")"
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
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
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
                    // Keep the page opaque between the lenses and the title pane.
                    Column(Modifier.background(MaterialTheme.colorScheme.background)) { LibraryFilters() }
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

            val filteredOfflinePlaylists = remember(offlinePlaylists, searchQuery, selectedFilter) {
                if (selectedFilter == PlaylistFilter.ALL || selectedFilter == PlaylistFilter.IMPORTED) {
                    offlinePlaylists.filter { pl ->
                        searchQuery.isBlank() || pl.name.contains(searchQuery, ignoreCase = true)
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

            val totalPlaylistCount = effectiveSpotify.size + filteredPlaylists.size + filteredOfflinePlaylists.size
            val hasHeroRow = localSongsPlaylist != null || showDownloadsCard
            val heroCardCount = (if (localSongsPlaylist != null) 1 else 0) + (if (showDownloadsCard) 1 else 0)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = if (backdrop == null) headerPadding.calculateTopPadding() else 0.dp)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            ) {
                when {
                    state.isLoading && state.playlists.isEmpty() &&
                        selectedFilter != PlaylistFilter.ALBUMS && selectedFilter != PlaylistFilter.ARTISTS -> LoadingState()
                    !hasHeroRow && filteredPlaylists.isEmpty() &&
                        effectiveSpotify.isEmpty() && filteredOfflinePlaylists.isEmpty() &&
                        filteredAlbums.isEmpty() && filteredArtists.isEmpty() -> EmptyState(
                            when {
                                searchQuery.isNotBlank() -> stringResource(R.string.search_no_results, searchQuery)
                                selectedFilter == PlaylistFilter.ALBUMS -> stringResource(R.string.pl_empty_albums)
                                selectedFilter == PlaylistFilter.ARTISTS -> stringResource(R.string.pl_empty_artists)
                                else -> stringResource(R.string.pl_empty)
                            },
                        )
                    else -> LazyColumn(
                        overscrollEffect = null,
                        state = listState,
                        contentPadding = PaddingValues(
                            top = if (backdrop != null) headerPadding.calculateTopPadding() else 0.dp,
                            bottom = FloatingNavDefaults.contentBottomPadding(),
                        ),
                        verticalArrangement = Arrangement.spacedBy(com.lastwave.app.ui.common.GroupGap),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .roundedViewport(
                                top = if (backdrop != null) headerPadding.calculateTopPadding() else 0.dp,
                                radius = 28.dp,
                            )
                            .liquidGlassSource(backdrop)
                            .elasticEdges(),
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
                                                    isThisPlaylistPlaying = playbackState.playingFrom(localSongsPlaylist.originKey, localSongsPlaylist.title, shuffleLabel),
                                                    shape = heroPillShape(
                                                        index = 0,
                                                        count = heroCardCount,
                                                        hasItemsBelow = totalPlaylistCount > 0,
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
                                                    isThisPlaylistPlaying = playbackState.playingFrom(DOWNLOAD_ORIGIN, "Downloads", shuffleLabel),
                                                    shape = heroPillShape(
                                                        index = if (localSongsPlaylist != null) 1 else 0,
                                                        count = heroCardCount,
                                                        hasItemsBelow = totalPlaylistCount > 0,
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

                        fun playlistGroupPosition(index: Int) =
                            libraryRowPosition(index, totalPlaylistCount, hasHeroRow)

                        if (effectiveSpotify.isNotEmpty()) {
                            itemsIndexed(
                                items = effectiveSpotify,
                                key = { _, pl -> "sp_${pl.id}" },
                            ) { index, pl ->
                                Box(Modifier.animateItem()) {
                                    SpotifyPlaylistCard(
                                        playlist = pl,
                                        isThisPlaylistPlaying = playbackState.playingFrom("spotify:${pl.id}", pl.name, shuffleLabel),
                                        position = playlistGroupPosition(index),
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
                            val globalIndex = effectiveSpotify.size + index
                            Box(Modifier.animateItem()) {
                                PlaylistCard(
                                    playlist = playlist,
                                    isNewest = isNewest,
                                    position = playlistGroupPosition(globalIndex),
                                    isThisPlaylistPlaying = playbackState.playingFrom(playlist.originKey, playlist.title, shuffleLabel),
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
                                val globalIndex = effectiveSpotify.size + filteredPlaylists.size + index
                                val firstTrack = offlinePl.trackUrls.firstNotNullOfOrNull {
                                    localTracksByNormUrl[LocalOfflineRepository.normalizeUrl(it)]
                                }
                                Box(Modifier.animateItem()) {
                                    OfflinePlaylistCard(
                                        playlist = offlinePl,
                                        isThisPlaylistPlaying = playbackState.playingFrom("offline:${offlinePl.id}", offlinePl.name, shuffleLabel),
                                        firstTrack = firstTrack,
                                        position = playlistGroupPosition(globalIndex),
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

                        if (filteredAlbums.isNotEmpty()) {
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

internal fun libraryRowPosition(index: Int, count: Int, hasHeroRow: Boolean): GroupPosition =
    if (hasHeroRow) com.lastwave.app.ui.common.groupPositionFor(index + 1, count + 1)
    else com.lastwave.app.ui.common.groupPositionFor(index, count)

private fun SavedPlaylist.matchesPlaylistSearch(query: String): Boolean =
    query.isBlank() ||
        title.contains(query, ignoreCase = true) ||
        tracks.any { t ->
            t.name.contains(query, ignoreCase = true) ||
                t.artist.contains(query, ignoreCase = true)
        }
