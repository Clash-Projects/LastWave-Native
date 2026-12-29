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
)

/**
 * True when [saved] is [queue], or [queue] before it grew. A radio appends songs all session long;
 * matching equal lengths only turned every batch into another card for the same queue.
 */
internal fun isSamePreviewQueue(saved: List<PlayableTrack>, queue: List<PlayableTrack>): Boolean =
    saved.size <= queue.size && saved.indices.all { index ->
        val a = saved[index]
        val b = queue[index]
        a.mediaType == b.mediaType && normalizedDiscoveryKey(a.title, a.artist) == normalizedDiscoveryKey(b.title, b.artist)
    }

@Singleton
class PreviewQueueRepository @Inject constructor(
    @ApplicationContext context: Context,
    applicationScope: CoroutineScope,
) {
    private data class Update(val tracks: List<PlayableTrack>, val sourceLabel: String, val currentIndex: Int)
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
                val existing = _previewQueues.value.firstOrNull { isSamePreviewQueue(it.tracks, tracks) }
                val first = tracks.first()
                val title = update.sourceLabel.takeIf { it.isNotBlank() && it != "LastWave" && it != "Home" }
                    ?: "${first.title} & more"
                val entry = PreviewQueue(
                    id = existing?.id ?: UUID.randomUUID().toString(),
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
    fun recordQueue(tracks: List<PlayableTrack>, sourceLabel: String = "Queue", currentIndex: Int = 0) {
        if (tracks.size < 2) return
        val update = Update(tracks, sourceLabel, currentIndex.coerceIn(tracks.indices))
        if (lastUpdate == update) return
        lastUpdate = update
        updates.trySend(update)
    }
}
