package com.lastwave.app.data.scrobbler

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.repository.aggregateLocalStats
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TrackListeningStatsRepositoryTest {
    private val local = mockk<LocalStatsRepository>()
    private val prefs = mockk<ExtraScrobblerPreferences>()
    private val extra = mockk<ExtraStatsRepository>()
    private val client = mockk<ListenBrainzClient>()
    private val repo = TrackListeningStatsRepository(local, prefs, extra, client)

    init {
        every { prefs.account(ExtraService.LISTENBRAINZ) } returns flowOf(ScrobblerAccount())
        coEvery { client.call(any()) } returns null
    }

    @Test fun localHistoryProvidesPersonalStatsWithoutLastFmOrListenBrainzLogin() = runTest {
        val key = listeningTrackKey("Song", "Artist")
        val listens = listOf(
            ListeningHistoryEntity("one", key, "Song", "Artist", listenedAtMillis = 1_000L),
            ListeningHistoryEntity("two", key, "Song", "Artist", listenedAtMillis = 2_000L),
        )
        coEvery { local.load() } returns aggregateLocalStats(emptyList(), listens)
        val result = repo.load("Song (Official Audio)", "Artist - Topic")
        assertThat(result.plays).isEqualTo(2L)
        assertThat(result.lastPlayedMs).isEqualTo(2_000L)
        assertThat(result.globalPlays).isEqualTo(0L)
    }

    @Test fun skippedPreviewDoesNotBecomeAPersonalScrobble() = runTest {
        val partial = SongPlayStatsEntity("Song|Artist", "Song", "Artist", totalPlayTimeMs = 30_000L, skipCount = 1)
        coEvery { local.load() } returns aggregateLocalStats(listOf(partial), emptyList())
        val result = repo.load("Song", "Artist")
        assertThat(result.plays).isEqualTo(0L)
        assertThat(result.lastPlayedMs).isNull()
    }

    @Test fun publicPopularityQueriesListenBrainzWithoutConnectedAccount() = runTest {
        coEvery { local.load() } returns aggregateLocalStats(emptyList(), emptyList())
        coEvery { client.call(match { it.url.encodedPath.endsWith("/1/metadata/lookup/") }) } returns
            ApiResponse(
                200,
                kotlinx.serialization.json.buildJsonObject {
                    put("recording_mbid", kotlinx.serialization.json.JsonPrimitive("mbid-123"))
                },
            )
        coEvery { client.call(match { it.url.encodedPath.endsWith("/1/popularity/recording") }) } returns
            ApiResponse(
                200,
                null,
                element = kotlinx.serialization.json.buildJsonArray {
                    add(
                        kotlinx.serialization.json.buildJsonObject {
                            put("total_listen_count", kotlinx.serialization.json.JsonPrimitive(4200))
                            put("total_user_count", kotlinx.serialization.json.JsonPrimitive(310))
                        },
                    )
                },
            )
        val result = repo.load("Track Name", "Main Artist & Guest Artist")
        assertThat(result.globalPlays).isEqualTo(4200L)
        assertThat(result.listeners).isEqualTo(310L)
    }
}
