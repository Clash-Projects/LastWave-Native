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
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
        val imported = listen(42_000).copy(durationMs = 123_000)
        val result = aggregateLocalStats(emptyList(), listOf(local, imported))
        assertThat(result.stats.scrobbles).isEqualTo(1L)
        assertThat(result.history.single().source).isEqualTo("local")
        assertThat(result.history.single().album).isEqualTo("Album")
        assertThat(result.history.single().durationMs).isEqualTo(123_000L)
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
        assertThat(result.topTracks).hasSize(20)
        assertThat(result.history).containsExactly(history)
    }

    @Test fun statsPreviewDoesNotWaitForFullTimelineOrRepeatSummaryQueries(): Unit = runBlocking {
        val songDao = mockk<SongPlayStatsDao>()
        val historyDao = mockk<ListeningHistoryDao>()
        val recent = listen(55_000L, "local")
        val old = listen(1_000L, "local")
        val timeline = CompletableDeferred<List<ListeningHistoryEntity>>()
        coEvery { songDao.getSummaries() } returns emptyList()
        coEvery { historyDao.getTrackSummaries() } returns listOf(
            ListeningTrackSummary(key, "Song", "Artist", "Album", 2, 0L, 55_000L),
        )
        coEvery { historyDao.getAlbumSummaries() } returns listOf(ListeningAlbumSummary("Album", "Artist", 2))
        coEvery { historyDao.getRecent(120) } returns listOf(recent)
        coEvery { historyDao.getTimelineEvents() } coAnswers { timeline.await() }
        val preview = CompletableDeferred<LocalStatsRepository.LocalStats>()
        val result = async {
            LocalStatsRepository(songDao, historyDao).loadStatsScreenData { preview.complete(it) }
        }
        try {
            val first = withTimeout(10_000L) { preview.await() }
            assertThat(first.stats.scrobbles).isEqualTo(2L)
            assertThat(first.history).containsExactly(recent)
            assertThat(result.isCompleted).isFalse()
        } finally {
            timeline.complete(listOf(recent, old))
        }
        assertThat(result.await().history).containsExactly(recent, old).inOrder()
        coVerify(exactly = 1) { songDao.getSummaries() }
        coVerify(exactly = 1) { historyDao.getTrackSummaries() }
        coVerify(exactly = 1) { historyDao.getAlbumSummaries() }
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
