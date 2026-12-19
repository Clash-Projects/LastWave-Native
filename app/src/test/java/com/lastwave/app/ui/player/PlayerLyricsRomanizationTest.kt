package com.lastwave.app.ui.player

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricsTranslation
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerLyricsRomanizationTest {
    private fun sampleLines(transliteration: String? = null) = listOf(
        LyricLine(timeMs = 0L, text = "こんにちは", transliteration = transliteration),
        LyricLine(timeMs = 2000L, text = "世界", transliteration = transliteration),
    )

    private fun createState(
        scope: TestScope,
        romanizer: suspend (String, List<LyricLine>) -> LyricsTranslation.RomanizationResult = { _, _ ->
            LyricsTranslation.RomanizationResult.Unavailable
        },
        toasts: MutableList<String> = mutableListOf(),
    ) = PlayerLyricsUiState(
        scope = scope,
        context = mockk<Context>(relaxed = true),
        romanizer = romanizer,
        showToast = { toasts += it },
    )

    @Test
    fun bindWithoutAlwaysRomanizeLeavesDisplayModeOriginal() = runTest(StandardTestDispatcher()) {
        var calls = 0
        val state = createState(
            scope = this,
            romanizer = { _, _ ->
                calls += 1
                LyricsTranslation.RomanizationResult.Romanized(listOf("konnichiwa", "sekai"), "ja", fromCache = false)
            },
        )

        state.bind("t1", sampleLines(transliteration = "konnichiwa"), "", alwaysRomanize = false)
        advanceUntilIdle()

        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Original)
        assertThat(state.subLines).isNull()
        assertThat(calls).isEqualTo(0)
    }

    @Test
    fun bindWithAlwaysRomanizeUsesEmbeddedTransliterationWithoutNetworkCall() = runTest(StandardTestDispatcher()) {
        var calls = 0
        val state = createState(
            scope = this,
            romanizer = { _, _ ->
                calls += 1
                LyricsTranslation.RomanizationResult.Romanized(listOf("net1", "net2"), "ja", fromCache = false)
            },
        )

        state.bind("t1", sampleLines(transliteration = "embedded"), "", alwaysRomanize = true)
        advanceUntilIdle()

        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Romanized)
        assertThat(state.subLines).containsExactly("embedded", "embedded").inOrder()
        assertThat(calls).isEqualTo(0)
    }

    @Test
    fun bindWithAlwaysRomanizeFetchesRomanizationAndStaysEnabledOnRebind() = runTest(StandardTestDispatcher()) {
        var calls = 0
        val state = createState(
            scope = this,
            romanizer = { _, _ ->
                calls += 1
                LyricsTranslation.RomanizationResult.Romanized(listOf("konnichiwa", "sekai"), "ja", fromCache = false)
            },
        )

        state.bind("t1", sampleLines(), "", alwaysRomanize = true)
        advanceUntilIdle()
        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Romanized)
        assertThat(state.subLines).containsExactly("konnichiwa", "sekai").inOrder()

        // Simulates player minimize/reopen rebinding the same track.
        state.bind("t1", sampleLines(), "", alwaysRomanize = true)
        advanceUntilIdle()
        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Romanized)
        assertThat(state.subLines).containsExactly("konnichiwa", "sekai").inOrder()
        assertThat(calls).isEqualTo(2)
    }

    @Test
    fun bindWithAlwaysRomanizeSilentlyKeepsOriginalWhenAlreadyRomanizedOrUnavailable() = runTest(StandardTestDispatcher()) {
        val toasts = mutableListOf<String>()
        val already = createState(
            scope = this,
            romanizer = { _, _ -> LyricsTranslation.RomanizationResult.AlreadyRomanized },
            toasts = toasts,
        )
        already.bind("t1", listOf(LyricLine(timeMs = 0L, text = "Hello world")), "", alwaysRomanize = true)
        advanceUntilIdle()
        assertThat(already.displayMode).isEqualTo(LyricsDisplayMode.Original)
        assertThat(already.subLines).isNull()
        assertThat(toasts).isEmpty()

        val unavailable = createState(
            scope = this,
            romanizer = { _, _ -> LyricsTranslation.RomanizationResult.Unavailable },
            toasts = toasts,
        )
        unavailable.bind("t2", sampleLines(), "", alwaysRomanize = true)
        advanceUntilIdle()
        assertThat(unavailable.displayMode).isEqualTo(LyricsDisplayMode.Original)
        assertThat(unavailable.subLines).isNull()
        assertThat(toasts).isEmpty()
    }

    @Test
    fun manualToggleOffAppliesToCurrentTrackAndNextTrackReappliesAlwaysRomanize() = runTest(StandardTestDispatcher()) {
        val state = createState(
            scope = this,
            romanizer = { _, _ ->
                LyricsTranslation.RomanizationResult.Romanized(listOf("konnichiwa", "sekai"), "ja", fromCache = false)
            },
        )

        state.bind("t1", sampleLines(), "", alwaysRomanize = true)
        advanceUntilIdle()
        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Romanized)

        state.toggle(LyricsDisplayMode.Romanized)
        advanceUntilIdle()
        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Original)
        assertThat(state.subLines).isNull()

        state.bind("t2", sampleLines(), "", alwaysRomanize = true)
        advanceUntilIdle()
        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Romanized)
        assertThat(state.subLines).containsExactly("konnichiwa", "sekai").inOrder()
    }
}
