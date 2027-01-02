package com.lastwave.app.ui.playlist

import com.lastwave.app.ui.common.roundedViewport
import com.lastwave.app.ui.common.elasticEdges
import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.R
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.MyLocation
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import com.lastwave.app.ui.skin.SkinDropdownMenu as DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import com.lastwave.app.ui.theme.ThemedFilledTonalIconButton as FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.data.ytmusic.youtubeCreator
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.common.AnimatedTopBarSurface
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.GroupPosition
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.skin.skinDetailFrame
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
import kotlin.math.abs

enum class PlaylistTrackSort(val labelRes: Int) {
    CUSTOM(R.string.pd_sort_custom),
    DATE_ADDED(R.string.pd_sort_date),
    NAME(R.string.pd_sort_name),
    ARTIST(R.string.pd_sort_artist),
    PLAY_TIME(R.string.pd_sort_playtime),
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
    initialOfflinePlaylistId: String? = null,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val textContext = LocalContext.current

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val musicPlayer = com.lastwave.app.ui.player.LocalMusicPlayer.current
    val playbackState by musicPlayer.listPlaybackState.collectAsStateWithLifecycle()

    // M3U8 export goes through the system document picker so the user picks
    // where the file lands; prepareM3u8Export supplies the suggested name.
    val m3u8ExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        viewModel.completeM3u8Export(uri)
    }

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
    LaunchedEffect(currentFound, state.isDetailLoading, playlistId) {
        if (currentFound != null) {
            cachedPlaylist = currentFound
        } else if (playlistId < 0L && !state.isDetailLoading) {
            cachedPlaylist = null
        }
    }
    val playlist = currentFound ?: cachedPlaylist

    if (playlist == null) {
        if (state.isDetailLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ExpressiveLoadingIndicator(message = stringResource(R.string.pd_loading))
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        stringResource(R.string.pd_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    com.lastwave.app.ui.theme.ThemedButton(onClick = onBack) {
                        Text(stringResource(R.string.pd_back_cd))
                    }
                }
            }
        }
        return
    }

    if (state.isDetailLoading && playlist.tracks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ExpressiveLoadingIndicator(message = stringResource(R.string.pd_loading))
        }
        return
    }

    if (playlist.mode == LOCAL_SONGS_MODE) {
        LocalMusicHub(
            playlist = playlist,
            initialOfflinePlaylistId = initialOfflinePlaylistId,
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
        playlist.title.equals(textContext.getString(R.string.spotify_liked_songs_title), ignoreCase = true) ||
        playlist.remotePlaylistId?.let(com.lastwave.app.data.playlist.PlaylistImportManager::isYtLikedId) == true
    val sortedTrackIndices = remember(playlist.tracks, playlist.remotePlaylistId, playlist.mode, currentSort, sortAscending, searchQuery) {
        playlistTrackDisplayIndices(
            playlist.tracks, playlist.tracks, currentSort, sortAscending, searchQuery,
            newestFirst = isLikedPlaylist,
        )
    }
    val listState = rememberLazyListState()
    val dragScope = rememberCoroutineScope()
    val handles = remember(playlistId) { mutableMapOf<String, LayoutCoordinates>() }
    val listCoordinates = remember(playlistId) { arrayOfNulls<LayoutCoordinates>(1) }
    var drag by remember(playlistId) { mutableStateOf<PlaylistDrag?>(null) }
    var dragTop by remember(playlistId) { mutableFloatStateOf(0f) }
    // Permanent reorder only makes sense on the stored order: Custom (ascending)
    // on a local playlist with the lock opened.
    val reorderEnabled = !isReorderLocked &&
        selectedKeys == null &&
        !playlist.isYouTubeOnly &&
        currentSort == PlaylistTrackSort.CUSTOM &&
        sortAscending &&
        searchQuery.isBlank()
    val trackKeys = remember(playlist.tracks) { playlistTrackKeys(playlist.tracks) }
    val currentTracks by rememberUpdatedState(playlist.tracks)
    val canReorderNow by rememberUpdatedState(reorderEnabled)
    val currentKeys by rememberUpdatedState(trackKeys)
    val currentHaptic by rememberUpdatedState(haptic)
    val currentViewModel by rememberUpdatedState(viewModel)
    val activeDrag = drag?.takeIf { reorderEnabled && it.tracks == playlist.tracks }
    val displayTrackIndices = activeDrag?.order ?: sortedTrackIndices
    val displayTracks = remember(playlist.tracks, displayTrackIndices) {
        displayTrackIndices.map { playlist.tracks[it] }
    }
    val displayKeys = remember(trackKeys, displayTrackIndices) { displayTrackIndices.map { trackKeys[it] } }

    fun moveDraggedRow() {
        val held = drag?.takeIf { canReorderNow && it.tracks == currentTracks } ?: return
        val rows = listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
            if (info.contentType != "playlist_track") return@mapNotNull null
            val position = info.index - held.firstTrackSlot
            // Wait for layout to catch up before applying another move to these slots.
            if (held.order.getOrNull(position)?.let(currentKeys::getOrNull) != info.key) return@mapNotNull null
            PlaylistDragSlot(position, info.offset + info.size / 2f)
        }
        val target = playlistDragTarget(held.target, dragTop + held.rowHeight / 2f, rows) ?: return
        // Don't let the lazy list follow its first visible key when that key moves.
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        drag = held.moveTo(target)
        currentHaptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    // "Play" starts the first displayed row (sort/filter applied): warm the
    // opening rows while the user looks. Local files are skipped downstream.
    val openingKeys = displayKeys.take(6)
    LaunchedEffect(openingKeys) {
        musicPlayer.warmLikelyPlays(displayTracks.take(6).map(GeneratedTrack::toPlayableTrack))
    }
    val showScrolledHeader by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 240
        }
    }

    com.lastwave.app.ui.skin.SkinDetailBox(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (com.lastwave.app.ui.skin.skinDetailLayout() == com.lastwave.app.data.skin.SkinDetailLayout.DEFAULT) {
            PlaylistHeroBackdrop(listState) {
                PlaylistCover(playlist = playlist, modifier = Modifier.fillMaxSize(), cornerRadius = 0.dp)
            }
        }

        LazyColumn(
            overscrollEffect = null,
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
                .align(Alignment.TopCenter)
                .onGloballyPositioned { listCoordinates[0] = it }
                .then(if (!reorderEnabled) Modifier else Modifier.pointerInput(playlistId, playlist.tracks) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val coordinates = listCoordinates[0]?.takeIf { it.isAttached } ?: return@awaitEachGesture
                        val key = handles.entries.firstOrNull { (_, handle) ->
                            handle.isAttached && coordinates.localBoundingBoxOf(handle).contains(down.position)
                        }?.key ?: return@awaitEachGesture
                        val original = currentKeys.indexOf(key)
                        if (original < 0) return@awaitEachGesture
                        val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
                            ?: return@awaitEachGesture
                        val tracks = currentTracks
                        val initialTop = row.offset.toFloat()
                        val edgeZone = 64.dp.toPx()
                        val scrollStep = 8.dp.toPx()
                        var scrollJob: kotlinx.coroutines.Job? = null
                        var released = false
                        try {
                            while (canReorderNow && currentTracks == tracks) {
                                val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                    .firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed || !canReorderNow || currentTracks != tracks) break
                                if (!change.pressed) {
                                    released = drag != null
                                    if (released) change.consume()
                                    break
                                }
                                val delta = change.position - down.position
                                if (drag == null) {
                                    if (abs(delta.x) > viewConfiguration.touchSlop && abs(delta.x) > abs(delta.y)) break
                                    if (abs(delta.y) <= viewConfiguration.touchSlop) continue
                                    drag = PlaylistDrag(tracks, key, row.index - original, row.size, original)
                                    currentHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    // Keep the detector on the list: the handle can be recycled while scrolling.
                                    scrollJob = dragScope.launch {
                                        while (drag != null && currentTracks == tracks) {
                                            withFrameNanos { }
                                            val held = drag?.takeIf { canReorderNow && it.tracks == currentTracks } ?: break
                                            val layout = listState.layoutInfo
                                            val center = dragTop + held.rowHeight / 2f
                                            val direction = playlistDragScrollDirection(
                                                center, layout.viewportStartOffset, layout.viewportEndOffset, edgeZone,
                                            )
                                            if (direction != 0 && held.target + direction in tracks.indices) {
                                                listState.scrollBy(direction * scrollStep)
                                            }
                                            moveDraggedRow()
                                        }
                                    }
                                }
                                change.consume()
                                dragTop = initialTop + delta.y
                                moveDraggedRow()
                            }
                        } finally {
                            scrollJob?.cancel()
                            val move = drag?.drop(currentTracks, released && canReorderNow)
                            drag = null
                            if (move != null) currentViewModel.moveTrack(playlistId, move.first, move.second)
                        }
                    }
                })
                .elasticEdges(),
        ) {
            // Hero Header Section
            item(key = "hero_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + com.lastwave.app.ui.skin.skinDetailHeroGap())
                        .padding(horizontal = 4.dp)
                        .skinDetailFrame(),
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
                        text = run {
                            val info = if (playlist.isYouTubeOnly) {
                                playlist.remoteTrackCount?.let { stringResource(R.string.pd_yt_subtitle, "$it") }
                                    ?: stringResource(R.string.pd_yt_only)
                            } else {
                                stringResource(R.string.pd_subtitle_local, playlist.tracks.size, formatDate(playlist.createdAtMillis))
                            }
                            playlist.youtubeCreator?.let { "$it\n$info" } ?: info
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
                            Icon(Icons.Rounded.Shuffle, contentDescription = stringResource(R.string.pd_shuffle_cd), modifier = Modifier.size(22.dp))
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
                                if (isThisPlaylistPlaying) stringResource(R.string.pd_playing) else stringResource(R.string.pd_play),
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
                            Icon(Icons.Rounded.MyLocation, contentDescription = stringResource(R.string.pd_locate_cd), modifier = Modifier.size(22.dp))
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
                                shape = SkinCornerShape(50),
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
                                shape = SkinCornerShape(20.dp),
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
                                    playlist.remoteTrackCount?.let { stringResource(R.string.pd_track_count, it) } ?: stringResource(R.string.pd_tracks_label)
                                } else {
                                    stringResource(R.string.pd_track_count, playlist.tracks.size)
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
                                    contentDescription = if (isReorderLocked) stringResource(R.string.pd_reorder_locked_cd) else stringResource(R.string.pd_reorder_unlocked_cd),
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
                            placeholder = { Text(stringResource(R.string.pd_search_hint)) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.pd_clear_search_cd))
                                    }
                                }
                            },
                            shape = SkinCornerShape(12.dp),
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
                            ExpressiveLoadingIndicator(message = stringResource(R.string.pd_loading))
                        } else {
                            Text(
                                stringResource(R.string.pd_empty),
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
                                if (searchQuery.isNotBlank()) R.string.playlist_rearrange_clear_search
                                else R.string.pd_reorder_hint,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
                itemsIndexed(
                    items = displayTracks,
                    key = { index, _ -> displayKeys[index] },
                    contentType = { _, _ -> "playlist_track" },
                ) { index, track ->
                    val isPlayingThisSong = playbackState.isPlaying &&
                        playbackState.current?.title.equals(track.name, ignoreCase = true) &&
                        playbackState.current?.artist.equals(track.artist, ignoreCase = true)
                    val stableKey = displayKeys[index]
                    val isDragging = stableKey == activeDrag?.key
                    val rowPosition = groupPositionFor(index, displayTracks.size)

                    Box(
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            // The dragged row follows the finger, not its slot.
                            .then(if (isDragging) Modifier else Modifier.animateItem())
                            .graphicsLayer {
                                translationY = if (isDragging) {
                                    listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == stableKey }
                                        ?.let { dragTop - it.offset } ?: 0f
                                } else 0f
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
                                    DisposableEffect(stableKey) {
                                        onDispose { handles.remove(stableKey) }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 4.dp)
                                            .size(48.dp)
                                            .onGloballyPositioned { handles[stableKey] = it },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.DragHandle,
                                            stringResource(R.string.queue_drag_hint),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isDragging) 1f else 0.6f),
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(SkinCornerShape(14.dp))
                                                .background(
                                                    if (isDragging) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                                )
                                                .padding(8.dp),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        // 2. Floating Top Bar with Frosted Glass styling & Smooth Scrolled Header
        AnimatedTopBarSurface(
            color = if (showScrolledHeader) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.98f) else Color.Transparent,
            elevation = if (showScrolledHeader) 6.dp else 0.dp,
            durationMillis = 260,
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
                        contentDescription = stringResource(R.string.pd_back_cd),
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
                        Icon(Icons.Rounded.MyLocation, contentDescription = stringResource(R.string.pd_locate_cd), modifier = Modifier.size(16.dp))
                    }
                }

                Spacer(Modifier.width(6.dp))

                // Translucent Actions Pill (Search / More Menu)
                Surface(
                    shape = SkinCornerShape(50),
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
                                contentDescription = stringResource(R.string.pd_search_cd),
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
                                    contentDescription = stringResource(R.string.pd_options_cd),
                                    tint = if (showScrolledHeader) MaterialTheme.colorScheme.onSurface else Color.White,
                                )
                            }

                        DropdownMenu(
                            expanded = overflowMenuOpen,
                            onDismissRequest = { overflowMenuOpen = false },
                            shape = SkinCornerShape(24.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 6.dp,
                            shadowElevation = 12.dp,
                        ) {
                            if (!playlist.isYouTubeOnly) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.playlist_rearrange_songs)) },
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
                                text = { Text(stringResource(R.string.pd_select_songs)) },
                                leadingIcon = { Icon(Icons.Rounded.Checklist, contentDescription = null) },
                                onClick = {
                                    selectedKeys = emptySet()
                                    overflowMenuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (playlist.isPinned) stringResource(R.string.pd_unpin) else stringResource(R.string.pd_pin_top)) },
                                leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                                onClick = {
                                    viewModel.togglePinned(playlistId)
                                    overflowMenuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.pl_download_all)) },
                                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    viewModel.downloadPlaylist(playlistId)
                                    overflowMenuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.pd_cancel_downloads)) },
                                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    viewModel.cancelPlaylistDownloads(playlistId)
                                    overflowMenuOpen = false
                                },
                            )
                            if (playlist.isYouTubeOnly) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.pl_make_local)) },
                                    leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, contentDescription = null) },
                                    onClick = {
                                        viewModel.makeLocal(playlistId)
                                        overflowMenuOpen = false
                                    },
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.pd_change_cover)) },
                                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                                    onClick = {
                                        coverEditorOpen = true
                                        overflowMenuOpen = false
                                    },
                                )
                                if (playlist.mode != LIKED_SONGS_MODE) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.pl_rename_title)) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            viewModel.requestRename(playlistId)
                                            overflowMenuOpen = false
                                        },
                                    )
                                }
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.pd_export_share)) },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    viewModel.openExportSheet(playlistId)
                                    overflowMenuOpen = false
                                },
                            )
                            if (!playlist.isYouTubeOnly) {
                                val isSyncedToYt = syncedPlaylistIds == null || playlistId in (syncedPlaylistIds ?: emptySet())
                                DropdownMenuItem(
                                    text = { Text(if (isSyncedToYt) stringResource(R.string.pd_syncing_yt) else stringResource(R.string.pd_sync_yt)) },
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
                                text = { Text(stringResource(R.string.pd_delete_item), color = MaterialTheme.colorScheme.error) },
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
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.common_cancel))
                    }
                    Text(
                        stringResource(R.string.pl_selected_count, picked.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    val allPicked = displayKeys.isNotEmpty() && picked.containsAll(displayKeys)
                    TextButton(onClick = { selectedKeys = if (allPicked) picked - displayKeys.toSet() else picked + displayKeys }) {
                        Text(stringResource(if (allPicked) R.string.ytimp_deselect_all else R.string.ytimp_select_all))
                    }
                    Button(onClick = { moveDialogOpen = true }, enabled = picked.isNotEmpty()) {
                        Text(stringResource(R.string.pd_move_songs))
                    }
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
            title = { Text(stringResource(R.string.pl_cover_title)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PlaylistCover(playlist = playlist, modifier = Modifier.size(140.dp), cornerRadius = 26.dp)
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
                        coverPickerPending = true
                        coverEditorOpen = false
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
                                viewModel.setCustomCover(playlistId, null)
                                coverEditorOpen = false
                            },
                        ) { Text(stringResource(R.string.pl_use_automatic)) }
                    }
                    TextButton(onClick = { coverEditorOpen = false }) { Text(stringResource(R.string.common_done)) }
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
            title = { Text(stringResource(R.string.pd_move_to)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp).roundedViewport()) {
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
            dismissButton = { TextButton(onClick = { moveDialogOpen = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    // Delete confirmation dialog
    if (state.deleteConfirmForPlaylistId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteConfirm,
            title = { Text(stringResource(R.string.pd_delete_title)) },
            text = { Text(stringResource(R.string.pd_delete_text, playlist.title)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.confirmDelete()
                    onBack()
                }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissDeleteConfirm) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    // Rename dialog
    state.renamePlaylistId?.let { id ->
        var title by remember(id) { mutableStateOf(playlist.title) }
        AlertDialog(
            onDismissRequest = viewModel::dismissRename,
            title = { Text(stringResource(R.string.pl_rename_title)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.pl_name_label)) },
                    singleLine = true,
                    shape = SkinCornerShape(16.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.renamePlaylist(title) }, enabled = title.isNotBlank()) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissRename) { Text(stringResource(R.string.common_cancel)) } },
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

    // Track Context Menu
    menuTarget?.let { (sourceIndex, track) ->
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.name, track.artist, track.url),
            capabilities = TrackMenuCapabilities(showDeleteScrobble = true, showRecommendationExclusion = true),
            // Keep the file path or video id so menu actions use this exact copy.
            playableTrack = track.toPlayableTrack(),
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
    com.lastwave.app.ui.skin.SkinDetailTrackRow(
        title = track.name,
        isExplicit = track.isExplicit,
        subtitle = listOfNotNull(track.artist.takeIf(String::isNotBlank), track.album?.takeIf(String::isNotBlank))
            .joinToString(" \u2022 ")
            .ifBlank { track.artist },
        position = position,
        isPlaying = isPlaying,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        // Off while selecting songs.
        queueTrack = if (selected != null) null else ({ track.toPlayableTrack() }),
        leading = {
            Box(modifier = Modifier.size(52.dp)) {
                ArtworkImage(
                    name = track.name,
                    artist = track.artist,
                    embeddedUrl = track.artworkUrl,
                    fallbackIcon = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                    modifier = Modifier.fillMaxSize().clip(SkinCornerShape(12.dp)),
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

@Composable
internal fun PlaylistHeroBackdrop(
    listState: androidx.compose.foundation.lazy.LazyListState,
    local: Boolean = false,
    cover: @Composable () -> Unit,
) {
    val motion = com.lastwave.app.ui.theme.LocalRenderingPolicy.current.decorativeMotion
    val scrim = if (local) MaterialTheme.colorScheme.background else Color.Black
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(440.dp)
            .graphicsLayer {
                val scrollOffset = if (!motion) 0f else if (listState.firstVisibleItemIndex == 0) {
                    listState.firstVisibleItemScrollOffset.toFloat()
                } else 600f
                translationY = -scrollOffset * 0.45f
                alpha = (1f - (scrollOffset / 520f)).coerceIn(0.1f, 1f)
                val zoom = 1f + (-scrollOffset.coerceAtMost(0f) / 600f)
                scaleX = zoom
                scaleY = zoom
            },
    ) {
        cover()
        // Multi-stop cinematic dark gradient overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to scrim.copy(alpha = 0.55f),
                            0.30f to scrim.copy(alpha = if (local) 0.55f else 0.20f),
                            0.60f to scrim.copy(alpha = if (local) 0.72f else 0.55f),
                            0.85f to MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                            1.0f to MaterialTheme.colorScheme.background,
                        ),
                    ),
                ),
        )
    }
}
