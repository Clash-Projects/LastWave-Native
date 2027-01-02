package com.lastwave.app.ui.feed

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.R
import com.lastwave.app.data.feed.FeedMix
import com.lastwave.app.data.feed.FeedArtist
import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.feed.FeedQuickTile
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.feed.QUICK_DIAL_LIMIT
import com.lastwave.app.data.feed.quickDialTracks
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.util.normalizedDiscoveryKey
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.model.RecentTrack
import com.lastwave.app.data.music.HomeChip
import com.lastwave.app.data.music.HomePage
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistSummary
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.data.music.toPlayableTrack
import com.lastwave.app.data.recommend.RecommendationRepository
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class FeedUiState(
    val isLoading: Boolean = true,
    val isFeedUpdating: Boolean = false,
    val isRefreshing: Boolean = false,
    val isRefreshIndicatorVisible: Boolean = false,
    val launchingRadio: String? = null,
    val error: String? = null,
    val avatarUrl: String? = null,
    val feedData: FeedData = FeedData(),
    val lastCompletedFeed: FeedData? = null,
    val freshPagedShelfTitles: Set<String> = emptySet(),
    val selectedChip: HomeChip? = null,
    val isChipLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val pagedShelves: List<HomeShelf> = emptyList(),
    val chipShelves: List<HomeShelf> = emptyList(),
    val chipContinuationToken: String? = null,
    val defaultContinuationToken: String? = null,
    val chipBackgroundUrl: String? = null,
    val musicRequestCount: Int = 0,
) {
    /** True when a mood/activity chip is active; synthetic sections are hidden in this mode. */
    val isChipActive: Boolean get() = selectedChip != null
    val isMusicChipActive: Boolean get() = selectedChip?.title.equals("Music", ignoreCase = true)
    val homeChips: List<HomeChip> get() = feedData.homeChips.withMusicRecommendationChip()
}

private fun List<HomeChip>.withMusicRecommendationChip(): List<HomeChip> {
    if (any { it.title.equals("Music", ignoreCase = true) }) return this
    val music = HomeChip(title = "Music")
    val podcastsIndex = indexOfFirst { it.title.equals("Podcasts", ignoreCase = true) }
    return if (podcastsIndex < 0) this + music else toMutableList().apply { add(podcastsIndex + 1, music) }
}

// Paging starts with the first shelves, while the rest of the feed is still
// loading (waiting for all of it left the list ending for 10 s+). Once paging
// has moved past page 1, a later feed update must not rewind the token.
private fun FeedUiState.continuationAfterUpdate(pages: List<HomeShelf>, fresh: String?): String? =
    if (pages.isNotEmpty() && defaultContinuationToken != null) defaultContinuationToken else fresh

