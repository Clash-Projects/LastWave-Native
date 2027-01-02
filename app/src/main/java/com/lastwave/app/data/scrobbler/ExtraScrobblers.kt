package com.lastwave.app.data.scrobbler

import android.content.Context
import android.util.Log
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.PendingScrobbleEntity
import com.lastwave.app.data.local.db.insertNewListens
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.scrobbleListen
import com.lastwave.app.data.lyrics.LrclibLyricsApi
import com.lastwave.app.util.ArtistHelper
import com.lastwave.app.data.network.LastFmSigner
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

data class Listen(
    val artist: String,
    val track: String,
    val album: String? = null,
    val startedAtSec: Long = 0L,
    val durationMs: Long = 0L,
) {
    internal val trackKey get() = listOf(artist, track).map { it.trim().lowercase(Locale.ROOT) }
}

internal fun normalizeServer(raw: String, fallback: String): String {
    val value = raw.trim().ifEmpty { fallback }
    val url = (if (value.contains("://")) value else "https://$value").toHttpUrlOrNull()
    require(url != null && url.username.isEmpty() && url.password.isEmpty() &&
        url.query == null && url.fragment == null) { "Enter a valid server address." }
    return url.toString().trimEnd('/')
}

internal fun listenBrainzSourceAccount(account: ScrobblerAccount): String =
    "${normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER)}|${account.user.lowercase(Locale.ROOT)}"

private val json = Json { ignoreUnknownKeys = true }
private val USER_AGENT = "LastWave/${BuildConfig.VERSION_NAME} (https://github.com/Clash-Projects/LastWave-Native)"
private const val TAG = "ExtraScrobblers"

internal object ExtraScrobbleStamp {
    val version = AtomicLong(0L)
}

internal data class ApiResponse(
    val code: Int,
    val body: JsonObject?,
    val retryAfterMs: Long = 0L,
    val element: JsonElement? = body,
    val rateLimitRemaining: Int? = null,
) {
    val successful get() = code in 200..299
}

private suspend fun OkHttpClient.send(request: Request): ApiResponse? = suspendCancellableCoroutine { continuation ->
    val call = newCall(request.newBuilder().header("User-Agent", USER_AGENT).build())
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resume(null)
        }

        override fun onResponse(call: Call, response: Response) {
            val result = try {
                response.use {
                    val text = it.body?.string().orEmpty()
                    val parsed = if (text.isBlank()) null else try {
                        json.parseToJsonElement(text)
                    } catch (_: Exception) {
                        null
                    }
                    val body = parsed as? JsonObject
                    val remaining = it.header("X-RateLimit-Remaining")?.toIntOrNull()
                    val limited = it.code == 429 || remaining == 0
                    val retryAfter = if (limited) {
                        (it.header("X-RateLimit-Reset-In") ?: it.header("Retry-After"))
                            ?.toLongOrNull()?.coerceIn(0L, 86_400L)?.times(1_000L) ?: 0L
                    } else 0L
                    ApiResponse(it.code, body, retryAfter, parsed, remaining)
                }
            } catch (_: IOException) {
                // A body read can fail after headers arrive; resume so callers can retry.
                null
            }
            if (continuation.isActive) continuation.resume(result)
        }
    })
}

private suspend fun <T> serviceResult(fallback: (Exception) -> T, block: suspend () -> T): T = try {
    block()
} catch (error: Exception) {
    currentCoroutineContext().ensureActive()
    fallback(error)
}

enum class SubmitResult {
    /** The server confirmed it. */
    ACCEPTED,
    /** Sending the same data again can never work. */
    REJECTED,
    /** Outage, rate limit, expired token: keep it and try later. */
    RETRY,
}

interface ExtraScrobbler {
    val service: ExtraService
    val defaultServer: String
    /** Most listens the service takes in one [submit]. */
    val batchSize: Int
    suspend fun nowPlaying(listen: Listen, account: ScrobblerAccount): Boolean
    /** All or nothing: the result covers every one of [listens]. */
    suspend fun submit(listens: List<Listen>, account: ScrobblerAccount): SubmitResult
}

