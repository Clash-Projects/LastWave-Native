package com.lastwave.app.data.generate

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.repository.ViewingProfileState
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
import com.lastwave.app.data.scrobbler.ListenBrainzClient
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.time.Duration.Companion.seconds
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class GenresPeriodStatsTest {
    private val generator = mockk<GenerateRepository>()
    private val preferences = mockk<SessionPreferences>()
    private val profiles = mockk<TasteProfileProvider>()
    private val session = MutableStateFlow(SessionData(username = "listener"))
    private val profile = TasteProfile(
        topArtistNames = setOf("All-time artist"), recentArtists = emptySet(), topTags = emptySet(),
        topTrackKeys = emptySet(), recentTrackKeys = emptySet(), topTracksRaw = emptyList(),
        recentTracksRaw = emptyList(), topArtistsRaw = listOf("All-time artist"), builtAtMillis = 0L,
        ytMusicFeedRaw = listOf(GeneratedTrack("Feed song", "Feed artist")),
    )
    private val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
    private val listenBrainzClient = mockk<ListenBrainzClient>(relaxed = true)
    private val extraStatsRepository = mockk<ExtraStatsRepository>(relaxed = true)
    private val localStatsRepository = mockk<LocalStatsRepository>(relaxed = true)
    private val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
    private val repository by lazy {
        GenresRepository(
            mockk(relaxed = true),
            preferences,
            generator,
            profiles,
            ViewingProfileState(),
            extraPrefs,
            listenBrainzClient,
            extraStatsRepository,
            localStatsRepository,
            innerTube,
        )
    }

    private fun json(raw: String) = Json.parseToJsonElement(raw).jsonObject

    @Before
    fun setUp() {
        every { preferences.session } returns session
        coEvery { extraPrefs.current(ExtraService.LISTENBRAINZ) } returns ScrobblerAccount()
        val emptyLocal = LocalStatsRepository.LocalStats(
            stats = com.lastwave.app.data.repository.HomeStats(0, 0, 0, 0),
            topTracks = emptyList(),
            topArtists = emptyList(),
            topAlbums = emptyList(),
        )
        coEvery { localStatsRepository.load() } returns emptyLocal
        coEvery { localStatsRepository.loadFast(any()) } returns emptyLocal
        coEvery { localStatsRepository.loadPeriodTracks(any()) } returns emptyList()
        coEvery { profiles.get(any()) } returns profile
        coEvery { generator.call(any()) } coAnswers {
            val params = firstArg<Map<String, String>>()
            when (params["method"]) {
                "user.gettoptags" -> json("""{"toptags":{"tag":[{"name":"rock","count":"100"},{"name":"metal","count":"80"},{"name":"pop","count":"60"}]}}""")
                "user.gettopartists" -> if (params["period"] == "7day") {
                    json("""{"topartists":{"artist":[{"name":"Week artist","playcount":"3"}]}}""")
                } else {
                    json("""{"topartists":{"artist":[{"name":"Month artist","playcount":"9"}]}}""")
                }
                "artist.gettoptags" -> when (params["artist"]) {
                    "Week artist" -> json("""{"toptags":{"tag":[{"name":"jazz"}]}}""")
                    "Month artist" -> json("""{"toptags":{"tag":[{"name":"classical"}]}}""")
                    "All-time artist" -> json("""{"toptags":{"tag":[{"name":"ambient"}]}}""")
                    else -> json("""{"toptags":{"tag":[{"name":"electronic"}]}}""")
                }
                "chart.gettoptags" -> json("""{"tags":{"tag":[{"name":"global pop","count":"50"}]}}""")
                else -> error("Unexpected request: $params")
            }
        }
    }

    @Test
    fun weekUsesDatedArtistsDespiteThreeAllTimeTagsAndProfileSeeds() = runTest {
        val result = repository.fetchGenreStats("7day")
        assertThat(result).containsExactly(GenreStat("jazz", 3, 1f))
        coVerify(exactly = 1) { generator.call(match { it["method"] == "user.gettopartists" && it["period"] == "7day" }) }
        coVerify(exactly = 0) { generator.call(match { it["method"] == "user.gettoptags" }) }
        coVerify(exactly = 0) { profiles.get(any()) }
        coVerify(exactly = 0) { generator.call(match { it["artist"] == "All-time artist" || it["artist"] == "Feed artist" }) }
    }

    @Test
    fun changingPeriodChangesTheArtistWeightsAndGenres() = runTest {
        assertThat(repository.fetchGenreStats("7day")).containsExactly(GenreStat("jazz", 3, 1f))
        assertThat(repository.fetchGenreStats("1month")).containsExactly(GenreStat("classical", 9, 1f))
    }

    @Test
    fun overallKeepsPersonalTagFastPath() = runTest {
        val result = repository.fetchGenreStats("overall")
        assertThat(result.map { it.name }).containsExactly("rock", "metal", "pop").inOrder()
        assertThat(result.first().count).isEqualTo(100L)
        coVerify(exactly = 0) { generator.call(match { it["method"] == "user.gettopartists" }) }
        coVerify(exactly = 0) { profiles.get(any()) }
    }

    @Test
    fun emptyPeriodDoesNotPretendProfileOrChartsAreListeningHistory() = runTest {
        coEvery { generator.call(match { it["method"] == "user.gettopartists" }) } returns
            json("""{"topartists":{"artist":[]}}""")
        assertThat(repository.fetchGenreStats("7day")).isEmpty()
        coVerify(exactly = 0) { profiles.get(any()) }
        coVerify(exactly = 0) { generator.call(match { it["method"] == "chart.gettoptags" }) }
    }

    @Test
    fun guestOverallKeepsUndatedProfileFallbackButWeekIsEmpty() = runTest {
        session.value = SessionData()
        assertThat(repository.fetchGenreStats("overall").map { it.name })
            .containsExactly("ambient", "electronic")
        assertThat(repository.fetchGenreStats("7day")).isEmpty()
        coVerify(exactly = 0) { generator.call(match { it["method"]?.startsWith("user.") == true }) }
    }

    @Test
    fun guestWithoutProfileSeedsKeepsOverallChartFallback() = runTest {
        session.value = SessionData()
        coEvery { profiles.get(any()) } returns profile.copy(topArtistsRaw = emptyList(), ytMusicFeedRaw = emptyList())
        assertThat(repository.fetchGenreStats("overall")).containsExactly(GenreStat("global pop", 50, 1f))
    }
    @Test
    fun reopeningPeriodReusesGenreSnapshotWithoutRepeatingNetwork() = runTest {
        repository.fetchGenreStats("7day")
        repository.fetchGenreStats("7day")
        coVerify(exactly = 1) { generator.call(match { it["method"] == "user.gettopartists" }) }
        coVerify(exactly = 1) { generator.call(match { it["method"] == "artist.gettoptags" }) }
    }

    @Test
    fun rankedOverallArtistsDoNotWaitForFullTasteProfile() = runTest {
        coEvery { generator.call(match { it["method"] == "user.gettoptags" }) } returns
            json("""{"toptags":{"tag":[]}}""")
        repository.fetchGenreStats("overall")
        coVerify(exactly = 0) { profiles.get(any()) }
    }

    @Test
    fun completeLastFmGenresDoNotLoadUnusedLocalHistory() = runTest {
        coEvery { generator.call(match { it["method"] == "user.gettoptags" }) } returns
            json("""{"toptags":{"tag":[]}}""")
        assertThat(repository.fetchGenreStats("overall")).isNotEmpty()
        coVerify(exactly = 0) { localStatsRepository.loadFast(any()) }
    }

    @Test
    fun detailPageResolvesOnlyEnoughCandidatesToFillThirtyTracks() = runTest {
        val payload = (1..50).joinToString(",") { """{"name":"Song $it","artist":{"name":"Artist"}}""" }
        coEvery { generator.call(match { it["method"] == "tag.gettoptracks" }) } returns
            json("""{"tracks":{"track":[$payload]}}""")
        every { generator.deduplicate(any()) } answers { firstArg() }
        coEvery { generator.filterRecommendationExclusions(any()) } coAnswers { firstArg() }
        coEvery { generator.filterPlayable(any()) } coAnswers { firstArg() }
        assertThat(repository.fetchGenreTracks("rock", 2)).hasSize(30)
        coVerify(exactly = 1) { generator.filterPlayable(match { it.size == 30 }) }
        coVerify(exactly = 1) { generator.filterPlayable(any()) }
    }

    @Test
    fun detailPageRefillsOnlyTheSlotsDroppedByStrictMatching() = runTest {
        val payload = (1..50).joinToString(",") { """{"name":"Song $it","artist":{"name":"Artist"}}""" }
        coEvery { generator.call(match { it["method"] == "tag.gettoptracks" }) } returns
            json("""{"tracks":{"track":[$payload]}}""")
        every { generator.deduplicate(any()) } answers { firstArg() }
        coEvery { generator.filterRecommendationExclusions(any()) } coAnswers { firstArg() }
        coEvery { generator.filterPlayable(any()) } coAnswers {
            val tracks = firstArg<List<GeneratedTrack>>()
            if (tracks.size == 30) tracks.drop(5) else tracks
        }
        assertThat(repository.fetchGenreTracks("rock", 2)).hasSize(30)
        coVerify(exactly = 1) { generator.filterPlayable(match { it.size == 30 }) }
        coVerify(exactly = 1) { generator.filterPlayable(match { it.size == 5 }) }
        coVerify(exactly = 2) { generator.filterPlayable(any()) }
    }
    @Test
    fun statsTagLimitDoesNotHideASecondaryGenreFromDetailMatching() = runTest {
        coEvery { generator.call(match { it["method"] == "artist.gettoptags" && it["artist"] == "Week artist" }) } returns
            json("""{"toptags":{"tag":[{"name":"one"},{"name":"two"},{"name":"three"},{"name":"four"},{"name":"five"},{"name":"  DEEP FOCUS  "}]}}""")
        val personal = GeneratedTrack("Deep cut", "Week artist")
        coEvery { profiles.get(any()) } returns profile.copy(
            topArtistsRaw = listOf("Week artist"), topArtistNames = setOf("week artist"),
            topTracksRaw = listOf(personal), ytMusicFeedRaw = emptyList(),
        )
        coEvery { generator.call(match { it["method"] == "tag.gettoptracks" || it["method"] == "artist.gettoptracks" }) } returns
            json("""{"tracks":{"track":[]},"toptracks":{"track":[]}}""")
        every { generator.deduplicate(any()) } answers { firstArg() }
        coEvery { generator.filterRecommendationExclusions(any()) } coAnswers { firstArg() }
        coEvery { generator.filterPlayable(any()) } coAnswers { firstArg() }
        assertThat(repository.fetchGenreStats("7day").map { it.name })
            .containsExactly("one", "two", "three", "four", "five")
        assertThat(repository.fetchGenreTracks("deep focus", 1)).contains(personal)
        coVerify(exactly = 1) { generator.call(match { it["method"] == "artist.gettoptags" && it["artist"] == "Week artist" }) }
        coEvery { generator.call(match { it["method"] == "user.gettopartists" && it["period"] == "1month" }) } returns
            json("""{"topartists":{"artist":[{"name":"Week artist","playcount":"9"}]}}""")
        assertThat(repository.fetchGenreStats("1month").map { it.name })
            .containsExactly("one", "two", "three", "four", "five")
    }

    @Test
    fun validAccountArtistTagsDoNotWaitForTheFirstArtistsResponse() = runTest(timeout = 10.seconds) {
        val secondStarted = CompletableDeferred<Unit>()
        coEvery { generator.call(match { it["method"] == "user.gettopartists" }) } returns
            json("""{"topartists":{"artist":[{"name":"First","playcount":"2"},{"name":"Second","playcount":"1"}]}}""")
        coEvery { generator.call(match { it["method"] == "artist.gettoptags" }) } coAnswers {
            val artist = firstArg<Map<String, String>>()["artist"]
            if (artist == "First") secondStarted.await() else secondStarted.complete(Unit)
            json("""{"toptags":{"tag":[{"name":"rock"}]}}""")
        }
        assertThat(repository.fetchGenreStats("7day")).containsExactly(GenreStat("rock", 3, 1f))
    }

    @Test
    fun youtubeFallbackStartsWhileMusicBrainzArtistsAreStillLoading() = runTest(timeout = 10.seconds) {
        val youtubeStarted = CompletableDeferred<Unit>()
        coEvery { generator.call(match { it["method"] == "tag.gettoptracks" }) } returns
            json("""{"tracks":{"track":[]}}""")
        coEvery { innerTube.searchSongs(any(), any(), prefetchStreams = false) } coAnswers {
            youtubeStarted.complete(Unit)
            emptyList()
        }
        coEvery { listenBrainzClient.genreArtists(any(), any()) } coAnswers {
            youtubeStarted.await()
            emptyList()
        }
        assertThat(repository.fetchGenreTracks("rock", 2)).isEmpty()
    }

    @Test
    fun failedDatedPeriodWithoutAnyFallbackHistoryReportsTheFailure() = runTest {
        coEvery { generator.call(match { it["method"] == "user.gettopartists" }) } throws
            IllegalStateException("Network unavailable")
        assertThat(runCatching { repository.fetchGenreStats("7day") }.exceptionOrNull())
            .hasMessageThat().contains("Network unavailable")
    }
}
