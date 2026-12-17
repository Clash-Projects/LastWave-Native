package com.lastwave.app.playback.haptics

import androidx.media3.common.C
import androidx.media3.common.Format
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/**
 * The engine can fail without a symptom: a pulse whose audio sits further ahead
 * than the buffer can explain used to be dropped silently, which on a device that
 * buffers deeply means no vibration at all, with the feature switched on. These
 * tests pin the lead window and the report that now accompanies a drop.
 */
class MusicHapticsAnalyzerTest {

    private class Recorder : HapticPulseListener {
        val leads = mutableListOf<Long>()
        override fun onHapticPulse(
            bassEnergy: Float,
            vocalEnergy: Float,
            isKick: Boolean,
            isSharpTransient: Boolean,
            leadTimeMs: Long,
        ) {
            leads += leadTimeMs
        }
    }

    private val format = Format.Builder()
        .setPcmEncoding(C.ENCODING_PCM_16BIT)
        .setChannelCount(2)
        .setSampleRate(44_100)
        .build()

    /** Half a second of silence, then half a second of a 60 Hz kick, 16-bit stereo. */
    private fun kickBuffer(): ByteBuffer {
        val frames = 44_100
        val buffer = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val value = if (i < frames / 2) 0.0 else 0.85 * sin(2 * PI * 60.0 * (i / 44_100.0))
            val sample = (value * Short.MAX_VALUE).toInt().toShort()
            buffer.putShort(sample)
            buffer.putShort(sample)
        }
        buffer.flip()
        return buffer
    }

    /** Half a second of digital silence: no onset, so nothing may be reported. */
    private fun silentBuffer(): ByteBuffer {
        val frames = 44_100
        val buffer = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) {
            buffer.putShort(0)
            buffer.putShort(0)
        }
        buffer.flip()
        return buffer
    }

    private fun analyzer(
        recorder: Recorder,
        drops: MutableList<String> = mutableListOf(),
    ) = MusicHapticsAnalyzer(recorder).also { tap ->
        tap.isAnalysisActive = true
        tap.dropReporter = { reason, _, _ -> drops += reason }
    }

    @Test
    fun kickWithinTheDefaultCeiling_lands() {
        val recorder = Recorder()

        analyzer(recorder).analyze(
            buffer = kickBuffer(),
            format = format,
            presentationTimeUs = 3_000_000L,
            positionUs = { 0L },
            playbackSpeed = { 1f },
        )

        assertThat(recorder.leads).isNotEmpty()
        assertThat(recorder.leads.first()).isGreaterThan(2_000L)
    }

    @Test
    fun kickBeyondTheDefaultCeiling_isDroppedAndReported() {
        val recorder = Recorder()
        val drops = mutableListOf<String>()

        analyzer(recorder, drops).analyze(
            buffer = kickBuffer(),
            format = format,
            presentationTimeUs = 7_000_000L,
            positionUs = { 0L },
            playbackSpeed = { 1f },
        )

        assertThat(recorder.leads).isEmpty()
        assertThat(drops).contains("ahead of the audible position")
        // One onset, one report: the rhythm level reads the same clock every 10 ms
        // and used to report a rejection on every window instead.
        assertThat(drops).hasSize(1)
    }

    @Test
    fun sameKick_landsOnceTheSinkReportsABufferThatDeep() {
        val recorder = Recorder()
        val drops = mutableListOf<String>()

        analyzer(recorder, drops).analyze(
            buffer = kickBuffer(),
            format = format,
            presentationTimeUs = 7_000_000L,
            positionUs = { 0L },
            playbackSpeed = { 1f },
            bufferDepthUs = { 8_000_000L },
        )

        assertThat(recorder.leads).isNotEmpty()
        assertThat(drops).isEmpty()
    }

    @Test
    fun sinkWithoutAPositionClock_isReportedNotSwallowed() {
        val recorder = Recorder()
        val drops = mutableListOf<String>()

        analyzer(recorder, drops).analyze(
            buffer = kickBuffer(),
            format = format,
            presentationTimeUs = 3_000_000L,
            // AudioSink.CURRENT_POSITION_NOT_SET: the sink has not started its clock.
            positionUs = { Long.MIN_VALUE },
            playbackSpeed = { 1f },
        )

        assertThat(recorder.leads).isEmpty()
        assertThat(drops).contains("the sink reports no audible position")
    }

    @Test
    fun silence_reportsNothing() {
        val recorder = Recorder()
        val drops = mutableListOf<String>()

        analyzer(recorder, drops).analyze(
            buffer = silentBuffer(),
            format = format,
            presentationTimeUs = 7_000_000L,
            positionUs = { 0L },
            playbackSpeed = { 1f },
        )

        assertThat(recorder.leads).isEmpty()
        assertThat(drops).isEmpty()
    }

    @Test
    fun leadCeiling_followsTheSinkDepth() {
        val tap = analyzer(Recorder())

        // No depth from the sink (exclusive outputs report none): the old fixed window.
        assertThat(tap.leadCeilingMs(C.TIME_UNSET)).isEqualTo(5_000L)
        assertThat(tap.leadCeilingMs(0L)).isEqualTo(5_000L)
        // A shallow buffer never shrinks the window below the default.
        assertThat(tap.leadCeilingMs(1_000_000L)).isEqualTo(5_000L)
        // A 6 s AudioTrack buffer plus the margin is honoured, which is the case
        // that used to drop every pulse.
        assertThat(tap.leadCeilingMs(6_000_000L)).isEqualTo(8_000L)
        // Beyond that a timestamp is bogus rather than deep, so it stays bounded.
        assertThat(tap.leadCeilingMs(60_000_000L)).isEqualTo(20_000L)
    }
}
