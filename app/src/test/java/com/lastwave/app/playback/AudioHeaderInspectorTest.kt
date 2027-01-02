package com.lastwave.app.playback

import android.media.MediaFormat
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class AudioHeaderInspectorTest {

    private val context = RuntimeEnvironment.getApplication()

    private fun inspect(name: String, trackMime: String?): LocalAudioInspection {
        val file = File(context.cacheDir, name)
        if (trackMime != null) {
            ShadowMediaExtractor.addTrack(
                DataSource.toDataSource(context, Uri.fromFile(file), null),
                MediaFormat.createAudioFormat(trackMime, 48_000, 2),
                ByteArray(0),
            )
        }
        return AudioHeaderInspector.inspectLocalTrackQuality(context, file.absolutePath, knownBitrate = 2_390)
    }

    @Test
    fun m4aIsLabelledByTheAudioInsideIt() {
        val flac = inspect("flac.m4a", "audio/flac")
        assertThat(flac.badge).isEqualTo("FLAC")
        assertThat(flac.isLossless).isTrue()

        val alac = inspect("alac.m4a", "audio/alac")
        assertThat(alac.badge).isEqualTo("ALAC")
        assertThat(alac.isLossless).isTrue()

        for (mime in listOf("audio/eac3", "audio/eac3-joc", "audio/ac4")) {
            val dolby = inspect("${mime.substringAfter('/')}.m4a", mime)
            assertThat(dolby.badge).isEqualTo("DOLBY ATMOS")
            assertThat(dolby.isLossless).isFalse()
        }
    }

    @Test
    fun realOrUnreadableM4aStaysAac() {
        assertThat(inspect("aac.m4a", "audio/mp4a-latm").badge).isEqualTo("AAC")
        assertThat(inspect("unreadable.m4a", null).badge).isEqualTo("AAC")
    }
}
