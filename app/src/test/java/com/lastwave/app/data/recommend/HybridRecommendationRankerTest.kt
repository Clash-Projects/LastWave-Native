package com.lastwave.app.data.recommend

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.RecommendationSource
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.RecommendationExclusionDao
import com.lastwave.app.data.local.db.RecommendationExclusionEntity
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.repository.RelatedGraphRepository
import com.lastwave.app.data.spotify.SpotifyPreferences
import com.lastwave.app.data.spotify.SpotifyRecommendationApi
import com.lastwave.app.data.spotify.SpotifyWebSearchResponse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.Response

class HybridRecommendationRankerTest {

    private val now = 1_700_000_000_000L

    @Test
    fun hybridMerge_boostsMultiSourceConsensusOverSingleSource() {
        val consensusTrack = YouTubeMusicTrack(videoId = "v_shared", title = "Shared Gem", artist = "Artist Shared")
        val spotifyOnly = YouTubeMusicTrack(videoId = "v_sp", title = "Spotify Only", artist = "Artist Sp")
        val ytmOnly = YouTubeMusicTrack(videoId = "v_ytm", title = "YTM Only", artist = "Artist Ytm")

        val ranked = HybridRecommendationRanker.rank(
            candidates = listOf(
                HybridCandidate(spotifyOnly, HybridCandidateSource.SPOTIFY, sourceRank = 0),
                HybridCandidate(consensusTrack, HybridCandidateSource.SPOTIFY, sourceRank = 2),
                HybridCandidate(ytmOnly, HybridCandidateSource.YOUTUBE_MUSIC, sourceRank = 0),
                HybridCandidate(consensusTrack, HybridCandidateSource.YOUTUBE_MUSIC, sourceRank = 1),
                HybridCandidate(consensusTrack, HybridCandidateSource.LASTFM, sourceRank = 1, sourceMatchScore = 0.8),
            ),
            nowMillis = now,
        )

        assertThat(ranked.first().videoId).isEqualTo("v_shared")
        assertThat(ranked.map { it.videoId }).containsExactly("v_shared", "v_sp", "v_ytm")
    }

    @Test
    fun deduplication_mergesNormalizedTitleAndPrimaryArtistAndKeepsRichestMetadata() {
        val sparse = YouTubeMusicTrack(
            videoId = "v1",
            title = "Midnight City (Remastered)",
            artist = "M83 feat. Guest",
        )
        val rich = YouTubeMusicTrack(
            videoId = "v2",
            title = "Midnight City",
            artist = "M83",
            album = "Hurry Up, We're Dreaming",
            artworkUrl = "https://img.example/m83.jpg",
            durationSeconds = 244,
        )

        val ranked = HybridRecommendationRanker.rank(
            candidates = listOf(
                HybridCandidate(sparse, HybridCandidateSource.SPOTIFY, sourceRank = 0),
                HybridCandidate(rich, HybridCandidateSource.YOUTUBE_MUSIC, sourceRank = 1),
            ),
            nowMillis = now,
        )

        assertThat(ranked).hasSize(1)
        assertThat(ranked.first().videoId).isEqualTo("v2")
        assertThat(ranked.first().artworkUrl).isEqualTo("https://img.example/m83.jpg")
    }

    @Test
    fun exclusionFiltering_removesExcludedTracksByNormalizedOrRawKey() {
        val excluded = YouTubeMusicTrack(videoId = "v_ex", title = "Skip Me (Live)", artist = "Blocked Artist feat. X")
        val kept = YouTubeMusicTrack(videoId = "v_ok", title = "Keep Me", artist = "Good Artist")

        val exclusions = HybridRecommendationRanker.exclusionKeysFrom(
            listOf(
                RecommendationExclusionEntity(
                    trackKey = "skip me|blocked artist",
                    excludedAtMillis = now - 1000L,
                    trackName = "Skip Me",
                    artistName = "Blocked Artist",
                ),
            ),
        )

        val ranked = HybridRecommendationRanker.rank(
            candidates = listOf(
                HybridCandidate(excluded, HybridCandidateSource.SPOTIFY, sourceRank = 0),
                HybridCandidate(kept, HybridCandidateSource.YOUTUBE_MUSIC, sourceRank = 1),
            ),
            excludedKeys = exclusions,
            nowMillis = now,
        )

        assertThat(ranked.map { it.videoId }).containsExactly("v_ok")
    }

