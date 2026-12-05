package com.lastwave.app.ui.playlist

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.generate.isLocalFile
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.common.ExpressiveGroupTrackRow
import com.lastwave.app.ui.common.OverflowMenuButton
import com.lastwave.app.ui.common.PlaylistCover
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.TrackMiniTrayData
import com.lastwave.app.ui.common.TrackMiniTraySheet
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.shell.FloatingNavDefaults
import com.lastwave.app.ui.theme.ArtworkShape
import com.lastwave.app.ui.theme.ExpressivePillShape
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

enum class PlaylistTrackSort(val labelRes: Int) {
    CUSTOM(com.lastwave.app.R.string.pd_sort_custom),
    DATE_ADDED(com.lastwave.app.R.string.pd_sort_date),
    NAME(com.lastwave.app.R.string.pd_sort_name),
    ARTIST(com.lastwave.app.R.string.pd_sort_artist),
    PLAY_TIME(com.lastwave.app.R.string.pd_sort_playtime),
}

/**
 * Remembers each playlist's last track sort (key = playlist id), so leaving
 * and reopening a playlist keeps e.g. "Date added ↓" instead of resetting to
 * Custom order. Plain SharedPreferences: tiny, synchronous, read once per open.
 */
internal object PlaylistSortMemory {
    private const val PREFS = "playlist_track_sort"

    fun load(context: android.content.Context, playlistId: Long): Pair<PlaylistTrackSort, Boolean> {
        val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val raw = prefs.getString(playlistId.toString(), null)
            ?: return PlaylistTrackSort.CUSTOM to true
        val sort = PlaylistTrackSort.entries.firstOrNull { it.name == raw.substringBefore(':') }
            ?: return PlaylistTrackSort.CUSTOM to true
        return sort to (raw.substringAfter(':', "asc") != "desc")
    }

    fun save(context: android.content.Context, playlistId: Long, sort: PlaylistTrackSort, ascending: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
        val serialized = "${sort.name}:${if (ascending) "asc" else "desc"}"
        prefs.putString(playlistId.toString(), serialized)
        prefs.apply()
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    onBack: () -> Unit,
    onOpenPlaylist: ((Long) -> Unit)? = null,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val musicPlayer = com.lastwave.app.ui.player.LocalMusicPlayer.current
    val playbackState by musicPlayer.listPlaybackState.collectAsStateWithLifecycle()

    LaunchedEffect(playlistId) {
        viewModel.loadDetail(playlistId)
    }

    LaunchedEffect(state.toastMessage) {
        state.toastMessage?.let { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            viewModel.dismissToast()
        }
    }

    val currentFound = state.detailPlaylist?.takeIf { it.id == playlistId }
        ?: state.playlists.firstOrNull { it.id == playlistId }
    var cachedPlaylist by remember(playlistId) {
        mutableStateOf(currentFound)
    }
    LaunchedEffect(currentFound) {
        if (currentFound != null) cachedPlaylist = currentFound
    }
    val playlist = currentFound ?: cachedPlaylist

    if (playlist == null) {
        if (state.isDetailLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ExpressiveLoadingIndicator(message = stringResource(com.lastwave.app.R.string.pd_loading))
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        stringResource(com.lastwave.app.R.string.pd_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    androidx.compose.material3.Button(onClick = onBack) {
                        Text(stringResource(com.lastwave.app.R.string.pd_back_cd))
                    }
                }
            }
        }
        return
    }

