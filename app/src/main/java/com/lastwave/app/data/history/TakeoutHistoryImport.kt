package com.lastwave.app.data.history

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.insertNewListens
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TakeoutImportResult { IDLE, COMPLETED, CANCELLED, FAILED }

data class TakeoutHistoryImportState(
    val running: Boolean = false,
    val processed: Int = 0,
    val imported: Int = 0,
    val duplicates: Int = 0,
    val invalid: Int = 0,
    val ignored: Int = 0,
    val result: TakeoutImportResult = TakeoutImportResult.IDLE,
)

/** Owns the user-started import beyond the settings screen; the foreground service observes it. */
@Singleton
class TakeoutHistoryImport @Inject constructor(
    @ApplicationContext private val context: Context,
    private val history: ListeningHistoryDao,
    private val applicationScope: CoroutineScope,
    private val tasteProfile: dagger.Lazy<com.lastwave.app.data.generate.TasteProfileProvider>,
    private val wrapped: dagger.Lazy<com.lastwave.app.data.wrapped.WrappedRepository>,
    private val localStats: dagger.Lazy<com.lastwave.app.data.repository.LocalStatsRepository>,
) {
    private val lock = Any()
    private val _state = MutableStateFlow(TakeoutHistoryImportState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private var pauses = 0

    fun start(uri: Uri) {
        synchronized(lock) {
            if (pauses > 0 || job?.isCompleted == false) return
            _state.value = TakeoutHistoryImportState(running = true)
            val next = applicationScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) { runImport(uri) }
            job = next
            next.invokeOnCompletion { cause ->
                synchronized(lock) {
                    if (job === next) {
                        // A lazy job cancelled before its body starts never reaches runImport's catch.
                        if (_state.value.running) {
                            _state.value = _state.value.copy(
                                running = false,
                                result = if (cause is CancellationException) TakeoutImportResult.CANCELLED else TakeoutImportResult.FAILED,
                            )
                        }
                        job = null
                    }
                }
            }
            try {
                ContextCompat.startForegroundService(context, Intent(context, TakeoutHistoryImportService::class.java))
                next.start()
            } catch (_: Exception) {
                _state.value = TakeoutHistoryImportState(result = TakeoutImportResult.FAILED)
                next.cancel()
            }
        }
    }

    fun cancel() {
        synchronized(lock) { job?.cancel() }
    }

    suspend fun cancelAndJoin() {
        val current = synchronized(lock) { job }
        current?.cancelAndJoin()
    }

    /** Holds off new picker results until the entire clear-data operation has finished. */
    suspend fun <T> withImportPaused(block: suspend () -> T): T {
        val current = synchronized(lock) {
            pauses++
            job
        }
        try {
            current?.cancelAndJoin()
            val result = block()
            _state.value = TakeoutHistoryImportState()
            return result
        } finally {
            synchronized(lock) { pauses-- }
        }
    }

    private suspend fun runImport(uri: Uri) {
        var savedBatch = false
        var result = TakeoutImportResult.FAILED
        try {
            readDocument(uri) { input ->
                importTakeoutHistory(input, save = { batch ->
                    currentCoroutineContext().ensureActive()
                    // Finish the bounded transaction and publish its count even if Cancel arrives mid-write.
                    withContext(NonCancellable) {
                        val added = history.insertNewListens(batch)
                        savedBatch = true
                        val progress = _state.value
                        _state.value = progress.copy(
                            imported = progress.imported + added,
                            duplicates = progress.duplicates + batch.size - added,
                        )
                        added
                    }
                }, onProgress = { progress ->
                    _state.value = TakeoutHistoryImportState(
                        running = true,
                        processed = progress.processed,
                        imported = progress.imported,
                        duplicates = progress.duplicates,
                        invalid = progress.invalid,
                        ignored = progress.ignored,
                    )
                })
            }
            currentCoroutineContext().ensureActive()
            result = TakeoutImportResult.COMPLETED
        } catch (cancelled: CancellationException) {
            result = TakeoutImportResult.CANCELLED
            throw cancelled
        } catch (_: Exception) {
            // Closing a blocked provider read on cancellation can surface as an IOException.
            if (!currentCoroutineContext().isActive) {
                result = TakeoutImportResult.CANCELLED
                currentCoroutineContext().ensureActive()
            }
        } finally {
            withContext(NonCancellable) {
                if (savedBatch) {
                    // A duplicate-only batch can still have supplied missing IDs or durations.
                    try {
                        localStats.get().invalidate()
                        tasteProfile.get().invalidate()
                        wrapped.get().clearCache()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        android.util.Log.w("TakeoutHistoryImport", "Couldn't invalidate history caches (${error.javaClass.simpleName})")
                    }
                }
                _state.value = _state.value.copy(running = false, result = result)
            }
        }
    }

    private suspend fun <T> readDocument(uri: Uri, consume: suspend (InputStream) -> T): T = coroutineScope {
        if (uri.scheme != "content") throw IOException("A document URI is required")
        val signal = CancellationSignal()
        val stream = AtomicReference<InputStream?>()
        // Coroutine cancellation alone does not unblock a document provider's open/read calls.
        val closeOnCancel = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                signal.cancel()
                runCatching { stream.getAndSet(null)?.close() }
            }
        }
        try {
            val document = context.contentResolver.openAssetFileDescriptor(uri, "r", signal)
                ?: throw IOException("The document could not be opened")
            document.use {
                it.createInputStream().use { input ->
                    stream.set(input)
                    currentCoroutineContext().ensureActive()
                    consume(input)
                }
            }
        } finally {
            withContext(NonCancellable) { closeOnCancel.cancelAndJoin() }
        }
    }
}
