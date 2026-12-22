package com.lastwave.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.ytmusic.YtConnectOutcome
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.data.ytmusic.YtMusicLibraryManager
import com.lastwave.app.data.ytmusic.YtMusicSyncManager
import com.lastwave.app.data.ytmusic.verifyAndConnectYouTubeAccount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class YouTubeLoginUiState(
    val verifying: Boolean = false,
    val connectedName: String? = null,
    val errorMessage: String? = null,
)

@HiltViewModel
class YouTubeLoginViewModel @Inject constructor(
    private val ytAuthManager: YtMusicAuthManager,
    private val innerTube: InnerTubeMusicApi,
    private val syncManager: YtMusicSyncManager,
    private val libraryManager: YtMusicLibraryManager,
    private val tasteProfileProvider: TasteProfileProvider,
    private val feedRepository: FeedRepository,
    private val sessionPreferences: SessionPreferences,
    private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val _uiState = MutableStateFlow(YouTubeLoginUiState())
    val uiState: StateFlow<YouTubeLoginUiState> = _uiState.asStateFlow()

    /** Connects with pasted cookies (raw header, Netscape cookies.txt, or JSON array). */
    fun attemptCookieConnect(rawText: String) {
        attemptConnect(rawText, fromWebView = false)
    }

    /**
     * Verifies captured cookies against YouTube Music before persisting auth state.
     * Never reports "Connected" with a placeholder name when verification fails.
     */
    fun attemptConnect(rawCookieHeader: String?, fromWebView: Boolean = true) {
        if (_uiState.value.verifying) return
        _uiState.update { it.copy(verifying = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val outcome = verifyAndConnectYouTubeAccount(
                    rawCookieHeader = rawCookieHeader,
                    ytAuthManager = ytAuthManager,
                    innerTube = innerTube,
                    sessionPreferences = sessionPreferences,
                    libraryManager = libraryManager,
                    syncManager = syncManager,
                    tasteProfileProvider = tasteProfileProvider,
                    feedRepository = feedRepository,
                    applicationScope = applicationScope,
                    readFreshCookies = if (fromWebView) YtMusicAuthManager::readYouTubeSessionCookies else null,
                )
                when (outcome) {
                    is YtConnectOutcome.Connected -> {
                        _uiState.update {
                            it.copy(verifying = false, connectedName = outcome.info.accountName)
                        }
                    }
                    is YtConnectOutcome.Failed -> {
                        _uiState.update {
                            it.copy(verifying = false, errorMessage = outcome.failure.message)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: LinkageError) {
                _uiState.update {
                    it.copy(
                        verifying = false,
                        errorMessage = "YouTube Music sign-in isn't supported by this ROM.",
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        verifying = false,
                        errorMessage = "Couldn't verify your YouTube Music session. Please try again.",
                    )
                }
            }
        }
    }

    fun dismissError() = _uiState.update { it.copy(errorMessage = null) }
}
