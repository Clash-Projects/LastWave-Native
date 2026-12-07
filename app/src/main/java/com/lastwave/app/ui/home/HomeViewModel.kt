package com.lastwave.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.model.FriendEntry
import com.lastwave.app.data.repository.HomeInitialData
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.data.repository.HomeSortMode
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.model.RecentTrack
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.HomeAlbum
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.ThemeRepository
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraScrobblers
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.util.cleanScrobbleMetadata
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers

enum class HomeStatsSource(@androidx.annotation.StringRes val labelRes: Int, val service: ExtraService? = null) {
    LOCAL(com.lastwave.app.R.string.stats_source_local),
    LIBREFM(com.lastwave.app.R.string.stats_source_librefm, ExtraService.LIBREFM),
    LISTENBRAINZ(com.lastwave.app.R.string.stats_source_listenbrainz, ExtraService.LISTENBRAINZ),
    LAST_FM(com.lastwave.app.R.string.stats_source_lastfm),
}

internal fun resolveStatsSource(
    preferredId: String?,
    lastFmConnected: Boolean,
    listenBrainzConnected: Boolean,
    libreFmConnected: Boolean,
): HomeStatsSource {
    val preferred = HomeStatsSource.entries.firstOrNull { it.name == preferredId }
    val usable = when (preferred) {
        HomeStatsSource.LOCAL -> true
        HomeStatsSource.LAST_FM -> lastFmConnected
        HomeStatsSource.LISTENBRAINZ -> listenBrainzConnected
        HomeStatsSource.LIBREFM -> libreFmConnected
        null -> false
    }
    if (preferred != null && usable) return preferred
    return when {
        lastFmConnected -> HomeStatsSource.LAST_FM
        listenBrainzConnected -> HomeStatsSource.LISTENBRAINZ
        libreFmConnected -> HomeStatsSource.LIBREFM
        else -> HomeStatsSource.LOCAL
    }
}

@Immutable
data class HomeStatsOption(val source: HomeStatsSource, val username: String = "")

@Immutable
data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val username: String = "",
    /** The account whose data is currently loaded — equal to [username]
     *  (the signed-in user) unless viewing a friend's profile via the
     *  friend-switcher (tap the username pill), in which case this is the
     *  friend's Last.fm username instead. Every list/stat on screen
     *  reflects THIS account, not necessarily the signed-in one. */
    val viewingUsername: String = "",
    val stats: HomeStats? = null,
    val nowPlaying: HomeTrack? = null,
    val sortMode: HomeSortMode = HomeSortMode.RECENT,
    val allTracks: List<HomeTrack> = emptyList(),
    val topTracksOverall: List<HomeTrack> = emptyList(),
    val topTracks7Days: List<HomeTrack> = emptyList(),
    val topTracks30Days: List<HomeTrack> = emptyList(),
    /** Top artists / albums podium + genre chips. Last.fm origin when
     *  connected, Room + taste-profile origin in local mode. Empty = hide. */
    val topArtists: List<com.lastwave.app.data.repository.HomeArtistItem> = emptyList(),
    val topAlbums: List<com.lastwave.app.data.repository.HomeAlbum> = emptyList(),
    val topTags: List<String> = emptyList(),
    val page: Int = 1,
    val totalPages: Int = 1,
    val error: String? = null,
    val friends: List<FriendEntry> = emptyList(),
    val isLoadingFriends: Boolean = false,
    val showFriendsSheet: Boolean = false,
    val pinnedFriends: Set<String> = emptySet(),
    /**
     * True when Last.fm is NOT connected or temporarily unreachable and Stats
     * runs in Local Stats Mode (aggregated from the local Room database).
     */
    val isLocalStatsMode: Boolean = false,
    /**
     * True when persisted Last.fm credentials (`username` + `apiKey`) exist.
     * Distinguishes disconnected Guest mode from a temporary offline fallback
     * while signed in, so Stats can recover without requiring a relogin.
     */
    val isLastFmConnected: Boolean = false,
    val extraService: ExtraService? = null,
    val notice: String? = null,
    val statsSource: HomeStatsSource = HomeStatsSource.LOCAL,
    val statsSources: List<HomeStatsOption> = listOf(HomeStatsOption(HomeStatsSource.LOCAL)),
) {
    val isViewingFriend: Boolean get() = viewingUsername.isNotBlank() && viewingUsername != username

    /** Pinned friends first (stable within each group — user.getfriends'
     *  own order otherwise), for the friend-switcher sheet. */
    val sortedFriends: List<FriendEntry> get() = friends.sortedByDescending { it.name in pinnedFriends }
}

@Immutable
sealed interface HomeRow {
    @Immutable
    data class DateHeader(val label: String) : HomeRow
    @Immutable
    data class Track(val track: HomeTrack, val badge: String?) : HomeRow
    @Immutable
    data class Album(val album: HomeAlbum, val badge: String?) : HomeRow
    @Immutable
    data class Artist(val artist: HomeArtistItem, val badge: String?) : HomeRow
}

