package com.lastwave.app.playback

import android.app.Application
import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.EqualizerPreferences
import com.lastwave.app.data.local.SettingsPreferences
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
class MusicPlayerReleaseTest {

    private lateinit var scope: CoroutineScope
    private lateinit var autoMixCoordinator: DualDeckTransportCoordinator
    private lateinit var musicPlayer: MusicPlayer

    @Before
    fun setUp() {
        val context: Context = RuntimeEnvironment.getApplication()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).apply { cancel() }

        val settingsPreferences = mockk<SettingsPreferences>(relaxed = true) {
            every { settings } returns MutableStateFlow(mockk(relaxed = true))
        }
        val equalizerPreferences = mockk<EqualizerPreferences>(relaxed = true) {
            every { settings } returns MutableStateFlow(mockk(relaxed = true))
        }
        autoMixCoordinator = mockk<DualDeckTransportCoordinator>(relaxed = true) {
            every { telemetry } returns MutableStateFlow(mockk(relaxed = true))
            every { isEnabled } returns false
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
            soundModules = mockk(relaxed = true) { every { active } returns MutableStateFlow(null) },
            discoverRepository = mockk(relaxed = true),
            playlistRepository = mockk(relaxed = true),
            nativeAudioEngine = Lazy { mockk(relaxed = true) },
            audioEffectsEngine = mockk(relaxed = true),
            applicationScope = scope,
            downloadedTrackDao = Lazy { mockk(relaxed = true) },
            usbDacMonitor = mockk(relaxed = true),
            exclusiveUsbOutput = mockk(relaxed = true),
            songPlayStatsRepository = Lazy { mockk(relaxed = true) },
            internalDirectOutput = mockk(relaxed = true),
            podcastProgressStore = mockk(relaxed = true),
            autoEqController = mockk(relaxed = true) { every { currentDevice } returns MutableStateFlow(null) },
            lyricsRepository = Lazy { mockk(relaxed = true) },
            jamRepository = Lazy { mockk(relaxed = true) },
            autoMixCoordinator = Lazy { autoMixCoordinator },
            musicHapticsController = mockk(relaxed = true),
            networkMonitor = mockk(relaxed = true),
            ytMusicAuthManager = mockk(relaxed = true),
            loudnessPrefs = mockk(relaxed = true),
            previewQueueRepository = Lazy { mockk(relaxed = true) },
            usage = Lazy { mockk(relaxed = true) },
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `release when primary is active and secondary is null releases primary once`() {
        val primary = mockk<ExoPlayer>(relaxed = true)
        setPrimaryDeck(primary)
        musicPlayer.activePlayer = primary
        musicPlayer.secondaryPlayer = null
        musicPlayer.outgoingPlayer = null

        musicPlayer.release()

        verify(exactly = 1) { primary.removeListener(musicPlayer.listener) }
        verify(exactly = 1) { primary.release() }
        assertThat(musicPlayer.activePlayer).isNull()
        assertThat(musicPlayer.secondaryPlayer).isNull()
        assertThat(musicPlayer.outgoingPlayer).isNull()
        assertThat(musicPlayer.playerDelegate.isInitialized()).isFalse()
    }

    @Test
    fun `release when primary is active and secondary is initialized releases each deck once`() {
        val primary = mockk<ExoPlayer>(relaxed = true)
        val secondary = mockk<ExoPlayer>(relaxed = true)
        setPrimaryDeck(primary)
        musicPlayer.activePlayer = primary
        musicPlayer.secondaryPlayer = secondary
        musicPlayer.outgoingPlayer = null

        musicPlayer.release()

        verify(exactly = 1) { primary.removeListener(musicPlayer.listener) }
        verify(exactly = 1) { primary.release() }
        verify(exactly = 1) { secondary.removeListener(musicPlayer.listener) }
        verify(exactly = 1) { secondary.release() }
        assertThat(musicPlayer.activePlayer).isNull()
        assertThat(musicPlayer.secondaryPlayer).isNull()
        assertThat(musicPlayer.outgoingPlayer).isNull()
        assertThat(musicPlayer.playerDelegate.isInitialized()).isFalse()
    }

    @Test
    fun `release after deck swap releases both secondary and primary exactly once`() {
        val primary = mockk<ExoPlayer>(relaxed = true)
        val secondary = mockk<ExoPlayer>(relaxed = true)
        setPrimaryDeck(primary)
        musicPlayer.activePlayer = secondary
        musicPlayer.secondaryPlayer = secondary
        musicPlayer.outgoingPlayer = null

        musicPlayer.release()

        verify(exactly = 1) { secondary.removeListener(musicPlayer.listener) }
        verify(exactly = 1) { secondary.release() }
        verify(exactly = 1) { primary.removeListener(musicPlayer.listener) }
        verify(exactly = 1) { primary.release() }
        assertThat(musicPlayer.activePlayer).isNull()
        assertThat(musicPlayer.secondaryPlayer).isNull()
        assertThat(musicPlayer.outgoingPlayer).isNull()
        assertThat(musicPlayer.playerDelegate.isInitialized()).isFalse()
    }

    @Test
    fun `release when playerDelegate was never initialized does not create a primary deck`() {
        var initCalls = 0
        setPrimaryInitializer {
            initCalls++
            error("release() must not lazily initialize playerDelegate")
        }
        musicPlayer.activePlayer = null
        musicPlayer.secondaryPlayer = null
        musicPlayer.outgoingPlayer = null

        musicPlayer.release()

        assertThat(initCalls).isEqualTo(0)
        assertThat(musicPlayer.playerDelegate.isInitialized()).isFalse()
        assertThat(musicPlayer.activePlayer).isNull()
        assertThat(musicPlayer.secondaryPlayer).isNull()
        assertThat(musicPlayer.outgoingPlayer).isNull()
    }

    @Test
    fun `release still releases remaining deck and resets delegate if one deck throws`() {
        val primary = mockk<ExoPlayer>(relaxed = true)
        val secondary = mockk<ExoPlayer>(relaxed = true)
        every { secondary.release() } throws IllegalStateException("codec already torn down")
        setPrimaryDeck(primary)
        musicPlayer.activePlayer = secondary
        musicPlayer.secondaryPlayer = secondary

        musicPlayer.release()

        verify(exactly = 1) { secondary.release() }
        verify(exactly = 1) { primary.removeListener(musicPlayer.listener) }
        verify(exactly = 1) { primary.release() }
        assertThat(musicPlayer.activePlayer).isNull()
        assertThat(musicPlayer.secondaryPlayer).isNull()
        assertThat(musicPlayer.outgoingPlayer).isNull()
        assertThat(musicPlayer.playerDelegate.isInitialized()).isFalse()
    }

    @Test
    fun `release when playerDelegate is uninitialized still releases orphan outgoingPlayer`() {
        var initCalls = 0
        setPrimaryInitializer {
            initCalls++
            error("release() must not lazily initialize playerDelegate")
        }
        val outgoing = mockk<ExoPlayer>(relaxed = true)
        musicPlayer.activePlayer = null
        musicPlayer.secondaryPlayer = null
        musicPlayer.outgoingPlayer = outgoing

        musicPlayer.release()

        assertThat(initCalls).isEqualTo(0)
        verify(exactly = 1) { outgoing.removeListener(musicPlayer.listener) }
        verify(exactly = 1) { outgoing.release() }
        assertThat(musicPlayer.outgoingPlayer).isNull()
        assertThat(musicPlayer.playerDelegate.isInitialized()).isFalse()
    }

    private fun setPrimaryDeck(player: ExoPlayer) {
        val field = ResettableLazy::class.java.getDeclaredField("instance")
        field.isAccessible = true
        field.set(musicPlayer.playerDelegate, player)
    }

    private fun setPrimaryInitializer(initializer: () -> ExoPlayer) {
        val field = ResettableLazy::class.java.getDeclaredField("initializer")
        field.isAccessible = true
        field.set(musicPlayer.playerDelegate, initializer)
    }
}
