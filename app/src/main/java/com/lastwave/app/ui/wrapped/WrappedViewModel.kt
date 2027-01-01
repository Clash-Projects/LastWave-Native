package com.lastwave.app.ui.wrapped

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.wrapped.WrappedArtworkPreparer
import com.lastwave.app.data.wrapped.WrappedListeningPeriod
import com.lastwave.app.data.wrapped.WrappedPreparationStage
import com.lastwave.app.data.wrapped.WrappedRepository
import com.lastwave.app.data.wrapped.WrappedSourceCoverage
import com.lastwave.app.playback.WrappedSoundtrack
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.data.toWrappedStats
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import javax.inject.Provider
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object WrappedPreparationMessages {
    const val MIN_DISPLAY_INTERVAL_MS = 3_200L

    val primarySequence: List<String> = listOf(
        "Fabricating your 2026 Wrapped.",
        "Unearthing your sonic fingerprints.",
        "Deciphering your rhythm of repetition.",
        "Assembling your musical time capsule.",
        "Putting the finishing notes on 2026.",
    )

    val extendedPool: List<String> = listOf(
        "Excavating the depths of your questionable listening habits.",
        "Apparently, you took the repeat button personally.",
        "Even nostalgia requires a little processing power.",
        "A year's worth of music refuses to summarise itself.",
        "Your soundtrack is receiving the cinematic treatment.",
    )

    fun nextExtendedIndex(previousIndex: Int?, random: Random = Random.Default): Int {
        if (extendedPool.size <= 1) return 0
        val pick = random.nextInt(extendedPool.size)
        return if (pick == previousIndex) (pick + 1) % extendedPool.size else pick
    }
}

sealed interface WrappedUiState {
    @Immutable
    data class Preparing(
        val stage: WrappedPreparationStage = WrappedPreparationStage.GATHERING,
        val message: String = WrappedPreparationMessages.primarySequence.first(),
    ) : WrappedUiState

    @Immutable
    data class Ready(
        val stats: WrappedStats,
        val legacyBlurBitmap: ImageBitmap? = null,
    ) : WrappedUiState

    @Immutable
    data class Empty(
        val year: Int,
        val sourceCoverage: List<WrappedSourceCoverage>,
        val sourceStatusNote: String? = null,
    ) : WrappedUiState

    @Immutable
    data class Error(val message: String) : WrappedUiState
}

@HiltViewModel
class WrappedViewModel @Inject constructor(
    private val wrappedRepository: WrappedRepository,
    private val artworkPreparer: WrappedArtworkPreparer,
    soundtrackProvider: Provider<WrappedSoundtrack>,
) : ViewModel() {
    private val preview = lazy(soundtrackProvider::get)
    val soundtrack: WrappedSoundtrack by preview

    private val _uiState = MutableStateFlow<WrappedUiState>(WrappedUiState.Preparing())
    val uiState: StateFlow<WrappedUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load(forceRefresh = false)
    }

    fun retry() = load(forceRefresh = true)

    fun refresh() = load(forceRefresh = true)

    fun cancel() {
        loadJob?.cancel()
        loadJob = null
        if (preview.isInitialized()) soundtrack.close()
    }

    override fun onCleared() = cancel()

    fun openDebugPrototype() {
        loadJob?.cancel()
        loadJob = null
        _uiState.value = WrappedUiState.Ready(
            stats = WrappedMockData.stats.copy(isRealData = false),
            legacyBlurBitmap = null,
        )
    }

    private fun load(forceRefresh: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = WrappedUiState.Preparing(
                stage = WrappedPreparationStage.GATHERING,
                message = WrappedPreparationMessages.primarySequence.first(),
            )
            // Advance editorial lines at >=3.2s intervals while active; readiness cancels this immediately.
            val messageJob = launch {
                var primaryIndex = 0
                var lastExtendedIndex: Int? = null
                while (true) {
                    delay(WrappedPreparationMessages.MIN_DISPLAY_INTERVAL_MS)
                    val nextMessage = if (primaryIndex + 1 < WrappedPreparationMessages.primarySequence.size) {
                        primaryIndex++
                        WrappedPreparationMessages.primarySequence[primaryIndex]
                    } else {
                        val extIdx = WrappedPreparationMessages.nextExtendedIndex(lastExtendedIndex)
                        lastExtendedIndex = extIdx
                        WrappedPreparationMessages.extendedPool[extIdx]
                    }
                    _uiState.update { current ->
                        if (current is WrappedUiState.Preparing) current.copy(message = nextMessage) else current
                    }
                }
            }
            try {
                val snapshot = wrappedRepository.loadOrBuild(
                    year = WrappedListeningPeriod.DEFAULT_WRAPPED_YEAR,
                    forceRefresh = forceRefresh,
                    onStage = { stage ->
                        _uiState.update { current ->
                            if (current is WrappedUiState.Preparing) current.copy(stage = stage) else current
                        }
                    },
                )
                messageJob.cancel()
                if (snapshot.isEmpty) {
                    _uiState.value = WrappedUiState.Empty(
                        year = snapshot.period.year,
                        sourceCoverage = snapshot.sourceCoverage,
                        sourceStatusNote = snapshot.localLifetimeSummary?.takeIf { it.undatedPlayCount > 0L }?.statusNote,
                    )
                } else {
                    val topArtUrl = snapshot.topTracks.firstOrNull()?.artworkUrl
                    val blurBitmap = artworkPreparer.prepareLegacyBlurBitmap(topArtUrl)
                    _uiState.value = WrappedUiState.Ready(
                        stats = snapshot.toWrappedStats(),
                        legacyBlurBitmap = blurBitmap,
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _uiState.value = WrappedUiState.Error(
                    e.message?.takeIf(String::isNotBlank) ?: "Could not prepare your Wrapped right now.",
                )
            } finally {
                messageJob.cancel()
            }
        }
    }
}