/** Derives the display list for the current tab — instant, smooth, and accurate. */
fun HomeUiState.visibleRows(context: android.content.Context): List<HomeRow> {
    return when (sortMode) {
        HomeSortMode.RECENT -> {
            val dated = allTracks.filter { it.timestampMillis != null }.sortedByDescending { it.timestampMillis }
            val rows = mutableListOf<HomeRow>()
            nowPlaying?.let { rows += HomeRow.Track(it, badge = null) }

            val cal = Calendar.getInstance()
            val todayYear = cal.get(Calendar.YEAR)
            val todayDay = cal.get(Calendar.DAY_OF_YEAR)
            cal.add(Calendar.DAY_OF_YEAR, -1)
            val yesterdayYear = cal.get(Calendar.YEAR)
            val yesterdayDay = cal.get(Calendar.DAY_OF_YEAR)
            val months = java.text.DateFormatSymbols(context.resources.configuration.locales[0]).shortMonths

            val dayGroups = dated.groupBy {
                cal.timeInMillis = it.timestampMillis ?: 0L
                cal.get(Calendar.YEAR) * 400 + cal.get(Calendar.DAY_OF_YEAR)
            }
            dayGroups.forEach { (_, tracksInDay) ->
                val firstTrackInDay = tracksInDay.firstOrNull()
                if (firstTrackInDay != null && firstTrackInDay.timestampMillis != null) {
                    cal.timeInMillis = firstTrackInDay.timestampMillis
                    val yr = cal.get(Calendar.YEAR)
                    val dy = cal.get(Calendar.DAY_OF_YEAR)
                    val header = when {
                        yr == todayYear && dy == todayDay -> null
                        yr == yesterdayYear && dy == yesterdayDay -> context.getString(com.lastwave.app.R.string.fr_time_yesterday)
                        else -> "${cal.get(Calendar.DAY_OF_MONTH)} ${months[cal.get(Calendar.MONTH)]} $yr"
                    }
                    header?.let { rows += HomeRow.DateHeader(it) }
                }
                val seenKeysInDay = mutableSetOf<String>()
                val countMap = tracksInDay.groupingBy { it.key }.eachCount()
                tracksInDay.forEach { t ->
                    if (seenKeysInDay.add(t.key)) {
                        val count = countMap[t.key] ?: 1
                        rows += HomeRow.Track(t, badge = if (count > 1) "${count}\u00d7" else null)
                    }
                }
            }
            rows
        }
        HomeSortMode.MOST_PLAYED -> {
            val candidateList = if (topTracksOverall.isNotEmpty()) topTracksOverall else allTracks
            val rows = mutableListOf<HomeRow>()
            nowPlaying?.let { rows += HomeRow.Track(it, badge = null) }
            candidateList.filter { !it.isNowPlaying }.sortedByDescending { it.playCount }.forEach { t ->
                rows += HomeRow.Track(t, badge = playCountBadge(t.playCount))
            }
            rows
        }
        HomeSortMode.LAST_7_DAYS -> {
            val candidateList = if (topTracks7Days.isNotEmpty()) topTracks7Days else {
                val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
                allTracks.filter { it.timestampMillis != null && it.timestampMillis >= cutoff }
            }
            val rows = mutableListOf<HomeRow>()
            nowPlaying?.let { rows += HomeRow.Track(it, badge = null) }
            candidateList.filter { !it.isNowPlaying }.sortedByDescending { it.playCount }.forEach { t ->
                rows += HomeRow.Track(t, badge = playCountBadge(t.playCount))
            }
            rows
        }
        HomeSortMode.LAST_30_DAYS -> {
            val candidateList = if (topTracks30Days.isNotEmpty()) topTracks30Days else {
                val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
                allTracks.filter { it.timestampMillis != null && it.timestampMillis >= cutoff }
            }
            val rows = mutableListOf<HomeRow>()
            nowPlaying?.let { rows += HomeRow.Track(it, badge = null) }
            candidateList.filter { !it.isNowPlaying }.sortedByDescending { it.playCount }.forEach { t ->
                rows += HomeRow.Track(t, badge = playCountBadge(t.playCount))
            }
            rows
        }
        HomeSortMode.TOP_ALBUMS -> {
            val rows = mutableListOf<HomeRow>()
            topAlbums.forEach { a ->
                rows += HomeRow.Album(a, badge = playCountBadge(a.playCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
            }
            rows
        }
        HomeSortMode.TOP_ARTISTS -> {
            val rows = mutableListOf<HomeRow>()
            topArtists.forEach { a ->
                rows += HomeRow.Artist(a, badge = playCountBadge(a.playCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
            }
            rows
        }
    }
}

private fun playCountBadge(count: Int): String? {
    if (count <= 0) return null
    return if (count >= 1000) "%.1fk".format(count / 1000.0) else count.toString()
}

private const val LISTEN_TICK_MS = 1_000L

/** Bundles just the fields [HomeUiState.visibleRows] actually reads, so the
 *  background row-computation below only re-runs when one of them changes —
 *  not on every unrelated uiState update (e.g. the friends sheet opening). */
private data class RowsKey(
    val allTracks: List<HomeTrack>,
    val sortMode: HomeSortMode,
    val nowPlaying: HomeTrack?,
    val topTracksOverall: List<HomeTrack>,
    val topTracks7Days: List<HomeTrack>,
    val topTracks30Days: List<HomeTrack>,
    val topArtists: List<com.lastwave.app.data.repository.HomeArtistItem>,
    val topAlbums: List<com.lastwave.app.data.repository.HomeAlbum>,
)


@HiltViewModel
class HomeViewModel @Inject constructor(
    private val homeRepository: HomeRepository,
    private val localStatsRepository: com.lastwave.app.data.repository.LocalStatsRepository,
    private val tasteProfileProvider: com.lastwave.app.data.generate.TasteProfileProvider,
    private val sessionPreferences: SessionPreferences,
    private val themeRepository: ThemeRepository,
    private val viewingProfileState: com.lastwave.app.data.repository.ViewingProfileState,
    private val settingsPreferences: com.lastwave.app.data.local.SettingsPreferences,
    private val scrobbleRepository: com.lastwave.app.data.repository.ScrobbleRepository,
    private val artworkRepository: com.lastwave.app.data.artwork.ArtworkRepository,
    private val musicPlayer: com.lastwave.app.playback.MusicPlayer,
    private val extraScrobblerPreferences: ExtraScrobblerPreferences,
    private val extraStatsRepository: ExtraStatsRepository,
    private val extraScrobblers: ExtraScrobblers,

    @dagger.hilt.android.qualifiers.ApplicationContext private val localizationContext: android.content.Context,
) : ViewModel() {

    companion object {
        private fun isLastFmUsername(username: String): Boolean =
            username.isNotBlank() && !username.equals("Guest User", ignoreCase = true)
    }

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
    private val _listenElapsedSeconds = MutableStateFlow(0)
    val listenElapsedSeconds: StateFlow<Int> = _listenElapsedSeconds.asStateFlow()

    private data class SessionWatchKey(
        val username: String,
        val apiKey: String,
        val extraService: ExtraService? = null,
        val extraAccount: ScrobblerAccount? = null,
        val source: HomeStatsSource = HomeStatsSource.LOCAL,
    )

    private data class StatsSelection(
        val key: SessionWatchKey,
        val options: List<HomeStatsOption>,
        val lastFmConnected: Boolean,
    )

    private val requestedStatsSource = MutableStateFlow<HomeStatsSource?>(null)
    private var loadedSelection: SessionWatchKey? = null
    private fun newStatsScope() = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))
    private var statsScope = newStatsScope()

    @Volatile private var activeExtra: Pair<ExtraService, ScrobblerAccount>? = null
    private var extraCursor: Long? = null
    private var cachedTopTracks: List<HomeTrack> = emptyList()
    private var profileLoadJob: Job? = null
    @Volatile private var pendingSilentRefresh: Boolean = false
    private var fallbackForcedMostPlayed: Boolean = false

    private val _rows = MutableStateFlow<List<HomeRow>>(emptyList())

    /** The current tab's rows, pre-computed off the main thread.
     *  [HomeUiState.visibleRows] filters/groups/sorts the full track
     *  history — with thousands of scrobbles that's real CPU work, and
     *  running it inline inside a Compose `remember` block (as this used
     *  to) ran it on the UI thread every time a new track scrobbled in,
     *  which is exactly when Last.fm polling ticks — causing a visible
     *  stutter on Home right as a track changed. Recomputing it here on
     *  Dispatchers.Default and just handing the UI a finished list keeps
     *  that work off the frame budget entirely. */
    val rows: StateFlow<List<HomeRow>> = _rows.asStateFlow()

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            settingsPreferences.settings.collect { misc ->
                val preferred = HomeStatsSource.entries.firstOrNull { it.name == misc.statsProvider }
                _uiState.update { it.copy(pinnedFriends = misc.pinnedFriends) }
                requestedStatsSource.value = preferred
            }
        }
        viewModelScope.launch {
            combine(
                sessionPreferences.session.filter { it.isLoaded },
                extraScrobblerPreferences.account(ExtraService.LISTENBRAINZ),
                extraScrobblerPreferences.account(ExtraService.LIBREFM),
                requestedStatsSource,
            ) { session, listenBrainz, libreFm, requested ->
                val connected = isLastFmUsername(session.username) && session.apiKey.isNotBlank()
                val options = buildList {
                    add(HomeStatsOption(HomeStatsSource.LOCAL))
                    if (libreFm.connected) add(HomeStatsOption(HomeStatsSource.LIBREFM, libreFm.user))
                    if (listenBrainz.connected) add(HomeStatsOption(HomeStatsSource.LISTENBRAINZ, listenBrainz.user))
                    if (connected) add(HomeStatsOption(HomeStatsSource.LAST_FM, session.username))
                }
                val source = resolveStatsSource(
                    preferredId = requested?.name,
                    lastFmConnected = connected,
                    listenBrainzConnected = listenBrainz.connected,
                    libreFmConnected = libreFm.connected,
                )
                val account = when (source) {
                    HomeStatsSource.LISTENBRAINZ -> listenBrainz
                    HomeStatsSource.LIBREFM -> libreFm
                    else -> null
                }
                StatsSelection(
                    SessionWatchKey(
                        username = account?.user ?: if (source == HomeStatsSource.LAST_FM) session.username else "",
                        apiKey = if (source == HomeStatsSource.LAST_FM) session.apiKey else "",
                        extraService = source.service, extraAccount = account, source = source,
                    ), options, connected,
                )
            }.distinctUntilChanged().collect { selection ->
                val key = selection.key
                _uiState.update { it.copy(statsSources = selection.options, isLastFmConnected = selection.lastFmConnected) }
                if (loadedSelection == key) return@collect
                val viewingFriend = key.source == HomeStatsSource.LAST_FM &&
                    loadedSelection?.source == HomeStatsSource.LAST_FM &&
                    loadedSelection?.username == key.username && _uiState.value.isViewingFriend
                loadedSelection = key
                if (viewingFriend) return@collect
                // All requests here belong to the selected source, including metadata and paging.
                statsScope.cancel()
                statsScope = newStatsScope()
                profileLoadJob = null
                pendingSilentRefresh = false
                pageLoadInFlight = false
                cachedTopTracks = emptyList()
                extraCursor = null
                viewingProfileState.set(null)
                activeExtra = key.extraService?.let { it to requireNotNull(key.extraAccount) }
                _uiState.update {
                    HomeUiState(
                        username = key.username, viewingUsername = key.username,
                        statsSource = key.source, statsSources = selection.options,
                        isLastFmConnected = selection.lastFmConnected, extraService = key.extraService,
                        pinnedFriends = it.pinnedFriends,
                    )
                }
                when (key.source) {
                    HomeStatsSource.LOCAL -> loadLocalStats()
                    HomeStatsSource.LAST_FM -> loadForUsername(key.username, isConnectedSession = true)
                    else -> loadExtraStats(requireNotNull(key.extraService), requireNotNull(key.extraAccount), initial = true)
                }
            }
        }
        viewModelScope.launch {
            extraScrobblers.scrobbleEvents.collect { service ->
                if (activeExtra?.first == service) {
                    delay(1200L)
                    refreshSilently()
                }
            }
        }
        viewModelScope.launch {
            musicPlayer.stateWithoutProgress
                .map { Triple(it.current, it.isPlaying, it.current?.artworkUrl) }
                .distinctUntilChanged()
                .collect {
                    val state = _uiState.value
                    if (!state.isViewingFriend && (state.statsSource == HomeStatsSource.LOCAL || state.isLocalStatsMode)) {
                        val np = localNowPlayingTrack(musicPlayer.stateWithoutProgress.value, state.nowPlaying)
                        if (np != state.nowPlaying) {
                            notifyNowPlayingArtwork(np)
                            _uiState.update { current -> current.copy(nowPlaying = np) }
                        }
                    }
                }
        }
        viewModelScope.launch {
            localStatsRepository.observeChanges().collect {
                val state = _uiState.value
                if (!state.isViewingFriend && (state.statsSource == HomeStatsSource.LOCAL || state.isLocalStatsMode)) {
                    refreshSilently()
                }
            }
        }
        viewModelScope.launch {
            scrobbleRepository.scrobbleEvents.collect {
                val state = _uiState.value
                // Local Room inserts are immediately queryable; remote Last.fm needs a short index delay.
                if (state.statsSource != HomeStatsSource.LOCAL && !state.isLocalStatsMode) {
                    delay(1200L)
                }
                refreshSilently()
            }
        }
        viewModelScope.launch {
            uiState
                .map {
                    RowsKey(
                        allTracks = it.allTracks,
                        sortMode = it.sortMode,
                        nowPlaying = it.nowPlaying,
                        topTracksOverall = it.topTracksOverall,
                        topTracks7Days = it.topTracks7Days,
                        topTracks30Days = it.topTracks30Days,
                        topArtists = it.topArtists,
                        topAlbums = it.topAlbums,
                    )
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    val computed = withContext(Dispatchers.Default) {
                        HomeUiState(
                            allTracks = key.allTracks,
                            sortMode = key.sortMode,
                            nowPlaying = key.nowPlaying,
                            topTracksOverall = key.topTracksOverall,
                            topTracks7Days = key.topTracks7Days,
                            topTracks30Days = key.topTracks30Days,
                            topArtists = key.topArtists,
                            topAlbums = key.topAlbums,
                        ).visibleRows(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext))
                    }
                    _rows.value = computed
                }
        }
    }

    /** Dynamic Now Playing Theme (§5): tells ThemeRepository what track is
     *  currently playing so it can resolve real artwork (through the same
     *  Last.fm -> iTunes fallback every other screen uses) and extract an
     *  accent color from it. Cheap and safe to call every time nowPlaying is
     *  (re)computed, including from every poll tick — ThemeRepository
     *  dedupes on the track's cache key internally, so this only triggers
     *  real work when the track actually changes. */
    private fun notifyNowPlayingArtwork(track: HomeTrack?) {
        themeRepository.updateNowPlayingArtwork(track?.name, track?.artist)
    }

    private fun mergeRecentWithTop(
        nowPlaying: RecentTrack?,
        recent: List<RecentTrack>,
        topTracks: List<HomeTrack>,
        previousNowPlaying: HomeTrack? = _uiState.value.nowPlaying,
    ): Pair<HomeTrack?, List<HomeTrack>> {
        val topCountByKey = topTracks.associate { "${it.name.lowercase()}|${it.artist.lowercase()}" to it.playCount }
        val recentAsHome = recent.map { t ->
            val safeArtist = t.artist.displayName.takeIf { !com.lastwave.app.util.ArtistHelper.isPlayCountOrStat(it) } ?: ""
            val key = "${t.name.lowercase()}|${safeArtist.lowercase()}"
            HomeTrack(
                name = t.name,
                artist = safeArtist,
                artworkUrl = t.artworkUrl,
                timestampMillis = t.date?.uts?.toLongOrNull()?.times(1000),
                playCount = topCountByKey[key] ?: 0,
            )
        }
        val recentKeys = recentAsHome.map { it.key }.toSet()
        val extra = topTracks.filter { it.key !in recentKeys }
        val nowPlayingHome = nowPlaying?.let { np ->
            // Keep the previous HomeTrack instance structurally identical when
            // the same track is still playing: stamping a fresh wall-clock
            // timestamp on every 12s poll changed the data-class identity and
            // forced every downstream remember/derive on Home to recompute.
            val previous = previousNowPlaying
            val safeNpArtist = np.artist.displayName.takeIf { !com.lastwave.app.util.ArtistHelper.isPlayCountOrStat(it) } ?: ""
            val sameTrackStillPlaying = previous != null && previous.isNowPlaying &&
                previous.name.equals(np.name, ignoreCase = true) &&
                previous.artist.equals(safeNpArtist, ignoreCase = true)
            HomeTrack(
                name = np.name,
                artist = safeNpArtist,
                artworkUrl = np.artworkUrl,
                timestampMillis = if (sameTrackStillPlaying && previous != null) previous.timestampMillis else System.currentTimeMillis(),
                playCount = 0,
                isNowPlaying = true,
            )
        }
        return nowPlayingHome to (recentAsHome + extra)
    }

    private fun applyLastFmInitialData(
        username: String,
        data: HomeInitialData,
        connected: Boolean,
    ) {
        cachedTopTracks = data.topTracks
        val (nowPlaying, merged) = mergeRecentWithTop(data.recent.nowPlaying, data.recent.tracks, data.topTracks)
        notifyNowPlayingArtwork(nowPlaying)
        val resetFallbackSort = fallbackForcedMostPlayed
        fallbackForcedMostPlayed = false
        _uiState.update { state ->
            state.copy(
                isLoading = false,
                isRefreshing = false,
                viewingUsername = username,
                stats = data.stats,
                nowPlaying = nowPlaying,
                allTracks = merged,
                topTracksOverall = data.topTracks,
                page = data.recent.page,
                totalPages = data.recent.totalPages,
                sortMode = if (resetFallbackSort && state.sortMode == HomeSortMode.MOST_PLAYED) {
                    HomeSortMode.RECENT
                } else {
                    state.sortMode
                },
                isLocalStatsMode = false,
                isLastFmConnected = connected,
                error = null,
            )
        }
        preloadPeriodTracks()
        preloadTopMeta(username)
    }

    private data class LocalUiLists(
        val recent: List<HomeTrack>,
        val week: List<HomeTrack>,
        val month: List<HomeTrack>,
        val nowPlaying: HomeTrack?,
    )

    private fun localNowPlayingTrack(
        playerState: MusicPlayerState,
        previous: HomeTrack? = _uiState.value.nowPlaying,
    ): HomeTrack? {
        val track = playerState.current ?: return null
        if (!playerState.isPlaying) return null
        val isEpisode = track.mediaType != MediaType.SONG ||
            !track.showId.isNullOrBlank() ||
            track.artist.equals("Podcast", ignoreCase = true)
        if (isEpisode) return null
        val (cleanTitle, cleanArtist) = cleanScrobbleMetadata(track.title, track.artist)
        val title = cleanTitle.ifBlank { track.title }.trim()
        val artist = cleanArtist.ifBlank { track.artist }.trim()
        if (title.isBlank()) return null
        val sameTrack = previous != null && previous.isNowPlaying &&
            previous.name.equals(title, ignoreCase = true) &&
            previous.artist.equals(artist, ignoreCase = true)
        return HomeTrack(
            name = title,
            artist = artist,
            artworkUrl = track.artworkUrl ?: previous?.takeIf { sameTrack }?.artworkUrl,
            timestampMillis = if (sameTrack) previous!!.timestampMillis else System.currentTimeMillis(),
            playCount = 0,
            isNowPlaying = true,
            videoId = track.videoId,
        )
    }

    private fun buildLocalUiLists(
        local: com.lastwave.app.data.repository.LocalStatsRepository.LocalStats,
        previousNowPlaying: HomeTrack?,
        includeNowPlaying: Boolean,
    ): LocalUiLists {
        val topByKey = local.topTracks.associateBy { it.key }
        val recentFromHistory = local.history.map { event ->
            val meta = topByKey[event.trackKey]
            HomeTrack(
                name = event.title,
                artist = event.artist,
                artworkUrl = meta?.artworkUrl,
                timestampMillis = event.listenedAtMillis,
                playCount = meta?.playCount ?: 1,
                videoId = meta?.videoId,
                album = event.album,
                durationMs = event.durationMs,
            )
        }
        val seenInHistory = local.history.mapTo(HashSet()) { it.trackKey }
        val legacyOnly = local.topTracks.filter { it.key !in seenInHistory }
        val recent = recentFromHistory + legacyOnly
        val now = System.currentTimeMillis()
        fun rankedSince(days: Long): List<HomeTrack> =
            local.history.filter { it.listenedAtMillis >= now - days * 86_400_000L }
                .groupBy { it.trackKey }.values.map { events ->
                    val first = events.first()
                    val meta = topByKey[first.trackKey]
                    HomeTrack(
                        name = first.title,
                        artist = first.artist,
                        artworkUrl = meta?.artworkUrl,
                        timestampMillis = first.listenedAtMillis,
                        playCount = events.size,
                        videoId = meta?.videoId,
                        album = first.album,
                        durationMs = events.firstOrNull { it.durationMs > 0L }?.durationMs ?: 0L,
                    )
                }.sortedByDescending { it.playCount }
        val nowPlaying = if (includeNowPlaying) {
            localNowPlayingTrack(musicPlayer.stateWithoutProgress.value, previousNowPlaying)
        } else null
        return LocalUiLists(
            recent = recent,
            week = rankedSince(7L),
            month = rankedSince(30L),
            nowPlaying = nowPlaying,
        )
    }

    /**
     * Aggregates recorded local playback and imported dated history when
     * Last.fm is disconnected or temporarily unreachable.
     */
    private suspend fun tryLoadLocalStats(username: String, isConnected: Boolean): Boolean {
        val local = runCatching { localStatsRepository.loadFast(historyLimit = 80) }.getOrNull()
        currentCoroutineContext().ensureActive()
        if (activeExtra != null || local == null) return false
        val lists = withContext(Dispatchers.Default) {
            buildLocalUiLists(
                local = local,
                previousNowPlaying = _uiState.value.nowPlaying,
                includeNowPlaying = !_uiState.value.isViewingFriend,
            )
        }
        currentCoroutineContext().ensureActive()
        if (activeExtra != null) return false
        cachedTopTracks = local.topTracks
        val onlyUndatedLegacy = lists.recent.none { it.timestampMillis != null } && local.topTracks.isNotEmpty()
        fallbackForcedMostPlayed = onlyUndatedLegacy
        notifyNowPlayingArtwork(lists.nowPlaying)
        _uiState.update { state ->
            state.copy(
                isLoading = false,
                isRefreshing = false,
                viewingUsername = username,
                stats = local.stats,
                nowPlaying = lists.nowPlaying,
                sortMode = if (onlyUndatedLegacy && state.sortMode == HomeSortMode.RECENT) HomeSortMode.MOST_PLAYED else state.sortMode,
                allTracks = lists.recent,
                topTracksOverall = local.topTracks,
                topTracks7Days = lists.week,
                topTracks30Days = lists.month,
                topArtists = local.topArtists.take(10),
                topAlbums = local.topAlbums.take(10),
                page = 1,
                totalPages = 1,
                isLocalStatsMode = true,
                isLastFmConnected = isConnected,
                notice = null,
                error = null,
            )
        }
        preloadLocalTags()
        enrichArtistArtworks(local.topArtists.take(10))
        statsScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val (week, month) = coroutineScope {
                val w = async { runCatching { localStatsRepository.loadPeriodTracks(now - 7L * 86_400_000L) }.getOrNull() }
                val m = async { runCatching { localStatsRepository.loadPeriodTracks(now - 30L * 86_400_000L) }.getOrNull() }
                w.await() to m.await()
            }
            currentCoroutineContext().ensureActive()
            _uiState.update { state ->
                if (!state.isLocalStatsMode) state else state.copy(
                    topTracks7Days = week ?: state.topTracks7Days,
                    topTracks30Days = month ?: state.topTracks30Days,
                )
            }
        }
        return true
    }

    /** Genre chips from the taste profile (Last.fm tags or chart defaults for
     *  guests). Never fails the Stats screen — empty means hide the row. */
    private fun preloadLocalTags() {
        if (_uiState.value.statsSource == HomeStatsSource.LOCAL) return
        statsScope.launch(Dispatchers.IO) {
            val tags = runCatching { tasteProfileProvider.get().topTags.toList() }
                .getOrDefault(emptyList()).take(8)
            currentCoroutineContext().ensureActive()
            if (activeExtra == null) _uiState.update { it.copy(topTags = tags) }
        }
    }

    /** Podium meta for a connected Last.fm account: top artists + albums for
     *  [username] (own or friend) plus own taste tags. Each fetch fails
     *  independently so one flaky call never clears the others. */
    private fun preloadTopMeta(username: String, period: String = "overall") {
        statsScope.launch(Dispatchers.IO) {
            homeRepository.fetchTopArtistsForPeriod(period, 10, username = username)
                .onSuccess { artists ->
                    currentCoroutineContext().ensureActive()
                    if (_uiState.value.statsSource != HomeStatsSource.LAST_FM || _uiState.value.viewingUsername != username || _uiState.value.isLocalStatsMode) return@onSuccess
                    val top = artists.take(10)
                    _uiState.update { it.copy(topArtists = top) }
                    enrichArtistArtworks(top)
                }
        }
        statsScope.launch(Dispatchers.IO) {
            homeRepository.fetchTopAlbums(period = period, limit = 10, username = username)
                .onSuccess { albums ->
                    currentCoroutineContext().ensureActive()
                    if (_uiState.value.statsSource != HomeStatsSource.LAST_FM || _uiState.value.viewingUsername != username || _uiState.value.isLocalStatsMode) return@onSuccess
                    _uiState.update { it.copy(topAlbums = albums.take(10)) }
                }
        }
        // Tags are personal (own taste), not the viewed friend's.
        if (!isLastFmUsername(_uiState.value.username)) {
            preloadLocalTags()
            return
        }
        if (_uiState.value.isViewingFriend) {
            _uiState.update { it.copy(topTags = emptyList()) }
            return
        }
        statsScope.launch(Dispatchers.IO) {
            val tags = runCatching { tasteProfileProvider.get().topTags.toList() }
                .getOrDefault(emptyList()).take(8)
            currentCoroutineContext().ensureActive()
            if (activeExtra == null) _uiState.update { it.copy(topTags = tags) }
        }
    }

    private fun preloadPeriodTracks() {
        val target = _uiState.value.viewingUsername
        statsScope.launch(Dispatchers.IO) {
            homeRepository.fetchTopTracksForPeriod("7day", 50, username = target).onSuccess { tracks ->
                currentCoroutineContext().ensureActive()
                if (_uiState.value.statsSource == HomeStatsSource.LAST_FM && _uiState.value.viewingUsername == target) {
                    _uiState.update { it.copy(topTracks7Days = tracks) }
                }
            }
        }
        statsScope.launch(Dispatchers.IO) {
            homeRepository.fetchTopTracksForPeriod("1month", 50, username = target).onSuccess { tracks ->
                currentCoroutineContext().ensureActive()
                if (_uiState.value.statsSource == HomeStatsSource.LAST_FM && _uiState.value.viewingUsername == target) {
                    _uiState.update { it.copy(topTracks30Days = tracks) }
                }
            }
        }
    }

    private fun enrichArtistArtworks(artists: List<HomeArtistItem>) {
        if (artists.isEmpty()) return
        val expectedNames = artists.map { it.name }
        statsScope.launch(Dispatchers.IO) {
            val updated = artists.map { artist ->
                if (artist.artworkUrl.isNullOrBlank()) {
                    val resolved = artworkRepository.resolveArtist(artist.name)
                    if (resolved != null) artist.copy(artworkUrl = resolved) else artist
                } else artist
            }
            currentCoroutineContext().ensureActive()
            _uiState.update { state ->
                if (state.topArtists.map { it.name } == expectedNames) {
                    state.copy(topArtists = updated)
                } else {
                    state
                }
            }
        }
    }

    private fun flushQueuedSilentRefresh(finishedJob: Job?) {
        if (profileLoadJob === finishedJob && pendingSilentRefresh) {
            pendingSilentRefresh = false
            refreshSilently()
        }
    }

    private fun loadExtraStats(
        service: ExtraService,
        account: ScrobblerAccount,
        initial: Boolean = false,
        silent: Boolean = false,
    ) {
        if (silent && profileLoadJob?.isActive == true) {
            pendingSilentRefresh = true
            return
        }
        pendingSilentRefresh = false
        profileLoadJob?.cancel()
        if (initial) {
            cachedTopTracks = emptyList()
            extraCursor = null
            fallbackForcedMostPlayed = false
            _uiState.update {
                HomeUiState(
                    username = account.user,
                    viewingUsername = account.user,
                    extraService = service,
                    statsSource = it.statsSource,
                    statsSources = it.statsSources,
                    isLastFmConnected = it.isLastFmConnected,
                    sortMode = if (it.isLocalStatsMode) HomeSortMode.RECENT else it.sortMode,
                    pinnedFriends = it.pinnedFriends,
                )
            }
        } else if (!silent) _uiState.update { it.copy(isRefreshing = true, error = null) }
        val job = statsScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val self = currentCoroutineContext()[Job]
            try {
                val (result, localBrainz) = coroutineScope {
                    val remoteDef = async {
                        if (initial) extraStatsRepository.fetch(service, account) else extraStatsRepository.fetchFresh(service, account)
                    }
                    val localDef = if (service == ExtraService.LISTENBRAINZ) {
                        async { runCatching { localStatsRepository.loadSourceSummary("listenbrainz", historyLimit = 80) }.getOrNull() }
                    } else null
                    remoteDef.await() to localDef?.await()
                }
                currentCoroutineContext().ensureActive()
                if (activeExtra != (service to account)) return@launch
                result.fold(
                    onSuccess = { rawData ->
                        currentCoroutineContext().ensureActive()
                        val data = mergeListenBrainzWithLocal(rawData, localBrainz)
                        cachedTopTracks = data.topTracks
                        extraCursor = data.cursor
                        notifyNowPlayingArtwork(data.nowPlaying)
                        _uiState.update {
                            if (activeExtra != (service to account)) it else it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                stats = data.stats,
                                username = data.username ?: it.username,
                                viewingUsername = data.username ?: it.viewingUsername,
                                nowPlaying = data.nowPlaying,
                                allTracks = data.recent,
                                topTracksOverall = data.topTracks,
                                topTracks7Days = data.topTracks7Days,
                                topTracks30Days = data.topTracks30Days,
                                topArtists = data.topArtists,
                                topAlbums = data.topAlbums,
                                page = data.page,
                                totalPages = data.totalPages,
                                error = null,
                                notice = data.warning,
                            )
                        }
                        enrichArtistArtworks(data.topArtists.take(10))
                    },
                    onFailure = {
                        _uiState.update {
                            if (activeExtra != (service to account)) it else it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                error = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_load_1_s_stats_pull_down_to_retry, (service.displayName).toString()),
                            )
                        }
                    },
                )
            } finally {
                if (profileLoadJob === self && _uiState.value.isRefreshing) {
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }
        profileLoadJob = job
        job.invokeOnCompletion { flushQueuedSilentRefresh(job) }
        job.start()
    }

    fun selectStatsSource(source: HomeStatsSource) {
        if (_uiState.value.statsSources.none { it.source == source }) return
        requestedStatsSource.value = source
        if (_uiState.value.statsSource == source && _uiState.value.isViewingFriend) returnToOwnProfile()
    }

    private fun loadLocalStats(refresh: Boolean = false, silent: Boolean = false) {
        if (silent && profileLoadJob?.isActive == true) {
            pendingSilentRefresh = true
            return
        }
        pendingSilentRefresh = false
        profileLoadJob?.cancel()
        if (refresh && !silent) _uiState.update { it.copy(isRefreshing = true, error = null) }
        val job = statsScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val self = currentCoroutineContext()[Job]
            try {
                if (!tryLoadLocalStats("", _uiState.value.isLastFmConnected)) {
                    _uiState.update { it.copy(isLoading = false, isRefreshing = false, error = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.home_could_not_load_local_stats)) }
                }
            } finally {
                if (profileLoadJob === self && _uiState.value.isRefreshing) {
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }
        profileLoadJob = job
        job.invokeOnCompletion { flushQueuedSilentRefresh(job) }
        job.start()
    }

    fun refresh() {
        if (_uiState.value.statsSource == HomeStatsSource.LOCAL) {
            loadLocalStats(refresh = true)
            return
        }
        activeExtra?.let { (service, account) ->
            loadExtraStats(service, account)
            return
        }
        // When degraded to local stats while signed in, pull-to-refresh must
        // retry Last.fm instead of trapping the user until relogin.
        if (_uiState.value.isLocalStatsMode && !_uiState.value.isViewingFriend) {
            statsScope.launch(Dispatchers.IO) {
                _uiState.update { it.copy(isRefreshing = true) }
                val session = sessionPreferences.awaitLoadedSession()
                val connected = isLastFmUsername(session.username) && session.apiKey.isNotBlank()
                if (connected) {
                    var recovered = false
                    homeRepository.fetchInitialData(username = session.username, forceRefresh = true)
                        .onSuccess { data ->
                            currentCoroutineContext().ensureActive()
                            if (activeExtra != null) return@launch
                            applyLastFmInitialData(session.username, data, connected = true)
                            recovered = true
                        }
                    if (recovered) return@launch
                }
                if (!tryLoadLocalStats(session.username, isConnected = connected)) {
                    _uiState.update { it.copy(isRefreshing = false, error = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.home_could_not_load_local_stats)) }
                }
            }
            return
        }
        val target = _uiState.value.viewingUsername
        pendingSilentRefresh = false
        profileLoadJob?.cancel()
        val job = statsScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val self = currentCoroutineContext()[Job]
            _uiState.update { it.copy(isRefreshing = true) }
            try {
                val recent = homeRepository.fetchRecentTracks(username = target, forceRefresh = true)
                val statsResult = homeRepository.fetchStats(username = target, forceRefresh = true)
                currentCoroutineContext().ensureActive()
                if (activeExtra != null) return@launch
                recent.fold(
                    onSuccess = { page ->
                        currentCoroutineContext().ensureActive()
                        val (nowPlaying, merged) = mergeRecentWithTop(page.nowPlaying, page.tracks, cachedTopTracks)
                        notifyNowPlayingArtwork(nowPlaying)
                        val freshStats = statsResult.getOrNull()
                        _uiState.update { state ->
                            val baseStats = freshStats ?: state.stats
                            val resolvedStats = if (baseStats != null && baseStats.scrobbles <= 0L && page.totalScrobbles > 0L) {
                                baseStats.copy(scrobbles = page.totalScrobbles)
                            } else baseStats
                            state.copy(
                                isRefreshing = false,
                                stats = resolvedStats,
                                nowPlaying = nowPlaying,
                                allTracks = merged,
                                page = page.page,
                                totalPages = page.totalPages,
                                error = null,
                            )
                        }
                        preloadPeriodTracks()
                    },
                    onFailure = { e -> _uiState.update { it.copy(isRefreshing = false, error = e.message) } },
                )
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                _uiState.update { it.copy(isRefreshing = false, error = e.message) }
            } finally {
                if (profileLoadJob === self && _uiState.value.isRefreshing) _uiState.update { it.copy(isRefreshing = false) }
            }
        }
        profileLoadJob = job
        job.invokeOnCompletion { flushQueuedSilentRefresh(job) }
        job.start()
    }

    private var pageLoadInFlight = false

    fun loadNextPage() {
        val current = _uiState.value
        if (current.statsSource == HomeStatsSource.LOCAL || current.isLoading || current.page >= current.totalPages) return
        activeExtra?.let { (service, account) ->
            if (pageLoadInFlight) return
            pageLoadInFlight = true
            statsScope.launch(Dispatchers.IO) {
                try {
                    val result = extraStatsRepository.fetchRecent(service, account, current.page + 1, extraCursor)
                    currentCoroutineContext().ensureActive()
                    if (activeExtra != (service to account)) return@launch
                    result.fold(
                        onSuccess = { page ->
                            currentCoroutineContext().ensureActive()
                            extraCursor = page.cursor
                            _uiState.update { state ->
                                state.copy(allTracks = state.allTracks + page.tracks,
                                    page = page.page, totalPages = page.totalPages, error = null)
                            }
                        },
                        onFailure = { _uiState.update { it.copy(error = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_couldn_t_load_more_1_s_listens_pull_down_to_retry, (service.displayName).toString())) } },
                    )
                } finally {
                    if (currentCoroutineContext()[Job]?.isActive == true) pageLoadInFlight = false
                }
            }
            return
        }
        // One page request at a time: oscillation around the "near end"
        // scroll threshold used to fire duplicate concurrent requests for
        // the same page while the first fetch was still in flight.
        if (pageLoadInFlight) return
        pageLoadInFlight = true
        statsScope.launch(Dispatchers.IO) {
            try {
                homeRepository.fetchRecentTracks(page = current.page + 1, username = current.viewingUsername).onSuccess { page ->
                    currentCoroutineContext().ensureActive()
                    if (activeExtra != null) return@onSuccess
                    val (_, merged) = mergeRecentWithTop(null, page.tracks, cachedTopTracks)
                    _uiState.update { state ->
                        val existingKeys = state.allTracks.map { it.key to it.timestampMillis }.toSet()
                        val newOnes = merged.filter { (it.key to it.timestampMillis) !in existingKeys }
                        state.copy(
                            allTracks = state.allTracks + newOnes,
                            page = page.page,
                            totalPages = page.totalPages,
                        )
                    }
                }
            } finally {
                if (currentCoroutineContext()[Job]?.isActive == true) pageLoadInFlight = false
            }
        }
    }

    fun setSortMode(mode: HomeSortMode) {
        _uiState.update { it.copy(sortMode = mode) }
        if (_uiState.value.statsSource != HomeStatsSource.LAST_FM) return
        val target = _uiState.value.viewingUsername
        
        val period = when (mode) {
            HomeSortMode.RECENT, HomeSortMode.MOST_PLAYED, HomeSortMode.TOP_ALBUMS, HomeSortMode.TOP_ARTISTS -> "overall"
            HomeSortMode.LAST_7_DAYS -> "7day"
            HomeSortMode.LAST_30_DAYS -> "1month"
        }
        if (!_uiState.value.isLocalStatsMode) {
            preloadTopMeta(target, period)
        }
        
        if (mode == HomeSortMode.LAST_7_DAYS && _uiState.value.topTracks7Days.isEmpty()) {
            statsScope.launch(Dispatchers.IO) {
                homeRepository.fetchTopTracksForPeriod("7day", 50, username = target).onSuccess { tracks ->
                    currentCoroutineContext().ensureActive()
                    _uiState.update { it.copy(topTracks7Days = tracks) }
                }
            }
        } else if (mode == HomeSortMode.LAST_30_DAYS && _uiState.value.topTracks30Days.isEmpty()) {
            statsScope.launch(Dispatchers.IO) {
                homeRepository.fetchTopTracksForPeriod("1month", 50, username = target).onSuccess { tracks ->
                    currentCoroutineContext().ensureActive()
                    _uiState.update { it.copy(topTracks30Days = tracks) }
                }
            }
        }
    }

    /** Opens the friend-switcher sheet — lazily loads the signed-in user's
     *  own friends list (user.getfriends) the first time it's opened. */
    fun openFriendsSheet() {
        if (_uiState.value.statsSource != HomeStatsSource.LAST_FM) return
        _uiState.update { it.copy(showFriendsSheet = true) }
        if (_uiState.value.friends.isEmpty()) {
            statsScope.launch(Dispatchers.IO) {
                _uiState.update { it.copy(isLoadingFriends = true) }
                val result = homeRepository.fetchFriends()
                currentCoroutineContext().ensureActive()
                result.fold(
                    onSuccess = { list ->
                        currentCoroutineContext().ensureActive()
                        _uiState.update { it.copy(friends = list, isLoadingFriends = false) }
                    },
                    onFailure = { _uiState.update { it.copy(isLoadingFriends = false) } },
                )
            }
        }
    }

    fun dismissFriendsSheet() {
        _uiState.update { it.copy(showFriendsSheet = false) }
    }

    fun toggleFriendPinned(username: String) {
        viewModelScope.launch { settingsPreferences.toggleFriendPinned(username) }
    }

    /** Switches the whole Home screen over to a friend's data — every
     *  fetch (recent tracks, stats, top tracks for every period) re-runs
     *  for [friend]'s username instead of the signed-in one. */
    fun viewFriend(friend: FriendEntry) {
        if (_uiState.value.statsSource != HomeStatsSource.LAST_FM) return
        _uiState.update { it.copy(showFriendsSheet = false) }
        viewingProfileState.set(friend.name)
        loadForUsername(friend.name)
    }

    /** Switches back to the signed-in user's own data. */
    fun returnToOwnProfile() {
        viewingProfileState.set(null)
        if (_uiState.value.statsSource == HomeStatsSource.LOCAL) {
            loadLocalStats()
            return
        }
        activeExtra?.let { (service, account) ->
            loadExtraStats(service, account, initial = true)
            return
        }
        loadForUsername(_uiState.value.username)
    }

    private fun loadForUsername(username: String, isConnectedSession: Boolean? = null) {
        profileLoadJob?.cancel()
        profileLoadJob = statsScope.launch(Dispatchers.IO) {
            val connected = isConnectedSession ?: run {
                val session = sessionPreferences.awaitLoadedSession()
                isLastFmUsername(session.username) && session.apiKey.isNotBlank()
            }
            val currentOwn = _uiState.value.username
            val isOwnProfile = !isLastFmUsername(username) || username == currentOwn
            // Blank / "Guest User" (or signed-in username missing an API key) runs locally.
            if (!isLastFmUsername(username) || (isOwnProfile && !connected)) {
                _uiState.update {
                    it.copy(
                        isLoading = true,
                        error = null,
                        viewingUsername = username,
                        isLastFmConnected = connected,
                    )
                }
                if (!tryLoadLocalStats(username, isConnected = connected)) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            viewingUsername = username,
                            stats = null,
                            allTracks = emptyList(),
                            topTracksOverall = emptyList(),
                            isLocalStatsMode = true,
                            isLastFmConnected = connected,
                            error = com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.home_could_not_load_local_stats),
                        )
                    }
                }
                return@launch
            }
            _uiState.update {
                it.copy(
                    isLoading = true,
                    error = null,
                    viewingUsername = username,
                    isLastFmConnected = connected,
                    // Reset period caches from the previous account — the
                    // 7-day/30-day tabs would otherwise briefly show the
                    // last-viewed account's tracks under the new one's name.
                    topTracks7Days = emptyList(),
                    topTracks30Days = emptyList(),
                )
            }
            val result = homeRepository.fetchInitialData(username = username)
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = { data ->
                    currentCoroutineContext().ensureActive()
                    applyLastFmInitialData(username, data, connected)
                },
                onFailure = { e ->
                    // Own profile failing (e.g. offline / cold-start timeout)
                    // degrades to local mode; friend failures stay errors.
                    if (isOwnProfile) {
                        if (!tryLoadLocalStats(username, isConnected = connected)) {
                            _uiState.update {
                                it.copy(isLoading = false, error = e.message ?: com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.home_could_not_load_that_profile))
                            }
                        }
                    } else {
                        _uiState.update { it.copy(isLoading = false, error = e.message ?: com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.home_could_not_load_that_profile)) }
                    }
                },
            )
        }
    }

    fun refreshSilently() {
        if (_uiState.value.statsSource == HomeStatsSource.LOCAL) {
            loadLocalStats(refresh = true, silent = true)
            return
        }
        activeExtra?.let { (service, account) ->
            loadExtraStats(service, account, silent = true)
            return
        }
        // Recover automatically to Last.fm when signed in if earlier cold-start
        // fell back to local stats; otherwise refresh Room aggregates cheaply.
        if (_uiState.value.isLocalStatsMode && !_uiState.value.isViewingFriend) {
            statsScope.launch(Dispatchers.IO) {
                val session = sessionPreferences.awaitLoadedSession()
                val connected = isLastFmUsername(session.username) && session.apiKey.isNotBlank()
                if (connected) {
                    val result = runCatching {
                        homeRepository.fetchInitialData(username = session.username, forceRefresh = true)
                    }.getOrNull()
                    var recovered = false
                    result?.onSuccess { data ->
                        currentCoroutineContext().ensureActive()
                        if (activeExtra != null) return@launch
                        if (!_uiState.value.isViewingFriend) {
                            applyLastFmInitialData(session.username, data, connected = true)
                        }
                        recovered = true
                    }
                    if (recovered) return@launch
                }
                tryLoadLocalStats(session.username, isConnected = connected)
            }
            return
        }
        val target = _uiState.value.viewingUsername
        if (target.isBlank() || target.equals("Guest User", ignoreCase = true)) return
        statsScope.launch(Dispatchers.IO) {
            runCatching {
                var recentTotalScrobbles = 0L
                val recent = homeRepository.fetchRecentTracks(username = target, forceRefresh = true)
                currentCoroutineContext().ensureActive()
                recent.onSuccess { page ->
                    if (activeExtra != null) return@launch
                    recentTotalScrobbles = page.totalScrobbles
                    val (nowPlaying, merged) = mergeRecentWithTop(page.nowPlaying, page.tracks, cachedTopTracks)
                    notifyNowPlayingArtwork(nowPlaying)
                    _uiState.update { state ->
                        val baseStats = state.stats
                        val resolvedStats = if (baseStats != null && baseStats.scrobbles <= 0L && page.totalScrobbles > 0L) {
                            baseStats.copy(scrobbles = page.totalScrobbles)
                        } else baseStats
                        state.copy(
                            stats = resolvedStats,
                            nowPlaying = nowPlaying,
                            allTracks = merged,
                            page = page.page,
                            totalPages = page.totalPages,
                        )
                    }
                }
                homeRepository.fetchStats(username = target, forceRefresh = true).onSuccess { freshStats ->
                    currentCoroutineContext().ensureActive()
                    if (activeExtra != null) return@launch
                    _uiState.update { state ->
                        val finalScrobbles = when {
                            freshStats.scrobbles > 0L -> freshStats.scrobbles
                            recentTotalScrobbles > 0L -> recentTotalScrobbles
                            (state.stats?.scrobbles ?: 0L) > 0L -> state.stats!!.scrobbles
                            else -> 0L
                        }
                        val resolved = if (freshStats.scrobbles <= 0L && finalScrobbles > 0L) {
                            freshStats.copy(scrobbles = finalScrobbles)
                        } else freshStats
                        state.copy(stats = resolved)
                    }
                }
            }
        }
    }

    /** Call from a lifecycle-aware LaunchedEffect(repeatOnLifecycle(STARTED)) so it stops
     *  the moment the screen backgrounds. */
    suspend fun pollWhileActive() = coroutineScope {
        // Retry Last.fm automatically when Home resumes while stuck in an
        // offline fallback for a signed-in user; already-loaded Last.fm sessions
        // stay manual-refresh only.
        val current = _uiState.value
        if (current.extraService != null && !current.isLoading) refreshSilently()
        if (!current.isLoading && !current.isViewingFriend &&
            (current.statsSource == HomeStatsSource.LOCAL ||
                (current.isLocalStatsMode && current.statsSource == HomeStatsSource.LAST_FM))
        ) {
            refreshSilently()
        }
        launch {
            while (true) {
                delay(30_000L)
                if (!_uiState.value.isLoading && !_uiState.value.isRefreshing) refreshSilently()
            }
        }
        // Counts your own listening on top of the lifetime estimate. Keyed on the
        // stale Last.fm nowPlaying (no longer polled) it kept counting after playback stopped.
        combine(musicPlayer.state.map { it.isPlaying }, _uiState.map { it.isViewingFriend }) { playing, friend ->
            playing && !friend
        }.distinctUntilChanged().collectLatest { counting ->
            while (counting) {
                delay(LISTEN_TICK_MS)
                _listenElapsedSeconds.update { it + 1 }
            }
        }
    }

    fun dismissError() = _uiState.update { it.copy(error = null) }

    private fun mergeListenBrainzWithLocal(
        remote: com.lastwave.app.data.scrobbler.ExtraStatsData,
        localBrainz: com.lastwave.app.data.repository.LocalStatsRepository.LocalStats?,
    ): com.lastwave.app.data.scrobbler.ExtraStatsData {
        if (localBrainz == null || (localBrainz.topTracks.isEmpty() && localBrainz.stats.scrobbles <= 0L)) return remote
        val mergedTopTracks = if (localBrainz.stats.trackCount > remote.stats.trackCount || localBrainz.topTracks.size > remote.topTracks.size) {
            localBrainz.topTracks
        } else remote.topTracks
        val mergedTopArtists = if (localBrainz.stats.artistCount > remote.stats.artistCount || localBrainz.topArtists.size > remote.topArtists.size) {
            localBrainz.topArtists
        } else remote.topArtists
        val mergedTopAlbums = if (localBrainz.stats.albumCount > remote.stats.albumCount || localBrainz.topAlbums.size > remote.topAlbums.size) {
            localBrainz.topAlbums
        } else remote.topAlbums
        val mergedStats = remote.stats.copy(
            scrobbles = maxOf(remote.stats.scrobbles, localBrainz.stats.scrobbles),
            trackCount = maxOf(remote.stats.trackCount, localBrainz.stats.trackCount),
            artistCount = maxOf(remote.stats.artistCount, localBrainz.stats.artistCount),
            albumCount = maxOf(remote.stats.albumCount, localBrainz.stats.albumCount),
            knownListeningSeconds = maxOf(
                remote.stats.knownListeningSeconds ?: 0L,
                localBrainz.stats.knownListeningSeconds ?: 0L,
            ).takeIf { it > 0L },
        )
        return remote.copy(
            stats = mergedStats,
            topTracks = mergedTopTracks,
            topArtists = mergedTopArtists,
            topAlbums = mergedTopAlbums,
        )
    }
}
