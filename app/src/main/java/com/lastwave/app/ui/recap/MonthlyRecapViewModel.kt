package com.lastwave.app.ui.recap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.hilt.navigation.compose.hiltViewModel
import com.lastwave.app.data.recap.RecapRepository
import com.lastwave.app.data.recap.RecapTriggerManager
import com.lastwave.app.data.recap.RecapUiState
import com.lastwave.app.data.recap.RECAP_MIN_QUALIFIED_PLAYS
import com.lastwave.app.ui.recap.util.RecapShareHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@HiltViewModel
class MonthlyRecapViewModel @Inject constructor(
    private val recapRepository: RecapRepository,
    private val triggerManager: RecapTriggerManager,
    private val shareHelper: RecapShareHelper,
) : ViewModel() {
    private val _uiState = MutableStateFlow<RecapUiState>(RecapUiState.Loading)
    val uiState: kotlinx.coroutines.flow.StateFlow<RecapUiState> = _uiState.asStateFlow()
    private val _availableMonths = MutableStateFlow<List<String>>(emptyList())
    val availableMonths: kotlinx.coroutines.flow.StateFlow<List<String>> = _availableMonths.asStateFlow()
    private val _selectedMonth = MutableStateFlow<String?>(null)
    val selectedMonth: kotlinx.coroutines.flow.StateFlow<String?> = _selectedMonth.asStateFlow()
    private val _isExporting = MutableStateFlow(false)
    val isExporting: kotlinx.coroutines.flow.StateFlow<Boolean> = _isExporting.asStateFlow()

    private var loadJob: Job? = null
    private var exportJob: Job? = null

    init {
        viewModelScope.launch {
            try {
                _availableMonths.value = recapRepository.getAvailableRecapMonths()
            } catch (e: Exception) {
                // Keep the month selector empty rather than failing the whole screen.
            }
        }
    }

    fun selectMonth(yearMonth: String) {
        _selectedMonth.value = yearMonth
        loadRecap(yearMonth)
    }

    fun selectLatestCompleted() {
        selectMonth(triggerManager.latestCompletedMonth())
    }

    fun markSelectedMonthViewed() {
        _selectedMonth.value?.let { month ->
            viewModelScope.launch { triggerManager.markViewed(month) }
        }
    }

    private fun loadRecap(yearMonth: String) {
        loadJob?.cancel()
        _uiState.value = RecapUiState.Loading
        loadJob = viewModelScope.launch {
            try {
                val recap = recapRepository.getRecapForMonth(yearMonth)
                _uiState.value = when {
                    recap == null -> RecapUiState.Empty(yearMonth)
                    recap.totalPlays < RECAP_MIN_QUALIFIED_PLAYS -> RecapUiState.Locked
                    else -> RecapUiState.Data(recap)
                }
            } catch (e: Exception) {
                _uiState.value = RecapUiState.Error(e.message ?: "Couldn't load recap")
            }
        }
    }

    fun shareSlide(activityContext: android.content.Context, bitmap: android.graphics.Bitmap, title: String) {
        exportJob?.cancel()
        _isExporting.value = true
        exportJob = viewModelScope.launch {
            try {
                shareHelper.share(activityContext, bitmap, title)
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun saveSlide(bitmap: android.graphics.Bitmap, title: String) {
        exportJob?.cancel()
        _isExporting.value = true
        exportJob = viewModelScope.launch {
            try {
                shareHelper.saveToGallery(bitmap, title)
            } finally {
                _isExporting.value = false
            }
        }
    }
}
