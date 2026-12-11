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
    fun emptyBatchesContinueSearchingButTheSessionStaysBounded() = runBlocking<Unit> {
        val heard = (1..40).map { YouTubeMusicTrack("heard$it", "Song $it", "Artist") }
        coEvery { api.fetchHomePage() } returns page(*heard.toTypedArray())
        coEvery { api.fetchRelatedSongs(any(), limit = 40) } returns heard
        val session = MusicRecommendationSession(api, HomeChip("Music"), emptySet())
        val keys = heard.map { GeneratedTrack(it.title, it.artist).key }.toSet()
        val first = session.next(keys, emptySet(), emptySet())

        assertThat(first.tracks()).isEmpty()
        assertThat(first.continuationToken).isNotNull()
        repeat(4) { session.next(keys, emptySet(), emptySet()) }
        assertThat(session.requestCount).isEqualTo(24)
        assertThat(session.next(keys, emptySet(), emptySet()).continuationToken).isNull()
    }

    @Test
    fun findsFreshSongsBeyondTheFirstEmptyBatch() = runBlocking<Unit> {
        val heard = (1..12).map { YouTubeMusicTrack("heard$it", "Song $it", "Artist") }
        val fresh = YouTubeMusicTrack("fresh-later", "Hidden Gem", "New Artist")
        coEvery { api.fetchHomePage() } returns page(*heard.toTypedArray())
        coEvery { api.fetchRelatedSongs(any(), limit = 40) } returns heard
        coEvery { api.fetchRelatedSongs("heard6", limit = 40) } returns listOf(fresh)
        val session = MusicRecommendationSession(api, HomeChip("Music"), emptySet())
        val keys = heard.map { GeneratedTrack(it.title, it.artist).key }.toSet()
        assertThat(session.next(keys, emptySet(), emptySet()).tracks()).isEmpty()

        assertThat(session.next(keys, emptySet(), emptySet()).tracks()).containsExactly(fresh)
    }

    @Test
    fun previouslyShownUnheardSongsAreAvailableWhenFreshSourcesRunOut() = runBlocking<Unit> {
        val shown = YouTubeMusicTrack("shown", "Unheard Song", "Artist")
        val blocked = YouTubeMusicTrack("blocked", "Blocked Song", "Other Artist")
        coEvery { api.fetchHomePage() } returns page(shown, blocked)
        val shownKeys = setOf(GeneratedTrack(shown.title, shown.artist).key)
        val blockedKeys = setOf(GeneratedTrack(blocked.title, blocked.artist).key)
        val session = MusicRecommendationSession(api, HomeChip("Music"), shownKeys)

        assertThat(session.next(emptySet(), emptySet(), blockedKeys).tracks()).containsExactly(shown)
    }

    @Test
    fun personalSeedsTakePriorityWhenHomeHasNoPlayableSongs() = runBlocking<Unit> {
        val fresh = YouTubeMusicTrack("taste", "Taste Match", "Favorite Artist")
        coEvery { api.fetchHomePage() } returns HomePage()
        coEvery { api.fetchRelatedSongs("favorite", limit = 40) } returns listOf(fresh)
        val session = MusicRecommendationSession(api, HomeChip("Music"), emptySet(), personalSeeds = listOf("favorite"))

        assertThat(session.next(emptySet(), emptySet(), emptySet()).tracks()).containsExactly(fresh)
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
    @Test
    fun knownCatalogRowsRenderWithoutNetworkSearchAndRejectPlaceholderMetadata() = runBlocking<Unit> {
        val unknown = YouTubeMusicTrack("unknown", "Unknown", "Unknown Artist")
        val correct = YouTubeMusicTrack("correct", "Correct Song", "Correct Artist")
        coEvery { api.fetchHomePage() } returns page(unknown, correct)
        coEvery { api.findBestMatchOrNull(any(), any(), any(), any()) } throws RuntimeException("Search offline")

        val result = MusicRecommendationSession(api, HomeChip("Music"), emptySet())
            .next(emptySet(), emptySet(), emptySet())

        assertThat(result.tracks()).containsExactly(correct)
        coVerify(exactly = 0) { api.findBestMatchOrNull(any(), any(), any(), any()) }
    }

    @Test
    fun heardAndPreviouslyShownUploadsAreSkippedByNormalizedSongIdentity() = runBlocking<Unit> {
        val oldUpload = YouTubeMusicTrack("old", "Heard Song (Official Video)", "Artist - Topic")
        val shownAgain = YouTubeMusicTrack("shown", "Shown Song (Official Audio)", "Other Artist")
        val fresh = YouTubeMusicTrack("fresh", "Fresh Song", "Fresh Artist")
        coEvery { api.fetchHomePage() } returns page(oldUpload, shownAgain, fresh)
        val shown = setOf(com.lastwave.app.util.normalizedDiscoveryKey("Shown Song", "Other Artist"))
        val heard = setOf(com.lastwave.app.util.normalizedDiscoveryKey("Heard Song", "Artist"))
        val result = MusicRecommendationSession(api, HomeChip("Music"), shown)
            .next(heard, emptySet(), emptySet())

        assertThat(result.tracks()).containsExactly(fresh)
    }

    @Test
    fun returnsSmallBatchesAndKeepsRemainingCandidatesForNextPage() = runBlocking<Unit> {
        val songs = (1..24).map { YouTubeMusicTrack("video$it", "Song $it", "Artist $it") }
        coEvery { api.fetchHomePage() } returns page(*songs.toTypedArray())
        val session = MusicRecommendationSession(api, HomeChip("Music"), emptySet())
        val first = session.next(emptySet(), emptySet(), emptySet())
        assertThat(first.tracks()).hasSize(12)
        assertThat(first.continuationToken).isNotNull()
        coVerify(exactly = 0) { api.findBestMatchOrNull(any(), any(), false, any()) }
        val second = session.next(emptySet(), emptySet(), emptySet())
        assertThat(second.tracks()).containsExactlyElementsIn(songs.drop(12)).inOrder()
        coVerify(exactly = 1) { api.fetchHomePage() }
    }

    @Test
    fun interleavesShelvesAndDeliversLargerRequestedBatchSize() = runBlocking<Unit> {
        val shelf1 = (1..15).map { YouTubeMusicTrack("s1_$it", "Shelf One $it", "Artist A$it") }
        val shelf2 = (1..15).map { YouTubeMusicTrack("s2_$it", "Shelf Two $it", "Artist B$it") }
        coEvery { api.fetchHomePage() } returns HomePage(
            shelves = listOf(
                HomeShelf("Quick Picks", items = shelf1.map { HomeShelfItem.Track(it) }),
                HomeShelf("Trending Now", items = shelf2.map { HomeShelfItem.Track(it) }),
            ),
        )
        val result = MusicRecommendationSession(api, HomeChip("Music"), emptySet(), batchSize = 24)
            .next(emptySet(), emptySet(), emptySet())

        assertThat(result.tracks()).hasSize(24)
        assertThat(result.tracks().first()).isEqualTo(shelf1.first())
        assertThat(result.tracks()[1]).isEqualTo(shelf2.first())
    }

}
