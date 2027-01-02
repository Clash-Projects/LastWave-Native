package com.lastwave.wear.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.core.sync.WearLikeRequest
import com.lastwave.core.sync.WearLyricsRequest
import com.lastwave.core.sync.WearPlaylistTracksRequest
import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearVisibility
import com.lastwave.core.sync.WearableProtocol
import com.lastwave.wear.data.WearRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun wearDataUriString(path: String): String =
    "wear:${if (path.startsWith("/")) path else "/$path"}"

internal fun wearDataUri(path: String): Uri = Uri.parse(wearDataUriString(path))

class WearSyncClient(context: Context, private val repository: WearRepository) {
    private val messageClient = Wearable.getMessageClient(context)
    private val capabilityClient = Wearable.getCapabilityClient(context)
    private val nodeClient = Wearable.getNodeClient(context)
    private val dataClient = Wearable.getDataClient(context)
    private val artworkCache = WearArtworkCache(context, repository)
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val visibilityMutex = Mutex()
    @Volatile private var visible = false
    private var listening = false
    private val capabilityListener = CapabilityClient.OnCapabilityChangedListener { capability ->
        if (capability.name == WearableProtocol.CAPABILITY_PHONE_APP) onPhoneCapabilityChanged(capability)
    }

    suspend fun setVisible(isVisible: Boolean) {
        visible = isVisible
        // Activity teardown must not cancel the final unsubscribe message.
        scope.launch {
            visibilityMutex.withLock {
                if (visible != isVisible) return@withLock
                if (isVisible) {
                    if (!listening) {
                        listening = attempt {
                            capabilityClient.addListener(capabilityListener, WearableProtocol.CAPABILITY_PHONE_APP).await()
                            true
                        } ?: false
                    }
                    loadCachedDataItems()
                    resync()
                } else {
                    send(WearableProtocol.PATH_VISIBILITY, json.encodeToString(WearVisibility(false)))
                    if (listening) {
                        attempt { capabilityClient.removeListener(capabilityListener).await() }
                        listening = false
                    }
                }
            }
        }.join()
    }

    private fun onPhoneCapabilityChanged(capability: CapabilityInfo) {
        repository.setPhoneConnected(capability.nodes.isNotEmpty())
        if (visible && capability.nodes.isNotEmpty()) scope.launch { visibilityMutex.withLock { resync() } }
    }

    private suspend fun resync() {
        if (!visible) return
        Log.i(TAG, "Resyncing state and playlists with phone")
        if (repository.syncedPlaylists.value.isEmpty()) {
            repository.setSyncingPlaylists(true)
        }
        val sent = requestFullState()
        if (!sent) {
            repository.setSyncingPlaylists(false)
            repository.setSyncError("Phone app not reachable. Make sure LastWave is installed on your phone.")
        } else {
            schedulePlaylistSyncTimeout()
        }
    }

    suspend fun loadCachedDataItems() {
        val paths = listOf(
            WearableProtocol.PATH_PLAYBACK_STATE,
            WearableProtocol.PATH_QUEUE_STATE,
            WearableProtocol.PATH_SYNCED_PLAYLISTS,
            WearableProtocol.PATH_PLAYLIST_SNAPSHOT_PREFIX,
        )
        for (path in paths) {
            attempt("loadCachedDataItems($path)") {
                val items = dataClient.getDataItems(wearDataUri(path), DataClient.FILTER_PREFIX).await()
                items.use { buffer ->
                    val snapshots = mutableListOf<Triple<Int, String, DataMap>>()
                    for (item in buffer) {
                        val itemPath = item.uri.path.orEmpty()
                        val map = DataMapItem.fromDataItem(item).dataMap
                        if (path == WearableProtocol.PATH_PLAYLIST_SNAPSHOT_PREFIX) {
                            val offset = map.getString("payload")?.let {
                                runCatching { json.decodeFromString<WearPlaylistTracksResponse>(it).offset }
                                    .getOrDefault(Int.MAX_VALUE)
                            } ?: Int.MAX_VALUE
                            snapshots += Triple(offset, itemPath, map)
                        } else {
                            receiveData(itemPath, map)
                        }
                    }
                    snapshots.sortedBy { it.first }.forEach { (_, itemPath, map) -> receiveData(itemPath, map) }
                }
            }
        }
    }
    internal fun receiveDataEvent(path: String, map: DataMap) {
        val payload = map.getString("payload") ?: return
        // Apply metadata before the listener callback returns; assets can finish independently.
        receiveWearPayload(repository, path, payload)
        scope.launch { attempt { artworkCache.receive(path, map, payload) } }
    }

    internal suspend fun receiveData(path: String, map: DataMap) {
        val payload = map.getString("payload") ?: return
        receiveWearPayload(repository, path, payload)
        attempt { artworkCache.receive(path, map, payload) }
    }