    @Test
    fun skipPenalty_downranksRecentlyEarlySkippedTrack() {
        val skipped = YouTubeMusicTrack(videoId = "v_skip", title = "Skipped Track", artist = "Artist A")
        val fresh = YouTubeMusicTrack(videoId = "v_fresh", title = "Fresh Track", artist = "Artist B")

        val signals = HybridRecommendationRanker.signalsFromStats(
            listOf(
                SongPlayStatsEntity(
                    trackKey = "skipped track|artist a",
                    title = "Skipped Track",
                    artist = "Artist A",
                    skipCount = 2,
                    earlySkipCount = 2,
                    lastEarlySkippedAtMillis = now - 2L * 24L * 60L * 60L * 1000L,
                ),
            ),
        )

        val ranked = HybridRecommendationRanker.rank(
            candidates = listOf(
                HybridCandidate(skipped, HybridCandidateSource.SPOTIFY, sourceRank = 0),
                HybridCandidate(fresh, HybridCandidateSource.YOUTUBE_MUSIC, sourceRank = 2),
            ),
            localSignals = signals,
            nowMillis = now,
        )

        assertThat(ranked.map { it.videoId }).containsExactly("v_fresh", "v_skip").inOrder()
    }

    @Test
    fun completionBoost_promotesHighCompletionArtist() {
        val neutralTrack = YouTubeMusicTrack(videoId = "v_neutral", title = "Neutral Song", artist = "Neutral Artist")
        val lovedArtistTrack = YouTubeMusicTrack(videoId = "v_loved", title = "New Song", artist = "Favorite Artist")

        val signals = HybridRecommendationRanker.signalsFromStats(
            listOf(
                SongPlayStatsEntity(
                    trackKey = "old hit|favorite artist",
                    title = "Old Hit",
                    artist = "Favorite Artist",
                    playCount = 12,
                    completionCount = 12,
                    replayCount = 4,
                    skipCount = 0,
                    earlySkipCount = 0,
                ),
            ),
        )

        val ranked = HybridRecommendationRanker.rank(
            candidates = listOf(
                HybridCandidate(neutralTrack, HybridCandidateSource.SPOTIFY, sourceRank = 0),
                HybridCandidate(lovedArtistTrack, HybridCandidateSource.YOUTUBE_MUSIC, sourceRank = 1),
            ),
            localSignals = signals,
            nowMillis = now,
        )

        assertThat(ranked.first().videoId).isEqualTo("v_loved")
    }

    @Test
    fun artistDiversityCap_enforcesMaxTwoConsecutiveTracksPerArtist() {
        val a1 = YouTubeMusicTrack(videoId = "a1", title = "Track A1", artist = "Same Artist")
        val a2 = YouTubeMusicTrack(videoId = "a2", title = "Track A2", artist = "Same Artist")
        val a3 = YouTubeMusicTrack(videoId = "a3", title = "Track A3", artist = "Same Artist")
        val b1 = YouTubeMusicTrack(videoId = "b1", title = "Track B1", artist = "Other Artist")

        val ranked = HybridRecommendationRanker.rank(
            candidates = listOf(
                HybridCandidate(a1, HybridCandidateSource.SPOTIFY, sourceRank = 0),
                HybridCandidate(a2, HybridCandidateSource.SPOTIFY, sourceRank = 1),
                HybridCandidate(a3, HybridCandidateSource.SPOTIFY, sourceRank = 2),
                HybridCandidate(b1, HybridCandidateSource.YOUTUBE_MUSIC, sourceRank = 5),
            ),
            nowMillis = now,
            maxConsecutivePerArtist = 2,
        )

        assertThat(ranked.map { it.videoId }).containsExactly("a1", "a2", "b1", "a3").inOrder()
    }

    @Test
    fun hybridRepository_whenSpotifyAndLastFmDisconnected_fallsBackGracefullyToYouTubeMusic() = runTest {
        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val relatedGraph = mockk<RelatedGraphRepository>(relaxed = true)
        val spotify = mockk<SpotifyRecommendationApi>(relaxed = true)
        val settings = mockk<SettingsPreferences>(relaxed = true)
        val spotifyPreferences = mockk<SpotifyPreferences>(relaxed = true)
        val lastFmApi = mockk<LastFmApiService>(relaxed = true)
        val sessionPreferences = mockk<SessionPreferences>(relaxed = true)
        val exclusionDao = mockk<RecommendationExclusionDao>(relaxed = true)
        val songPlayStatsDao = mockk<SongPlayStatsDao>(relaxed = true)

        val yt1 = YouTubeMusicTrack(videoId = "yt1", title = "YTM 1", artist = "Artist 1")
        val yt2 = YouTubeMusicTrack(videoId = "yt2", title = "YTM 2", artist = "Artist 2")

        every { settings.settings } returns flowOf(MiscSettings(recommendationSource = RecommendationSource.HYBRID))
        every { spotifyPreferences.isConnected } returns flowOf(false)
        every { sessionPreferences.session } returns MutableStateFlow(SessionData(apiKey = "", isLoaded = true))
        coEvery { exclusionDao.getAll() } returns emptyList()
        coEvery { songPlayStatsDao.getAll() } returns emptyList()
        coEvery { relatedGraph.relatedFor("seed1", limit = 10, prefetchStreams = false) } returns listOf(yt1, yt2)

        val repo = RecommendationRepository(
            innerTube = innerTube,
            relatedGraph = relatedGraph,
            spotifyRecommendations = spotify,
            settingsPreferences = settings,
            spotifyPreferences = spotifyPreferences,
            lastFmApi = lastFmApi,
            sessionPreferences = sessionPreferences,
            exclusionDao = exclusionDao,
            songPlayStatsDao = songPlayStatsDao,
        )

        val result = repo.relatedFor(seedVideoId = "seed1", title = "Seed", artist = "Seed Artist", limit = 10)

        assertThat(result).containsExactly(yt1, yt2).inOrder()
        coVerify(exactly = 0) { spotify.recommendationsFor(any(), any(), any(), any()) }
        coVerify(exactly = 0) { lastFmApi.get(any()) }
    }

