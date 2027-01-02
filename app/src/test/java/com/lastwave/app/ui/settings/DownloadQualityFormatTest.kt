package com.lastwave.app.ui.settings

import android.app.Application
import android.content.res.Configuration
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.R
import com.lastwave.app.data.download.resolveDownloadCandidate
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeAudioStream
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class, qualifiers = "en")
class DownloadQualityFormatTest {
    private val context: Application get() = RuntimeEnvironment.getApplication()

    @Test fun standardFallbackToOpusDoesNotPromiseMp3InTheSummary() = runTest {
        assertThat(LosslessMusicApi.getQualityAttemptOrder(LosslessMusicApi.QUALITY_MP3_320))
            .containsExactly(LosslessMusicApi.QUALITY_MP3_320, LosslessMusicApi.QUALITY_DATA_SAVER)
            .inOrder()
        val api = mockk<InnerTubeMusicApi>()
        every { api.peekCachedStream("song") } returns null
        coEvery { api.resolveAudioStream("song") } returns stream("audio/webm", "opus")

        val fallback = api.resolveDownloadCandidate("song", emptySet()) { 1_000 }

        assertThat(fallback.codec).isEqualTo("opus")
        assertThat(context.getString(R.string.set_standard_320_kbps_mp3)).doesNotContain("MP3")
    }

    @Test fun downloadNoteExplainsSourceFormatsAndNoConversion() {
        val note = context.getString(R.string.set_download_quality_fallback_sub)
        assertThat(note).contains("Opus")
        assertThat(note).contains(".opus")
        assertThat(note).contains(".m4a")
        assertThat(note).contains("not convert")
    }

    @Test fun standardPickerDescriptionDefersTheFormatToTheSource() {
        val description = context.getString(R.string.settings_download_quality_standard_sub)
        assertThat(description).contains("Up to 320 kbps")
        assertThat(description).contains("depends on the source")
        assertThat(description).doesNotContain("MP3")
    }

    @Test fun translatedSummariesUseTheStandardTierWithoutAMp3Promise() {
        for (tag in listOf("en", "es", "hi", "zh-CN", "ar")) {
            val configuration = Configuration(context.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(tag))
            }
            val localized = context.createConfigurationContext(configuration)
            assertThat(localized.getString(R.string.set_standard_320_kbps_mp3))
                .isEqualTo(localized.getString(R.string.menu_quality_standard))
            assertThat(localized.getString(R.string.set_download_quality_fallback_sub)).contains(".opus")
        }
    }

    @Test fun aacFallbackRemainsAacWhenOpusIsUnavailable() = runTest {
        val api = mockk<InnerTubeMusicApi>()
        every { api.peekCachedStream("song") } returns null
        coEvery { api.resolveAudioStream("song") } returns stream("audio/mp4", "mp4a.40.2")
        coEvery { api.resolveDownloadStream("song") } throws IOException("Opus unavailable")

        val fallback = api.resolveDownloadCandidate("song", emptySet()) { 1_000 }

        assertThat(fallback.mimeType).isEqualTo("audio/mp4")
        assertThat(fallback.codec).isEqualTo("mp4a.40.2")
    }

    private fun stream(mimeType: String, codec: String) = YouTubeAudioStream(
        videoId = "song",
        url = "https://example.test/audio",
        itag = null,
        mimeType = mimeType,
        codec = codec,
        bitrate = 128_000,
        sampleRateHz = 48_000,
        durationMs = 180_000,
        contentLength = 3_000_000,
        isAdaptive = true,
        clientProfile = "TEST",
        authScope = "anonymous",
    )
}
