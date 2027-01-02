package com.lastwave.app.playback

import android.app.Application
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.autoeq.OutputDevice
import com.lastwave.app.data.jam.JamSessionState
import com.lastwave.app.data.local.EqualizerPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.playback.automix.engine.DualDeckTransportCoordinator
import dagger.Lazy
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineExceptionHandler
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
    private val coroutineErrors = mutableListOf<Throwable>()

    private val restoredTrack = PlayableTrack(
        title = "Restored Song",
        artist = "Restored Artist",
        videoId = "video-1",
        durationMs = 180_000L,
    )

    @Before
    fun setUp() {
        val context: Context = RuntimeEnvironment.getApplication()
        scope = CoroutineScope(
            SupervisorJob() + Dispatchers.Main.immediate +
                CoroutineExceptionHandler { _, error -> coroutineErrors += error },
        )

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
            discoverRepository = mockk(relaxed = true) {
                every { feed } returns MutableStateFlow(emptyList())
            },
            playlistRepository = mockk(relaxed = true),
            nativeAudioEngine = Lazy { mockk(relaxed = true) },
            audioEffectsEngine = mockk(relaxed = true),
            applicationScope = scope,
            downloadedTrackDao = Lazy { mockk(relaxed = true) },
            usbDacMonitor = mockk(relaxed = true) {
                every { state } returns MutableStateFlow(UsbDacMonitor.State())
            },
            exclusiveUsbOutput = mockk(relaxed = true),
            songPlayStatsRepository = Lazy { mockk(relaxed = true) },
            internalDirectOutput = mockk(relaxed = true) {
                every { session } returns MutableStateFlow<InternalDirectSession?>(null)
            },
            podcastProgressStore = mockk(relaxed = true),
            autoEqController = mockk(relaxed = true) {
                every { currentDevice } returns MutableStateFlow<OutputDevice?>(null)
            },
            lyricsRepository = Lazy { mockk(relaxed = true) },
            jamRepository = Lazy {
                mockk(relaxed = true) {
                    every { sessionState } returns MutableStateFlow<JamSessionState>(JamSessionState.Disconnected)
                }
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
        assertThat(coroutineErrors.map { it.stackTraceToString() }).isEmpty()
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

    @Test
    fun `previous on a paused song rewinds without publishing a loading state`() {
        val deck = fakeDeck(restoredTrack.toMediaItem(), Player.STATE_READY, 90_000L)
        installDeck(deck)
        musicPlayer._state.value = restoredState(positionMs = 90_000L)
        every { deck.playWhenReady } returns false
        every { deck.seekTo(any<Long>()) } answers { musicPlayer.refresh(deck) }

        musicPlayer.previous()

        verify(exactly = 1) { deck.seekTo(0L) }
        verify(exactly = 0) { deck.play() }
        assertThat(musicPlayer.state.value.positionMs).isEqualTo(0L)
        assertThat(musicPlayer.state.value.isPlaying).isFalse()
        assertThat(musicPlayer.state.value.isBuffering).isFalse()
        assertThat(needsPlaybackWakeLock(musicPlayer.state.value)).isFalse()
    }

    @Test
    fun `seeking a paused buffering deck keeps playback paused`() {
        val deck = fakeDeck(restoredTrack.toMediaItem(), Player.STATE_BUFFERING, 90_000L)
        installDeck(deck)
        musicPlayer._state.value = restoredState(positionMs = 90_000L)
        every { deck.playWhenReady } returns false

        musicPlayer.seekTo(0L)

        verify(exactly = 1) { deck.seekTo(0L) }
        assertThat(musicPlayer.state.value.positionMs).isEqualTo(0L)
        assertThat(musicPlayer.state.value.isBuffering).isFalse()
        assertThat(needsPlaybackWakeLock(musicPlayer.state.value)).isFalse()
    }

    @Test
    fun `seeking within ready audio does not overwrite the completed buffering event`() {
        val deck = fakeDeck(restoredTrack.toMediaItem(), Player.STATE_READY, 90_000L, playing = true)
        installDeck(deck)
        musicPlayer._state.value = restoredState(positionMs = 90_000L).copy(isPlaying = true)
        every { deck.playWhenReady } returns true
        every { deck.seekTo(any<Long>()) } answers { musicPlayer.refresh(deck) }

        musicPlayer.seekTo(0L)

        assertThat(musicPlayer.state.value.positionMs).isEqualTo(0L)
        assertThat(musicPlayer.state.value.isPlaying).isTrue()
        assertThat(musicPlayer.state.value.isBuffering).isFalse()
    }

    @Test
    fun `seeking while playing and buffering keeps the playback wake lock required`() {
        val deck = fakeDeck(restoredTrack.toMediaItem(), Player.STATE_BUFFERING, 90_000L)
        installDeck(deck)
        musicPlayer._state.value = restoredState(positionMs = 90_000L)
        every { deck.playWhenReady } returns true
        every { deck.seekTo(any<Long>()) } answers { musicPlayer.refresh(deck) }

        musicPlayer.seekTo(0L)

        assertThat(musicPlayer.state.value.positionMs).isEqualTo(0L)
        assertThat(musicPlayer.state.value.isBuffering).isTrue()
        assertThat(needsPlaybackWakeLock(musicPlayer.state.value)).isTrue()
    }

    @Test
    fun `repeated pause rewind and resume keeps the loaded song available`() {
        val item = restoredTrack.copy(playbackUrl = "file:///music/song.mp3").toMediaItem()
        val deck = fakeDeck(item, Player.STATE_READY)
        var position = 90_000L
        var playing = true
        every { deck.currentPosition } answers { position }
        every { deck.isPlaying } answers { playing }
        every { deck.playWhenReady } answers { playing }
        every { deck.seekTo(any<Long>()) } answers {
            position = firstArg()
            musicPlayer.refresh(deck)
        }
        every { deck.pause() } answers {
            playing = false
            musicPlayer.refresh(deck)
        }
        every { deck.play() } answers {
            playing = true
            musicPlayer.refresh(deck)
        }
        installDeck(deck)
        musicPlayer._state.value = restoredState(positionMs = position).copy(isPlaying = true)

        repeat(25) {
            position = 90_000L
            musicPlayer.pause()
            musicPlayer.pauseFade?.end()
            musicPlayer.previous()

            assertThat(position).isEqualTo(0L)
            assertThat(playing).isFalse()
            assertThat(musicPlayer.state.value.isBuffering).isFalse()

            musicPlayer.resume()

            assertThat(playing).isTrue()
            assertThat(musicPlayer.state.value.isPlaying).isTrue()
            assertThat(musicPlayer.state.value.current?.title).isEqualTo(restoredTrack.title)
        }
        verify(exactly = 25) { deck.play() }
        verify(exactly = 0) { deck.clearMediaItems() }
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
