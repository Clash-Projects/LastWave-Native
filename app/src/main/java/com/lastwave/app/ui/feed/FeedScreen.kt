package com.lastwave.app.ui.feed

import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.ui.skin.LocalSkinCorners
import com.lastwave.app.ui.common.PredictiveBackScreen
import com.lastwave.app.playback.toPlayableTrack
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Mic
import com.lastwave.app.data.music.toYouTubeMusicTrack
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Whatshot
import com.lastwave.app.ui.sdui.OnHomePreview
import com.lastwave.app.ui.sdui.SduiRefresh
import com.lastwave.app.ui.sdui.SduiSlot
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.layout.onSizeChanged
import com.lastwave.app.ui.theme.liquidGlassSource
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.SharedFlow
import com.lastwave.app.ui.navigation.FEED_TAP_DEBOUNCE_MS
import com.lastwave.app.ui.navigation.FeedTapAction
import com.lastwave.app.ui.navigation.resolveFeedTapAction
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import com.lastwave.app.R
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.feed.cards.CardTokens
import com.lastwave.app.ui.feed.cards.CardTextArea
import com.lastwave.app.ui.feed.cards.rememberSquareCardWidth
import com.lastwave.app.ui.feed.cards.rememberWideCardWidth
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.data.feed.FeedAlbum
import com.lastwave.app.data.feed.FeedArtist
import com.lastwave.app.data.feed.FeedQuickTile
import com.lastwave.app.data.feed.FeedSpotlight
import com.lastwave.app.util.ArtistHelper
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.local.HomeSection
import com.lastwave.app.data.local.DEFAULT_SECTION_ORDER
import com.lastwave.app.ui.settings.HOME_CHIPS_SECTION
import com.lastwave.app.ui.settings.areAllHomeSectionsHidden
import com.lastwave.app.ui.settings.shouldRequestNextHomePage
import com.lastwave.app.data.model.RecentTrack
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.HomeChip
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.LastWaveBrand
import com.lastwave.app.ui.common.ExpressiveGroupTrackRow
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.common.HeaderActionButton
import com.lastwave.app.ui.common.HeaderActionIcon
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMiniTrayData
import com.lastwave.app.ui.common.TrackMiniTraySheet
import com.lastwave.app.ui.common.WindowSizeClass
import com.lastwave.app.ui.common.rememberWindowSizeClass
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.safeHorizontalContentPadding
import com.lastwave.app.ui.navigation.ArtistAlbumNavigator
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.player.PlayingWaveBars
import com.lastwave.app.ui.shell.FloatingNavDefaults
import com.lastwave.app.ui.podcast.PodcastShowRow

private fun LazyListScope.feedSectionItem(
    key: Any,
    contentType: Any?,
    content: @Composable LazyItemScope.() -> Unit,
) {
    item(key = key, contentType = contentType) {
        Box(Modifier.fillMaxWidth()) { content() }
    }
}



