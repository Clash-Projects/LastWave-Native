package com.lastwave.app.ui.feed

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.music.HomeChip
import com.lastwave.app.data.music.HomePage
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistResult
import com.lastwave.app.data.music.YouTubePlaylistSummary
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

class MusicRecommendationSessionTest {
    private val api = mockk<InnerTubeMusicApi>(relaxed = true)
    private fun page(vararg songs: YouTubeMusicTrack, next: String? = null) = HomePage(
        shelves = listOf(HomeShelf("For you", items = songs.map { HomeShelfItem.Track(it) })),
        continuationToken = next,
    )
    private fun HomePage.tracks() = shelves.flatMap { it.items }.filterIsInstance<HomeShelfItem.Track>().map { it.track }

    @Test
    fun playlistOnlyRecommendationsExpandIntoPlayableSongs() = runBlocking<Unit> {
        val track = YouTubeMusicTrack("new", "New Song", "Artist")
        coEvery { api.fetchHomePage() } returns HomePage(shelves = listOf(HomeShelf(
            "Recommended mixes", items = listOf(HomeShelfItem.Playlist(YouTubePlaylistSummary("mix", "Discovery"))),
        )))
        coEvery { api.fetchPlaylist("mix", maxTracks = 80) } returns YouTubePlaylistResult("mix", "Discovery", tracks = listOf(track))

        val result = MusicRecommendationSession(api, HomeChip("Music"), emptySet()).next(emptySet(), emptySet(), emptySet())

        assertThat(result.tracks()).containsExactly(track)
        coVerify(exactly = 1) { api.fetchPlaylist("mix", maxTracks = 80) }
    }

    @Test
    fun automaticallySkipsHeardExcludedAndDuplicateSongsAcrossEmptyPages() = runBlocking<Unit> {
        val heard = YouTubeMusicTrack("heard", "Heard Song", "Artist")
        val renamedHeard = heard.copy(title = "Other Title")
        val excluded = YouTubeMusicTrack("excluded", "Excluded Song", "Artist")
        val fresh = YouTubeMusicTrack("fresh", "Fresh Song", "Artist")
        coEvery { api.fetchHomePage() } returns page(heard, next = "page2")
        coEvery { api.fetchHomeContinuation("page2") } returns page(excluded, next = "page3")
        coEvery { api.fetchHomeContinuation("page3") } returns page(renamedHeard, fresh, fresh.copy(videoId = "duplicate"))
        val result = MusicRecommendationSession(api, HomeChip("Music"), emptySet()).next(
            heardKeys = setOf(GeneratedTrack(heard.title, heard.artist).key),
            heardVideoIds = setOf(heard.videoId),
            excludedKeys = setOf(GeneratedTrack(excluded.title, excluded.artist).key),
        )

        assertThat(result.tracks()).containsExactly(fresh)
        coVerify(exactly = 1) { api.fetchHomeContinuation("page2") }
        coVerify(exactly = 1) { api.fetchHomeContinuation("page3") }
    }

    @Test
    fun exhaustedHomeContinuesDiscoveryThroughYouTubeRelatedSongs() = runBlocking<Unit> {
        val first = YouTubeMusicTrack("first", "First Song", "Artist")
        val next = YouTubeMusicTrack("next", "Next Song", "Other Artist")
        coEvery { api.fetchHomePage() } returns page(first)
        coEvery { api.fetchRelatedSongs("first", limit = 40) } returns listOf(first, next)
        val session = MusicRecommendationSession(api, HomeChip("Music"), emptySet())
        session.next(emptySet(), emptySet(), emptySet())

        assertThat(session.next(emptySet(), emptySet(), emptySet()).tracks()).containsExactly(next)
    }

    @Test
    fun fullyFilteredRecommendationsStopAfterSixRequests() = runBlocking<Unit> {
        val heard = (1..20).map { YouTubeMusicTrack("heard$it", "Song $it", "Artist") }
        coEvery { api.fetchHomePage() } returns page(*heard.toTypedArray())
        coEvery { api.fetchRelatedSongs(any(), limit = 40) } returns heard
        val session = MusicRecommendationSession(api, HomeChip("Music"), emptySet())
        val result = session.next(heard.map { GeneratedTrack(it.title, it.artist).key }.toSet(), emptySet(), emptySet())

        assertThat(result.continuationToken).isNull()
        assertThat(session.requestCount).isEqualTo(6)
        coVerify(exactly = 5) { api.fetchRelatedSongs(any(), limit = 40) }
        session.next(emptySet(), emptySet(), emptySet())
        assertThat(session.requestCount).isEqualTo(6)
    }

    @Test
    fun repeatedContinuationTokensDoNotLoopForever() = runBlocking<Unit> {
        coEvery { api.fetchHomePage() } returns HomePage(continuationToken = "same")
        coEvery { api.fetchHomeContinuation("same") } returns HomePage(continuationToken = "same")
        val result = MusicRecommendationSession(api, HomeChip("Music"), emptySet()).next(emptySet(), emptySet(), emptySet())

        assertThat(result.continuationToken).isNull()
        coVerify(exactly = 1) { api.fetchHomeContinuation("same") }
    }

    @Test
    fun familiarityShelvesAndNormalizedTitlesAreSkippedAndSeeded() = runBlocking<Unit> {
        val familiar = YouTubeMusicTrack("fam1", "Comfort Song", "Comfort Artist")
        val topicHeard = YouTubeMusicTrack("topic1", "Heard Song (Official Video)", "Artist - Topic")
        val fresh = YouTubeMusicTrack("fresh2", "Real Discovery", "New Artist")
        coEvery { api.fetchHomePage() } returns HomePage(
            shelves = listOf(
                HomeShelf("Listen again", items = listOf(HomeShelfItem.Track(familiar))),
                HomeShelf("Recommended", items = listOf(HomeShelfItem.Track(topicHeard))),
            ),
        )
        coEvery { api.fetchRelatedSongs(any(), limit = 40) } returns listOf(fresh)

        val result = MusicRecommendationSession(api, HomeChip("Music"), emptySet()).next(
            heardKeys = setOf(com.lastwave.app.util.normalizedDiscoveryKey("Heard Song", "Artist")),
            heardVideoIds = emptySet(),
            excludedKeys = emptySet(),
        )

        assertThat(result.tracks()).containsExactly(fresh)
    }
}
