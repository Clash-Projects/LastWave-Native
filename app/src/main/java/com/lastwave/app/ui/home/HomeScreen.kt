package com.lastwave.app.ui.home

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.mutableIntStateOf
import com.lastwave.app.ui.common.roundedViewport
import com.lastwave.app.ui.common.elasticEdges
import com.lastwave.app.ui.theme.rememberBackdrop
import com.lastwave.app.ui.theme.liquidGlassSource
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.lastwave.app.R
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import com.lastwave.app.playback.toPlayableTrack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.text.style.TextOverflow
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.HeaderActionButton
import com.lastwave.app.ui.common.HeaderActionIcon
import com.lastwave.app.ui.common.safeHorizontalContentPadding
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.TrackMiniTrayData
import com.lastwave.app.ui.common.TrackMiniTraySheet
import com.lastwave.app.ui.theme.ArtworkShape
import com.lastwave.app.ui.theme.BadgePillShape
import com.lastwave.app.ui.theme.ExpressiveHeroShape
import com.lastwave.app.ui.theme.ExpressivePillShape
import com.lastwave.app.ui.theme.HeroInnerShape
import com.lastwave.app.ui.theme.NowPlayingCardShape
import com.lastwave.app.ui.theme.StatPillShape
import com.lastwave.app.ui.theme.TrackRowShape
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.expandVertically

import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment

import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import com.lastwave.app.ui.shell.FloatingNavDefaults
import coil.compose.SubcomposeAsyncImage
import com.lastwave.app.data.repository.HomeAlbum
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeSortMode
import com.lastwave.app.data.repository.HomeTrack
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// Immutable shapes hoisted out of composition: previously each of these was
// constructed inline inside row/card composables, i.e. re-allocated for every
// row on every recomposition. Rows are the hottest path while scrolling, so
// they must not allocate.

internal val TrackRowShape @Composable @ReadOnlyComposable get() = SkinCornerShape(18.dp)
internal val NowPlayingCardShape @Composable @ReadOnlyComposable get() = SkinCornerShape(22.dp)
internal val ArtworkShape @Composable @ReadOnlyComposable get() = SkinCornerShape(14.dp)
internal val BadgePillShape @Composable @ReadOnlyComposable get() = SkinCornerShape(50)
internal val StatPillShape @Composable @ReadOnlyComposable get() = SkinCornerShape(20.dp)
internal val HeroInnerShape @Composable @ReadOnlyComposable get() = SkinCornerShape(24.dp)