@HiltViewModel
class FeedViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val repository: FeedRepository,
    private val sessionPreferences: SessionPreferences,
    private val settingsPreferences: SettingsPreferences,
    private val musicPlayer: MusicPlayer,
    private val innerTube: InnerTubeMusicApi,
    private val recommendationRepository: RecommendationRepository,
    private val ytAuth: YtMusicAuthManager,
    private val discoverRepository: com.lastwave.app.data.discover.DiscoverRepository,
    private val genresRepository: com.lastwave.app.data.generate.GenresRepository,
    private val songPlayStatsDao: SongPlayStatsDao,
    private val tasteProfileProvider: TasteProfileProvider,
    private val previewQueueRepository: com.lastwave.app.data.queue.PreviewQueueRepository? = null,
) : ViewModel() {

    internal suspend fun claimPlayNextTip() = settingsPreferences.claimPlayNextTip()

    internal fun dismissPlayNextTip() {
        viewModelScope.launch { settingsPreferences.dismissPlayNextTip() }
    }

    val previewQueues: StateFlow<List<com.lastwave.app.data.queue.PreviewQueue>> = combine(
        previewQueueRepository?.previewQueues ?: MutableStateFlow(emptyList()),
        musicPlayer.state.map { state ->
            state.queue.takeIf { it.isNotEmpty() }?.let { tracks ->
                com.lastwave.app.data.queue.PreviewQueue(
                    id = com.lastwave.app.data.queue.NOW_PLAYING_QUEUE_ID,
                    sessionId = state.previewSessionId,
                    title = "Now Playing",
                    timestamp = 0L,
                    tracks = tracks,
                    artworkUrl = state.current?.artworkUrl,
                    currentIndex = state.currentIndex.coerceIn(tracks.indices),
                )
            }
        }.distinctUntilChanged(),
    ) { saved, active ->
        if (active == null) saved else listOf(active) + saved.filterNot {
            (active.sessionId.isNotEmpty() && it.sessionId == active.sessionId) ||
                com.lastwave.app.data.queue.samePreviewTracks(it.tracks, active.tracks)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun playPreviewQueue(queue: com.lastwave.app.data.queue.PreviewQueue) {
        if (queue.id == com.lastwave.app.data.queue.NOW_PLAYING_QUEUE_ID) {
            if (!musicPlayer.state.value.isPlaying) musicPlayer.togglePlayPause()
        } else if (queue.tracks.isNotEmpty()) {
            musicPlayer.resumeQueue(queue.tracks, queue.currentIndex.coerceIn(queue.tracks.indices), sourceLabel = queue.title)
        }
    }

    private val recommendationExclusionKeys = discoverRepository.observeRecommendationExclusions()
        .map { exclusions -> exclusions.mapTo(mutableSetOf()) { it.trackKey } }
        .distinctUntilChanged()
        .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)
    private val _uiState = MutableStateFlow(FeedUiState())
    private val excludeRecommendations = recommendationExclusionFilter()
    private val starterTracks = MutableStateFlow<List<YouTubeMusicTrack>>(emptyList())
    val uiState: StateFlow<FeedUiState> = combine(_uiState, recommendationExclusionKeys, starterTracks) { state, keys, tracks ->
        val feed = state.feedData
        val visible = if (tracks.isEmpty()) state else {
            val shelf = HomeShelf(appContext.getString(com.lastwave.app.R.string.setup_picks), items = tracks.map { HomeShelfItem.Track(it) })
            state.copy(feedData = feed.copy(nativeShelves = listOf(shelf) + feed.nativeShelves))
        }
        excludeRecommendations(visible, keys)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, FeedUiState())
    private val _discoveryTracks = MutableStateFlow<List<GeneratedTrack>>(emptyList())
    val discoveryTracks: StateFlow<List<GeneratedTrack>> = combine(_discoveryTracks, recommendationExclusionKeys) { tracks, keys ->
        tracks.filterNot { it.key in keys }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val quickDial: StateFlow<List<PlayableTrack>> by lazy {
        combine(
            songPlayStatsDao.observeQuickDialPlays(QUICK_DIAL_LIMIT * 2),
            repository.quickDialLibrary(),
            _uiState.map { it.feedData.ytRecentSongs to it.feedData.ytLikedSongs }.distinctUntilChanged(),
            recommendationExclusionKeys,
        ) { plays, library, (recent, liked), excluded ->
            quickDialTracks(plays, library, recent, liked, excluded)
        }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())
    }

    private val _isDiscoveryLoading = MutableStateFlow(false)
    val isDiscoveryLoading: StateFlow<Boolean> = _isDiscoveryLoading.asStateFlow()
    @Volatile private var discoveryGeneration = 0L

    private val _topGenres = MutableStateFlow<List<String>>(emptyList())
    val topGenres: StateFlow<List<String>> = _topGenres.asStateFlow()

    /** Ids of Home sections the user hid in Settings → Home sections. */
    val hiddenHomeSections: StateFlow<Set<String>> = settingsPreferences.settings
        .map { it.hiddenHomeSections }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val ytMusicHiddenSections: StateFlow<Set<String>> = settingsPreferences.settings
        .map { it.ytMusicHiddenSections }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val ytMusicSectionsOrder: StateFlow<List<String>> = settingsPreferences.settings
        .map { it.ytMusicSectionsOrder }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val homeSectionsOrder: StateFlow<List<String>> = settingsPreferences.settings
        .map { it.homeSectionsOrder }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pinnedHomeSections: StateFlow<Set<String>> = settingsPreferences.settings
        .map { it.pinnedHomeSections }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun togglePinHomeSection(sectionKey: String) {
        viewModelScope.launch {
            settingsPreferences.togglePinHomeSection(sectionKey)
        }
    }

    fun hideHomeSection(sectionKey: String) {
        viewModelScope.launch {
            settingsPreferences.hideHomeSectionById(sectionKey)
        }
    }

    /** Podcast surfaces are hidden the moment the user turns them off. */
    val podcastsEnabled: StateFlow<Boolean> = settingsPreferences.settings
        .map { it.podcastsEnabled }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    private var feedJob: Job? = null
    private var chipJob: Job? = null
    private var loadMoreJob: Job? = null
    @Volatile
    private var musicSession: MusicRecommendationSession? = null
    private var requestGeneration: Long = 0L
    private var lastLoadedMillis: Long = 0L
    private var previousYtScopeKey: String? = null

    // Search seeds are suggestions, never plays or likes. Retire them once history takes over.
    private suspend fun loadStarterTracks() = coroutineScope {
        val setup = com.lastwave.app.data.local.FirstRun(appContext)
        if (!setup.completed) return@coroutineScope
        val queries = setup.queries()
        if (queries.isEmpty() || songPlayStatsDao.recentlyPlayed(24).size >= 24) return@coroutineScope
        val results = queries.map { query ->
            async {
                runCatching {
                    withTimeoutOrNull(4500L) { innerTube.searchSongs(query, limit = 6, prefetchStreams = false) }
                }.onFailure { ensureActive() }.getOrNull().orEmpty()
            }
        }.map { it.await() }
        starterTracks.value = (0..5).flatMap { i -> results.mapNotNull { it.getOrNull(i) } }
            .distinctBy { it.videoId }.take(12)
    }

    private var starterJob: Job? = null

    private fun requestStarterTracks() {
        if (starterJob?.isActive == true || starterTracks.value.isNotEmpty()) return
        starterJob = viewModelScope.launch {
            runCatching { loadStarterTracks() }.onFailure { ensureActive() }
        }
    }

    init {
        requestStarterTracks()
        viewModelScope.launch {
            ytAuth.connection.map { it.photoUrl?.takeIf { _ -> it.isConnected } }
                .distinctUntilChanged().collect { photo -> _uiState.update { it.copy(avatarUrl = photo) } }
        }
        loadDiscovery()
        loadTopGenres()
        viewModelScope.launch {
            // The podcast shelf is part of the feed, so flipping the setting
            // has to re-run the feed: the cached copy still holds the shelf.
            settingsPreferences.settings
                .map { it.podcastsEnabled to it.recommendationSource }
                .distinctUntilChanged()
                .drop(1)
                .collect { loadFeed() }
        }
        viewModelScope.launch {
            ytAuth.awaitLoadedConnection()
            combine(ytAuth.connection, sessionPreferences.session.filter { it.isLoaded }) { connection, session ->
                connection to session.username
            }.distinctUntilChanged { old, new ->
                old.first.channelScopeKey() == new.first.channelScopeKey() && old.second == new.second
            }.collect { (connection, username) ->
                // Preserve a chip selection made before the initial account/cache emission arrives.
                val preserveActiveChip = previousYtScopeKey == null && _uiState.value.selectedChip != null
                feedJob?.cancel()
                if (!preserveActiveChip) {
                    chipJob?.cancel()
                    loadMoreJob?.cancel()
                    requestGeneration++
                }
                lastLoadedMillis = 0L
                val currentScopeKey = connection.accountScopeKey()
                val leftPreviousAccount = !previousYtScopeKey.isNullOrEmpty() &&
                    previousYtScopeKey != currentScopeKey
                previousYtScopeKey = currentScopeKey
                if (leftPreviousAccount) {
                    repository.clearAccountCache()
                    tasteProfileProvider.invalidate()
                }
                val cached = repository.getCachedFeed(username.takeIf(String::isNotBlank), connection)
                val ytPhoto = connection.photoUrl?.takeIf { connection.isConnected && it.isNotBlank() }
                _uiState.update { current ->
                    current.copy(
                        isLoading = cached == null,
                        avatarUrl = ytPhoto,
                        feedData = cached ?: FeedData(
                            isYtConnected = connection.isConnected,
                            ytAccountName = connection.accountName.takeIf { connection.isConnected },
                            ytAccountScopeKey = connection.accountScopeKey(),
                        ),
                        pagedShelves = emptyList(),
                        selectedChip = if (preserveActiveChip) current.selectedChip else null,
                        chipShelves = if (preserveActiveChip) current.chipShelves else emptyList(),
                        chipContinuationToken = if (preserveActiveChip) current.chipContinuationToken else null,
                        chipBackgroundUrl = if (preserveActiveChip) current.chipBackgroundUrl else null,
                        isChipLoading = if (preserveActiveChip) current.isChipLoading else false,
                        isLoadingMore = if (preserveActiveChip) current.isLoadingMore else false,
                        lastCompletedFeed = cached,
                        defaultContinuationToken = cached?.homeContinuationToken,
                    )
                }
                if (connection.isConnected && (
                        connection.photoUrl.isNullOrBlank() ||
                            connection.accountName == YtMusicAuthManager.PLACEHOLDER_ACCOUNT_NAME
                        )
                ) {
                    launch(Dispatchers.IO) {
                        val result = innerTube.fetchAccountInfoResult(connection)
                        val info = (result as? com.lastwave.app.data.music.YtFetchResult.Success)?.data
                        if (info != null && ytAuth.connection.value == connection) {
                            ytAuth.updateAccountIdentity(info.accountName, info.channelHandle, info.photoUrl)
                        }
                    }
                }
                lastLoadedMillis = repository.cachedFeedTimestamp()
                if (cached == null || System.currentTimeMillis() - lastLoadedMillis > STALE_AFTER_MILLIS) loadFeed()
            }
        }
    }

    fun loadDiscovery(forceRotate: Boolean = false) {
        val generation = ++discoveryGeneration
        _isDiscoveryLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cached = discoverRepository.allowedCachedFeed()
                val tracks = if (forceRotate) {
                    discoverRepository.nextBatch(8)
                } else if (cached.isNotEmpty()) {
                    cached.takeLast(8)
                } else {
                    discoverRepository.nextBatch(8)
                }
                if (discoveryGeneration == generation) _discoveryTracks.value = tracks
            } catch (_: Exception) {
                ensureActive()
                if (discoveryGeneration == generation) _discoveryTracks.value = emptyList()
            } finally {
                if (discoveryGeneration == generation) _isDiscoveryLoading.value = false
            }
        }
    }

    fun loadFeed() = fetchFeed(refreshing = false)

    fun refresh() {
        requestStarterTracks()
        _uiState.value.selectedChip?.let {
            loadChip(it, refreshing = true)
            return
        }
        loadDiscovery(forceRotate = true)
        loadTopGenres()
        fetchFeed(refreshing = true)
    }

    fun loadTopGenres() {
        viewModelScope.launch(Dispatchers.IO) {
            val stats = runCatching { genresRepository.fetchGenreStats("overall") }.getOrNull().orEmpty()
            val list = if (stats.isNotEmpty()) {
                stats.map { it.name.trim() }.filter { it.isNotBlank() }
            } else {
                val defaults = listOf("Pop", "Rock", "Hip-Hop", "Indie", "Electronic", "R&B", "Metal", "Jazz", "Classical", "Lo-Fi", "Country", "Alternative")
                val genres = com.lastwave.app.data.local.FirstRun(appContext).takeIf { it.completed }?.genres.orEmpty()
                (genres + defaults).distinctBy { it.lowercase() }
            }
            _topGenres.value = list
        }
    }

    fun onVisible() {
        if (feedJob?.isActive == true || _uiState.value.isLoading) return
        // ON_START fires on every return from a pushed screen (artist, album,
        // playlist...). Reloading the whole feed each time kept the tabs in
        // a near-constant loading state and hammered the network — only
        // refresh when there's nothing yet or the data is stale.
        val hasContent = _uiState.value.feedData.hasContent
        val stale = System.currentTimeMillis() - lastLoadedMillis > STALE_AFTER_MILLIS
        if (!hasContent || stale) refresh()
    }

    fun playInfiniteRadio() {
        val state = uiState.value
        val feed = if (state.isFeedUpdating) state.feedData else state.lastCompletedFeed ?: state.feedData
        val excluded = recommendationExclusionKeys.replayCache.lastOrNull().orEmpty()
        (feedQuickPicks(feed) + feed.ytLikedSongs + feed.freshFinds)
            .filterNot { GeneratedTrack(it.title, it.artist).key in excluded }
            .randomOrNull()?.let { playTrack(it, "Infinite Radio") }
    }

    fun playMix(mix: FeedMix) = playTrack(mix.seed, mix.title)

    private fun fetchFeed(refreshing: Boolean) {
        feedJob?.cancel()
        if (refreshing || !_uiState.value.isChipActive) {
            chipJob?.cancel()
            loadMoreJob?.cancel()
            requestGeneration++
        }
        feedJob = viewModelScope.launch {
            val self = coroutineContext[Job]
            _uiState.update {
                it.copy(
                    isLoading = it.isLoading || (!refreshing && !it.feedData.hasContent),
                    isFeedUpdating = true,
                    isRefreshing = refreshing,
                    isRefreshIndicatorVisible = refreshing,
                    error = null,
                    selectedChip = if (refreshing) null else it.selectedChip,
                    isChipLoading = if (refreshing) false else it.isChipLoading,
                    isLoadingMore = if (refreshing) false else it.isLoadingMore,
                    chipShelves = if (refreshing) emptyList() else it.chipShelves,
                    chipContinuationToken = if (refreshing) null else it.chipContinuationToken,
                    defaultContinuationToken = if (refreshing) null else it.defaultContinuationToken,
                    chipBackgroundUrl = if (refreshing) null else it.chipBackgroundUrl,
                )
            }
            try {
                val connection = ytAuth.awaitLoadedConnection()
                val username = sessionPreferences.session.value.username.takeIf(String::isNotBlank)
                val data = repository.loadFeed(username) { update ->
                    ensureActive()
                    if (ytAuth.connection.value.channelScopeKey() == connection.channelScopeKey() &&
                        sessionPreferences.session.value.username.takeIf(String::isNotBlank) == username
                    ) {
                        _uiState.update {
                            val (visible, pages) = retainFeedSections(it.feedData, it.pagedShelves, update, complete = false)
                            it.copy(
                                feedData = visible,
                                pagedShelves = pages,
                                defaultContinuationToken = it.continuationAfterUpdate(pages, visible.homeContinuationToken ?: it.defaultContinuationToken),
                                isLoading = false,
                                isRefreshIndicatorVisible = false,
                            )
                        }
                    }
                }
                ensureActive()
                if (ytAuth.connection.value.channelScopeKey() != connection.channelScopeKey() ||
                    sessionPreferences.session.value.username.takeIf(String::isNotBlank) != username
                ) return@launch
                _uiState.update {
                    val (visible, pages) = retainFeedSections(it.feedData, it.pagedShelves, data)
                    it.copy(
                        isLoading = false,
                        isFeedUpdating = false,
                        isRefreshing = false,
                        isRefreshIndicatorVisible = false,
                        feedData = visible,
                        pagedShelves = pages,
                        lastCompletedFeed = data,
                        freshPagedShelfTitles = emptySet(),
                        defaultContinuationToken = it.continuationAfterUpdate(pages, data.homeContinuationToken),
                        error = null,
                    )
                }
                lastLoadedMillis = System.currentTimeMillis()
            } catch (_: Exception) {
                ensureActive()
                _uiState.update {
                    it.copy(isLoading = false, isFeedUpdating = false, isRefreshing = false, isRefreshIndicatorVisible = false, error = appContext.getString(com.lastwave.app.R.string.feed_update_error))
                }
            } finally {
                // Every exit above the success path — cancellation mid-load
                // and the changed-identity guard — used to leave isRefreshing
                // true, and with it a pull-to-refresh spinner that spins over
                // fully-loaded content. Only the job that still owns the state
                // may clear it, so a newer feed job's flags are never reset.
                if (feedJob === self) {
                    _uiState.update { it.copy(isFeedUpdating = false, isRefreshing = false, isRefreshIndicatorVisible = false) }
                }
            }
        }
    }

    fun dismissError() = _uiState.update { it.copy(error = null) }

    /**
     * Toggles the selected mood/activity [chip].
     * Tapping the already selected chip returns to the default view.
     * Selecting a new chip cancels any in-flight requests, hides synthetic sections,
     * and displays only the chip's YTM carousel shelves.
     */
    fun onHomeChipSelected(chip: HomeChip?) = selectChip(chip)

    fun selectChip(chip: HomeChip?) = loadChip(chip, refreshing = false)

    private fun loadChip(chip: HomeChip?, refreshing: Boolean) {
        val currentSelected = _uiState.value.selectedChip
        chipJob?.cancel()
        loadMoreJob?.cancel()
        val currentGen = ++requestGeneration
        if (chip == null || (!refreshing && chip == currentSelected)) {
            musicSession = null
            _uiState.update {
                it.copy(
                    selectedChip = null,
                    isRefreshing = false,
                    isRefreshIndicatorVisible = false,
                    isChipLoading = false,
                    isLoadingMore = false,
                    chipShelves = emptyList(),
                    chipContinuationToken = null,
                    chipBackgroundUrl = null,
                    musicRequestCount = 0,
                )
            }
            return
        }

        val isMusicChip = chip.title.equals("Music", ignoreCase = true)
        musicSession = null
        cachedSessionHeardSignals = null
        _uiState.update {
            it.copy(
                selectedChip = chip,
                isRefreshing = refreshing,
                isRefreshIndicatorVisible = refreshing,
                isChipLoading = true,
                isLoadingMore = false,
                chipShelves = emptyList(),
                chipContinuationToken = null,
                chipBackgroundUrl = null,
                musicRequestCount = 0,
                error = null,
            )
        }

        chipJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                    val session = if (isMusicChip) {
                        val created = MusicRecommendationSession(
                            api = innerTube,
                            chip = chip,
                            previouslyShown = discoverRepository.shownRecommendationKeys(),
                            batchSize = 12,
                        )
                        val assigned = withContext(Dispatchers.Main.immediate) {
                            ensureActive()
                            if (requestGeneration != currentGen || _uiState.value.selectedChip != chip) {
                                false
                            } else {
                                musicSession = created
                                true
                            }
                        }
                        if (!assigned) return@launch
                        created
                    } else null
                if (session != null) {
                    val cachedHome = _uiState.value.feedData.takeIf {
                        !refreshing && chip.params.isNullOrBlank() && chip.browseId.isNullOrBlank() && it.nativeShelves.isNotEmpty()
                    }
                    val preloadedPage = async(Dispatchers.IO) {
                        cachedHome?.let { HomePage(shelves = it.nativeShelves, continuationToken = it.homeContinuationToken) }
                            ?: if (!chip.params.isNullOrBlank() || !chip.browseId.isNullOrBlank()) innerTube.fetchHomeChip(chip)
                            else innerTube.fetchHomePage()
                    }
                    session.setInitialHomePage { preloadedPage.await() }
                }
                val page = if (session != null) {
                    nextMusicRecommendations(session)
                } else {
                    innerTube.fetchHomeChip(chip)
                }
                ensureActive()
                if (requestGeneration != currentGen || _uiState.value.selectedChip != chip) return@launch
                if (session != null) rememberMusicRecommendations(page.shelves)
                _uiState.update {
                    it.copy(
                        isChipLoading = false,
                        isRefreshing = false,
                        isRefreshIndicatorVisible = false,
                        chipShelves = page.shelves,
                        chipContinuationToken = page.continuationToken,
                        chipBackgroundUrl = page.backgroundUrl,
                        musicRequestCount = session?.requestCount ?: 0,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ensureActive()
                if (requestGeneration == currentGen) {
                    _uiState.update {
                        it.copy(
                            selectedChip = if (refreshing || isMusicChip) it.selectedChip else null,
                            isChipLoading = false,
                            isRefreshing = false,
                            isRefreshIndicatorVisible = false,
                            chipBackgroundUrl = null,
                            error = appContext.getString(com.lastwave.app.R.string.feed_update_error),
                        )
                    }
                }
            }
        }
    }

    /**
     * Loads the next page of shelves when scrolling near the end of Home.
     * Enforces in-flight guard (one request at a time), stale response guard
     * (ignores completed loads if chip or feed changed), and dedupe guard
     * (never appends a shelf with matching title + first item id).
     */
    fun loadMoreHomeShelves() {
        val state = _uiState.value
        if (state.isLoadingMore || state.isChipLoading || (state.isLoading && !state.isChipActive) || state.isRefreshing) return

        val isChipActive = state.selectedChip != null
        val token = if (isChipActive) {
            state.chipContinuationToken
        } else {
            state.defaultContinuationToken
        }
        if (token.isNullOrBlank()) return

        val currentGen = requestGeneration
        val activeChip = state.selectedChip
        val session = musicSession.takeIf { state.isMusicChipActive }
        _uiState.update { it.copy(isLoadingMore = true) }

        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val nextPage = if (session != null) nextMusicRecommendations(session)
                    else innerTube.fetchHomeContinuation(token)
                ensureActive()
                if (requestGeneration != currentGen || _uiState.value.selectedChip != activeChip) return@launch

                if (session != null) rememberMusicRecommendations(nextPage.shelves)
                repository.rememberPagedShelves(nextPage.shelves)
                _uiState.update { current ->
                    if (isChipActive) {
                        if (session != null) {
                            val freshShelves = nextPage.shelves
                            return@update current.copy(
                                isLoadingMore = false,
                                chipShelves = current.chipShelves + freshShelves,
                                chipContinuationToken = nextPage.continuationToken,
                                musicRequestCount = session.requestCount,
                            )
                        }
                        val existingKeys = current.chipShelves.map(::shelfFingerprint).toSet()
                        val newShelves = nextPage.shelves.filter { it.items.isNotEmpty() && shelfFingerprint(it) !in existingKeys }
                        current.copy(
                            isLoadingMore = false,
                            chipShelves = current.chipShelves + newShelves,
                            chipContinuationToken = nextPage.continuationToken,
                        )
                    } else {
                        val returned = nextPage.shelves.filter { it.items.isNotEmpty() }
                        val byTitle = returned.associateBy { it.title.trim().lowercase() }
                        val freshTitles = current.lastCompletedFeed?.nativeShelves.orEmpty()
                            .filter { it.items.isNotEmpty() }.map { it.title.trim().lowercase() }.toSet() + current.freshPagedShelfTitles
                        fun updateStale(shelves: List<HomeShelf>) = shelves.map { old ->
                            val key = old.title.trim().lowercase()
                            if (current.lastCompletedFeed != null && key !in freshTitles) {
                                byTitle[key]?.copy(title = old.title) ?: old
                            } else old
                        }
                        val native = updateStale(current.feedData.nativeShelves)
                        val pages = updateStale(current.pagedShelves)
                        val existingKeys = (native + pages).map(::shelfFingerprint).toSet()
                        // The feed load may have fetched this page, and more, while it was on its way.
                        val superseded = current.defaultContinuationToken != token
                        val newShelves = returned.filter { shelfFingerprint(it) !in existingKeys }
                            .let { if (superseded) it.missingFrom(native) else it }
                        current.copy(
                            isLoadingMore = false,
                            feedData = current.feedData.copy(nativeShelves = native),
                            pagedShelves = pages + newShelves,
                            lastCompletedFeed = current.lastCompletedFeed?.let {
                                it.copy(nativeShelves = mergeFeedShelves(it.nativeShelves, returned))
                            },
                            freshPagedShelfTitles = current.freshPagedShelfTitles + byTitle.keys,
                            defaultContinuationToken = if (superseded) current.defaultContinuationToken else nextPage.continuationToken,
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ensureActive()
                if (requestGeneration == currentGen) {
                    _uiState.update {
                        it.copy(
                            isLoadingMore = false,
                            error = appContext.getString(com.lastwave.app.R.string.feed_update_error),
                        )
                    }
                }
            }
        }
    }

    private var cachedSessionHeardSignals: Pair<Set<String>, Set<String>>? = null

    private suspend fun nextMusicRecommendations(session: MusicRecommendationSession): HomePage {
        val (keys, ids) = cachedSessionHeardSignals ?: coroutineScope {
            val heardDef = async { runCatching { songPlayStatsDao.getAll() }.getOrDefault(emptyList()) }
            val profileDef = async { withTimeoutOrNull(650L) { runCatching { tasteProfileProvider.get() }.getOrNull() } }
            val extraDef = async {
                runCatching { discoverRepository.heardLocalDiscoverySignals() }
                    .getOrDefault(emptySet<String>() to emptySet())
            }
            val heard = heardDef.await().filter { it.playCount > 0 || it.totalPlayTimeMs > 0L || it.lastPlayedAtMillis > 0L }
            val profile = profileDef.await()
            val (extraKeys, extraVideoIds) = extraDef.await()
            val profileTracks = profile?.let {
                it.topTracksRaw + it.recentTracksRaw + it.ytMusicRecentRaw +
                    it.ytMusicLikedRaw
            }.orEmpty()
            if (session.requestCount == 0) {
                val localSeeds = heard.filter { it.playCount > 0 && it.playCount >= it.skipCount }
                    .sortedByDescending { it.totalPlayTimeMs }
                    .take(24)
                    .shuffled()
                    .mapNotNull { it.videoId?.takeIf(String::isNotBlank) }
                val profileSeeds = profileTracks.mapNotNull { it.youtubeVideoIdOrNull() }
                session.enqueueSeeds((localSeeds + profileSeeds).distinct().take(12))
            }
            val resolvedKeys = buildSet {
                addAll(heard.map { GeneratedTrack(it.title, it.artist).key })
                addAll(heard.map { normalizedDiscoveryKey(it.title, it.artist) })
                addAll(profile?.topTrackKeys.orEmpty())
                addAll(profile?.recentTrackKeys.orEmpty())
                profileTracks.forEach {
                    add(it.key)
                    add(normalizedDiscoveryKey(it.name, it.artist))
                }
                addAll(extraKeys)
            }
            val resolvedIds = buildSet {
                addAll(heard.mapNotNull { it.videoId })
                addAll(profileTracks.mapNotNull { it.youtubeVideoIdOrNull() })
                addAll(extraVideoIds)
            }
            (resolvedKeys to resolvedIds).also { cachedSessionHeardSignals = it }
        }
        val exclusions = recommendationExclusionKeys.replayCache.lastOrNull().orEmpty()
        session.enqueueSeeds(starterTracks.value.filterNot { GeneratedTrack(it.title, it.artist).key in exclusions }
            .take(6).map { it.videoId })
        return session.next(
            heardKeys = keys,
            heardVideoIds = ids,
            excludedKeys = exclusions,
        )
    }

    private suspend fun rememberMusicRecommendations(shelves: List<HomeShelf>) {
        val tracks = shelves.flatMap { it.items }.filterIsInstance<HomeShelfItem.Track>()
            .map { GeneratedTrack(it.track.title, it.track.artist) }
        discoverRepository.rememberShownRecommendations(tracks)
    }

    private fun shelfFingerprint(shelf: HomeShelf): String {
        val firstId = when (val item = shelf.items.firstOrNull()) {
            is HomeShelfItem.Track -> item.track.videoId
            is HomeShelfItem.Playlist -> item.playlist.id
            is HomeShelfItem.PodcastEpisode -> item.videoId
            is HomeShelfItem.PodcastShow -> item.browseId
            null -> ""
        }
        return "${shelf.title.trim().lowercase()}_$firstId"
    }

    fun playPodcastEpisode(
        episode: HomeShelfItem.PodcastEpisode,
        queue: List<HomeShelfItem.PodcastEpisode> = listOf(episode),
        sourceLabel: String = "Podcasts",
    ) {
        val tracks = queue.map { it.toPlayableTrack() }
        val index = queue.indexOfFirst { it.videoId == episode.videoId }.coerceAtLeast(0)
        musicPlayer.playPodcastQueue(
            tracks = tracks,
            startIndex = index,
            startPositionMs = 0L,
            sourceLabel = episode.showName?.takeIf { it.isNotBlank() } ?: sourceLabel,
        )
    }

    /**
     * One tapped song starts YTM's radio for that song. Queueing the row it sits in
     * replayed days-old history and drifted into whatever else that row held.
     */
    fun playTrack(track: YouTubeMusicTrack, sourceLabel: String = "Feed") {
        musicPlayer.play(track.toPlayableTrack(), sourceLabel = sourceLabel, startRadio = true)
    }

    fun shuffleTracksQueue(tracks: List<YouTubeMusicTrack>, sourceLabel: String = "Feed") {
        if (tracks.isEmpty()) return
        val shuffled = tracks.shuffled()
        musicPlayer.playQueue(
            shuffled.map { it.toPlayableTrack() },
            startIndex = 0,
            sourceLabel = "$sourceLabel Shuffle",
            enableRadioContinuation = true,
        )
    }

    fun playTracksQueue(tracks: List<YouTubeMusicTrack>, startIndex: Int = 0, sourceLabel: String = "Feed") {
        if (tracks.isEmpty()) return
        val playable = tracks.map { it.toPlayableTrack() }
        musicPlayer.playQueue(
            playable,
            startIndex = startIndex.coerceIn(0, playable.lastIndex.coerceAtLeast(0)),
            sourceLabel = sourceLabel,
            enableRadioContinuation = true,
        )
    }

    private fun GeneratedTrack.toFeedPlayableTrack() = PlayableTrack(
        title = name,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        videoId = youtubeVideoIdOrNull(),
        isExplicit = isExplicit,
    )

    fun enqueueTracks(tracks: List<YouTubeMusicTrack>, @Suppress("UNUSED_PARAMETER") sourceLabel: String = "Feed") {
        enqueuePlayableTracks(tracks.map { it.toPlayableTrack() })
    }

    fun enqueueRecentTracks(tracks: List<RecentTrack>) {
        enqueuePlayableTracks(tracks.map { it.toRecentPlayableTrack() })
    }

    fun enqueueGeneratedTracks(tracks: List<GeneratedTrack>) {
        enqueuePlayableTracks(tracks.map { it.toFeedPlayableTrack() })
    }

    private fun enqueuePlayableTracks(playable: List<PlayableTrack>) {
        if (playable.isEmpty()) return
        musicPlayer.playNext(playable)
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(
                appContext,
                appContext.getString(R.string.feed_added_to_queue_toast, playable.size),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun playRecentTrack(track: RecentTrack) =
        musicPlayer.play(track.toRecentPlayableTrack(), sourceLabel = "Jump Back In")

    fun playGeneratedTrack(track: GeneratedTrack, sourceLabel: String) =
        musicPlayer.play(track.toFeedPlayableTrack(), sourceLabel = sourceLabel)

    private suspend fun filterRecommendedSongs(tracks: List<YouTubeMusicTrack>): List<YouTubeMusicTrack> {
        val excluded = discoverRepository.recommendationExclusionKeys()
        return tracks.filterNot { GeneratedTrack(it.title, it.artist).key in excluded }
    }

    fun playArtistRadio(artist: FeedArtist) {
        viewModelScope.launch {
            val seeds = try {
                innerTube.searchSongs("${artist.name} songs", limit = 5, prefetchStreams = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                emptyList()
            }
            val seed = seeds.firstOrNull {
                it.artist.contains(artist.name, ignoreCase = true) || artist.name.contains(it.artist, ignoreCase = true)
            } ?: seeds.firstOrNull()
            val related = seed?.let {
                try {
                    recommendationRepository.relatedFor(
                        seedVideoId = it.videoId,
                        title = it.title,
                        artist = it.artist,
                        limit = 25,
                        durationSeconds = it.durationSeconds,
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    emptyList()
                }
            }.orEmpty()
            val songs = filterRecommendedSongs((listOfNotNull(seed) + related).distinctBy(YouTubeMusicTrack::videoId))
            if (songs.isNotEmpty()) {
                playTracksQueue(songs, startIndex = 0, sourceLabel = "${artist.name} Radio")
            }
        }
    }

    fun playDiscoveryQuery(title: String, query: String) {
        if (_uiState.value.launchingRadio != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(launchingRadio = title) }
            try {
                // 1. Fetch real genre discovery tracks matching this exact genre from genresRepository
                val genreTracks = try {
                    genresRepository.discoverMore(query)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    emptyList()
                }

                if (genreTracks.isNotEmpty()) {
                    val playable = genreTracks.map { it.toPlayableTrack() }
                    musicPlayer.playQueue(
                        playable,
                        startIndex = 0,
                        sourceLabel = title,
                        enableRadioContinuation = true,
                    )
                } else {
                    // Fallback to exact search query for this genre
                    val searchResults = try {
                        innerTube.searchSongs("$query songs", limit = 25, prefetchStreams = false)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Exception) {
                        emptyList()
                    }
                    if (searchResults.isNotEmpty()) {
                        playTracksQueue(filterRecommendedSongs(searchResults), sourceLabel = title)
                    }
                }
            } finally {
                _uiState.update { it.copy(launchingRadio = null) }
            }
        }
    }

    fun playPlaylistSummary(summary: YouTubePlaylistSummary) {
        viewModelScope.launch {
            val result = runCatching { innerTube.fetchPlaylist(summary.id, maxTracks = 100) }
                .getOrNull()
            val tracks = result?.tracks.orEmpty()
            if (tracks.isNotEmpty()) {
                val playable = tracks.map { it.toPlayableTrack() }
                musicPlayer.playQueue(playable, startIndex = 0, sourceLabel = summary.title)
            }
        }
    }

    fun playPlaylistById(playlistId: String, title: String) {
        viewModelScope.launch {
            val result = runCatching { innerTube.fetchPlaylist(playlistId, maxTracks = 100) }
                .getOrNull()
            val tracks = result?.tracks.orEmpty()
            if (tracks.isNotEmpty()) {
                val playable = tracks.map { it.toPlayableTrack() }
                musicPlayer.playQueue(playable, startIndex = 0, sourceLabel = title)
            }
        }
    }

    fun openDiscoverMixPlaylist(tile: FeedQuickTile? = null, onOpen: (String) -> Unit) {
        viewModelScope.launch {
            var playlistId = tile?.playlistId
            if (playlistId.isNullOrBlank()) {
                val feed = _uiState.value.feedData
                val found = feed.ytSuggestedPlaylists.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }
                    ?: feed.nativeShelves.flatMap { it.items }.filterIsInstance<com.lastwave.app.data.music.HomeShelfItem.Playlist>()
                        .map { it.playlist }.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }
                playlistId = found?.id
            }
            if (playlistId.isNullOrBlank()) {
                val mixes = runCatching { innerTube.fetchHomeMixes() }.getOrDefault(emptyList())
                playlistId = mixes.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }?.id
            }
            if (playlistId.isNullOrBlank()) {
                val search = runCatching { innerTube.searchPlaylists("Discover Mix") }.getOrDefault(emptyList())
                playlistId = search.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }?.id
                    ?: search.firstOrNull()?.id
            }
            onOpen(playlistId?.ifBlank { "RDMPO" } ?: "RDMPO")
        }
    }

    fun playDiscoverMix(tile: FeedQuickTile? = null) {
        viewModelScope.launch {
            var playlistId = tile?.playlistId
            if (playlistId.isNullOrBlank()) {
                val feed = _uiState.value.feedData
                val found = feed.ytSuggestedPlaylists.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }
                    ?: feed.nativeShelves.flatMap { it.items }.filterIsInstance<com.lastwave.app.data.music.HomeShelfItem.Playlist>()
                        .map { it.playlist }.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }
                playlistId = found?.id
            }
            if (playlistId.isNullOrBlank()) {
                val mixes = runCatching { innerTube.fetchHomeMixes() }.getOrDefault(emptyList())
                playlistId = mixes.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }?.id
            }
            if (playlistId.isNullOrBlank()) {
                val search = runCatching { innerTube.searchPlaylists("Discover Mix") }.getOrDefault(emptyList())
                playlistId = search.firstOrNull { it.title.contains("Discover Mix", ignoreCase = true) }?.id
                    ?: search.firstOrNull()?.id
            }
            if (!playlistId.isNullOrBlank()) {
                playPlaylistById(playlistId, "Discover Mix")
            } else {
                playInfiniteRadio()
            }
        }
    }

    fun playMyMix(tile: FeedQuickTile? = null) {
        viewModelScope.launch {
            val playlistId = tile?.playlistId
            val tracks = if (!playlistId.isNullOrBlank()) {
                runCatching { innerTube.fetchPlaylist(playlistId, maxTracks = 100) }.getOrNull()?.tracks.orEmpty()
            } else emptyList()
            val queue = tracks.ifEmpty {
                val recents = _uiState.value.feedData.ytRecentSongs
                val picks = _uiState.value.feedData.quickPicks
                val liked = _uiState.value.feedData.ytLikedSongs
                (recents + liked + picks).distinctBy { it.videoId }.shuffled()
            }
            if (queue.isNotEmpty()) {
                val playable = queue.map { it.toPlayableTrack() }
                musicPlayer.playQueue(playable, startIndex = 0, sourceLabel = "My Mix")
            }
        }
    }

    fun handleQuickTileClick(tile: FeedQuickTile) {
        val videoId = tile.actionVideoId ?: return
        musicPlayer.play(
            PlayableTrack(
                title = tile.title,
                artist = tile.subtitle ?: "",
                artworkUrl = tile.artworkUrl,
                videoId = videoId.takeIf(String::isNotBlank),
            ),
            sourceLabel = "Quick Picks",
        )
    }

    fun warmQuickPicks(tracks: List<YouTubeMusicTrack>) {
        musicPlayer.warmLikelyPlays(tracks.map { it.toPlayableTrack() })
    }

    private fun YouTubeMusicTrack.toPlayableTrack(): PlayableTrack = PlayableTrack(
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        videoId = videoId.takeIf(String::isNotBlank),
        durationMs = durationSeconds?.takeIf { it > 0 }?.times(1_000L),
        isExplicit = isExplicit,
    )

    private companion object {
        // YTM changes Home through the day; six hours kept a morning's songs until the evening.
        const val STALE_AFTER_MILLIS = 60 * 60 * 1_000L
    }
}

internal fun RecentTrack.toRecentPlayableTrack() = PlayableTrack(
    title = name,
    artist = artist.displayName,
    album = album.displayName,
    artworkUrl = artworkUrl,
    videoId = GeneratedTrack(name, artist.displayName, artworkUrl, url).youtubeVideoIdOrNull(),
)
