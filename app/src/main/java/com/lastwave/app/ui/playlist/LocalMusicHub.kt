@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.lastwave.app.ui.playlist

import com.lastwave.app.ui.common.elasticEdges
import com.lastwave.app.ui.theme.liquidGlassSource
import com.lastwave.app.ui.theme.rememberBackdrop
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import com.lastwave.app.data.localmusic.DeleteResult
import com.lastwave.app.ui.theme.headerLiquidGlass
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material.icons.rounded.QueuePlayNext
import com.lastwave.app.ui.skin.SkinCornerShape
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import com.lastwave.app.ui.common.PredictiveBackScreen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.FavoriteBorder
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import androidx.compose.material3.Button
import com.lastwave.app.ui.skin.SkinDropdownMenu as DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import com.lastwave.app.ui.theme.ThemedFilledTonalIconButton as FilledTonalIconButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.lastwave.app.ui.theme.ThemedOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lastwave.app.R
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.localmusic.LocalMusicLibrary
import com.lastwave.app.data.localmusic.LocalMusicSearch
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.common.AnimatedTopBarSurface
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.EdgeToEdgeDialogWindow
import com.lastwave.app.ui.common.ExpressiveGroupTrackRow
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.common.ExpressiveSegmentedOptionRow
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.ui.common.OverflowMenuButton
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.player.LocalBottomChromeHidden
import com.lastwave.app.ui.settings.formatBytes
import com.lastwave.app.ui.settings.formatDuration
import com.lastwave.app.ui.shell.FloatingNavDefaults
import com.lastwave.app.ui.theme.ExpressivePillShape
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@Composable
fun LocalMusicHub(
    playlist: SavedPlaylist,
    onBack: () -> Unit,
    initialOfflinePlaylistId: String? = null,
    viewModel: LocalMusicHubViewModel = hiltViewModel(),
) {
    val textContext = LocalContext.current

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val safFolders by viewModel.folders.collectAsStateWithLifecycle()
    val trackFolders by viewModel.trackFolders.collectAsStateWithLifecycle()
    val autoScanEnabled by viewModel.autoScanEnabled.collectAsStateWithLifecycle()
    val filterNonMusic by viewModel.filterNonMusicAudio.collectAsStateWithLifecycle()
    val offlineLikedUrls by viewModel.offlineLikedUrls.collectAsStateWithLifecycle()
    val offlinePlaylists by viewModel.offlinePlaylists.collectAsStateWithLifecycle()
    val storageBytes by viewModel.storageBytes.collectAsStateWithLifecycle()
    val playbackState by viewModel.musicPlayer.listPlaybackState.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable(playlist.id, initialOfflinePlaylistId) {
        mutableStateOf(if (initialOfflinePlaylistId != null) LocalHubTab.PLAYLISTS else LocalHubTab.SONGS)
    }
    val initialSort = remember { LocalSortMemory.load(context) }
    var sortMode by rememberSaveable(playlist.id) { mutableStateOf(initialSort.first) }
    var sortAscending by rememberSaveable(playlist.id) { mutableStateOf(initialSort.second) }
    var isGridView by rememberSaveable(playlist.id) { mutableStateOf(false) }
    var isSearchActive by rememberSaveable(playlist.id) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(playlist.id) { mutableStateOf("") }
    var detailRoute by remember(playlist.id, initialOfflinePlaylistId) {
        mutableStateOf<LocalDetailRoute?>(
            initialOfflinePlaylistId?.let { LocalDetailRoute.OfflinePlaylistDetail(it) },
        )
    }
    var selectedUrls by remember { mutableStateOf(emptySet<String>()) }
    var deleteUrl by rememberSaveable { mutableStateOf<String?>(null) }
    // Never batch a destructive grant. Each file gets its own named confirmation.
    var remainingDeletes by remember { mutableStateOf(emptyList<String>()) }
    fun cancelDeletes() {
        remainingDeletes = emptyList()
        deleteUrl = null
    }

    var hasAudioPermission by remember { mutableStateOf(checkAudioPermission(context)) }
    var showSourcesSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var createPlaylistSeedTracks by remember { mutableStateOf<List<GeneratedTrack>>(emptyList()) }
    var renamingPlaylist by remember { mutableStateOf<LocalOfflineRepository.OfflinePlaylist?>(null) }
    var deletingPlaylist by remember { mutableStateOf<LocalOfflineRepository.OfflinePlaylist?>(null) }
    var batchOfflinePlaylistTargetTracks by remember { mutableStateOf<List<GeneratedTrack>?>(null) }
    var menuTrack by remember { mutableStateOf<GeneratedTrack?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasAudioPermission = granted || checkAudioPermission(context)
        if (hasAudioPermission) {
            viewModel.setAutoScanEnabled(true)
            viewModel.rescan()
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.addFolder(uri)
    }

    LifecycleResumeEffect(Unit) {
        hasAudioPermission = checkAudioPermission(context)
        onPauseOrDispose {}
    }

    LaunchedEffect(importState is LocalMusicLibrary.ImportState.Finished, playlist.tracks.size) {
        viewModel.refreshStorage()
    }

    val tracksByNormUrl = remember(playlist.tracks) {
        playlist.tracks.associateBy { LocalOfflineRepository.normalizeUrl(it.url) }
    }

    val albumGroups = remember(playlist.tracks) {
        buildAlbumGroups(textContext, playlist.tracks)
    }

    val artistGroups = remember(playlist.tracks) {
        buildArtistGroups(textContext, playlist.tracks)
    }

    val folderGroups = remember(playlist.tracks, safFolders, trackFolders) {
        buildFolderGroups(textContext,
            tracks = playlist.tracks,
            safFolders = safFolders,
            trackFolders = trackFolders,
            labelResolver = viewModel::folderLabel,
        )
    }

    val offlineLikedTracks = remember(playlist.tracks, offlineLikedUrls) {
        playlist.tracks.filter { LocalOfflineRepository.normalizeUrl(it.url) in offlineLikedUrls }
    }

    val currentDetailTracks: List<GeneratedTrack> = remember(
        detailRoute,
        playlist.tracks,
        albumGroups,
        artistGroups,
        folderGroups,
        offlineLikedTracks,
        offlinePlaylists,
        tracksByNormUrl,
    ) {
        when (val route = detailRoute) {
            is LocalDetailRoute.Album -> {
                albumGroups.firstOrNull { it.key == route.key }?.tracks.orEmpty()
            }
            is LocalDetailRoute.Artist -> {
                artistGroups.firstOrNull { it.key == route.key }?.tracks.orEmpty()
            }
            is LocalDetailRoute.Folder -> {
                folderGroups.firstOrNull { it.key == route.key }?.tracks.orEmpty()
            }
            LocalDetailRoute.OfflineLikes -> offlineLikedTracks
            is LocalDetailRoute.OfflinePlaylistDetail -> {
                val target = offlinePlaylists.firstOrNull { it.id == route.playlistId }
                target?.trackUrls.orEmpty().mapNotNull { url ->
                    tracksByNormUrl[LocalOfflineRepository.normalizeUrl(url)]
                }
            }
            null -> emptyList()
        }
    }

    val sortsByAdded = sortMode == LocalSortMode.ADDED
    val addedOrder by produceState(emptyMap<String, Long>(), playlist.tracks, sortsByAdded) {
        if (sortsByAdded) value = withContext(Dispatchers.IO) { localAddedOrder(playlist.tracks) }
    }

    val search = remember(searchQuery) { LocalMusicSearch(searchQuery) }
    val activeDetailOfflinePlaylist = remember(detailRoute, offlinePlaylists) {
        val id = (detailRoute as? LocalDetailRoute.OfflinePlaylistDetail)?.playlistId ?: return@remember null
        offlinePlaylists.firstOrNull { it.id == id }
    }

    LaunchedEffect(detailRoute, activeDetailOfflinePlaylist, offlinePlaylists) {
        if (detailRoute is LocalDetailRoute.OfflinePlaylistDetail && activeDetailOfflinePlaylist == null) {
            detailRoute = null
        }
    }

    val selectionActive = selectedUrls.isNotEmpty()
    val searchVisible = isSearchActive && !selectionActive
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // The keyboard owns the bottom edge while typing: the dock and mini player step aside
    // so the bar sits right above the IME and fits even in landscape or split screen.
    val searchAboveKeyboard = searchVisible && WindowInsets.isImeVisible
    val bottomChromeHidden = LocalBottomChromeHidden.current
    DisposableEffect(searchAboveKeyboard) {
        bottomChromeHidden.value = searchAboveKeyboard
        onDispose { bottomChromeHidden.value = false }
    }

    fun openSearch() {
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        isSearchActive = true
    }

    fun closeSearch() {
        keyboard?.hide()
        focusManager.clearFocus()
        isSearchActive = false
        searchQuery = ""
    }

    fun openDetail(route: LocalDetailRoute) {
        if (isSearchActive) closeSearch()
        detailRoute = route
    }

    BackHandler(enabled = searchVisible, onBack = ::closeSearch)

    val runningImport = importState is LocalMusicLibrary.ImportState.Scanning ||
        importState is LocalMusicLibrary.ImportState.Copying

    BackHandler(enabled = selectionActive) {
        selectedUrls = emptySet()
    }

    val selectedTracks = remember(selectedUrls, playlist.tracks) {
        playlist.tracks.filter { it.url in selectedUrls }
    }

    fun toggleSelection(track: GeneratedTrack) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (searchVisible) {
            keyboard?.hide()
            focusManager.clearFocus()
        }
        selectedUrls = if (track.url in selectedUrls) {
            selectedUrls - track.url
        } else {
            selectedUrls + track.url
        }
    }

    fun requestAutoScanWithPermission() {
        if (hasAudioPermission) {
            viewModel.setAutoScanEnabled(true)
            viewModel.rescan()
        } else {
            permissionLauncher.launch(requiredAudioPermission())
        }
    }

    val selectedTitle = when (val route = detailRoute) {
        is LocalDetailRoute.Album -> route.title
        is LocalDetailRoute.Artist -> route.name
        is LocalDetailRoute.Folder -> route.title
        LocalDetailRoute.OfflineLikes -> stringResource(R.string.local_offline_likes)
        is LocalDetailRoute.OfflinePlaylistDetail -> activeDetailOfflinePlaylist?.name ?: stringResource(R.string.local_offline_playlists)
        null -> playlist.title
    }

    val sourceLabel = selectedTitle

    fun exitDetail() { detailRoute = null }

    @Composable
    fun LibraryPage(detailRoute: LocalDetailRoute?, listState: androidx.compose.foundation.lazy.LazyListState) {
    val detailTitle = if (detailRoute == null) playlist.title else selectedTitle
    val sourceLabel = detailTitle
    val displayedSongs = remember(
        addedOrder,
        playlist.tracks,
        currentDetailTracks,
        detailRoute,
        sortMode,
        sortAscending,
        search,
    ) {
        val base = if (detailRoute != null) currentDetailTracks else playlist.tracks
        val filtered = if (search.isEmpty) base else base.filter(search::matches)
        val preservePlaylistOrder = detailRoute is LocalDetailRoute.OfflinePlaylistDetail &&
            sortMode == LocalSortMode.ADDED &&
            sortAscending
        if (preservePlaylistOrder) {
            filtered
        } else if (detailRoute is LocalDetailRoute.OfflinePlaylistDetail && sortMode == LocalSortMode.ADDED && !sortAscending) {
            filtered.reversed()
        } else if (detailRoute is LocalDetailRoute.Album && sortMode == LocalSortMode.TITLE && sortAscending) {
            // Albums default nicely by disc + track number when user hasn't picked a custom sort override
            filtered.sortedWith(
                compareBy<GeneratedTrack>(
                    { it.discNumber ?: Int.MAX_VALUE },
                    { it.trackNumber ?: Int.MAX_VALUE },
                    { it.name.lowercase() },
                ),
            )
        } else {
            sortLocalTracks(filtered, sortMode, sortAscending, addedOrder)
        }
    }

    // Restored playlists can contain the same MediaStore URI more than once.
    val songKeys = remember(displayedSongs) {
        val occurrences = mutableMapOf<String, Int>()
        displayedSongs.map { song ->
            val n = occurrences[song.url] ?: 0
            occurrences[song.url] = n + 1
            "${n}_${song.url}"
        }
    }

    // Each list is only read by its own tab: typing a search refiltered and
    // resorted all three on every keystroke, two of them never shown.
    fun shows(tab: LocalHubTab) = detailRoute == null && activeTab == tab

    val filteredAlbums = remember(albumGroups, search, sortAscending, sortMode, shows(LocalHubTab.ALBUMS)) {
        if (!shows(LocalHubTab.ALBUMS)) return@remember emptyList<LocalAlbumGroup>()
        val matched = if (search.isEmpty) albumGroups else albumGroups.filter { search.matches(it.title, it.artist) }
        val sorted = when (sortMode) {
            LocalSortMode.ARTIST -> matched.sortedBy { it.artist.lowercase() }
            else -> matched.sortedBy { it.title.lowercase() }
        }
        if (sortAscending) sorted else sorted.reversed()
    }

    val filteredArtists = remember(artistGroups, search, sortAscending, shows(LocalHubTab.ARTISTS)) {
        if (!shows(LocalHubTab.ARTISTS)) return@remember emptyList<LocalArtistGroup>()
        val matched = if (search.isEmpty) artistGroups else artistGroups.filter { search.matches(it.name) }
        val sorted = matched.sortedBy { it.name.lowercase() }
        if (sortAscending) sorted else sorted.reversed()
    }

    val filteredFolders = remember(folderGroups, search, shows(LocalHubTab.FOLDERS)) {
        if (!shows(LocalHubTab.FOLDERS)) return@remember emptyList<LocalFolderGroup>()
        if (search.isEmpty) folderGroups else folderGroups.filter { search.matches(it.title, it.subtitle) }
    }

    val filteredOfflinePlaylists = remember(offlinePlaylists, search) {
        if (search.isEmpty) offlinePlaylists else offlinePlaylists.filter { search.matches(it.name) }
    }

    val showScrolledHeader by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 140
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(if (searchVisible) Modifier.imePadding() else Modifier),
    ) {
        val cover = remember(playlist.tracks, playlist.customCoverUri) {
            localHeroCover(playlist.customCoverUri, playlist.tracks)
        }
        val showCover = cover != null && detailRoute == null && search.isEmpty &&
            com.lastwave.app.ui.skin.skinDetailLayout() == com.lastwave.app.data.skin.SkinDetailLayout.DEFAULT
        if (showCover) {
            PlaylistHeroBackdrop(listState, local = true) {
                coil.compose.AsyncImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            // Subtle ambient top tint using Material primary glow
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                                MaterialTheme.colorScheme.background,
                            ),
                        ),
                    ),
            )
        }

        val bottomInset = if (searchAboveKeyboard) 0.dp else FloatingNavDefaults.contentBottomPadding()
        val bottomClearance = bottomInset + when {
            selectionActive || isSearchActive -> 84.dp
            else -> 12.dp
        }
        // Sample a sibling only. The player backdrop captures this entire screen,
        // including the actions, so sampling it here would create a RenderNode cycle.
        val backdrop = if (isLiquidGlassBackdropSupported()) {
            rememberBackdrop(MaterialTheme.colorScheme.background)
        } else null
        val indicator = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
        LazyColumn(
            overscrollEffect = null,
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                    if (showCover) com.lastwave.app.ui.skin.skinDetailHeroGap() else 64.dp,
                bottom = bottomClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
            modifier = Modifier
                .adaptiveContentWidth(maxWidth = 860.dp)
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .liquidGlassSource(backdrop).elasticEdges()
                .drawWithContent {
                    drawContent()
                    val layout = listState.layoutInfo
                    if (!listState.canScrollForward && !listState.canScrollBackward) return@drawWithContent
                    val info = layout.visibleItemsInfo.firstOrNull() ?: return@drawWithContent
                    val travel = size.height - layout.beforeContentPadding - layout.afterContentPadding
                    if (travel <= 0f) return@drawWithContent
                    val height = (travel * layout.visibleItemsInfo.size / layout.totalItemsCount.coerceAtLeast(1))
                        .coerceIn(32.dp.toPx().coerceAtMost(travel), travel)
                    val progress = if (!listState.canScrollForward) 1f else
                        ((listState.firstVisibleItemIndex + listState.firstVisibleItemScrollOffset.toFloat() / info.size.coerceAtLeast(1)) /
                            (layout.totalItemsCount - layout.visibleItemsInfo.size).coerceAtLeast(1)).coerceIn(0f, 1f)
                    val width = 3.dp.toPx()
                    drawRoundRect(indicator, androidx.compose.ui.geometry.Offset(size.width - 2 * width,
                        layout.beforeContentPadding + progress * (travel - height)),
                        androidx.compose.ui.geometry.Size(width, height), androidx.compose.ui.geometry.CornerRadius(width))
                },
        ) {
            // Leave room for results above the keyboard once the user types.
            if (search.isEmpty) item(key = "local_hero") {
                LocalHeroHeader(
                    detailRoute = detailRoute,
                    title = detailTitle,
                    tracks = if (detailRoute != null) currentDetailTracks else playlist.tracks,
                    safFolderCount = safFolders.size,
                    storageBytes = storageBytes,
                    playbackIsActiveFromSource = playbackState.isPlaying && playbackState.sourceLabel == sourceLabel,
                    onPlayAll = {
                        viewModel.playTracks(displayedSongs, startIndex = 0, sourceLabel = sourceLabel, shuffled = false)
                    },
                    onShuffleAll = {
                        val idx = displayedSongs.indices.randomOrNull() ?: 0
                        viewModel.playTracks(displayedSongs, startIndex = idx, sourceLabel = sourceLabel, shuffled = true)
                    },
                    onRenameOfflinePlaylist = activeDetailOfflinePlaylist?.let { pl ->
                        { renamingPlaylist = pl }
                    },
                    onDeleteOfflinePlaylist = activeDetailOfflinePlaylist?.let { pl ->
                        { deletingPlaylist = pl }
                    },
                )
            }

            // 2. Permission CTA (if auto-scan enabled or library empty without audio permission)
            if (detailRoute == null && !hasAudioPermission && (autoScanEnabled || playlist.tracks.isEmpty())) {
                item(key = "local_permission_banner") {
                    LocalPermissionCard(
                        onGrantPermission = { requestAutoScanWithPermission() },
                        onPickFolder = { com.lastwave.app.ui.common.launchSafely(folderPicker, null, context) },
                    )
                }
            }

            // 3. Scan / Indexing Progress or Report
            if (detailRoute == null && importState !is LocalMusicLibrary.ImportState.Idle) {
                item(key = "local_import_banner") {
                    LocalImportStatusCard(
                        state = importState,
                        onAcknowledge = viewModel::acknowledgeReport,
                    )
                }
            }

            // 5. Artist Albums Strip inside Artist Detail
            if (search.isEmpty && detailRoute is LocalDetailRoute.Artist) {
                val artistAlbums = albumGroups.filter { album ->
                    album.tracks.any { t ->
                        artistKeyOf(t) == (detailRoute as LocalDetailRoute.Artist).key
                    }
                }
                if (artistAlbums.isNotEmpty()) {
                    item(key = "artist_albums_strip") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.local_tab_albums),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                            ) {
                                items(artistAlbums, key = { it.key }) { album ->
                                    LocalSquareGridCard(
                                        title = album.title,
                                        subtitle = pluralStringCountSongs(textContext, album.tracks.size),
                                        trackName = album.tracks.firstOrNull()?.name ?: album.title,
                                        trackArtist = album.artist,
                                        artworkUrl = album.artworkUrl,
                                        badge = null,
                                        fallbackIcon = Icons.Rounded.Album,
                                        modifier = Modifier.width(136.dp),
                                        onClick = {
                                            openDetail(LocalDetailRoute.Album(album.key, album.title, album.artist))
                                        },
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }

            // 6. Main Hub Tab Pills Row
            if (detailRoute == null) {
                item(key = "local_tabs") {
                    LocalTabPillsRow(
                        activeTab = activeTab,
                        counts = mapOf(
                            LocalHubTab.SONGS to playlist.tracks.size,
                            LocalHubTab.ALBUMS to albumGroups.size,
                            LocalHubTab.ARTISTS to artistGroups.size,
                            LocalHubTab.FOLDERS to folderGroups.size,
                            LocalHubTab.PLAYLISTS to (offlinePlaylists.size + 1),
                        ),
                        onSelect = { tab ->
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            if (activeTab != tab) {
                                activeTab = tab
                                listState.requestScrollToItem(0)
                            }
                        },
                    )
                }
            }

            // 7. Sort + View Toggle Bar (for track lists & Albums/Artists)
            if (detailRoute != null || activeTab in setOf(LocalHubTab.SONGS, LocalHubTab.ALBUMS, LocalHubTab.ARTISTS)) {
                item(key = "local_sort_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                isGridView = !isGridView
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.Rounded.FormatListBulleted else Icons.Rounded.Apps,
                                contentDescription = stringResource(
                                    if (isGridView) R.string.local_view_list_cd else R.string.local_view_grid_cd,
                                ),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box {
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    showSortMenu = true
                                },
                                shape = ExpressivePillShape,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = stringResource(sortMode.labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Icon(
                                        imageVector = if (sortAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                                shape = SkinCornerShape(20.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                val availableSorts = if (detailRoute == null && activeTab != LocalHubTab.SONGS) {
                                    listOf(LocalSortMode.TITLE, LocalSortMode.ARTIST)
                                } else {
                                    LocalSortMode.entries
                                }
                                availableSorts.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(mode.labelRes)) },
                                        leadingIcon = {
                                            if (sortMode == mode) {
                                                Icon(
                                                    imageVector = if (sortAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        },
                                        onClick = {
                                            if (sortMode == mode) {
                                                sortAscending = !sortAscending
                                            } else {
                                                sortMode = mode
                                                sortAscending = true
                                            }
                                            LocalSortMemory.save(context, sortMode, sortAscending)
                                            showSortMenu = false
                                        },
                                    )
                                }
                            }
                        }

                    }
                }
            }

            // 8. Body Content
            when {
                detailRoute != null -> {
                    if (displayedSongs.isEmpty()) {
                        item(key = "detail_empty") {
                            LocalEmptyState(
                                message = if (detailRoute == LocalDetailRoute.OfflineLikes && searchQuery.isBlank()) {
                                    stringResource(R.string.local_empty_offline_likes)
                                } else if (searchQuery.isNotBlank()) {
                                    stringResource(R.string.local_empty_filtered)
                                } else {
                                    stringResource(R.string.local_empty_tracks)
                                },
                            )
                        }
                    } else if (isGridView) {
                        val rows = displayedSongs.chunked(2)
                        itemsIndexed(rows, key = { idx, _ -> "detail_grid_$idx" }) { rowIdx, pair ->
                            LocalSongGridRow(
                                tracks = pair,
                                rowOffset = rowIdx * 2,
                                allTracks = displayedSongs,
                                playbackCurrent = playbackState.current,
                                isPlaying = playbackState.isPlaying,
                                offlineLikedUrls = offlineLikedUrls,
                                selectedUrls = selectedUrls,
                                selectionActive = selectionActive,
                                onTrackClick = { index, track ->
                                    if (selectionActive) toggleSelection(track)
                                    else viewModel.playTracks(displayedSongs, index, sourceLabel)
                                },
                                onTrackLongClick = ::toggleSelection,
                                onToggleLike = viewModel::toggleOfflineLike,
                                onMenu = { menuTrack = it },
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = displayedSongs,
                            key = { index, _ -> "detail_${songKeys[index]}" },
                            contentType = { _, _ -> "local_track_row" },
                        ) { index, track ->
                            val trackPlaying = playbackState.isPlaying &&
                                playbackState.current?.title.equals(track.name, ignoreCase = true) &&
                                playbackState.current?.artist.equals(track.artist, ignoreCase = true)
                            LocalTrackListRow(
                                track = track,
                                position = groupPositionFor(index, displayedSongs.size),
                                showTrackNumber = detailRoute is LocalDetailRoute.Album,
                                isPlaying = trackPlaying,
                                isLiked = LocalOfflineRepository.normalizeUrl(track.url) in offlineLikedUrls,
                                isSelected = track.url in selectedUrls,
                                selectionActive = selectionActive,
                                onClick = {
                                    if (selectionActive) toggleSelection(track)
                                    else viewModel.playTracks(displayedSongs, index, sourceLabel)
                                },
                                onLongClick = { toggleSelection(track) },
                                onToggleLike = { viewModel.toggleOfflineLike(track) },
                                onMenu = { menuTrack = track },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }

                activeTab == LocalHubTab.SONGS -> {
                    if (displayedSongs.isEmpty()) {
                        item(key = "songs_empty") {
                            LocalEmptyState(
                                message = if (searchQuery.isNotBlank()) stringResource(R.string.local_empty_filtered)
                                else stringResource(R.string.local_empty_tracks),
                                primaryActionLabel = if (searchQuery.isBlank()) stringResource(R.string.local_choose_folder) else null,
                                onPrimaryAction = if (searchQuery.isBlank()) { { com.lastwave.app.ui.common.launchSafely(folderPicker, null, context) } } else null,
                            )
                        }
                    } else if (isGridView) {
                        val rows = displayedSongs.chunked(2)
                        itemsIndexed(rows, key = { idx, _ -> "songs_grid_$idx" }) { rowIdx, pair ->
                            LocalSongGridRow(
                                tracks = pair,
                                rowOffset = rowIdx * 2,
                                allTracks = displayedSongs,
                                playbackCurrent = playbackState.current,
                                isPlaying = playbackState.isPlaying,
                                offlineLikedUrls = offlineLikedUrls,
                                selectedUrls = selectedUrls,
                                selectionActive = selectionActive,
                                onTrackClick = { index, track ->
                                    if (selectionActive) toggleSelection(track)
                                    else viewModel.playTracks(displayedSongs, index, playlist.title)
                                },
                                onTrackLongClick = ::toggleSelection,
                                onToggleLike = viewModel::toggleOfflineLike,
                                onMenu = { menuTrack = it },
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = displayedSongs,
                            key = { index, _ -> "song_${songKeys[index]}" },
                            contentType = { _, _ -> "local_track_row" },
                        ) { index, track ->
                            val trackPlaying = playbackState.isPlaying &&
                                playbackState.current?.title.equals(track.name, ignoreCase = true) &&
                                playbackState.current?.artist.equals(track.artist, ignoreCase = true)
                            LocalTrackListRow(
                                track = track,
                                position = groupPositionFor(index, displayedSongs.size),
                                showTrackNumber = false,
                                isPlaying = trackPlaying,
                                isLiked = LocalOfflineRepository.normalizeUrl(track.url) in offlineLikedUrls,
                                isSelected = track.url in selectedUrls,
                                selectionActive = selectionActive,
                                onClick = {
                                    if (selectionActive) toggleSelection(track)
                                    else viewModel.playTracks(displayedSongs, index, playlist.title)
                                },
                                onLongClick = { toggleSelection(track) },
                                onToggleLike = { viewModel.toggleOfflineLike(track) },
                                onMenu = { menuTrack = track },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }

                activeTab == LocalHubTab.ALBUMS -> {
                    if (filteredAlbums.isEmpty()) {
                        item(key = "albums_empty") {
                            LocalEmptyState(
                                message = if (searchQuery.isNotBlank()) stringResource(R.string.local_empty_filtered)
                                else stringResource(R.string.local_empty_tracks),
                            )
                        }
                    } else if (isGridView) {
                        val rows = filteredAlbums.chunked(2)
                        itemsIndexed(rows, key = { idx, _ -> "albums_grid_$idx" }) { _, pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                pair.forEach { album ->
                                    LocalSquareGridCard(
                                        title = album.title,
                                        subtitle = textContext.getString(R.string.set_clarity_row, (album.artist).toString(), (pluralStringCountSongs(textContext, album.tracks.size)).toString()),
                                        trackName = album.tracks.firstOrNull()?.name ?: album.title,
                                        trackArtist = album.artist,
                                        artworkUrl = album.artworkUrl,
                                        badge = null,
                                        fallbackIcon = Icons.Rounded.Album,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            openDetail(LocalDetailRoute.Album(album.key, album.title, album.artist))
                                        },
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredAlbums,
                            key = { _, a -> "album_${a.key}" },
                            contentType = { _, _ -> "local_album_row" },
                        ) { index, album ->
                            val firstTrack = album.tracks.firstOrNull()
                            ExpressiveGroupTrackRow(
                                title = album.title,
                                subtitle = textContext.getString(R.string.set_clarity_row, (album.artist).toString(), (pluralStringCountSongs(textContext, album.tracks.size)).toString()),
                                position = groupPositionFor(index, filteredAlbums.size),
                                onClick = {
                                    openDetail(LocalDetailRoute.Album(album.key, album.title, album.artist))
                                },
                                leading = {
                                    ArtworkImage(
                                        name = firstTrack?.name ?: album.title,
                                        artist = album.artist,
                                        embeddedUrl = album.artworkUrl,
                                        fallbackIcon = Icons.Rounded.Album,
                                        modifier = Modifier.size(68.dp).clip(SkinCornerShape(16.dp)),
                                    )
                                },
                                trailing = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowForwardIos,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.size(15.dp),
                                    )
                                },
                            )
                        }
                    }
                }

                activeTab == LocalHubTab.ARTISTS -> {
                    if (filteredArtists.isEmpty()) {
                        item(key = "artists_empty") {
                            LocalEmptyState(
                                message = if (searchQuery.isNotBlank()) stringResource(R.string.local_empty_filtered)
                                else stringResource(R.string.local_empty_tracks),
                            )
                        }
                    } else if (isGridView) {
                        val rows = filteredArtists.chunked(2)
                        itemsIndexed(rows, key = { idx, _ -> "artists_grid_$idx" }) { _, pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                pair.forEach { artist ->
                                    LocalSquareGridCard(
                                        title = artist.name,
                                        subtitle = textContext.getString(R.string.pl_artist_album_track_count, (artist.albumCount).toString(), (pluralStringCountSongs(textContext, artist.tracks.size)).toString()),
                                        trackName = artist.tracks.firstOrNull()?.name ?: artist.name,
                                        trackArtist = artist.name,
                                        artworkUrl = artist.artworkUrl,
                                        badge = null,
                                        fallbackIcon = Icons.Rounded.Person,
                                        circularArtwork = true,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            openDetail(LocalDetailRoute.Artist(artist.key, artist.name))
                                        },
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredArtists,
                            key = { _, a -> "artist_${a.key}" },
                            contentType = { _, _ -> "local_artist_row" },
                        ) { index, artist ->
                            val firstTrack = artist.tracks.firstOrNull()
                            ExpressiveGroupTrackRow(
                                title = artist.name,
                                subtitle = textContext.getString(R.string.pl_artist_album_track_count, (artist.albumCount).toString(), (pluralStringCountSongs(textContext, artist.tracks.size)).toString()),
                                position = groupPositionFor(index, filteredArtists.size),
                                onClick = {
                                    openDetail(LocalDetailRoute.Artist(artist.key, artist.name))
                                },
                                leading = {
                                    ArtworkImage(
                                        name = firstTrack?.name ?: artist.name,
                                        artist = artist.name,
                                        embeddedUrl = artist.artworkUrl,
                                        fallbackIcon = Icons.Rounded.Person,
                                        modifier = Modifier.size(52.dp).clip(CircleShape),
                                    )
                                },
                                trailing = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowForwardIos,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.size(15.dp),
                                    )
                                },
                            )
                        }
                    }
                }

                activeTab == LocalHubTab.FOLDERS -> {
                    item(key = "folders_actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { com.lastwave.app.ui.common.launchSafely(folderPicker, null, context) },
                                enabled = !runningImport,
                                shape = ExpressivePillShape,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.local_choose_folder), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = viewModel::rescan,
                                enabled = !runningImport,
                                shape = ExpressivePillShape,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.local_rescan), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            FilledTonalIconButton(
                                onClick = { showSourcesSheet = true },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.local_manage_sources_cd), modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (filteredFolders.isEmpty()) {
                        item(key = "folders_empty") {
                            LocalEmptyState(
                                message = stringResource(if (searchQuery.isBlank()) R.string.local_no_folder else R.string.local_empty_filtered),
                                primaryActionLabel = if (searchQuery.isBlank()) stringResource(R.string.local_choose_folder) else null,
                                onPrimaryAction = if (searchQuery.isBlank()) { { com.lastwave.app.ui.common.launchSafely(folderPicker, null, context) } } else null,
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = filteredFolders,
                            key = { _, f -> "folder_${f.key}" },
                        ) { index, folder ->
                            ExpressiveGroupTrackRow(
                                title = folder.title,
                                subtitle = textContext.getString(R.string.set_clarity_row, (folder.subtitle).toString(), (pluralStringCountSongs(textContext, folder.tracks.size)).toString()),
                                position = groupPositionFor(index, filteredFolders.size),
                                onClick = {
                                    openDetail(LocalDetailRoute.Folder(folder.key, folder.title))
                                },
                                leading = {
                                    ArtworkImage(
                                        name = folder.title,
                                        artist = folder.subtitle,
                                        embeddedUrl = folder.artworkUrl,
                                        fallbackIcon = Icons.Rounded.FolderOpen,
                                        modifier = Modifier.size(68.dp).clip(SkinCornerShape(16.dp)),
                                    )
                                },
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        folder.safUri?.let { uri ->
                                            IconButton(
                                                onClick = { viewModel.forgetFolder(uri) },
                                                enabled = !runningImport,
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = stringResource(R.string.local_forget_folder),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowForwardIos,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }

                activeTab == LocalHubTab.PLAYLISTS -> {
                    item(key = "offline_likes_card") {
                        Surface(
                            onClick = { openDetail(LocalDetailRoute.OfflineLikes) },
                            shape = SkinCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = SkinCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(52.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(26.dp))
                                    }
                                }
                                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                    Text(
                                        stringResource(R.string.local_offline_likes),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        textContext.getString(R.string.set_clarity_row, (pluralStringCountSongs(textContext, offlineLikedTracks.size)).toString(), (stringResource(R.string.local_offline_likes_sub)).toString()),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowForwardIos,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    item(key = "offline_playlists_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.local_offline_playlists),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            FilledTonalButton(
                                onClick = {
                                    createPlaylistSeedTracks = emptyList()
                                    showCreatePlaylistDialog = true
                                },
                                shape = ExpressivePillShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.local_new_playlist))
                            }
                        }
                    }

                    if (filteredOfflinePlaylists.isEmpty()) {
                        item(key = "offline_playlists_empty") {
                            LocalEmptyState(
                                message = if (searchQuery.isNotBlank()) stringResource(R.string.local_empty_filtered)
                                else stringResource(R.string.local_empty_offline_playlists),
                                primaryActionLabel = if (searchQuery.isBlank()) stringResource(R.string.local_new_playlist) else null,
                                onPrimaryAction = if (searchQuery.isBlank()) {
                                    {
                                        createPlaylistSeedTracks = emptyList()
                                        showCreatePlaylistDialog = true
                                    }
                                } else null,
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = filteredOfflinePlaylists,
                            key = { _, pl -> "offline_pl_${pl.id}" },
                        ) { index, offlinePl ->
                            val firstTrack = offlinePl.trackUrls.firstNotNullOfOrNull {
                                tracksByNormUrl[LocalOfflineRepository.normalizeUrl(it)]
                            }
                            ExpressiveGroupTrackRow(
                                title = offlinePl.name,
                                subtitle = pluralStringCountSongs(textContext, offlinePl.trackUrls.size),
                                position = groupPositionFor(index, filteredOfflinePlaylists.size),
                                onClick = {
                                    openDetail(LocalDetailRoute.OfflinePlaylistDetail(offlinePl.id))
                                },
                                leading = {
                                    ArtworkImage(
                                        name = firstTrack?.name ?: offlinePl.name,
                                        artist = firstTrack?.artist ?: "",
                                        embeddedUrl = firstTrack?.artworkUrl,
                                        fallbackIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                                        modifier = Modifier.size(68.dp).clip(SkinCornerShape(16.dp)),
                                    )
                                },
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { renamingPlaylist = offlinePl }) {
                                            Icon(
                                                Icons.Rounded.Edit,
                                                contentDescription = stringResource(R.string.local_rename_playlist),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        IconButton(onClick = { deletingPlaylist = offlinePl }) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.local_delete_playlist),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        // Fixed Top Bar
        AnimatedTopBarSurface(
            color = if (showScrolledHeader || detailRoute != null) {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
            } else {
                Color.Transparent
            },
            durationMillis = ExpressiveMotion.Quick,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .adaptiveContentWidth(maxWidth = 860.dp)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        when {
                            selectionActive -> selectedUrls = emptySet()
                            isSearchActive -> closeSearch()
                            detailRoute != null -> exitDetail()
                            else -> onBack()
                        }
                    },
                ) {
                    Icon(
                        imageVector = if (selectionActive) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.pd_back_cd),
                    )
                }

                AnimatedVisibility(
                    visible = showScrolledHeader || selectionActive,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = if (selectionActive) {
                            stringResource(R.string.local_selected_count, selectedUrls.size)
                        } else {
                            detailTitle
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!showScrolledHeader && !selectionActive) {
                    Spacer(Modifier.weight(1f))
                }

                val actions = when {
                    selectionActive -> Modifier
                    backdrop != null ->
                        Modifier.headerLiquidGlass(backdrop, ExpressivePillShape)
                    else -> Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, ExpressivePillShape)
                }
                Row(modifier = actions, verticalAlignment = Alignment.CenterVertically) {
                    if (selectionActive) {
                        val visibleUrls = displayedSongs.map(GeneratedTrack::url).toSet()
                        TextButton(
                            onClick = {
                                selectedUrls = if (selectedUrls.containsAll(visibleUrls) && visibleUrls.isNotEmpty()) {
                                    emptySet()
                                } else {
                                    visibleUrls
                                }
                            },
                        ) {
                            Text(stringResource(R.string.local_select_all_cd))
                        }
                    } else {
                        IconButton(
                            onClick = { if (isSearchActive) closeSearch() else openSearch() },
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = stringResource(if (isSearchActive) R.string.local_search_close_cd else R.string.pd_search_cd),
                                tint = if (isSearchActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (detailRoute == null) {
                            IconButton(onClick = { showSourcesSheet = true }) {
                                Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.local_manage_sources_cd))
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = searchVisible,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).adaptiveContentWidth(maxWidth = 640.dp)
                .padding(start = 16.dp, end = 16.dp, bottom = bottomInset + 8.dp),
        ) {
            LocalSearchBar(
                query = searchQuery,
                onQueryChange = {
                    searchQuery = it
                    if (it.isNotBlank()) listState.requestScrollToItem(0)
                },
                onClose = ::closeSearch,
            )
        }

        // Multi-Select Floating Action Bar
        AnimatedVisibility(
            visible = selectionActive,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = FloatingNavDefaults.contentBottomPadding() + 8.dp),
        ) {
            Surface(
                shape = SkinCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 6.dp,
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth().adaptiveContentWidth(maxWidth = 640.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LocalSelectionActionChip(
                        icon = Icons.Rounded.QueuePlayNext,
                        label = stringResource(R.string.local_play_next),
                        onClick = {
                            viewModel.playNext(selectedTracks)
                            Toast.makeText(context, textContext.getString(R.string.pl_value_queued_next, (selectedTracks.size).toString()), Toast.LENGTH_SHORT).show()
                            selectedUrls = emptySet()
                        },
                    )
                    LocalSelectionActionChip(
                        icon = Icons.Rounded.Favorite,
                        label = stringResource(R.string.local_like_offline),
                        onClick = {
                            viewModel.setAllOfflineLiked(selectedTracks, true)
                            selectedUrls = emptySet()
                        },
                    )
                    LocalSelectionActionChip(
                        icon = Icons.Rounded.PlaylistAdd,
                        label = stringResource(R.string.local_tab_playlists),
                        onClick = { batchOfflinePlaylistTargetTracks = selectedTracks },
                    )
                    LocalSelectionActionChip(
                        icon = Icons.Rounded.DeleteOutline,
                        label = stringResource(
                            if (detailRoute is LocalDetailRoute.OfflinePlaylistDetail || detailRoute == LocalDetailRoute.OfflineLikes)
                                R.string.local_remove_from_library else R.string.common_delete
                        ),
                        danger = true,
                        onClick = {
                            val activePlId = (detailRoute as? LocalDetailRoute.OfflinePlaylistDetail)?.playlistId
                            if (activePlId != null) {
                                selectedTracks.forEach { t ->
                                    viewModel.removeTrackFromOfflinePlaylist(activePlId, t.url)
                                }
                            } else if (detailRoute == LocalDetailRoute.OfflineLikes) {
                                viewModel.setAllOfflineLiked(selectedTracks, false)
                            } else {
                                deleteUrl = selectedTracks.firstOrNull()?.url
                                remainingDeletes = selectedTracks.drop(1).map { it.url }
                            }
                            selectedUrls = emptySet()
                        },
                    )
                }
            }
        }
    }
    }

    PredictiveBackScreen(
        enabled = !selectionActive && !isSearchActive && detailRoute != null,
        backgroundColor = Color.Transparent,
        cardBackgroundColor = MaterialTheme.colorScheme.background,
        resetKey = detailRoute,
        preview = { LibraryPage(null, rememberLazyListState()) },
        onBack = ::exitDetail,
    ) {
        LibraryPage(detailRoute, listState)
    }

    var pendingWrite by rememberSaveable { mutableStateOf<String?>(null) }
    val requestWrite = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingWrite?.let { viewModel.confirmedDelete(it) } else cancelDeletes()
        pendingWrite = null
    }
    val requestDelete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        val approved = it.resultCode == android.app.Activity.RESULT_OK
        if (!approved) cancelDeletes()
        viewModel.consentResult(approved)
    }
    LaunchedEffect(viewModel) {
        viewModel.deletes.collect { event ->
            when (event) {
                is DeleteResult.Request -> try {
                    requestDelete.launch(androidx.activity.result.IntentSenderRequest.Builder(event.sender).build())
                } catch (_: android.content.ActivityNotFoundException) {
                    cancelDeletes()
                    viewModel.consentResult(false)
                    android.widget.Toast.makeText(context, R.string.local_delete_failed, android.widget.Toast.LENGTH_LONG).show()
                }
                is DeleteResult.Deleted -> {
                    deleteUrl = remainingDeletes.firstOrNull()
                    remainingDeletes = remainingDeletes.drop(1)
                    if (deleteUrl == null) android.widget.Toast.makeText(context, R.string.local_deleted, android.widget.Toast.LENGTH_SHORT).show()
                }
                DeleteResult.Failed -> {
                    cancelDeletes()
                    android.widget.Toast.makeText(context, R.string.local_delete_failed, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    deleteUrl?.let { url ->
        playlist.tracks.firstOrNull { it.url == url }?.let { song ->
            AlertDialog(
                onDismissRequest = ::cancelDeletes,
                title = { Text(stringResource(R.string.common_delete)) },
                text = { Text(stringResource(R.string.local_delete_confirm, song.name + " — " + song.artist + "\n" + url)) },
                confirmButton = {
                    TextButton(onClick = {
                        deleteUrl = null
                        if (android.os.Build.VERSION.SDK_INT <= 28) {
                            pendingWrite = url
                            requestWrite.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else viewModel.confirmedDelete(url)
                    }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = ::cancelDeletes) { Text(stringResource(android.R.string.cancel)) }
                },
            )
        }
    }

    // Track Context Menu Sheet
    menuTrack?.let { track ->
        val activePlId = (detailRoute as? LocalDetailRoute.OfflinePlaylistDetail)?.playlistId
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.name, track.artist, track.url),
            capabilities = TrackMenuCapabilities(showDeleteScrobble = false),
            playableTrack = track.toPlayableTrack(),
            playbackSourceLabel = sourceLabel,
            onDismiss = { menuTrack = null },
            deleteLocalFile = activePlId == null && detailRoute != LocalDetailRoute.OfflineLikes,
            onRemoveFromPlaylist = when {
                activePlId != null -> {
                    { viewModel.removeTrackFromOfflinePlaylist(activePlId, track.url) }
                }
                detailRoute == LocalDetailRoute.OfflineLikes -> {
                    { viewModel.setAllOfflineLiked(listOf(track), false) }
                }
                else -> {
                    { deleteUrl = track.url }
                }
            },
        )
    }

    // Folders & Auto-Scan Settings Bottom Sheet
    if (showSourcesSheet) {
        LocalSourcesBottomSheet(
            autoScanEnabled = autoScanEnabled,
            filterNonMusic = filterNonMusic,
            hasPermission = hasAudioPermission,
            runningImport = runningImport,
            safFolders = safFolders,
            storageBytes = storageBytes,
            folderLabel = viewModel::folderLabel,
            onDismiss = { showSourcesSheet = false },
            onToggleAutoScan = { wantOn ->
                if (wantOn && !hasAudioPermission) {
                    permissionLauncher.launch(requiredAudioPermission())
                } else {
                    viewModel.setAutoScanEnabled(wantOn)
                    if (wantOn) viewModel.rescan()
                }
            },
            onToggleFilterNonMusic = viewModel::setFilterNonMusicAudio,
            onPickFolder = { com.lastwave.app.ui.common.launchSafely(folderPicker, null, context) },
            onRescan = viewModel::rescan,
            onForgetFolder = viewModel::forgetFolder,
        )
    }

    // Batch Add to Offline Playlist Bottom Sheet
    batchOfflinePlaylistTargetTracks?.let { tracksToAdd ->
        BatchOfflinePlaylistSheet(
            tracks = tracksToAdd,
            playlists = offlinePlaylists,
            onDismiss = { batchOfflinePlaylistTargetTracks = null },
            onPickPlaylist = { playlistId ->
                viewModel.addTracksToOfflinePlaylist(playlistId, tracksToAdd)
                Toast.makeText(context, textContext.getString(R.string.pl_added_value_tracks, (tracksToAdd.size).toString()), Toast.LENGTH_SHORT).show()
                batchOfflinePlaylistTargetTracks = null
                selectedUrls = emptySet()
            },
            onRequestCreateNew = {
                createPlaylistSeedTracks = tracksToAdd
                batchOfflinePlaylistTargetTracks = null
                showCreatePlaylistDialog = true
            },
        )
    }

    // Create Offline Playlist Dialog
    if (showCreatePlaylistDialog) {
        var nameInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                showCreatePlaylistDialog = false
                createPlaylistSeedTracks = emptyList()
            },
            title = { Text(stringResource(R.string.local_new_playlist)) },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text(stringResource(R.string.local_playlist_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = nameInput.isNotBlank(),
                    onClick = {
                        viewModel.createOfflinePlaylist(nameInput.trim(), createPlaylistSeedTracks)
                        showCreatePlaylistDialog = false
                        createPlaylistSeedTracks = emptyList()
                        selectedUrls = emptySet()
                    },
                ) {
                    Text(stringResource(R.string.common_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreatePlaylistDialog = false
                        createPlaylistSeedTracks = emptyList()
                    },
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    // Rename Offline Playlist Dialog
    renamingPlaylist?.let { target ->
        var nameInput by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renamingPlaylist = null },
            title = { Text(stringResource(R.string.local_rename_playlist)) },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text(stringResource(R.string.local_playlist_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = nameInput.isNotBlank(),
                    onClick = {
                        viewModel.renameOfflinePlaylist(target.id, nameInput.trim())
                        renamingPlaylist = null
                    },
                ) {
                    Text(stringResource(R.string.common_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingPlaylist = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    // Delete Offline Playlist Confirmation
    deletingPlaylist?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingPlaylist = null },
            title = { Text(stringResource(R.string.local_delete_playlist)) },
            text = { Text(stringResource(R.string.local_delete_playlist_confirm, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteOfflinePlaylist(target.id)
                        if ((detailRoute as? LocalDetailRoute.OfflinePlaylistDetail)?.playlistId == target.id) {
                            detailRoute = null
                        }
                        deletingPlaylist = null
                    },
                ) {
                    Text(stringResource(R.string.local_delete_playlist), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPlaylist = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun LocalSearchBar(query: String, onQueryChange: (String) -> Unit, onClose: () -> Unit) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    Surface(shape = SkinCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.local_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.pd_clear_search_cd))
                        }
                    }
                },
                singleLine = true,
                shape = SkinCornerShape(20.dp),
                modifier = Modifier.weight(1f).focusRequester(focusRequester),
            )
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.local_search_close_cd))
            }
        }
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }
}

// Only already-indexed covers. Never ask an online artwork resolver about private filenames.
internal fun localHeroCover(custom: String?, tracks: List<GeneratedTrack>): String? =
    (sequenceOf(custom) + tracks.asSequence().map { it.artworkUrl }).filterNotNull().firstOrNull {
        it.startsWith("content://") || it.startsWith("file://") || it.startsWith("/")
    }
