package com.lastwave.app.data.scrobbler

import android.app.Application
import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.SongPlayStatsDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class ListenBrainzHistoryImportTest {
    private val account = ScrobblerAccount("test-token", "listener")
    private val scopes = mutableListOf<CoroutineScope>()
    private val context get() = RuntimeEnvironment.getApplication()
    private val checkpoints get() = context.getSharedPreferences("listening_history_import", Context.MODE_PRIVATE)
    private val dao = mockk<ListeningHistoryDao>(relaxed = true)
    private val legacy = mockk<SongPlayStatsDao>(relaxed = true)

    @Before fun reset() { checkpoints.edit().clear().commit() }
    @After fun close() { scopes.forEach { it.cancel() }; checkpoints.edit().clear().commit() }
    private fun importer(client: ListenBrainzExportClient): ListenBrainzHistoryImport {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        return ListenBrainzHistoryImport(context, client, dao, legacy, scope)
    }

    @Test fun pollingReportsWaitingAndReturnsTheCompletedExport() = runTest {
        val pauses = mutableListOf<Long>()
        val waiting = mutableListOf<String>()
        var polls = 0
        val ready = awaitListenBrainzExport(ListenBrainzExportTask("7"),
            fetch = { polls++; it.copy(status = if (polls == 1) "processing" else "available") },
            onWaiting = { waiting += it.status }, pause = { pauses += it })
        assertThat(ready?.id).isEqualTo("7")
        assertThat(ready?.ready).isTrue()
        assertThat(waiting).containsExactly("pending", "processing").inOrder()
        assertThat(pauses).containsExactly(15_000L, 15_000L)
    }

    @Test fun pendingExportStopsPollingWithoutDiscardingItsIdentifier() = runTest {
        var calls = 0
        val ready = awaitListenBrainzExport(ListenBrainzExportTask("8"), fetch = { calls++; it },
            pause = {}, attempts = 3)
        assertThat(ready).isNull()
        assertThat(calls).isEqualTo(3)
    }

    @Test fun failedExportDoesNotLoopAndCancellationStopsThePollDelay() = runTest {
        try {
            awaitListenBrainzExport(ListenBrainzExportTask("8", "failed"), fetch = { error("No request") })
            error("A failed export must be replaced")
        } catch (_: ExportFailed) { }
        var calls = 0
        val job = launch { awaitListenBrainzExport(ListenBrainzExportTask("8"), fetch = { calls++; it }) }
        runCurrent()
        job.cancelAndJoin()
        assertThat(calls).isEqualTo(0)
    }

    @Test fun persistedExportResumesWithoutRequestingAnotherJob() = runBlocking {
        val key = exportCheckpointKey(account)
        checkpoints.edit().putString(key, "user-export|77").commit()
        val client = mockk<ListenBrainzExportClient>()
        coEvery { client.status(account, any()) } returns ListenBrainzExportTask("77", "available")
        coEvery { client.download(account, any(), any()) } returns ExportImportResult(0, 0, 0)
        val importer = importer(client)
        importer.start(account)
        val done = withTimeout(5_000) { importer.state.first { !it.running && it.message != null } }
        assertThat(done.message).startsWith("Export imported")
        assertThat(checkpoints.contains(key)).isFalse()
        coVerify(exactly = 0) { client.request(any()) }
        coVerify(exactly = 1) { client.download(account, any(), any()) }
    }

    @Test fun expiredSavedExportRequestsAFreshOneBeforeDownloading() = runBlocking {
        checkpoints.edit().putString(exportCheckpointKey(account), "user-export|old").commit()
        val client = mockk<ListenBrainzExportClient>()
        coEvery { client.status(account, any()) } throws ExportUnavailable()
        coEvery { client.request(account) } returns ListenBrainzExportTask("new", "available")
        coEvery { client.download(account, any(), any()) } returns ExportImportResult(0, 0, 0)
        val importer = importer(client)
        importer.start(account)
        val done = withTimeout(5_000) { importer.state.first { !it.running && it.message != null } }
        assertThat(done.message).startsWith("Export imported")
        coVerify(exactly = 1) { client.request(account) }
        coVerify(exactly = 1) { client.download(account, match { it.id == "new" }, any()) }
    }

    @Test fun retryAfterSurvivesAnotherTapAndDoesNotHammerTheServer() = runBlocking {
        val client = mockk<ListenBrainzExportClient>()
        coEvery { client.request(account) } throws ExportRateLimited(60_000L)
        val importer = importer(client)
        importer.start(account)
        withTimeout(5_000) { importer.state.first { !it.running && it.message != null } }
        importer.start(account)
        assertThat(importer.state.value.message).contains("ListenBrainz asked us to wait")
        val resumed = importer(client)
        resumed.start(account)
        assertThat(resumed.state.value.message).contains("rate limit resets")
        assertThat(checkpoints.getLong("${exportCheckpointKey(account)}.retry", 0L)).isGreaterThan(System.currentTimeMillis())
        coVerify(exactly = 1) { client.request(account) }
    }

    @Test fun transientFailureKeepsTheSavedExportForRetry() = runBlocking {
        val key = exportCheckpointKey(account)
        checkpoints.edit().putString(key, "user-export|resume-me").commit()
        val client = mockk<ListenBrainzExportClient>()
        coEvery { client.status(account, any()) } throws java.io.IOException("offline")
        val importer = importer(client)
        importer.start(account)
        val paused = withTimeout(5_000) { importer.state.first { !it.running && it.message != null } }
        assertThat(paused.message).startsWith("Import paused")
        assertThat(checkpoints.getString(key, null)).isEqualTo("user-export|resume-me")
        coVerify(exactly = 0) { client.request(any()) }
    }

    @Test fun clearingHistoryCancelsPreparationAndClearsBothTablesAndCheckpoints() = runBlocking {
        val client = mockk<ListenBrainzExportClient>()
        coEvery { client.request(account) } returns ListenBrainzExportTask("preparing")
        val importer = importer(client)
        importer.start(account)
        withTimeout(5_000) { importer.state.first { it.running && it.message?.contains("preparing") == true } }
        importer.clear()
        coVerify(exactly = 1) { dao.clearAll() }
        coVerify(exactly = 1) { legacy.clearAll() }
        assertThat(checkpoints.all).isEmpty()
        assertThat(importer.state.value).isEqualTo(HistoryImportState())
        coVerify(exactly = 0) { client.download(any(), any(), any()) }
    }
}
