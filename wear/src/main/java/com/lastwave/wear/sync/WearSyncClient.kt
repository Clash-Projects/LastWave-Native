package com.lastwave.wear.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.core.sync.WearLyricsRequest
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearPlaylistTracksRequest
import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearPlaylistsPayload
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearStreamResolveRequest
import com.lastwave.core.sync.WearStreamResolveResponse
import com.lastwave.core.sync.WearYtAuthPayload
import com.lastwave.core.sync.WearableProtocol
import com.lastwave.wear.data.WearRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "WearSyncClient"

class WearSyncClient(
    context: Context,
    private val repository: WearRepository,
) {
    private val messageClient = Wearable.getMessageClient(context)
    private val capabilityClient = Wearable.getCapabilityClient(context)
    private val nodeClient = Wearable.getNodeClient(context)
    private val dataClient = Wearable.getDataClient(context)
    private val json = Json { ignoreUnknownKeys = true }

    private val pendingStreamResolutions = ConcurrentHashMap<String, CompletableDeferred<WearStreamResolveResponse>>()

    suspend fun loadCachedDataItems() = withContext(Dispatchers.IO) {
        runCatching {
            val buffer = dataClient.getDataItems(Uri.parse("wear://*${WearableProtocol.PATH_PLAYBACK_STATE}")).await()
            buffer.use { items ->
                for (item in items) {
                    val payload = DataMapItem.fromDataItem(item).dataMap.getString("payload") ?: continue
                    if (payload.isNotBlank()) {
                        repository.updatePhonePlaybackState(json.decodeFromString<WearPlaybackState>(payload))
                    }
                }
            }
        }
        runCatching {
            val buffer = dataClient.getDataItems(Uri.parse("wear://*${WearableProtocol.PATH_QUEUE_STATE}")).await()
            buffer.use { items ->
                for (item in items) {
                    val payload = DataMapItem.fromDataItem(item).dataMap.getString("payload") ?: continue
                    if (payload.isNotBlank()) {
                        repository.updatePhoneQueue(json.decodeFromString<WearQueuePayload>(payload))
                    }
                }
            }
        }
        runCatching {
            val buffer = dataClient.getDataItems(Uri.parse("wear://*${WearableProtocol.PATH_SYNCED_PLAYLISTS}")).await()
            buffer.use { items ->
                for (item in items) {
                    val payload = DataMapItem.fromDataItem(item).dataMap.getString("payload") ?: continue
                    if (payload.isNotBlank()) {
                        repository.updateSyncedPlaylists(json.decodeFromString<WearPlaylistsPayload>(payload).playlists)
                    }
                }
            }
        }
        runCatching {
            val buffer = dataClient.getDataItems(
                Uri.parse("wear://*${WearableProtocol.PATH_PLAYLIST_SNAPSHOT_PREFIX}"),
                DataClient.FILTER_PREFIX,
            ).await()
            buffer.use { items ->
                for (item in items) {
                    val payload = DataMapItem.fromDataItem(item).dataMap.getString("payload") ?: continue
                    if (payload.isNotBlank()) {
                        val resp = json.decodeFromString<WearPlaylistTracksResponse>(payload)
                        repository.updatePlaylistTracks(resp.playlistId, resp.tracks)
                    }
                }
            }
        }
        runCatching {
            val buffer = dataClient.getDataItems(Uri.parse("wear://*${WearableProtocol.PATH_YT_AUTH}")).await()
            buffer.use { items ->
                for (item in items) {
                    val payload = DataMapItem.fromDataItem(item).dataMap.getString("payload") ?: continue
                    if (payload.isNotBlank()) {
                        repository.updateYtAuth(json.decodeFromString<WearYtAuthPayload>(payload))
                    }
                }
            }
        }
    }

    suspend fun getConnectedPhoneNodes(): Set<Node> = withContext(Dispatchers.IO) {
        val capNodes = runCatching {
            capabilityClient.getCapability(
                WearableProtocol.CAPABILITY_PHONE_APP,
                CapabilityClient.FILTER_REACHABLE,
            ).await().nodes
        }.getOrNull().orEmpty()

        val nodes = capNodes.ifEmpty {
            runCatching { nodeClient.connectedNodes.await().toSet() }.getOrElse { emptySet() }
        }
        repository.setPhoneConnected(nodes.isNotEmpty())
        nodes
    }

    suspend fun refreshPhoneConnection(): Boolean {
        return getConnectedPhoneNodes().isNotEmpty()
    }

    suspend fun sendCommand(command: PlaybackCommand): Boolean = withContext(Dispatchers.IO) {
        val nodes = getConnectedPhoneNodes()
        if (nodes.isEmpty()) return@withContext false
        val bytes = json.encodeToString(command).toByteArray(Charsets.UTF_8)
        var sent = false
        for (node in nodes) {
            runCatching {
                messageClient.sendMessage(node.id, WearableProtocol.PATH_COMMAND, bytes).await()
                sent = true
            }
        }
        sent
    }

    suspend fun requestFullState(): Boolean = sendEmptyMessage(WearableProtocol.PATH_STATE_REQUEST)

    suspend fun requestPlaylists(): Boolean = sendEmptyMessage(WearableProtocol.PATH_PLAYLISTS_REQUEST)

    suspend fun requestPlaylistTracks(playlistId: String): Boolean = withContext(Dispatchers.IO) {
        val nodes = getConnectedPhoneNodes()
        if (nodes.isEmpty()) return@withContext false
        val bytes = json.encodeToString(WearPlaylistTracksRequest(playlistId)).toByteArray(Charsets.UTF_8)
        var sent = false
        for (node in nodes) {
            runCatching {
                messageClient.sendMessage(node.id, WearableProtocol.PATH_PLAYLIST_TRACKS_REQUEST, bytes).await()
                sent = true
            }
        }
        sent
    }

    suspend fun requestLyrics(
        songId: String,
        title: String,
        artist: String,
        album: String? = null,
        durationSec: Int? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val nodes = getConnectedPhoneNodes()
        if (nodes.isEmpty()) return@withContext false
        val req = WearLyricsRequest(
            songId = songId,
            title = title,
            artist = artist,
            album = album,
            durationSec = durationSec,
        )
        val bytes = json.encodeToString(req).toByteArray(Charsets.UTF_8)
        var sent = false
        for (node in nodes) {
            runCatching {
                messageClient.sendMessage(node.id, WearableProtocol.PATH_LYRICS_REQUEST, bytes).await()
                sent = true
            }
        }
        sent
    }

    suspend fun resolveStream(
        songId: String,
        title: String = "",
        artist: String = "",
        timeoutMs: Long = 10_000L,
    ): WearStreamResolveResponse? = withContext(Dispatchers.IO) {
        val nodes = getConnectedPhoneNodes()
        if (nodes.isEmpty()) {
            Log.w(TAG, "No phone connected to resolve stream for $songId")
            return@withContext null
        }

        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<WearStreamResolveResponse>()
        pendingStreamResolutions[requestId] = deferred

        val req = WearStreamResolveRequest(
            requestId = requestId,
            songId = songId,
            title = title,
            artist = artist,
        )
        val bytes = json.encodeToString(req).toByteArray(Charsets.UTF_8)

        try {
            for (node in nodes) {
                runCatching {
                    messageClient.sendMessage(node.id, WearableProtocol.PATH_STREAM_RESOLVE_REQUEST, bytes).await()
                }
            }
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            pendingStreamResolutions.remove(requestId)
        }
    }

    fun onStreamResolveResponse(response: WearStreamResolveResponse) {
        pendingStreamResolutions[response.requestId]?.complete(response)
    }

    private suspend fun sendEmptyMessage(path: String): Boolean = withContext(Dispatchers.IO) {
        val nodes = getConnectedPhoneNodes()
        if (nodes.isEmpty()) return@withContext false
        var sent = false
        for (node in nodes) {
            runCatching {
                messageClient.sendMessage(node.id, path, byteArrayOf()).await()
                sent = true
            }
        }
        sent
    }
}
