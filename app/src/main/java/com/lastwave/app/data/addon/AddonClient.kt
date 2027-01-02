package com.lastwave.app.data.addon

import android.util.Log
import com.lastwave.app.data.lossless.NativeSecrets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Client for speaking to an Addon server over HTTP.
 *
 * Implements the standard Addon HTTP protocol:
 *  - /manifest.json
 *  - /search?q=...&quality=...&atmos=...
 *  - /stream/{id}?quality=...&atmos=...
 *
 * One instance per addon is kept by its caller, so the manifest, searches and
 * streams below are shared between prefetch and play instead of asked twice.
 */
class AddonClient(
    rawBaseUrl: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build(),
    private val clientSecret: String? = null,
    private val nativeSecrets: NativeSecrets? = null,
    configuredDisplayName: String = "",
) {
    val baseUrl: String = normalizeBase(rawBaseUrl)
    val displayName: String = configuredDisplayName.trim().ifBlank { "HTTP Addon" }

    /** HTTP status of the last manifest or search answer, shown by the Test button. */
    @Volatile private var lastStatus: Int? = null

    private val manifestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var cachedManifest: Pair<Long, Result<AddonManifest>>? = null
    @Volatile private var manifestCall: Deferred<Result<AddonManifest>>? = null
    private var manifestWaitUntilMs = 0L
    private val searches = SharedCalls<List<AddonTrack>>(SEARCH_TTL_MS)
    private val streams = SharedCalls<AddonStream>(STREAM_TTL_MS)

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    private fun signRequest(urlStr: String, method: String, reqBuilder: Request.Builder) {
        // 1. Try native in-memory signing first (never exposes secret to Java memory or strings)
        val nativeSigned = nativeSecrets?.signAddonRequest(urlStr, method)
        if (nativeSigned != null) {
            reqBuilder.header("X-LW-TS", nativeSigned.first)
            reqBuilder.header("X-LW-Sign", nativeSigned.second)
            return
        }
        Log.d(TAG, "Native addon signing unavailable; using fallback signer")

        // 2. Fallback to explicit caller-provided secret (tests/injection) only
        val secret = clientSecret?.takeIf { it.isNotBlank() } ?: return
        try {
            val uri = java.net.URI(urlStr)
            val path = uri.path ?: "/"
            val tokenMatch = Regex("""/a/([^/]+)""").find(path)
            val token = tokenMatch?.groupValues?.get(1) ?: return
            val ts = (System.currentTimeMillis() / 1000L).toString()
            val message = "$ts\n${method.uppercase()}\n$path\n$token"
            val mac = javax.crypto.Mac.getInstance("HmacSHA256")
            mac.init(javax.crypto.spec.SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            val sign = mac.doFinal(message.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            reqBuilder.header("X-LW-TS", ts)
            reqBuilder.header("X-LW-Sign", sign)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sign addon request (${e.javaClass.simpleName})")
        }
    }

    /**
     * One GET, signed afresh each try. A 429 is waited out once (its Retry-After,
     * capped) because every caller reads a failure as "this addon has nothing".
     */
    private suspend fun send(
        url: String,
        retryBusy: Boolean = true,
        headers: Request.Builder.() -> Unit = {},
    ): AddonHttpResponse {
        suspend fun once(): AddonHttpResponse {
            val reqBuilder = Request.Builder().url(url).get().apply(headers)
            signRequest(url, "GET", reqBuilder)
            return client.newCall(reqBuilder.build()).awaitAddonResponse()
        }
        val first = once()
        if (!retryBusy || first.code != 429) return first
        delay(busyWaitMs(first.retryAfter))
        return once()
    }

    /**
     * Kept for [MANIFEST_TTL_MS], a failure for [MANIFEST_RETRY_MS] so an addon without
     * one is not asked before every search. Fetched off the caller's job, so a wait
     * that timed out still leaves it for the next request.
     */
    suspend fun manifest(): Result<AddonManifest> = freshManifest() ?: manifestCall().await()

    private fun freshManifest(): Result<AddonManifest>? = cachedManifest?.let { (at, result) ->
        val ttl = if (result.isSuccess) MANIFEST_TTL_MS else MANIFEST_RETRY_MS
        result.takeIf { System.currentTimeMillis() - at < ttl }
    }

    private fun manifestCall(): Deferred<Result<AddonManifest>> = synchronized(this) {
        manifestCall?.takeIf { it.isActive } ?: manifestScope.async {
            fetchManifest().also { cachedManifest = System.currentTimeMillis() to it }
        }.also { manifestCall = it }
    }

    /**
     * The manifest for building a request. Only the first [MANIFEST_WAIT_MS] of this
     * client's life are spent waiting for it; after that a slow addon gets the last
     * known one while it refreshes, so the wait never repeats on every request.
     */
    private suspend fun requestManifest(): AddonManifest? {
        freshManifest()?.let { return it.getOrNull() }
        val call = manifestCall()
        val waitMs = synchronized(this) {
            val now = System.currentTimeMillis()
            if (manifestWaitUntilMs == 0L) manifestWaitUntilMs = now + MANIFEST_WAIT_MS
            manifestWaitUntilMs - now
        }
        if (waitMs > 0) withTimeoutOrNull(waitMs) { call.await() }?.let { return it.getOrNull() }
        return cachedManifest?.second?.getOrNull()
    }

    private suspend fun fetchManifest(): Result<AddonManifest> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalArgumentException("Empty addon URL"))
        val url = if (baseUrl.endsWith("/manifest.json")) baseUrl else "$baseUrl/manifest.json"
        try {
            send(url).let { res ->
                lastStatus = res.code
                Log.i("LastWaveAddonHttp", "operation=manifest elapsedMs=${res.elapsedMs} cache=${res.cacheState ?: "UNKNOWN"} timings=${res.timingMs}")
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("Manifest request failed (HTTP ${res.code})"))
                }
                val body = res.body
                val manifest = json.decodeFromString<AddonManifest>(body)
                Result.success(manifest)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * The query every request carries: the addon's declared setting defaults,
     * then our quality in the addon's own words, then atmos. An addon sent a
     * quality word it does not know answers with its own default, often lossy.
     */
    private suspend fun settingsQuery(quality: String, atmos: Boolean): String {
        val declared = requestManifest()?.settings.orEmpty()
        val params = LinkedHashMap<String, String>()
        declared.forEach { setting -> setting.defaultValue?.let { if (setting.key.isNotBlank()) params[setting.key] = it } }
        val options = declared.firstOrNull { it.key == QUALITY_KEY }?.options.orEmpty()
        params[QUALITY_KEY] = if (options.isEmpty()) quality else matchQuality(quality, options) ?: params[QUALITY_KEY] ?: quality
        params[ATMOS_KEY] = if (atmos) "auto" else "none"
        return params.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
    }

    suspend fun probeSearch(): Result<Int> = withContext(Dispatchers.IO) {
        search("test", "lossless", false).map { it.size }
    }

    suspend fun search(
        query: String,
        quality: String,
        atmos: Boolean = false,
        warmTarget: String? = null,
        fresh: Boolean = false,
    ): Result<List<AddonTrack>> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalArgumentException("Empty addon URL"))
        val q = query.trim()
        if (q.isBlank()) return@withContext Result.success(emptyList())

        val url = "$baseUrl/search?q=${encode(q)}&${settingsQuery(quality, atmos)}"
        // Search results can carry expiring stream URLs; recovery from a dead one asks again.
        if (fresh) searches.forget(url)
        searches.get(url) { fetchSearch(url, warmTarget) }
    }

    private suspend fun fetchSearch(url: String, warmTarget: String?): Result<List<AddonTrack>> {
        try {
            send(url) {
                if (!warmTarget.isNullOrBlank()) header("X-LW-Warm-Target", warmTarget)
            }.let { res ->
                lastStatus = res.code
                Log.i("LastWaveAddonHttp", "operation=search elapsedMs=${res.elapsedMs} cache=${res.cacheState ?: "UNKNOWN"} timings=${res.timingMs}")
                if (!res.isSuccessful) {
                    return Result.failure(Exception("Search failed (HTTP ${res.code})"))
                }
                val body = res.body
                val rootElement = runCatching { json.parseToJsonElement(body) }.getOrNull()
                val tracks = when (rootElement) {
                    is JsonArray -> decodeTracks(rootElement)
                    is JsonObject -> {
                        val tracksElement = rootElement["tracks"] ?: rootElement["data"] ?: rootElement["results"] ?: rootElement["items"]
                        if (tracksElement is JsonArray) decodeTracks(tracksElement) else null
                    }
                    else -> null
                } ?: json.decodeFromString<AddonSearchResponse>(body).tracks
                return Result.success(tracks)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Search request failed (${e.javaClass.simpleName})")
            return Result.failure(e)
        }
    }

    /** One malformed entry must not discard every other result. */
    private fun decodeTracks(items: JsonArray): List<AddonTrack> =
        items.mapNotNull { item ->
            runCatching { json.decodeFromJsonElement<AddonTrack>(item) }.getOrNull()
                ?.takeIf { it.id.isNotBlank() && it.title.isNotBlank() }
        }

    /**
     * Asks the addon to prepare (not return) the plan `/stream` would build for
     * this exact id/tier, so the real play request is a cache hit.
     *
     * ## Addon contract (optional route — for addon developers)
     *
     * `GET {base}/prewarm/{id}?quality={atmos|hi_res|lossless|high|low}&atmos={auto|none}`
     *
     * - `{id}` and the query use exactly the values the app will later send to
     *   `GET {base}/stream/{id}`; the app picks them with the same matcher it
     *   plays with, so implementers should prepare *that* id/tier, not their own
     *   top search hit.
     * - Signed like `/stream` (`X-LW-TS` / `X-LW-Sign`) when client auth is on.
     * - Must return immediately and do the work in the background:
     *   `202 {"state":"started"|"duplicate"}` — queued, or already preparing/cached;
     *   `503 {"state":"busy"}` — background capacity full, nothing queued;
     *   `429 {"state":"quota"}` — the token cannot play today, nothing queued;
     *   `400` invalid id, `403` client auth failed, `404` route not supported.
     * - Must be FREE: never consume play quota and never return the plan, key
     *   or media URLs. The later `/stream` call is what charges, and should
     *   join an in-flight preparation (single-flight) or read the cached plan.
     * - Should cap concurrent background preparations (reference addon: 4) and
     *   validate `{id}` before any upstream request.
     *
     * Every failure here is silent: the app treats anything but 202 as "not
     * warmed" and plays normally, so addons without the route lose nothing.
     * Reference implementation: amz-addon `src/addon/routes.ts` (`handlePrewarm`).
     *
     * @return true only when the addon accepted the warm-up (HTTP 202).
     */
    suspend fun prewarm(trackId: String, quality: String, atmos: Boolean): Boolean = withContext(Dispatchers.IO) {
        val cleanId = trackId.trim()
        if (baseUrl.isBlank() || cleanId.isBlank()) return@withContext false
        val url = "$baseUrl/prewarm/$cleanId?${settingsQuery(quality, atmos)}"
        try {
            // A 429 here means "no quota today"; waiting will not change that.
            send(url, retryBusy = false).let { res ->
                Log.i("LastWaveAddonHttp", "operation=prewarm elapsedMs=${res.elapsedMs} status=${res.code}")
                res.code == 202
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    suspend fun stream(
        trackId: String,
        quality: String,
        atmos: Boolean = false,
        isDownload: Boolean = false,
        fresh: Boolean = false,
    ): Result<AddonStream> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalArgumentException("Empty addon URL"))
        val cleanId = trackId.trim()
        if (cleanId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Empty track id"))

        val url = "$baseUrl/stream/$cleanId?${settingsQuery(quality, atmos)}"
        val useStreamIntent = !isDownload || atmos || quality.equals("atmos", ignoreCase = true)
        val key = "$url|$useStreamIntent"
        // A retry after a dead URL must not be handed the same URL again.
        if (fresh) streams.forget(key)
        streams.get(key) { fetchStream(url, useStreamIntent) }
    }

    private suspend fun fetchStream(url: String, useStreamIntent: Boolean): Result<AddonStream> {
        try {
            send(url) {
                if (useStreamIntent) {
                    header("X-LW-Intent", "stream")
                    header("User-Agent", "LastWave-Player/1.0")
                } else {
                    header("X-LW-Intent", "download")
                    header("User-Agent", "LastWave-Downloader/1.0")
                }
            }.let { res ->
                Log.i("LastWaveAddonHttp", "operation=stream elapsedMs=${res.elapsedMs} cache=${res.cacheState ?: "UNKNOWN"} timings=${res.timingMs}")
                if (!res.isSuccessful) {
                    return Result.failure(Exception("Stream failed (HTTP ${res.code})"))
                }
                val body = res.body
                val rootJson = runCatching { json.parseToJsonElement(body) }.getOrNull()
                val streamElement = (rootJson as? JsonObject)?.let { obj ->
                    obj["stream"] ?: obj["data"] ?: obj
                } ?: rootJson
                val parsed = if (streamElement != null && streamElement != rootJson) {
                    runCatching { json.decodeFromJsonElement<AddonStream>(streamElement) }
                        .getOrElse { json.decodeFromString<AddonStream>(body) }
                } else {
                    json.decodeFromString<AddonStream>(body)
                }
                val fallbackDepth = parsed.bitDepth
                    ?: extractBitDepthFromElement(streamElement)
                    ?: extractBitDepthFromElement(rootJson)
                val fallbackRate = extractSampleRateFromElement(streamElement)
                    ?: extractSampleRateFromElement(rootJson)
                    ?: parsed.sampleRate
                val finalStream = parsed.copy(
                    rawBitDepth = (fallbackDepth ?: parsed.bitDepth)?.let { JsonPrimitive(it) } ?: parsed.rawBitDepth,
                    rawSampleRate = (fallbackRate.takeIf { it > 0.0 } ?: parsed.sampleRate).let { JsonPrimitive(it) },
                )
                return Result.success(finalStream)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Stream request failed (${e.javaClass.simpleName})")
            return Result.failure(e)
        }
    }

    suspend fun health(): AddonHealth = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext AddonHealth.Rejected("Addon URL cannot be empty")
        manifest().fold(
            onSuccess = { m ->
                val name = listOfNotNull(
                    m.displayName.takeIf { it.isNotBlank() },
                    m.version.takeIf { it.isNotBlank() }?.let { "v$it" }
                ).joinToString(" ").ifBlank { null }
                AddonHealth.Ok(listOfNotNull(lastStatus?.let { "HTTP $it" }, name).joinToString(" · ").ifBlank { null })
            },
            onFailure = { err ->
                if (probeSearch().isSuccess) {
                    AddonHealth.Ok("HTTP $lastStatus · search works, no manifest")
                } else {
                    // No status at all means the server never answered (DNS, timeout, TLS).
                    AddonHealth.Unreachable(err.message ?: err.javaClass.simpleName)
                }
            }
        )
    }

    companion object {
        private const val TAG = "AddonClient"
        private const val QUALITY_KEY = "quality"
        private const val ATMOS_KEY = "atmos"
        private const val MANIFEST_TTL_MS = 10 * 60_000L
        private const val MANIFEST_RETRY_MS = 60_000L
        private const val SEARCH_TTL_MS = 10 * 60_000L
        // Short: stream URLs and hybrid plans are signed and expire.
        private const val STREAM_TTL_MS = 2 * 60_000L
        // Total time a client ever waits for its manifest; it keeps loading for later requests.
        private const val MANIFEST_WAIT_MS = 2_000L
        private const val BUSY_WAIT_DEFAULT_MS = 1_000L
        private const val BUSY_WAIT_CAP_MS = 2_000L

        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

        /** How long to wait out a 429: its Retry-After seconds when it sent them, capped. */
        internal fun busyWaitMs(retryAfter: String?): Long =
            retryAfter?.trim()?.toLongOrNull()?.times(1_000)?.coerceIn(0, BUSY_WAIT_CAP_MS) ?: BUSY_WAIT_DEFAULT_MS

        /** Words addons use for each of our tiers. */
        private val QUALITY_WORDS = mapOf(
            "atmos" to listOf("atmos", "dolbyatmos", "spatial"),
            "hi_res" to listOf("hires", "hireslossless", "max", "24bit", "hiresflac"),
            "lossless" to listOf("lossless", "flac", "cd", "16bit"),
            "high" to listOf("high", "320", "320kbps", "mp3320"),
            "low" to listOf("low", "96", "128", "normal", "datasaver"),
        )

        /** Our tiers to try in order when an addon has no word for the one asked. */
        private val QUALITY_FALLBACK = mapOf(
            // Dolby is asked for by its own parameter; the addon's default quality is often AAC.
            "atmos" to listOf("atmos", "hi_res", "lossless"),
            "hi_res" to listOf("hi_res", "lossless"),
            "lossless" to listOf("lossless", "hi_res"),
        )

        /** [quality] in the addon's own words from its [options], or null when none fits. */
        internal fun matchQuality(quality: String, options: List<String>): String? {
            fun norm(value: String) = value.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
            for (tier in QUALITY_FALLBACK[quality] ?: listOf(quality)) {
                val words = QUALITY_WORDS[tier] ?: listOf(norm(tier))
                for (word in words) options.firstOrNull { norm(it) == word }?.let { return it }
            }
            return null
        }

        fun normalizeBase(raw: String): String {
            if (raw.isBlank()) return ""
            // 1. Strip all ASCII whitespace, Unicode invisible / zero-width characters and BOM
            val sanitized = raw
                .replace(Regex("""[\u200B-\u200D\uFEFF\u00A0\u200E\u200F\u0000-\u001F]"""), "")
                .trim()
                .trimEnd('/')

            if (sanitized.isBlank()) return ""

            // 2. Ensure scheme is present (default to https:// if omitted by user)
            val withScheme = if (!sanitized.startsWith("http://", ignoreCase = true) &&
                !sanitized.startsWith("https://", ignoreCase = true)
            ) {
                "https://$sanitized"
            } else {
                sanitized
            }

            // 3. Strip query parameters and hash fragments
            val withoutQuery = withScheme.substringBefore('?').substringBefore('#').trimEnd('/')

            // 4. Strip known trailing endpoints (e.g. /manifest.json, /manifest, /search, /stream)
            val knownSuffixes = listOf(
                "/manifest.json",
                "/manifest",
                "/search",
                "/stream",
            )
            var cleanUrl = withoutQuery
            for (suffix in knownSuffixes) {
                if (cleanUrl.endsWith(suffix, ignoreCase = true)) {
                    cleanUrl = cleanUrl.substring(0, cleanUrl.length - suffix.length).trimEnd('/')
                    break
                }
            }

            return cleanUrl
        }
    }
}

/**
 * Shares one in-flight request between callers and keeps a success for [ttlMs].
 * The first caller runs it in its own coroutine, so cancelling that caller still
 * cancels the HTTP call; anyone waiting on it then makes its own.
 */
internal class SharedCalls<T>(private val ttlMs: Long) {
    private class Entry<T> {
        val result = CompletableDeferred<Result<T>>()
        @Volatile var doneAtMs = 0L
    }

    private val entries = ConcurrentHashMap<String, Entry<T>>()

    private fun Entry<T>.expired(now: Long) = doneAtMs != 0L && now - doneAtMs >= ttlMs

    fun forget(key: String) {
        entries.remove(key)
    }

    suspend fun get(key: String, fetch: suspend () -> Result<T>): Result<T> {
        while (true) {
            val now = System.currentTimeMillis()
            val mine = Entry<T>()
            val held = entries.putIfAbsent(key, mine)
            if (held != null) {
                if (held.expired(now)) {
                    entries.remove(key, held)
                    continue
                }
                try {
                    return held.result.await()
                } catch (e: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    continue // the caller running it was cancelled, not us
                }
            }
            entries.entries.removeIf { it.value.expired(now) }
            try {
                val result = fetch()
                if (result.isSuccess) mine.doneAtMs = System.currentTimeMillis() else entries.remove(key, mine)
                mine.result.complete(result)
                return result
            } catch (e: Throwable) {
                entries.remove(key, mine)
                mine.result.completeExceptionally(e)
                throw e
            }
        }
    }
}
