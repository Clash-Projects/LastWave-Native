package com.lastwave.app.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/** Focus gain is independent of the continuously updated AutoMix/crossfade and user gains. */
@UnstableApi
internal class FocusAudioSink(
    sink: AudioSink,
    private val focusGain: () -> Float,
) : ForwardingAudioSink(sink) {
    private var volume = 1f
    private var applied = Float.NaN

    override fun setVolume(volume: Float) {
        this.volume = volume
        syncVolume()
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        syncVolume()
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    private fun syncVolume() {
        val gain = volume * focusGain()
        if (gain != applied) {
            super.setVolume(gain)
            applied = gain
        }
    }
}
