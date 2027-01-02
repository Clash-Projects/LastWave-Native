package com.lastwave.app.playback

import android.app.Application
import android.content.Context
import android.os.PowerManager
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = Application::class)
class MusicPlaybackServiceIdleTest {
    private val scheduler = TestCoroutineScheduler()
    private val state = MutableStateFlow(MusicPlayerState())
    private val player = mockk<MusicPlayer>(relaxed = true)
    private lateinit var service: MusicPlaybackService
    private lateinit var wakeLock: PowerManager.WakeLock
    private val track = PlayableTrack(title = "Song", artist = "Artist", videoId = "video-1")

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        every { player.state } returns state
        every { player.stopPlaybackOnTaskRemoved } returns false
        service = MusicPlaybackService().also { it.musicPlayer = player }
        val context: Context = RuntimeEnvironment.getApplication()
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(powerManager).setIsInteractive(false)
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LastWave:IdleTest")
        wakeLock.setReferenceCounted(false)
        service.playbackWakeLock = wakeLock
    }

    @After
    fun tearDown() {
        service.scope.cancel()
        if (wakeLock.isHeld) wakeLock.release()
        Dispatchers.resetMain()
    }

    @Test
    fun `screen off playback retains its wake lock past the idle grace period`() {
        service.updateWakeLocks(loadedState(isPlaying = true))

        scheduler.advanceTimeBy(600_000L)
        scheduler.runCurrent()

        assertThat(wakeLock.isHeld).isTrue()
    }

    @Test
    fun `buffering retains the wake lock while the screen is off`() {
        service.updateWakeLocks(loadedState(isBuffering = true))

        scheduler.advanceTimeBy(600_000L)
        scheduler.runCurrent()

        assertThat(wakeLock.isHeld).isTrue()
    }

    @Test
    fun `paused playback releases its wake lock after the grace period`() {
        service.updateWakeLocks(loadedState(isPlaying = true))
        service.updateWakeLocks(loadedState())
        scheduler.runCurrent()

        scheduler.advanceTimeBy(WAKELOCK_RELEASE_GRACE_MS)
        scheduler.runCurrent()

        assertThat(wakeLock.isHeld).isFalse()
    }

    @Test
    fun `resume cancels a pending wake lock release`() {
        service.updateWakeLocks(loadedState(isPlaying = true))
        service.updateWakeLocks(loadedState())
        scheduler.runCurrent()
        scheduler.advanceTimeBy(WAKELOCK_RELEASE_GRACE_MS / 2)

        service.updateWakeLocks(loadedState(isPlaying = true))
        scheduler.advanceTimeBy(600_000L)
        scheduler.runCurrent()

        assertThat(wakeLock.isHeld).isTrue()
    }

    @Test
    fun `removing the task does not stop playing audio by default`() {
        state.value = loadedState(isPlaying = true)

        service.onTaskRemoved(null)

        verify(exactly = 0) { player.stopAndClear(any()) }
    }

    @Test
    fun `removing the task does not cancel a buffering track by default`() {
        state.value = loadedState(isBuffering = true)

        service.onTaskRemoved(null)

        verify(exactly = 0) { player.stopAndClear(any()) }
    }

    @Test
    fun `removing a paused task stops playback but retains the saved session`() {
        state.value = loadedState()

        service.onTaskRemoved(null)

        verify(exactly = 1) { player.stopAndClear(clearSession = false) }
    }

    @Test
    fun `explicit stop on removal preference still stops playing audio`() {
        state.value = loadedState(isPlaying = true)
        every { player.stopPlaybackOnTaskRemoved } returns true

        service.onTaskRemoved(null)

        verify(exactly = 1) { player.stopAndClear(clearSession = false) }
    }

    private fun loadedState(isPlaying: Boolean = false, isBuffering: Boolean = false) = MusicPlayerState(
        current = track,
        queue = listOf(track),
        currentIndex = 0,
        isPlaying = isPlaying,
        isBuffering = isBuffering,
    )
}