    private suspend fun connectedPhoneNodes(): Set<Node> {
        val capabilityNodes = attempt("getCapability") {
            capabilityClient.getCapability(WearableProtocol.CAPABILITY_PHONE_APP, CapabilityClient.FILTER_REACHABLE)
                .await().nodes
        }.orEmpty()
        val nodes = if (capabilityNodes.isNotEmpty()) {
            capabilityNodes
        } else {
            // Fallback to raw connected nodes if capability advertisement hasn't propagated yet.
            attempt("connectedNodes") {
                nodeClient.connectedNodes.await().toSet()
            }.orEmpty()
        }
        repository.setPhoneConnected(nodes.isNotEmpty())
        return nodes
    }

    suspend fun sendCommand(command: PlaybackCommand): Boolean =
        sendRequest(WearableProtocol.PATH_COMMAND, json.encodeToString(command))

    suspend fun requestFullState(): Boolean = if (visible) {
        send(WearableProtocol.PATH_VISIBILITY, json.encodeToString(WearVisibility(true)))
    } else send(WearableProtocol.PATH_STATE_REQUEST)

    suspend fun requestPlaylists(): Boolean {
        repository.setSyncingPlaylists(true)
        val sent = sendRequest(WearableProtocol.PATH_PLAYLISTS_REQUEST)
        if (!sent) {
            repository.setSyncingPlaylists(false)
            repository.setSyncError("Could not reach phone to load playlists.")
        } else {
            schedulePlaylistSyncTimeout()
        }
        return sent
    }

    suspend fun requestPlaylistTracks(playlistId: String, offset: Int = 0): Boolean {
        repository.setPlaylistLoading(playlistId, true)
        val sent = sendRequest(WearableProtocol.PATH_PLAYLIST_TRACKS_REQUEST,
            json.encodeToString(WearPlaylistTracksRequest(playlistId, offset.coerceAtLeast(0))))
        if (!sent) {
            repository.setPlaylistLoading(playlistId, false)
            repository.setSyncError("Could not reach phone to load tracks.")
        } else {
            scope.launch {
                delay(10_000L)
                if (playlistId in repository.loadingPlaylistIds.value) {
                    repository.setPlaylistLoading(playlistId, false)
                    if (repository.playlistTracks.value[playlistId].isNullOrEmpty()) {
                        repository.setSyncError("Timed out waiting for tracks from phone.")
                    }
                }
            }
        }
        return sent
    }

    fun prefetchPlaylistTracksIfNeeded() {
        if (!repository.isPhoneConnected.value) return
        val missing = repository.syncedPlaylists.value
            .filter { repository.playlistTracks.value[it.id] == null }
            .take(5)
        if (missing.isEmpty()) return
        scope.launch {
            for (playlist in missing) {
                if (!repository.isPhoneConnected.value) break
                if (repository.playlistTracks.value[playlist.id] != null) continue
                requestPlaylistTracks(playlist.id, offset = 0)
                delay(350L)
            }
        }
    }

    private fun schedulePlaylistSyncTimeout() {
        scope.launch {
            delay(8_000L)
            if (repository.isSyncingPlaylists.value) {
                repository.setSyncingPlaylists(false)
                if (repository.syncedPlaylists.value.isEmpty()) {
                    repository.setSyncError("Phone didn't respond. Open LastWave on your phone and tap Retry.")
                }
            }
        }
    }

    /** Only the phone knows what is liked. [toggle] changes it first. */
    suspend fun requestLike(songId: String, title: String, artist: String, toggle: Boolean = false): Boolean =
        sendRequest(WearableProtocol.PATH_LIKE_REQUEST, json.encodeToString(WearLikeRequest(songId, title, artist, toggle)))

    suspend fun requestLyrics(
        songId: String,
        title: String,
        artist: String,
        album: String? = null,
        durationSec: Int? = null,
        positionMs: Long = 0L,
    ): Boolean = sendRequest(WearableProtocol.PATH_LYRICS_REQUEST, json.encodeToString(
        WearLyricsRequest(songId, title, artist, album, durationSec, positionMs.coerceAtLeast(0L)),
    ))

    private suspend fun sendRequest(path: String, payload: String = ""): Boolean = visibilityMutex.withLock {
        // Any visible request must recover observers lost when the phone process restarted.
        if (visible) send(WearableProtocol.PATH_VISIBILITY, json.encodeToString(WearVisibility(true)))
        send(path, payload)
    }

    private suspend fun send(path: String, payload: String = ""): Boolean {
        val phone = connectedPhoneNodes().sortedByDescending { it.isNearby }.firstOrNull() ?: return false
        val sent = attempt {
            messageClient.sendMessage(phone.id, path, payload.toByteArray(Charsets.UTF_8)).await()
            true
        } ?: false
        if (!sent) repository.setPhoneConnected(false)
        return sent
    }

    private suspend fun <T> attempt(label: String = "operation", block: suspend () -> T): T? = try {
        block()
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Phone sync unavailable ($label)", e)
        null
    }

    private companion object {
        const val TAG = "WearSyncClient"
    }
}
