package com.lastwave.app.data.scrobbler

import android.app.Application
import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.repository.HomeTrack
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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

    private fun recentTrack(timestamp: Long? = 1_618_500_100_000L) = HomeTrack(
        name = "Song", artist = "Artist", artworkUrl = null, timestampMillis = timestamp,
        playCount = 1, album = "Album", durationMs = 245_123L,
    )

    private suspend fun exportedRows(account: ScrobblerAccount): List<ListeningHistoryEntity> {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            out.putNextEntry(ZipEntry("listens/2021/4.jsonl"))
            out.write("""{"listened_at":1618500100.0,"track_metadata":{"track_name":"Song","artist_name":"Artist","release_name":"Album","additional_info":{"duration_ms":245123}}}""".toByteArray())
            out.closeEntry()
        }
        val rows = mutableListOf<ListeningHistoryEntity>()
        readListenBrainzExport(ByteArrayInputStream(bytes.toByteArray()), account) { batch, _ ->
            rows += batch
            batch.size
        }
        return rows
    }

    @Test fun recentSyncAndZipExportUseTheSameIdentityForEquivalentAccounts() = runBlocking {
        val batches = mutableListOf<List<ListeningHistoryEntity>>()
        coEvery { dao.insertNewListensTransaction(capture(batches)) } answers {
            firstArg<List<ListeningHistoryEntity>>().size
        }
        val importer = importer(mockk())
        val exported = exportedRows(account).single()
        val equivalentServers = listOf("", "   ", "api.listenbrainz.org", "https://api.listenbrainz.org/",
            " HTTPS://API.LISTENBRAINZ.ORG:443/// ")
        for (server in equivalentServers) {
            val equivalent = account.copy(user = "LiStEnEr", server = server)
            assertThat(importer.syncRecentTracks(equivalent, listOf(recentTrack()))).isEqualTo(1)
            val recent = batches.last().single()
            val equivalentExport = exportedRows(equivalent).single()
            assertThat(recent.eventId).isEqualTo(exported.eventId)
            assertThat(recent.sourceAccount).isEqualTo("https://api.listenbrainz.org|listener")
            assertThat(recent.trackKey).isEqualTo("song|artist")
            assertThat(recent.listenedAtMillis).isEqualTo(1_618_500_100_000L)
            assertThat(recent).isEqualTo(exported)
            assertThat(equivalentExport).isEqualTo(recent)
        }
        coVerify(exactly = equivalentServers.size) { dao.insertNewListensTransaction(any()) }
    }

    @Test fun recentSyncKeepsCustomServersOtherUsersAndGenuineRepeatsDistinct() = runBlocking {
        val batches = mutableListOf<List<ListeningHistoryEntity>>()
        coEvery { dao.insertNewListensTransaction(capture(batches)) } answers {
            firstArg<List<ListeningHistoryEntity>>().size
        }
        val importer = importer(mockk())
        val accounts = listOf(account, account.copy(user = "LiStEnEr", server = " HTTPS://LB.EXAMPLE:443/// "),
            account.copy(user = "OtherListener"))
        val expectedAccounts = listOf("https://api.listenbrainz.org|listener", "https://lb.example|listener",
            "https://api.listenbrainz.org|otherlistener")
        for ((index, candidate) in accounts.withIndex()) {
            assertThat(importer.syncRecentTracks(candidate, listOf(recentTrack()))).isEqualTo(1)
            val recent = batches.last().single()
            assertThat(recent.sourceAccount).isEqualTo(expectedAccounts[index])
            assertThat(recent).isEqualTo(exportedRows(candidate).single())
        }
        val original = batches.first().single()
        assertThat(importer.syncRecentTracks(account, listOf(recentTrack(original.listenedAtMillis + 1_000L)))).isEqualTo(1)
        val repeat = batches.last().single()
        assertThat(repeat.trackKey).isEqualTo(original.trackKey)
        assertThat(repeat.sourceAccount).isEqualTo(original.sourceAccount)
        assertThat(repeat.listenedAtMillis).isEqualTo(original.listenedAtMillis + 1_000L)
        assertThat(batches.map { it.single().eventId }.toSet()).hasSize(4)
    }

    @Test fun recentSyncFiltersUndatedNonPositiveAndBlankTitleTracks() = runBlocking {
        val batches = mutableListOf<List<ListeningHistoryEntity>>()
        coEvery { dao.insertNewListensTransaction(capture(batches)) } answers {
            firstArg<List<ListeningHistoryEntity>>().size
        }
        val importer = importer(mockk())
        val invalid = listOf(recentTrack(null), recentTrack(0L), recentTrack(-1L), recentTrack().copy(name = "  "))
        assertThat(importer.syncRecentTracks(account, invalid)).isEqualTo(0)
        coVerify(exactly = 0) { dao.insertNewListensTransaction(any()) }
        assertThat(importer.syncRecentTracks(account, invalid + recentTrack().copy(durationMs = -1L))).isEqualTo(1)
        val saved = batches.single().single()
        assertThat(saved.title).isEqualTo("Song")
        assertThat(saved.listenedAtMillis).isEqualTo(1_618_500_100_000L)
        assertThat(saved.durationMs).isEqualTo(0L)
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
