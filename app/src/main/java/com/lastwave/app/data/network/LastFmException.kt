package com.lastwave.app.data.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.ResponseBody
import retrofit2.Response

/** Thrown for any Last.fm API-level error (HTTP-200-with-error-body,
 *  HTTP 4xx/5xx error body, network failure, or malformed response).
 *  [message] is already the user-friendly string — show it directly. */
class LastFmException(message: String, val code: Int? = null) : Exception(message)

private val defaultLastFmJson = Json { ignoreUnknownKeys = true }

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
        17 to "This Last.fm profile is private (login required).",
        26 to "Suspended API key — contact Last.fm support.",
        29 to "Rate limit exceeded — please wait a moment then try again.",
    )

    fun friendlyMessage(code: Int?, rawMessage: String?): String =
        code?.let { MESSAGES[it] }
            ?: rawMessage?.takeIf { it.isNotBlank() }
            ?: "Auth error (code ${code ?: "unknown"})"

    fun parseError(body: String?, json: Json = defaultLastFmJson): LastFmException? {
        if (body.isNullOrBlank()) return null
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val errorElement = root["error"] ?: return null
        if (errorElement is JsonNull) return null
        val errorPrimitive = errorElement as? JsonPrimitive
        val code = errorPrimitive?.intOrNull ?: errorPrimitive?.contentOrNull?.toIntOrNull()
        val rawMessage = (root["message"] as? JsonPrimitive)?.contentOrNull
        if (code == null && rawMessage.isNullOrBlank()) return null
        return LastFmException(friendlyMessage(code, rawMessage), code)
    }
}

fun Response<ResponseBody>.readLastFmBody(json: Json = defaultLastFmJson): Result<String> {
    val rawBody = (body() ?: errorBody())?.use { it.string() }
    if (!isSuccessful) {
        return Result.failure(
            LastFmErrors.parseError(rawBody, json)
                ?: LastFmException("Last.fm HTTP ${code()}"),
        )
    }
    if (rawBody.isNullOrBlank()) {
        return Result.failure(LastFmException("Empty response from Last.fm"))
    }
    LastFmErrors.parseError(rawBody, json)?.let { return Result.failure(it) }
    return Result.success(rawBody)
}
