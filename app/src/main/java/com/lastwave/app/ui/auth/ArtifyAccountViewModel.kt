package com.lastwave.app.ui.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.auth.ArtifyAuthApi
import com.lastwave.app.data.auth.ArtifyAuthCallbackCoordinator
import com.lastwave.app.data.auth.ArtifySessionStore
import com.lastwave.app.data.local.SessionPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

data class ArtifyAccountUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val needsVerification: Boolean = false,
    val signedIn: Boolean = false,
)

@HiltViewModel
class ArtifyAccountViewModel @Inject constructor(
    private val api: ArtifyAuthApi,
    private val sessionStore: ArtifySessionStore,
    private val callback: ArtifyAuthCallbackCoordinator,
    private val sessionPreferences: SessionPreferences,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(ArtifyAccountUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            callback.pendingCode.collect { code ->
                if (code.isNullOrBlank()) return@collect
                callback.consume(code)
                runCatching { api.discordExchange(code) }
                    .onSuccess { completeLogin(it) }
                    .onFailure { showError(it) }
            }
        }
    }

    fun register(email: String, password: String) = runRequest {
        api.emailRegister(email.trim(), password)
        _state.value = ArtifyAccountUiState(
            message = "Verification code sent. Check your email. The code expires in 10 minutes.",
            needsVerification = true,
        )
    }

    fun verify(email: String, code: String) = runRequest {
        val result = api.emailVerify(email.trim(), code.trim())
        completeLogin(result)
    }

    fun login(email: String, password: String) = runRequest {
        val result = api.emailLogin(email.trim(), password)
        completeLogin(result)
    }

    fun beginDiscordLogin() = runRequest {
        val result = api.discordStart()
        val url = result.optString("authorization_url")
        check(url.startsWith("https://discord.com/oauth2/authorize")) { "Discord sign-in link was not returned." }
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        _state.value = ArtifyAccountUiState(message = "Finish signing in with Discord in your browser.")
    }

    fun dismissMessage() {
        _state.value = _state.value.copy(message = null)
    }

    private fun runRequest(block: suspend () -> Unit) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, message = null)
            try {
                block()
            } catch (error: Throwable) {
                _state.value = ArtifyAccountUiState(message = error.message ?: "Something went wrong.")
            } finally {
                if (!_state.value.signedIn) _state.value = _state.value.copy(busy = false)
            }
        }
    }

    private suspend fun completeLogin(payload: JSONObject) {
        val token = payload.optString("token")
        val user = payload.optJSONObject("user") ?: JSONObject()
        check(token.isNotBlank()) { "The server did not return a sign-in token." }
        sessionStore.save(token, user.optString("email"), user.optString("display_name"))
        // Existing onboarding gate accepts an account-backed session as an onboarded state.
        sessionPreferences.enterGuestMode()
        _state.value = ArtifyAccountUiState(signedIn = true, message = "Signed in successfully.")
    }

    private fun showError(error: Throwable) {
        _state.value = ArtifyAccountUiState(message = error.message ?: "Discord sign-in failed.")
    }
}