    if (state.isDetailLoading && playlist.tracks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ExpressiveLoadingIndicator(message = stringResource(com.lastwave.app.R.string.pd_loading))
        }
        return
    }

    if (playlist.mode == LOCAL_SONGS_MODE) {
        LocalMusicHub(
            playlist = playlist,
            onBack = onBack,
        )
        return
    }

    val currentSourceLabel = playlist.title

    val isThisPlaylistPlaying = playbackState.isPlaying &&
        playbackState.sourceLabel == playlist.title

    var coverEditorOpen by remember { mutableStateOf(false) }
    var coverPickerPending by remember { mutableStateOf(false) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.setCustomCover(playlistId, uri.toString())
        }
        coverPickerPending = false
    }

    var menuTarget by remember { mutableStateOf<Pair<Int, GeneratedTrack>?>(null) }
    var miniTrayTarget by remember { mutableStateOf<TrackMiniTrayData?>(null) }
    var overflowMenuOpen by remember { mutableStateOf(false) }
    val syncedPlaylistIds by viewModel.syncedPlaylistIds.collectAsStateWithLifecycle()
    var sortMenuOpen by remember { mutableStateOf(false) }
    val savedSort = remember(playlistId) { PlaylistSortMemory.load(context, playlistId) }
    var currentSort by remember(playlistId) { mutableStateOf(savedSort.first) }
    var sortAscending by remember(playlistId) { mutableStateOf(savedSort.second) }
    var isReorderLocked by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(false) }
    // Display keys of the rows picked for a move; null when not selecting.
    var selectedKeys by remember(playlistId) { mutableStateOf<Set<String>?>(null) }
    var moveDialogOpen by remember { mutableStateOf(false) }
    val canMoveTracks = !playlist.isYouTubeOnly && playlist.mode != LOCAL_SONGS_MODE
    androidx.activity.compose.BackHandler(enabled = selectedKeys != null) { selectedKeys = null }

    val isLikedPlaylist = playlist.mode == LIKED_SONGS_MODE ||
        playlist.title.equals(localizationContext.getString(com.lastwave.app.R.string.spotify_liked_songs_title), ignoreCase = true) ||
        playlist.remotePlaylistId?.let(com.lastwave.app.data.playlist.PlaylistImportManager::isYtLikedId) == true
    val displayTrackIndices = remember(playlist.tracks, playlist.remotePlaylistId, playlist.mode, currentSort, sortAscending, searchQuery) {
        playlistTrackDisplayIndices(
            playlist.tracks, playlist.tracks, currentSort, sortAscending, searchQuery,
            newestFirst = isLikedPlaylist,
        )
    }
    val displayTracks = remember(playlist.tracks, displayTrackIndices) {
        displayTrackIndices.map { playlist.tracks[it] }
    }

    val listState = rememberLazyListState()

    val dragScope = rememberCoroutineScope()
    var draggingIndex by remember(playlistId) { mutableIntStateOf(-1) }
    var dragOffsetY by remember(playlistId) { mutableFloatStateOf(0f) }
    // Single throttled edge auto-scroll job. The old code launched a fresh
    // `dragScope.launch { scrollBy() }` on EVERY drag callback inside the edge
    // zone — dozens of concurrent scrollBy() mutators racing layoutInfo reads
    // and moveTrack() recompositions, which kills the app at the viewport edge.
    var edgeScrollJob by remember(playlistId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun cancelEdgeScroll() {
        edgeScrollJob?.cancel()
        edgeScrollJob = null
    }
    // Permanent reorder only makes sense on the stored order: Custom (ascending)
    // on a local playlist with the lock opened.
    val reorderEnabled = !isReorderLocked &&
        selectedKeys == null &&
        !playlist.isYouTubeOnly &&
        currentSort == PlaylistTrackSort.CUSTOM &&
        sortAscending &&
        searchQuery.isBlank()
    // Stable content keys aligned to the DISPLAYED order (not playlist.tracks
    // order) so animateItem() never sees duplicate or shifting keys at the
    // scroll edge. The old code built keys from playlist.tracks but consumed
    // them by displayTracks index — reversed/sorted lists then reused the
    // wrong key per row, which crashes Lazy layout ("key was already used" /
    // anchor out of bounds) on fast edge flings. Duplicates get occurrence
    // suffixes; album disambiguates same name+artist across releases.
    val displayKeys = remember(displayTracks) {
        val counts = mutableMapOf<String, Int>()
        displayTracks.map { track ->
            val base = if (track.url.isNotBlank()) {
                "url:${track.url}"
            } else {
                "t:${track.name.lowercase()}|${track.artist.lowercase()}|${track.album?.lowercase().orEmpty()}"
            }
            val n = counts.getOrDefault(base, 0)
            counts[base] = n + 1
            "$base#$n"
        }
    }
    // "Play" starts the first displayed row (sort/filter applied): warm the
    // opening rows while the user looks. Local files are skipped downstream.
    val openingKeys = displayKeys.take(6)
    LaunchedEffect(openingKeys) {
        musicPlayer.warmLikelyPlays(displayTracks.take(6).map(GeneratedTrack::toPlayableTrack))
    }
    LaunchedEffect(playlist.tracks.size, displayTracks.size, reorderEnabled) {
        if (!reorderEnabled || draggingIndex < 0 || draggingIndex >= displayTracks.size) {
            cancelEdgeScroll()
            draggingIndex = -1
            dragOffsetY = 0f
        }
    }
    val scrollOffset by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) {
                listState.firstVisibleItemScrollOffset.toFloat()
            } else 600f
        }
    }
    val showScrolledHeader by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 240
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 1. Full-Bleed Cover Art Background at Top with smooth parallax physics
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(440.dp)
                .graphicsLayer {
                    translationY = -scrollOffset * 0.45f
                    alpha = (1f - (scrollOffset / 520f)).coerceIn(0.1f, 1f)
                    val zoom = 1f + (-scrollOffset.coerceAtMost(0f) / 600f)
                    scaleX = zoom
                    scaleY = zoom
                },
        ) {
            PlaylistCover(
                playlist = playlist,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
            )
            // Multi-stop cinematic dark gradient overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.55f),
                                0.30f to Color.Black.copy(alpha = 0.20f),
                                0.60f to Color.Black.copy(alpha = 0.55f),
                                0.85f to MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                                1.0f to MaterialTheme.colorScheme.background,
                            ),
                        ),
                    ),
            )
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 0.dp,
                bottom = FloatingNavDefaults.contentBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(GroupGap),
            modifier = Modifier
                .fillMaxSize()
                .adaptiveContentWidth(maxWidth = 860.dp)
                .align(Alignment.TopCenter),
        ) {
            // Hero Header Section
            item(key = "hero_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 150.dp)
                        .padding(horizontal = 4.dp),
                ) {
                    // Big Bold Playlist Title (overlaid in hero)
                    Text(
                        text = playlist.title,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(Modifier.height(8.dp))

                    // Metadata line (tracks count & date)
                    Text(
                        text = if (playlist.isYouTubeOnly) {
                            playlist.remoteTrackCount?.let { stringResource(com.lastwave.app.R.string.pd_yt_subtitle, "$it") } ?: stringResource(com.lastwave.app.R.string.pd_yt_only)
                        } else {
                            stringResource(com.lastwave.app.R.string.pd_subtitle_local, playlist.tracks.size, formatDate(playlist.createdAtMillis))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(18.dp))

                    // Hero Action Buttons (Shuffle • Big Play Pill)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Circular Shuffle Button with M3 Expressive shape-morphing
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                if (displayTracks.isNotEmpty()) {
                                    val playableTracks = displayTracks.map(GeneratedTrack::toPlayableTrack)
                                    val current = playbackState.current
                                    val currentIndex = if (current != null) {
                                        playableTracks.indexOfFirst {
                                            it.title.equals(current.title, ignoreCase = true) &&
                                                it.artist.equals(current.artist, ignoreCase = true)
                                        }
                                    } else -1
                                    val candidates = if (playableTracks.size > 1 && currentIndex >= 0) {
                                        playableTracks.indices.filter { it != currentIndex }
                                    } else {
                                        playableTracks.indices.toList()
                                    }
                                    val nextIndex = candidates.randomOrNull() ?: 0
                                    musicPlayer.playQueue(
                                        playableTracks,
                                        startIndex = nextIndex,
                                        sourceLabel = currentSourceLabel,
                                        startShuffled = true,
                                    )
                                }
                            },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isThisPlaylistPlaying && playbackState.shuffleEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                contentColor = if (isThisPlaylistPlaying && playbackState.shuffleEnabled) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                            ),
                            modifier = Modifier.size(50.dp),
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = stringResource(com.lastwave.app.R.string.pd_shuffle_cd), modifier = Modifier.size(22.dp))
                        }
                        // Prominent Center Play / Playing Pill Button with M3 Expressive shape-morphing
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                if (displayTracks.isNotEmpty()) {
                                    musicPlayer.playQueue(
                                        displayTracks.map(GeneratedTrack::toPlayableTrack),
                                        startIndex = 0,
                                        sourceLabel = currentSourceLabel,
                                    )
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp, pressedElevation = 8.dp),
                            modifier = Modifier
                                .height(50.dp)
                                .padding(horizontal = 4.dp),
                        ) {
                            Icon(
                                if (isThisPlaylistPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isThisPlaylistPlaying) stringResource(com.lastwave.app.R.string.pd_playing) else stringResource(com.lastwave.app.R.string.pd_play),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        // Locate current song
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                val playingTrack = playbackState.current
                                if (playingTrack != null && isThisPlaylistPlaying) {
                                    val index = displayTracks.indexOfFirst { it.name.equals(playingTrack.title, ignoreCase = true) && it.artist.equals(playingTrack.artist, ignoreCase = true) }
                                    if (index >= 0) {
                                        dragScope.launch { listState.animateScrollToItem(index + 1) } // +1 for the hero section
                                    }
                                }
                            },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            ),
                            modifier = Modifier.size(50.dp),
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = stringResource(com.lastwave.app.R.string.pd_locate_cd), modifier = Modifier.size(22.dp))
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                        // Sort Filter Pill & Lock Icon Row (Custom order, Date added, Name, Artist, Play time)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    sortMenuOpen = true
                                },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                tonalElevation = 2.dp,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = stringResource(currentSort.labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Icon(
                                        imageVector = if (sortAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = sortMenuOpen,
                                onDismissRequest = { sortMenuOpen = false },
                                shape = RoundedCornerShape(20.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                tonalElevation = 6.dp,
                                shadowElevation = 10.dp,
                                modifier = Modifier.widthIn(min = 210.dp),
                            ) {
                                PlaylistTrackSort.entries.forEach { option ->
                                    val isSelected = currentSort == option
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = stringResource(option.labelRes),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                )
                                                Spacer(Modifier.width(16.dp))
                                                Icon(
                                                    imageVector = when {
                                                        isSelected && !sortAscending -> Icons.Rounded.ArrowDownward
                                                        isSelected && sortAscending -> Icons.Rounded.ArrowUpward
                                                        else -> Icons.Rounded.SwapVert
                                                    },
                                                    contentDescription = null,
                                                    tint = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                                    },
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        },
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            if (currentSort == option) {
                                                sortAscending = !sortAscending
                                            } else {
                                                currentSort = option
                                                sortAscending = option != PlaylistTrackSort.DATE_ADDED
                                            }
                                            PlaylistSortMemory.save(context, playlistId, currentSort, sortAscending)
                                            sortMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                if (playlist.isYouTubeOnly) {
                                    playlist.remoteTrackCount?.let { stringResource(com.lastwave.app.R.string.pd_track_count, it) } ?: stringResource(com.lastwave.app.R.string.pd_tracks_label)
                                } else {
                                    stringResource(com.lastwave.app.R.string.pd_track_count, playlist.tracks.size)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    isReorderLocked = !isReorderLocked
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = if (isReorderLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = if (isReorderLocked) stringResource(com.lastwave.app.R.string.pd_reorder_locked_cd) else stringResource(com.lastwave.app.R.string.pd_reorder_unlocked_cd),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = isSearchActive,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        androidx.compose.material3.OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(stringResource(com.lastwave.app.R.string.pd_search_hint)) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = stringResource(com.lastwave.app.R.string.pd_clear_search_cd))
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                }
            }

            // Track items
            if (displayTracks.isEmpty()) {
                item(key = "empty_tracks", contentType = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.isDetailLoading) {
                            ExpressiveLoadingIndicator(message = stringResource(com.lastwave.app.R.string.pd_loading))
                        } else {
                            Text(
                                stringResource(com.lastwave.app.R.string.pd_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                if (!isReorderLocked && !reorderEnabled && !playlist.isYouTubeOnly && displayTracks.size > 1) {
                    item(key = "reorder_sort_hint", contentType = "hint") {
                        Text(
                            stringResource(
                                if (searchQuery.isNotBlank()) com.lastwave.app.R.string.playlist_rearrange_clear_search
                                else com.lastwave.app.R.string.pd_reorder_hint,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
                itemsIndexed(
                    items = displayTracks,
                    key = { index, track ->
                        val origIdx = displayTrackIndices.getOrElse(index) { index }
                        "track_${origIdx}_${track.url.ifBlank { "${track.name}_${track.artist}" }}"
                    },
                    contentType = { _, _ -> "playlist_track" },
                ) { index, track ->
                    val isPlayingThisSong = playbackState.isPlaying &&
                        playbackState.current?.title.equals(track.name, ignoreCase = true) &&
                        playbackState.current?.artist.equals(track.artist, ignoreCase = true)
                    val isDragging = reorderEnabled && index == draggingIndex
                    val origIdx = displayTrackIndices.getOrElse(index) { index }
                    val stableKey = "track_${origIdx}_${track.url.ifBlank { "${track.name}_${track.artist}" }}"
                    val rowPosition = groupPositionFor(index, displayTracks.size)

                    Box(
                        modifier = Modifier
                            .animateItem()
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                shadowElevation = if (isDragging) 18f else 0f
                                val s = if (isDragging) 1.025f else 1f
                                scaleX = s
                                scaleY = s
                                alpha = if (isDragging) 0.96f else 1f
                            },
                    ) {
                        NativeTrackRow(
                            track = track,
                            position = rowPosition,
                            isPlaying = isPlayingThisSong,
                            selected = selectedKeys?.contains(stableKey),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                selectedKeys?.let { picked ->
                                    selectedKeys = if (stableKey in picked) picked - stableKey else picked + stableKey
                                    return@NativeTrackRow
                                }
                                if (displayTracks.isEmpty()) return@NativeTrackRow
                                // index is from composition time; the list can
                                // shrink (remove/move) before the tap lands —
                                // an OOB startIndex crashed playback at the edge.
                                val safeIndex = index.coerceIn(displayTracks.indices)
                                runCatching {
                                    musicPlayer.playQueue(
                                        displayTracks.map(GeneratedTrack::toPlayableTrack),
                                        startIndex = safeIndex,
                                        sourceLabel = playlist.title,
                                        startShuffled = playbackState.shuffleEnabled,
                                    )
                                }
                            },
                            onMenu = {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                menuTarget = displayTrackIndices[index] to track
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val safeIndex = index.coerceIn(displayTracks.indices)
                                miniTrayTarget = TrackMiniTrayData(
                                    title = track.name,
                                    artist = track.artist,
                                    album = track.album,
                                    artworkUrl = track.artworkUrl,
                                    videoId = track.youtubeVideoIdOrNull(),
                                    sourceLabel = playlist.title,
                                    onPlay = {
                                        musicPlayer.playQueue(
                                            displayTracks.map(GeneratedTrack::toPlayableTrack),
                                            startIndex = safeIndex,
                                            sourceLabel = playlist.title,
                                            startShuffled = playbackState.shuffleEnabled,
                                        )
                                    },
                                )
                            },
                            dragHandle = if (!reorderEnabled) {
                                null
                            } else {
                                {
                                    Icon(
                                        Icons.Rounded.DragHandle,
                                        stringResource(com.lastwave.app.R.string.queue_drag_hint),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isDragging) 1f else 0.6f),
                                        modifier = Modifier
                                            .padding(start = 4.dp)
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (isDragging) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                            )
                                            .padding(8.dp)
                                            .pointerInput(stableKey) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        draggingIndex = index
                                                        dragOffsetY = 0f
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    },
                                                    onDragEnd = {
                                                        cancelEdgeScroll()
                                                        draggingIndex = -1
                                                        dragOffsetY = 0f
                                                    },
                                                    onDragCancel = {
                                                        cancelEdgeScroll()
                                                        draggingIndex = -1
                                                        dragOffsetY = 0f
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        val source = draggingIndex
                                                        if (source < 0 || source !in displayTracks.indices) {
                                                            cancelEdgeScroll()
                                                            return@detectDragGestures
                                                        }
                                                        dragOffsetY += dragAmount.y
                                                        // layoutInfo can throw while the list is
                                                        // recomposing under moveTrack(); never let a
                                                        // scroll-edge read crash the app.
                                                        val layoutInfo = runCatching { listState.layoutInfo }.getOrNull()
                                                            ?: return@detectDragGestures
                                                        val visible = runCatching { layoutInfo.visibleItemsInfo }.getOrNull()
                                                            ?: return@detectDragGestures
                                                        if (visible.isEmpty()) return@detectDragGestures
                                                        val draggedInfo = visible
                                                            .firstOrNull { it.index == source + 1 }
                                                            ?: return@detectDragGestures
                                                        val draggedCenter = draggedInfo.offset + draggedInfo.size / 2 + dragOffsetY.toInt()
                                                        // +1 offsets the hero header item at position 0.
                                                        val target = visible.firstOrNull { info ->
                                                            val trackIndex = info.index - 1
                                                            info.index != source + 1 &&
                                                                trackIndex in displayTracks.indices &&
                                                                draggedCenter in info.offset..(info.offset + info.size)
                                                        }?.index?.minus(1)
                                                        if (target != null && target != source && target in displayTracks.indices) {
                                                            runCatching { viewModel.moveTrack(playlistId, source, target) }
                                                            val targetInfo = runCatching {
                                                                listState.layoutInfo.visibleItemsInfo
                                                                    .firstOrNull { it.index == target + 1 }
                                                            }.getOrNull()
                                                            if (targetInfo != null) {
                                                                dragOffsetY += (draggedInfo.offset - targetInfo.offset).toFloat()
                                                            }
                                                            draggingIndex = target
                                                            runCatching { haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
                                                        }
                                                        val viewportStart = runCatching { layoutInfo.viewportStartOffset }.getOrDefault(0)
                                                        val viewportEnd = runCatching { layoutInfo.viewportEndOffset }.getOrDefault(0)
                                                        if (viewportEnd <= viewportStart) {
                                                            cancelEdgeScroll()
                                                            return@detectDragGestures
                                                        }
                                                        val edgeZone = 180
                                                        val direction = when {
                                                            draggedCenter < viewportStart + edgeZone -> -1f
                                                            draggedCenter > viewportEnd - edgeZone -> 1f
                                                            else -> 0f
                                                        }
                                                        if (direction == 0f) {
                                                            cancelEdgeScroll()
                                                        } else if (edgeScrollJob?.isActive != true) {
                                                            edgeScrollJob = dragScope.launch {
                                                                runCatching { listState.scrollBy(direction * 28f) }
                                                            }
                                                        }
                                                    },
                                                )
                                            },
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }

        // 2. Floating Top Bar with Frosted Glass styling & Smooth Scrolled Header
        val topBarBg by animateColorAsState(
            targetValue = if (showScrolledHeader) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.98f) else Color.Transparent,
            animationSpec = tween(260),
            label = "topBarBg",
        )
        val topBarElevation by animateDpAsState(
            targetValue = if (showScrolledHeader) 6.dp else 0.dp,
            animationSpec = tween(260),
            label = "topBarElevation",
        )

        Surface(
            color = topBarBg,
            tonalElevation = topBarElevation,
            shadowElevation = topBarElevation,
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Circular back button
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onBack()
                    },
                    modifier = Modifier
                        .size(42.dp)
                        .background(
                            if (showScrolledHeader) Color.Transparent else Color.Black.copy(alpha = 0.38f),
                            CircleShape,
                        ),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(com.lastwave.app.R.string.pd_back_cd),
                        tint = if (showScrolledHeader) MaterialTheme.colorScheme.onSurface else Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedVisibility(
                        visible = showScrolledHeader,
                        enter = fadeIn() + scaleIn(initialScale = 0.9f),
                        exit = fadeOut() + scaleOut(targetScale = 0.9f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(32.dp)) {
                                PlaylistCover(
                                    playlist = playlist,
                                    modifier = Modifier.fillMaxSize(),
                                    cornerRadius = 8.dp,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            // Removed LocationOn icon
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = playlist.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showScrolledHeader && playlist.tracks.isNotEmpty(),
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut(),
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            val playingTrack = playbackState.current
                            if (playingTrack != null && isThisPlaylistPlaying) {
                                val index = displayTracks.indexOfFirst { it.name.equals(playingTrack.title, ignoreCase = true) && it.artist.equals(playingTrack.artist, ignoreCase = true) }
                                if (index >= 0) {
                                    dragScope.launch { listState.animateScrollToItem(index + 1) }
                                }
                            }
                        },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = stringResource(com.lastwave.app.R.string.pd_locate_cd), modifier = Modifier.size(16.dp))
                    }
                }

                Spacer(Modifier.width(6.dp))

                // Translucent Actions Pill (Search / More Menu)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (showScrolledHeader) Color.Transparent else Color.Black.copy(alpha = 0.38f),
                ) {
                    Row {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                isSearchActive = !isSearchActive
                                if (!isSearchActive) searchQuery = ""
                            },
                            modifier = Modifier.size(42.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = stringResource(com.lastwave.app.R.string.pd_search_cd),
                                tint = if (isSearchActive) MaterialTheme.colorScheme.primary else if (showScrolledHeader) MaterialTheme.colorScheme.onSurface else Color.White,
                            )
                        }
                        Box {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    overflowMenuOpen = true
                                },
                                modifier = Modifier.size(42.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(com.lastwave.app.R.string.pd_options_cd),
                                    tint = if (showScrolledHeader) MaterialTheme.colorScheme.onSurface else Color.White,
                                )
                            }

                        DropdownMenu(
                            expanded = overflowMenuOpen,
                            onDismissRequest = { overflowMenuOpen = false },
                            shape = RoundedCornerShape(24.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 6.dp,
                            shadowElevation = 12.dp,
                        ) {
                            if (!playlist.isYouTubeOnly) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(com.lastwave.app.R.string.playlist_rearrange_songs)) },
                                    leadingIcon = { Icon(Icons.Rounded.DragHandle, contentDescription = null) },
                                    enabled = playlist.tracks.size > 1,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        currentSort = PlaylistTrackSort.CUSTOM
                                        sortAscending = true
                                        PlaylistSortMemory.save(context, playlistId, currentSort, sortAscending)
                                        searchQuery = ""
                                        isSearchActive = false
                                        isReorderLocked = false
                                        overflowMenuOpen = false
                                    },
                                )
                            }
                            if (canMoveTracks && playlist.tracks.isNotEmpty()) DropdownMenuItem(
                                text = { Text(stringResource(com.lastwave.app.R.string.pd_select_songs)) },
                                leadingIcon = { Icon(Icons.Rounded.Checklist, contentDescription = null) },
                                onClick = {
                                    selectedKeys = emptySet()
                                    overflowMenuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (playlist.isPinned) stringResource(com.lastwave.app.R.string.pd_unpin) else stringResource(com.lastwave.app.R.string.pd_pin_top)) },
                                leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                                onClick = {
                                    viewModel.togglePinned(playlistId)
                                    overflowMenuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(com.lastwave.app.R.string.pl_download_all)) },
                                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    viewModel.downloadPlaylist(playlistId)
                                    overflowMenuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(com.lastwave.app.R.string.pd_cancel_downloads)) },
                                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    viewModel.cancelPlaylistDownloads(playlistId)
                                    overflowMenuOpen = false
                                },
                            )
                            if (playlist.isYouTubeOnly) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(com.lastwave.app.R.string.pl_make_local)) },
                                    leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, contentDescription = null) },
                                    onClick = {
                                        viewModel.makeLocal(playlistId)
                                        overflowMenuOpen = false
                                    },
                                )
                            } else {
                                if (playlist.mode != LIKED_SONGS_MODE) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (state.regeneratingId == playlistId) stringResource(com.lastwave.app.R.string.pl_regenerating)
                                                else stringResource(com.lastwave.app.R.string.pd_regenerate_playlist),
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        },
                                        enabled = state.regeneratingId == null,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            viewModel.regenerate(playlistId) { newId ->
                                                onOpenPlaylist?.invoke(newId)
                                            }
                                            overflowMenuOpen = false
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(com.lastwave.app.R.string.pd_change_cover)) },
                                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                                    onClick = {
                                        coverEditorOpen = true
                                        overflowMenuOpen = false
                                    },
                                )
                                if (playlist.mode != LIKED_SONGS_MODE) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(com.lastwave.app.R.string.pl_rename_title)) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            viewModel.requestRename(playlistId)
                                            overflowMenuOpen = false
                                        },
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(com.lastwave.app.R.string.pd_export_share)) },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    viewModel.openExportSheet(playlistId)
                                    overflowMenuOpen = false
                                },
                            )
                            if (!playlist.isYouTubeOnly) {
                                val isSyncedToYt = syncedPlaylistIds == null || playlistId in (syncedPlaylistIds ?: emptySet())
                                DropdownMenuItem(
                                    text = { Text(if (isSyncedToYt) stringResource(com.lastwave.app.R.string.pd_syncing_yt) else stringResource(com.lastwave.app.R.string.pd_sync_yt)) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.CloudSync,
                                            contentDescription = null,
                                            tint = if (isSyncedToYt) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        viewModel.toggleYtSync(playlistId)
                                        overflowMenuOpen = false
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(com.lastwave.app.R.string.pd_delete_item), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    viewModel.requestDelete(playlistId)
                                    overflowMenuOpen = false
                                },
                            )
                        }
                    }
                    }
                }
            }
        }

        // Selection bar, drawn over the top bar while picking songs to move.
        selectedKeys?.let { picked ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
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
                ) {
                    IconButton(onClick = { selectedKeys = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(com.lastwave.app.R.string.common_cancel))
                    }
                    Text(
                        stringResource(com.lastwave.app.R.string.pl_selected_count, picked.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    val allPicked = displayKeys.isNotEmpty() && picked.containsAll(displayKeys)
                    TextButton(onClick = { selectedKeys = if (allPicked) picked - displayKeys.toSet() else picked + displayKeys }) {
                        Text(stringResource(if (allPicked) com.lastwave.app.R.string.ytimp_deselect_all else com.lastwave.app.R.string.ytimp_select_all))
                    }
                    Button(onClick = { moveDialogOpen = true }, enabled = picked.isNotEmpty()) {
                        Text(stringResource(com.lastwave.app.R.string.pd_move_songs))
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.regeneratingId == playlistId,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = FloatingNavDefaults.contentBottomPadding() + 12.dp),
        ) {
            Surface(
                shape = ExpressivePillShape,
                color = MaterialTheme.colorScheme.inverseSurface,
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator(
                        size = 20.dp,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        strokeWidth = 2.dp,
                    )
                    Text(
                        stringResource(com.lastwave.app.R.string.pd_building),
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        // Toasts
        state.toastMessage?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(3000)
                viewModel.dismissToast()
            }
            Surface(
                shape = ExpressivePillShape,
                color = MaterialTheme.colorScheme.inverseSurface,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = FloatingNavDefaults.contentBottomPadding() + 12.dp),
            ) {
                Text(
                    msg,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
    }

    // Cover Editor Dialog
    if (coverEditorOpen) {
        AlertDialog(
            onDismissRequest = { coverEditorOpen = false },
            title = { Text(stringResource(com.lastwave.app.R.string.pl_cover_title)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PlaylistCover(playlist = playlist, modifier = Modifier.size(140.dp), cornerRadius = 26.dp)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (playlist.customCoverUri.isNullOrBlank()) {
                            stringResource(com.lastwave.app.R.string.pl_cover_auto_desc)
                        } else {
                            stringResource(com.lastwave.app.R.string.pl_cover_custom_desc)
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
                        coverPickerPending = true
                        coverEditorOpen = false
                        coverPicker.launch(arrayOf("image/*"))
                    },
                ) {
                    Text(if (playlist.customCoverUri.isNullOrBlank()) stringResource(com.lastwave.app.R.string.pl_choose_image) else stringResource(com.lastwave.app.R.string.pl_change_image))
                }
            },
            dismissButton = {
                Row {
                    if (!playlist.customCoverUri.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                viewModel.setCustomCover(playlistId, null)
                                coverEditorOpen = false
                            },
                        ) { Text(stringResource(com.lastwave.app.R.string.pl_use_automatic)) }
                    }
                    TextButton(onClick = { coverEditorOpen = false }) { Text(stringResource(com.lastwave.app.R.string.common_done)) }
                }
            },
        )
    }

    // Move target picker: local playlists that accept added songs, Liked Songs first.
    if (moveDialogOpen) {
        val targets = state.playlists
            .filter { it.id != playlistId && !it.isYouTubeOnly && (it.mode == "custom" || it.mode == LIKED_SONGS_MODE) }
            .sortedByDescending { it.mode == LIKED_SONGS_MODE }
        AlertDialog(
            onDismissRequest = { moveDialogOpen = false },
            title = { Text(stringResource(com.lastwave.app.R.string.pd_move_to)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(targets, key = { it.id }) { target ->
                        Text(
                            target.title,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    // Only rows on screen move: a search filter narrows the move too.
                                    val picked = selectedKeys.orEmpty()
                                    viewModel.moveTracks(
                                        playlistId,
                                        target.id,
                                        displayTracks.filterIndexed { i, _ -> displayKeys.getOrNull(i) in picked },
                                    )
                                    moveDialogOpen = false
                                    selectedKeys = null
                                }
                                .padding(vertical = 14.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { moveDialogOpen = false }) { Text(stringResource(com.lastwave.app.R.string.common_cancel)) } },
        )
    }

    // Delete confirmation dialog
    if (state.deleteConfirmForPlaylistId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteConfirm,
            title = { Text(stringResource(com.lastwave.app.R.string.pd_delete_title)) },
            text = { Text(stringResource(com.lastwave.app.R.string.pd_delete_text, playlist.title)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.confirmDelete()
                    onBack()
                }) { Text(stringResource(com.lastwave.app.R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissDeleteConfirm) { Text(stringResource(com.lastwave.app.R.string.common_cancel)) } },
        )
    }

    // Rename dialog
    state.renamePlaylistId?.let { id ->
        var title by remember(id) { mutableStateOf(playlist.title) }
        AlertDialog(
            onDismissRequest = viewModel::dismissRename,
            title = { Text(stringResource(com.lastwave.app.R.string.pl_rename_title)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(com.lastwave.app.R.string.pl_name_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.renamePlaylist(title) }, enabled = title.isNotBlank()) { Text(stringResource(com.lastwave.app.R.string.common_save)) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissRename) { Text(stringResource(com.lastwave.app.R.string.common_cancel)) } },
        )
    }

    // Export bottom sheet
    state.exportSheetForPlaylistId?.let { id ->
        ExportBottomSheet(
            onDismiss = viewModel::dismissExportSheet,
            onSaveCsv = { viewModel.exportSave(id, ExportFormat.CSV) },
            onSaveM3u = { viewModel.exportSave(id, ExportFormat.M3U) },
            onShareCsv = { viewModel.exportShare(id, ExportFormat.CSV) },
            onShareM3u = { viewModel.exportShare(id, ExportFormat.M3U) },
        )
    }

    // Track Context Menu
    menuTarget?.let { (sourceIndex, track) ->
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.name, track.artist, track.url),
            capabilities = TrackMenuCapabilities(showDeleteScrobble = true, showRecommendationExclusion = true),
            // Keep the file path so menu actions play / add the local copy.
            playableTrack = track.takeIf { it.isLocalFile() }?.toPlayableTrack(),
            playbackSourceLabel = playlist.title,
            onDismiss = { menuTarget = null },
            onRemoveFromPlaylist = {
                selectedPlaylistTrackIndex(playlist.tracks, sourceIndex, track)?.let { realIndex ->
                    viewModel.removeTrack(playlistId, realIndex)
                }
            },
            onDeleteScrobble = { name, artist -> viewModel.deleteScrobble(name, artist) },
            onRefreshArtwork = { viewModel.refreshArtwork(track.name, track.artist) },
        )
    }

    miniTrayTarget?.let { trayData ->
        TrackMiniTraySheet(
            data = trayData,
            onDismiss = { miniTrayTarget = null },
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NativeTrackRow(
    track: GeneratedTrack,
    position: GroupPosition,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    dragHandle: (@Composable () -> Unit)? = null,
    selected: Boolean? = null,
    modifier: Modifier = Modifier,
) {
    ExpressiveGroupTrackRow(
        title = track.name,
        subtitle = listOfNotNull(track.artist.takeIf(String::isNotBlank), track.album?.takeIf(String::isNotBlank))
            .joinToString(" \u2022 ")
            .ifBlank { track.artist },
        position = position,
        isPlaying = isPlaying,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        leading = {
            Box(modifier = Modifier.size(52.dp)) {
                ArtworkImage(
                    name = track.name,
                    artist = track.artist,
                    embeddedUrl = track.artworkUrl,
                    fallbackIcon = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                )
                if (isPlaying) {
                    com.lastwave.app.ui.player.PlayingWaveBars(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).size(24.dp, 18.dp),
                    )
                }
            }
        },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (selected != null) {
                    androidx.compose.material3.Checkbox(checked = selected, onCheckedChange = null)
                } else {
                    dragHandle?.invoke()
                    OverflowMenuButton(onClick = onMenu)
                }
            }
        },
    )
}
