package com.lastwave.app.data.scrobbler

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Test

class ListenBrainzExportClientTest {
    private val account = ScrobblerAccount("test-token", "listener")
    private fun client(reply: (Request) -> Response): ListenBrainzExportClient = ListenBrainzExportClient(
        OkHttpClient.Builder().addInterceptor { reply(it.request()) }.build(),
    )
    private fun response(request: Request, code: Int, body: String): Response = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("test")
        .body(body.toResponseBody()).build()
    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out -> entries.forEach { (name, content) ->
            out.putNextEntry(ZipEntry(name)); out.write(content.toByteArray()); out.closeEntry()
        } }
        return bytes.toByteArray()
    }
    private fun listen(title: String = "Song", timestamp: String = "1618500100.0", extra: String = ""): String =
        """{"listened_at":$timestamp,"recording_msid":"id","track_metadata":{"track_name":"$title","artist_name":"Artist","release_name":"Album"$extra}}"""

    @Test fun requestsOfficialExportWithTokenAndJsonBody() = runBlocking {
        val seen = mutableListOf<Request>()
        val client = client { request -> seen += request; response(request, 202, """{"task_id":42,"export_id":19,"status":"pending"}""") }
        val task = client.request(account)
        assertThat(task.id).isEqualTo("19")
        assertThat(task.status).isEqualTo("pending")
        assertThat(seen.single().method).isEqualTo("POST")
        assertThat(seen.single().url.encodedPath).isEqualTo("/1/user-export")
        assertThat(seen.single().header("Authorization")).isEqualTo("Token test-token")
        val body = Buffer().also { seen.single().body!!.writeTo(it) }.readUtf8()
        assertThat(body).isEqualTo("{}")
    }

    @Test fun activeExportConflictReusesListedJobInsteadOfCreatingAnother() = runBlocking {
        val paths = mutableListOf<String>()
        val client = client { request ->
            paths += "${request.method} ${request.url.encodedPath}"
            response(request, if (request.method == "POST") 409 else 200,
                if (request.method == "POST") "{}" else """{"exports":[{"export_id":7,"status":"expired"},{"export_id":8,"status":"processing"}]}""")
        }
        assertThat(client.request(account).id).isEqualTo("8")
        assertThat(paths).containsExactly("POST /1/user-export", "GET /1/user-export").inOrder()
    }

    @Test fun supportsTheRouteAndStatusNamesUsedByCurrentServerSource() = runBlocking {
        val paths = mutableListOf<String>()
        val client = client { request ->
            paths += request.url.encodedPath
            response(request, if (paths.size == 1) 404 else 200,
                if (paths.size == 1) "{}" else """{"export_id":12,"status":"waiting"}""")
        }
        val task = client.request(account)
        assertThat(paths).containsExactly("/1/user-export", "/1/export/").inOrder()
        assertThat(task.api).isEqualTo("export")
        assertThat(task.status).isEqualTo("waiting")
    }

    @Test fun statusSupportsReadyAndExpiredExportsAndHonorsRetryAfter() = runBlocking {
        val task = ListenBrainzExportTask("9")
        assertThat(client { response(it, 200, """{"export_id":9,"status":"available"}""") }.status(account, task).ready).isTrue()
        try {
            client { response(it, 410, "{}") }.status(account, task)
            error("An expired export must be recreated")
        } catch (_: ExportUnavailable) { }
        try {
            client { response(it, 429, "{}").newBuilder().header("Retry-After", "123").build() }.status(account, task)
            error("Rate-limited exports must pause")
        } catch (limited: ExportRateLimited) { assertThat(limited.retryAfterMs).isEqualTo(123_000L) }
    }

    @Test fun streamsMonthlyJsonlPreservesMetadataAndIgnoresNonListenEntries() = runBlocking<Unit> {
        val bytes = zip(
            "user.json" to """{"username":"listener"}""",
            "feedback.jsonl" to listen("Not a listen"),
            "listens/2021/4.jsonl" to (listen(extra = ",\"additional_info\":{\"duration_ms\":245123}") + "\n" +
                listen("Second", "1618500200", ",\"additional_info\":{\"duration\":180}") + "\n" + "{}\n"),
        )
        val stored = mutableListOf<ListeningHistoryEntity>()
        val result = readListenBrainzExport(ByteArrayInputStream(bytes), account) { batch, _ -> stored += batch; batch.size }
        assertThat(result).isEqualTo(ExportImportResult(3, 2, 1))
        assertThat(stored.map { it.title }).containsExactly("Song", "Second").inOrder()
        assertThat(stored.first().listenedAtMillis).isEqualTo(1_618_500_100_000L)
        assertThat(stored.first().durationMs).isEqualTo(245_123L)
        assertThat(stored.last().durationMs).isEqualTo(180_000L)
        assertThat(stored.first().album).isEqualTo("Album")
        assertThat(stored.map { it.sourceAccount }).containsExactly(
            "https://api.listenbrainz.org|listener", "https://api.listenbrainz.org|listener",
        )
    }

    @Test fun streamBatchesAreBoundedAndReimportUsesStableEventIds() = runBlocking {
        val records = (1..601).joinToString("\n") { listen("Track $it", (1_600_000_000L + it).toString()) }
        val bytes = zip("listens/2020/9.jsonl" to records)
        val ids = mutableSetOf<String>()
        val sizes = mutableListOf<Int>()
        suspend fun run() = readListenBrainzExport(ByteArrayInputStream(bytes), account) { batch, _ ->
            sizes += batch.size
            batch.count { ids.add(it.eventId) }
        }
        assertThat(run().inserted).isEqualTo(601)
        assertThat(sizes).containsExactly(250, 250, 101).inOrder()
        assertThat(run().inserted).isEqualTo(0)
        assertThat(ids).hasSize(601)
    }

    @Test fun emptyOfficialExportSucceedsAndInvalidArchiveFails() = runBlocking {
        val result = readListenBrainzExport(ByteArrayInputStream(zip("user.json" to "{}")), account) { _, _ -> error("No listens") }
        assertThat(result.processed).isEqualTo(0)
        try {
            readListenBrainzExport(ByteArrayInputStream("not a zip".toByteArray()), account) { _, _ -> 0 }
            error("An invalid archive cannot be reported as imported")
        } catch (_: java.io.IOException) { }
    }
}
