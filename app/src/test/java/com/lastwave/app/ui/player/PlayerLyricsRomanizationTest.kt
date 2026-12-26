package com.lastwave.app.ui.player

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricsTranslation
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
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
        translator: suspend (String, List<LyricLine>, String) -> LyricsTranslation.Result = { _, _, _ ->
            LyricsTranslation.Result.Unavailable
        },
    ) = PlayerLyricsUiState(
        scope = scope,
        context = mockk<Context>(relaxed = true),
        romanizer = romanizer,
        translator = translator,
        showToast = { toasts += it },
    )

    @Test
    fun savedTranslateSwitchTranslatesTheNextSongAndStaysQuietWhenItCannot() = runTest(StandardTestDispatcher()) {
        val toasts = mutableListOf<String>()
        val state = createState(
            scope = this,
            toasts = toasts,
            translator = { track, _, _ ->
                if (track == "t2") LyricsTranslation.Result.Unavailable
                else LyricsTranslation.Result.Translated(listOf("hello", "world"), "ja", fromCache = false)
            },
        )
        for (track in listOf("t1", "t2", "t3")) {
            state.bind(track, sampleLines(), "en")
            state.syncTranslation(true)
            advanceUntilIdle()
            assertThat(state.displayMode.showsTranslation).isEqualTo(track != "t2")
        }
        assertThat(state.secondarySubLines).containsExactly("hello", "world").inOrder()
        assertThat(toasts).isEmpty()

        state.syncTranslation(false)
        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Original)
    }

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

    @Test
    fun lateRomanizationResultDoesNotOverwriteNewerBind() = runTest(StandardTestDispatcher()) {
        val firstGate = CompletableDeferred<Unit>()
        val secondGate = CompletableDeferred<Unit>()
        val state = createState(
            scope = this,
            romanizer = { key, _ ->
                if (key == "t1") {
                    // Simulate an uncooperative call that still returns after cancellation.
                    withContext(NonCancellable) { firstGate.await() }
                    LyricsTranslation.RomanizationResult.Romanized(listOf("stale1", "stale2"), "ja", fromCache = false)
                } else {
                    secondGate.await()
                    LyricsTranslation.RomanizationResult.Romanized(listOf("fresh1", "fresh2"), "ja", fromCache = false)
                }
            },
        )

        state.bind("t1", sampleLines(), "", alwaysRomanize = true)
        testScheduler.runCurrent()
        state.bind("t2", sampleLines(), "", alwaysRomanize = true)
        testScheduler.runCurrent()

        secondGate.complete(Unit)
        advanceUntilIdle()
        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Romanized)
        assertThat(state.subLines).containsExactly("fresh1", "fresh2").inOrder()

        firstGate.complete(Unit)
        advanceUntilIdle()
        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Romanized)
        assertThat(state.subLines).containsExactly("fresh1", "fresh2").inOrder()
    }

    @Test
    fun lateRomanizationResultAfterCancelOrToggleIsIgnored() = runTest(StandardTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        val state = createState(
            scope = this,
            romanizer = { _, _ ->
                withContext(NonCancellable) { gate.await() }
                LyricsTranslation.RomanizationResult.Romanized(listOf("late1", "late2"), "ja", fromCache = false)
            },
        )

        state.bind("t1", sampleLines(), "", alwaysRomanize = true)
        testScheduler.runCurrent()
        // Rebinding without alwaysRomanize cancels the pending load and resets mode to Original.
        state.bind("t1", sampleLines(), "", alwaysRomanize = false)
        testScheduler.runCurrent()

        gate.complete(Unit)
        advanceUntilIdle()
        assertThat(state.displayMode).isEqualTo(LyricsDisplayMode.Original)
        assertThat(state.subLines).isNull()
    }

    @Test
    fun concurrentRomanizeCallsShareSingleInFlightRequest() = runTest(StandardTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        var loaderCalls = 0
        val coalescer = LyricsTranslation.RequestCoalescer<LyricsTranslation.RomanizationResult>(this)

        val first = launch {
            coalescer.run("track-key") {
                loaderCalls += 1
                gate.await()
                LyricsTranslation.RomanizationResult.Romanized(listOf("a", "b"), "ja", fromCache = false)
            }
        }
        val second = async {
            coalescer.run("track-key") {
                loaderCalls += 1
                gate.await()
                LyricsTranslation.RomanizationResult.Romanized(listOf("c", "d"), "ja", fromCache = false)
            }
        }

        testScheduler.runCurrent()
        assertThat(loaderCalls).isEqualTo(1)
        // Cancelling the first waiter must not cancel the shared request for the second.
        first.cancel()
        gate.complete(Unit)
        val result = second.await()
        assertThat(result).isEqualTo(
            LyricsTranslation.RomanizationResult.Romanized(listOf("a", "b"), "ja", fromCache = false),
        )
        assertThat(loaderCalls).isEqualTo(1)

        // After completion, a later call starts cleanly instead of sticking to an old Deferred.
        val after = coalescer.run("track-key") {
            loaderCalls += 1
            LyricsTranslation.RomanizationResult.Romanized(listOf("e", "f"), "ja", fromCache = false)
        }
        assertThat(loaderCalls).isEqualTo(2)
        assertThat(after).isEqualTo(
            LyricsTranslation.RomanizationResult.Romanized(listOf("e", "f"), "ja", fromCache = false),
        )
    }
}
