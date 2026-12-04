package com.lastwave.app.data.auth

import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArtifyAuthCallbackCoordinator @Inject constructor() {
    private val _pendingCode = MutableStateFlow<String?>(null)
    val pendingCode = _pendingCode.asStateFlow()

    fun capture(intent: Intent?) {
        val uri: Uri = intent?.data ?: return
        if (uri.scheme != "artify" || uri.host != "auth-callback") return
        uri.getQueryParameter("code")?.takeIf { it.length in 20..200 }?.let { _pendingCode.value = it }
    }

    fun consume(code: String) {
        if (_pendingCode.value == code) _pendingCode.value = null
    }
}
