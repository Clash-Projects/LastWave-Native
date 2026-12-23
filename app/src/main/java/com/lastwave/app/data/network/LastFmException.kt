package com.lastwave.app.data.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.ResponseBody
import retrofit2.Response

/** Thrown for any Last.fm API-level error (HTTP-200-with-error-body,
 *  network failure, or malformed response). [message] is already the
 *  user-friendly string — show it directly. */
class LastFmException(message: String, val code: Int? = null) : Exception(message)

/** Port of _lfmFriendlyError() in app.js — see last.fm/api/errorcodes. */
object LastFmErrors {
    private val MESSAGES = mapOf(
        2 to "Invalid service — please contact support.",
        3 to "Invalid method — please update the app.",
        4 to "Authentication failed — your API key or secret may be wrong. Double-check them in Settings.",
        5 to "Invalid format specified.",
        6 to "Invalid parameters — one or more required fields are missing.",
        7 to "Invalid resource.",
        8 to "Operation failed — try again in a moment.",
        9 to "Invalid session key — please sign in again.",
        10 to "Invalid API key — paste your key from last.fm/api/accounts exactly.",
        11 to "Service temporarily offline — try again later.",
        13 to "Invalid API signature — make sure your API secret is pasted correctly with no extra spaces.",
        14 to "Unauthorized token — please authorize the app in the browser first.",
        15 to "This token has expired — please sign in again.",
        16 to "Service temporarily unavailable — try again in a few seconds.",
        17 to "This Last.fm profile is private or is not sharing its listening history.",
        26 to "Suspended API key — contact Last.fm support.",
        29 to "Rate limit exceeded — please wait a moment then try again.",
    )

    fun friendlyMessage(code: Int?, rawMessage: String?): String =
        code?.let { MESSAGES[it] } ?: rawMessage?.takeIf { it.isNotBlank() } ?: "Auth error (code ${code ?: "unknown"})"
}

private val lastFmResponseJson = Json { ignoreUnknownKeys = true }

/**
 * Returns the Last.fm JSON payload from [this] response, or throws [LastFmException].
 *
 * Retrofit leaves body() null on non-2xx responses and puts Last.fm's error payload
 * (`{"error": 17, "message": "..."}`) in errorBody(), so both must be read. A Last.fm
 * error object becomes a friendly [LastFmException] carrying its code; any other
 * non-2xx response falls back to the HTTP status, a blank 2xx body says it was empty,
 * and a 2xx body that is not a JSON object is rejected as unexpected (so a malformed
 * write response can never be reported as success).
 */
fun Response<ResponseBody>.lastFmBodyOrThrow(): String {
    val payload = (if (isSuccessful) body() else errorBody())?.use { it.string() }.orEmpty()
    val parsed = payload.takeIf { it.isNotBlank() }
        ?.let { text -> runCatching { lastFmResponseJson.parseToJsonElement(text).jsonObject }.getOrNull() }
    if (parsed?.containsKey("error") == true) {
        val errorCode = (parsed["error"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        val rawMessage = (parsed["message"] as? JsonPrimitive)?.contentOrNull
        throw LastFmException(LastFmErrors.friendlyMessage(errorCode, rawMessage), errorCode)
    }
    if (!isSuccessful) throw LastFmException("Last.fm HTTP ${code()}")
    if (payload.isBlank()) throw LastFmException("Empty response from Last.fm")
    if (parsed == null) throw LastFmException("Last.fm returned an unexpected response")
    return payload
}
