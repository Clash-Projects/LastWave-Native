package com.lastwave.app.sync

import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.lastwave.core.sync.*
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

@AndroidEntryPoint
class PhoneWearableListenerService : WearableListenerService() {
    @Inject lateinit var bridgeProvider: Lazy<PhoneWearableBridge>
    private val json = Json { ignoreUnknownKeys = true }

    override fun onMessageReceived(event: MessageEvent) {
        if (!event.path.startsWith("/lastwave/") || event.data.size > 90_000) return
        // WearableListenerService invokes this on its worker; finish before returning
        // so Play services keeps the process alive even when the phone UI is closed.
        runBlocking {
            withTimeoutOrNull(12_000) {
                try {
                    val bridge = bridgeProvider.get()
                    if (!bridge.isWatch(event.sourceNodeId)) return@withTimeoutOrNull
                    val raw = event.data.toString(Charsets.UTF_8)
                    when (event.path) {
                        WearableProtocol.PATH_VISIBILITY -> bridge.setVisible(event.sourceNodeId,
                            json.decodeFromString<WearVisibility>(raw).isVisible)
                        WearableProtocol.PATH_STATE_REQUEST -> bridge.sendSnapshot(event.sourceNodeId)
                        WearableProtocol.PATH_COMMAND -> {
                            bridge.command(json.decodeFromString<PlaybackCommand>(raw))
                            bridge.sendPlaybackState(event.sourceNodeId)
                        }
                        WearableProtocol.PATH_PLAYLISTS_REQUEST -> bridge.send(event.sourceNodeId,
                            WearableProtocol.PATH_PLAYLISTS_RESPONSE,
                            json.encodeToString(WearPlaylistsPayload(bridge.getSyncedWatchPlaylists())))
                        WearableProtocol.PATH_PLAYLIST_TRACKS_REQUEST -> bridge.send(event.sourceNodeId,
                            WearableProtocol.PATH_PLAYLIST_TRACKS_RESPONSE,
                            json.encodeToString(bridge.playlistPage(json.decodeFromString(raw))))
                        WearableProtocol.PATH_LYRICS_REQUEST -> {
                            val request = json.decodeFromString<WearLyricsRequest>(raw)
                            val payload = try {
                                bridge.lyrics(request)
                            } catch (error: Exception) {
                                currentCoroutineContext().ensureActive()
                                WearLyricsPayload(songId = request.songId)
                            }
                            bridge.send(event.sourceNodeId, WearableProtocol.PATH_LYRICS_RESPONSE, json.encodeToString(payload))
                        }
                        WearableProtocol.PATH_PING -> bridge.send(event.sourceNodeId, WearableProtocol.PATH_PING_ACK, "")
                    }
                } catch (error: Exception) {
                    currentCoroutineContext().ensureActive()
                    Log.w("PhoneWearableListener", "Wear request failed: ${event.path}", error)
                }
            }
        }
    }
}
