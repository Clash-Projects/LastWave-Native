package com.lastwave.app.playback

import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Looper
import androidx.media3.exoplayer.audio.AudioSink
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Field
import java.nio.ByteBuffer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.Q], manifest = Config.NONE)
class PlaybackAudioFocusTest {

    private fun extractListener(request: AudioFocusRequest): AudioManager.OnAudioFocusChangeListener {
        val field: Field = AudioFocusRequest::class.java.declaredFields.first {
            AudioManager.OnAudioFocusChangeListener::class.java.isAssignableFrom(it.type)
        }
        field.isAccessible = true
        return field.get(request) as AudioManager.OnAudioFocusChangeListener
    }

    private fun dispatchFocusChange(listener: AudioManager.OnAudioFocusChangeListener, change: Int) {
        listener.onAudioFocusChange(change)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `manual reacquire after duck and transient loss resets focusGain and ignores stale GAIN`() {
        val manager = mockk<AudioManager>(relaxed = true)
        val requests = mutableListOf<AudioFocusRequest>()
        val reqSlot = slot<AudioFocusRequest>()
        every { manager.requestAudioFocus(capture(reqSlot)) } answers {
            requests.add(reqSlot.captured)
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }

        val actions = mutableListOf<AudioFocusAction>()
        var focusGain = 1f
        var acquiredCount = 0
        val focus = PlaybackAudioFocus(
            manager = manager,
            onChange = { action ->
                actions.add(action)
                when (action) {
                    AudioFocusAction.Duck -> focusGain = 0.2f
                    AudioFocusAction.Restore -> focusGain = 1f
                    else -> Unit
                }
            },
            onAcquired = {
                acquiredCount++
                focusGain = 1f
            },
        )

        assertThat(focus.request()).isTrue()
        assertThat(acquiredCount).isEqualTo(1)
        assertThat(focusGain).isEqualTo(1f)

        val firstListener = extractListener(requests.first())
        dispatchFocusChange(firstListener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertThat(focusGain).isEqualTo(0.2f)

        dispatchFocusChange(firstListener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertThat(focusGain).isEqualTo(0.2f)

        // Manual Play reacquires full focus; focusGain must return to 1f immediately.
        assertThat(focus.request()).isTrue()
        assertThat(requests).hasSize(2)
        assertThat(acquiredCount).isEqualTo(2)
        assertThat(focusGain).isEqualTo(1f)

        // Stale GAIN posted to the abandoned first request must be ignored.
        val actionsBeforeStale = actions.toList()
        dispatchFocusChange(firstListener, AudioManager.AUDIOFOCUS_GAIN)
        assertThat(actions).isEqualTo(actionsBeforeStale)
    }

    @Test
    fun `request while already granted and ducked does not reset duck gain`() {
        val manager = mockk<AudioManager>(relaxed = true)
        val reqSlot = slot<AudioFocusRequest>()
        every { manager.requestAudioFocus(capture(reqSlot)) } returns AudioManager.AUDIOFOCUS_REQUEST_GRANTED

        var focusGain = 1f
        var acquiredCount = 0
        val focus = PlaybackAudioFocus(
            manager = manager,
            onChange = { action ->
                if (action == AudioFocusAction.Duck) focusGain = 0.2f
            },
            onAcquired = {
                acquiredCount++
                focusGain = 1f
            },
        )

        assertThat(focus.request()).isTrue()
        val listener = extractListener(reqSlot.captured)
        dispatchFocusChange(listener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertThat(focusGain).isEqualTo(0.2f)

        // Still granted (e.g. PCM playback ducked during a prompt): preserve ducking.
        assertThat(focus.request()).isTrue()
        assertThat(acquiredCount).isEqualTo(1)
        assertThat(focusGain).isEqualTo(0.2f)
        verify(exactly = 1) { manager.requestAudioFocus(any<AudioFocusRequest>()) }
    }

    @Test
    fun `markRequiresReacquire lets manual Play restore DSD duck while still allowing system GAIN`() {
        val manager = mockk<AudioManager>(relaxed = true)
        val requests = mutableListOf<AudioFocusRequest>()
        val reqSlot = slot<AudioFocusRequest>()
        every { manager.requestAudioFocus(capture(reqSlot)) } answers {
            requests.add(reqSlot.captured)
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }

        val actions = mutableListOf<AudioFocusAction>()
        var focusGain = 1f
        val focus = PlaybackAudioFocus(
            manager = manager,
            onChange = { action ->
                actions.add(action)
                when (action) {
                    AudioFocusAction.Duck -> focusGain = 0.2f
                    AudioFocusAction.Restore -> focusGain = 1f
                    else -> Unit
                }
            },
            onAcquired = { focusGain = 1f },
        )

        assertThat(focus.request()).isTrue()
        val firstListener = extractListener(requests.first())
        dispatchFocusChange(firstListener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        focus.markRequiresReacquire()
        assertThat(focusGain).isEqualTo(0.2f)

        // If the system sends GAIN before the user taps Play, auto-restore still runs.
        dispatchFocusChange(firstListener, AudioManager.AUDIOFOCUS_GAIN)
        assertThat(actions.last()).isEqualTo(AudioFocusAction.Restore)
        assertThat(focusGain).isEqualTo(1f)

        // If the user taps Play manually before GAIN arrives, full focus is reacquired and un-ducked.
        dispatchFocusChange(firstListener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        focus.markRequiresReacquire()
        assertThat(focusGain).isEqualTo(0.2f)
        assertThat(focus.request()).isTrue()
        assertThat(requests).hasSize(2)
        assertThat(focusGain).isEqualTo(1f)
    }

    @Test
    fun `permanent focus loss abandons request and subsequent manual request restores gain`() {
        val manager = mockk<AudioManager>(relaxed = true)
        val requests = mutableListOf<AudioFocusRequest>()
        val reqSlot = slot<AudioFocusRequest>()
        every { manager.requestAudioFocus(capture(reqSlot)) } answers {
            requests.add(reqSlot.captured)
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }

        var focusGain = 1f
        var acquiredCount = 0
        val focus = PlaybackAudioFocus(
            manager = manager,
            onChange = { action ->
                when (action) {
                    AudioFocusAction.Duck -> focusGain = 0.2f
                    AudioFocusAction.PausePermanently -> focusGain = 1f
                    else -> Unit
                }
            },
            onAcquired = {
                acquiredCount++
                focusGain = 1f
            },
        )

        assertThat(focus.request()).isTrue()
        val firstListener = extractListener(requests.first())
        dispatchFocusChange(firstListener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertThat(focusGain).isEqualTo(0.2f)

        dispatchFocusChange(firstListener, AudioManager.AUDIOFOCUS_LOSS)
        verify(exactly = 1) { manager.abandonAudioFocusRequest(requests.first()) }
        assertThat(focusGain).isEqualTo(1f)

        assertThat(focus.request()).isTrue()
        assertThat(requests).hasSize(2)
        assertThat(acquiredCount).isEqualTo(2)
        assertThat(focusGain).isEqualTo(1f)
    }

    @Test
    fun `refused focus request does not invoke onAcquired`() {
        val manager = mockk<AudioManager>(relaxed = true)
        every { manager.requestAudioFocus(any<AudioFocusRequest>()) } returns AudioManager.AUDIOFOCUS_REQUEST_FAILED

        var acquired = false
        val focus = PlaybackAudioFocus(
            manager = manager,
            onChange = {},
            onAcquired = { acquired = true },
        )

        assertThat(focus.request()).isFalse()
        assertThat(acquired).isFalse()
    }

    @Test
    fun `FocusAudioSink reapplies full deck volume when focusGain resets from ducked to 1f`() {
        val delegate = mockk<AudioSink>(relaxed = true)
        every { delegate.handleBuffer(any(), any(), any()) } returns true
        var focusGain = 1f
        val sink = FocusAudioSink(delegate) { focusGain }
        val buffer = ByteBuffer.allocate(16)

        sink.setVolume(0.8f)
        verify(exactly = 1) { delegate.setVolume(0.8f) }

        focusGain = 0.2f
        sink.handleBuffer(buffer, 0L, 1)
        verify(exactly = 1) { delegate.setVolume(0.8f * 0.2f) }

        // Simulates manual reacquire resetting focusGain back to 1f without changing deck volume.
        focusGain = 1f
        sink.handleBuffer(buffer, 1000L, 1)
        verify(exactly = 2) { delegate.setVolume(0.8f) }
    }
}
