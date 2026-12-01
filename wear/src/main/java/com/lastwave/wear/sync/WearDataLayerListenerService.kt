package com.lastwave.wear.sync

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.lastwave.core.sync.WearCachePreferences
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearPlaylistsPayload
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearStreamResolveResponse
import com.lastwave.core.sync.WearYtAuthPayload
import com.lastwave.core.sync.WearableProtocol
import com.lastwave.wear.WearApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json

private const val TAG = "WearDataLayerListener"

class WearDataLayerListenerService : WearableListenerService() {

    private val json = Json { ignoreUnknownKeys = true }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCapabilityChanged(capabilityInfo: CapabilityInfo) {
        super.onCapabilityChanged(capabilityInfo)
        if (capabilityInfo.name == WearableProtocol.CAPABILITY_PHONE_APP) {
            WearApp.instance.repository.setPhoneConnected(capabilityInfo.nodes.isNotEmpty())
        }
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val repo = WearApp.instance.repository
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val path = event.dataItem.uri.path ?: continue
            val payload = DataMapItem.fromDataItem(event.dataItem).dataMap.getString("payload")
            if (payload.isNullOrBlank()) continue

            runCatching {
                when (path) {
                    WearableProtocol.PATH_PLAYBACK_STATE -> {
                        repo.updatePhonePlaybackState(json.decodeFromString<WearPlaybackState>(payload))
                    }
                    WearableProtocol.PATH_QUEUE_STATE -> {
                        repo.updatePhoneQueue(json.decodeFromString<WearQueuePayload>(payload))
                    }
                    WearableProtocol.PATH_SYNCED_PLAYLISTS -> {
                        repo.updateSyncedPlaylists(json.decodeFromString<WearPlaylistsPayload>(payload).playlists)
                    }
                    WearableProtocol.PATH_YT_AUTH -> {
                        repo.updateYtAuth(json.decodeFromString<WearYtAuthPayload>(payload))
                    }
                    WearableProtocol.PATH_CACHE_SETTINGS -> {
                        val prefs = json.decodeFromString<WearCachePreferences>(payload)
                        serviceScope.launch {
                            WearApp.instance.preferences.setMaxCacheBytes(prefs.maxCacheSizeBytes)
                            WearApp.instance.cacheManager.setMaxCacheLimit(prefs.maxCacheSizeBytes)
                        }
                    }
                    else -> {
                        if (path.startsWith(WearableProtocol.PATH_PLAYLIST_SNAPSHOT_PREFIX)) {
                            val resp = json.decodeFromString<WearPlaylistTracksResponse>(payload)
                            repo.updatePlaylistTracks(resp.playlistId, resp.tracks)
                        }
                    }
                }
            }.onFailure { e ->
                Log.e(TAG, "Error decoding DataItem on $path: ${e.message}")
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        super.onMessageReceived(messageEvent)
        val app = WearApp.instance
        val repo = app.repository
        val path = messageEvent.path
        val dataStr = messageEvent.data.toString(Charsets.UTF_8)

        runCatching {
            when (path) {
                WearableProtocol.PATH_PLAYBACK_MESSAGE -> {
                    if (dataStr.isNotBlank()) {
                        repo.updatePhonePlaybackState(json.decodeFromString<WearPlaybackState>(dataStr))
                    }
                }
                WearableProtocol.PATH_QUEUE_MESSAGE -> {
                    if (dataStr.isNotBlank()) {
                        repo.updatePhoneQueue(json.decodeFromString<WearQueuePayload>(dataStr))
                    }
                }
                WearableProtocol.PATH_PLAYLISTS_RESPONSE -> {
                    if (dataStr.isNotBlank()) {
                        repo.updateSyncedPlaylists(json.decodeFromString<WearPlaylistsPayload>(dataStr).playlists)
                    }
                }
                WearableProtocol.PATH_PLAYLIST_TRACKS_RESPONSE -> {
                    if (dataStr.isNotBlank()) {
                        val resp = json.decodeFromString<WearPlaylistTracksResponse>(dataStr)
                        repo.updatePlaylistTracks(resp.playlistId, resp.tracks)
                    }
                }
                WearableProtocol.PATH_LYRICS_RESPONSE -> {
                    if (dataStr.isNotBlank()) {
                        repo.updateLyrics(json.decodeFromString<WearLyricsPayload>(dataStr))
                    }
                }
                WearableProtocol.PATH_STREAM_RESOLVE_RESPONSE -> {
                    if (dataStr.isNotBlank()) {
                        val resp = json.decodeFromString<WearStreamResolveResponse>(dataStr)
                        app.syncClient.onStreamResolveResponse(resp)
                    }
                }
                WearableProtocol.PATH_YT_AUTH -> {
                    if (dataStr.isNotBlank()) {
                        repo.updateYtAuth(json.decodeFromString<WearYtAuthPayload>(dataStr))
                    }
                }
                WearableProtocol.PATH_CACHE_SETTINGS -> {
                    if (dataStr.isNotBlank()) {
                        val prefs = json.decodeFromString<WearCachePreferences>(dataStr)
                        serviceScope.launch {
                            app.preferences.setMaxCacheBytes(prefs.maxCacheSizeBytes)
                            app.cacheManager.setMaxCacheLimit(prefs.maxCacheSizeBytes)
                        }
                    }
                }
                WearableProtocol.PATH_PING -> {
                    val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (vibrator?.hasVibrator() == true) {
                        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
                    }
                    serviceScope.launch {
                        runCatching {
                            Wearable.getMessageClient(this@WearDataLayerListenerService)
                                .sendMessage(messageEvent.sourceNodeId, WearableProtocol.PATH_PING_ACK, byteArrayOf())
                                .await()
                        }
                    }
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Error handling message on $path: ${e.message}")
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
