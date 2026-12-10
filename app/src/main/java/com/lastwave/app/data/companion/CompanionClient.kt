package com.lastwave.app.data.companion

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.ByteString
import java.io.File
import java.io.IOException
import java.net.Proxy
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Serializable
internal data class CompanionEndpoint(val host: String, val port: Int, val fingerprint: String) {
    init {
        require(isPrivateIpv4(host) && port in 1..65535 && fingerprint.isSecret())
    }
}

@Serializable
internal class CompanionCredentials(val endpoint: CompanionEndpoint, val token: String) {
    init {
        require(token.isSecret())
    }
}

internal class CompanionInvite(val endpoint: CompanionEndpoint, val ticket: String) {
    companion object {
        fun parse(code: String): CompanionInvite {
            val parts = code.trim().split('|', limit = 5)
            require(parts.size == 4 && parts[0] == "LW1" && parts[3].isSecret())
            val address = parts[1].split(':', limit = 3)
            require(address.size == 2)
            return CompanionInvite(
                CompanionEndpoint(address[0], address[1].toIntOrNull() ?: 0, parts[2]),
                parts[3],
            )
        }
    }
}

private fun String.isSecret() = length == 43 && all {
    it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_'
}

internal fun isPrivateIpv4(value: String): Boolean {
    val parts = value.split('.')
    if (parts.size != 4) return false
    val octets = parts.map { part ->
        part.toIntOrNull()?.takeIf { it in 0..255 && part == it.toString() } ?: return false
    }
    return octets[0] == 10 || (octets[0] == 172 && octets[1] in 16..31) ||
        (octets[0] == 192 && octets[1] == 168)
}

@Serializable
internal data class CompanionTrack(
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val durationMs: Long,
    val id: String? = null,
)

@Serializable
internal data class CompanionSuggestion(val text: String, val subtitle: String, val artist: String) {
    val query: String
        get() = listOf(text, artist).filter(String::isNotBlank).joinToString(" ")
}

@Serializable
internal data class CompanionSnapshot(
    val session: String,
    val current: CompanionTrack?,
    val queue: List<CompanionTrack>?,
    val librarySyncEnabled: Boolean = false,
    val queueVersion: Long,
    val currentIndex: Int,
    val isPlaying: Boolean,
    val isBuffering: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val volume: Double,
)

internal class CompanionCredentialsStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "desktop-companion.json"))

    fun load(): CompanionCredentials? = runCatching {
        Json.decodeFromString<CompanionCredentials>(file.readFully().decodeToString())
    }.getOrNull()

    fun save(credentials: CompanionCredentials) {
        val output = file.startWrite()
        try {
            output.write(Json.encodeToString(credentials).encodeToByteArray())
            file.finishWrite(output)
        } catch (failure: IOException) {
            file.failWrite(output)
            throw failure
        }
    }

    fun clear() = file.delete()
}

internal class CompanionRequestException(val status: Int) : IOException("Desktop remote HTTP $status")

private const val RESPONSE_BODY_LIMIT = 4L * 1024 * 1024
internal const val LIBRARY_DOWNLOAD_LIMIT = 32L * 1024 * 1024
internal const val LIBRARY_PAGE_LIMIT = 256
private const val LIBRARY_CURSOR_LIMIT = 1024
private const val LIBRARY_SYNC_TIMEOUT_MS = 120_000L

