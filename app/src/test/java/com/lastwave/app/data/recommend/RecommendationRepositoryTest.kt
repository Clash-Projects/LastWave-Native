package com.lastwave.app.data.recommend

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.RecommendationSource
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YtRadioResult
import com.lastwave.app.data.repository.RelatedGraphRepository
import com.lastwave.app.data.spotify.SpotifyPreferences
import com.lastwave.app.data.spotify.SpotifyRecommendationApi
import com.lastwave.app.data.spotify.SpotifyWebSearchResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RecommendationRepositoryTest {

    private val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
    private val relatedGraph = mockk<RelatedGraphRepository>(relaxed = true)
    private val spotify = mockk<SpotifyRecommendationApi>(relaxed = true)
    private val settings = mockk<SettingsPreferences>(relaxed = true)
    private val spotifyPreferences = mockk<SpotifyPreferences>(relaxed = true)

    private val youtubeTrack1 = YouTubeMusicTrack(videoId = "yt1", title = "Song 1", artist = "Artist 1")
    private val youtubeTrack2 = YouTubeMusicTrack(videoId = "yt2", title = "Song 2", artist = "Artist 2")
    private val youtubeTrack3 = YouTubeMusicTrack(videoId = "yt3", title = "Song 3", artist = "Artist 3")
    private val youtubeTrackFallback = YouTubeMusicTrack(videoId = "ytFallback", title = "Fallback", artist = "Artist")

    private fun TestScope.repository(source: RecommendationSource, connected: Boolean) = RecommendationRepository(
        innerTube = innerTube,
        relatedGraph = relatedGraph,
        spotifyRecommendations = spotify,
        settingsPreferences = settings,
        spotifyPreferences = spotifyPreferences,
        scope = backgroundScope,
    ).also {
        every { settings.settings } returns flowOf(MiscSettings(recommendationSource = source))
        every { spotifyPreferences.isConnected } returns flowOf(connected)
        coEvery { relatedGraph.relatedFor(any(), any(), any(), any()) } returns listOf(youtubeTrackFallback)
    }

    @Test
    fun switchingSpotifyAccountsDoesNotReuseTheOldAccountsPicks() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        val candidate = SpotifyWebSearchResponse.TracksContainer.TrackItem(
            id = "sp1",
            name = "Pick",
            artists = listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("Artist")),
        )
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns listOf(candidate)
        coEvery { innerTube.findBestMatchOrNull(any(), any(), any(), any()) } returns youtubeTrack1

        coEvery { spotifyPreferences.getSpdc() } returns "account-a"
        repo.relatedFor(seedVideoId = null, title = "Seed", artist = "Artist")
        repo.relatedFor(seedVideoId = null, title = "Seed", artist = "Artist")
        coVerify(exactly = 1) { spotify.recommendationsFor(any(), any(), any(), any()) }

        coEvery { spotifyPreferences.getSpdc() } returns "account-b"
        repo.relatedFor(seedVideoId = null, title = "Seed", artist = "Artist")
        coVerify(exactly = 2) { spotify.recommendationsFor(any(), any(), any(), any()) }
    }

    @Test
    fun spotifyCandidate_withMultipleArtistsAndDuration_passesDetailsToInnerTube() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        val candidate = SpotifyWebSearchResponse.TracksContainer.TrackItem(
            id = "sp1",
            name = "Collaborative Track",
            duration_ms = 210000L,
            artists = listOf(
                SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("Main Artist"),
                SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("Featured Artist"),
                SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("Second Guest"),
            ),
        )
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns listOf(candidate)
        coEvery {
            innerTube.findBestMatchOrNull(
                title = any(),
                artist = any(),
                prefetchStreams = any(),
                expectedDurationMs = any(),
            )
        } returns youtubeTrack1

        repo.relatedFor(seedVideoId = null, title = "Seed", artist = "Artist")

        coVerify {
            innerTube.findBestMatchOrNull(
                title = "Collaborative Track",
                artist = "Main Artist feat. Featured Artist, Second Guest",
                prefetchStreams = false,
                expectedDurationMs = 210000L,
            )
        }
    }

    @Test
    fun spotifyCandidate_withExistingFeatInTitle_doesNotDuplicateFeat() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        val candidate = SpotifyWebSearchResponse.TracksContainer.TrackItem(
            id = "sp1",
            name = "Track Title (feat. Featured Artist)",
            duration_ms = 180000L,
            artists = listOf(
                SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("Main Artist"),
                SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("Featured Artist"),
            ),
        )
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns listOf(candidate)
        coEvery {
            innerTube.findBestMatchOrNull(
                title = any(),
                artist = any(),
                prefetchStreams = any(),
                expectedDurationMs = any(),
            )
        } returns youtubeTrack1

        repo.relatedFor(seedVideoId = null, title = "Seed", artist = "Artist")

        coVerify {
            innerTube.findBestMatchOrNull(
                title = "Track Title (feat. Featured Artist)",
                artist = "Main Artist",
                prefetchStreams = false,
                expectedDurationMs = 180000L,
            )
        }
    }

    @Test
    fun enoughSpotifyMatches_neverAskYouTube() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        val candidates = listOf(
            SpotifyWebSearchResponse.TracksContainer.TrackItem(id = "sp1", name = "Song 1", artists = listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("A1"))),
            SpotifyWebSearchResponse.TracksContainer.TrackItem(id = "sp2", name = "Song 2", artists = listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("A2"))),
            SpotifyWebSearchResponse.TracksContainer.TrackItem(id = "sp3", name = "Song 3", artists = listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("A3"))),
        )
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns candidates
        coEvery { innerTube.findBestMatchOrNull("Song 1", any(), any(), any()) } returns youtubeTrack1
        coEvery { innerTube.findBestMatchOrNull("Song 2", any(), any(), any()) } returns youtubeTrack2
        coEvery { innerTube.findBestMatchOrNull("Song 3", any(), any(), any()) } returns youtubeTrack3

        val result = repo.relatedFor(seedVideoId = "seed", title = "Seed", artist = "Artist", limit = 3)

        assertThat(result).containsExactly(youtubeTrack1, youtubeTrack2, youtubeTrack3).inOrder()
        coVerify(exactly = 0) { relatedGraph.relatedFor(any(), any(), any(), any()) }
    }

    @Test
    fun tooFewSpotifyMatches_areFilledUpFromYouTube() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        val candidates = listOf(
            SpotifyWebSearchResponse.TracksContainer.TrackItem(id = "sp1", name = "Song 1", artists = listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("A1"))),
        )
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns candidates
        coEvery { innerTube.findBestMatchOrNull("Song 1", any(), any(), any()) } returns youtubeTrack1
        coEvery {
            relatedGraph.relatedFor("seed", limit = 5, prefetchStreams = false)
        } returns listOf(youtubeTrack1, youtubeTrack2, youtubeTrack3)

        val result = repo.relatedFor(seedVideoId = "seed", title = "Seed", artist = "Artist", limit = 5)

        assertThat(result).containsExactly(youtubeTrack1, youtubeTrack2, youtubeTrack3).inOrder()
        coVerify(exactly = 1) {
            relatedGraph.relatedFor("seed", limit = 5, prefetchStreams = false)
        }
    }

    @Test
    fun tooFewSpotifyMatches_withoutAYouTubeId_stayAsTheyAre() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        val candidates = listOf(
            SpotifyWebSearchResponse.TracksContainer.TrackItem(id = "sp1", name = "Song 1", artists = listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("A1"))),
        )
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns candidates
        coEvery { innerTube.findBestMatchOrNull("Song 1", any(), any(), any()) } returns youtubeTrack1

        val result = repo.relatedFor(seedVideoId = "", title = "Seed", artist = "Artist")

        assertThat(result).containsExactly(youtubeTrack1)
        coVerify(exactly = 0) { relatedGraph.relatedFor(any(), any(), any(), any()) }
    }

    @Test
    fun emptySpotifyResult_fallsBackToYouTubeGraph() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns emptyList()

        val result = repo.relatedFor(seedVideoId = "seed", title = "Song", artist = "Artist")

        assertThat(result).containsExactly(youtubeTrackFallback)
        coVerify(exactly = 1) { relatedGraph.relatedFor("seed", 20, prefetchStreams = false) }
    }

    @Test
    fun spotifyUnmatchedTracks_fallBackToYouTubeGraph() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns listOf(
            SpotifyWebSearchResponse.TracksContainer.TrackItem(id = "sp", name = "Obscure"),
        )
        coEvery { innerTube.findBestMatchOrNull(any(), any(), any(), any()) } returns null

        val result = repo.relatedFor(seedVideoId = "seed", title = "Song", artist = "Artist")

        assertThat(result).containsExactly(youtubeTrackFallback)
        coVerify(exactly = 1) { relatedGraph.relatedFor("seed", 20, prefetchStreams = false) }
    }

    @Test
    fun failingSpotifyCall_fallsBackToYouTubeGraph() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } throws RuntimeException("endpoint retired")

        val result = repo.relatedFor(seedVideoId = "seed", title = "Song", artist = "Artist")

        assertThat(result).containsExactly(youtubeTrackFallback)
        coVerify(exactly = 1) { relatedGraph.relatedFor("seed", 20, prefetchStreams = false) }
    }

    @Test
    fun disconnectedSpotify_neverAsksSpotify() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = false)

        val result = repo.relatedFor(seedVideoId = "seed", title = "Song", artist = "Artist")

        assertThat(result).containsExactly(youtubeTrackFallback)
        coVerify(exactly = 0) { spotify.recommendationsFor(any(), any(), any(), any()) }
    }

    @Test
    fun youtubeSource_neverAsksSpotify() = runTest {
        val repo = repository(RecommendationSource.YOUTUBE_MUSIC, connected = true)

        val result = repo.relatedFor(seedVideoId = "seed", title = "Song", artist = "Artist")

        assertThat(result).containsExactly(youtubeTrackFallback)
        coVerify(exactly = 0) { spotify.recommendationsFor(any(), any(), any(), any()) }
    }

    @Test
    fun slowMatches_areReplacedNowAndReadyNextTime() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns listOf("Song 1", "Song 2").map {
            SpotifyWebSearchResponse.TracksContainer.TrackItem(name = it)
        }
        coEvery { innerTube.findBestMatchOrNull("Song 1", any(), any(), any()) } returns youtubeTrack1
        coEvery { innerTube.findBestMatchOrNull("Song 2", any(), any(), any()) } coAnswers {
            delay(5_000)
            youtubeTrack2
        }

        val first = repo.relatedFor("seed", "Song", "Artist", maxWaitMs = 2_000)
        assertThat(first).containsExactly(youtubeTrack1, youtubeTrackFallback).inOrder()

        val second = repo.relatedFor("seed", "Song", "Artist")
        assertThat(second).containsExactly(youtubeTrack1, youtubeTrack2, youtubeTrackFallback).inOrder()
        coVerify(exactly = 1) { spotify.recommendationsFor(any(), any(), any(), any()) }
    }

    @Test
    fun radio_usesSpotifyThenYouTube() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        coEvery { innerTube.fetchRadio("seed") } returns YtRadioResult(listOf(youtubeTrackFallback), "next")
        coEvery { innerTube.findBestMatchOrNull("Song 1", any(), any(), any()) } returns youtubeTrack1
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returnsMany listOf(
            emptyList(),
            listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem(name = "Song 1")),
        )

        assertThat(repo.radioFor("seed", "Song", "Artist", null).continuationToken).isEqualTo("next")
        assertThat(repo.radioFor("seed", "Song", "Artist", null).tracks).containsExactly(youtubeTrack1)
    }

    @Test
    fun slowYouTubeFallback_returnsReadySpotifyTracksWithinBudget() = runTest {
        val repo = repository(RecommendationSource.SPOTIFY, connected = true)
        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } coAnswers {
            delay(1_500)
            listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem(id = "sp1", name = "Song 1"))
        }
        coEvery { innerTube.findBestMatchOrNull("Song 1", any(), any(), any()) } returns youtubeTrack1
        coEvery { relatedGraph.relatedFor("seed", limit = 30, prefetchStreams = false) } coAnswers {
            delay(5_000)
            listOf(youtubeTrackFallback)
        }

        val result = repo.relatedFor(
            seedVideoId = "seed",
            title = "Song",
            artist = "Artist",
            limit = 30,
            maxWaitMs = 2_000,
            totalWaitMs = 2_750,
        )

        assertThat(result).containsExactly(youtubeTrack1)
    }
}
