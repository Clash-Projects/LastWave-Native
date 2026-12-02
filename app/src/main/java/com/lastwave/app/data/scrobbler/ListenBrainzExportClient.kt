package com.lastwave.app.data.scrobbler

import com.lastwave.app.BuildConfig
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.listeningTrackKey
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal data class ListenBrainzExportTask(
    val id: String,
    val status: String = "pending",
    val api: String = "user-export",
) {
    val ready: Boolean get() = status in setOf("available", "completed", "ready")
    val failed: Boolean get() = status in setOf("failed", "expired", "deleted")
}

internal class ExportUnavailable : IOException("The saved export is no longer available")
internal class ExportRateLimited(val retryAfterMs: Long) : IOException("ListenBrainz requested a pause")
internal class ExportFailed : IOException("ListenBrainz could not prepare this export")
internal data class ExportImportResult(val processed: Int, val inserted: Int, val skipped: Int)

/** Full backfills use the official export archive, never an unbounded /listens crawl. */
@Singleton
class ListenBrainzExportClient @Inject constructor(http: OkHttpClient) {
    private val http = http.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    internal suspend fun request(account: ScrobblerAccount): ListenBrainzExportTask {
        suspend fun create(api: String): ListenBrainzExportTask = exchange(account, api, "", post = true) { response ->
            if (api == "user-export" && response.code in setOf(404, 405)) return@exchange null
            val element = readJson(response)
            if (response.code == 409 || (api == "export" && response.code == 400)) {
                parseTask(element, api) ?: findExisting(account, api)
            } else {
                checkResponse(response)
                parseTask(element, api) ?: throw IOException("Missing export identifier")
            }
        } ?: createLegacy(account)
        return create("user-export")
    }

    private suspend fun createLegacy(account: ScrobblerAccount): ListenBrainzExportTask =
        exchange(account, "export", "", post = true) { response ->
            val element = readJson(response)
            if (response.code in setOf(400, 409)) {
                parseTask(element, "export") ?: findExisting(account, "export")
            } else {
                checkResponse(response)
                parseTask(element, "export") ?: throw IOException("Missing export identifier")
            }
        }

    private suspend fun findExisting(account: ScrobblerAccount, api: String): ListenBrainzExportTask =
        exchange(account, api, if (api == "export") "list" else "") { response ->
            checkResponse(response)
            val element = readJson(response)
            val rows = element as? JsonArray ?: ((element as? JsonObject)?.get("exports") as? JsonArray)
                ?: throw IOException("Missing export list")
            val tasks = rows.mapNotNull { parseTask(it, api) }.filterNot { it.failed }
            tasks.firstOrNull { !it.ready } ?: tasks.firstOrNull()
                ?: throw IOException("No resumable export was returned")
        }

    internal suspend fun status(account: ScrobblerAccount, task: ListenBrainzExportTask): ListenBrainzExportTask =
        exchange(account, task.api, task.id) { response ->
            checkResponse(response, mayExpire = true)
            parseTask(readJson(response), task.api) ?: throw IOException("Missing export status")
        }

    internal suspend fun download(
        account: ScrobblerAccount,
        task: ListenBrainzExportTask,
        save: suspend (List<ListeningHistoryEntity>, Int) -> Int,
    ): ExportImportResult = exchange(account, task.api, "${task.id}/download") { response ->
        checkResponse(response, mayExpire = true)
        val body = response.body ?: throw IOException("Missing export archive")
        readListenBrainzExport(body.byteStream(), account, save)
    }

    private fun parseTask(element: JsonElement?, api: String): ListenBrainzExportTask? {
        val root = element as? JsonObject ?: return null
        val row = root["export"] as? JsonObject ?: root
        val id = (row["export_id"] ?: row["id"]).text()?.takeIf {
            it.length in 1..128 && it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' }
        } ?: return null
        return ListenBrainzExportTask(id, row["status"].text()?.lowercase(Locale.ROOT) ?: "pending", api)
    }

    private fun readJson(response: Response): JsonElement? = try {
        json.parseToJsonElement(response.body?.string().orEmpty())
    } catch (_: Exception) { null }

