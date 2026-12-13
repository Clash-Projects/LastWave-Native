package com.lastwave.app.data.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remembers that Last.fm rejected an API key.
 *
 * A rejected key does not start working by being asked again, and the app used to
 * keep asking: one exported diagnostics file held 268 Last.fm requests, every one
 * of them a 403, plus 66 stack traces, while the only thing the user saw was a
 * feature that quietly did nothing.
 *
 * The rejected key is remembered by value rather than as a bare flag, so pasting
 * a different key clears the state on its own without anyone having to reset it.
 */
@Singleton
class LastFmKeyHealth @Inject constructor() {

    private val _rejectedKey = MutableStateFlow<String?>(null)

    /**
     * The key Last.fm refused, or null. The value rather than a bare flag: a
     * refused replacement must not relabel the valid key already saved, and
     * removing a key must clear the warning without anything resetting it.
     */
    val rejectedKey: StateFlow<String?> = _rejectedKey.asStateFlow()

    fun isRejected(apiKey: String): Boolean = _rejectedKey.value == apiKey

    fun markRejected(apiKey: String) {
        if (apiKey.isBlank()) return
        _rejectedKey.value = apiKey
    }

    fun clear() {
        _rejectedKey.value = null
    }

    internal companion object {
        /** Shown wherever a rejected key surfaces, so every path says the same thing. */
        const val KEY_REJECTED_MESSAGE =
            "Last.fm rejected this API key. Create a new key at last.fm/api/account/create and paste it in Settings → Integrations."

        /** Last.fm error codes that mean the key itself is the problem. */
        val KEY_ERROR_CODES = setOf(
            4, // Authentication failed
            10, // Invalid API key
            13, // Invalid method signature (the secret does not match the key)
            26, // Suspended API key
        )
    }
}
