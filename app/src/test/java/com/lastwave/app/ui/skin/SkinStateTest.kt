package com.lastwave.app.ui.skin

import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import org.junit.Test

class SkinStateTest {
    private val queue = listOf(PlayableTrack("A", "1"), PlayableTrack("B", "2"), PlayableTrack("C", "3"))
    private val state = MusicPlayerState(
        queue = queue, currentIndex = 1, bitrateKbps = 320, samplingRateKHz = 44.1, bitDepth = 16,
        appVolume = 0.5f, speed = 1.25f, sleepTimerRemainingMs = 65_000, repeatMode = Player.REPEAT_MODE_ONE,
    )

    @Test fun answersTokensFromThePlayer() {
        val token = { name: String -> stateToken(name, state) { queue[2] } }
        assertThat(token("nexttitle")).isEqualTo("C")
        assertThat(token("previousartist")).isEqualTo("1")
        assertThat(token("queueleft")).isEqualTo("1")
        assertThat(token("bitrate")).isEqualTo("320")
        assertThat(token("samplerate")).isEqualTo("44.1")
        assertThat(token("bitdepth")).isEqualTo("16")
        assertThat(token("volume")).isEqualTo("50")
        assertThat(token("speed")).isEqualTo("1.25")
        assertThat(token("sleep")).isEqualTo("1:05")
        assertThat(token("nope")).isNull()
        assertThat(stateToken("previoustitle", state.copy(shuffleEnabled = true)) { null }).isEmpty()
        assertThat(stateToken("samplerate", state.copy(samplingRateKHz = 48.0)) { null }).isEqualTo("48")
    }

    @Test fun answersConditionsFromThePlayer() {
        assertThat(playerState("paused", state)).isEqualTo("true")
        assertThat(playerState("repeatone", state)).isEqualTo("true")
        assertThat(playerState("hasprevious", state)).isEqualTo("true")
        assertThat(playerState("hasprevious", state.copy(currentIndex = 0))).isEqualTo("false")
        assertThat(playerState("muted", state.copy(appVolume = 0f))).isEqualTo("true")
        assertThat(playerState("sleeptimer", state)).isEqualTo("true")
        assertThat(playerState("nope", state)).isNull()
    }
}
