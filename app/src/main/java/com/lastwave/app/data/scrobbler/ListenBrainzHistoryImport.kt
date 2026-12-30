package com.lastwave.app.data.scrobbler

import android.content.Context
import androidx.lifecycle.ViewModel
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.insertNewListens
import com.lastwave.app.data.local.db.listeningEventId
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.repository.HomeTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull


data class HistoryImportState(
    val running: Boolean = false,
    val imported: Int = 0,
    val message: String? = null,
)

/** Polls only the export job; history is read once from its ZIP, not paginated. */
internal suspend fun awaitListenBrainzExport(
    initial: ListenBrainzExportTask,
    fetch: suspend (ListenBrainzExportTask) -> ListenBrainzExportTask,
    onWaiting: (ListenBrainzExportTask) -> Unit = {},
    pause: suspend (Long) -> Unit = { delay(it) },
    attempts: Int = 40,
): ListenBrainzExportTask? {
    var task = initial
    repeat(attempts) {
        currentCoroutineContext().ensureActive()
        if (task.ready) return task
        if (task.failed) throw ExportFailed()
        onWaiting(task)
        pause(15_000L)
        task = fetch(task)
    }
    if (task.failed) throw ExportFailed()
    return task.takeIf { it.ready }
}

internal fun exportCheckpointKey(account: ScrobblerAccount): String = "export." + listeningEventId(
    "checkpoint", normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER), 0L,
    account.user.lowercase(Locale.ROOT),
)

@Singleton
class ListenBrainzHistoryImport @Inject constructor(
    @ApplicationContext context: Context,
    private val exports: ListenBrainzExportClient,
    private val dao: ListeningHistoryDao,
    private val legacyStats: SongPlayStatsDao,
    private val applicationScope: CoroutineScope,
) {
    private val checkpoints = context.getSharedPreferences("listening_history_import", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(HistoryImportState())
    val state = _state.asStateFlow()
    private var job: Job? = null

    suspend fun clear() {
        job?.cancelAndJoin()
        dao.clearAll()
        legacyStats.clearAll()
        checkpoints.edit().clear().commit()
        _state.value = HistoryImportState()
    }

    /** Quickly saves already-fetched dated ListenBrainz tracks to local device history without waiting for a ZIP export. */
    suspend fun syncRecentTracks(account: ScrobblerAccount, tracks: List<HomeTrack>): Int {
        if (!account.connected || account.user.isBlank() || tracks.isEmpty()) return 0
        val sourceAccount = "${normalizeServer(account.server, ListenBrainzClient.DEFAULT_SERVER)}|${account.user.lowercase(Locale.ROOT)}"
        val entities = tracks.mapNotNull { track ->
            val timestamp = track.timestampMillis?.takeIf { it > 0L } ?: return@mapNotNull null
            if (track.name.isBlank()) return@mapNotNull null
            val key = listeningTrackKey(track.name, track.artist)
            ListeningHistoryEntity(
                eventId = listeningEventId("listenbrainz", sourceAccount, timestamp, key),
                trackKey = key,
                title = track.name,
                artist = track.artist,
                album = track.album,
                listenedAtMillis = timestamp,
                durationMs = track.durationMs.coerceAtLeast(0L),
                source = "listenbrainz",
                sourceAccount = sourceAccount,
            )
        }
        if (entities.isEmpty()) return 0
        return dao.insertNewListens(entities)
    }

    @Synchronized
    fun start(account: ScrobblerAccount) {
        if (job?.isActive == true || !account.connected) return
        if (account.user.isBlank()) {
            _state.value = HistoryImportState(message = "Reconnect ListenBrainz before importing your history.")
            return
        }
        val key = exportCheckpointKey(account)
        if (checkpoints.getLong("$key.retry", 0L) > System.currentTimeMillis()) {
            _state.value = HistoryImportState(message = "Import paused: ListenBrainz asked us to wait. Your saved export will resume when its rate limit resets.")
            return
        }
        _state.value = HistoryImportState(running = true, message = "Requesting your ListenBrainz history export")
        job = applicationScope.launch(Dispatchers.IO) {
            var imported = 0
            try {
                for (attempt in 0..1) {
                    val stored = checkpoints.getString(key, null)?.split('|')
                    val saved = stored?.takeIf { it.size == 2 && it[0] in setOf("user-export", "export") }
                        ?.let { ListenBrainzExportTask(it[1], api = it[0]) }
                    try {
                        val requested = if (saved != null) exports.status(account, saved) else exports.request(account).also {
                            checkpoints.edit().putString(key, "${it.api}|${it.id}").commit()
                        }
                        val ready = withTimeoutOrNull(10 * 60_000L) {
                            awaitListenBrainzExport(requested,
                                fetch = { exports.status(account, it) },
                                onWaiting = {
                                    _state.value = HistoryImportState(true, imported,
                                        "ListenBrainz is preparing your history export. You can leave this screen while it works.")
                                },
                            )
                        }
                        if (ready == null) {
                            _state.value = HistoryImportState(false, imported,
                                "Import paused: your export is still being prepared. Tap Resume import later; the request is saved.")
                            return@launch
                        }
                        _state.value = HistoryImportState(true, imported, "Downloading your history export and saving listens on this device")
                        val result = exports.download(account, ready) { batch, processed ->
                            val added = dao.insertNewListens(batch)
                            imported += added
                            _state.value = HistoryImportState(true, imported, "$processed listens checked · $imported new listens saved")
                            added
                        }
                        checkpoints.edit().remove(key).remove("$key.retry").commit()
                        val skipped = if (result.skipped > 0) " ${result.skipped} records had missing metadata and could not be imported." else ""
                        _state.value = HistoryImportState(false, imported,
                            "Export imported: $imported new listens saved. Open Local statistics to see your history.$skipped")
                        return@launch
                    } catch (expired: ExportUnavailable) {
                        checkpoints.edit().remove(key).commit()
                        if (attempt == 1) throw expired
                        _state.value = HistoryImportState(true, imported, "The saved export expired. Requesting a fresh export")
                    }
                }
            } catch (limited: ExportRateLimited) {
                checkpoints.edit().putLong("$key.retry", System.currentTimeMillis() + limited.retryAfterMs).commit()
                _state.value = HistoryImportState(false, imported,
                    "Import paused: ListenBrainz asked us to wait before retrying. Your export and saved listens are safe.")
            } catch (failed: ExportFailed) {
                checkpoints.edit().remove(key).commit()
                _state.value = HistoryImportState(false, imported,
                    "Import paused: ListenBrainz could not prepare the export. Tap Resume import to request a new one.")
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                _state.value = HistoryImportState(false, imported,
                    "Import paused. Your export request and saved listens are safe; tap Resume import to continue.")
            }
        }
    }
}

@HiltViewModel
class ListenBrainzImportViewModel @Inject constructor(
    private val importer: ListenBrainzHistoryImport,
) : ViewModel() {
    val state = importer.state
    fun start(account: ScrobblerAccount) = importer.start(account)
}