@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenGenres: () -> Unit = {},
    onOpenFeedPlaylist: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenNewReleases: () -> Unit = {},
    onOpenPodcasts: () -> Unit = {},
    onOpenPodcastShow: (String) -> Unit = {},
    onOpenYouTubeLogin: () -> Unit = {},
    feedTapEvents: SharedFlow<Unit>? = null,
    tipEligible: Boolean = false,
    viewModel: FeedViewModel = hiltViewModel(),
    artistAlbumNavigator: ArtistAlbumNavigator = hiltViewModel<ArtistAlbumNavBridgeFeed>().navigator,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val musicRecommendations = remember(state.chipShelves) {
        state.chipShelves.asSequence()
            .flatMap { it.items.asSequence() }
            .filterIsInstance<HomeShelfItem.Track>()
            .map { it.track }
            .toList()
    }
    val discoveryTracks by viewModel.discoveryTracks.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) viewModel.onVisible()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val musicPlayer = LocalMusicPlayer.current
    val context = LocalContext.current
    val playbackState by musicPlayer.listPlaybackState.collectAsStateWithLifecycle()
    var menuTrack by remember { mutableStateOf<YouTubeMusicTrack?>(null) }
    // Long-press (deep press) mini tray â€” 3-dot buttons keep the full sheet.
    var miniTrayTrack by remember { mutableStateOf<TrackMiniTrayData?>(null) }
    // Sections hidden via Settings â†’ Home sections.
    val hiddenSections by viewModel.hiddenHomeSections.collectAsStateWithLifecycle()
    val ytHidden by viewModel.ytMusicHiddenSections.collectAsStateWithLifecycle()
    val ytOrder by viewModel.ytMusicSectionsOrder.collectAsStateWithLifecycle()
    val homeSectionsOrder by viewModel.homeSectionsOrder.collectAsStateWithLifecycle()
    val pinnedHomeSections by viewModel.pinnedHomeSections.collectAsStateWithLifecycle()
    val showUnlistedShelves by viewModel.showUnlistedHomeShelves.collectAsStateWithLifecycle()
    val compactQuickAccess by viewModel.compactQuickAccess.collectAsStateWithLifecycle()
    // Only configurable sections count: a shelf stored in the saved order (an old pin)
    // is not a Home sections switch, so it must not bypass "Show other YouTube Music shelves".
    val listedHomeSectionIds = remember { homeSectionAllowlist() }
    var sectionMenuTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    val podcastsEnabled by viewModel.podcastsEnabled.collectAsStateWithLifecycle()
    val topGenres by viewModel.topGenres.collectAsStateWithLifecycle()
    val previewQueues by viewModel.previewQueues.collectAsStateWithLifecycle()
    fun isSectionVisible(section: HomeSection) = section.id !in hiddenSections
    val allHiddenIds = remember(hiddenSections, ytHidden) {
        hiddenSections + ytHidden.map { "yt:$it" }.toSet()
    }
    val allSectionsHidden = remember(allHiddenIds) {
        areAllHomeSectionsHidden(allHiddenIds)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val showSynthetic = !state.isChipActive
    val quickDial = if (showSynthetic && isSectionVisible(HomeSection.QUICK_DIAL)) {
        viewModel.quickDial.collectAsStateWithLifecycle().value
    } else emptyList()
    val hasFeedContent = state.isChipActive || state.feedData.hasContent || quickDial.isNotEmpty()
    val listState = rememberLazyListState()
    var lastFeedTapMillis by remember { mutableLongStateOf(0L) }
    var isFeedTapRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(state.isRefreshing) {
        if (!state.isRefreshing) {
            isFeedTapRefreshing = false
        }
    }

    SduiRefresh(state.isRefreshing)

    OnHomePreview {
        if (state.selectedChip != null) viewModel.selectChip(null)
        listState.scrollToItem(0)
    }

    LaunchedEffect(feedTapEvents) {
        feedTapEvents?.collect {
            val now = System.currentTimeMillis()
            val isAtTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            val isChipSelected = state.selectedChip != null
            val isRefreshing = state.isRefreshing || isFeedTapRefreshing

            val action = resolveFeedTapAction(
                isChipSelected = isChipSelected,
                isAtTop = isAtTop,
                isOnHomeFeed = true,
                isRefreshing = isRefreshing,
                nowMs = now,
                lastTapMs = lastFeedTapMillis,
                debounceMs = FEED_TAP_DEBOUNCE_MS,
            )

            when (action) {
                FeedTapAction.DeselectChipAndRefresh -> {
                    lastFeedTapMillis = now
                    isFeedTapRefreshing = true
                    viewModel.selectChip(null)
                    listState.animateScrollToItem(0)
                    viewModel.refresh()
                }
                FeedTapAction.ScrollTopAndRefresh -> {
                    lastFeedTapMillis = now
                    isFeedTapRefreshing = true
                    listState.animateScrollToItem(0)
                    viewModel.refresh()
                }
                FeedTapAction.RefreshOnly -> {
                    lastFeedTapMillis = now
                    isFeedTapRefreshing = true
                    viewModel.refresh()
                }
                FeedTapAction.NavigateToFeed,
                FeedTapAction.Ignore -> { /* ignored */ }
            }
        }
    }
    val shouldLoadMore by remember(listState) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && last >= total - 3
        }
    }
    LaunchedEffect(shouldLoadMore, allSectionsHidden, state.pagedShelves.size, state.chipShelves.size, musicRecommendations.size, state.chipContinuationToken, state.selectedChip, state.isChipLoading, state.isLoading, state.isRefreshing) {
        val prefetchMusic = state.isMusicChipActive && musicRecommendations.size < 28 && state.musicRequestCount < 24
        val wantsNextPage = shouldRequestNextHomePage(
            nearListEnd = shouldLoadMore,
            prefetchMusic = prefetchMusic,
            allSectionsHidden = allSectionsHidden,
            isChipActive = state.isChipActive,
        )
        if (wantsNextPage && (!state.isLoading || state.isChipActive) && !state.isLoadingMore && !state.isRefreshing && !state.isChipLoading) {
            viewModel.loadMoreHomeShelves()
        }
    }
    val greeting = remember {
        when (java.time.LocalTime.now().hour) {
            in 5..11 -> context.getString(R.string.feed_greeting_morning)
            in 12..16 -> context.getString(R.string.feed_greeting_afternoon)
            in 17..21 -> context.getString(R.string.feed_greeting_evening)
            else -> context.getString(R.string.feed_greeting_night)
        }
    }
    val formattedDate = remember {
        try {
            java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM d"))
        } catch (_: Exception) { "" }
    }
    LaunchedEffect(state.error, hasFeedContent) {
        val error = state.error ?: return@LaunchedEffect
        if (hasFeedContent) {
            val result = snackbarHostState.showSnackbar(error, actionLabel = context.getString(R.string.feed_retry), withDismissAction = true)
            viewModel.dismissError()
            if (result == SnackbarResult.ActionPerformed) viewModel.refresh()
        }
    }
    @Composable
    fun FeedPage(state: FeedUiState, listState: androidx.compose.foundation.lazy.LazyListState) {
    val isPodcastsActive = state.selectedChip?.title.equals("Podcasts", ignoreCase = true)
    val podcastHeroScrollOffset by remember(listState) {
        derivedStateOf {
            val firstItem = listState.layoutInfo.visibleItemsInfo.firstOrNull()
            if (firstItem == null || firstItem.index > 0) {
                10000f
            } else {
                listState.firstVisibleItemScrollOffset.toFloat()
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (isPodcastsActive) {
            com.lastwave.app.ui.feed.cards.PodcastHeroBackground(
                backgroundUrl = state.chipBackgroundUrl,
                scrollOffsetY = { podcastHeroScrollOffset },
            )
        }

        // Liquid glass: the feed scrolls *under* the header so the glass has
        // real content to frost and refract. Previously the header sat above
        // the list in a Column and sampled only its own flat background, so
        // it read as a tinted bar. The list is the backdrop source and the
        // header a sibling on top of it (never inside it: no self-capture).
        // Without glass (or on the transparent Podcasts hero) the list keeps
        // starting below the header exactly as before.
        val feedGlass = com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported() && !isPodcastsActive
        val feedBackgroundColor = MaterialTheme.colorScheme.background.copy(alpha = 1f)
        val feedBackdrop = if (feedGlass) {
            com.lastwave.app.ui.theme.rememberLayerBackdrop {
                drawRect(feedBackgroundColor)
                drawContent()
            }
        } else null
        val useFeedGlass = feedGlass && feedBackdrop != null
        var topBarHeightPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val topBarHeight = with(androidx.compose.ui.platform.LocalDensity.current) { topBarHeightPx.toDp() }
        val listTopInset = if (useFeedGlass) topBarHeight else 0.dp
        val feedCornerDensity = androidx.compose.ui.platform.LocalDensity.current
        val feedCornerInsetPx = with(feedCornerDensity) { 8.dp.toPx() }
        val feedCornerRadiusPx = with(feedCornerDensity) { 28.dp.toPx() }
        val feedCornerTopPx = with(feedCornerDensity) { listTopInset.toPx() }
        val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .adaptiveContentWidth(maxWidth = 920.dp),
        ) {
            PullToRefreshBox(
                isRefreshing = state.isRefreshIndicatorVisible,
                onRefresh = viewModel::refresh,
                state = pullState,
                indicator = {
                    androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.LoadingIndicator(
                        state = pullState,
                        isRefreshing = state.isRefreshIndicatorVisible,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = listTopInset),
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = if (useFeedGlass) 0.dp else topBarHeight)
                    .then(
                        if (useFeedGlass && feedBackdrop != null) {
                            Modifier.liquidGlassSource(feedBackdrop)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (state.isLoading && !state.isChipActive && quickDial.isEmpty()) {
                Box(Modifier.padding(top = listTopInset)) { FeedLoadingSkeleton() }
            } else if (!hasFeedContent) {
                Box(Modifier.padding(top = listTopInset)) {
                FeedEmptyState(
                    message = if (state.error != null) {
                        "We couldn't load your recommendations. Try again, or find something in search."
                    } else {
                        "Search for a favorite or explore something new. Your music starts here."
                    },
                    onRetry = viewModel::loadFeed,
                    onOpenSearch = onOpenSearch,
                )
                }
            } else {
                val individualTopArtists = remember(state.feedData.topArtists) {
                    state.feedData.topArtists.flatMap { artist ->
                        val split = ArtistHelper.splitArtists(artist.name)
                        if (split.size <= 1) {
                            listOf(artist.copy(name = ArtistHelper.primaryArtist(artist.name)))
                        } else {
                            split.map { singleName ->
                                FeedArtist(
                                    name = singleName,
                                    browseId = if (singleName.equals(artist.name, ignoreCase = true)) artist.browseId else null,
                                    artworkUrl = artist.artworkUrl,
                                )
                            }
                        }
                    }.distinctBy { it.name.trim().lowercase() }
                }

                fun isShelfTitleHidden(title: String): Boolean {
                    val t = title.trim().lowercase()
                    if (t.isBlank()) return true
                    if ("yt:$title" in allHiddenIds || title in ytHidden || "yt:$t" in allHiddenIds || t in ytHidden) return true

                    // Check specific mapped toggles:
                    if (("new_releases" in hiddenSections || "yt:New releases" in allHiddenIds || ytHidden.any { it.contains("new release", ignoreCase = true) }) &&
                        t.contains("new release")
                    ) return true

                    if (("yt:Music video for you" in allHiddenIds || ytHidden.any { it.contains("music video", ignoreCase = true) }) &&
                        (t.contains("music video") || t.contains("music videos"))
                    ) return true

                    if (("mixed_for_you" in hiddenSections || "yt:Mixes to explore" in allHiddenIds || ytHidden.any { it.contains("mix", ignoreCase = true) }) &&
                        (t.contains("mixed for you") || t.contains("mixes for you") || t.contains("mixes to explore") || t.contains("mixes") || t.contains("mix"))
                    ) return true

                    if (("trending_charts" in hiddenSections || "yt:Trending songs for you" in allHiddenIds || ytHidden.any { it.contains("trend", ignoreCase = true) }) &&
                        (t.contains("trend") || t.contains("chart"))
                    ) return true

                    if (("because_you_listen_to" in hiddenSections || "yt:Similar to" in allHiddenIds || ytHidden.any { it.contains("similar", ignoreCase = true) }) &&
                        (t.contains("similar to") || t.contains("because you"))
                    ) return true

                    if (("jump_back_in" in hiddenSections || "yt:Listen again" in allHiddenIds || ytHidden.any { it.contains("listen again", ignoreCase = true) }) &&
                        (t.contains("listen again") || t.contains("jump back"))
                    ) return true

                    if (("quick_picks" in hiddenSections || ytHidden.any { it.contains("quick pick", ignoreCase = true) || it.contains("picked for you", ignoreCase = true) }) &&
                        (t.contains("quick pick") || t.contains("picked for you"))
                    ) return true

                    if (("albums_in_rotation" in hiddenSections || "yt:Album for you" in allHiddenIds || "yt:Albums for you" in allHiddenIds || ytHidden.any { it.contains("album", ignoreCase = true) }) &&
                        (t.contains("album for you") || t.contains("albums for you"))
                    ) return true

                    if (("yt:From the community" in allHiddenIds || ytHidden.any { it.contains("community", ignoreCase = true) }) &&
                        t.contains("community")
                    ) return true

                    if (("yt:Forgotten favorites" in allHiddenIds || ytHidden.any { it.contains("forgotten", ignoreCase = true) }) &&
                        t.contains("forgotten")
                    ) return true

                    if (("yt:From your library" in allHiddenIds || ytHidden.any { it.contains("library", ignoreCase = true) }) &&
                        t.contains("library")
                    ) return true

                    if (("yt:Heard in shorts" in allHiddenIds || ytHidden.any { it.contains("short", ignoreCase = true) }) &&
                        t.contains("short")
                    ) return true

                    if (("yt:Live performances" in allHiddenIds || ytHidden.any { it.contains("live", ignoreCase = true) }) &&
                        t.contains("live performance")
                    ) return true

                    if (("yt:Cover and remixes" in allHiddenIds || ytHidden.any { it.contains("cover", ignoreCase = true) || it.contains("remix", ignoreCase = true) }) &&
                        (t.contains("cover") || t.contains("remix"))
                    ) return true

                    if (("podcast_shelf" in hiddenSections || "podcasts" in hiddenSections) &&
                        t.contains("podcast")
                    ) return true

                    return ytHidden.any { h ->
                        val hl = h.trim().lowercase()
                        t == hl || t.startsWith(hl) || hl.startsWith(t)
                    }
                }

                fun isSectionIdHidden(id: String): Boolean {
                    // Greeting is the only structural row; every listed section is toggleable.
                    if (id == "hero_greeting" || id == "hero") return false
                    if (id in allHiddenIds || id in hiddenSections) return true
                    if (id == "new_releases" && ("new_releases" in hiddenSections || "yt:New releases" in allHiddenIds)) return true
                    if (id.startsWith("yt:")) {
                        val ytTitle = id.removePrefix("yt:").trim()
                        return isShelfTitleHidden(ytTitle)
                    }
                    return false
                }

                // Deduplicate / merge duplicate sections:
                val ytNewReleasesShelf = remember(state.feedData.nativeShelves) {
                    state.feedData.nativeShelves.firstOrNull {
                        it.title.contains("new release", ignoreCase = true)
                    }
                }
                val combinedNewReleases = remember(state.feedData.newReleases, ytNewReleasesShelf) {
                    feedNewReleases(state.feedData)
                }

                val ytQuickPicksShelf = remember(state.feedData.nativeShelves) {
                    state.feedData.nativeShelves.firstOrNull {
                        it.title.contains("quick pick", ignoreCase = true) || it.title.contains("picked for you", ignoreCase = true)
                    }
                }
                val combinedQuickPicks = remember(state.feedData.quickPicks, ytQuickPicksShelf) {
                    feedQuickPicks(state.feedData)
                }
                val completedFeed = if (state.isFeedUpdating) null else state.lastCompletedFeed
                val currentQuickPicks = remember(completedFeed, combinedQuickPicks) {
                    completedFeed?.let(::feedQuickPicks) ?: combinedQuickPicks
                }
                val currentNewReleases = remember(completedFeed, combinedNewReleases) {
                    completedFeed?.let(::feedNewReleases) ?: combinedNewReleases
                }

                val remainingNativeShelves = remember(
                    state.feedData.nativeShelves, ytNewReleasesShelf, ytQuickPicksShelf,
                    allHiddenIds, ytHidden, allSectionsHidden, listedHomeSectionIds, showUnlistedShelves,
                ) {
                    if (allSectionsHidden) {
                        emptyList()
                    } else {
                        state.feedData.nativeShelves.filter { shelf ->
                            shelf !== ytNewReleasesShelf &&
                                shelf !== ytQuickPicksShelf &&
                                shelf.items.isNotEmpty() &&
                                isHomeSectionAllowed("yt:${shelf.title}", listedHomeSectionIds, showUnlistedShelves) &&
                                !isSectionIdHidden("yt:${shelf.title}") &&
                                !isShelfTitleHidden(shelf.title)
                        }
                    }
                }

                val remainingShelfKeys = remember(remainingNativeShelves) {
                    remainingNativeShelves.map { "yt:${it.title}" }
                }
                // Maps a "yt:<title>" section key to its shelf. Blank titles are skipped,
                // otherwise the contains() match below would match everything.
                val resolveNativeShelf: (String) -> HomeShelf? = remember(remainingNativeShelves) {
                    val normalized = remainingNativeShelves
                        .map { it.title.trim().lowercase() to it }
                        .filter { (title, _) -> title.isNotEmpty() }
                    val byTitle = normalized.toMap()
                    val resolver: (String) -> HomeShelf? = { sectionKey ->
                        val target = sectionKey.removePrefix("yt:").trim().lowercase()
                        if (target.isEmpty()) {
                            null
                        } else {
                            byTitle[target] ?: normalized.firstOrNull { (title, _) ->
                                title.contains(target) || target.contains(title)
                            }?.second
                        }
                    }
                    resolver
                }

                val quickTiles = remember(state.feedData.quickTiles, state.feedData.isYtConnected) {
                    if (state.feedData.isYtConnected) {
                        state.feedData.quickTiles
                    } else {
                        state.feedData.quickTiles.filter {
                            it.collection != "yt_liked" && it.collection != "yt_recent" &&
                                it.playlistId != "yt_liked" && it.playlistId != "yt_recent"
                        }
                    }
                }

                val displayTags = remember(topGenres) {
                    topGenres.ifEmpty {
                        listOf("Rock", "Indie", "Pop", "Electronic", "Hip-Hop", "R&B", "Synthwave", "Alternative")
                    }
                }
                var hasShownDiscovery by remember(state.feedData.userName, state.feedData.ytAccountName, state.feedData.isYtConnected) {
                    mutableStateOf(false)
                }
                if (discoveryTracks.isNotEmpty() && !hasShownDiscovery) {
                    SideEffect { hasShownDiscovery = true }
                }

                val showInitialPlaceholders = showSynthetic && state.isFeedUpdating && state.feedData.lastUpdatedMillis == 0L
                val isSectionAvailable: (String) -> Boolean = { key ->
                    when {
                        key == "hero_greeting" -> false
                        key == "infinite_radio" -> showSynthetic && (combinedQuickPicks.isNotEmpty() || showInitialPlaceholders)
                        key == "quick_tiles" -> showSynthetic && (quickTiles.isNotEmpty() || showInitialPlaceholders)
                        key == "quick_dial" -> quickDial.isNotEmpty()
                        key == "taste_strip" -> showSynthetic && displayTags.isNotEmpty()
                        key == "discover_new_music" -> showSynthetic && (discoveryTracks.isNotEmpty() || hasShownDiscovery)
                        key == "preview_queues" -> showSynthetic && previewQueues.isNotEmpty()
                        key == "quick_picks" -> showSynthetic && combinedQuickPicks.isNotEmpty()
                        key == "because_you_listen_to" -> showSynthetic && state.feedData.becauseYouListenTo?.items?.isNotEmpty() == true
                        key == "fresh_finds" -> showSynthetic && state.feedData.freshFinds.isNotEmpty()
                        key == "jump_back_in" -> showSynthetic && state.feedData.jumpBackIn.isNotEmpty()
                        key == "mixed_for_you" || key == "mixes" -> showSynthetic && state.feedData.mixes.isNotEmpty()
                        key == "spotlight_hero" || key == "spotlight" -> showSynthetic && state.feedData.spotlight != null
                        key == "top_artists" -> showSynthetic && individualTopArtists.isNotEmpty()
                        key == "heavy_rotation" -> showSynthetic && state.feedData.heavyRotation.isNotEmpty()
                        key == "albums_in_rotation" || key == "albums" -> showSynthetic && state.feedData.recentAlbums.isNotEmpty()
                        key == "trending_charts" || key == "charts" -> showSynthetic && state.feedData.charts.isNotEmpty()
                        key == "new_releases" -> showSynthetic && combinedNewReleases.isNotEmpty()
                        key == "podcast_shelf" || key == "podcasts" -> showSynthetic && podcastsEnabled && state.feedData.podcastShows.isNotEmpty()
                        key.startsWith("yt:") -> resolveNativeShelf(key) != null
                        else -> false
                    }
                }

                // Sections render the moment their data lands, in their configured
                // order. Holding them until the whole feed finished kept everything
                // below My genres behind a spinner for the slowest fetch (10 s+).
                val (orderedFeedSections, ytShelfBySectionKey) = remember(
                    showSynthetic, allHiddenIds, pinnedHomeSections, homeSectionsOrder, quickDial.isNotEmpty(),
                    quickTiles, podcastsEnabled, state.feedData.podcastShows, displayTags, previewQueues,
                    combinedQuickPicks, discoveryTracks, hasShownDiscovery, state.feedData.becauseYouListenTo,
                    state.feedData.freshFinds, state.feedData.jumpBackIn, state.feedData.mixes,
                    individualTopArtists, state.feedData.heavyRotation, state.feedData.recentAlbums,
                    state.feedData.charts, combinedNewReleases, showInitialPlaceholders,
                    remainingNativeShelves, resolveNativeShelf, state.feedData.spotlight,
                ) {
                    if (state.isChipActive) return@remember emptyList<String>() to emptyMap<String, HomeShelf>()

                    // cache so each yt: key is resolved once
                    val ytResolved = HashMap<String, HomeShelf?>()
                    fun ytShelf(key: String): HomeShelf? =
                        if (key in ytResolved) ytResolved[key] else resolveNativeShelf(key).also { ytResolved[key] = it }

                    val allCandidateKeys = (DEFAULT_SECTION_ORDER + homeSectionsOrder + remainingShelfKeys).distinct()
                    val candidateKeys = allCandidateKeys.filter { key ->
                        key != "hero_greeting" && !isSectionIdHidden(key)
                    }
                    val baseOrder = if (homeSectionsOrder.isNotEmpty()) homeSectionsOrder else DEFAULT_SECTION_ORDER
                    val sorted = candidateKeys.sortedWith(compareBy { key ->
                        val exact = baseOrder.indexOf(key)
                        if (exact >= 0 || key == "quick_dial") exact else {
                            val ytIdx = baseOrder.indexOfFirst { bo ->
                                bo.equals(key, ignoreCase = true) ||
                                    (bo.startsWith("yt:") && key.startsWith("yt:") &&
                                     bo.removePrefix("yt:").trim().equals(key.removePrefix("yt:").trim(), ignoreCase = true))
                            }
                            if (ytIdx >= 0) ytIdx else 999
                        }
                    })
                    val (pinned, unpinned) = sorted.partition { it in pinnedHomeSections }
                    val ordered = pinned + unpinned
                    val available = ordered.filter { key ->
                        if (key.startsWith("yt:")) ytShelf(key) != null else isSectionAvailable(key)
                    }

                    // Two keys can point at the same shelf (old saved key vs live title,
                    // different case, fuzzy match). Keep one per shelf, exact title first.
                    // Rendering the same shelf twice crashed the LazyColumn (duplicate key).
                    fun isExactKey(key: String, shelf: HomeShelf) =
                        key.removePrefix("yt:").trim().lowercase() == shelf.title.trim().lowercase()
                    val winnerByShelf = HashMap<String, String>()
                    for (key in available) {
                        if (!key.startsWith("yt:")) continue
                        val shelf = ytShelf(key) ?: continue
                        val shelfId = shelf.title.trim().lowercase()
                        val current = winnerByShelf[shelfId]
                        if (current == null || (isExactKey(key, shelf) && !isExactKey(current, shelf))) {
                            winnerByShelf[shelfId] = key
                        }
                    }
                    val winners = winnerByShelf.values.toHashSet()
                    val sections = available.filter { key -> !key.startsWith("yt:") || key in winners }
                    sections to winners.associateWith { key -> ytShelf(key)!! }
                }

                val visiblePagedShelfKeys = remember(
                    state.pagedShelves, allHiddenIds, ytHidden, state.isChipActive, allSectionsHidden,
                    listedHomeSectionIds, showUnlistedShelves,
                ) {
                    if (state.isChipActive || allSectionsHidden) emptyList()
                    else {
                        state.pagedShelves.mapIndexedNotNull { shelfIndex, shelf ->
                            val pagedKey = "yt:${shelf.title}"
                            if (shelf.items.isNotEmpty() &&
                                isHomeSectionAllowed(pagedKey, listedHomeSectionIds, showUnlistedShelves) &&
                                !isSectionIdHidden(pagedKey) && !isShelfTitleHidden(shelf.title)
                            ) {
                                "paged_shelf_${shelfIndex}_${shelf.title}"
                            } else null
                        }
                    }
                }

                val pagedShelvesByKey = remember(state.pagedShelves) {
                    state.pagedShelves.mapIndexed { index, shelf -> "paged_shelf_${index}_${shelf.title}" to shelf }.toMap()
                }
                // Only lift the dial above the fixed rows when it leads the user's section order.
                val dialAtTop = orderedFeedSections.firstOrNull() == "quick_dial" && (
                    "quick_dial" in pinnedHomeSections || "quick_dial" !in homeSectionsOrder ||
                        homeSectionsOrder.firstOrNull { it != HOME_CHIPS_SECTION } == "quick_dial"
                    )
                val allContainerKeys = remember(orderedFeedSections, visiblePagedShelfKeys, dialAtTop) {
                    val sections = if (dialAtTop) orderedFeedSections.drop(1) else orderedFeedSections
                    (sections + visiblePagedShelfKeys).distinct()
                }

                val isHeroGreetingVisible = showSynthetic && !allSectionsHidden

                val spotlightIndex = allContainerKeys.indexOf("spotlight_hero")
                val skinCorners = LocalSkinCorners.current
                val getContainerShape: (String) -> RoundedCornerShape = { key ->
                    val index = allContainerKeys.indexOf(key)
                    if (index == -1) {
                        skinCorners.single(0.dp)
                    } else {
                        val isFirst = index == 0
                        val isLast = index == allContainerKeys.size - 1
                        val isBeforeSpotlight = spotlightIndex != -1 && index == spotlightIndex - 1
                        val isAfterSpotlight = spotlightIndex != -1 && index == spotlightIndex + 1

                        val topRadius = if (isFirst || isAfterSpotlight) 28.dp else 0.dp
                        val bottomRadius = if (isLast || isBeforeSpotlight) 28.dp else 0.dp

                        skinCorners.corners(topRadius, topRadius, bottomRadius, bottomRadius)
                    }
                }

                val hasAnyFeedSections = if (allSectionsHidden) false else showSynthetic || allContainerKeys.isNotEmpty()

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .safeHorizontalContentPadding()
                        // A generic Shape here promoted the whole scrolling viewport to an
                        // offscreen layer: frames re-recorded and re-uploaded its sections
                        // instead of drawing straight to the window. Mask the rounded top
                        // corners at draw time instead, with or without glass (top = 0
                        // when the list starts below the header).
                        .drawWithContent {
                            drawContent()
                            val left = feedCornerInsetPx
                            val right = size.width - feedCornerInsetPx
                            val top = feedCornerTopPx
                            if (right <= left || size.height <= top) return@drawWithContent
                            val radius = feedCornerRadiusPx
                                .coerceAtMost((right - left) / 2f)
                                .coerceAtMost(size.height - top)
                            if (radius <= 0f) return@drawWithContent
                            val mask = feedBackgroundColor
                            drawRect(mask, Offset.Zero, Size(left, top + radius))
                            // No band above `top`: the content there is what the glass
                            // header refracts. Masking it left the glass a flat bar.
                            val topLeft = Path().apply {
                                moveTo(left, top)
                                lineTo(left, top + radius)
                                arcTo(
                                    Rect(left, top, left + 2f * radius, top + 2f * radius),
                                    180f,
                                    90f,
                                    false,
                                )
                                close()
                            }
                            drawPath(topLeft, mask)
                            // Right gutter and corner as ONE path. As a rect plus a
                            // corner path they met along x = right, and the two
                            // antialiased edges left a hairline of feed showing through.
                            val topRight = Path().apply {
                                moveTo(right, 0f)
                                lineTo(size.width, 0f)
                                lineTo(size.width, top + radius)
                                lineTo(right, top + radius)
                                arcTo(
                                    Rect(right - 2f * radius, top, right, top + 2f * radius),
                                    0f,
                                    -90f,
                                    false,
                                )
                                lineTo(right, top)
                                close()
                            }
                            drawPath(topRight, mask)
                        },
                    contentPadding = PaddingValues(
                        bottom = FloatingNavDefaults.contentBottomPadding(),
                        top = 8.dp + listTopInset,
                    ),
                    verticalArrangement = Arrangement.Top,
                ) {
                    if (state.isChipActive) {
                        if (state.isChipLoading) {
                            item(key = "chip_loading_skeleton", contentType = "shelf") {
                                if (state.isMusicChipActive && state.isRefreshIndicatorVisible) {
                                    Spacer(Modifier.height(128.dp))
                                } else if (state.isMusicChipActive) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().height(128.dp).padding(16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ExpressiveInlineLoadingIndicator(size = 52.dp)
                                    }
                                } else HomeContainerSection(shape = SkinCornerShape(28.dp)) {
                                    Column(verticalArrangement = Arrangement.spacedBy(CardTokens.sectionGap)) {
                                        com.lastwave.app.ui.feed.cards.ShelfSquareSkeletonRow(
                                            cardWidth = com.lastwave.app.ui.feed.cards.rememberSquareCardWidth(),
                                        )
                                        com.lastwave.app.ui.feed.cards.ShelfWideSkeletonRow(
                                            cardWidth = com.lastwave.app.ui.feed.cards.rememberWideCardWidth(),
                                        )
                                    }
                                }
                            }
                        } else if (state.isMusicChipActive) {
                            if (musicRecommendations.isEmpty() && state.chipContinuationToken != null) {
                                item(key = "music_discovery_loading", contentType = "loading") {
                                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                        ExpressiveInlineLoadingIndicator(size = 36.dp)
                                    }
                                }
                            }
                            if (musicRecommendations.isEmpty() && state.chipContinuationToken == null) {
                                item(key = "music_empty_state", contentType = "empty_state") {
                                    Text(
                                        text = stringResource(R.string.feed_music_no_songs),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                            itemsIndexed(
                                items = musicRecommendations,
                                key = { _, track -> "music_${track.videoId}" },
                                contentType = { _, _ -> "music_track" },
                            ) { index, track ->
                                ExpressiveGroupTrackRow(
                                    title = track.title,
                                    isExplicit = track.isExplicit,
                                    subtitle = track.artist,
                                    position = groupPositionFor(index, musicRecommendations.size),
                                    onClick = { viewModel.playTracksQueue(musicRecommendations, index, "Music") },
                                    onLongClick = { miniTrayTrack = trackTray(track, "Music", viewModel::playTrack) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 1.5.dp),
                                    queueTrack = { track.toPlayableTrack() },
                                    leading = {
                                        ArtworkImage(
                                            name = track.title,
                                            artist = track.artist,
                                            embeddedUrl = track.artworkUrl,
                                            fallbackIcon = Icons.Rounded.MusicNote,
                                            modifier = Modifier.size(48.dp).clip(SkinCornerShape(12.dp)),
                                        )
                                    },
                                )
                            }
                        } else if (state.chipShelves.isEmpty()) {
                            item(key = "chip_empty_state", contentType = "shelf") {
                                HomeContainerSection(shape = SkinCornerShape(28.dp)) {
                                    PodcastGuestEmptyState(
                                        onLoginClick = onOpenYouTubeLogin,
                                    )
                                }
                            }
                        } else {
                            for ((shelfIndex, shelf) in state.chipShelves.withIndex()) {
                                if (shelf.items.isEmpty()) continue
                                item(key = "chip_shelf_${shelfIndex}_${shelf.title}", contentType = "shelf") {
                                    HomeContainerSection(
                                        shape = SkinCornerShape(
                                            topStart = if (shelfIndex == 0) 28.dp else 0.dp,
                                            topEnd = if (shelfIndex == 0) 28.dp else 0.dp,
                                            bottomStart = if (shelfIndex == state.chipShelves.size - 1) 28.dp else 0.dp,
                                            bottomEnd = if (shelfIndex == state.chipShelves.size - 1) 28.dp else 0.dp,
                                        ),
                                    ) {
                                        HomeShelfCard(
                                            shelf = shelf,
                                            onPlayTrack = { track, title -> viewModel.playTrack(track, title) },
                                            onPlayTracksQueue = { tracks, idx, title -> viewModel.playTracksQueue(tracks, idx, title) },
                                            onShuffleTracksQueue = { tracks, title -> viewModel.shuffleTracksQueue(tracks, title) },
                                            onEnqueueTracksQueue = { tracks, title -> viewModel.enqueueTracks(tracks, title) },
                                            onOpenFeedPlaylist = onOpenFeedPlaylist,
                                            onOpenAlbum = { title, artist, id -> artistAlbumNavigator.openAlbum(title, artist, id) },
                                            onTrackLongClick = { tray -> miniTrayTrack = tray },
                                            onPlayPlaylist = viewModel::playPlaylistSummary,
                                            onTrackMenu = { menuTrack = it },
                                            onOpenPodcastShow = onOpenPodcastShow,
                                            onPlayPodcastEpisode = { ep, q, title -> viewModel.playPodcastEpisode(ep, q, title) },
                                            onHeaderLongClick = { title -> sectionMenuTarget = "yt:$title" to title },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        if (isHeroGreetingVisible) {
                            item(key = "hero_greeting", contentType = "hero_greeting") {
                                ExpressiveGreetingHeader(
                                    greeting = greeting,
                                    formattedDate = formattedDate,
                                )
                            }
                        }
                        // Always in the list, so a campaign that arrives late grows in place instead of jumping in.
                        item(key = "sdui_home", contentType = "sdui_home") {
                            SduiSlot("home", PaddingValues(start = 8.dp, end = 8.dp, bottom = 4.dp))
                        }

                        fun quickDialItem() {
                            feedSectionItem(key = "quick_dial", contentType = "quick_dial") {
                                val title = stringResource(R.string.feed_quick_dial)
                                QuickDial(
                                    tracks = quickDial,
                                    title = title,
                                    onPlay = { index -> musicPlayer.playQueue(quickDial, index, sourceLabel = title) },
                                    onHeaderLongClick = { sectionMenuTarget = "quick_dial" to title },
                                    shape = if (dialAtTop) SkinCornerShape(28.dp) else getContainerShape("quick_dial"),
                                )
                            }
                        }
                        if (dialAtTop) quickDialItem()

                        fun infiniteRadioItem() {
                            feedSectionItem(key = "infinite_radio", contentType = "infinite_radio") {
                                val shape = getContainerShape("infinite_radio")
                                if (combinedQuickPicks.isEmpty()) {
                                    InfiniteRadioLoadingSkeleton(shape = shape)
                                } else {
                                    InfiniteRadioHero(
                                        quickPicks = currentQuickPicks,
                                        onPlay = viewModel::playInfiniteRadio,
                                        shape = shape,
                                    )
                                }
                            }
                        }

                        fun quickTilesItem() {
                            feedSectionItem(key = "quick_tiles", contentType = "quick_tiles") {
                                HomeContainerSection(
                                    shape = getContainerShape("quick_tiles"),
                                ) {
                                    val quickAccessTitle = stringResource(R.string.feed_quick_access)
                                    FeedSectionHeader(
                                        title = quickAccessTitle,
                                        onLongClick = { sectionMenuTarget = "quick_tiles" to quickAccessTitle },
                                    )
                                    val ytNotice = when {
                                        state.feedData.ytAuthExpired -> "YouTube Music sign-in expired. Sign in again to refresh history and likes."
                                        state.feedData.ytHistoryError != null && state.feedData.ytLikedError != null ->
                                            "Couldn't load YouTube Music history or liked songs."
                                        state.feedData.ytHistoryError != null -> state.feedData.ytHistoryError
                                        state.feedData.ytLikedError != null -> state.feedData.ytLikedError
                                        else -> null
                                    }
                                    if (state.feedData.isYtConnected && ytNotice != null) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Surface(
                                            shape = SkinCornerShape(14.dp),
                                            color = if (state.feedData.ytAuthExpired) {
                                                MaterialTheme.colorScheme.errorContainer
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(
                                                    text = ytNotice,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (state.feedData.ytAuthExpired) {
                                                        MaterialTheme.colorScheme.onErrorContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSecondaryContainer
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                )
                                                com.lastwave.app.ui.theme.ThemedTextButton(
                                                    onClick = {
                                                        if (state.feedData.ytAuthExpired) onOpenYouTubeLogin()
                                                        else viewModel.refresh()
                                                    },
                                                ) {
                                                    Text(if (state.feedData.ytAuthExpired) "Sign in" else stringResource(R.string.fpd_retry))
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    if (quickTiles.isEmpty()) QuickTilesLoadingSkeleton(compact = compactQuickAccess) else QuickTilesGrid(
                                        tiles = quickTiles,
                                        compact = compactQuickAccess,
                                        onTileClick = { tile ->
                                            when {
                                                tile.collection == "radio" -> onOpenDiscover()
                                                tile.collection == "discover_mix" || tile.title.contains("Discover Mix", ignoreCase = true) -> {
                                                    if (!tile.playlistId.isNullOrBlank()) {
                                                        onOpenFeedPlaylist(tile.playlistId)
                                                    } else {
                                                        viewModel.openDiscoverMixPlaylist(tile) { resolvedId ->
                                                            onOpenFeedPlaylist(resolvedId)
                                                        }
                                                    }
                                                }
                                                tile.collection == "my_mix" -> {
                                                    if (tile.playlistId != null) {
                                                        viewModel.playPlaylistById(tile.playlistId, tile.title)
                                                    } else {
                                                        viewModel.playInfiniteRadio()
                                                    }
                                                }
                                                tile.collection == "yt_liked" || tile.playlistId == "yt_liked" -> onOpenFeedPlaylist("yt_liked")
                                                tile.collection == "yt_recent" || tile.playlistId == "yt_recent" -> onOpenFeedPlaylist("yt_recent")
                                                tile.collection == "new_releases" -> onOpenNewReleases()
                                                tile.localPlaylistId != null -> onOpenPlaylist(tile.localPlaylistId)
                                                tile.playlistId != null -> onOpenFeedPlaylist(tile.playlistId)
                                                else -> viewModel.handleQuickTileClick(tile)
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        for (sectionKey in allContainerKeys) {
                            when {
                                sectionKey == "quick_dial" -> quickDialItem()
                                sectionKey == "infinite_radio" -> infiniteRadioItem()
                                sectionKey == "quick_tiles" -> quickTilesItem()
                                sectionKey.startsWith("paged_shelf_") -> {
                                    val shelf = pagedShelvesByKey[sectionKey] ?: continue
                                    feedSectionItem(key = sectionKey, contentType = "shelf") {
                                        HomeContainerSection(shape = getContainerShape(sectionKey)) {
                                            HomeShelfCard(
                                                shelf = shelf,
                                                onPlayTrack = { track, title -> viewModel.playTrack(track, title) },
                                                onPlayTracksQueue = { tracks, idx, title -> viewModel.playTracksQueue(tracks, idx, title) },
                                                onShuffleTracksQueue = { tracks, title -> viewModel.shuffleTracksQueue(tracks, title) },
                                                onEnqueueTracksQueue = { tracks, title -> viewModel.enqueueTracks(tracks, title) },
                                                onOpenFeedPlaylist = onOpenFeedPlaylist,
                                                onOpenAlbum = { title, artist, id -> artistAlbumNavigator.openAlbum(title, artist, id) },
                                                onTrackLongClick = { tray -> miniTrayTrack = tray },
                                                onPlayPlaylist = viewModel::playPlaylistSummary,
                                                onTrackMenu = { menuTrack = it },
                                                onOpenPodcastShow = onOpenPodcastShow,
                                                onPlayPodcastEpisode = { ep, q, title -> viewModel.playPodcastEpisode(ep, q, title) },
                                                onHeaderLongClick = { title -> sectionMenuTarget = "yt:$title" to title },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "taste_strip" -> {
                                    feedSectionItem(key = "taste_strip", contentType = "taste_strip") {
                                        HomeContainerSection(
                                            shape = getContainerShape("taste_strip"),
                                        ) {
                                            TasteStrip(
                                                tags = displayTags,
                                                launching = state.launchingRadio,
                                                onTagClick = { tag -> viewModel.playDiscoveryQuery(tag.displayName(), tag) },
                                                onActionClick = onOpenGenres,
                                                onLongClick = { sectionMenuTarget = "taste_strip" to "My genres" },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "discover_new_music" -> {
                                    feedSectionItem(key = "discover_new_music", contentType = "discover_new_music") {
                                        HomeContainerSection(
                                            shape = getContainerShape("discover_new_music"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_discover),
                                                subtitle = stringResource(R.string.feed_discover_sub),
                                                onActionClick = onOpenDiscover,
                                                onLongClick = { sectionMenuTarget = "discover_new_music" to "Discover New Music" },
                                            )
                                            if (discoveryTracks.isEmpty()) {
                                                Box(
                                                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                                                        .height(rememberSquareCardWidth() + CardTokens.coverToTextGap + CardTokens.textAreaHeight),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(stringResource(R.string.feed_discover_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            } else FeedMediaRow(
                                                content = {
                                                    itemsIndexed(discoveryTracks) { index, track ->
                                                        val playable = track.toPlayableTrack()
                                                        FeedMediaCard(
                                                            queueTrack = { track.toPlayableTrack() },
                                                            title = track.name,
                                                            subtitle = ArtistHelper.primaryArtist(track.artist),
                                                            artworkUrl = track.artworkUrl,
                                                            fallbackIcon = Icons.Rounded.Explore,
                                                            badgeText = "DISCOVER",
                                                            onClick = {
                                                                val queue = discoveryTracks.map { it.toPlayableTrack() }
                                                                musicPlayer.playDiscoverQueue(queue, index)
                                                            },
                                                            onLongClick = {
                                                                miniTrayTrack = TrackMiniTrayData(
                                                                    title = track.name,
                                                                    artist = track.artist,
                                                                    artworkUrl = track.artworkUrl,
                                                                    sourceLabel = "Discover",
                                                                    videoId = track.youtubeVideoIdOrNull(),
                                                                    onPlay = {
                                                                        val queue = discoveryTracks.map { it.toPlayableTrack() }
                                                                        musicPlayer.playDiscoverQueue(queue, index)
                                                                    },
                                                                )
                                                            },
                                                            onPlayClick = {
                                                                val queue = discoveryTracks.map { it.toPlayableTrack() }
                                                                musicPlayer.playDiscoverQueue(queue, index)
                                                            },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "preview_queues" -> {
                                    feedSectionItem(key = "preview_queues", contentType = "preview_queues") {
                                        HomeContainerSection(
                                            shape = getContainerShape("preview_queues"),
                                        ) {
                                            FeedSectionHeader(
                                                title = "Preview Queues",
                                                subtitle = "Your recent listening sessions",
                                                onLongClick = { sectionMenuTarget = "preview_queues" to "Preview Queues" },
                                            )
                                            FeedMediaRow(
                                                content = {
                                                    items(
                                                        previewQueues,
                                                        key = { "pq_${it.id}" },
                                                        contentType = { "preview_queue" },
                                                    ) { pq ->
                                                        FeedMediaCard(
                                                            title = pq.title,
                                                            subtitle = "${pq.currentIndex + 1} / ${pq.tracks.size} songs",
                                                            artworkUrl = pq.artworkUrl,
                                                            fallbackIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                                                            badgeText = if (pq.id == com.lastwave.app.data.queue.NOW_PLAYING_QUEUE_ID) "NOW PLAYING" else "RESUME",
                                                            onClick = { viewModel.playPreviewQueue(pq) },
                                                            onPlayClick = { viewModel.playPreviewQueue(pq) },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "quick_picks" -> {
                                    feedSectionItem(key = "quick_picks", contentType = "quick_picks") {
                                        val sectionTracks = currentQuickPicks
                                        val likelyTracks = sectionTracks.take(2)
                                        LaunchedEffect(likelyTracks) {
                                            viewModel.warmQuickPicks(likelyTracks)
                                        }
                                        HomeContainerSection(
                                            shape = getContainerShape("quick_picks"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_quick_picks),
                                                subtitle = stringResource(R.string.feed_trending_worth),
                                                onAddToQueueClick = { viewModel.enqueueTracks(sectionTracks, "Quick Picks") },
                                                onLongClick = { sectionMenuTarget = "quick_picks" to "Quick Picks" },
                                            )
                                            QuickPicksRows(
                                                tracks = sectionTracks,
                                                currentPlayingVideoId = playbackState.current?.videoId,
                                                isPlaying = playbackState.isPlaying,
                                                onTrackClick = { index ->
                                                    val track = sectionTracks.getOrNull(index)
                                                    if (track != null) {
                                                        viewModel.playTrack(track, "Quick Picks")
                                                    } else {
                                                        viewModel.playTracksQueue(sectionTracks, index, "Quick Picks")
                                                    }
                                                },
                                                onMenuClick = { menuTrack = it },
                                                onLongClick = { track, index ->
                                                    miniTrayTrack = TrackMiniTrayData(
                                                        title = track.title,
                                                        artist = track.artist,
                                                        album = track.album,
                                                        artworkUrl = track.artworkUrl,
                                                        videoId = track.videoId.takeIf(String::isNotBlank),
                                                        isExplicit = track.isExplicit,
                                                        sourceLabel = "Home",
                                                        onPlay = { viewModel.playTrack(track, "Quick Picks") },
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "because_you_listen_to" -> {
                                    state.feedData.becauseYouListenTo?.takeIf { it.items.isNotEmpty() }?.let { section ->
                                        feedSectionItem(key = "because_you_listen_to", contentType = "because_you_listen_to") {
                                            HomeContainerSection(
                                                shape = getContainerShape("because_you_listen_to"),
                                            ) {
                                                FeedSectionHeader(
                                                    title = section.title,
                                                    subtitle = section.subtitle,
                                                    onAddToQueueClick = { viewModel.enqueueTracks(section.items, section.title) },
                                                    onLongClick = { sectionMenuTarget = "because_you_listen_to" to section.title },
                                                )
                                                FeedMediaRow(
                                                    content = {
                                                        itemsIndexed(section.items) { index, track ->
                                                            FeedMediaCard(
                                                                queueTrack = { track.toPlayableTrack() },
                                                                title = track.title,
                                                                subtitle = ArtistHelper.primaryArtist(track.artist),
                                                                artworkUrl = track.artworkUrl,
                                                                fallbackIcon = Icons.Rounded.MusicNote,
                                                                onClick = { viewModel.playTrack(track, section.title) },
                                                                onLongClick = {
                                                                    miniTrayTrack = TrackMiniTrayData(
                                                                        title = track.title,
                                                                        artist = track.artist,
                                                                        album = track.album,
                                                                        artworkUrl = track.artworkUrl,
                                                                        videoId = track.videoId.takeIf(String::isNotBlank),
                                                                        isExplicit = track.isExplicit,
                                                                        sourceLabel = "Home",
                                                                        onPlay = { viewModel.playTrack(track, section.title) },
                                                                    )
                                                                },
                                                                onPlayClick = { viewModel.playTrack(track, section.title) },
                                                            )
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                sectionKey == "fresh_finds" -> {
                                    feedSectionItem(key = "fresh_finds", contentType = "fresh_finds") {
                                        HomeContainerSection(
                                            shape = getContainerShape("fresh_finds"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_fresh),
                                                subtitle = stringResource(R.string.feed_fresh_sub),
                                                onAddToQueueClick = { viewModel.enqueueTracks(state.feedData.freshFinds, "Fresh Finds") },
                                                onLongClick = { sectionMenuTarget = "fresh_finds" to "Fresh Finds" },
                                            )
                                            FeedMediaRow(
                                                content = {
                                                    itemsIndexed(state.feedData.freshFinds) { index, track ->
                                                        FeedMediaCard(
                                                            queueTrack = { track.toPlayableTrack() },
                                                            title = track.title,
                                                            subtitle = ArtistHelper.primaryArtist(track.artist),
                                                            artworkUrl = track.artworkUrl,
                                                            fallbackIcon = Icons.Rounded.Whatshot,
                                                            badgeText = "NEW",
                                                            onLongClick = {
                                                                miniTrayTrack = TrackMiniTrayData(
                                                                    title = track.title,
                                                                    artist = track.artist,
                                                                    album = track.album,
                                                                    artworkUrl = track.artworkUrl,
                                                                    videoId = track.videoId.takeIf(String::isNotBlank),
                                                                    isExplicit = track.isExplicit,
                                                                    sourceLabel = "Home",
                                                                    onPlay = { viewModel.playTrack(track, "Fresh Finds") },
                                                                )
                                                            },
                                                            onClick = { viewModel.playTrack(track, "Fresh Finds") },
                                                            onPlayClick = { viewModel.playTrack(track, "Fresh Finds") },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "jump_back_in" -> {
                                    feedSectionItem(key = "jump_back_in", contentType = "jump_back_in") {
                                        HomeContainerSection(
                                            shape = getContainerShape("jump_back_in"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_jump),
                                                subtitle = stringResource(R.string.feed_jump_sub),
                                                onAddToQueueClick = { viewModel.enqueueRecentTracks(state.feedData.jumpBackIn) },
                                                onLongClick = { sectionMenuTarget = "jump_back_in" to "Jump Back In" },
                                            )
                                            FeedMediaRow(
                                                content = {
                                                    itemsIndexed(state.feedData.jumpBackIn) { index, track ->
                                                        RecentTrackCard(
                                                            track = track,
                                                            onClick = { viewModel.playRecentQueue(state.feedData.jumpBackIn, index) },
                                                            onLongClick = {
                                                                miniTrayTrack = TrackMiniTrayData(
                                                                    title = track.name,
                                                                    artist = track.artist.displayName,
                                                                    artworkUrl = track.artworkUrl,
                                                                    sourceLabel = "Home",
                                                                    onPlay = { viewModel.playRecentQueue(state.feedData.jumpBackIn, index) },
                                                                )
                                                            },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "mixed_for_you" || sectionKey == "mixes" -> {
                                    feedSectionItem(key = "mixed_for_you", contentType = "mixed_for_you") {
                                        HomeContainerSection(
                                            shape = getContainerShape("mixed_for_you"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_mixes),
                                                subtitle = stringResource(R.string.feed_mixes_sub),
                                                onShuffleClick = {
                                                    state.feedData.mixes.randomOrNull()?.let(viewModel::playMix)
                                                },
                                                onLongClick = { sectionMenuTarget = "mixed_for_you" to "Mixed For You" },
                                            )
                                            FeedMediaRow(
                                                content = {
                                                    items(
                                                        state.feedData.mixes,
                                                        key = { it.seed.videoId },
                                                        contentType = { "feed_mix" },
                                                    ) { mix ->
                                                        FeedPlaylistCard(
                                                            title = mix.title,
                                                            subtitle = stringResource(R.string.feed_endless_radio),
                                                            artworkUrl = mix.seed.artworkUrl,
                                                            onClick = { viewModel.playMix(mix) },
                                                            onPlayClick = { viewModel.playMix(mix) },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "spotlight_hero" || sectionKey == "spotlight" -> {
                                    state.feedData.spotlight?.let { spotlight ->
                                        feedSectionItem(key = "spotlight_hero", contentType = "spotlight_hero") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 10.dp, bottom = 10.dp),
                                            ) {
                                                SpotlightPager(listOf(spotlight) + spotlight.more) { item ->
                                                    SpotlightHeroCard(
                                                        spotlight = item,
                                                        onPlayRadio = {
                                                            viewModel.playArtistRadio(FeedArtist(ArtistHelper.primaryArtist(item.artistName), item.browseId, item.artworkUrl))
                                                        },
                                                        onOpenArtist = {
                                                            artistAlbumNavigator.openArtist(ArtistHelper.primaryArtist(item.artistName), item.browseId ?: "")
                                                        },
                                                        onLongClick = { sectionMenuTarget = "spotlight_hero" to "Artist Spotlight" },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                sectionKey == "top_artists" -> {
                                    feedSectionItem(key = "top_artists", contentType = "top_artists") {
                                        HomeContainerSection(
                                            shape = getContainerShape("top_artists"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_artists),
                                                subtitle = stringResource(R.string.feed_artists_sub),
                                                onLongClick = { sectionMenuTarget = "top_artists" to "Artists for you" },
                                            )
                                            LazyRow(
                                                contentPadding = PaddingValues(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                                modifier = Modifier.padding(top = 12.dp),
                                            ) {
                                                itemsIndexed(individualTopArtists) { index, artist ->
                                                    ArtistAvatarCard(
                                                        artist = artist,
                                                        isTop = index < 3,
                                                        onClick = {
                                                            artistAlbumNavigator.openArtist(
                                                                name = ArtistHelper.primaryArtist(artist.name),
                                                                browseId = artist.browseId ?: "",
                                                            )
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                sectionKey == "heavy_rotation" -> {
                                    feedSectionItem(key = "heavy_rotation", contentType = "heavy_rotation") {
                                        HomeContainerSection(
                                            shape = getContainerShape("heavy_rotation"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_favorites),
                                                subtitle = stringResource(R.string.feed_favorites_sub),
                                                onAddToQueueClick = { viewModel.enqueueGeneratedTracks(state.feedData.heavyRotation) },
                                                onLongClick = { sectionMenuTarget = "heavy_rotation" to "Heavy Rotation" },
                                            )
                                            FeedMediaRow(
                                                content = {
                                                    itemsIndexed(state.feedData.heavyRotation) { index, track ->
                                                        FeedMediaCard(
                                                            queueTrack = { track.toPlayableTrack() },
                                                            title = track.name,
                                                            subtitle = ArtistHelper.primaryArtist(track.artist),
                                                            artworkUrl = track.artworkUrl,
                                                            fallbackIcon = Icons.Rounded.MusicNote,
                                                            onClick = { viewModel.playGeneratedQueue(state.feedData.heavyRotation, index, "Heavy Rotation") },
                                                            onLongClick = {
                                                                miniTrayTrack = TrackMiniTrayData(
                                                                    title = track.name,
                                                                    artist = track.artist,
                                                                    artworkUrl = track.artworkUrl,
                                                                    sourceLabel = "Home",
                                                                    onPlay = { viewModel.playGeneratedQueue(state.feedData.heavyRotation, index, "Heavy Rotation") },
                                                                )
                                                            },
                                                            onPlayClick = { viewModel.playGeneratedQueue(state.feedData.heavyRotation, index, "Heavy Rotation") },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "albums_in_rotation" || sectionKey == "albums" -> {
                                    feedSectionItem(key = "albums_in_rotation", contentType = "albums_in_rotation") {
                                        HomeContainerSection(
                                            shape = getContainerShape("albums_in_rotation"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_albums),
                                                subtitle = stringResource(R.string.feed_albums_sub),
                                                onLongClick = { sectionMenuTarget = "albums_in_rotation" to "Albums in Rotation" },
                                            )
                                            FeedMediaRow(
                                                content = {
                                                    items(
                                                        state.feedData.recentAlbums,
                                                        key = { "album_${it.browseId ?: it.title}_${it.artist}" },
                                                        contentType = { "recent_album" },
                                                    ) { album ->
                                                        FeedMediaCard(
                                                            title = album.title,
                                                            subtitle = ArtistHelper.primaryArtist(album.artist),
                                                            artworkUrl = album.artworkUrl,
                                                            fallbackIcon = Icons.Rounded.Album,
                                                            onClick = {
                                                                artistAlbumNavigator.openAlbum(
                                                                    title = album.title,
                                                                    artist = ArtistHelper.primaryArtist(album.artist),
                                                                    browseId = album.browseId ?: "",
                                                                )
                                                            },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "trending_charts" || sectionKey == "charts" -> {
                                    feedSectionItem(key = "trending_charts", contentType = "trending_charts") {
                                        HomeContainerSection(
                                            shape = getContainerShape("trending_charts"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_trending),
                                                subtitle = stringResource(R.string.feed_trending_sub),
                                                onAddToQueueClick = { viewModel.enqueueTracks(state.feedData.charts, "Top Charts") },
                                                onLongClick = { sectionMenuTarget = "trending_charts" to "Trending Charts" },
                                            )
                                            LazyRow(
                                                contentPadding = PaddingValues(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier.padding(top = 12.dp),
                                            ) {
                                                itemsIndexed(state.feedData.charts.take(15)) { index, track ->
                                                    ChartTrackCard(
                                                        rank = index + 1,
                                                        track = track,
                                                        onClick = { viewModel.playTrack(track, "Top Charts") },
                                                        onLongClick = {
                                                            miniTrayTrack = TrackMiniTrayData(
                                                                title = track.title,
                                                                artist = track.artist,
                                                                album = track.album,
                                                                artworkUrl = track.artworkUrl,
                                                                videoId = track.videoId.takeIf(String::isNotBlank),
                                                                isExplicit = track.isExplicit,
                                                                sourceLabel = "Home",
                                                                onPlay = { viewModel.playTrack(track, "Top Charts") },
                                                            )
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                sectionKey == "new_releases" -> {
                                    feedSectionItem(key = "new_releases", contentType = "new_releases") {
                                        val sectionReleases = currentNewReleases
                                        HomeContainerSection(
                                            shape = getContainerShape("new_releases"),
                                        ) {
                                            FeedSectionHeader(
                                                title = stringResource(R.string.feed_releases),
                                                subtitle = stringResource(R.string.feed_releases_sub),
                                                onActionClick = onOpenNewReleases,
                                                onLongClick = { sectionMenuTarget = "new_releases" to "New Releases" },
                                            )
                                            FeedMediaRow(
                                                content = {
                                                    items(
                                                        sectionReleases,
                                                        key = { "release_${it.id}" },
                                                        contentType = { "new_release" },
                                                    ) { summary ->
                                                        FeedMediaCard(
                                                            title = summary.title,
                                                            subtitle = summary.author?.let(ArtistHelper::primaryArtist) ?: "Album",
                                                            artworkUrl = summary.artworkUrl,
                                                            fallbackIcon = Icons.Rounded.NewReleases,
                                                            badgeText = "NEW",
                                                            onClick = {
                                                                artistAlbumNavigator.openAlbum(
                                                                    title = summary.title,
                                                                    artist = summary.author?.let(ArtistHelper::primaryArtist) ?: "",
                                                                    browseId = summary.id,
                                                                )
                                                            },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey == "podcast_shelf" || sectionKey == "podcasts" -> {
                                    feedSectionItem(key = "podcast_shelf", contentType = "podcast_shelf") {
                                        HomeContainerSection(
                                            shape = getContainerShape("podcast_shelf"),
                                        ) {
                                            FeedSectionHeader(
                                                title = state.feedData.podcastShelfTitle
                                                    ?.takeIf { it.isNotBlank() }
                                                    ?: stringResource(R.string.podcasts_title),
                                                onActionClick = {
                                                    val chip = state.homeChips.firstOrNull { it.title.equals("Podcasts", ignoreCase = true) }
                                                        ?: HomeChip(title = "Podcasts", params = "ggMPOg1mZWVkX3BvZGNhc3Rz")
                                                    viewModel.onHomeChipSelected(chip)
                                                },
                                                onLongClick = { sectionMenuTarget = "podcast_shelf" to "Podcasts" },
                                            )
                                            Spacer(Modifier.height(8.dp))
                                            FeedMediaRow(
                                                content = {
                                                    items(
                                                        state.feedData.podcastShows,
                                                        key = { "popular_show_${it.showId}" },
                                                        contentType = { "podcast_show" },
                                                    ) { show ->
                                                        Box(Modifier.animateItem()) {
                                                            com.lastwave.app.ui.feed.cards.ShelfSquareCard(
                                                                title = show.title,
                                                                infoLine = show.publisher.orEmpty(),
                                                                artworkUrl = show.artworkUrl,
                                                                fallbackIcon = Icons.Rounded.Mic,
                                                                onClick = { onOpenPodcastShow(show.showId) },
                                                                cardWidth = com.lastwave.app.ui.feed.cards.rememberSquareCardWidth(),
                                                            )
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                                sectionKey.startsWith("yt:") -> {
                                    val shelf = ytShelfBySectionKey[sectionKey]
                                    if (shelf != null && shelf.items.isNotEmpty()) {
                                        // unique, orderedFeedSections has one key per shelf
                                        feedSectionItem(key = "yt_shelf_${shelf.title.trim().lowercase()}", contentType = "shelf") {
                                            HomeContainerSection(
                                                shape = getContainerShape(sectionKey),
                                            ) {
                                                HomeShelfCard(
                                                    shelf = shelf,
                                                    onPlayTrack = { track, title -> viewModel.playTrack(track, title) },
                                                    onPlayTracksQueue = { tracks, idx, title -> viewModel.playTracksQueue(tracks, idx, title) },
                                                    onShuffleTracksQueue = { tracks, title -> viewModel.shuffleTracksQueue(tracks, title) },
                                                    onEnqueueTracksQueue = { tracks, title -> viewModel.enqueueTracks(tracks, title) },
                                                    onOpenFeedPlaylist = onOpenFeedPlaylist,
                                                    onOpenAlbum = { title, artist, id -> artistAlbumNavigator.openAlbum(title, artist, id) },
                                                    onTrackLongClick = { tray -> miniTrayTrack = tray },
                                                    onPlayPlaylist = viewModel::playPlaylistSummary,
                                                    onTrackMenu = { menuTrack = it },
                                                    onOpenPodcastShow = onOpenPodcastShow,
                                                    onPlayPodcastEpisode = { ep, q, title -> viewModel.playPodcastEpisode(ep, q, title) },
                                                    onHeaderLongClick = { title -> sectionMenuTarget = "yt:$title" to title },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!hasAnyFeedSections && !state.isChipActive) {
                            item(key = "all_sections_hidden", contentType = "all_sections_hidden") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 60.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            modifier = Modifier.size(64.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Rounded.VisibilityOff,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(32.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            text = "All home sections are hidden",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "Customize and re-enable sections in Settings → Library & Content → Home sections.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.isLoadingMore && (hasAnyFeedSections || state.isMusicChipActive)) {
                        item(key = "loading_more_indicator", contentType = "loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                ExpressiveInlineLoadingIndicator(size = if (state.isMusicChipActive) 40.dp else 22.dp)
                            }
                        }
                    }

                    if (showSynthetic && hasAnyFeedSections) {
                        item(key = "feed_footer", contentType = "feed_footer") {
                            FeedFooter(lastUpdatedMillis = state.feedData.lastUpdatedMillis)
                        }
                    }
                }
            }
        }

            // Glass header on top of the feed, with the pinned YTM chip row
            // under it in its original opaque style (not part of the glass).
            val chipStripColor = MaterialTheme.colorScheme.background.copy(alpha = 1f)
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { if (it.height != topBarHeightPx) topBarHeightPx = it.height },
            ) {
            ExpressiveHeader(
                title = stringResource(R.string.app_name),
                titleContent = { LastWaveBrand() },
                containerColor = if (isPodcastsActive) Color.Transparent else Color.Unspecified,
                backdrop = if (useFeedGlass) feedBackdrop else null,
                actions = {
                    HeaderActionIcon(Icons.Rounded.Search, "Search", onOpenSearch)
                    HeaderActionButton(
                        label = stringResource(R.string.settings),
                        onClick = onOpenSettings,
                    ) {
                        com.lastwave.app.ui.home.ProfileAvatar(avatarUrl = state.avatarUrl, modifier = Modifier.size(38.dp))
                    }
                },
            )
            // An active filter keeps its chips, or there would be no way back to the full Home.
            if (state.homeChips.isNotEmpty() && (HOME_CHIPS_SECTION !in hiddenSections || state.isChipActive)) {
                // Page-coloured strip so the feed scrolling under the glass
                // never shows through around the chips (looks as before).
                Box(
                    Modifier
                        .fillMaxWidth()
                        .then(if (useFeedGlass) Modifier.background(chipStripColor) else Modifier),
                ) {
                    PinnedChipsBar(
                        chips = state.homeChips,
                        selectedChip = state.selectedChip,
                        onChipClick = viewModel::onHomeChipSelected,
                    )
                }
            }
            }
    }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
                .adaptiveContentWidth(maxWidth = 600.dp)
                .safeHorizontalContentPadding()
                .padding(bottom = FloatingNavDefaults.contentBottomPadding()),
        )
    }
    }


    PredictiveBackScreen(
        enabled = state.selectedChip != null,
        backgroundColor = Color.Transparent,
        cardBackgroundColor = MaterialTheme.colorScheme.background,
        resetKey = state.selectedChip,
        preview = {
            FeedPage(state.copy(selectedChip = null, chipShelves = emptyList(), isChipLoading = false), rememberLazyListState())
        },
        onBack = { viewModel.selectChip(null) },
    ) {
        HomePlayNextTip(viewModel, tipEligible && !listState.isScrollInProgress) {
            FeedPage(state, listState)
        }
    }

    menuTrack?.let { track ->
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.title, track.artist, ""),
            capabilities = TrackMenuCapabilities(showDeleteScrobble = false),
            playableTrack = PlayableTrack(
                title = track.title,
                artist = track.artist,
                album = track.album,
                artworkUrl = track.artworkUrl,
                videoId = track.videoId.takeIf(String::isNotBlank),
                isExplicit = track.isExplicit,
            ),
            playbackSourceLabel = "Home",
            onDismiss = { menuTrack = null },
        )
    }

    miniTrayTrack?.let { tray ->
        TrackMiniTraySheet(
            data = tray,
            onDismiss = { miniTrayTrack = null },
        )
    }

    sectionMenuTarget?.let { (key, name) ->
        val isPinned = key in pinnedHomeSections
        AlertDialog(
            onDismissRequest = { sectionMenuTarget = null },
            shape = SkinCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = {
                            viewModel.togglePinHomeSection(key)
                            sectionMenuTarget = null
                        },
                        shape = SkinCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                if (isPinned) Icons.Rounded.PushPin else Icons.Rounded.PushPin,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                if (isPinned) "Unpin from top" else "Pin at the top",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            viewModel.hideHomeSection(key)
                            sectionMenuTarget = null
                        },
                        shape = SkinCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                            Text(
                                "Hide section",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { sectionMenuTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}