    @Test
    fun hybridRepository_mergesSpotifyYouTubeAndLastFmInParallel() = runTest {
        val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
        val relatedGraph = mockk<RelatedGraphRepository>(relaxed = true)
        val spotify = mockk<SpotifyRecommendationApi>(relaxed = true)
        val settings = mockk<SettingsPreferences>(relaxed = true)
        val spotifyPreferences = mockk<SpotifyPreferences>(relaxed = true)
        val lastFmApi = mockk<LastFmApiService>(relaxed = true)
        val sessionPreferences = mockk<SessionPreferences>(relaxed = true)
        val exclusionDao = mockk<RecommendationExclusionDao>(relaxed = true)
        val songPlayStatsDao = mockk<SongPlayStatsDao>(relaxed = true)

        val spTrack = YouTubeMusicTrack(videoId = "v_sp", title = "Spotify Track", artist = "Artist SP")
        val sharedTrack = YouTubeMusicTrack(videoId = "v_shared", title = "Shared Track", artist = "Artist Shared")
        val lfmTrack = YouTubeMusicTrack(videoId = "v_lfm", title = "LastFm Track", artist = "Artist LFM")

        every { settings.settings } returns flowOf(MiscSettings(recommendationSource = RecommendationSource.HYBRID))
        every { spotifyPreferences.isConnected } returns flowOf(true)
        every { sessionPreferences.session } returns MutableStateFlow(SessionData(apiKey = "test-api-key", isLoaded = true))
        coEvery { exclusionDao.getAll() } returns emptyList()
        coEvery { songPlayStatsDao.getAll() } returns emptyList()

        coEvery { spotify.recommendationsFor(any(), any(), any(), any()) } returns listOf(
            SpotifyWebSearchResponse.TracksContainer.TrackItem(
                id = "s1",
                name = "Spotify Track",
                artists = listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("Artist SP")),
            ),
            SpotifyWebSearchResponse.TracksContainer.TrackItem(
                id = "s2",
                name = "Shared Track",
                artists = listOf(SpotifyWebSearchResponse.TracksContainer.TrackItem.ArtistItem("Artist Shared")),
            ),
        )
        coEvery { innerTube.findBestMatchOrNull("Spotify Track", any(), any(), any()) } returns spTrack
        coEvery { innerTube.findBestMatchOrNull("Shared Track", any(), any(), any()) } returns sharedTrack
        coEvery { innerTube.findBestMatchOrNull("LastFm Track", any(), any(), any()) } returns lfmTrack
        coEvery { relatedGraph.relatedFor("seed1", limit = 10, prefetchStreams = false) } returns listOf(sharedTrack)

        val lfmBody = """
            {
              "similartracks": {
                "track": [
                  { "name": "LastFm Track", "artist": { "name": "Artist LFM" }, "match": "0.9" }
                ]
              }
            }
        """.trimIndent().toResponseBody("application/json".toMediaType())
        coEvery { lastFmApi.get(any()) } returns Response.success(lfmBody)

        val repo = RecommendationRepository(
            innerTube = innerTube,
            relatedGraph = relatedGraph,
            spotifyRecommendations = spotify,
            settingsPreferences = settings,
            spotifyPreferences = spotifyPreferences,
            lastFmApi = lastFmApi,
            sessionPreferences = sessionPreferences,
            exclusionDao = exclusionDao,
            songPlayStatsDao = songPlayStatsDao,
        )

        val result = repo.relatedFor(seedVideoId = "seed1", title = "Seed", artist = "Seed Artist", limit = 10)

        assertThat(result.first().videoId).isEqualTo("v_shared")
        assertThat(result.map { it.videoId }).containsExactly("v_shared", "v_sp", "v_lfm")
    }
}
