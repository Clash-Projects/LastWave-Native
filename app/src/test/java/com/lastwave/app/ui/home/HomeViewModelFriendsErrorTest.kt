package com.lastwave.app.ui.home

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.artwork.ArtworkRepository
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SessionData
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.network.LastFmErrors
import com.lastwave.app.data.repository.HomeRepository
import com.lastwave.app.data.repository.HomeStats
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.repository.ScrobbleRepository
import com.lastwave.app.data.repository.ThemeRepository
import com.lastwave.app.data.repository.ViewingProfileState
import com.lastwave.app.data.scrobbler.ExtraScrobblerPreferences
import com.lastwave.app.data.scrobbler.ExtraScrobblers
import com.lastwave.app.data.scrobbler.ExtraStatsRepository
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = android.app.Application::class)
class HomeViewModelFriendsErrorTest {
    private val mainDispatcher = UnconfinedTestDispatcher()
    private val session = MutableStateFlow(
        SessionData(
            username = "lastwave-test",
            apiKey = "00000000000000000000000000000000",
            apiSecret = "00000000000000000000000000000000",
            isLoaded = true,
        ),
    )
    private val settingsFlow = MutableStateFlow(MiscSettings())
    private val playerState = MutableStateFlow(MusicPlayerState())
    private val store = ViewModelStore()
    private val api: LastFmApiService = mockk()
    private val sessions: SessionPreferences = mockk()
    private lateinit var homeRepository: HomeRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        every { sessions.session } returns session
        every { sessions.currentSession } answers { session.value }
        homeRepository = HomeRepository(api, sessions, mockk<InnerTubeMusicApi>(relaxed = true))
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun createViewModel(): HomeViewModel {
        val settings: SettingsPreferences = mockk { every { settings } returns settingsFlow }
        val musicPlayer: MusicPlayer = mockk(relaxed = true) {
            every { state } returns playerState
            every { stateWithoutProgress } returns playerState
        }
        val accounts: ExtraScrobblerPreferences = mockk {
            every { account(any()) } returns MutableStateFlow(ScrobblerAccount())
        }
        val submissions: ScrobbleRepository = mockk {
            every { scrobbleEvents } returns MutableSharedFlow()
        }
        val extras: ExtraScrobblers = mockk {
            every { scrobbleEvents } returns MutableSharedFlow()
        }
        val local: LocalStatsRepository = mockk {
            every { observeChanges() } returns MutableSharedFlow()
            coEvery { load() } returns LocalStatsRepository.LocalStats(
                HomeStats(0, 0, 0, 0), emptyList(), emptyList(), emptyList(),
            )
        }
        val taste: TasteProfileProvider = mockk {
            coEvery { get() } throws java.io.IOException("No tags")
        }
        return HomeViewModel(
            homeRepository = homeRepository,
            localStatsRepository = local,
            tasteProfileProvider = taste,
            sessionPreferences = sessions,
            themeRepository = mockk<ThemeRepository>(relaxed = true),
            viewingProfileState = ViewingProfileState(),
            settingsPreferences = settings,
            scrobbleRepository = submissions,
            artworkRepository = mockk<ArtworkRepository>(relaxed = true),
            musicPlayer = musicPlayer,
            extraScrobblerPreferences = accounts,
            extraStatsRepository = mockk<ExtraStatsRepository>(relaxed = true),
            extraScrobblers = extras,
        ).also { store.put("home", it) }
    }

    @Test
    fun openFriendsSheetSurfacesHttp403ErrorAndClearsOnRetrySuccess() = runBlocking {
        coEvery { api.get(any()) } answers {
            val params = firstArg<Map<String, String>>()
            when (params["method"]) {
                "user.getfriends" -> Response.error(
                    403,
                    """{"error":10,"message":"Invalid API key - You must be granted a valid key by last.fm"}"""
                        .toResponseBody("application/json".toMediaType()),
                )
                else -> Response.error(
                    403,
                    """{"error":10,"message":"Invalid API key"}""".toResponseBody("application/json".toMediaType()),
                )
            }
        }
        val vm = createViewModel()
        withTimeout(5_000) { vm.uiState.first { it.statsSource == HomeStatsSource.LAST_FM } }

        vm.openFriendsSheet()
        val errorState = withTimeout(5_000) {
            vm.uiState.first { !it.isLoadingFriends && it.friendsError != null }
        }
        assertThat(errorState.friends).isEmpty()
        assertThat(errorState.friendsError).isEqualTo(LastFmErrors.friendlyMessage(10, null))

        coEvery { api.get(match { it["method"] == "user.getfriends" }) } returns Response.success(
            """{"friends":{"user":[{"name":"friend1","realname":"Friend One","image":[]}]}}"""
                .toResponseBody("application/json".toMediaType()),
        )
        vm.openFriendsSheet()
        val recoveredState = withTimeout(5_000) {
            vm.uiState.first { !it.isLoadingFriends && it.friends.isNotEmpty() }
        }
        assertThat(recoveredState.friendsError).isNull()
        assertThat(recoveredState.friends.single().name).isEqualTo("friend1")
    }
}