@Singleton
class ListenBrainzClient @Inject constructor(
    private val http: OkHttpClient,
    private val prefs: ExtraScrobblerPreferences,
) : ExtraScrobbler {
    override val service = ExtraService.LISTENBRAINZ
    override val defaultServer = DEFAULT_SERVER
    // The API allows 1000. Smaller requests finish on a weak connection and lose less when one fails.
    override val batchSize = 100
    private val writeMutex = Mutex()
    private val mbMutex = Mutex()
    private val readGate = Semaphore(6)
    private val rateLimitUntilMs = AtomicLong(0L)
    private val mbNextCallAtMs = AtomicLong(0L)

    private data class ReadKey(val url: String, val authorization: String?)
    private data class CachedRead(val response: ApiResponse, val expiresAtMs: Long)
    private val readCache = ConcurrentHashMap<ReadKey, CachedRead>()
    private val pendingReads = ConcurrentHashMap<ReadKey, Deferred<ApiResponse?>>()
    private val pendingReadMutex = Mutex()
    private val readScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal suspend fun call(request: Request): ApiResponse? {
        val path = request.url.encodedPath
        val cacheable = request.method == "GET" &&
            "/metadata/" in path
        if (!cacheable) return sendRequest(request)
        val key = ReadKey(request.url.toString(), request.header("Authorization"))
        val now = System.nanoTime() / 1_000_000L
        readCache[key]?.takeIf { it.expiresAtMs > now }?.let { return it.response }
        val pending = pendingReadMutex.withLock {
            readCache[key]?.takeIf { it.expiresAtMs > System.nanoTime() / 1_000_000L }?.let { return it.response }
            pendingReads[key]?.takeUnless { it.isCompleted } ?: readScope.async(start = CoroutineStart.LAZY) {
                withTimeoutOrNull(10_000L) { sendRequest(request) }?.also { response ->
                    if (response.successful) {
                        val finished = System.nanoTime() / 1_000_000L
                        readCache.entries.removeAll { it.value.expiresAtMs <= finished }
                        if (readCache.size >= 200) readCache.keys.firstOrNull()?.let(readCache::remove)
                        readCache[key] = CachedRead(response, finished + 120_000L)
                    }
                }
            }.also { deferred ->
                pendingReads[key] = deferred
                deferred.invokeOnCompletion { pendingReads.remove(key, deferred) }
            }
        }
        return pending.await()
    }

    // Honor explicit server rate limits while letting normal read requests burst concurrently.
    private suspend fun sendRequest(request: Request): ApiResponse? {
        val waitRateLimit = suspend {
            val nowMs = System.nanoTime() / 1_000_000L
            val until = rateLimitUntilMs.get()
            if (until > nowMs) delay(until - nowMs)
        }
        val response = if (request.method.equals("GET", ignoreCase = true) || request.method.equals("HEAD", ignoreCase = true)) {
            readGate.withPermit {
                waitRateLimit()
                var response = http.send(request)
                var attempt = 0
                while (attempt < 2 && (response == null || response.code == 429 || response.code in 500..599)) {
                    val backoff = maxOf(response?.retryAfterMs ?: 0L, 400L shl attempt)
                    if (backoff > 10_000L) break
                    delay(backoff)
                    waitRateLimit()
                    response = http.send(request)
                    attempt++
                }
                response
            }
        } else {
            writeMutex.withLock {
                waitRateLimit()
                http.send(request).also {
                    val cooldown = maxOf(1_000L, it?.retryAfterMs ?: 0L)
                    rateLimitUntilMs.set(System.nanoTime() / 1_000_000L + cooldown)
                }
            }
        }
        if (response != null && (response.retryAfterMs > 0L || (response.rateLimitRemaining != null && response.rateLimitRemaining <= 1))) {
            val backoff = maxOf(response.retryAfterMs, 1_000L)
            val candidate = System.nanoTime() / 1_000_000L + backoff
            while (true) {
                val cur = rateLimitUntilMs.get()
                if (candidate <= cur || rateLimitUntilMs.compareAndSet(cur, candidate)) break
            }
        }
        return response
    }

    suspend fun connect(token: String, server: String): String? = serviceResult(
        { if (it is IllegalArgumentException) "Enter a valid server address and token." else "Could not connect to ListenBrainz." },
    ) {
        val credential = token.trim()
        if (credential.isEmpty()) return@serviceResult "Paste your user token."
        val base = normalizeServer(server, DEFAULT_SERVER)
        val response = call(Request.Builder().url("$base/1/validate-token")
            .header("Authorization", "Token $credential").cacheControl(CacheControl.FORCE_NETWORK).build())
            ?: return@serviceResult "Could not reach $base."
        if (!response.successful || (response.body?.get("valid") as? JsonPrimitive)?.booleanOrNull != true) {
            return@serviceResult "The token was not accepted."
        }
        val username = (response.body?.get("user_name") as? JsonPrimitive)?.contentOrNull?.trim()
        if (username.isNullOrBlank()) return@serviceResult "ListenBrainz did not return a username. Please try again."
        prefs.save(service, ScrobblerAccount(credential, username, server.trim()))
        null
    }

    override suspend fun nowPlaying(listen: Listen, account: ScrobblerAccount) =
        post("playing_now", listOf(listen), account) == SubmitResult.ACCEPTED

    // ListenBrainz ignores a listen it already has (same second, same song), so resending after a lost reply is safe.
    override suspend fun submit(listens: List<Listen>, account: ScrobblerAccount) =
        post(if (listens.size == 1) "single" else "import", listens, account)

    private suspend fun musicBrainzRequest(url: String): ApiResponse? = mbMutex.withLock {
        val nowMs = System.nanoTime() / 1_000_000L
        val nextAllowed = mbNextCallAtMs.get()
        if (nextAllowed > nowMs) delay(nextAllowed - nowMs)
        val resp = http.send(Request.Builder().url(url).build())
        val pause = if (resp?.code == 503 || resp?.code == 429) 1_100L else 280L
        mbNextCallAtMs.set(System.nanoTime() / 1_000_000L + pause)
        resp
    }

    internal data class MusicBrainzRecordingRelease(
        val recordingMbid: String?,
        val title: String,
        val firstReleaseDate: String?,
        val earliestNonCompilationDate: String?,
        val hadNetworkFailure: Boolean = false,
    )

    internal suspend fun lookupListenBrainzRecordingMbid(
        title: String,
        artist: String,
        account: ScrobblerAccount = ScrobblerAccount(),
    ): String? {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) return null
        val base = normalizeServer(account.server, DEFAULT_SERVER).toHttpUrlOrNull() ?: return null
        val url = base.newBuilder()
            .addPathSegments("1/metadata/lookup/")
            .addQueryParameter("recording_name", cleanTitle)
            .addQueryParameter("artist_name", cleanArtist)
            .addQueryParameter("metadata", "true")
            .build()
        val req = Request.Builder().url(url).apply {
            if (account.connected) header("Authorization", "Token ${account.credential}")
        }.build()
        val resp = call(req) ?: return null
        if (!resp.successful) return null
        val body = resp.body ?: return null
        val mbid = (body["recording_mbid"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
            ?: return null
        val matchedName = ((body["metadata"] as? JsonObject)?.get("recording") as? JsonObject)
            ?.get("name")?.let { (it as? JsonPrimitive)?.contentOrNull }
        // Never adopt an MBID if ListenBrainz mapped a remaster/remix/live query onto a different version.
        if (!matchedName.isNullOrBlank() && !LrclibLyricsApi.sameVersion(cleanTitle, matchedName)) {
            return null
        }
        return mbid
    }

    internal suspend fun lookupMusicBrainzRecordingRelease(mbid: String): MusicBrainzRecordingRelease? {
        val clean = mbid.trim()
        if (clean.isBlank()) return null
        val resp = musicBrainzRequest(
            "https://musicbrainz.org/ws/2/recording/$clean?inc=releases+release-groups&fmt=json",
        ) ?: return MusicBrainzRecordingRelease(null, "", null, null, hadNetworkFailure = true)
        if (resp.code == 429 || resp.code >= 500) {
            return MusicBrainzRecordingRelease(null, "", null, null, hadNetworkFailure = true)
        }
        if (!resp.successful) return null
        val body = resp.body ?: return null
        return parseMusicBrainzRecording(body, fallbackMbid = clean)
    }

    internal suspend fun searchMusicBrainzRecordingRelease(
        title: String,
        artist: String,
    ): MusicBrainzRecordingRelease? {
        val cleanTitle = LrclibLyricsApi.cleanTrackTitle(title).replace("\"", "").trim()
        val cleanArtist = ArtistHelper.primaryArtist(artist).ifBlank { artist }.replace("\"", "").trim()
        if (cleanTitle.isBlank() || cleanArtist.isBlank()) return null
        val q = URLEncoder.encode("recording:\"$cleanTitle\" AND artist:\"$cleanArtist\"", StandardCharsets.UTF_8.name())
        val resp = musicBrainzRequest(
            "https://musicbrainz.org/ws/2/recording/?query=$q&limit=5&fmt=json",
        ) ?: return MusicBrainzRecordingRelease(null, "", null, null, hadNetworkFailure = true)
        if (resp.code == 429 || resp.code >= 500) {
            return MusicBrainzRecordingRelease(null, "", null, null, hadNetworkFailure = true)
        }
        if (!resp.successful) return null
        val recordings = (resp.body?.get("recordings") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val matched = recordings.firstOrNull { cand ->
            val score = (cand["score"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
            val candTitle = (cand["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (score < 85 || candTitle.isBlank()) return@firstOrNull false
            if (!LrclibLyricsApi.sameVersion(title, candTitle)) return@firstOrNull false
            val candClean = LrclibLyricsApi.cleanTrackTitle(candTitle)
            val titleMatch = candClean.equals(cleanTitle, ignoreCase = true) ||
                LrclibLyricsApi.isSimilar(candClean, cleanTitle)
            if (!titleMatch) return@firstOrNull false
            val credits = (cand["artist-credit"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            credits.any { c ->
                val cName = (c["name"] as? JsonPrimitive)?.contentOrNull
                    ?: ((c["artist"] as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull.orEmpty()
                cName.equals(cleanArtist, ignoreCase = true) ||
                    ArtistHelper.primaryArtist(cName).equals(cleanArtist, ignoreCase = true) ||
                    cName.contains(cleanArtist, ignoreCase = true)
            }
        } ?: return null
        return parseMusicBrainzRecording(matched, fallbackMbid = null)
    }

    private fun parseMusicBrainzRecording(
        obj: JsonObject,
        fallbackMbid: String?,
    ): MusicBrainzRecordingRelease {
        val mbid = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank) ?: fallbackMbid
        val recTitle = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val firstRelease = (obj["first-release-date"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
        val releases = (obj["releases"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        var earliestDate: String? = null
        for (rel in releases) {
            val rg = rel["release-group"] as? JsonObject
            val secondaryTypes = (rg?.get("secondary-types") as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.ROOT) }
                .orEmpty()
            // Do not let Greatest Hits/compilations override original studio/single dates.
            if ("compilation" in secondaryTypes || "dj-mix" in secondaryTypes) continue
            val candDate = (rg?.get("first-release-date") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf(String::isNotBlank)
                ?: (rel["date"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
            if (candDate != null && (earliestDate == null || candDate < earliestDate)) {
                earliestDate = candDate
            }
        }
        return MusicBrainzRecordingRelease(
            recordingMbid = mbid,
            title = recTitle,
            firstReleaseDate = firstRelease,
            earliestNonCompilationDate = earliestDate,
        )
    }

    private suspend fun post(
        type: String,
        listens: List<Listen>,
        account: ScrobblerAccount,
    ): SubmitResult = serviceResult({ SubmitResult.RETRY }) {
        if (!account.connected) return@serviceResult SubmitResult.RETRY
        val payload = buildJsonObject {
            put("listen_type", type)
            put("payload", buildJsonArray {
                listens.forEach { listen ->
                    add(buildJsonObject {
                        if (type != "playing_now") put("listened_at", listen.startedAtSec)
                        put("track_metadata", buildJsonObject {
                            put("artist_name", listen.artist)
                            put("track_name", listen.track)
                            if (!listen.album.isNullOrBlank()) put("release_name", listen.album)
                            put("additional_info", buildJsonObject {
                                put("media_player", "LastWave")
                                put("submission_client", "LastWave Android")
                                put("submission_client_version", BuildConfig.VERSION_NAME)
                                if (listen.durationMs > 0L) put("duration_ms", listen.durationMs)
                            })
                        })
                    })
                }
            })
        }
        val response = call(Request.Builder().url("${normalizeServer(account.server, DEFAULT_SERVER)}/1/submit-listens")
            .header("Authorization", "Token ${account.credential}")
            .post(payload.toString().toRequestBody("application/json".toMediaType())).build())
        val status = (response?.body?.get("status") as? JsonPrimitive)?.contentOrNull
        when {
            // A Wi-Fi login page also answers 200, so the code alone proves nothing was saved.
            response?.successful == true && status == "ok" -> SubmitResult.ACCEPTED
            response?.code == 400 && response.body != null -> SubmitResult.REJECTED
            else -> SubmitResult.RETRY
        }.also { if (it != SubmitResult.ACCEPTED) Log.i(TAG, "listenbrainz $type x${listens.size} http=${response?.code ?: 0}") }
    }

    companion object { const val DEFAULT_SERVER = "https://api.listenbrainz.org" }
}

@Singleton
class LibreFmClient @Inject constructor(
    private val http: OkHttpClient,
    private val prefs: ExtraScrobblerPreferences,
) : ExtraScrobbler {
    override val service = ExtraService.LIBREFM
    override val defaultServer = DEFAULT_SERVER
    override val batchSize = 1

    internal suspend fun call(base: String, params: Map<String, String>): ApiResponse? {
        val signed = params + ("api_key" to API_KEY)
        val form = FormBody.Builder().apply {
            (signed + ("api_sig" to LastFmSigner.sign(signed, API_SECRET)) + ("format" to "json"))
                .forEach { (key, value) -> add(key, value) }
        }.build()
        return http.send(Request.Builder().url("$base/2.0/").post(form).build())
    }

    suspend fun connect(user: String, password: String, server: String): String? = serviceResult(
        { if (it is IllegalArgumentException) "Enter a valid server address." else "Could not connect to Libre.fm." },
    ) {
        val username = user.trim()
        if (username.isEmpty() || password.isEmpty()) return@serviceResult "Enter your username and password."
        val base = normalizeServer(server, DEFAULT_SERVER)
        val response = call(base, mapOf(
            "method" to "auth.getMobileSession",
            "username" to username,
            "authToken" to LastFmSigner.md5(username.lowercase(Locale.ROOT) + LastFmSigner.md5(password)),
        )) ?: return@serviceResult "Could not reach $base."
        val body = response.body
        val session = body?.get("session") as? JsonObject
        val key = (session?.get("key") as? JsonPrimitive)?.contentOrNull
        if (!response.successful || key.isNullOrEmpty() || body?.containsKey("error") == true) {
            return@serviceResult (body?.get("message") as? JsonPrimitive)?.contentOrNull ?: "Sign-in was not accepted."
        }
        prefs.save(service, ScrobblerAccount(key,
            (session?.get("name") as? JsonPrimitive)?.contentOrNull ?: username, server.trim()))
        null
    }

    override suspend fun nowPlaying(listen: Listen, account: ScrobblerAccount) = write("track.updateNowPlaying", account,
        mapOf("artist" to listen.artist, "track" to listen.track, "album" to listen.album.orEmpty()))

    override suspend fun submit(listens: List<Listen>, account: ScrobblerAccount): SubmitResult {
        val listen = listens.single()
        val done = write("track.scrobble", account, mapOf(
            "artist[0]" to listen.artist,
            "track[0]" to listen.track,
            "album[0]" to listen.album.orEmpty(),
            "timestamp[0]" to listen.startedAtSec.toString(),
        ))
        return if (done) SubmitResult.ACCEPTED else SubmitResult.RETRY
    }

    private suspend fun write(method: String, account: ScrobblerAccount, params: Map<String, String>): Boolean = serviceResult({ false }) {
        if (!account.connected) return@serviceResult false
        val response = call(normalizeServer(account.server, DEFAULT_SERVER),
            mapOf("method" to method, "sk" to account.credential) + params.filterValues { it.isNotEmpty() })
        val body = response?.body
        if (response?.successful != true || body == null || "error" in body) {
            Log.i(TAG, "librefm $method http=${response?.code ?: 0}")
            return@serviceResult false
        }
        val result = if (method == "track.scrobble") {
            (body["scrobbles"] as? JsonObject)?.get("scrobble") as? JsonObject
        } else body["nowplaying"] as? JsonObject
        val code = ((result?.get("ignoredMessage") as? JsonObject)?.get("code") as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        // Retrying permanently rejected metadata would block all later queued listens.
        val permanentRejection = code != null && code in 1..4
        if (permanentRejection) Log.i(TAG, "librefm $method ignored=$code")
        code == 0 || code == 91 || permanentRejection
    }

    companion object {
        const val DEFAULT_SERVER = "https://libre.fm"
        // GNU FM validates only the lengths; it cannot verify Last.fm API secrets.
        private const val API_KEY = "00000000000000000000000000000000"
        private const val API_SECRET = "00000000000000000000000000000000"
    }
}

/**
 * Every listen is saved to the database before anything is sent, and leaves the queue only when its
 * service confirms it. An outage, a killed app or a restart delays an upload but never loses it.
 */
@Singleton
class ExtraScrobblers internal constructor(
    private val prefs: ExtraScrobblerPreferences,
    private val services: List<ExtraScrobbler>,
    private val history: ListeningHistoryDao,
    private val scope: CoroutineScope,
    private val retryLater: () -> Unit,
) {
    @Inject constructor(
        prefs: ExtraScrobblerPreferences,
        listenBrainz: ListenBrainzClient,
        libreFm: LibreFmClient,
        history: ListeningHistoryDao,
        @ApplicationContext context: Context,
    ) : this(
        prefs, listOf(listenBrainz, libreFm), history, CoroutineScope(SupervisorJob() + Dispatchers.IO),
        { runCatching { PendingScrobbleWorker.schedule(context) } },
    )

    private class ServiceState {
        /** One upload at a time per service, which is what keeps listens in order. */
        val mutex = Mutex()
        var account = ScrobblerAccount()
        var nowPlaying: Pair<Long, List<String>>? = null
    }

    private val states = services.associate { it.service to ServiceState() }
    /** Listens already queued here. The player repeats a listen while Last.fm fails; the others must not. */
    private val queued = linkedSetOf<String>()
    /** Listens the database refused, for example on a full disk. Saved again before every upload. */
    private val unsaved = ConcurrentLinkedQueue<PendingScrobbleEntity>()
    private val saveMutex = Mutex()
    private val nowPlayingGeneration = AtomicLong()
    private val _scrobbleEvents = MutableSharedFlow<ExtraService>(extraBufferCapacity = 1)
    val scrobbleEvents = _scrobbleEvents.asSharedFlow()

    init {
        // Sends what an earlier run left behind, once at start and again whenever an account connects.
        services.forEach { service ->
            scope.launch {
                prefs.account(service.service).distinctUntilChanged().collect { if (it.connected) upload(service) }
            }
        }
    }

    fun resetNowPlaying() { nowPlayingGeneration.incrementAndGet() }

    fun nowPlaying(listen: Listen) {
        if (listen.artist.isBlank() || listen.track.isBlank()) return
        val generation = nowPlayingGeneration.get()
        services.forEach { service ->
            upload(service) { state, account ->
                val key = generation to listen.trackKey
                if (generation == nowPlayingGeneration.get() && state.nowPlaying != key && service.nowPlaying(listen, account)) {
                    state.nowPlaying = key
                }
            }
        }
    }

    /** Returns once the listen is stored, or held for another try if the database refused it. Uploading continues on its own. */
    suspend fun submit(listen: Listen) {
        if (listen.artist.isBlank() || listen.track.isBlank() || listen.startedAtSec <= 0L) return
        services.forEach { service ->
            serviceResult({ Log.e(TAG, "${service.service.displayName} listen not saved", it); Unit }) {
                val account = prefs.current(service.service)
                if (account.connected) enqueue(service, account, listen)
            }
            upload(service)
        }
    }

    private suspend fun enqueue(service: ExtraScrobbler, account: ScrobblerAccount, listen: Listen) {
        val owner = service.queueKey(account)
        val startedAtMs = listen.startedAtSec * 1_000L
        val id = listeningEventId(service.service.name, owner, startedAtMs, listen.trackKey.joinToString("|"))
        val isNew = synchronized(queued) {
            queued.add(id).also { if (queued.size > MAX_REMEMBERED) queued.remove(queued.first()) }
        }
        if (!isNew) return
        unsaved.add(PendingScrobbleEntity(
            id, service.service.name, owner, listen.artist, listen.track, listen.album.orEmpty(),
            listen.startedAtSec, listen.durationMs,
        ))
        saveQueued()
        // Marks the saved play as this account's, so ListenBrainz history shows it while the API is down.
        // It carries the identity the server's copy will have, so that copy is not added a second time.
        if (service.service == ExtraService.LISTENBRAINZ && account.user.isNotBlank()) {
            history.insertNewListens(listOf(scrobbleListen(
                "listenbrainz", listenBrainzSourceAccount(account), listen.track, listen.artist,
                listen.album.orEmpty(), startedAtMs, listen.durationMs,
            )))
        }
    }

    /** Moves held listens into the database. A listen leaves memory only after its row is written. */
    private suspend fun saveQueued(): Boolean = serviceResult({ Log.e(TAG, "Listen not saved, will try again", it); false }) {
        saveMutex.withLock {
            while (true) {
                history.addPendingScrobble(unsaved.peek() ?: break)
                unsaved.poll()
                // Scheduled now, not after a failed request: the app can be killed before the request ends.
                retryLater()
            }
        }
        true
    }

    private fun upload(service: ExtraScrobbler, then: suspend (ServiceState, ScrobblerAccount) -> Unit = { _, _ -> }) {
        scope.launch {
            serviceResult({ Log.w(TAG, "${service.service.displayName} upload failed", it); retryLater() }) {
                val state = states.getValue(service.service)
                state.mutex.withLock {
                    val account = prefs.current(service.service)
                    if (state.account != account) {
                        state.account = account
                        state.nowPlaying = null
                    }
                    if (!account.connected) return@withLock
                    if (!flush(service)) retryLater()
                    then(state, account)
                }
            }
        }
    }

    /** Uploads everything waiting. False when something is still left. */
    internal suspend fun flushAll(): Boolean = services.map { service ->
        serviceResult({ false }) { states.getValue(service.service).mutex.withLock { flush(service) } }
    }.all { it }

    private suspend fun flush(service: ExtraScrobbler): Boolean {
        val allSaved = saveQueued()
        while (true) {
            val account = prefs.current(service.service)
            if (!account.connected) return allSaved
            val batch = history.oldestPendingScrobbles(service.service.name, service.queueKey(account), service.batchSize)
            if (batch.isEmpty()) return allSaved
            if (!send(service, account, batch)) return false
        }
    }

    private suspend fun send(service: ExtraScrobbler, account: ScrobblerAccount, batch: List<PendingScrobbleEntity>): Boolean {
        val listens = batch.map { Listen(it.artist, it.track, it.album.ifBlank { null }, it.startedAtSec, it.durationMs) }
        val result = service.submit(listens, account)
        if (result == SubmitResult.RETRY) return false
        if (result == SubmitResult.REJECTED && batch.size > 1) {
            // One bad listen refuses the whole batch. Halve it until the bad one is alone.
            val half = batch.size / 2
            return send(service, account, batch.take(half)) && send(service, account, batch.drop(half))
        }
        history.removePendingScrobbles(batch.map { it.id })
        if (result == SubmitResult.ACCEPTED) {
            ExtraScrobbleStamp.version.incrementAndGet()
            _scrobbleEvents.tryEmit(service.service)
        }
        return true
    }

    /** The real server, so a blank address and the same one typed out share a queue. Leaves the token out: a renewed one keeps its listens. */
    private fun ExtraScrobbler.queueKey(account: ScrobblerAccount): String =
        "${normalizeServer(account.server, defaultServer)}|${account.user.trim().lowercase(Locale.ROOT)}"

    private companion object { const val MAX_REMEMBERED = 200 }
}
