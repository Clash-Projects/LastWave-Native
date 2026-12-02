package com.lastwave.app.ui.home

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.artwork.ArtworkRepository
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.repository.HomeAlbum
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeInitialData
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.repository.RecentTracksPage
import com.lastwave.app.data.repository.ScrobbleRepository
import com.lastwave.app.data.repository.ThemeRepository
import com.lastwave.app.data.repository.ViewingProfileState
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraScrobblers
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ExtraStatsData
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.playback.MusicPlayer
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
import kotlinx.coroutines.flow.emptyFlow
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
    private val listenBrainz = MutableStateFlow(ScrobblerAccount())
    private val libreFm = MutableStateFlow(ScrobblerAccount())
    private val extraEvents = MutableSharedFlow<ExtraService>(extraBufferCapacity = 1)
    private val home: HomeRepository = mockk()
    private val local: LocalStatsRepository = mockk()
    private val taste: TasteProfileProvider = mockk()
    private val sessions: SessionPreferences = mockk()
    private val settings: SettingsPreferences = mockk()
    private val submissions: ScrobbleRepository = mockk()
    private val accounts: ExtraScrobblerPreferences = mockk()
    private val extraStats: ExtraStatsRepository = mockk()
    private val extras: ExtraScrobblers = mockk()
    private val store = ViewModelStore()

    @Before fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        every { sessions.session } returns session
        every { settings.settings } returns emptyFlow()
        every { submissions.scrobbleEvents } returns MutableSharedFlow()
        every { accounts.account(ExtraService.LISTENBRAINZ) } returns listenBrainz
        every { accounts.account(ExtraService.LIBREFM) } returns libreFm
        every { extras.scrobbleEvents } returns extraEvents
        coEvery { local.load() } returns LocalStatsRepository.LocalStats(
            HomeStats(0, 0, 0, 0), emptyList(), emptyList(), emptyList(),
        )
        coEvery { taste.get() } throws IOException("No tags")
        coEvery { home.fetchInitialData(any(), any()) } returns Result.success(
            HomeInitialData(HomeStats(100, 1, 1, 1), RecentTracksPage(null, emptyList(), 1, 1), emptyList()),
        )
        coEvery { home.fetchTopTracksForPeriod(any(), any(), any()) } returns Result.success(emptyList())
        coEvery { home.fetchTopArtistsForPeriod(any(), any(), any()) } returns Result.success(emptyList())
        coEvery { home.fetchTopAlbums(any(), any(), any()) } returns Result.success(emptyList())
    }

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun create() = HomeViewModel(
        homeRepository = home,
        localStatsRepository = local,
        tasteProfileProvider = taste,
        sessionPreferences = sessions,
        themeRepository = mockk<ThemeRepository>(relaxed = true),
        viewingProfileState = ViewingProfileState(),
        settingsPreferences = settings,
        scrobbleRepository = submissions,
        artworkRepository = mockk<ArtworkRepository>(relaxed = true),
        musicPlayer = mockk<MusicPlayer>(relaxed = true),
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
        assertThat(state.isViewingFriend).isFalse()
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

    @Test fun unloadedLastFmDefaultsDoNotSelectAProviderBeforeDataStoreLoads(): Unit = runBlocking {
        session.value = SessionData(isLoaded = false)
        val account = ScrobblerAccount("token", "brainz-user")
        listenBrainz.value = account
        coEvery { extraStats.fetch(ExtraService.LISTENBRAINZ, account) } returns Result.success(data())
        val vm = create()
        assertThat(vm.uiState.value.isLoading).isTrue()
        coVerify(exactly = 0) { extraStats.fetch(any(), any()) }
        coVerify(exactly = 0) { local.load() }
        session.value = SessionData()
        vm.awaitState { !it.isLoading && it.extraService == ExtraService.LISTENBRAINZ }
    }
    @Test fun connectingAnExtraProviderCancelsAnInFlightGuestLoad(): Unit = runBlocking {
        val guestStarted = CompletableDeferred<Unit>()
        val guestCancelled = CompletableDeferred<Unit>()
        coEvery { local.load() } coAnswers {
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
}
