package com.lastwave.app.ui.wrapped

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.repository.LocalListeningSummary
import com.lastwave.app.data.wrapped.DurationProvenance
import com.lastwave.app.data.wrapped.CanonicalWrappedEvent
import com.lastwave.app.data.wrapped.SourceCompleteness
import com.lastwave.app.data.wrapped.WrappedArtworkPreparer
import com.lastwave.app.data.wrapped.WrappedGenreResult
import com.lastwave.app.data.wrapped.WrappedListeningAggregator
import com.lastwave.app.data.wrapped.WrappedListeningPeriod
import com.lastwave.app.data.wrapped.WrappedRepository
import com.lastwave.app.data.wrapped.WrappedSnapshot
import com.lastwave.app.data.wrapped.WrappedSourceCoverage
import com.lastwave.app.data.wrapped.WrappedSourceId
import io.mockk.coEvery
import io.mockk.mockk
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WrappedViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun delayedPreparationEmitsExactPrimaryOrderThenNonRepeatingExtendedMessages() = runTest {
        val gate = CompletableDeferred<WrappedSnapshot>()
        val repo = mockk<WrappedRepository>()
        coEvery { repo.loadOrBuild(any(), any(), any()) } coAnswers { gate.await() }
        val artPrep = mockk<WrappedArtworkPreparer>()
        coEvery { artPrep.prepareLegacyBlurBitmap(any()) } returns null

        val vm = WrappedViewModel(repo, artPrep, mockk())
        runCurrent()

        val observed = mutableListOf((vm.uiState.value as WrappedUiState.Preparing).message)
        assertThat(observed.first()).isEqualTo("Fabricating your 2026 Wrapped.")

        // Advance through remaining 4 primary messages (3,200 ms each) + 4 extended messages
        repeat(8) {
            advanceTimeBy(WrappedPreparationMessages.MIN_DISPLAY_INTERVAL_MS + 1L)
            runCurrent()
            observed += (vm.uiState.value as WrappedUiState.Preparing).message
        }

        assertThat(observed.take(5)).containsExactly(
            "Fabricating your 2026 Wrapped.",
            "Unearthing your sonic fingerprints.",
            "Deciphering your rhythm of repetition.",
            "Assembling your musical time capsule.",
            "Putting the finishing notes on 2026.",
        ).inOrder()

        val extended = observed.drop(5)
        assertThat(extended).hasSize(4)
        assertThat(extended.all { it in WrappedPreparationMessages.extendedPool }).isTrue()
        for (i in 1 until extended.size) {
            assertThat(extended[i]).isNotEqualTo(extended[i - 1])
        }

        gate.complete(sampleSnapshot())
        runCurrent()
        assertThat(vm.uiState.value).isInstanceOf(WrappedUiState.Ready::class.java)
    }

    @Test
    fun quickCachedSnapshotSkipsMessageRotationAndReadiesImmediately() = runTest {
        val repo = mockk<WrappedRepository>()
        coEvery { repo.loadOrBuild(any(), any(), any()) } returns sampleSnapshot()
        val artPrep = mockk<WrappedArtworkPreparer>()
        coEvery { artPrep.prepareLegacyBlurBitmap(any()) } returns null

        val vm = WrappedViewModel(repo, artPrep, mockk())
        runCurrent()

        assertThat(vm.uiState.value).isInstanceOf(WrappedUiState.Ready::class.java)
    }

    @Test
    fun fullyDatedHistoryHasNoLifetimeNote() = runTest {
        val repo = mockk<WrappedRepository>()
        coEvery { repo.loadOrBuild(any(), any(), any()) } returns sampleSnapshot().copy(
            localLifetimeSummary = LocalListeningSummary(1L, 1L, 0L),
        )
        val artPrep = mockk<WrappedArtworkPreparer>()
        coEvery { artPrep.prepareLegacyBlurBitmap(any()) } returns null
        val vm = WrappedViewModel(repo, artPrep, mockk())
        runCurrent()

        assertThat((vm.uiState.value as WrappedUiState.Ready).stats.sourceStatusNote).isNull()
    }

    @Test
    fun emptyYearWithFullyDatedLifetimeHistoryHasNoLifetimeNote() = runTest {
        val repo = mockk<WrappedRepository>()
        coEvery { repo.loadOrBuild(any(), any(), any()) } returns sampleSnapshot().copy(
            totalQualifyingPlays = 0,
            localLifetimeSummary = LocalListeningSummary(25L, 1L, 0L),
        )
        val vm = WrappedViewModel(repo, mockk(), mockk())
        runCurrent()

        assertThat((vm.uiState.value as WrappedUiState.Empty).sourceStatusNote).isNull()
    }

    @Test
    fun emptyYearStillExplainsUndatedLifetimePlays() = runTest {
        val repo = mockk<WrappedRepository>()
        coEvery { repo.loadOrBuild(any(), any(), any()) } returns sampleSnapshot().copy(
            totalQualifyingPlays = 0,
            localLifetimeSummary = LocalListeningSummary(25L, 1L, 25L),
        )
        val vm = WrappedViewModel(repo, mockk(), mockk())
        runCurrent()

        val state = vm.uiState.value as WrappedUiState.Empty
        assertThat(state.sourceStatusNote).contains("All time on this device: 25 plays across 1 track.")
        assertThat(state.sourceStatusNote).contains("25 plays have no playback dates")
    }

    @Test
    fun cancelStopsPreparationAndErrorRetryRecoversCleanly() = runTest {
        val repo = mockk<WrappedRepository>()
        var failNext = true
        coEvery { repo.loadOrBuild(any(), any(), any()) } coAnswers {
            delay(500L)
            if (failNext) error("Network unreachable") else sampleSnapshot()
        }
        val artPrep = mockk<WrappedArtworkPreparer>()
        coEvery { artPrep.prepareLegacyBlurBitmap(any()) } returns null

        val vm = WrappedViewModel(repo, artPrep, mockk())
        runCurrent()
        assertThat(vm.uiState.value).isInstanceOf(WrappedUiState.Preparing::class.java)

        vm.cancel()
        advanceTimeBy(20_000L)
        runCurrent()
        // Cancelled preparation never advances messages or leaks an error state
        assertThat((vm.uiState.value as WrappedUiState.Preparing).message)
            .isEqualTo("Fabricating your 2026 Wrapped.")

        vm.retry()
        advanceTimeBy(600L)
        runCurrent()
        assertThat(vm.uiState.value).isInstanceOf(WrappedUiState.Error::class.java)

        failNext = false
        vm.retry()
        advanceTimeBy(600L)
        runCurrent()
        assertThat(vm.uiState.value).isInstanceOf(WrappedUiState.Ready::class.java)
    }

    private fun sampleSnapshot(): WrappedSnapshot {
        val period = WrappedListeningPeriod.forYear(2026, ZoneId.of("UTC"), 1_780_000_000_000L)
        return WrappedListeningAggregator.aggregate(
            period = period,
            rawCountsBySource = mapOf(WrappedSourceId.LOCAL to 1),
            duplicatesRemoved = 0,
            resolvedEvents = listOf(
                CanonicalWrappedEvent(
                    canonicalEventId = "ev-1",
                    canonicalTrackKey = "song|artist",
                    metadataTrackKey = "song|artist",
                    canonicalArtistKey = "artist",
                    title = "Song",
                    artist = "Artist",
                    primaryArtist = "Artist",
                    album = "",
                    listenedAtMillis = 1_775_000_000_000L,
                    contributingSources = setOf(WrappedSourceId.LOCAL),
                    sourceEventIds = mapOf(WrappedSourceId.LOCAL to listOf("ev-1")),
                    measuredDurationMs = 180_000L,
                    estimatedDurationMs = 0L,
                    trackDurationMs = 180_000L,
                    durationProvenance = DurationProvenance.MEASURED_LOCAL,
                ),
            ),
            sourceCoverage = listOf(WrappedSourceCoverage(WrappedSourceId.LOCAL, SourceCompleteness.COMPLETE, 1)),
            genreResult = WrappedGenreResult("Indie", 1, 1, 1.0),
        )
    }
}
