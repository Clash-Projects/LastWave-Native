package com.lastwave.wear.sync

import android.util.Log
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearPlaylistsPayload
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearableProtocol
import com.lastwave.wear.WearApp
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WearDataLayerListenerService : WearableListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val path = event.dataItem.uri.path ?: continue
            val map = runCatching { DataMapItem.fromDataItem(event.dataItem).dataMap }.getOrNull() ?: continue
            scope.launch { WearApp.instance.syncClient.receiveData(path, map) }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        receiveWearPayload(WearApp.instance.repository, messageEvent.path, messageEvent.data.toString(Charsets.UTF_8))
    }
}

private val wearJson = Json { ignoreUnknownKeys = true }

internal fun receiveWearPayload(repository: WearPayloadReceiver, path: String, payload: String) {
    if (payload.isBlank()) return
    runCatching {
        when (path) {
            WearableProtocol.PATH_PLAYBACK_MESSAGE, WearableProtocol.PATH_PLAYBACK_STATE ->
                repository.updatePhonePlaybackState(wearJson.decodeFromString<WearPlaybackState>(payload))
            WearableProtocol.PATH_QUEUE_MESSAGE, WearableProtocol.PATH_QUEUE_STATE ->
                repository.updatePhoneQueue(wearJson.decodeFromString<WearQueuePayload>(payload))
            WearableProtocol.PATH_PLAYLISTS_RESPONSE, WearableProtocol.PATH_SYNCED_PLAYLISTS ->
                repository.updateSyncedPlaylists(wearJson.decodeFromString<WearPlaylistsPayload>(payload).playlists)
            WearableProtocol.PATH_PLAYLIST_TRACKS_RESPONSE ->
                repository.updatePlaylistPage(wearJson.decodeFromString<WearPlaylistTracksResponse>(payload))
            WearableProtocol.PATH_LYRICS_RESPONSE ->
                repository.updateLyrics(wearJson.decodeFromString<WearLyricsPayload>(payload))
            else -> if (path.startsWith(WearableProtocol.PATH_PLAYLIST_SNAPSHOT_PREFIX)) {
                repository.updatePlaylistPage(wearJson.decodeFromString<WearPlaylistTracksResponse>(payload))
            }
        }
    }.onFailure { Log.w("WearDataLayerListener", "Invalid phone payload on $path", it) }
}

interface WearPayloadReceiver {
    fun updatePhonePlaybackState(state: WearPlaybackState)
    fun updatePhoneQueue(queue: WearQueuePayload)
    fun updateSyncedPlaylists(playlists: List<com.lastwave.core.sync.WearPlaylistItem>)
    fun updatePlaylistPage(page: WearPlaylistTracksResponse)
    fun updateLyrics(payload: WearLyricsPayload)
}
