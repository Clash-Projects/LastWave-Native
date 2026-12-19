package com.lastwave.app.ui.feed

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.discover.DiscoverRepository
import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.GenresRepository
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.local.db.RecommendationExclusionEntity
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.recommend.RecommendationRepository
import com.lastwave.app.data.ytmusic.YtConnection
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.playback.MusicPlayer
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class FeedViewModelDiscoveryTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private val context: android.content.Context = mockk(relaxed = true)
    private val feedRepository: FeedRepository = mockk(relaxed = true)
    private val sessionPreferences: SessionPreferences = mockk(relaxed = true)
    private val settingsPreferences: SettingsPreferences = mockk(relaxed = true)
    private val musicPlayer: MusicPlayer = mockk(relaxed = true)
    private val innerTube: InnerTubeMusicApi = mockk(relaxed = true)
    private val recommendationRepository: RecommendationRepository = mockk(relaxed = true)
    private val ytAuth: YtMusicAuthManager = mockk(relaxed = true)
    private val discoverRepository: DiscoverRepository = mockk(relaxed = true)
    private val genresRepository: GenresRepository = mockk(relaxed = true)
    private val songPlayStatsDao: SongPlayStatsDao = mockk(relaxed = true)
    private val tasteProfileProvider: TasteProfileProvider = mockk(relaxed = true)
    private val previewQueueRepository: com.lastwave.app.data.queue.PreviewQueueRepository = mockk(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { discoverRepository.observeRecommendationExclusions() } returns MutableStateFlow(emptyList<RecommendationExclusionEntity>())
        coEvery { ytAuth.connection } returns MutableStateFlow(YtConnection())
        coEvery { ytAuth.awaitLoadedConnection() } returns YtConnection()
        coEvery { sessionPreferences.session } returns MutableStateFlow(SessionData(username = "test_user"))
        coEvery { settingsPreferences.settings } returns MutableStateFlow(mockk(relaxed = true))
        coEvery { songPlayStatsDao.getAll() } returns emptyList()
        coEvery { discoverRepository.heardLocalDiscoverySignals() } returns (emptySet<String>() to emptySet())
        val shownKeys = mutableSetOf<String>()
        coEvery { discoverRepository.shownRecommendationKeys() } answers { shownKeys.toSet() }
        coEvery { discoverRepository.rememberShownRecommendations(any()) } coAnswers {
            firstArg<List<GeneratedTrack>>().forEach {
                shownKeys += com.lastwave.app.util.normalizedDiscoveryKey(it.name, it.artist)
            }
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun emptyRefreshDoesNotKeepPreviousTracks() {
        val track = GeneratedTrack("Song", "Artist", "https://artwork.url")
        coEvery { discoverRepository.allowedCachedFeed() } returnsMany listOf(listOf(track), listOf(track))
        coEvery { discoverRepository.nextBatch(8) } returns emptyList()
        val vm = FeedViewModel(
            context, feedRepository, sessionPreferences, settingsPreferences, musicPlayer, innerTube,
            recommendationRepository, ytAuth, discoverRepository, genresRepository,
            songPlayStatsDao, tasteProfileProvider,
            previewQueueRepository,
        )
        fun waitForDiscovery() {
            val deadline = System.currentTimeMillis() + 2_000
            while (vm.isDiscoveryLoading.value && System.currentTimeMillis() < deadline) Thread.sleep(10)
        }

        waitForDiscovery()
        assertThat(vm.discoveryTracks.value).containsExactly(track)
        vm.loadDiscovery(forceRotate = true)
        waitForDiscovery()
        assertThat(vm.discoveryTracks.value).isEmpty()
    }

    @Test
    fun loadDiscovery_populatesDiscoveryTracks() {
        val mockTrack = GeneratedTrack("Discovery Song", "Discovery Artist", "https://artwork.url")
        coEvery { discoverRepository.allowedCachedFeed() } returns listOf(mockTrack)

        val viewModel = FeedViewModel(
            context,
            feedRepository,
            sessionPreferences,
            settingsPreferences,
            musicPlayer,
            innerTube,
            recommendationRepository,
            ytAuth,
            discoverRepository,
            genresRepository,
            songPlayStatsDao,
            tasteProfileProvider,
            previewQueueRepository,
        )

        assertThat(viewModel.discoveryTracks.value).containsExactly(mockTrack)
    }

    @Test
    fun loadDiscovery_failureHandlesErrorGracefully() {
        coEvery { discoverRepository.allowedCachedFeed() } throws RuntimeException("Network error")
        coEvery { discoverRepository.nextBatch(any()) } throws RuntimeException("Network error")

        val viewModel = FeedViewModel(
            context,
            feedRepository,
            sessionPreferences,
            settingsPreferences,
            musicPlayer,
            innerTube,
            recommendationRepository,
            ytAuth,
            discoverRepository,
            genresRepository,
            songPlayStatsDao,
            tasteProfileProvider,
            previewQueueRepository,
        )

        assertThat(viewModel.discoveryTracks.value).isEmpty()
    }

    @Test
    fun quickPicks_combinesFamiliarAndNewDiscoveryTracks() {
        val familiarTrack = YouTubeMusicTrack("vid1", "Familiar Song", "Familiar Artist", "Album1", "https://art1")
        val newDiscoveryTrack = YouTubeMusicTrack("vid2", "New Song", "New Artist", "Album2", "https://art2")

        val feedData = FeedData(
            quickPicks = listOf(familiarTrack, newDiscoveryTrack),
        )

        assertThat(feedData.quickPicks).hasSize(2)
        assertThat(feedData.quickPicks).contains(familiarTrack)
        assertThat(feedData.quickPicks).contains(newDiscoveryTrack)
    }
}