/**
 * Faithful port of home.html/home.js's layout, top to bottom:
 *  1. Header row — username pill (left) + live listen timer (right)
 *  2. Stats card — big "Scrobbles" number + arrow-to-Genres, then a
 *     Tracks / Artists / Albums row
 *  3. Mix card — "List" title + sort dropdown (Recent / Most Played /
 *     Last 7 Days / Last 30 Days), then the track list itself, with the
 *     Now Playing row always pinned first when present.
 * There's no separate "Now Playing card" — that was an earlier, simplified
 * substitute; the real app renders it as the first row of the same list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenGenres: () -> Unit = {},
    onOpenListeningStats: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    avatarUrl: String? = null,
    viewModel: HomeViewModel = hiltViewModel(),
    artistAlbumNavigator: com.lastwave.app.ui.navigation.ArtistAlbumNavigator = hiltViewModel<ArtistAlbumNavBridgeHome>().navigator,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    val visible = com.lastwave.app.ui.common.LocalAmbientAnimationsActive.current
    LaunchedEffect(viewModel, lifecycleOwner, visible) {
        if (visible) lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.pollWhileActive()
        }
    }

    val rows by viewModel.rows.collectAsStateWithLifecycle()
    StatisticsScreen(uiState, rows, onOpenSettings, onOpenSearch, onOpenGenres, avatarUrl, viewModel, artistAlbumNavigator)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatisticsScreen(
    uiState: HomeUiState,
    rows: List<HomeRow>,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenGenres: () -> Unit,
    avatarUrl: String?,
    viewModel: HomeViewModel,
    artistAlbumNavigator: com.lastwave.app.ui.navigation.ArtistAlbumNavigator,
) {
    val jamViewModel: com.lastwave.app.ui.jam.LastWaveJamViewModel = hiltViewModel()
    var showJamSheet by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<HomeTrack?>(null) }

    // Hoisted so the stats header can tell when the list is back at its top.
    val listState = rememberLazyListState()
    val statsCollapse = rememberStatsHeaderCollapse()
    val statsScrollConnection = remember(statsCollapse, listState) { statsCollapse.connection(listState) }
    val backdrop = if (!uiState.isLoading && isLiquidGlassBackdropSupported()) {
        rememberBackdrop(MaterialTheme.colorScheme.background)
    } else null

    @Composable
    fun StatsSummary() {
        HeaderRow(
            displayUsername = when {
                uiState.username.isNotBlank() -> uiState.username
                uiState.isLocalStatsMode -> "On this device"
                else -> uiState.username
            },
            viewModel = viewModel,
        )
        val stats = uiState.stats
        if (stats != null) {
            // Honest label: local Room aggregates are plays, not global scrobbles.
            val headlineLabel = if (uiState.isLocalStatsMode) "Plays" else "Scrobbles"
            // Banner and card condense into one row as the list scrolls up,
            // and open again when the list is scrolled back to its top.
            CollapsingStatsHeader(
                state = statsCollapse,
                listState = listState,
                expanded = {
                    Column {
                        StatsCard(
                            scrobbles = stats.scrobbles,
                            trackCount = stats.trackCount,
                            artistCount = stats.artistCount,
                            albumCount = stats.albumCount,
                            headlineLabel = headlineLabel,
                            onOpenGenres = onOpenGenres,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 0.dp),
                        )
                    }
                },
                compact = {
                    StatsCompactRow(
                        scrobbles = stats.scrobbles,
                        trackCount = stats.trackCount,
                        artistCount = stats.artistCount,
                        albumCount = stats.albumCount,
                        headlineLabel = headlineLabel,
                        onExpand = statsCollapse::expand,
                        onOpenGenres = onOpenGenres,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                },
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    @Composable
    fun ListHeading() {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
            MixHeader(sortMode = uiState.sortMode, onSortModeChange = viewModel::setSortMode)
        }

        if (uiState.extraService != null || uiState.statsSource == HomeStatsSource.LOCAL) {
            val message = uiState.error ?: uiState.notice
            if (message != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(message, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    if (uiState.error != null) TextButton(onClick = viewModel::refresh) { Text("Retry") }
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                ExpressiveHeader(
                    title = stringResource(R.string.nav_stats),
                    backdrop = backdrop,
                    actions = {
                        HeaderActionIcon(Icons.Rounded.Search, "Search", onOpenSearch)
                        HeaderActionButton(
                            label = stringResource(R.string.settings),
                            onClick = onOpenSettings,
                        ) {
                            ProfileAvatar(avatarUrl = avatarUrl, modifier = Modifier.size(38.dp))
                        }
                    },
                )
                if (backdrop != null) {
                    Column(
                        Modifier.align(Alignment.CenterHorizontally).adaptiveContentWidth(maxWidth = 860.dp)
                            .fillMaxWidth().background(MaterialTheme.colorScheme.background).safeHorizontalContentPadding(),
                    ) {
                        StatsSummary()
                    }
                }
            }
        },
    ) { scaffoldPadding ->
        if (uiState.isLoading) {
            Column(Modifier.fillMaxSize().padding(scaffoldPadding).safeHorizontalContentPadding()) {
                HeaderRow(
                    displayUsername = uiState.username.ifBlank { "On this device" },
                    viewModel = viewModel,
                )
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    com.lastwave.app.ui.common.ExpressiveLoadingIndicator(message = "Loading your listening history")
                }
            }
            return@Scaffold
        }

        Box(
            modifier = Modifier.fillMaxSize()
                .padding(top = if (backdrop == null) scaffoldPadding.calculateTopPadding() else 0.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .adaptiveContentWidth(maxWidth = 860.dp)
                    .safeHorizontalContentPadding()
                    .nestedScroll(statsScrollConnection),
            ) {
            if (backdrop == null) StatsSummary()
            val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = viewModel::refresh,
                state = pullState,
                indicator = {
                    androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.LoadingIndicator(
                        state = pullState,
                        isRefreshing = uiState.isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter)
                            .padding(top = if (backdrop != null) scaffoldPadding.calculateTopPadding() else 0.dp),
                    )
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                LaunchedEffect(listState, uiState.allTracks.size) {
                    snapshotFlowNearEnd(listState) { viewModel.loadNextPage() }
                }

                val musicPlayer = com.lastwave.app.ui.player.LocalMusicPlayer.current
                // Scrobbles are history, not a playlist: a tap starts YTM's radio for that song.
                // Queueing the rows replayed everything heard over the last days.
                val playRow: (Int) -> Unit = { rowIndex ->
                    (rows.getOrNull(rowIndex) as? HomeRow.Track)?.track?.let { track ->
                        musicPlayer.play(
                            com.lastwave.app.playback.PlayableTrack(
                                title = track.name,
                                artist = track.artist,
                                artworkUrl = track.artworkUrl,
                                videoId = track.videoId,
                            ),
                            sourceLabel = "Home",
                        )
                    }
                }
                // Content keys without the row index. Suffixing the index made
                // every key shift by one whenever a scrobble or now-playing row
                // landed on top, so the list threw away and rebuilt every
                // visible row (covers flashed, scroll jumped). Duplicates (the
                // same track scrobbled twice in a second) get an occurrence
                // counter instead, which stays stable as rows are prepended.
                val rowKeys = remember(rows) {
                    val seen = HashMap<String, Int>(rows.size)
                    Array(rows.size) { i ->
                        val base = when (val row = rows[i]) {
                            is HomeRow.DateHeader -> "date_${row.label}"
                            is HomeRow.Track -> if (row.track.isNowPlaying) {
                                "nowplaying_${row.track.key}"
                            } else {
                                "track_${row.track.key}_${row.track.timestampMillis}"
                            }
                            is HomeRow.Album -> "album_${row.album.artist}_${row.album.name}"
                            is HomeRow.Artist -> "artist_${row.artist.name}"
                        }
                        val n = seen[base] ?: 0
                        seen[base] = n + 1
                        if (n == 0) base else "${base}#$n"
                    }
                }
                // Long-press (deep press) on a track row opens the mini tray;
                // the 3-dot button keeps opening the full menu sheet.
                var miniTrayRowIndex by remember { mutableStateOf<Int?>(null) }

                // The title and rows share one continuous surface. Record the
                // uncut list for glass before clipping it behind the pinned heading.
                val listTop = if (backdrop != null) scaffoldPadding.calculateTopPadding() else 0.dp
                var headingPx by remember { mutableIntStateOf(0) }
                val headingHeight = with(LocalDensity.current) { headingPx.toDp() }
                Box(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("stats_container")
                        .roundedViewport(top = listTop, radius = 28.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    LazyColumn(
                        overscrollEffect = null,
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 8.dp,
                            end = 8.dp,
                            top = listTop + headingHeight,
                            bottom = FloatingNavDefaults.contentBottomPadding(),
                        ),
                        modifier = Modifier.fillMaxSize().testTag("stats")
                            .roundedViewport(top = listTop + headingHeight, gutter = 8.dp)
                            .liquidGlassSource(backdrop)
                            .elasticEdges(refresh = true),
                    ) {
                        itemsIndexed(
                            rows,
                            key = { index, _ -> rowKeys.getOrNull(index) ?: index.toString() },
                            contentType = { _, row ->
                                when (row) {
                                    is HomeRow.DateHeader -> "date"
                                    is HomeRow.Track -> "track"
                                    is HomeRow.Album -> "album"
                                    is HomeRow.Artist -> "artist"
                                }
                            },
                        ) { rowIndex, row ->
                            Box {
                                when (row) {
                                    is HomeRow.DateHeader -> DateHeaderRow(row.label)
                                    is HomeRow.Track -> TrackRow(
                                        track = row.track,
                                        badge = row.badge,
                                        onClick = { playRow(rowIndex) },
                                        onLongClick = { miniTrayRowIndex = rowIndex },
                                        onMenuClick = { menuTrack = row.track },
                                    )
                                    is HomeRow.Album -> AlbumRow(
                                        album = row.album,
                                        badge = row.badge,
                                        onClick = {
                                            artistAlbumNavigator.openAlbum(
                                                title = row.album.name,
                                                artist = row.album.artist,
                                                browseId = "", // The room DB doesn't have browseId for HomeAlbum easily accessible here unless we added it, but HomeAlbum has no browseId field. It will search.
                                            )
                                        }
                                    )
                                    is HomeRow.Artist -> ArtistRow(
                                        artist = row.artist,
                                        badge = row.badge,
                                        onClick = {
                                            artistAlbumNavigator.openArtist(
                                                name = row.artist.name,
                                                browseId = "", // Will search by name
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        if (rows.isEmpty()) {
                            item(key = "empty", contentType = "empty") {
                                Box(
                                    Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(stringResource(R.string.home_no_tracks), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    Column(
                        Modifier.fillMaxWidth().padding(top = listTop)
                            .testTag("stats_heading")
                            .onSizeChanged { headingPx = it.height }
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                    ) { ListHeading() }

                    miniTrayRowIndex?.let { trayIndex ->
                        (rows.getOrNull(trayIndex) as? HomeRow.Track)?.let { trayRow ->
                            TrackMiniTraySheet(
                                data = TrackMiniTrayData(
                                    title = trayRow.track.name,
                                    artist = trayRow.track.artist,
                                    artworkUrl = trayRow.track.artworkUrl,
                                    sourceLabel = "Home",
                                    onPlay = { playRow(trayIndex) },
                                ),
                                onDismiss = { miniTrayRowIndex = null },
                            )
                        }
                    }
                }
            }
        }
    }
    }

    menuTrack?.let { track ->
        com.lastwave.app.ui.common.TrackContextMenuSheet(
            target = com.lastwave.app.ui.common.TrackMenuTarget.Track(track.name, track.artist, track.artworkUrl.orEmpty()),
            capabilities = com.lastwave.app.ui.common.TrackMenuCapabilities(showDeleteScrobble = true),
            playbackSourceLabel = "Home",
            onDismiss = { menuTrack = null },
        )
    }

    if (showJamSheet) {
        com.lastwave.app.ui.jam.LastWaveJamSheet(
            viewModel = jamViewModel,
            onDismiss = { showJamSheet = false },
        )
    }
}

internal suspend fun snapshotFlowNearEnd(listState: LazyListState, onNearEnd: () -> Unit) {
    snapshotFlow {
        val info = listState.layoutInfo
        val total = info.totalItemsCount
        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
        total > 0 && lastVisible >= total - 5
    }.collect { isNear -> if (isNear) onNearEnd() }
}

@dagger.hilt.android.lifecycle.HiltViewModel
class ArtistAlbumNavBridgeHome @javax.inject.Inject constructor(
    val navigator: com.lastwave.app.ui.navigation.ArtistAlbumNavigator
) : androidx.lifecycle.ViewModel()
