package com.lastwave.app.data.queue

import android.content.Context
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.persistable
import com.lastwave.app.util.normalizedDiscoveryKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

const val NOW_PLAYING_QUEUE_ID = "now_playing"

@Serializable
data class PreviewQueue(
    val id: String,
    val title: String,
    val timestamp: Long,
    val tracks: List<PlayableTrack>,
    val artworkUrl: String? = null,
    val currentIndex: Int = 0,
    val sessionId: String = "",
)

internal fun samePreviewTracks(first: List<PlayableTrack>, second: List<PlayableTrack>): Boolean =
    first.size == second.size && first.indices.all { index ->
        val a = first[index]
        val b = second[index]
        a.mediaType == b.mediaType && normalizedDiscoveryKey(a.title, a.artist) == normalizedDiscoveryKey(b.title, b.artist)
    }

@Singleton
class PreviewQueueRepository @Inject constructor(
    @ApplicationContext context: Context,
    applicationScope: CoroutineScope,
) {
    private data class Update(val tracks: List<PlayableTrack>, val sourceLabel: String, val currentIndex: Int, val sessionId: String)
    private val updates = Channel<Update>(Channel.UNLIMITED)
    private var lastUpdate: Update? = null
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(context.filesDir, "preview_queues.json")
    private val _previewQueues = MutableStateFlow<List<PreviewQueue>>(emptyList())
    val previewQueues: StateFlow<List<PreviewQueue>> = _previewQueues.asStateFlow()

    init {
        // One writer loads before accepting updates, so startup cannot overwrite a new queue.
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                if (file.exists()) _previewQueues.value = json.decodeFromString<List<PreviewQueue>>(file.readText())
            }.onFailure { android.util.Log.w("PreviewQueueRepo", "Failed to load preview queues", it) }
            for (update in updates) {
                val tracks = update.tracks.take(1500).map { it.persistable() }
                // Track identity changes on insert, removal, enrichment, radio growth and shuffle.
                // Match the live session first. Legacy snapshots and resumed queues can match by order.
                val existing = _previewQueues.value.firstOrNull {
                    update.sessionId.isNotEmpty() && it.sessionId == update.sessionId
                } ?: _previewQueues.value.firstOrNull { samePreviewTracks(it.tracks, tracks) }
                if (existing == null && tracks.size < 2) continue
                val first = tracks.first()
                val title = update.sourceLabel.takeIf { it.isNotBlank() && it != "LastWave" && it != "Home" }
                    ?: "${first.title} & more"
                val entry = PreviewQueue(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    sessionId = update.sessionId,
                    title = title,
                    timestamp = System.currentTimeMillis(),
                    tracks = tracks,
                    artworkUrl = tracks.getOrNull(update.currentIndex)?.artworkUrl
                        ?: tracks.firstNotNullOfOrNull { it.artworkUrl?.takeIf(String::isNotBlank) },
                    currentIndex = update.currentIndex.coerceIn(tracks.indices),
                )
                val queues = (listOf(entry) + _previewQueues.value.filterNot { it.id == entry.id }).take(8)
                _previewQueues.value = queues
                runCatching { file.writeText(json.encodeToString(queues)) }
                    .onFailure { android.util.Log.w("PreviewQueueRepo", "Failed to save preview queues", it) }
            }
        }
    }

    @Synchronized
    fun recordQueue(tracks: List<PlayableTrack>, sourceLabel: String = "Queue", currentIndex: Int = 0, sessionId: String = "") {
        if (tracks.isEmpty()) return
        val update = Update(tracks, sourceLabel, currentIndex.coerceIn(tracks.indices), sessionId)
        if (lastUpdate == update) return
        lastUpdate = update
        updates.trySend(update)
    }
}
