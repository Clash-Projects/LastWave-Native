package com.lastwave.app.playback

import android.app.Application
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.jam.JamSessionState
import com.lastwave.app.data.local.EqualizerPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.playback.automix.engine.DualDeckTransportCoordinator
import dagger.Lazy
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = Application::class)
class PlaybackResumePositionTest {

    private lateinit var scope: CoroutineScope
    private lateinit var musicPlayer: MusicPlayer

    private val restoredTrack = PlayableTrack(
        title = "Restored Song",
        artist = "Restored Artist",
        videoId = "video-1",
        durationMs = 180_000L,
    )

    @Before
    fun setUp() {
        val context: Context = RuntimeEnvironment.getApplication()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        val settingsPreferences = mockk<SettingsPreferences>(relaxed = true) {
            every { settings } returns MutableStateFlow(mockk(relaxed = true))
        }
        val equalizerPreferences = mockk<EqualizerPreferences>(relaxed = true) {
            every { settings } returns MutableStateFlow(mockk(relaxed = true))
        }
        val autoMixCoordinator = mockk<DualDeckTransportCoordinator>(relaxed = true) {
            every { telemetry } returns MutableStateFlow(mockk(relaxed = true))
            every { isEnabled } returns false
        }
        val networkMonitor = mockk<NetworkMonitor>(relaxed = true) {
            every { activeRoute } returns MutableStateFlow(NetworkMonitor.ActiveRoute())
        }

        musicPlayer = MusicPlayer(
            context = context,
            http = mockk(relaxed = true),
            innerTube = mockk(relaxed = true),
            recommendationRepository = mockk(relaxed = true),
            losslessMusicApi = mockk(relaxed = true),
            jioSaavnService = mockk(relaxed = true),
            moduleDrmFactory = mockk(relaxed = true),
            moduleManager = mockk(relaxed = true),
            offlineLicense = mockk(relaxed = true),
            segBridge = mockk(relaxed = true),
            settingsPreferences = settingsPreferences,
            equalizerPreferences = equalizerPreferences,
            discoverRepository = mockk(relaxed = true) { every { feed } returns MutableStateFlow(emptyList()) },
            playlistRepository = mockk(relaxed = true),
            nativeAudioEngine = Lazy { mockk(relaxed = true) },
            audioEffectsEngine = mockk(relaxed = true),
            applicationScope = scope,
            downloadedTrackDao = Lazy { mockk(relaxed = true) },
            usbDacMonitor = mockk(relaxed = true) { every { state } returns MutableStateFlow(UsbDacMonitor.State()) },
            exclusiveUsbOutput = mockk(relaxed = true),
            songPlayStatsRepository = Lazy { mockk(relaxed = true) },
            internalDirectOutput = mockk(relaxed = true) { every { session } returns MutableStateFlow(null) },
            podcastProgressStore = mockk(relaxed = true),
            autoEqController = mockk(relaxed = true) { every { currentDevice } returns MutableStateFlow(null) },
            lyricsRepository = Lazy { mockk(relaxed = true) },
            jamRepository = Lazy {
                mockk(relaxed = true) { every { sessionState } returns MutableStateFlow(JamSessionState.Disconnected) }
            },
            autoMixCoordinator = Lazy { autoMixCoordinator },
            musicHapticsController = mockk(relaxed = true),
            networkMonitor = networkMonitor,
            ytMusicAuthManager = mockk(relaxed = true),
            loudnessPrefs = mockk(relaxed = true),
            previewQueueRepository = Lazy { mockk(relaxed = true) },
            usage = Lazy { mockk(relaxed = true) },
            soundModules = mockk(relaxed = true) { every { active } returns MutableStateFlow(null) },
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `restored placeholder keeps the saved position`() {
        val placeholder = restoredTrack.toMediaItem()
        assertThat(placeholder.localConfiguration?.uri?.scheme).isEqualTo("lastwave")
        installDeck(fakeDeck(placeholder, state = Player.STATE_IDLE, positionMs = 90_000L))
        musicPlayer._state.value = restoredState(positionMs = 90_000L)

        assertThat(musicPlayer.resumePositionFor(null)).isEqualTo(90_000L)
    }

    @Test
    fun `restored placeholder falls back to state position when deck reports zero`() {
        val placeholder = restoredTrack.toMediaItem()
        installDeck(fakeDeck(placeholder, state = Player.STATE_IDLE, positionMs = 0L))
        musicPlayer._state.value = restoredState(positionMs = 90_000L)

        assertThat(musicPlayer.resumePositionFor(null)).isEqualTo(90_000L)
    }

    @Test
    fun `paused resolved track uses the live player position`() {
        val resolvedItem = MediaItem.Builder()
            .setMediaId(restoredTrack.mediaIdKey())
            .setUri("https://example.com/restored-song.mp3")
            .build()
        installDeck(fakeDeck(resolvedItem, state = Player.STATE_READY, positionMs = 90_000L))
        musicPlayer._state.value = restoredState(positionMs = 85_000L)

        assertThat(musicPlayer.resumePositionFor(null)).isEqualTo(90_000L)
    }

    @Test
    fun `ended track restarts from zero`() {
        val placeholder = restoredTrack.toMediaItem()
        installDeck(fakeDeck(placeholder, state = Player.STATE_ENDED, positionMs = 180_000L))
        musicPlayer._state.value = restoredState(positionMs = 180_000L)

        assertThat(musicPlayer.resumePositionFor(null)).isEqualTo(0L)
    }

    @Test
    fun `explicit held position wins over the player`() {
        val placeholder = restoredTrack.toMediaItem()
        installDeck(fakeDeck(placeholder, state = Player.STATE_READY, positionMs = 20_000L))
        musicPlayer._state.value = restoredState(positionMs = 90_000L)

        assertThat(musicPlayer.resumePositionFor(55_000L)).isEqualTo(55_000L)
        assertThat(musicPlayer.resumePositionFor(-5_000L)).isEqualTo(0L)
    }

    @Test
    fun `uninitialized player falls back to state position`() {
        musicPlayer._state.value = restoredState(positionMs = 90_000L)

        assertThat(musicPlayer.resumePositionFor(null)).isEqualTo(90_000L)
    }

    @Test
    fun `resume resolves a restored placeholder at the saved position`() {
        val placeholder = restoredTrack.toMediaItem()
        installDeck(fakeDeck(placeholder, state = Player.STATE_IDLE, positionMs = 0L))
        musicPlayer._state.value = restoredState(positionMs = 90_000L)

        musicPlayer.resume()

        assertThat(musicPlayer._state.value.positionMs).isEqualTo(90_000L)
        assertThat(musicPlayer.playheadPosMs).isEqualTo(90_000L)
    }

    @Test
    fun `resume with a paused unresolved track resolves at the saved position`() {
        val placeholder = restoredTrack.toMediaItem()
        installDeck(fakeDeck(placeholder, state = Player.STATE_IDLE, positionMs = 0L))
        musicPlayer._state.value = restoredState(positionMs = 90_000L)
        setPausedResolutionMediaId(restoredTrack.mediaIdKey())

        musicPlayer.resume()

        assertThat(musicPlayer._state.value.positionMs).isEqualTo(90_000L)
        assertThat(musicPlayer.playheadPosMs).isEqualTo(90_000L)
    }

    @Test
    fun `resolving a queue item seeks the deck to the held position`() {
        val resolvedItem = MediaItem.Builder()
            .setMediaId(restoredTrack.mediaIdKey())
            .setUri("https://example.com/restored-song.mp3")
            .build()
        val deck = fakeDeck(resolvedItem, state = Player.STATE_READY, positionMs = 0L)
        installDeck(deck)
        musicPlayer._state.value = restoredState(positionMs = 90_000L)

        musicPlayer.resolveAndPlayQueueItem(0, 90_000L)

        verify(exactly = 1) { deck.seekTo(0, 90_000L) }
        verify(atLeast = 1) { deck.play() }
    }

    private fun restoredState(positionMs: Long) = MusicPlayerState(
        current = restoredTrack,
        queue = listOf(restoredTrack),
        currentIndex = 0,
        positionMs = positionMs,
        durationMs = 180_000L,
        isPlaying = false,
    )

    private fun setPausedResolutionMediaId(mediaId: String?) {
        val field = MusicPlayer::class.java.getDeclaredField("pausedResolutionMediaId")
        field.isAccessible = true
        field.set(musicPlayer, mediaId)
    }

    private fun installDeck(deck: ExoPlayer) {
        val field = ResettableLazy::class.java.getDeclaredField("instance")
        field.isAccessible = true
        field.set(musicPlayer.playerDelegate, deck)
        musicPlayer.activePlayer = deck
    }

    private fun fakeDeck(
        mediaItem: MediaItem,
        state: Int = Player.STATE_IDLE,
        positionMs: Long = 0L,
        playing: Boolean = false,
    ): ExoPlayer = mockk(relaxed = true) {
        every { mediaItemCount } returns 1
        every { currentMediaItemIndex } returns 0
        every { currentMediaItem } returns mediaItem
        every { getMediaItemAt(0) } returns mediaItem
        every { playbackState } returns state
        every { currentPosition } returns positionMs
        every { isPlaying } returns playing
        every { playerError } returns null
    }
}
