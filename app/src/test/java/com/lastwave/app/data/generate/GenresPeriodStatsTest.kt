package com.lastwave.app.data.generate

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.network.ITunesSearchClient
import com.lastwave.app.data.repository.HomeArtistItem
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.repository.LocalStatsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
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
    private val profiles = mockk<TasteProfileProvider>()
    private val profile = TasteProfile(
        topTrackKeys = emptySet(), recentTrackKeys = emptySet(), topTracksRaw = emptyList(),
        recentTracksRaw = emptyList(), topArtistsRaw = listOf("All-time artist"), builtAtMillis = 0L,
        ytMusicFeedRaw = listOf(GeneratedTrack("Feed song", "Feed artist")),
    )
    private val localStatsRepository = mockk<LocalStatsRepository>(relaxed = true)
    private val innerTube = mockk<InnerTubeMusicApi>(relaxed = true)
    private val iTunes = mockk<ITunesSearchClient>()
    private val repository by lazy { newRepository() }
    private fun newRepository() =
        GenresRepository(generator, profiles, localStatsRepository, innerTube, iTunes, RuntimeEnvironment.getApplication())

    private fun local(vararg artists: HomeArtistItem) =
        LocalStatsRepository.LocalStats(HomeStats(0, 0, 0, 0), emptyList(), artists.toList(), emptyList())

    /** Plays saved on the phone: the last week is one artist, the month another. */
    private fun playsSince(cutoff: Long): List<HomeTrack> {
        val eightDaysAgo = System.currentTimeMillis() - 8L * 86_400_000L
        return if (cutoff > eightDaysAgo) listOf(HomeTrack("Song", "Week artist", null, null, 3))
        else listOf(HomeTrack("Song", "Month artist", null, null, 9))
    }

    @Before
    fun setUp() {
        coEvery { localStatsRepository.loadFast(any()) } returns local(HomeArtistItem("Month artist", 9))
        coEvery { localStatsRepository.loadPeriodTracks(any(), any()) } answers { playsSince(firstArg()) }
        coEvery { profiles.get(any()) } returns profile
        coEvery { iTunes.artistGenre(any()) } returns "Electronic"
        coEvery { iTunes.artistGenre("Week artist") } returns "Jazz"
        coEvery { iTunes.artistGenre("Month artist") } returns "Classical"
        coEvery { iTunes.artistGenre("All-time artist") } returns "Ambient"
    }

    @Test
    fun weekUsesPhonePlaysDespiteProfileSeeds() = runTest {
        assertThat(repository.fetchGenreStats("7day")).containsExactly(GenreStat("jazz", 3, 1f))
        coVerify(exactly = 0) { profiles.get(any()) }
        coVerify(exactly = 1) { iTunes.artistGenre(any()) }
    }

    @Test
    fun changingPeriodChangesTheArtistWeightsAndGenres() = runTest {
        assertThat(repository.fetchGenreStats("7day")).containsExactly(GenreStat("jazz", 3, 1f))
        assertThat(repository.fetchGenreStats("1month")).containsExactly(GenreStat("classical", 9, 1f))
    }

    @Test
    fun overallRanksTheTopArtistsSavedOnThePhone() = runTest {
        assertThat(repository.fetchGenreStats("overall")).containsExactly(GenreStat("classical", 9, 1f))
        coVerify(exactly = 0) { profiles.get(any()) }
    }

    @Test
    fun emptyPeriodDoesNotPretendProfileIsListeningHistory() = runTest {
        coEvery { localStatsRepository.loadPeriodTracks(any(), any()) } returns emptyList()
        coEvery { localStatsRepository.loadFast(any()) } returns local()
        assertThat(repository.fetchGenreStats("7day")).isEmpty()
        coVerify(exactly = 0) { profiles.get(any()) }
    }

    @Test
    fun overallWithoutPlaysFallsBackToTheTasteProfileThenDefaults() = runTest {
        coEvery { localStatsRepository.loadFast(any()) } returns local()
        assertThat(repository.fetchGenreStats("overall").map { it.name }).containsExactly("ambient", "electronic")

        coEvery { profiles.get(any()) } returns profile.copy(topArtistsRaw = emptyList(), ytMusicFeedRaw = emptyList())
        assertThat(newRepository().fetchGenreStats("overall").first().name).isEqualTo("rock")
    }

    @Test
    fun reopeningPeriodReusesGenreSnapshot() = runTest {
        repository.fetchGenreStats("7day")
        repository.fetchGenreStats("7day")
        coVerify(exactly = 1) { iTunes.artistGenre("Week artist") }
        assertThat(repository.peekCachedGenreStats("7day")).containsExactly(GenreStat("jazz", 3, 1f))
    }

    @Test
    fun savedArtistGenreSurvivesARestart() = runTest {
        newRepository().fetchGenreStats("7day")
        assertThat(newRepository().fetchGenreStats("7day")).containsExactly(GenreStat("jazz", 3, 1f))
        coVerify(exactly = 1) { iTunes.artistGenre("Week artist") }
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
    }

    @Test
    fun artistGenresDoNotWaitForTheFirstArtistsResponse() = runTest(timeout = 10.seconds) {
        val secondStarted = CompletableDeferred<Unit>()
        coEvery { localStatsRepository.loadPeriodTracks(any(), any()) } returns listOf(
            HomeTrack("A", "First", null, null, 2),
            HomeTrack("B", "Second", null, null, 1),
        )
        coEvery { iTunes.artistGenre(any()) } coAnswers {
            if (firstArg<String>() == "First") secondStarted.await() else secondStarted.complete(Unit)
            "Rock"
        }
        assertThat(repository.fetchGenreStats("7day")).containsExactly(GenreStat("rock", 3, 1f))
    }
}
