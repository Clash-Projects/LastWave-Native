package com.lastwave.app.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/** Focus gain is independent of the continuously updated AutoMix/crossfade and user gains. */
@UnstableApi
internal class FocusAudioSink(
    private val sink: AudioSink,
    private val focusGain: () -> Float,
) : ForwardingAudioSink(sink) {
    private var volume = 1f
    private var appliedVolume = Float.NaN
    private var appliedFocus = Float.NaN

    override fun setVolume(volume: Float) {
        this.volume = volume
        syncVolume()
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        syncVolume()
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    private fun syncVolume() {
        val focus = focusGain()
        if (volume == appliedVolume && focus == appliedFocus) return
        if (sink is NativeProcessingAudioSink) {
            sink.setFocusVolume(volume, focus)
        } else {
            super.setVolume(volume * focus)
        }
        appliedVolume = volume
        appliedFocus = focus
    }
}
