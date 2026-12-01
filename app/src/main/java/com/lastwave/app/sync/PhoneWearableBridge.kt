package com.lastwave.app.sync

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.lyrics.LyricsRepository
import com.lastwave.app.data.lyrics.LyricsResult
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.TrackLikeController
import com.lastwave.app.data.playlist.isYouTubeOnly
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.qualityBadgeLabel
import com.lastwave.core.sync.WearCachePreferences
import com.lastwave.core.sync.WearLyricLine
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearPlaylistItem
import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearPlaylistsPayload
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearStreamResolveResponse
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.core.sync.WearYtAuthPayload
import com.lastwave.core.sync.WearableProtocol
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

private const val TAG = "PhoneWearableBridge"
private const val MAX_SYNCED_QUEUE_WINDOW = 40

@Singleton
class PhoneWearableBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicPlayer: MusicPlayer,
    private val settingsPreferences: SettingsPreferences,
    private val playlistRepository: PlaylistRepository,
    private val downloadedTrackDao: DownloadedTrackDao,
    private val trackLikeController: TrackLikeController,
    private val lyricsRepository: LyricsRepository,
    private val ytMusicAuthManager: YtMusicAuthManager,
) {
    private val dataClient = Wearable.getDataClient(context)
    private val nodeClient = Wearable.getNodeClient(context)
    private val messageClient = Wearable.getMessageClient(context)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val json = Json { ignoreUnknownKeys = true }
    private val syncStarted = AtomicBoolean(false)

    private val _connectedWatches = MutableStateFlow<List<Node>>(emptyList())
    val connectedWatches = _connectedWatches.asStateFlow()

    private val _lastSyncTimestamp = MutableStateFlow<Long?>(null)
    val lastSyncTimestamp = _lastSyncTimestamp.asStateFlow()

    suspend fun refreshConnectedWatches(): List<Node> = withContext(Dispatchers.IO) {
        runCatching {
            val nodes = nodeClient.connectedNodes.await()
            _connectedWatches.value = nodes
            nodes
        }.getOrElse { emptyList() }
    }

    fun currentVolumeFraction(): Float {
        val am = audioManager ?: return 0.7f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        return cur.toFloat() / max.toFloat()
    }

    fun getCurrentWearPlaybackState(
        state: MusicPlayerState = musicPlayer.state.value,
        likedKeys: Set<String> = trackLikeController.likedTrackKeys.value,
    ): WearPlaybackState {
        val currentTrack = state.current
        val isLiked = currentTrack != null && trackLikeController.isLiked(currentTrack, likedKeys)
        return WearPlaybackState(
            songId = currentTrack?.videoId ?: currentTrack?.internalTrackId,
            title = currentTrack?.title ?: "",
            artist = currentTrack?.artist ?: "",
            album = currentTrack?.album ?: "",
            artworkUrl = currentTrack?.artworkUrl,
            isPlaying = state.isPlaying,
            isBuffering = state.isBuffering,
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            playbackSpeed = state.speed,
            qualityBadge = qualityBadgeLabel(state),
            isLossless = state.isLossless,
            isLiked = isLiked,
            volumeFraction = currentVolumeFraction(),
            queueIndex = state.currentIndex,
            queueSize = state.queue.size,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    fun getCurrentQueuePayload(state: MusicPlayerState = musicPlayer.state.value): WearQueuePayload {
        val queue = state.queue
        if (queue.isEmpty()) {
            return WearQueuePayload(currentIndex = -1, tracks = emptyList(), sourceLabel = state.sourceLabel)
        }
        val half = MAX_SYNCED_QUEUE_WINDOW / 2
        val start = (state.currentIndex - half).coerceAtLeast(0)
        val end = (start + MAX_SYNCED_QUEUE_WINDOW).coerceAtMost(queue.size)
        val adjustedStart = (end - MAX_SYNCED_QUEUE_WINDOW).coerceAtLeast(0)
        val windowTracks = queue.subList(adjustedStart, end).map { it.toWearTrackItem() }
        val adjustedIndex = if (state.currentIndex in adjustedStart until end) {
            state.currentIndex - adjustedStart
        } else {
            -1
        }
        return WearQueuePayload(
            currentIndex = adjustedIndex,
            tracks = windowTracks,
            sourceLabel = state.sourceLabel,
        )
    }

    suspend fun sendPingToWatch(nodeId: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            messageClient.sendMessage(nodeId, WearableProtocol.PATH_PING, byteArrayOf()).await()
            true
        }.getOrDefault(false)
    }

    suspend fun setWatchStorageCap(capBytes: Long): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = WearCachePreferences(maxCacheSizeBytes = capBytes)
            val jsonStr = json.encodeToString(prefs)
            val putReq = PutDataMapRequest.create(WearableProtocol.PATH_CACHE_SETTINGS).apply {
                dataMap.putString("payload", jsonStr)
                dataMap.putLong("timestamp", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(putReq).await()

            val bytes = jsonStr.toByteArray(Charsets.UTF_8)
            for (node in refreshConnectedWatches()) {
                runCatching {
                    messageClient.sendMessage(node.id, WearableProtocol.PATH_CACHE_SETTINGS, bytes).await()
                }
            }
            true
        }.getOrDefault(false)
    }

    suspend fun getAvailableWatchPlaylists(): List<WearPlaylistItem> = withContext(Dispatchers.IO) {
        val list = mutableListOf<WearPlaylistItem>()

        val liked = playlistRepository.getLikedSongs()
        val likedCount = liked?.tracks?.size ?: 0
        list.add(
            WearPlaylistItem(
                id = "liked_songs",
                title = "Liked Songs",
                subtitle = if (likedCount > 0) "$likedCount tracks" else "Your favorites",
                artworkUrl = liked?.tracks?.firstOrNull()?.artworkUrl,
                trackCount = likedCount,
                source = "LastWave",
                isRadio = false,
                remotePlaylistId = "VLLM",
            )
        )

        val local = playlistRepository.getLocalSongs()
        val localCount = local?.tracks?.size ?: 0
        list.add(
            WearPlaylistItem(
                id = "local_songs",
                title = "Device Songs",
                subtitle = if (localCount > 0) "$localCount tracks" else "Offline on phone",
                artworkUrl = local?.tracks?.firstOrNull()?.artworkUrl,
                trackCount = localCount,
                source = "Local",
                isRadio = false,
            )
        )

        val downloaded = runCatching { downloadedTrackDao.getAllList() }.getOrDefault(emptyList())
        if (downloaded.isNotEmpty()) {
            list.add(
                WearPlaylistItem(
                    id = "downloaded_songs",
                    title = "Downloaded",
                    subtitle = "${downloaded.size} tracks offline",
                    artworkUrl = downloaded.firstOrNull()?.artworkUrl,
                    trackCount = downloaded.size,
                    source = "Downloads",
                    isRadio = false,
                )
            )
        }

        val allPlaylists = playlistRepository.getAll()
        for (pl in allPlaylists) {
            val count = pl.remoteTrackCount ?: pl.tracks.size
            list.add(
                WearPlaylistItem(
                    id = pl.id.toString(),
                    title = pl.title,
                    subtitle = if (pl.isYouTubeOnly) "YouTube • $count tracks" else "$count tracks",
                    artworkUrl = pl.customCoverUri ?: pl.remoteArtworkUrl ?: pl.tracks.firstOrNull()?.artworkUrl,
                    trackCount = count,
                    source = if (pl.isYouTubeOnly) "YouTube" else "LastWave",
                    isRadio = false,
                    remotePlaylistId = pl.remotePlaylistId,
                )
            )
        }

        list.add(
            WearPlaylistItem(
                id = "radio_mix",
                title = "Quick Mix Radio",
                subtitle = "Endless mix from your library",
                isRadio = true,
                source = "Radio",
            )
        )

        list
    }

    suspend fun getSyncedWatchPlaylists(): List<WearPlaylistItem> = withContext(Dispatchers.IO) {
        val all = getAvailableWatchPlaylists()
        val chosenIds = settingsPreferences.watchSyncedPlaylistIds.value
        val filtered = all.filter { it.id in chosenIds }
        filtered.ifEmpty { all.take(6) }
    }

    suspend fun pushYtAuthToWatch(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = ytMusicAuthManager.connection.value
            val payload = if (conn.isConnected) {
                WearYtAuthPayload(
                    cookies = conn.cookies,
                    accountName = conn.accountName,
                    pageId = conn.pageId,
                    authUserIndex = conn.authUserIndex,
                    onBehalfOfUser = conn.onBehalfOfUser,
                )
            } else {
                WearYtAuthPayload()
            }
            val jsonStr = json.encodeToString(payload)
            val putReq = PutDataMapRequest.create(WearableProtocol.PATH_YT_AUTH).apply {
                dataMap.putString("payload", jsonStr)
                dataMap.putLong("timestamp", payload.updatedAtEpochMs)
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(putReq).await()

            val bytes = jsonStr.toByteArray(Charsets.UTF_8)
            for (node in refreshConnectedWatches()) {
                runCatching {
                    messageClient.sendMessage(node.id, WearableProtocol.PATH_YT_AUTH, bytes).await()
                }
            }
            true
        }.getOrDefault(false)
    }

    suspend fun pushSyncedPlaylistsToWatch(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val playlists = getSyncedWatchPlaylists()
            val jsonStr = json.encodeToString(WearPlaylistsPayload(playlists = playlists))
            val putReq = PutDataMapRequest.create(WearableProtocol.PATH_SYNCED_PLAYLISTS).apply {
                dataMap.putString("payload", jsonStr)
                dataMap.putLong("timestamp", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(putReq).await()

            val bytes = jsonStr.toByteArray(Charsets.UTF_8)
            for (node in refreshConnectedWatches()) {
                runCatching {
                    messageClient.sendMessage(node.id, WearableProtocol.PATH_PLAYLISTS_RESPONSE, bytes).await()
                }
            }

            // Persist compact track snapshots (<= 50 tracks) via DataClient so synced
            // playlists remain browsable and playable on the watch when phone is offline.
            for (playlist in playlists) {
                if (playlist.isRadio || playlist.id == "local_songs") continue
                runCatching {
                    val (title, tracks) = getTracksForWatchPlaylist(playlist.id)
                    val snapshot = WearPlaylistTracksResponse(
                        playlistId = playlist.id,
                        playlistTitle = title,
                        tracks = tracks.take(50),
                    )
                    val snapJson = json.encodeToString(snapshot)
                    if (snapJson.toByteArray(Charsets.UTF_8).size <= 90_000) {
                        val snapReq = PutDataMapRequest.create(
                            "${WearableProtocol.PATH_PLAYLIST_SNAPSHOT_PREFIX}${playlist.id}",
                        ).apply {
                            dataMap.putString("payload", snapJson)
                            dataMap.putLong("timestamp", snapshot.timestamp)
                        }.asPutDataRequest()
                        dataClient.putDataItem(snapReq).await()
                    }
                }
            }
            true
        }.getOrDefault(false)
    }

    suspend fun getTracksForWatchPlaylist(playlistId: String): Pair<String, List<WearTrackItem>> =
        withContext(Dispatchers.IO) {
            when {
                playlistId == "liked_songs" -> {
                    val p = playlistRepository.getLikedSongs()
                    "Liked Songs" to (p?.tracks?.take(80)?.map { it.toWearTrackItem() } ?: emptyList())
                }
                playlistId == "local_songs" -> {
                    val p = playlistRepository.getLocalSongs()
                    "Device Songs" to (p?.tracks?.take(80)?.map { it.toWearTrackItem() } ?: emptyList())
                }
                playlistId == "downloaded_songs" -> {
                    val tracks = downloadedTrackDao.getAllList().take(80).map { it.toWearTrackItem() }
                    "Downloaded" to tracks
                }
                playlistId.startsWith("radio_") -> {
                    val liked = playlistRepository.getLikedSongs()?.tracks?.map { it.toWearTrackItem() } ?: emptyList()
                    val queue = musicPlayer.state.value.queue.map { it.toWearTrackItem() }
                    val pool = (queue + liked).distinctBy { it.id }.shuffled().take(25)
                    "Quick Mix Radio" to pool
                }
                else -> {
                    val plIdLong = playlistId.toLongOrNull()
                    if (plIdLong != null) {
                        val p = playlistRepository.getById(plIdLong)
                        (p?.title ?: "Playlist") to (p?.tracks?.take(80)?.map { it.toWearTrackItem() } ?: emptyList())
                    } else {
                        "Playlist" to emptyList()
                    }
                }
            }
        }

    suspend fun fetchLyricsForWatch(
        songId: String,
        title: String,
        artist: String,
        album: String?,
        durationSec: Int?,
    ): WearLyricsPayload = withContext(Dispatchers.IO) {
        val current = musicPlayer.state.value.current
        val localAudioUrl = if (current != null && (current.videoId == songId || current.title == title)) {
            current.playbackUrl
        } else null

        val result = runCatching {
            lyricsRepository.getLyrics(
                title = title,
                artist = artist,
                album = album,
                durationSeconds = durationSec,
                wordByWord = false,
                videoId = songId.takeIf { it.isNotBlank() && !it.contains(":") && !it.contains("_") },
                localAudioUrl = localAudioUrl,
            )
        }.getOrNull()

        when (result) {
            is LyricsResult.Success -> {
                val mappedLines = result.lines.take(250).map { line ->
                    WearLyricLine(timeMs = line.timeMs, text = line.text)
                }
                WearLyricsPayload(
                    songId = songId,
                    isSynced = result.isSynced && mappedLines.isNotEmpty(),
                    lines = mappedLines,
                    plainLyrics = result.plainLyrics?.take(16_000),
                    isInstrumental = result.isInstrumental,
                    source = result.source,
                )
            }
            else -> WearLyricsPayload(songId = songId)
        }
    }

    suspend fun resolveStreamForWatch(
        requestId: String,
        songId: String,
        title: String = "",
        artist: String = "",
    ): WearStreamResolveResponse = withContext(Dispatchers.IO) {
        try {
            val directVideoId = songId.takeIf {
                it.isNotBlank() && !it.contains("/") && !it.contains(":") && !it.contains("_")
            }
            val playable = PlayableTrack(
                title = title.ifBlank { "Track" },
                artist = artist.ifBlank { "Artist" },
                videoId = directVideoId,
            )
            val resolved = musicPlayer.resolveWatchStream(playable, directVideoId)
            WearStreamResolveResponse(
                requestId = requestId,
                songId = songId,
                streamUrl = resolved.url,
                mimeType = resolved.mimeType,
                requestHeaders = resolved.requestHeaders,
                bitrateKbps = resolved.bitrateKbps,
                audioCodec = resolved.audioCodec,
                isLossless = resolved.isLossless,
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to resolve stream for watch ($songId): ${e.message}", e)
            WearStreamResolveResponse(
                requestId = requestId,
                songId = songId,
                error = e.message ?: "Failed to resolve stream",
            )
        }
    }

    suspend fun syncNow(): Boolean = withContext(Dispatchers.IO) {
        val nodes = refreshConnectedWatches()
        val state = musicPlayer.state.value
        val wearState = getCurrentWearPlaybackState(state)
        val queuePayload = getCurrentQueuePayload(state)
        val success = pushPlaybackAndQueue(wearState, queuePayload, nodes, forceQueue = true)
        pushSyncedPlaylistsToWatch()
        pushYtAuthToWatch()
        if (success) _lastSyncTimestamp.value = System.currentTimeMillis()
        success
    }

    private suspend fun pushPlaybackAndQueue(
        wearState: WearPlaybackState,
        queuePayload: WearQueuePayload?,
        nodes: List<Node>,
        forceQueue: Boolean = false,
    ): Boolean = runCatching {
        val stateJson = json.encodeToString(wearState)
        val stateReq = PutDataMapRequest.create(WearableProtocol.PATH_PLAYBACK_STATE).apply {
            dataMap.putString("payload", stateJson)
            dataMap.putLong("timestamp", wearState.updatedAtEpochMs)
        }.asPutDataRequest().setUrgent()
        dataClient.putDataItem(stateReq).await()

        val stateBytes = stateJson.toByteArray(Charsets.UTF_8)
        for (node in nodes) {
            runCatching {
                messageClient.sendMessage(node.id, WearableProtocol.PATH_PLAYBACK_MESSAGE, stateBytes).await()
            }
        }

        if (queuePayload != null && forceQueue) {
            val queueJson = json.encodeToString(queuePayload)
            val queueReq = PutDataMapRequest.create(WearableProtocol.PATH_QUEUE_STATE).apply {
                dataMap.putString("payload", queueJson)
                dataMap.putLong("timestamp", queuePayload.timestamp)
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(queueReq).await()

            val queueBytes = queueJson.toByteArray(Charsets.UTF_8)
            for (node in nodes) {
                runCatching {
                    messageClient.sendMessage(node.id, WearableProtocol.PATH_QUEUE_MESSAGE, queueBytes).await()
                }
            }
        }
        true
    }.getOrDefault(false)

    private data class PlaybackSnapshotKey(
        val songId: String?,
        val title: String,
        val artist: String,
        val artworkUrl: String?,
        val isPlaying: Boolean,
        val isBuffering: Boolean,
        val durationMs: Long,
        val speed: Float,
        val qualityBadge: String,
        val isLossless: Boolean,
        val isLiked: Boolean,
        val queueIndex: Int,
        val queueSize: Int,
    )

    fun startSync(scope: CoroutineScope) {
        if (!syncStarted.compareAndSet(false, true)) return

        scope.launch(Dispatchers.IO) {
            ytMusicAuthManager.connection.collectLatest {
                if (refreshConnectedWatches().isNotEmpty()) {
                    pushYtAuthToWatch()
                }
            }
        }

        scope.launch(Dispatchers.IO) {
            var nodes = refreshConnectedWatches()
            if (nodes.isNotEmpty()) {
                pushSyncedPlaylistsToWatch()
                pushYtAuthToWatch()
            }

            var lastKey: PlaybackSnapshotKey? = null
            var lastPosMs = 0L
            var lastWallMs = 0L
            var lastQueueHash = 0
            var lastNodeRefreshMs = SystemClock.elapsedRealtime()

            combine(musicPlayer.state, trackLikeController.likedTrackKeys) { state, likedKeys ->
                state to likedKeys
            }.collectLatest { (state, likedKeys) ->
                val nowWall = SystemClock.elapsedRealtime()
                if (nowWall - lastNodeRefreshMs > 30_000L) {
                    nodes = refreshConnectedWatches()
                    lastNodeRefreshMs = nowWall
                }
                if (nodes.isEmpty()) return@collectLatest

                val wearState = getCurrentWearPlaybackState(state, likedKeys)
                val key = PlaybackSnapshotKey(
                    songId = wearState.songId,
                    title = wearState.title,
                    artist = wearState.artist,
                    artworkUrl = wearState.artworkUrl,
                    isPlaying = wearState.isPlaying,
                    isBuffering = wearState.isBuffering,
                    durationMs = wearState.durationMs,
                    speed = wearState.playbackSpeed,
                    qualityBadge = wearState.qualityBadge,
                    isLossless = wearState.isLossless,
                    isLiked = wearState.isLiked,
                    queueIndex = wearState.queueIndex,
                    queueSize = wearState.queueSize,
                )

                val keyChanged = key != lastKey
                val expectedPos = if (lastKey?.isPlaying == true && lastWallMs > 0L) {
                    lastPosMs + ((nowWall - lastWallMs) * (lastKey?.speed ?: 1f)).toLong()
                } else {
                    lastPosMs
                }
                val seekOrJump = if (wearState.isPlaying) {
                    abs(wearState.positionMs - expectedPos) > 1500L
                } else {
                    abs(wearState.positionMs - lastPosMs) > 1000L
                }

                if (!keyChanged && !seekOrJump) return@collectLatest

                val queueHash = state.queue.map { it.videoId ?: it.title }.hashCode() * 31 + state.currentIndex
                val queueChanged = queueHash != lastQueueHash
                val queuePayload = if (queueChanged) getCurrentQueuePayload(state) else null

                if (pushPlaybackAndQueue(wearState, queuePayload, nodes, forceQueue = queueChanged)) {
                    lastKey = key
                    lastPosMs = wearState.positionMs
                    lastWallMs = nowWall
                    if (queueChanged) lastQueueHash = queueHash
                    _lastSyncTimestamp.value = System.currentTimeMillis()
                }
            }
        }
    }
}

fun PlayableTrack.toWearTrackItem(): WearTrackItem = WearTrackItem(
    id = videoId ?: internalTrackId ?: "${artist}_$title",
    title = title,
    artist = artist,
    album = album ?: "",
    artworkUrl = artworkUrl,
    durationMs = durationMs ?: 0L,
)

fun GeneratedTrack.toWearTrackItem(): WearTrackItem {
    val vid = youtubeVideoIdOrNull() ?: "${artist}_$name"
    return WearTrackItem(
        id = vid,
        title = name,
        artist = artist,
        album = album ?: "",
        artworkUrl = artworkUrl,
        durationMs = 0L,
    )
}

fun DownloadedTrackEntity.toWearTrackItem(): WearTrackItem = WearTrackItem(
    id = trackKey,
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    durationMs = durationMs,
    isLossless = true,
    qualityBadge = "FLAC",
)
