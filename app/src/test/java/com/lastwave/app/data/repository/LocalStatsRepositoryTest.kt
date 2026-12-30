package com.lastwave.app.data.repository

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.local.db.ListeningAlbumSummary
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningTrackSummary
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsSummary
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class LocalStatsRepositoryTest {
    private val key = listeningTrackKey("Song", "Artist")
    private fun listen(timestamp: Long, source: String = "listenbrainz") = ListeningHistoryEntity(
        listeningEventId(source, "user", timestamp, key), key, "Song", "Artist", "Album",
        timestamp, source = source, sourceAccount = "user",
    )

    @Test fun emptyListeningHistoryDoesNotTurnSavedLibraryIntoPlays() {
        val result = aggregateLocalStats(emptyList(), emptyList())
        assertThat(result.stats.scrobbles).isEqualTo(0L)
        assertThat(result.topTracks).isEmpty()
        assertThat(result.knownListeningMs).isEqualTo(0L)
    }

    @Test fun legacyPlaybackRemainsVisibleWithoutInventedEventsOrDates() {
        val old = SongPlayStatsEntity(key, "Song", "Artist", totalPlayTimeMs = 765_432, playCount = 7, lastPlayedAtMillis = 123_000)
        val result = aggregateLocalStats(listOf(old), emptyList())
        assertThat(result.stats.scrobbles).isEqualTo(7L)
        assertThat(result.knownListeningMs).isEqualTo(765_432L)
        assertThat(result.topTracks.single().timestampMillis).isEqualTo(123_000L)
        assertThat(result.history).isEmpty()
        assertThat(result.hasLegacyTotals).isTrue()
    }

    @Test fun importingSamePlaysNeverAddsLegacyAggregatesTwice() {
        val old = SongPlayStatsEntity(key, "Song", "Artist", totalPlayTimeMs = 600_000, playCount = 3)
        val events = listOf(listen(1_000), listen(2_000), listen(3_000))
        val result = aggregateLocalStats(listOf(old), events + events)
        assertThat(result.stats.scrobbles).isEqualTo(3L)
        assertThat(result.history).hasSize(3)
        assertThat(result.stats.countsAreLowerBounds).isTrue()
        assertThat(result.topArtists.single().playCount).isEqualTo(3L)
        assertThat(result.topAlbums.single().playCount).isEqualTo(3L)
        assertThat(result.knownListeningMs).isEqualTo(600_000L)
    }

    @Test fun matchingLocalAndImportedScrobbleCountsOnceRegardlessOfOrder() {
        val imported = listen(42_000)
        val local = listen(42_000, "local")
        val result = aggregateLocalStats(emptyList(), listOf(imported, local, listen(43_000)))
        assertThat(result.stats.scrobbles).isEqualTo(2L)
        assertThat(result.history.map { it.listenedAtMillis }).containsExactly(42_000L, 43_000L)
    }

    @Test fun additionalDatedListensCanExceedOldAggregateWithoutFakeDuration() {
        val old = SongPlayStatsEntity(key, "Song", "Artist", playCount = 1, totalPlayTimeMs = 100)
        val result = aggregateLocalStats(listOf(old), listOf(listen(1_000), listen(2_000)))
        assertThat(result.stats.scrobbles).isEqualTo(2L)
        assertThat(result.knownListeningMs).isEqualTo(100L)
        assertThat(result.stats.timerBaseSeconds).isEqualTo(0L)
    }

    @Test fun rawVideoMetadataAndCleanScrobbleMetadataShareOneTrackAndCount() {
        val old = SongPlayStatsEntity("raw", "Song (Official Music Video)", "Artist - Topic", playCount = 3)
        val result = aggregateLocalStats(listOf(old), listOf(listen(1_000), listen(2_000), listen(3_000)))
        assertThat(result.stats.scrobbles).isEqualTo(3L)
        assertThat(result.topTracks).hasSize(1)
        assertThat(result.topTracks.single().name).isEqualTo("Song")
        assertThat(result.topArtists.single().name).isEqualTo("Artist")
    }

    @Test fun separateLegacyMetadataVariantsPreserveTheirRealPlaybackTotals() {
        val raw = SongPlayStatsEntity("raw", "Song (Official Audio)", "ArtistVEVO", playCount = 2, totalPlayTimeMs = 400)
        val clean = SongPlayStatsEntity(key, "Song", "Artist", playCount = 1, totalPlayTimeMs = 200)
        val result = aggregateLocalStats(listOf(raw, clean), emptyList())
        assertThat(result.topTracks).hasSize(1)
        assertThat(result.stats.scrobbles).isEqualTo(3L)
        assertThat(result.knownListeningMs).isEqualTo(600L)
    }

    @Test fun duplicateImportedListenContributesKnownDurationAndAlbumToLocalEvent() {
        val local = listen(42_000, "local").copy(album = "", durationMs = 0)
        val imported = listen(42_000).copy(durationMs = 123_000, videoId = "abcdefghijk")
        val result = aggregateLocalStats(emptyList(), listOf(local, imported))
        assertThat(result.stats.scrobbles).isEqualTo(1L)
        assertThat(result.history.single().source).isEqualTo("local")
        assertThat(result.history.single().album).isEqualTo("Album")
        assertThat(result.history.single().durationMs).isEqualTo(123_000L)
        assertThat(result.history.single().videoId).isEqualTo(imported.videoId)
        assertThat(result.topTracks.single().videoId).isEqualTo(imported.videoId)
        assertThat(result.knownListeningMs).isEqualTo(123_000L)
        assertThat(result.topAlbums.single().playCount).isEqualTo(1L)
    }
    @Test fun partialPlaybackAndSkipsDoNotAppearAsQualifiedListens() {
        val partial = SongPlayStatsEntity(key, "Song", "Artist", totalPlayTimeMs = 45_000, playCount = 0, skipCount = 1)
        val result = aggregateLocalStats(listOf(partial), emptyList())
        assertThat(result.topTracks).isEmpty()
        assertThat(result.stats.scrobbles).isEqualTo(0L)
    }

    @Test fun fastLoadKeepsLifetimeTotalsAndCapsRankings(): Unit = runBlocking {
        val legacy = (1..25).map { index ->
            SongPlayStatsSummary(
                trackKey = "track$index",
                title = if (index == 1) "Song" else "Song $index",
                artist = if (index == 1) "Artist" else "Artist $index",
                videoId = null,
                artworkUrl = null,
                totalPlayTimeMs = if (index == 1) 600_000L else 10_000L,
                playCount = if (index == 1) 3L else 1L,
                lastPlayedAtMillis = index.toLong(),
            )
        }
        val listens = listOf(
            ListeningTrackSummary(key, "Song", "Artist", "Album", 2, 400_000L, 42_000L),
            ListeningTrackSummary("new|artist", "New", "Artist", "New Album", 2, 300_000L, 43_000L),
        )
        val history = ListeningHistoryEntity(
            listeningEventId("listenbrainz", "user", 42_000L, key), key, "Song", "Artist", "Album", 42_000L,
        )
        val songDao = mockk<SongPlayStatsDao>()
        val historyDao = mockk<ListeningHistoryDao>()
        coEvery { songDao.getSummaries() } returns legacy
        coEvery { historyDao.getTrackSummaries() } returns listens
        coEvery { historyDao.getListeningTimeMs() } returns 700_000L
        coEvery { historyDao.getRecent(any()) } returns listOf(history)
        coEvery { historyDao.getAlbumSummaries() } returns listOf(
            ListeningAlbumSummary("Album", "Artist", 1),
            ListeningAlbumSummary("New Album", "Artist", 2),
        )

        val result = LocalStatsRepository(songDao, historyDao).loadFast()

        assertThat(result.stats.scrobbles).isEqualTo(29L)
        assertThat(result.stats.trackCount).isEqualTo(26L)
        assertThat(result.stats.artistCount).isEqualTo(25L)
        assertThat(result.knownListeningMs).isEqualTo(1_140_000L)
        assertThat(result.stats.knownListeningSeconds).isEqualTo(700L)
        assertThat(result.topTracks).hasSize(20)
        assertThat(result.topArtists).hasSize(25)
        assertThat(result.history).containsExactly(history)
    }

    @Test fun aggregateKeepsVideoIdsAcrossLegacyVariantsAndFallsBackToOlderHistory() {
        val known = SongPlayStatsEntity("raw", "Song (Official Audio)", "ArtistVEVO", videoId = "legacy-id", playCount = 1)
        val latest = SongPlayStatsEntity(key, "Song", "Artist", playCount = 1, lastPlayedAtMillis = 5_000L)
        assertThat(aggregateLocalStats(listOf(known, latest), listOf(listen(6_000L).copy(videoId = "history-id")))
            .topTracks.single().videoId).isEqualTo("legacy-id")
        val history = listOf(listen(6_000L), listen(1_000L).copy(videoId = "history-id"))
        assertThat(aggregateLocalStats(emptyList(), history).topTracks.single().videoId).isEqualTo("history-id")
        assertThat(aggregateLocalStats(listOf(latest), history).topTracks.single().videoId).isEqualTo("history-id")
    }

    @Test fun summariesPreserveHistoricalVideoIdsAcrossNormalizedKeysWithoutRecentRows(): Unit = runBlocking {
        val songDao = mockk<SongPlayStatsDao>()
        val historyDao = mockk<ListeningHistoryDao>()
        val summaries = listOf(
            ListeningTrackSummary(key, "Song", "Artist", "Album", 1L, 0L, 2_000L),
            ListeningTrackSummary("raw", "Song (Official Audio)", "ArtistVEVO", "Album", 1L, 0L, 1_000L, "abcdefghijk"),
        )
        coEvery { songDao.getSummaries() } returns emptyList()
        coEvery { songDao.getSummariesSince(0L) } returns emptyList()
        coEvery { historyDao.getTrackSummaries() } returns summaries
        coEvery { historyDao.getTrackSummariesSince(0L) } returns summaries
        coEvery { historyDao.getTrackSummariesForSource("google_takeout") } returns summaries
        coEvery { historyDao.getListeningTimeMs() } returns 420_000L
        coEvery { historyDao.getAlbumSummaries() } returns emptyList()
        coEvery { historyDao.getAlbumSummariesForSource("google_takeout") } returns emptyList()
        coEvery { historyDao.getRecent(any()) } returns emptyList()
        coEvery { historyDao.getRecentForSource("google_takeout", any()) } returns emptyList()
        val repository = LocalStatsRepository(songDao, historyDao)

        for (tracks in listOf(
            repository.loadFast(historyLimit = 1).topTracks,
            repository.loadPeriodTracks(0L),
            repository.loadSourceSummary("google_takeout").topTracks,
        )) {
            assertThat(tracks.single().videoId).isEqualTo("abcdefghijk")
            assertThat(tracks.single().playCount).isEqualTo(2)
            assertThat(tracks.single().key).isEqualTo(key)
        }
        coVerify(exactly = 0) { historyDao.getAll() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun sameCountHistoryInvalidationEmitsAndRefreshesBothSnapshotCaches() = runTest {
        val songDao = mockk<SongPlayStatsDao>()
        val historyDao = mockk<ListeningHistoryDao>()
        val counts = MutableSharedFlow<Int>(replay = 1)
        counts.emit(1)
        var event = listen(42_000L)
        var summary = ListeningTrackSummary(key, "Song", "Artist", "Album", 1L, 0L, event.listenedAtMillis)
        every { historyDao.observeCount() } returns counts
        every { songDao.observeChangeToken() } returns flowOf(0L)
        coEvery { songDao.getAll() } returns emptyList()
        coEvery { songDao.getSummaries() } returns emptyList()
        coEvery { historyDao.getAll() } answers { listOf(event) }
        coEvery { historyDao.getTrackSummaries() } answers { listOf(summary) }
        coEvery { historyDao.getAlbumSummaries() } returns emptyList()
        coEvery { historyDao.getRecent(any()) } answers { listOf(event) }
        coEvery { historyDao.getListeningTimeMs() } returns 210_000L
        val repository = LocalStatsRepository(songDao, historyDao)
        val changes = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeChanges().collect { changes += it }
        }
        runCurrent()
        val originalFull = repository.load()
        val originalFast = repository.loadFast()
        assertThat(changes).isEmpty()
        assertThat(originalFull.topTracks.single().videoId).isNull()
        assertThat(originalFast.topTracks.single().videoId).isNull()

        event = event.copy(videoId = "abcdefghijk")
        summary = summary.copy(videoId = event.videoId)
        counts.emit(1)
        runCurrent()

        assertThat(changes).hasSize(1)
        val updatedFull = repository.load()
        val updatedFast = repository.loadFast()
        assertThat(updatedFull).isNotSameInstanceAs(originalFull)
        assertThat(updatedFast).isNotSameInstanceAs(originalFast)
        assertThat(updatedFull.topTracks.single().videoId).isEqualTo(event.videoId)
        assertThat(updatedFast.topTracks.single().videoId).isEqualTo(event.videoId)
    }

    @Test fun statsScreenOnlyLoadsDatedWindowAndRelevantArtwork(): Unit = runBlocking {
        val songDao = mockk<SongPlayStatsDao>()
        val historyDao = mockk<ListeningHistoryDao>()
        val recent = listen(55_000L, "local")
        coEvery { historyDao.getTimelineEvents(50_000L, null) } returns listOf(recent)
        coEvery { songDao.findByTrackKeys(listOf(key)) } returns listOf(
            SongPlayStatsEntity(key, "Song", "Artist", artworkUrl = "cover"),
        )

        val result = LocalStatsRepository(songDao, historyDao).loadStatsScreenData(50_000L)

        assertThat(result.history).containsExactly(recent)
        assertThat(result.artworkByTrackKey).containsExactly(key, "cover")
        coVerify(exactly = 0) { songDao.getSummaries() }
        coVerify(exactly = 0) { historyDao.getTrackSummaries() }
        coVerify(exactly = 0) { historyDao.getAlbumSummaries() }
        coVerify(exactly = 0) { historyDao.getAll() }
    }

    @Test fun emptyStatsWindowDoesNotQueryArtwork(): Unit = runBlocking {
        val songDao = mockk<SongPlayStatsDao>()
        val historyDao = mockk<ListeningHistoryDao>()
        coEvery { historyDao.getTimelineEvents(50_000L, "listenbrainz") } returns emptyList()

        val result = LocalStatsRepository(songDao, historyDao).loadStatsScreenData(50_000L, "listenbrainz")

        assertThat(result.history).isEmpty()
        assertThat(result.artworkByTrackKey).isEmpty()
        coVerify(exactly = 0) { songDao.findByTrackKeys(any()) }
    }

    @Test fun loadTrackStatsUsesIndexedTrackKeys(): Unit = runBlocking {
        val songDao = mockk<SongPlayStatsDao>()
        val historyDao = mockk<ListeningHistoryDao>()
        val event = listen(55_000L, "local")
        coEvery { songDao.findByTrackKeys(listOf(key)) } returns listOf(
            SongPlayStatsEntity(key, "Song", "Artist", playCount = 4, lastPlayedAtMillis = 50_000L),
        )
        coEvery { historyDao.findByTrackKeys(listOf(key)) } returns listOf(event)

        val (plays, lastPlayed) = LocalStatsRepository(songDao, historyDao).loadTrackStats("Song", "Artist")

        assertThat(plays).isEqualTo(4)
        assertThat(lastPlayed).isEqualTo(55_000L)
    }

}
