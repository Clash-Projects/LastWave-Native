package com.lastwave.app.data.repository

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.db.AppDatabase
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.local.db.scrobbleListen
import com.lastwave.app.data.network.LastFmRateGuard
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.HistoryImportState
import com.lastwave.app.data.scrobbler.ListenBrainzHistoryImport
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.data.wrapped.SourceCompleteness
import com.lastwave.app.data.wrapped.WrappedArtworkPreparer
import com.lastwave.app.data.wrapped.WrappedGenreAggregator
import com.lastwave.app.data.wrapped.WrappedGenreResult
import com.lastwave.app.data.wrapped.WrappedRepository
import com.lastwave.app.data.wrapped.WrappedSourceAdapters
import com.lastwave.app.data.wrapped.WrappedSourceId
import com.lastwave.app.ui.stats.ListeningStatsViewModel
import com.lastwave.app.ui.stats.statsHistoryCutoff
import com.lastwave.app.ui.stats.statsRangeCutoff
import com.lastwave.app.ui.wrapped.data.toWrappedStats
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class LocalListeningHistoryConsistencyTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var db: AppDatabase
    private lateinit var local: LocalStatsRepository
    private val store = ViewModelStore()
    private val sessions = mockk<SessionPreferences>()
    private val accounts = mockk<ExtraScrobblerPreferences>()
    private val at = Instant.parse("2026-05-10T12:00:00Z").toEpochMilli()
    private val lifetimeLabel = "All time on this device: 30 plays across 6 tracks."

    @Before fun setUp() = runBlocking<Unit> {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // Keep the regression valid after the fixture's month and year end.
        mockkStatic("com.lastwave.app.ui.stats.ListeningStatsViewModelKt")
        val cutoff = Instant.parse("2026-05-01T00:00:00Z").toEpochMilli()
        every { statsHistoryCutoff(any()) } returns cutoff
        every { statsRangeCutoff(any(), any()) } returns cutoff
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        local = LocalStatsRepository(db.songPlayStatsDao(), db.listeningHistoryDao())
        every { sessions.session } returns MutableStateFlow(SessionData(isLoaded = true))
        every { accounts.account(any()) } returns MutableStateFlow(ScrobblerAccount())
        coEvery { accounts.current(any()) } returns ScrobblerAccount()
        db.songPlayStatsDao().upsert(SongPlayStatsEntity(
            "old song (official audio)|artist - topic", "Old Song (Official Audio)", "Artist - Topic", playCount = 25,
            totalPlayTimeMs = 5_000_000L, lastPlayedAtMillis = at,
        ))
        db.listeningHistoryDao().insert((0 until 5).map { index ->
            scrobbleListen("local", "", "Song $index", "Artist",
                "Album", at + index * 300_000L, 180_000L)
        })
    }

    @After fun tearDown() {
        store.clear()
        db.close()
        unmockkStatic("com.lastwave.app.ui.stats.ListeningStatsViewModelKt")
        Dispatchers.resetMain()
    }

    @Test fun listeningStatsPreservesLifetimeCountsAndExplainsMissingDatesWithoutAnAccount() = runBlocking<Unit> {
        val home = local.loadFast()
        assertThat(home.stats.scrobbles).isEqualTo(30L)
        assertThat(home.stats.trackCount).isEqualTo(6L)
        assertThat(home.listeningSummary).isEqualTo(local.load().listeningSummary)
        assertThat(local.loadStatsScreenData(0L).history).hasSize(5)
        val importer = mockk<ListenBrainzHistoryImport>()
        every { importer.state } returns MutableStateFlow(HistoryImportState())
        val vm = ListeningStatsViewModel(local, mockk(), sessions, accounts, mockk(), importer, db.listeningHistoryDao())
        store.put("stats", vm)
        val state = withTimeout(10_000L) { vm.uiState.first { !it.isLoading } }
        println("Stats tab: ${home.stats.scrobbles} lifetime plays across ${home.stats.trackCount} tracks. Listening Stats: ${state.uniqueTracks} tracks, ${state.scopeLabel}")
        assertThat(state.totalPlays).isEqualTo(5)
        assertThat(state.uniqueTracks).isEqualTo(5)
        assertThat(state.scopeLabel).contains(lifetimeLabel)
        assertThat(state.scopeLabel).contains("25 plays have no playback dates")
        assertThat(state.totalsAreLowerBounds).isTrue()
        assertThat(db.listeningHistoryDao().getAll()).hasSize(5)
    }

    @Test fun wrappedPreservesLifetimeCountsAndMarksAnnualHistoryPartialWithoutAnAccount() = runBlocking<Unit> {
        val wrapped = wrappedRepository().loadOrBuild(year = 2026, forceRefresh = true)
        println("Stats tab: ${local.loadFast().stats.scrobbles} lifetime plays. Wrapped: ${wrapped.totalQualifyingPlays} dated plays, note=${wrapped.toWrappedStats().sourceStatusNote}")
        assertThat(wrapped.totalQualifyingPlays).isEqualTo(5)
        assertThat(wrapped.uniqueTracks).isEqualTo(5)
        assertThat(wrapped.toWrappedStats().sourceStatusNote).contains(lifetimeLabel)
        assertThat(wrapped.toWrappedStats().sourceStatusNote).contains("25 plays have no playback dates")
        assertThat(wrapped.sourceCoverage.single { it.source == WrappedSourceId.LOCAL }.completeness)
            .isEqualTo(SourceCompleteness.PARTIAL)
        assertThat(db.listeningHistoryDao().getAll()).hasSize(5)
        println("Wrapped: 5 dated plays in 2026, ${wrapped.toWrappedStats().sourceStatusNote}")
    }

    @Test fun legacyOnlyListeningRemainsVisibleWithoutInventingAnnualPlays() = runBlocking<Unit> {
        db.listeningHistoryDao().clearAll()
        val wrapped = wrappedRepository().loadOrBuild(year = 2026, forceRefresh = true)
        assertThat(local.loadFast().stats.scrobbles).isEqualTo(25L)
        assertThat(wrapped.totalQualifyingPlays).isEqualTo(0)
        assertThat(wrapped.toWrappedStats().sourceStatusNote).contains("25 plays across 1 track")
        assertThat(wrapped.toWrappedStats().sourceStatusNote).contains("25 plays have no playback dates")
        assertThat(db.listeningHistoryDao().getAll()).isEmpty()
    }

    @Test fun completeDatedHistoryDoesNotClaimLegacyCountsAreExtraPlays() = runBlocking<Unit> {
        val old = db.songPlayStatsDao().getAll().single()
        db.songPlayStatsDao().upsert(old.copy(playCount = 2))
        addDatedOldPlays()
        val wrapped = wrappedRepository().loadOrBuild(year = 2026, forceRefresh = true)
        assertThat(local.loadFast().stats.scrobbles).isEqualTo(7L)
        assertThat(wrapped.totalQualifyingPlays).isEqualTo(7)
        assertThat(wrapped.sourceCoverage.single { it.source == WrappedSourceId.LOCAL }.completeness)
            .isEqualTo(SourceCompleteness.COMPLETE)
        assertThat(wrapped.toWrappedStats().sourceStatusNote).isNull()
    }

    @Test fun matchingDatedPlaysReduceTheGapWithoutAddingLegacyCountsAgain() = runBlocking<Unit> {
        addDatedOldPlays()
        val wrapped = wrappedRepository().loadOrBuild(year = 2026, forceRefresh = true)
        assertThat(local.loadFast().stats.scrobbles).isEqualTo(30L)
        assertThat(local.loadFast().listeningSummary).isEqualTo(local.load().listeningSummary)
        assertThat(wrapped.totalQualifyingPlays).isEqualTo(7)
        assertThat(wrapped.toWrappedStats().sourceStatusNote).contains("All time on this device: at least 30 plays across 6 tracks.")
        assertThat(wrapped.toWrappedStats().sourceStatusNote).contains("23 plays have no playback dates")
        assertThat(db.listeningHistoryDao().getAll()).hasSize(7)
    }

    @Test fun datedPlaysFromAnotherYearStayOutOfAnnualTotalsAndReduceTheLifetimeGap() = runBlocking<Unit> {
        addDatedOldPlays(Instant.parse("2025-05-10T12:00:00Z").toEpochMilli())
        val wrapped = wrappedRepository().loadOrBuild(year = 2026, forceRefresh = true)
        assertThat(local.loadFast().stats.scrobbles).isEqualTo(30L)
        assertThat(wrapped.totalQualifyingPlays).isEqualTo(5)
        assertThat(wrapped.toWrappedStats().sourceStatusNote).contains("All time on this device: at least 30 plays across 6 tracks.")
        assertThat(wrapped.toWrappedStats().sourceStatusNote).contains("23 plays have no playback dates")
        assertThat(db.listeningHistoryDao().getAll()).hasSize(7)
    }

    @Test fun loadListeningSummaryMatchesFullStatsAndSkipsAlbumAndTimeScans() = runBlocking<Unit> {
        val songDao = mockk<com.lastwave.app.data.local.db.SongPlayStatsDao>()
        val historyDao = mockk<com.lastwave.app.data.local.db.ListeningHistoryDao>()
        coEvery { songDao.getSummaries() } coAnswers { db.songPlayStatsDao().getSummaries() }
        coEvery { historyDao.getTrackSummaries() } coAnswers { db.listeningHistoryDao().getTrackSummaries() }

        val summary = LocalStatsRepository(songDao, historyDao).loadListeningSummary()

        assertThat(summary).isEqualTo(local.loadFast().listeningSummary)
        assertThat(summary).isEqualTo(local.load().listeningSummary)
        io.mockk.coVerify(exactly = 0) { historyDao.getAlbumSummaries() }
        io.mockk.coVerify(exactly = 0) { historyDao.getListeningTimeMs() }
        io.mockk.coVerify(exactly = 0) { historyDao.getRecent(any()) }
    }

    private suspend fun addDatedOldPlays(listenedAtMillis: Long = at) {
        db.listeningHistoryDao().insert((1..2).map { index ->
            scrobbleListen("local", "", "Old Song", "Artist", "Album", listenedAtMillis - index * 300_000L, 180_000L)
        })
    }

    private fun wrappedRepository(): WrappedRepository {
        val context = mockk<Context>()
        every { context.filesDir } returns temp.newFolder()
        val adapters = WrappedSourceAdapters(
            historyDao = db.listeningHistoryDao(), songPlayStatsDao = db.songPlayStatsDao(),
            sessionPreferences = sessions, lastFmApi = mockk(), rateGuard = LastFmRateGuard(),
            extraPrefs = accounts, listenBrainzClient = mockk(), libreFmClient = mockk(),
            localStatsRepository = local,
        )
        val genres = mockk<WrappedGenreAggregator>()
        coEvery { genres.aggregateTopGenre(any(), any(), any(), any(), any(), any()) } returns
            WrappedGenreResult(null, 0, 0, 0.0)
        val artwork = mockk<WrappedArtworkPreparer>()
        coEvery { artwork.enrichSnapshotVisuals(any()) } answers { firstArg() }
        return WrappedRepository(context, adapters, genres, artwork)
    }
}
