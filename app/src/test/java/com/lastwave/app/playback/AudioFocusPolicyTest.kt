package com.lastwave.app.playback

import android.media.AudioManager
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Verifies the platform focus-event mapping that replaces ExoPlayer's built-in
 * focus handling (which suppressed rendering with playWhenReady=true and left
 * tracks frozen under a pause icon until another app sent AUDIOFOCUS_GAIN).
 */
class AudioFocusPolicyTest {

    @Test
    fun `a brief interruption pauses but is restored automatically`() {
        assertThat(AudioFocusPolicy.actionFor(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT))
            .isEqualTo(AudioFocusAction.PauseTransiently)
        assertThat(AudioFocusPolicy.actionFor(AudioManager.AUDIOFOCUS_GAIN))
            .isEqualTo(AudioFocusAction.Restore)
    }

    @Test
    fun `another media app pausing playback is never auto-resumed`() {
        assertThat(AudioFocusPolicy.actionFor(AudioManager.AUDIOFOCUS_LOSS))
            .isEqualTo(AudioFocusAction.PausePermanently)
    }

    @Test
    fun `a notification or navigation prompt ducks playback instead of pausing`() {
        assertThat(AudioFocusPolicy.actionFor(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK))
            .isEqualTo(AudioFocusAction.Duck)
    }

    @Test
    fun `unknown focus events do not touch playback`() {
        assertThat(AudioFocusPolicy.actionFor(AudioManager.AUDIOFOCUS_NONE))
            .isEqualTo(AudioFocusAction.KeepPlaying)
        assertThat(AudioFocusPolicy.actionFor(999))
            .isEqualTo(AudioFocusAction.KeepPlaying)
    }
}
