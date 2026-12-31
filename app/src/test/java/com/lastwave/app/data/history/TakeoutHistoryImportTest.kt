package com.lastwave.app.data.history

import android.app.Application
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.TasteProfileProvider
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.wrapped.WrappedRepository
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class TakeoutHistoryImportTest {
    private val context = mockk<Context>()
    private val resolver = mockk<ContentResolver>()
    private val history = mockk<ListeningHistoryDao>()
    private val tasteProfile = mockk<TasteProfileProvider>()
    private val wrapped = mockk<WrappedRepository>()
    private val localStats = mockk<LocalStatsRepository>()
    private val lazyTasteProfile = mockk<Lazy<TasteProfileProvider>>()
    private val lazyWrapped = mockk<Lazy<WrappedRepository>>()
    private val lazyLocalStats = mockk<Lazy<LocalStatsRepository>>()
    private val applicationJob = SupervisorJob()
    private val applicationScope = CoroutineScope(applicationJob + Dispatchers.Default)
    private val streams = mutableListOf<InputStream>()
    private val gates = mutableListOf<CompletableDeferred<Unit>>()
    private val component = ComponentName("com.lastwave.app", "TakeoutHistoryImportService")
    private val uri = Uri.parse("content://takeout.test/history")
    private lateinit var importer: TakeoutHistoryImport

    @Before fun setUp() {
        every { context.packageName } returns "com.lastwave.app"
        every { context.contentResolver } returns resolver
        every { context.startForegroundService(any()) } returns component
        coEvery { history.insertNewListensTransaction(any()) } answers {
            firstArg<List<ListeningHistoryEntity>>().size
        }
        every { lazyTasteProfile.get() } returns tasteProfile
        every { lazyWrapped.get() } returns wrapped
        every { lazyLocalStats.get() } returns localStats
        every { localStats.invalidate() } returns Unit
        every { tasteProfile.invalidate() } returns Unit
        coEvery { wrapped.clearCache() } returns Unit
        importer = TakeoutHistoryImport(
            context, history, applicationScope, lazyTasteProfile, lazyWrapped, lazyLocalStats,
        )
    }

    @After fun tearDown() = runBlocking {
        applicationJob.cancel()
        gates.forEach { it.complete(Unit) }
        streams.filterIsInstance<BlockingInputStream>().forEach { it.allowReadExit.countDown() }
        streams.forEach { it.close() }
        withTimeout(TIMEOUT_MS) { applicationJob.join() }
    }

    @Test fun successPublishesRunningProgressAndAllFinalCounts() = scenario {
        val document = mockDocument(json(List(250) { record(it) } + listOf(
            record(250, header = "YouTube"), "{}", record(251),
        )))
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor
        val firstCommit = CompletableDeferred<Unit>()
        val allowCommit = gate()
        val beforeFinalCommit = CompletableDeferred<TakeoutHistoryImportState>()
        val commits = AtomicInteger()
        coEvery { history.insertNewListensTransaction(any()) } coAnswers {
            val batch = firstArg<List<ListeningHistoryEntity>>()
            if (commits.incrementAndGet() == 1) {
                firstCommit.complete(Unit)
                allowCommit.await()
                batch.size - 1
            } else {
                beforeFinalCommit.complete(importer.state.value)
                batch.size
            }
        }

        importer.start(uri)
        firstCommit.await()
        assertThat(importer.state.value).isEqualTo(
            TakeoutHistoryImportState(running = true, processed = 250),
        )
        verifyInvalidations(exactly = 0)
        allowCommit.complete(Unit)

        assertThat(awaitTerminal()).isEqualTo(TakeoutHistoryImportState(
            processed = 253, imported = 250, duplicates = 1, invalid = 1, ignored = 1,
            result = TakeoutImportResult.COMPLETED,
        ))
        assertThat(beforeFinalCommit.await()).isEqualTo(TakeoutHistoryImportState(
            running = true, processed = 253, imported = 249, duplicates = 1, invalid = 1, ignored = 1,
        ))
        assertThat(document.closed.get()).isTrue()
        coVerify(exactly = 1) { history.insertNewListensTransaction(match { it.size == 250 }) }
        coVerify(exactly = 1) { history.insertNewListensTransaction(match { it.size == 1 }) }
        verifyInvalidations(exactly = 1)
    }

    @Test fun malformedSmallDocumentPublishesUncommittedScanCounts() = scenario {
        val prefix = json(listOf(record(), "{}", record(header = "YouTube"))).dropLast(1)
        val document = mockDocument("$prefix,{\"header\":")
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor

        importer.start(uri)

        assertThat(awaitTerminal()).isEqualTo(TakeoutHistoryImportState(
            processed = 3, invalid = 1, ignored = 1, result = TakeoutImportResult.FAILED,
        ))
        assertThat(document.closed.get()).isTrue()
        coVerify(exactly = 0) { history.insertNewListensTransaction(any()) }
        verifyInvalidations(exactly = 0)
    }

    @Test fun malformedLaterInputPreservesCommittedCountsAndPublishesMixedTail() = scenario {
        val records = List(250) { record(it) } + listOf(record(250), "{}", record(header = "YouTube"))
        val prefix = json(records).dropLast(1)
        val document = mockDocument("$prefix,{\"header\":")
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor
        coEvery { history.insertNewListensTransaction(any()) } returns 137

        importer.start(uri)

        assertThat(awaitTerminal()).isEqualTo(TakeoutHistoryImportState(
            processed = 253, imported = 137, duplicates = 113, invalid = 1, ignored = 1,
            result = TakeoutImportResult.FAILED,
        ))
        assertThat(document.closed.get()).isTrue()
        coVerify(exactly = 1) { history.insertNewListensTransaction(match { it.size == 250 }) }
        coVerify(exactly = 1) { history.insertNewListensTransaction(any()) }
        verifyInvalidations(exactly = 1)
    }

    @Test fun duplicateOnlyBatchInvalidatesCachesBeforePublishingTerminalState() = scenario {
        val document = mockDocument(json(listOf(record())))
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor
        coEvery { history.insertNewListensTransaction(any()) } returns 0
        val invalidationEntered = CompletableDeferred<Unit>()
        val allowInvalidation = gate()
        coEvery { wrapped.clearCache() } coAnswers {
            invalidationEntered.complete(Unit)
            allowInvalidation.await()
        }

        importer.start(uri)
        invalidationEntered.await()

        assertThat(importer.state.value).isEqualTo(
            TakeoutHistoryImportState(running = true, processed = 1, duplicates = 1),
        )
        verify(exactly = 1) { localStats.invalidate() }
        verify(exactly = 1) { tasteProfile.invalidate() }
        allowInvalidation.complete(Unit)
        assertThat(awaitTerminal()).isEqualTo(TakeoutHistoryImportState(
            processed = 1, duplicates = 1, result = TakeoutImportResult.COMPLETED,
        ))
        coVerify(exactly = 1) { history.insertNewListensTransaction(any()) }
        verifyInvalidations(exactly = 1)
    }

    @Test fun completedAndMalformedDocumentsWithoutASaveDoNotInvalidateCaches() = scenario {
        val inputs = listOf(
            "[]" to TakeoutImportResult.COMPLETED,
            json(listOf(record(header = "YouTube"), "{}")) to TakeoutImportResult.COMPLETED,
            "[${record()}" to TakeoutImportResult.FAILED,
        )
        for ((input, expected) in inputs) {
            val document = mockDocument(input)
            every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor
            importer.start(uri)
            assertThat(awaitTerminal().result).isEqualTo(expected)
            assertThat(document.closed.get()).isTrue()
        }
        coVerify(exactly = 0) { history.insertNewListensTransaction(any()) }
        verifyInvalidations(exactly = 0)
    }

    @Test fun cancellationClosesAndUnblocksAProviderRead() = scenario {
        val source = BlockingInputStream()
        val document = mockDocument(source)
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor
        importer.start(uri)
        awaitLatch(source.readEntered)

        importer.cancelAndJoin()

        assertThat(source.closed.count).isEqualTo(0L)
        assertThat(document.closed.get()).isTrue()
        assertThat(importer.state.value).isEqualTo(
            TakeoutHistoryImportState(result = TakeoutImportResult.CANCELLED),
        )
        coVerify(exactly = 0) { history.insertNewListensTransaction(any()) }
        verifyInvalidations(exactly = 0)
    }

    @Test fun cancellationBetweenProgressBoundariesPublishesMixedTailWithoutSavingIt() = scenario {
        val records = List(250) { record(it) } + listOf(record(250), "{}", record(header = "YouTube"))
        val source = BlockingInputStream(prefix = json(records).dropLast(1) + ",{")
        val document = mockDocument(source)
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor
        coEvery { history.insertNewListensTransaction(any()) } returns 137
        importer.start(uri)
        awaitLatch(source.readEntered)
        assertThat(importer.state.value).isEqualTo(TakeoutHistoryImportState(
            running = true, processed = 250, imported = 137, duplicates = 113,
        ))

        importer.cancelAndJoin()

        assertThat(importer.state.value).isEqualTo(TakeoutHistoryImportState(
            processed = 253, imported = 137, duplicates = 113, invalid = 1, ignored = 1,
            result = TakeoutImportResult.CANCELLED,
        ))
        assertThat(document.closed.get()).isTrue()
        coVerify(exactly = 1) { history.insertNewListensTransaction(match { it.size == 250 }) }
        coVerify(exactly = 1) { history.insertNewListensTransaction(any()) }
        verifyInvalidations(exactly = 1)
    }

    @Test fun cancellationSignalsAndUnblocksAProviderOpen() = scenario {
        val openEntered = CountDownLatch(1)
        val openCancelled = CountDownLatch(1)
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } answers {
            thirdArg<CancellationSignal>().setOnCancelListener { openCancelled.countDown() }
            openEntered.countDown()
            awaitLatch(openCancelled)
            throw OperationCanceledException()
        }
        importer.start(uri)
        awaitLatch(openEntered)

        importer.cancelAndJoin()

        assertThat(openCancelled.count).isEqualTo(0L)
        assertThat(importer.state.value).isEqualTo(
            TakeoutHistoryImportState(result = TakeoutImportResult.CANCELLED),
        )
        coVerify(exactly = 0) { history.insertNewListensTransaction(any()) }
        verifyInvalidations(exactly = 0)
    }

    @Test fun pauseJoinsAnInFlightCommitAndRejectsPickerResultsUntilClearFinishes() = scenario {
        val document = mockDocument(json(List(250) { record(it) }))
        val retryUri = Uri.parse("content://takeout.test/after-clear")
        val retry = mockDocument("[]")
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor
        every { resolver.openAssetFileDescriptor(retryUri, "r", any()) } returns retry.descriptor
        val commitEntered = CompletableDeferred<Unit>()
        val allowCommit = gate()
        val committed = AtomicBoolean()
        coEvery { history.insertNewListensTransaction(any()) } coAnswers {
            commitEntered.complete(Unit)
            allowCommit.await()
            committed.set(true)
            137
        }
        importer.start(uri)
        commitEntered.await()
        val clearEntered = CompletableDeferred<Unit>()
        val allowClear = gate()
        val clear = async(start = CoroutineStart.UNDISPATCHED) {
            importer.withImportPaused {
                assertThat(committed.get()).isTrue()
                assertThat(document.closed.get()).isTrue()
                assertThat(importer.state.value).isEqualTo(TakeoutHistoryImportState(
                    processed = 250, imported = 137, duplicates = 113, result = TakeoutImportResult.CANCELLED,
                ))
                verifyInvalidations(exactly = 1)
                clearEntered.complete(Unit)
                allowClear.await()
                "cleared"
            }
        }

        assertThat(clearEntered.isCompleted).isFalse()
        verifyInvalidations(exactly = 0)
        importer.start(retryUri)
        verify(exactly = 0) { resolver.openAssetFileDescriptor(retryUri, any(), any()) }
        allowCommit.complete(Unit)
        clearEntered.await()
        importer.start(retryUri)
        verify(exactly = 0) { resolver.openAssetFileDescriptor(retryUri, any(), any()) }
        verify(exactly = 1) { context.startForegroundService(any()) }
        allowClear.complete(Unit)

        assertThat(clear.await()).isEqualTo("cleared")
        assertThat(importer.state.value).isEqualTo(TakeoutHistoryImportState())
        importer.start(retryUri)
        assertThat(awaitTerminal().result).isEqualTo(TakeoutImportResult.COMPLETED)
        verify(exactly = 1) { resolver.openAssetFileDescriptor(retryUri, "r", any()) }
        coVerify(exactly = 1) { history.insertNewListensTransaction(any()) }
        verifyInvalidations(exactly = 1)
    }

    @Test fun clearFailurePropagatesAndReopensTheStartGate() = scenario {
        val source = BlockingInputStream()
        val document = mockDocument(source)
        val retryUri = Uri.parse("content://takeout.test/retry-clear-failure")
        val retry = mockDocument(json(listOf(record())))
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor
        every { resolver.openAssetFileDescriptor(retryUri, "r", any()) } returns retry.descriptor
        importer.start(uri)
        awaitLatch(source.readEntered)
        val failure = IOException("clear failed")

        val thrown = runCatching {
            importer.withImportPaused<Unit> {
                assertThat(document.closed.get()).isTrue()
                throw failure
            }
        }.exceptionOrNull()

        assertThat(thrown).isSameInstanceAs(failure)
        importer.start(retryUri)
        assertThat(awaitTerminal()).isEqualTo(TakeoutHistoryImportState(
            processed = 1, imported = 1, result = TakeoutImportResult.COMPLETED,
        ))
        verify(exactly = 1) { resolver.openAssetFileDescriptor(retryUri, "r", any()) }
    }

    @Test fun repeatedStartsAndRetriesCannotOverlapAnActiveOrCancellingJob() = scenario {
        val source = BlockingInputStream(holdReadExit = true)
        val blocked = mockDocument(source)
        val retryUri = Uri.parse("content://takeout.test/retry")
        val firstRetry = mockDocument(json(listOf(record())))
        val secondRetry = mockDocument(json(listOf(record())))
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns blocked.descriptor
        every { resolver.openAssetFileDescriptor(retryUri, "r", any()) } returnsMany
            listOf(firstRetry.descriptor, secondRetry.descriptor)
        coEvery { history.insertNewListensTransaction(any()) } returnsMany listOf(1, 0)
        importer.start(uri)
        awaitLatch(source.readEntered)

        repeat(3) { importer.start(retryUri) }
        verify(exactly = 0) { resolver.openAssetFileDescriptor(retryUri, any(), any()) }
        importer.cancel()
        awaitLatch(source.closed)
        assertThat(blocked.closed.get()).isFalse()
        repeat(3) { importer.start(retryUri) }
        verify(exactly = 0) { resolver.openAssetFileDescriptor(retryUri, any(), any()) }
        verify(exactly = 1) { context.startForegroundService(any()) }
        source.allowReadExit.countDown()
        importer.cancelAndJoin()
        assertThat(blocked.closed.get()).isTrue()
        assertThat(importer.state.value.result).isEqualTo(TakeoutImportResult.CANCELLED)

        importer.start(retryUri)
        assertThat(awaitTerminal()).isEqualTo(TakeoutHistoryImportState(
            processed = 1, imported = 1, result = TakeoutImportResult.COMPLETED,
        ))
        assertThat(firstRetry.closed.get()).isTrue()
        importer.start(retryUri)
        assertThat(awaitTerminal()).isEqualTo(TakeoutHistoryImportState(
            processed = 1, duplicates = 1, result = TakeoutImportResult.COMPLETED,
        ))
        assertThat(secondRetry.closed.get()).isTrue()
        verify(exactly = 1) { resolver.openAssetFileDescriptor(uri, "r", any()) }
        verify(exactly = 2) { resolver.openAssetFileDescriptor(retryUri, "r", any()) }
        coVerify(exactly = 2) { history.insertNewListensTransaction(any()) }
    }

    @Test fun cancellationBeforeLazyJobStartsDoesNotLeaveRunningStateAndAllowsRetry() = scenario {
        val document = mockDocument(json(listOf(record())))
        every { resolver.openAssetFileDescriptor(uri, "r", any()) } returns document.descriptor
        every { context.startForegroundService(any()) } answers {
            importer.cancel()
            component
        }

        importer.start(uri)

        assertThat(awaitTerminal()).isEqualTo(
            TakeoutHistoryImportState(result = TakeoutImportResult.CANCELLED),
        )
        verify(exactly = 0) { resolver.openAssetFileDescriptor(any(), any(), any()) }
        verifyInvalidations(exactly = 0)
        every { context.startForegroundService(any()) } returns component
        importer.start(uri)
        assertThat(awaitTerminal().result).isEqualTo(TakeoutImportResult.COMPLETED)
        verify(exactly = 1) { resolver.openAssetFileDescriptor(uri, "r", any()) }
    }

    // Real dispatchers are necessary: the orchestrator owns blocking provider IO on Dispatchers.IO.
    private fun scenario(block: suspend CoroutineScope.() -> Unit) = runTest {
        withContext(Dispatchers.Default) { withTimeout(TIMEOUT_MS) { block() } }
    }

    private suspend fun awaitTerminal(): TakeoutHistoryImportState {
        val state = importer.state.first { !it.running && it.result != TakeoutImportResult.IDLE }
        applicationJob.children.toList().joinAll()
        return state
    }

    private fun verifyInvalidations(exactly: Int) {
        verify(exactly = exactly) { localStats.invalidate() }
        verify(exactly = exactly) { tasteProfile.invalidate() }
        coVerify(exactly = exactly) { wrapped.clearCache() }
    }

    private fun gate() = CompletableDeferred<Unit>().also { gates += it }

    private fun mockDocument(json: String) = mockDocument(ByteArrayInputStream(json.toByteArray(Charsets.UTF_8)))

    private fun mockDocument(source: InputStream): Document {
        streams += source
        // AssetFileDescriptor requires FileInputStream; delegate only its IO, without native file descriptors.
        val input = mockk<FileInputStream>()
        every { input.read() } answers { source.read() }
        every { input.read(any<ByteArray>()) } answers { source.read(firstArg<ByteArray>()) }
        every { input.read(any<ByteArray>(), any(), any()) } answers {
            source.read(firstArg<ByteArray>(), secondArg<Int>(), thirdArg<Int>())
        }
        every { input.available() } answers { source.available() }
        every { input.close() } answers { source.close() }
        val descriptor = mockk<AssetFileDescriptor>()
        val closed = AtomicBoolean()
        every { descriptor.createInputStream() } returns input
        every { descriptor.close() } answers { closed.set(true); source.close() }
        return Document(descriptor, closed)
    }

    private data class Document(val descriptor: AssetFileDescriptor, val closed: AtomicBoolean)

    private class BlockingInputStream(holdReadExit: Boolean = false, prefix: String = "") : InputStream() {
        private val pending = prefix.byteInputStream()
        val readEntered = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val allowReadExit = CountDownLatch(if (holdReadExit) 1 else 0)

        override fun read(): Int = read(ByteArray(1), 0, 1)

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            val count = pending.read(buffer, offset, length)
            if (count >= 0) return count
            readEntered.countDown()
            awaitLatch(closed)
            awaitLatch(allowReadExit)
            throw IOException("Provider stream closed")
        }

        override fun close() { closed.countDown() }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L

        fun awaitLatch(latch: CountDownLatch) {
            assertTrue("Timed out waiting for provider IO", latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS))
        }

        fun json(records: List<String>) = records.joinToString(",", prefix = "[", postfix = "]")

        fun record(index: Int = 0, header: String = "YouTube Music") = """
            {"header":"$header","title":"Watched Test Song","titleUrl":"https://www.youtube.com/watch?v=aB_12-cD345","time":"${Instant.ofEpochSecond(1_700_000_000L + index)}","subtitles":[{"name":"Test Artist - Topic"}]}
        """.trimIndent()
    }
}
