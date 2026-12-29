package com.lastwave.app.data.generate

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.data.network.LastFmClient
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class GenresPeriodStatsTest {
    private val generator = mockk<GenerateRepository>()
    private val lastFm = mockk<LastFmClient>()
    private val preferences = mockk<SessionPreferences>()
    private val profiles = mockk<TasteProfileProvider>()
    private val session = MutableStateFlow(SessionData(username = "listener"))
    private val profile = TasteProfile(
        topTrackKeys = emptySet(), recentTrackKeys = emptySet(), topTracksRaw = emptyList(),
        recentTracksRaw = emptyList(), topArtistsRaw = listOf("All-time artist"), builtAtMillis = 0L,
        ytMusicFeedRaw = listOf(GeneratedTrack("Feed song", "Feed artist")),
    )
    private val extraPrefs = mockk<ExtraScrobblerPreferences>(relaxed = true)
    private val extraStatsRepository = mockk<ExtraStatsRepository>(relaxed = true)
    private val localStatsRepository = mockk<LocalStatsRepository>(relaxed = true)
    private val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
    private val iTunes = mockk<ITunesSearchClient>()
    private val repository by lazy { newRepository() }
    private fun newRepository() =
        GenresRepository(
            lastFm,
            preferences,
            generator,
            profiles,
            extraPrefs,
            extraStatsRepository,
            localStatsRepository,
            innerTube,
            iTunes,
            RuntimeEnvironment.getApplication(),
        )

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
        coEvery { localStatsRepository.loadPeriodTracks(any(), any()) } returns emptyList()
        coEvery { profiles.get(any()) } returns profile
        coEvery { lastFm.call(any()) } coAnswers {
            val params = firstArg<Map<String, String>>()
            when (params["method"]) {
                "user.gettopartists" -> if (params["period"] == "7day") {
                    json("""{"topartists":{"artist":[{"name":"Week artist","playcount":"3"}]}}""")
                } else {
                    json("""{"topartists":{"artist":[{"name":"Month artist","playcount":"9"}]}}""")
                }
                else -> error("Unexpected request: $params")
            }
        }
        coEvery { iTunes.artistGenre(any()) } returns "Electronic"
        coEvery { iTunes.artistGenre("Week artist") } returns "Jazz"
        coEvery { iTunes.artistGenre("Month artist") } returns "Classical"
        coEvery { iTunes.artistGenre("All-time artist") } returns "Ambient"
    }

    @Test
    fun weekUsesDatedArtistsDespiteProfileSeeds() = runTest {
        val result = repository.fetchGenreStats("7day")
        assertThat(result).containsExactly(GenreStat("jazz", 3, 1f))
        coVerify(exactly = 1) { lastFm.call(match { it["method"] == "user.gettopartists" && it["period"] == "7day" }) }
        coVerify(exactly = 0) { profiles.get(any()) }
        coVerify(exactly = 1) { iTunes.artistGenre(any()) }
    }

    @Test
    fun changingPeriodChangesTheArtistWeightsAndGenres() = runTest {
        assertThat(repository.fetchGenreStats("7day")).containsExactly(GenreStat("jazz", 3, 1f))
        assertThat(repository.fetchGenreStats("1month")).containsExactly(GenreStat("classical", 9, 1f))
    }

    @Test
    fun genreNamesComeFromITunesAndNeverFromLastFmTags() = runTest {
        assertThat(repository.fetchGenreStats("overall")).containsExactly(GenreStat("classical", 9, 1f))
        coVerify(exactly = 0) { lastFm.call(match { it["method"]?.endsWith("gettoptags") == true }) }
    }

    @Test
    fun emptyPeriodDoesNotPretendProfileOrChartsAreListeningHistory() = runTest {
        coEvery { lastFm.call(match { it["method"] == "user.gettopartists" }) } returns
            json("""{"topartists":{"artist":[]}}""")
        assertThat(repository.fetchGenreStats("7day")).isEmpty()
        coVerify(exactly = 0) { profiles.get(any()) }
        coVerify(exactly = 0) { lastFm.call(match { it["method"] == "chart.gettoptags" }) }
    }

    @Test
    fun guestOverallKeepsUndatedProfileFallbackButWeekIsEmpty() = runTest {
        session.value = SessionData()
        assertThat(repository.fetchGenreStats("overall").map { it.name })
            .containsExactly("ambient", "electronic")
        assertThat(repository.fetchGenreStats("7day")).isEmpty()
        coVerify(exactly = 0) { lastFm.call(match { it["method"]?.startsWith("user.") == true }) }
    }

    @Test
    fun guestWithoutProfileSeedsFallsBackToDefaultGenresNotLastFmCharts() = runTest {
        session.value = SessionData()
        coEvery { profiles.get(any()) } returns
            profile.copy(topArtistsRaw = emptyList(), ytMusicFeedRaw = emptyList())
        assertThat(repository.fetchGenreStats("overall").first().name).isEqualTo("rock")
        coVerify(exactly = 0) { lastFm.call(match { it["method"]?.startsWith("chart.") == true }) }
    }
    @Test
    fun reopeningPeriodReusesGenreSnapshotWithoutRepeatingNetwork() = runTest {
        repository.fetchGenreStats("7day")
        repository.fetchGenreStats("7day")
        coVerify(exactly = 1) { lastFm.call(match { it["method"] == "user.gettopartists" }) }
        coVerify(exactly = 1) { iTunes.artistGenre("Week artist") }
    }

    @Test
    fun savedArtistGenreSurvivesARestart() = runTest {
        newRepository().fetchGenreStats("7day")
        assertThat(newRepository().fetchGenreStats("7day")).containsExactly(GenreStat("jazz", 3, 1f))
        coVerify(exactly = 1) { iTunes.artistGenre("Week artist") }
    }

    @Test
    fun rankedOverallArtistsDoNotWaitForFullTasteProfile() = runTest {
        repository.fetchGenreStats("overall")
        coVerify(exactly = 0) { profiles.get(any()) }
    }

    @Test
    fun genreSongsComeOnlyFromYouTubeWithFamiliarArtistsFirst() = runTest {
        coEvery { innerTube.searchSongs(any(), any(), prefetchStreams = false) } returns listOf(
            YouTubeMusicTrack("a", "New song", "Stranger"),
            YouTubeMusicTrack("b", "Known song", "Favourite"),
        )
        coEvery { profiles.get(any()) } returns profile.copy(artistAffinity = mapOf("favourite" to 1.0))
        coEvery { generator.filterRecommendationExclusions(any()) } coAnswers { firstArg() }
        assertThat(repository.fetchGenreTracks("rock", 1).map { it.name })
            .containsExactly("Known song", "New song").inOrder()
        coVerify(exactly = 0) { lastFm.call(any()) }
    }

    @Test
    fun artistGenresDoNotWaitForTheFirstArtistsResponse() = runTest(timeout = 10.seconds) {
        val secondStarted = CompletableDeferred<Unit>()
        coEvery { lastFm.call(match { it["method"] == "user.gettopartists" }) } returns
            json("""{"topartists":{"artist":[{"name":"First","playcount":"2"},{"name":"Second","playcount":"1"}]}}""")
        coEvery { iTunes.artistGenre(any()) } coAnswers {
            if (firstArg<String>() == "First") secondStarted.await() else secondStarted.complete(Unit)
            "Rock"
        }
        assertThat(repository.fetchGenreStats("7day")).containsExactly(GenreStat("rock", 3, 1f))
    }

    @Test
    fun failedDatedPeriodWithoutAnyFallbackHistoryReportsTheFailure() = runTest {
        coEvery { lastFm.call(match { it["method"] == "user.gettopartists" }) } throws
            IllegalStateException("Network unavailable")
        assertThat(runCatching { repository.fetchGenreStats("7day") }.exceptionOrNull())
            .hasMessageThat().contains("Network unavailable")
    }
}
