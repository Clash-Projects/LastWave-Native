package com.lastwave.app.ui.home

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.artwork.ArtworkRepository
import com.lastwave.app.data.generate.GenresRepository
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.repository.HomeAlbum
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeInitialData
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.data.repository.HomeSortMode
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.repository.RecentTracksPage
import com.lastwave.app.data.repository.ScrobbleRepository
import com.lastwave.app.data.repository.ThemeRepository
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraScrobblers
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ExtraStatsData
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = android.app.Application::class)
class HomeExtraStatsTest {
    private val mainDispatcher = UnconfinedTestDispatcher()
    private val session = MutableStateFlow(SessionData())
    private val settingsFlow = MutableStateFlow(MiscSettings())
    private val playerState = MutableStateFlow(MusicPlayerState())
    private val listenBrainz = MutableStateFlow(ScrobblerAccount())
    private val libreFm = MutableStateFlow(ScrobblerAccount())
    private val extraEvents = MutableSharedFlow<ExtraService>(extraBufferCapacity = 1)
    private val localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val home: HomeRepository = mockk()
    private val local: LocalStatsRepository = mockk()
    private val genres: GenresRepository = mockk()
    private val sessions: SessionPreferences = mockk()
    private val settings: SettingsPreferences = mockk()
    private val submissions: ScrobbleRepository = mockk()
    private val accounts: ExtraScrobblerPreferences = mockk()
    private val extraStats: ExtraStatsRepository = mockk()
    private val extras: ExtraScrobblers = mockk()
    private val musicPlayer: MusicPlayer = mockk(relaxed = true)
    private val store = ViewModelStore()

