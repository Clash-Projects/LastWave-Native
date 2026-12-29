package com.lastwave.app.tv

import android.app.Application
import android.view.KeyEvent
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlaybackProgressState
import io.mockk.every
import io.mockk.Called
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class TvMediaKeysTest {
    private val player = mockk<MusicPlayer>(relaxed = true)

    @Test
    fun `D-pad select back keyboard and gamepad face buttons remain with Compose`() {
        listOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
        ).forEach { key ->
            assertThat(TvMediaKeys.handle(event(key), player)).isFalse()
        }
        verify { player wasNot Called }
    }

    @Test
    fun `media transport keys invoke native actions once`() {
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_PLAY), player)
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_PAUSE), player)
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), player)
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_NEXT), player)
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_PREVIOUS), player)
        verify(exactly = 1) { player.resume() }
        verify(exactly = 1) { player.pause() }
        verify(exactly = 1) { player.togglePlayPause() }
        verify(exactly = 1) { player.next() }
        verify(exactly = 1) { player.previous() }
    }

    @Test
    fun `media stop preserves the native media session and queue`() {
        assertThat(TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_STOP), player)).isTrue()
        verify(exactly = 1) { player.pause() }
        verify(exactly = 0) { player.stopAndClear(any()) }
    }

    @Test
    fun `button release and repeated toggle events are consumed without another action`() {
        assertThat(TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.ACTION_UP), player)).isTrue()
        assertThat(TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, repeat = 1), player)).isTrue()
        assertThat(TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_NEXT, repeat = 3), player)).isTrue()
        verify { player wasNot Called }
    }

    @Test
    fun `rewind clamps at the beginning and fast forward clamps at duration`() {
        val progress = MutableStateFlow(PlaybackProgressState(positionMs = 5_000L, durationMs = 20_000L))
        every { player.progressState } returns progress
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_REWIND), player)
        verify(exactly = 1) { player.seekTo(0L) }
        progress.value = PlaybackProgressState(positionMs = 18_000L, durationMs = 20_000L)
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD), player)
        verify(exactly = 1) { player.seekTo(20_000L) }
    }

    @Test
    fun `held seek keys repeat and unknown duration does not clamp to zero`() {
        every { player.progressState } returns MutableStateFlow(PlaybackProgressState(positionMs = 50_000L))
        assertThat(TvMediaKeys.handle(event(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, repeat = 2), player)).isTrue()
        verify(exactly = 1) { player.seekTo(60_000L) }
    }

    @Test
    fun `gamepad shoulder triggers and start use the same transport paths`() {
        every { player.progressState } returns MutableStateFlow(PlaybackProgressState(positionMs = 30_000L, durationMs = 90_000L))
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_BUTTON_START), player)
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_BUTTON_L1), player)
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_BUTTON_R1), player)
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_BUTTON_L2), player)
        TvMediaKeys.handle(event(KeyEvent.KEYCODE_BUTTON_R2), player)
        verify(exactly = 1) { player.togglePlayPause() }
        verify(exactly = 1) { player.previous() }
        verify(exactly = 1) { player.next() }
        verify(exactly = 1) { player.seekTo(20_000L) }
        verify(exactly = 1) { player.seekTo(40_000L) }
    }

    private fun event(key: Int, action: Int = KeyEvent.ACTION_DOWN, repeat: Int = 0) =
        KeyEvent(0L, 0L, action, key, repeat)
}
