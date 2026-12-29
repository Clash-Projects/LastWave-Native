package com.lastwave.app.data.lyrics

import android.app.Application
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class EnhancedLrcRoundTripTest {
    @Test
    fun `a word-timed backing row does not end the lead row early`() {
        val lines = LyricsRepository.parseLrc("[00:02.00]<00:02.00>Go <00:04.00>on\n[00:03.00]<00:03.00>(ooh)\n[00:08.00]Next")

        val lead = lines.first { it.timeMs == 2_000L }
        assertThat(lead.durationMs).isEqualTo(6_000L)
        assertThat(lead.syllables.last().durationMs).isEqualTo(4_000L)
    }

    @Test
    fun `written lyrics read back as word-synced with the backing voice apart`() {
        val written = listOf(
            LyricLine(
                timeMs = 2_000L,
                text = "Go on",
                syllables = listOf(
                    LyricSyllable(timeMs = 2_000L, durationMs = 500L, text = "Go"),
                    LyricSyllable(timeMs = 2_500L, durationMs = 500L, text = "on"),
                    LyricSyllable(timeMs = 3_000L, durationMs = 500L, text = "ooh", isBackground = true),
                ),
            ),
        ).toLrc()

        val parsed = LyricsRepository.parseLrc(written)

        assertThat(parsed.first { it.timeMs == 2_000L }.syllables.map { it.text }).containsExactly("Go", "on").inOrder()
        assertThat(parsed.first { it.timeMs == 3_000L }.syllables.all { it.isBackground }).isTrue()
    }

    @Test
    fun `a positive offset tag shows the lines sooner and a negative one later`() {
        val sooner = LyricsRepository.parseLrc("[offset:+500]\n[00:00.20]Intro\n[00:10.00]Hello")
        val later = LyricsRepository.parseLrc("[offset:-500]\n[00:00.20]Intro\n[00:10.00]Hello")

        assertThat(sooner.map { it.timeMs }).containsExactly(0L, 9_500L).inOrder()
        assertThat(later.map { it.timeMs }).containsExactly(700L, 10_500L).inOrder()
    }

    @Test
    fun `an offset tag moves the words together with their line`() {
        val line = LyricsRepository.parseLrc("[offset:500]\n[00:10.00]<00:10.00>Hello <00:11.00>world\n[00:12.00]Next").first()

        assertThat(line.timeMs).isEqualTo(9_500L)
        assertThat(line.durationMs).isEqualTo(2_000L)
        assertThat(line.syllables.map { it.timeMs }).containsExactly(9_500L, 10_500L).inOrder()
        assertThat(line.syllables.map { it.durationMs }).containsExactly(1_000L, 1_000L).inOrder()
    }
}