    @Before fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        every { sessions.session } returns session
        every { settings.settings } returns settingsFlow
        every { musicPlayer.state } returns playerState
        every { musicPlayer.stateWithoutProgress } returns playerState
        every { submissions.scrobbleEvents } returns MutableSharedFlow()
        every { accounts.account(ExtraService.LISTENBRAINZ) } returns listenBrainz
        every { accounts.account(ExtraService.LIBREFM) } returns libreFm
        every { extras.scrobbleEvents } returns extraEvents
        every { local.observeChanges() } returns localChanges
        coEvery { local.load() } returns LocalStatsRepository.LocalStats(
            HomeStats(0, 0, 0, 0), emptyList(), emptyList(), emptyList(),
        )
        coEvery { local.loadFast(any()) } returns LocalStatsRepository.LocalStats(
            HomeStats(0, 0, 0, 0), emptyList(), emptyList(), emptyList(),
        )
        coEvery { local.loadPeriodTracks(any()) } returns emptyList()
        coEvery { local.loadSourceSummary(any(), any(), any()) } returns LocalStatsRepository.LocalStats(
            HomeStats(0, 0, 0, 0), emptyList(), emptyList(), emptyList(),
        )
        coEvery { genres.fetchGenreStats(any()) } throws IOException("No tags")
        coEvery { home.fetchInitialData(any(), any()) } returns Result.success(
            HomeInitialData(HomeStats(100, 1, 1, 1), RecentTracksPage(null, emptyList(), 1, 1), emptyList()),
        )
        coEvery { home.fetchTopTracksForPeriod(any(), any(), any()) } returns Result.success(emptyList())
        coEvery { home.fetchTopArtistsForPeriod(any(), any(), any()) } returns Result.success(emptyList())
        coEvery { home.fetchTopAlbums(any(), any(), any()) } returns Result.success(emptyList())
        coEvery { home.knownVideoIdsByKey() } returns emptyMap()
        coEvery { extraStats.fetchFresh(any(), any()) } coAnswers { extraStats.fetch(firstArg(), secondArg()) }
    }

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun create() = HomeViewModel(
        homeRepository = home,
        localStatsRepository = local,
        genresRepository = genres,
        sessionPreferences = sessions,
        themeRepository = mockk<ThemeRepository>(relaxed = true),
        settingsPreferences = settings,
        scrobbleRepository = submissions,
        artworkRepository = mockk<ArtworkRepository>(relaxed = true),
        musicPlayer = musicPlayer,
        extraScrobblerPreferences = accounts,
        extraStatsRepository = extraStats,
        extraScrobblers = extras,
    ).also { store.put("home", it) }

    private suspend fun HomeViewModel.awaitState(predicate: (HomeUiState) -> Boolean): HomeUiState =
        withTimeout(5_000) { uiState.first(predicate) }

    private fun data(plays: Long = 7, warning: String? = null): ExtraStatsData {
        val track = HomeTrack("Song", "Artist", null, 1_800_000_000_000, 7)
        return ExtraStatsData(
            stats = HomeStats(plays, 1, 1, 1),
            recent = listOf(track),
            nowPlaying = null,
            topTracks = listOf(track),
            topTracks7Days = listOf(track),
            topTracks30Days = listOf(track),
            topArtists = listOf(HomeArtistItem("Artist", 7, "https://example.org/artist.jpg")),
            topAlbums = listOf(HomeAlbum("Album", "Artist", playCount = 7)),
            warning = warning,
        )
    }

    @Test fun connectedListenBrainzLoadsEveryPanelWithoutLastFmKey(): Unit = runBlocking {
        val account = ScrobblerAccount("token", "brainz-user")
        listenBrainz.value = account
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.success(data())
        val vm = create()
        val state = vm.awaitState { !it.isLoading && it.stats?.scrobbles == 7L }
        assertThat(state.extraService).isEqualTo(ExtraService.LISTENBRAINZ)
        assertThat(state.username).isEqualTo("brainz-user")
        assertThat(state.isLocalStatsMode).isFalse()
        assertThat(state.isLastFmConnected).isFalse()
        assertThat(state.allTracks.single().name).isEqualTo("Song")
        assertThat(state.topTracksOverall).hasSize(1)
        assertThat(state.topTracks7Days).hasSize(1)
        assertThat(state.topTracks30Days).hasSize(1)
        assertThat(state.topArtists.single().name).isEqualTo("Artist")
        assertThat(state.topAlbums.single().name).isEqualTo("Album")
        coVerify(exactly = 0) { home.fetchInitialData(any(), any()) }
        coVerify(exactly = 0) { home.fetchTopTracksForPeriod(any(), any(), any()) }
        coVerify(exactly = 0) { local.load() }
        coVerify(exactly = 0) { local.loadFast(any()) }
    }

    @Test fun connectingLibreFmWhileStatsIsOpenReplacesGuestData(): Unit = runBlocking {
        val vm = create()
        vm.awaitState { !it.isLoading && it.isLocalStatsMode }
        val account = ScrobblerAccount("session", "libre-user", "https://libre.example")
        coEvery { extraStats.fetch(ExtraService.LIBREFM, account) } returns Result.success(data())
        libreFm.value = account
        val state = vm.awaitState { !it.isLoading && it.extraService == ExtraService.LIBREFM }
        assertThat(state.stats?.scrobbles).isEqualTo(7)
        assertThat(state.username).isEqualTo("libre-user")
        assertThat(state.isLocalStatsMode).isFalse()
        coVerify(exactly = 1) { extraStats.fetch(ExtraService.LIBREFM, account) }
        coVerify(exactly = 0) { home.fetchInitialData(any(), any()) }
    }

    @Test fun lastFmCredentialsKeepExistingStatsProviderWhenAnotherAccountConnects(): Unit = runBlocking {
        session.value = SessionData(username = "lastfm-user", apiKey = "key")
        val vm = create()
        vm.awaitState { !it.isLoading && it.stats?.scrobbles == 100L }
        listenBrainz.value = ScrobblerAccount("token", "other-user")
        assertThat(vm.uiState.value.extraService).isNull()
        assertThat(vm.uiState.value.username).isEqualTo("lastfm-user")
        assertThat(vm.uiState.value.isLastFmConnected).isTrue()
        coVerify(exactly = 0) { extraStats.fetch(any(), any()) }
        coVerify(exactly = 1) { home.fetchInitialData("lastfm-user", any()) }
    }

    @Test fun replacingTokenAndServerCancelsOldRequestEvenWhenUsernameIsUnchanged(): Unit = runBlocking {
        val oldAccount = ScrobblerAccount("old-token", "same-user", "https://old.example")
        val newAccount = ScrobblerAccount("new-token", "same-user", "https://new.example")
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        listenBrainz.value = oldAccount
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, oldAccount) } coAnswers {
            started.complete(Unit)
            try {
                CompletableDeferred<Result<ExtraStatsData>>().await()
            } finally {
                cancelled.complete(Unit)
            }
        }
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, newAccount) } returns Result.success(data(11))
        val vm = create()
        withTimeout(5_000) { started.await() }
        assertThat(vm.uiState.value.isLoading).isTrue()
        listenBrainz.value = newAccount
        vm.awaitState { !it.isLoading && it.stats?.scrobbles == 11L }
        withTimeout(5_000) { cancelled.await() }
        assertThat(vm.uiState.value.username).isEqualTo("same-user")
    }

    @Test fun emptyResponseAndErrorsCanBeRetriedWithoutCachingAnEmptyResult(): Unit = runBlocking {
        val account = ScrobblerAccount("token", "brainz-user")
        val empty = data(0).copy(
            recent = emptyList(), topTracks = emptyList(), topTracks7Days = emptyList(),
            topTracks30Days = emptyList(), topArtists = emptyList(), topAlbums = emptyList(),
        )
        listenBrainz.value = account
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.success(empty)
        val vm = create()
        val initial = vm.awaitState { !it.isLoading }
        assertThat(initial.allTracks).isEmpty()
        assertThat(initial.error).isNull()
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.failure(IOException("Unavailable"))
        vm.refresh()
        vm.awaitState { !it.isRefreshing && it.error != null }
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.success(data(15, "Recent listens while stats are computed"))
        vm.refreshSilently()
        val recovered = vm.awaitState { it.stats?.scrobbles == 15L }
        assertThat(recovered.error).isNull()
        assertThat(recovered.notice).isEqualTo("Recent listens while stats are computed")
        coVerify(exactly = 3) { extraStats.fetch(ExtraService.LISTENBRAINZ, account) }
    }

    @Test fun savedListensStayVisibleWhileListenBrainzIsDown(): Unit = runBlocking {
        val account = ScrobblerAccount("token", "brainz-user")
        listenBrainz.value = account
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.failure(IOException("Down"))
        coEvery { local.loadSourceSummary(any(), any(), any()) } returns LocalStatsRepository.LocalStats(
            HomeStats(1, 1, 1, 0), listOf(HomeTrack("Saved", "Artist", null, 1_800_000_000_000, 1)), emptyList(), emptyList(),
            history = listOf(com.lastwave.app.data.local.db.scrobbleListen(
                "listenbrainz", "me", "Saved", "Artist", "", 1_800_000_000_000)),
        )
        val state = create().awaitState { !it.isLoading }
        assertThat(state.error).isNull()
        assertThat(state.allTracks.single().name).isEqualTo("Saved")
        coVerify { local.loadSourceSummary("listenbrainz", any(), "https://api.listenbrainz.org|brainz-user") }
    }

    @Test fun mergedListensAddOnlyWhatTheServerDoesNotShow() {
        fun at(second: Long, name: String = "Song") = HomeTrack(name, "Artist", null, second * 1_000, 1)
        val merged = mergeRecentListens(listOf(at(300, "Corrected title"), at(200)), listOf(at(400), at(300), at(200), at(100)))
        assertThat(merged.map { it.timestampMillis }).containsExactly(400_000L, 300_000L, 200_000L).inOrder()
        assertThat(mergeRecentListens(emptyList(), listOf(at(100)))).hasSize(1)
    }

    @Test fun successfulExtraSubmissionRefreshesStatsWithoutLastFmSubmission(): Unit = runBlocking {
        val account = ScrobblerAccount("token", "brainz-user")
        listenBrainz.value = account
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.success(data())
        val vm = create()
        vm.awaitState { !it.isLoading && it.stats?.scrobbles == 7L }
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.success(data(8))
        extraEvents.emit(ExtraService.LISTENBRAINZ)
        mainDispatcher.scheduler.advanceTimeBy(1_201)
        mainDispatcher.scheduler.runCurrent()
        vm.awaitState { it.stats?.scrobbles == 8L }
        coVerify(exactly = 2) { extraStats.fetch(ExtraService.LISTENBRAINZ, account) }
        coVerify(exactly = 0) { home.fetchInitialData(any(), any()) }
    }

    @Test fun queuedSilentRefreshRunsAfterInFlightExtraLoadCompletes(): Unit = runBlocking {
        val account = ScrobblerAccount("token", "brainz-user")
        val firstGate = CompletableDeferred<Unit>()
        var calls = 0
        listenBrainz.value = account
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } coAnswers {
            calls++
            if (calls == 1) {
                firstGate.await()
                Result.success(data(7))
            } else {
                Result.success(data(9))
            }
        }
        val vm = create()
        vm.refreshSilently()
        firstGate.complete(Unit)
        val refreshed = vm.awaitState { !it.isLoading && it.stats?.scrobbles == 9L }
        assertThat(refreshed.stats?.scrobbles).isEqualTo(9L)
        coVerify(atLeast = 2) { extraStats.fetch(ExtraService.LISTENBRAINZ, account) }
    }

    @Test fun unloadedLastFmDefaultsDoNotSelectAProviderBeforeDataStoreLoads(): Unit = runBlocking {
        session.value = SessionData(isLoaded = false)
        val account = ScrobblerAccount("token", "brainz-user")
        listenBrainz.value = account
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.success(data())
        val vm = create()
        assertThat(vm.uiState.value.isLoading).isTrue()
        coVerify(exactly = 0) { extraStats.fetch(any(), any()) }
        coVerify(exactly = 0) { local.load() }
        coVerify(exactly = 0) { local.loadFast(any()) }
        session.value = SessionData()
        vm.awaitState { !it.isLoading && it.extraService == ExtraService.LISTENBRAINZ }
    }
    @Test fun connectingAnExtraProviderCancelsAnInFlightGuestLoad(): Unit = runBlocking {
        val guestStarted = CompletableDeferred<Unit>()
        val guestCancelled = CompletableDeferred<Unit>()
        coEvery { local.loadFast(any()) } coAnswers {
            guestStarted.complete(Unit)
            try {
                CompletableDeferred<LocalStatsRepository.LocalStats>().await()
            } finally {
                guestCancelled.complete(Unit)
            }
        }
        val vm = create()
        withTimeout(5_000) { guestStarted.await() }
        val account = ScrobblerAccount("session", "libre-user")
        coEvery { extraStats.fetch(ExtraService.LIBREFM, account) } returns Result.success(data())
        libreFm.value = account
        vm.awaitState { !it.isLoading && it.extraService == ExtraService.LIBREFM }
        withTimeout(5_000) { guestCancelled.await() }
        assertThat(vm.uiState.value.isLocalStatsMode).isFalse()
        assertThat(vm.uiState.value.stats?.scrobbles).isEqualTo(7)
    }
    @Test fun disconnectingLastExtraAccountReturnsToLocalStats(): Unit = runBlocking {
        val account = ScrobblerAccount("session", "libre-user")
        libreFm.value = account
        coEvery { extraStats.fetch(ExtraService.LIBREFM, account) } returns Result.success(data())
        val vm = create()
        vm.awaitState { !it.isLoading && it.extraService == ExtraService.LIBREFM }
        libreFm.value = ScrobblerAccount()
        val state = vm.awaitState { !it.isLoading && it.isLocalStatsMode }
        assertThat(state.extraService).isNull()
        assertThat(state.topTracksOverall).isEmpty()
        assertThat(state.stats?.scrobbles).isEqualTo(0)
    }

    @Test fun persistedStatsProviderSelectsLocalEvenWhenScrobblersConnected(): Unit = runBlocking {
        session.value = SessionData(username = "lastfm-user", apiKey = "key")
        listenBrainz.value = ScrobblerAccount("token", "brainz-user")
        settingsFlow.value = MiscSettings(statsProvider = HomeStatsSource.LOCAL.name)
        val vm = create()
        val state = vm.awaitState { !it.isLoading && it.statsSource == HomeStatsSource.LOCAL }
        assertThat(state.isLocalStatsMode).isTrue()
        coVerify(exactly = 0) { home.fetchInitialData(any(), any()) }
        coVerify(exactly = 0) { extraStats.fetch(any(), any()) }
    }

    @Test fun localStatsUpdatesAutomaticallyOnNewHistoryAndTracksNowPlaying(): Unit = runBlocking {
        val vm = create()
        val initial = vm.awaitState { !it.isLoading && it.statsSource == HomeStatsSource.LOCAL }
        assertThat(initial.sortMode).isEqualTo(HomeSortMode.RECENT)
        assertThat(initial.nowPlaying).isNull()

        playerState.value = MusicPlayerState(
            isPlaying = true,
            current = PlayableTrack("New Track", "Cool Artist", artworkUrl = "https://art.example/cover.jpg"),
        )
        val playing = vm.awaitState { it.nowPlaying?.name == "New Track" }
        assertThat(playing.nowPlaying?.isNowPlaying).isTrue()
        assertThat(playing.nowPlaying?.artist).isEqualTo("Cool Artist")
        assertThat(playing.nowPlaying?.artworkUrl).isEqualTo("https://art.example/cover.jpg")

        val key = listeningTrackKey("New Track", "Cool Artist")
        val ts = System.currentTimeMillis()
        val event = ListeningHistoryEntity(
            eventId = listeningEventId("local", "", ts, key),
            trackKey = key,
            title = "New Track",
            artist = "Cool Artist",
            listenedAtMillis = ts,
            source = "local",
        )
        val track = HomeTrack("New Track", "Cool Artist", "https://art.example/cover.jpg", ts, 1)
        val updatedStats = LocalStatsRepository.LocalStats(
            stats = HomeStats(1, 1, 1, 0),
            topTracks = listOf(track),
            topArtists = listOf(HomeArtistItem("Cool Artist", 1)),
            topAlbums = emptyList(),
            history = listOf(event),
        )
        coEvery { local.load() } returns updatedStats
        coEvery { local.loadFast(any()) } returns updatedStats
        localChanges.emit(Unit)

        val updated = vm.awaitState { it.stats?.scrobbles == 1L && it.allTracks.isNotEmpty() }
        assertThat(updated.sortMode).isEqualTo(HomeSortMode.RECENT)
        assertThat(updated.allTracks.first().name).isEqualTo("New Track")
        assertThat(updated.nowPlaying?.name).isEqualTo("New Track")

        playerState.value = playerState.value.copy(isPlaying = false)
        val paused = vm.awaitState { it.nowPlaying == null }
        assertThat(paused.nowPlaying).isNull()
    }

    @Test fun resolveStatsSourceFallsBackWhenPreferredDisconnected() {
        assertThat(resolveStatsSource("LAST_FM", lastFmConnected = false, listenBrainzConnected = true, libreFmConnected = false))
            .isEqualTo(HomeStatsSource.LISTENBRAINZ)
        assertThat(resolveStatsSource("LOCAL", lastFmConnected = true, listenBrainzConnected = true, libreFmConnected = true))
            .isEqualTo(HomeStatsSource.LOCAL)
    }
}
