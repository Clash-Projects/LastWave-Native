package com.lastwave.app.data.network

import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val REQUEST_TIMEOUT_MS = 20_000L

/** Keyed Last.fm reads for the listener's own stats. Never a source of recommendations. */
@Singleton
class LastFmClient @Inject constructor(
    private val api: LastFmApiService,
    private val lastFmKeyHealth: LastFmKeyHealth,
    private val sessionPreferences: SessionPreferences,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val requestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightRequests = ConcurrentHashMap<String, Deferred<JsonObject>>()
    private val lastFmRequestGate = Semaphore(5)

    // Concurrent identical requests share one network call; entries leave when it finishes.
    suspend fun call(params: Map<String, String>): JsonObject {
        val session = sessionPreferences.awaitLoadedSession()
        // No shared key: every caller already guards on key presence (or
        // degrades to YouTube/local), so a blank key here is a hard error
        // rather than a silent anonymous call.
        val apiKey = session.apiKey
        if (apiKey.isBlank()) throw IllegalStateException("Add your Last.fm API key in Settings → Integrations")
        // Last.fm already refused this exact key: asking again only repeats the
        // 403, so say what is wrong once and let the caller degrade.
        if (lastFmKeyHealth.isRejected(apiKey)) {
            throw LastFmException(LastFmKeyHealth.KEY_REJECTED_MESSAGE, 10)
        }
        val requestParams = params + ("api_key" to apiKey) + ("format" to "json")
        // Keep the in-flight key deterministic without retaining the private
        // API key in memory longer than the request itself.
        val requestKey = buildString {
            append(apiKey.hashCode())
            append('|')
            append(
                params.toSortedMap().entries.joinToString("&") {
                    "${it.key.length}:${it.key}=${it.value.length}:${it.value}"
                },
            )
        }
        val deferred = inFlightRequests.computeIfAbsent(requestKey) {
            requestScope.async {
                val response = withTimeout(REQUEST_TIMEOUT_MS) {
                    lastFmRequestGate.withPermit { api.get(requestParams) }
                }
                // Last.fm answers a rejected key with a JSON error body, not just a
                // status code, so the body is read either way: "Last.fm request
                // failed (403)" told nobody which field to fix. Retrofit keeps a
                // failed response's body in errorBody(), so reading only body()
                // left every 403 without a reason and without marking the key.
                val body = (if (response.isSuccessful) response.body() else response.errorBody())?.string()
                val parsed = body?.takeIf { it.isNotBlank() }?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
                val errorCode = (parsed?.get("error") as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
                if (errorCode != null) {
                    if (errorCode in LastFmKeyHealth.KEY_ERROR_CODES || response.code() == 401 || response.code() == 403) {
                        lastFmKeyHealth.markRejected(apiKey)
                    }
                    val rawMessage = (parsed["message"] as? JsonPrimitive)?.contentOrNull
                    throw LastFmException(LastFmErrors.friendlyMessage(errorCode, rawMessage), errorCode)
                }
                if (!response.isSuccessful || parsed == null) {
                    throw IllegalStateException("Last.fm request failed (${response.code()})")
                }
                parsed
            }.also { request ->
                request.invokeOnCompletion { inFlightRequests.remove(requestKey, request) }
            }
        }
        return try {
            deferred.await()
        } finally {
            if (deferred.isCompleted) inFlightRequests.remove(requestKey, deferred)
        }
    }
}