internal class CompanionClient(
    private val endpoint: CompanionEndpoint,
    private val token: String? = null,
    private val http: Call.Factory = companionHttpClient(endpoint),
) : HandoffTransport {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val base = HttpUrl.Builder().scheme("https").host(endpoint.host).port(endpoint.port).build()

    @Serializable
    private data class PairReply(val token: String)

    suspend fun pair(ticket: String): CompanionCredentials {
        val reply = json.decodeFromString<PairReply>(
            post("pair", buildJsonObject { put("ticket", ticket) }),
        )
        return CompanionCredentials(endpoint, reply.token)
    }

    suspend fun snapshot(previous: CompanionSnapshot?): CompanionSnapshot {
        val url = url("state").apply {
            if (previous != null) {
                addQueryParameter("session", previous.session)
                addQueryParameter("queueVersion", previous.queueVersion.toString())
            }
        }.build()
        val state = json.decodeFromString<CompanionSnapshot>(send(Request.Builder().url(url)))
        return state.copy(queue = state.queue ?: previous?.queue.orEmpty())
    }

    suspend fun suggestions(query: String): List<CompanionSuggestion> = json.decodeFromString(
        send(Request.Builder().url(url("suggestions").addQueryParameter("q", query).build())),
    )

    suspend fun search(query: String): List<CompanionTrack> = json.decodeFromString(
        send(Request.Builder().url(url("search").addQueryParameter("q", query).build())),
    )

    suspend fun command(body: JsonObject) {
        post("command", body)
    }

    override suspend fun pushHandoff(payload: HandoffPayload): HandoffImportResponse {
        val target = base.newBuilder()
            .addPathSegment("v1")
            .addPathSegment("handoff")
            .addPathSegment("import")
            .build()
        val body = json.encodeToString(payload).toRequestBody("application/json".toMediaType())
        return json.decodeFromString(send(Request.Builder().url(target).post(body)))
    }

    override suspend fun pullHandoff(pauseSource: Boolean): HandoffPayload {
        val target = base.newBuilder()
            .addPathSegment("v1")
            .addPathSegment("handoff")
            .addPathSegment("export")
            .apply { if (pauseSource) addQueryParameter("pauseSource", "true") }
            .build()
        return json.decodeFromString(send(Request.Builder().url(target)))
    }

    suspend fun syncLibrary(snapshot: CompanionLibrarySnapshot): CompanionLibrarySnapshot =
        withTimeoutOrNull(LIBRARY_SYNC_TIMEOUT_MS) {
            val batches = snapshot.uploadBatches(json).iterator()
            var batch = batches.next()
            while (batches.hasNext()) {
                // The final POST exports a snapshot after Desktop has applied all earlier batches.
                send(libraryUpload(batch, export = false))
                batch = batches.next()
            }
            downloadLibrary(libraryUpload(batch, export = true))
        } ?: throw IOException("Desktop library sync timed out")

    private fun libraryUpload(batch: ByteString, export: Boolean): Request.Builder {
        val target = url("library").apply { if (!export) addQueryParameter("export", "false") }
        return Request.Builder().url(target.build()).post(batch.toRequestBody("application/json".toMediaType()))
    }

    private suspend fun downloadLibrary(firstRequest: Request.Builder): CompanionLibrarySnapshot {
        // Complete the download before Room merges it, including playlists split across pages.
        val playlists = linkedMapOf<String, Pair<String, MutableList<CompanionLibraryTrack>>>()
        val likes = mutableListOf<CompanionLibraryTrack>()
        val history = mutableListOf<CompanionListen>()
        val seenCursors = hashSetOf<String>()
        var remaining = LIBRARY_DOWNLOAD_LIMIT
        var request = firstRequest
        repeat(LIBRARY_PAGE_LIMIT) { pageIndex ->
            // Older Desktop builds used one response with the same size limit as the upload.
            val pageLimit = if (pageIndex == 0) LIBRARY_BODY_LIMIT.toLong() else RESPONSE_BODY_LIMIT
            val response = receive(request, minOf(pageLimit, remaining))
            remaining -= response.byteCount
            val page = json.decodeFromString<CompanionLibrarySnapshot>(response.text)
            if (pageIndex == 0 && page.nextCursor == null) return page
            for (playlist in page.playlists) {
                playlists.getOrPut(playlist.id) { playlist.title to mutableListOf() }.second += playlist.tracks
            }
            likes += page.likes
            history += page.history

            val cursor = page.nextCursor ?: return CompanionLibrarySnapshot(
                playlists.map { (id, playlist) -> CompanionPlaylist(id, playlist.first, playlist.second) },
                likes,
                history,
            )
            if (remaining == 0L) throw CompanionRequestException(413)
            if (cursor.length > LIBRARY_CURSOR_LIMIT || cursor.isBlank() || !seenCursors.add(cursor)) {
                throw IOException("Invalid Desktop library cursor")
            }
            request = Request.Builder().url(url("library").addQueryParameter("cursor", cursor).build())
        }
        throw CompanionRequestException(413)
    }

    private fun url(route: String) = base.newBuilder().addPathSegment("v1").addPathSegment(route)

    private suspend fun post(route: String, body: JsonObject): String = send(
        Request.Builder().url(url(route).build())
            .post(body.toString().toRequestBody("application/json".toMediaType())),
    )

    private data class ReceivedBody(val text: String, val byteCount: Long)

    private suspend fun send(request: Request.Builder): String = receive(request, RESPONSE_BODY_LIMIT).text

    private suspend fun receive(request: Request.Builder, bodyLimit: Long): ReceivedBody = suspendCancellableCoroutine { continuation ->
        if (token != null) request.header("Authorization", "Bearer $token")
        val call = http.newCall(request.build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!it.isSuccessful) throw CompanionRequestException(it.code)
                        val source = it.body?.source() ?: return@use ReceivedBody("", 0)
                        if (source.request(bodyLimit + 1)) throw CompanionRequestException(413)
                        val byteCount = source.buffer.size
                        ReceivedBody(source.readUtf8(), byteCount)
                    }
                }
                continuation.resumeWith(result)
            }
        })
    }
}

private fun companionHttpClient(endpoint: CompanionEndpoint): OkHttpClient {
    val pin = Base64.decode(endpoint.fingerprint, Base64.URL_SAFE or Base64.NO_WRAP)
    val trust = CompanionTrustManager(pin)
    val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(trust), null) }
    return OkHttpClient.Builder()
        .sslSocketFactory(tls.socketFactory, trust)
        .hostnameVerifier { host, _ -> host == endpoint.host }
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(3, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
}

private class CompanionTrustManager(private val fingerprint: ByteArray) : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Client certificate authentication is not used")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val cert = chain?.firstOrNull() ?: throw CertificateException("Missing desktop certificate")
        cert.checkValidity()
        if (!MessageDigest.isEqual(fingerprint, MessageDigest.getInstance("SHA-256").digest(cert.encoded))) {
            throw CertificateException("Desktop certificate does not match the pairing code")
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
