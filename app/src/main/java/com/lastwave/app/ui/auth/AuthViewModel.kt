package com.lastwave.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.backup.BackupCheck
import com.lastwave.app.data.backup.BackupRepository
import com.lastwave.app.data.backup.RestoreResult
import com.lastwave.app.data.model.AuthState
import com.lastwave.app.data.repository.LastFmAuthCallbackCoordinator
import com.lastwave.app.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Completes Last.fm web authentication from its deep-link callback token. */
sealed interface WebAuthState {
    data object Idle : WebAuthState
    data class AwaitingApproval(val authUrl: String) : WebAuthState
    data object CompletingSignIn : WebAuthState
    data object RestoringBackup : WebAuthState
    data class Error(val message: String) : WebAuthState
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val authCallback: LastFmAuthCallbackCoordinator,
    private val backupRepository: BackupRepository,
    private val sessionPreferences: com.lastwave.app.data.local.SessionPreferences,

    @dagger.hilt.android.qualifiers.ApplicationContext private val localizationContext: android.content.Context,
) : ViewModel() {

    val authState: StateFlow<AuthState> = authRepository.authState

    /**
     * Guest onboarding state. True once the user taps "Continue as Guest";
     * LaunchGate treats it as onboarded (skip Login) exactly like a YouTube
     * Music connection or a Last.fm session.
     */
    val isGuestMode: StateFlow<Boolean> = sessionPreferences.guestMode

    private val _webAuthState = MutableStateFlow<WebAuthState>(WebAuthState.Idle)
    val webAuthState: StateFlow<WebAuthState> = _webAuthState.asStateFlow()

    private var completingToken: String? = null
    private var pendingRestoreContent: String? = null

    init {
        viewModelScope.launch {
            authCallback.pendingToken.collect { token ->
                token ?: return@collect
                completeSignIn(token)
            }
        }
    }

    /** Opens Last.fm's callback-based web authorization flow. */
    fun beginSignIn() {
        pendingRestoreContent = null
        val url = authRepository.authUrl()
        if (url == null) {
            _webAuthState.value = WebAuthState.Error(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_add_your_last_fm_api_key_in_settings_integration_9eb276))
            return
        }
        _webAuthState.value = WebAuthState.AwaitingApproval(url)
    }

    fun signInDirect(username: String) {
        if (username.isBlank()) return
        _webAuthState.value = WebAuthState.CompletingSignIn
        viewModelScope.launch {
            val res = authRepository.signInDirect(username)
            if (res.isSuccess) {
                _webAuthState.value = WebAuthState.Idle
            } else {
                _webAuthState.value = WebAuthState.Error(res.exceptionOrNull()?.message ?: com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_sign_in_failed_108b93))
            }
        }
    }

    fun beginRestoreAndSignIn(content: String) {
        when (backupRepository.checkBackup(content)) {
            is BackupCheck.Valid -> {
                val url = authRepository.authUrl()
                if (url == null) {
                    _webAuthState.value = WebAuthState.Error(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_add_your_last_fm_api_key_in_settings_integration_9eb276))
                    return
                }
                pendingRestoreContent = content
                _webAuthState.value = WebAuthState.AwaitingApproval(url)
            }
            BackupCheck.UnsupportedSchema -> {
                _webAuthState.value = WebAuthState.Error(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_this_backup_was_created_by_a_newer_lastwave_vers_06a6c7))
            }
            BackupCheck.Invalid -> {
                _webAuthState.value = WebAuthState.Error(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_that_file_is_not_a_valid_lastwave_backup_55e9a8))
            }
        }
    }

    /**
     * Onboarding restore path for the YouTube Music-first flow: restores the
     * backup immediately without requiring Last.fm web auth. The LaunchGate
     * then routes based on whatever session the backup itself contained
     * (YouTube cookies, Last.fm session, or guest flag).
     */
    fun restoreBackupOnly(content: String) {
        when (backupRepository.checkBackup(content)) {
            BackupCheck.UnsupportedSchema -> {
                _webAuthState.value = WebAuthState.Error(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_this_backup_was_created_by_a_newer_lastwave_vers_06a6c7))
                return
            }
            BackupCheck.Invalid -> {
                _webAuthState.value = WebAuthState.Error(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_that_file_is_not_a_valid_lastwave_backup_55e9a8))
                return
            }
            is BackupCheck.Valid -> Unit
        }
        _webAuthState.value = WebAuthState.RestoringBackup
        viewModelScope.launch {
            _webAuthState.value = when (
                val restoreResult = backupRepository.restore(
                    content = content,
                    preserveSignedInSession = false,
                )
            ) {
                is RestoreResult.Success -> WebAuthState.Idle
                RestoreResult.UnsupportedSchema -> WebAuthState.Error(
                    com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_this_backup_was_created_by_a_newer_lastwave_vers_06a6c7),
                )
                RestoreResult.InvalidFile -> WebAuthState.Error(
                    com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_that_file_is_not_a_valid_lastwave_backup_55e9a8),
                )
                is RestoreResult.Failed -> WebAuthState.Error(restoreResult.message)
            }
        }
    }

    /** Lifecycle fallback; the deep link is normally observed in [init]. */
    fun onReturnedFromBrowser() {
        authCallback.pendingToken.value?.let { token ->
            completeSignIn(token)
        }
    }

    private fun completeSignIn(token: String) {
        authCallback.consume(token)
        if (completingToken != null || authState.value is AuthState.SignedIn) return
        completingToken = token
        _webAuthState.value = WebAuthState.CompletingSignIn
        viewModelScope.launch {
            val signInResult = authRepository.completeWebAuth(token)
            if (signInResult.isSuccess) {
                val backup = pendingRestoreContent
                if (backup == null) {
                    _webAuthState.value = WebAuthState.Idle
                } else {
                    _webAuthState.value = WebAuthState.RestoringBackup
                    _webAuthState.value = when (
                        val restoreResult = backupRepository.restore(
                            content = backup,
                            preserveSignedInSession = true,
                        )
                    ) {
                        is RestoreResult.Success -> WebAuthState.Idle
                        RestoreResult.UnsupportedSchema -> WebAuthState.Error(
                            com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_this_backup_was_created_by_a_newer_lastwave_vers_06a6c7),
                        )
                        RestoreResult.InvalidFile -> WebAuthState.Error(
                            com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_that_file_is_not_a_valid_lastwave_backup_55e9a8),
                        )
                        is RestoreResult.Failed -> WebAuthState.Error(restoreResult.message)
                    }
                    pendingRestoreContent = null
                }
            } else {
                _webAuthState.value = WebAuthState.Error(
                    signInResult.exceptionOrNull()?.message ?: com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.ui_could_not_complete_last_fm_sign_in_3402e0),
                )
            }
            completingToken = null
        }
    }

    fun cancelSignIn() {
        pendingRestoreContent = null
        _webAuthState.value = WebAuthState.Idle
    }

    fun signOut() {
        viewModelScope.launch { authRepository.signOut() }
    }

    /**
     * Account-free onboarding: persist guest mode so the next cold start
     * skips Login entirely. Any later YouTube Music connect or Last.fm
     * sign-in clears it (see SessionPreferences.saveSession/setSignedIn and
     * YouTubeLoginViewModel).
     */
    fun continueAsGuest() {
        viewModelScope.launch {
            runCatching { sessionPreferences.enterGuestMode() }
        }
    }

    fun exitGuestMode() {
        viewModelScope.launch {
            runCatching { sessionPreferences.exitGuestMode() }
        }
    }

    fun dismissError() {
        pendingRestoreContent = null
        authRepository.clearError()
        _webAuthState.value = WebAuthState.Idle
    }
}
