package com.lastwave.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer
import com.google.common.truth.Truth.assertThat
import org.junit.Test

@OptIn(UnstableApi::class)
class FfmpegCompatTest {

    @Test
    fun `atmos capability requires genuine platform JOC or FFmpeg E-AC-3 decoder`() {
        assertThat(FfmpegCompat.isAtmosCapable(hasPlatformAtmos = false, ffmpegEac3 = false)).isFalse()
        assertThat(FfmpegCompat.isAtmosCapable(hasPlatformAtmos = true, ffmpegEac3 = false)).isTrue()
        assertThat(FfmpegCompat.isAtmosCapable(hasPlatformAtmos = false, ffmpegEac3 = true)).isTrue()
    }

    @Test
    fun `legacy eac3 and ac3 defer to FFmpeg when no platform Atmos HAL exists`() {
        assertThat(
            FfmpegCompat.shouldUsePlatformSpatialRenderer(
                mime = "audio/eac3",
                hasPlatformAtmos = false,
                ffmpegEac3 = true,
            ),
        ).isFalse()
        assertThat(
            FfmpegCompat.shouldUsePlatformSpatialRenderer(
                mime = "audio/ac3",
                hasPlatformAtmos = false,
                ffmpegEac3 = true,
            ),
        ).isFalse()
    }

    @Test
    fun `genuine spatial mimes use platform renderer and legacy eac3 uses platform when HAL present or FFmpeg absent`() {
        assertThat(
            FfmpegCompat.shouldUsePlatformSpatialRenderer(
                mime = "audio/eac3-joc",
                hasPlatformAtmos = false,
                ffmpegEac3 = true,
            ),
        ).isTrue()
        assertThat(
            FfmpegCompat.shouldUsePlatformSpatialRenderer(
                mime = "audio/eac3",
                hasPlatformAtmos = true,
                ffmpegEac3 = true,
            ),
        ).isTrue()
        assertThat(
            FfmpegCompat.shouldUsePlatformSpatialRenderer(
                mime = "audio/eac3",
                hasPlatformAtmos = false,
                ffmpegEac3 = false,
            ),
        ).isTrue()
        assertThat(
            FfmpegCompat.shouldUsePlatformSpatialRenderer(
                mime = "audio/flac",
                hasPlatformAtmos = true,
                ffmpegEac3 = true,
            ),
        ).isFalse()
    }

    @Test
    fun `audio renderer stays ready across transient sink underruns only while started and decodable`() {
        assertThat(
            FfmpegCompat.isAudioRendererReady(
                sinkHasPendingData = false,
                rendererState = Renderer.STATE_STARTED,
                readyForDecoding = true,
            ),
        ).isTrue()
        assertThat(
            FfmpegCompat.isAudioRendererReady(
                sinkHasPendingData = false,
                rendererState = Renderer.STATE_STARTED,
                readyForDecoding = false,
            ),
        ).isFalse()
        assertThat(
            FfmpegCompat.isAudioRendererReady(
                sinkHasPendingData = false,
                rendererState = Renderer.STATE_ENABLED,
                readyForDecoding = true,
            ),
        ).isFalse()
        assertThat(
            FfmpegCompat.isAudioRendererReady(
                sinkHasPendingData = true,
                rendererState = Renderer.STATE_ENABLED,
                readyForDecoding = false,
            ),
        ).isTrue()
    }
}