    private fun checkResponse(response: Response, mayExpire: Boolean = false) {
        if (response.code == 429) {
            val value = response.header("Retry-After") ?: response.header("X-RateLimit-Reset-In")
            val milliseconds = value?.toLongOrNull()?.coerceIn(1L, 86_400L)?.times(1000L)
                ?: runCatching {
                    java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
                        .parse(value.orEmpty())?.time?.minus(System.currentTimeMillis())
                }.getOrNull() ?: 60_000L
            throw ExportRateLimited(milliseconds.coerceIn(1000L, 86_400_000L))
        }
        if (mayExpire && response.code in setOf(404, 410)) throw ExportUnavailable()
        if (!response.isSuccessful) throw IOException("ListenBrainz export HTTP ${response.code}")
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun <T> exchange(
        account: ScrobblerAccount,
        api: String,
        path: String,
        post: Boolean = false,
        consume: suspend (Response) -> T,
    ): T = coroutineScope {
        require(api == "user-export" || api == "export")
        val base = normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER).toHttpUrl()
        val url = base.newBuilder().addPathSegment("1").addPathSegment(api).apply {
            if (path.isEmpty() && api == "export") addPathSegment("")
            else path.split('/').filter(String::isNotEmpty).forEach { addPathSegment(it) }
        }.build()
        val request = Request.Builder().url(url).header("Authorization", "Token ${account.credential}")
            .header("User-Agent", "LastWave/${BuildConfig.VERSION_NAME}")
            .cacheControl(CacheControl.FORCE_NETWORK).apply {
                if (post) this.post("{}".toRequestBody("application/json".toMediaType()))
            }.build()
        val call = http.newCall(request)
        // Keep cancellation attached after headers arrive, including a blocked ZIP read.
        val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            val response = suspendCancellableCoroutine<Response> { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(IOException("Couldn't reach ListenBrainz export"))
                    }
                    override fun onResponse(call: Call, response: Response) {
                        continuation.resume(response) { response.close() }
                    }
                })
            }
            response.use { consume(it) }
        } finally { cancellation.cancel() }
    }
}

/** The server writes listens/YYYY/M.jsonl; feedback and account entries are not listens. */
internal suspend fun readListenBrainzExport(
    input: InputStream,
    account: ScrobblerAccount,
    save: suspend (List<ListeningHistoryEntity>, Int) -> Int,
): ExportImportResult {
    val json = Json { ignoreUnknownKeys = true }
    val sourceAccount = "${normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER)}|${account.user.lowercase(Locale.ROOT)}"
    var processed = 0
    var inserted = 0
    var skipped = 0
    var recognized = false
    val batch = ArrayList<ListeningHistoryEntity>(250)
    suspend fun flush() {
        if (batch.isEmpty()) return
        inserted += save(batch.toList(), processed)
        batch.clear()
    }
    ZipInputStream(input.buffered()).use { archive ->
        while (true) {
            currentCoroutineContext().ensureActive()
            val entry = archive.nextEntry ?: break
            if (entry.name == "user.json") recognized = true
            if (!entry.isDirectory && entry.name.startsWith("listens/") && entry.name.endsWith(".jsonl")) {
                recognized = true
                eachExportLine(InputStreamReader(archive, Charsets.UTF_8)) { line ->
                    currentCoroutineContext().ensureActive()
                    if (line.isNotBlank()) {
                        processed++
                        val row = try { json.parseToJsonElement(line) as? JsonObject } catch (_: Exception) {
                            throw IOException("The history export contains malformed listen data")
                        }
                        val listen = row?.let { exportListen(it, sourceAccount) }
                        if (listen == null) skipped++ else batch.add(listen)
                        if (batch.size == 250) flush()
                    }
                }
            }
            archive.closeEntry()
        }
        flush()
    }
    if (!recognized) throw IOException("The archive does not contain ListenBrainz history")
    return ExportImportResult(processed, inserted, skipped)
}

private fun exportListen(row: JsonObject, account: String): ListeningHistoryEntity? {
    val seconds = row["listened_at"].text()?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 && it < Long.MAX_VALUE / 1000.0 }
        ?: return null
    val metadata = row["track_metadata"] as? JsonObject ?: return null
    val title = metadata["track_name"].text()?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val artist = metadata["artist_name"].text()?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val key = listeningTrackKey(title, artist)
    val timestamp = (seconds * 1000.0).roundToLong()
    val extra = metadata["additional_info"] as? JsonObject
    val duration = (extra?.get("duration_ms").text()?.toDoubleOrNull()
        ?: extra?.get("duration").text()?.toDoubleOrNull()?.times(1000.0))
        ?.takeIf { it.isFinite() && it >= 0 && it < Long.MAX_VALUE.toDouble() }?.roundToLong() ?: 0L
    return ListeningHistoryEntity(
        eventId = listeningEventId("listenbrainz", account, timestamp, key),
        trackKey = key, title = title, artist = artist, album = metadata["release_name"].text().orEmpty(),
        listenedAtMillis = timestamp, durationMs = duration, source = "listenbrainz", sourceAccount = account,
    )
}

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull

/** A single malformed line cannot make an unbounded allocation on a small device. */
private suspend fun eachExportLine(reader: Reader, consume: suspend (String) -> Unit) {
    val buffer = CharArray(8192)
    val line = StringBuilder()
    fun append(start: Int, end: Int) {
        if (line.length + end - start > 1_048_576) throw IOException("An export record is too large")
        line.append(buffer, start, end - start)
    }
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = reader.read(buffer)
        if (count < 0) break
        var start = 0
        for (index in 0 until count) if (buffer[index] == '\n') {
            append(start, index)
            consume(line.toString())
            line.setLength(0)
            start = index + 1
        }
        append(start, count)
    }
    if (line.isNotEmpty()) consume(line.toString())
}
