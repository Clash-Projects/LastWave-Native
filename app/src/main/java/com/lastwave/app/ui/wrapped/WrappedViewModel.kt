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
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.data.toWrappedStats
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface WrappedUiState {
    @Immutable
    data class Preparing(val stage: WrappedPreparationStage = WrappedPreparationStage.GATHERING) : WrappedUiState

    @Immutable
    data class Ready(
        val stats: WrappedStats,
        val legacyBlurBitmap: ImageBitmap? = null,
    ) : WrappedUiState

    @Immutable
    data class Empty(
        val year: Int,
        val sourceCoverage: List<WrappedSourceCoverage>,
    ) : WrappedUiState

    @Immutable
    data class Error(val message: String) : WrappedUiState
}

@HiltViewModel
class WrappedViewModel @Inject constructor(
    private val wrappedRepository: WrappedRepository,
    private val artworkPreparer: WrappedArtworkPreparer,
) : ViewModel() {

    private val _uiState = MutableStateFlow<WrappedUiState>(WrappedUiState.Preparing())
    val uiState: StateFlow<WrappedUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load(forceRefresh = false)
    }

    fun retry() = load(forceRefresh = true)

    fun refresh() = load(forceRefresh = true)

    fun openDebugPrototype() {
        _uiState.value = WrappedUiState.Ready(
            stats = WrappedMockData.stats.copy(isRealData = false),
            legacyBlurBitmap = null,
        )
    }

    private fun load(forceRefresh: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = WrappedUiState.Preparing(WrappedPreparationStage.GATHERING)
            try {
                val snapshot = wrappedRepository.loadOrBuild(
                    year = WrappedListeningPeriod.DEFAULT_WRAPPED_YEAR,
                    forceRefresh = forceRefresh,
                    onStage = { stage ->
                        _uiState.value = WrappedUiState.Preparing(stage)
                    },
                )
                if (snapshot.isEmpty) {
                    _uiState.value = WrappedUiState.Empty(
                        year = snapshot.period.year,
                        sourceCoverage = snapshot.sourceCoverage,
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
            }
        }
    }
}
