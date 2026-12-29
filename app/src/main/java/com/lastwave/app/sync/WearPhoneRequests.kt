package com.lastwave.app.sync

import com.lastwave.core.sync.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface WearPhoneEndpoint {
    suspend fun setVisible(nodeId: String, visible: Boolean)
    suspend fun sendSnapshot(nodeId: String)
    suspend fun sendPlaybackState(nodeId: String)
    suspend fun getSyncedWatchPlaylists(): List<WearPlaylistItem>
    suspend fun playlistPage(request: WearPlaylistTracksRequest): WearPlaylistTracksResponse
    suspend fun cachePlaylistPage(page: WearPlaylistTracksResponse)
    suspend fun lyrics(request: WearLyricsRequest): WearLyricsPayload
    suspend fun like(request: WearLikeRequest): WearLikeState
    suspend fun command(command: PlaybackCommand)
    suspend fun send(nodeId: String, path: String, payload: String)
}

internal class WearPhoneRequests(private val endpoint: WearPhoneEndpoint) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun receive(nodeId: String, path: String, bytes: ByteArray) {
        // Data Layer authenticates the sender; reverse discovery can lag behind delivery.
        if (!path.startsWith("/lastwave/") || bytes.size > 90_000) return
        val raw = bytes.toString(Charsets.UTF_8)
        when (path) {
            WearableProtocol.PATH_VISIBILITY -> endpoint.setVisible(nodeId, json.decodeFromString<WearVisibility>(raw).isVisible)
            WearableProtocol.PATH_STATE_REQUEST -> endpoint.sendSnapshot(nodeId)
            WearableProtocol.PATH_COMMAND -> {
                endpoint.command(json.decodeFromString<PlaybackCommand>(raw))
                endpoint.sendPlaybackState(nodeId)
            }
            WearableProtocol.PATH_PLAYLISTS_REQUEST -> endpoint.send(nodeId, WearableProtocol.PATH_PLAYLISTS_RESPONSE,
                json.encodeToString(WearPlaylistsPayload(endpoint.getSyncedWatchPlaylists()).forWearTransport()))
            WearableProtocol.PATH_PLAYLIST_TRACKS_REQUEST -> {
                val page = endpoint.playlistPage(json.decodeFromString(raw))
                endpoint.send(nodeId, WearableProtocol.PATH_PLAYLIST_TRACKS_RESPONSE, json.encodeToString(page))
                try {
                    endpoint.cachePlaylistPage(page)
                } catch (error: Exception) {
                    currentCoroutineContext().ensureActive()
                }
            }
            WearableProtocol.PATH_LYRICS_REQUEST -> {
                val request = json.decodeFromString<WearLyricsRequest>(raw)
                val payload = try {
                    withTimeoutOrNull(8_000) { endpoint.lyrics(request) } ?: WearLyricsPayload(request.songId)
                } catch (error: Exception) {
                    currentCoroutineContext().ensureActive()
                    WearLyricsPayload(request.songId)
                }
                endpoint.send(nodeId, WearableProtocol.PATH_LYRICS_RESPONSE, json.encodeToString(payload))
            }
            WearableProtocol.PATH_LIKE_REQUEST -> endpoint.send(nodeId, WearableProtocol.PATH_LIKE_RESPONSE,
                json.encodeToString(endpoint.like(json.decodeFromString<WearLikeRequest>(raw))))
            WearableProtocol.PATH_PING -> endpoint.send(nodeId, WearableProtocol.PATH_PING_ACK, "")
        }
    }
}
