package com.lastwave.app.sync

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.TrackLikeController
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.core.sync.WearLyricsRequest
import com.lastwave.core.sync.WearPlaylistTracksRequest
import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearPlaylistsPayload
import com.lastwave.core.sync.WearStreamResolveRequest
import com.lastwave.core.sync.WearableProtocol
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import kotlin.math.roundToInt

private const val TAG = "PhoneWearableListener"

@AndroidEntryPoint
class PhoneWearableListenerService : WearableListenerService() {

    @Inject lateinit var musicPlayer: MusicPlayer
    @Inject lateinit var phoneWearableBridge: PhoneWearableBridge
    @Inject lateinit var playlistRepository: PlaylistRepository
    @Inject lateinit var downloadedTrackDao: DownloadedTrackDao
    @Inject lateinit var trackLikeController: TrackLikeController

    private val json = Json { ignoreUnknownKeys = true }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val path = messageEvent.path
        val sourceNodeId = messageEvent.sourceNodeId
        val messageClient = Wearable.getMessageClient(this)

        runBlocking {
            withTimeoutOrNull(12_000L) {
                try {
                    when (path) {
                        WearableProtocol.PATH_COMMAND -> {
                            val raw = messageEvent.data.toString(Charsets.UTF_8)
                            val command = json.decodeFromString<PlaybackCommand>(raw)
                            handleCommand(command)

                            val updatedState = phoneWearableBridge.getCurrentWearPlaybackState()
                            val respBytes = json.encodeToString(updatedState).toByteArray(Charsets.UTF_8)
                            messageClient.sendMessage(sourceNodeId, WearableProtocol.PATH_PLAYBACK_MESSAGE, respBytes).await()
                        }

                        WearableProtocol.PATH_STATE_REQUEST -> {
                            val state = musicPlayer.state.value
                            val stateBytes = json.encodeToString(phoneWearableBridge.getCurrentWearPlaybackState(state))
                                .toByteArray(Charsets.UTF_8)
                            messageClient.sendMessage(sourceNodeId, WearableProtocol.PATH_PLAYBACK_MESSAGE, stateBytes).await()

                            val queueBytes = json.encodeToString(phoneWearableBridge.getCurrentQueuePayload(state))
                                .toByteArray(Charsets.UTF_8)
                            messageClient.sendMessage(sourceNodeId, WearableProtocol.PATH_QUEUE_MESSAGE, queueBytes).await()

                            val playlists = phoneWearableBridge.getSyncedWatchPlaylists()
                            val playlistsBytes = json.encodeToString(WearPlaylistsPayload(playlists = playlists))
                                .toByteArray(Charsets.UTF_8)
                            messageClient.sendMessage(sourceNodeId, WearableProtocol.PATH_PLAYLISTS_RESPONSE, playlistsBytes).await()

                            phoneWearableBridge.refreshConnectedWatches()
                        }

                        WearableProtocol.PATH_PLAYLISTS_REQUEST -> {
                            val playlists = phoneWearableBridge.getSyncedWatchPlaylists()
                            val bytes = json.encodeToString(WearPlaylistsPayload(playlists = playlists))
                                .toByteArray(Charsets.UTF_8)
                            messageClient.sendMessage(sourceNodeId, WearableProtocol.PATH_PLAYLISTS_RESPONSE, bytes).await()
                        }

                        WearableProtocol.PATH_PLAYLIST_TRACKS_REQUEST -> {
                            val raw = messageEvent.data.toString(Charsets.UTF_8)
                            val playlistId = runCatching {
                                json.decodeFromString<WearPlaylistTracksRequest>(raw).playlistId
                            }.getOrDefault(raw)
                            val (title, tracks) = phoneWearableBridge.getTracksForWatchPlaylist(playlistId)
                            val response = WearPlaylistTracksResponse(
                                playlistId = playlistId,
                                playlistTitle = title,
                                tracks = tracks,
                            )
                            val bytes = json.encodeToString(response).toByteArray(Charsets.UTF_8)
                            messageClient.sendMessage(sourceNodeId, WearableProtocol.PATH_PLAYLIST_TRACKS_RESPONSE, bytes).await()
                        }

                        WearableProtocol.PATH_LYRICS_REQUEST -> {
                            val raw = messageEvent.data.toString(Charsets.UTF_8)
                            val req = json.decodeFromString<WearLyricsRequest>(raw)
                            val payload = phoneWearableBridge.fetchLyricsForWatch(
                                songId = req.songId,
                                title = req.title,
                                artist = req.artist,
                                album = req.album,
                                durationSec = req.durationSec,
                            )
                            val bytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
                            messageClient.sendMessage(sourceNodeId, WearableProtocol.PATH_LYRICS_RESPONSE, bytes).await()
                        }

                        WearableProtocol.PATH_STREAM_RESOLVE_REQUEST -> {
                            val raw = messageEvent.data.toString(Charsets.UTF_8)
                            val req = json.decodeFromString<WearStreamResolveRequest>(raw)
                            val resolved = phoneWearableBridge.resolveStreamForWatch(
                                requestId = req.requestId,
                                songId = req.songId,
                                title = req.title,
                                artist = req.artist,
                            )
                            val bytes = json.encodeToString(resolved).toByteArray(Charsets.UTF_8)
                            messageClient.sendMessage(sourceNodeId, WearableProtocol.PATH_STREAM_RESOLVE_RESPONSE, bytes).await()
                        }

                        WearableProtocol.PATH_PING -> {
                            messageClient.sendMessage(sourceNodeId, WearableProtocol.PATH_PING_ACK, byteArrayOf()).await()
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling message on $path: ${e.message}", e)
                }
            }
        }
    }

    private suspend fun handleCommand(command: PlaybackCommand) {
        when (command.action) {
            PlaybackCommand.Action.PLAY -> withContext(Dispatchers.Main.immediate) { musicPlayer.resume() }
            PlaybackCommand.Action.PAUSE -> withContext(Dispatchers.Main.immediate) { musicPlayer.pause() }
            PlaybackCommand.Action.TOGGLE_PLAY_PAUSE -> withContext(Dispatchers.Main.immediate) { musicPlayer.togglePlayPause() }
            PlaybackCommand.Action.SKIP_NEXT -> withContext(Dispatchers.Main.immediate) { musicPlayer.next() }
            PlaybackCommand.Action.SKIP_PREVIOUS -> withContext(Dispatchers.Main.immediate) { musicPlayer.previous() }
            PlaybackCommand.Action.SEEK -> {
                command.positionMs?.let { pos ->
                    withContext(Dispatchers.Main.immediate) { musicPlayer.seekTo(pos) }
                }
            }
            PlaybackCommand.Action.TOGGLE_LIKE -> {
                val current = musicPlayer.state.value.current ?: return
                runCatching { trackLikeController.toggle(current) }
            }
            PlaybackCommand.Action.ADJUST_VOLUME -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
                val delta = command.volumeDelta ?: 0f
                val direction = if (delta >= 0f) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
            }
            PlaybackCommand.Action.SET_VOLUME -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
                val fraction = (command.volumeFraction ?: return).coerceIn(0f, 1f)
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, (fraction * max).roundToInt(), 0)
            }
            PlaybackCommand.Action.PLAY_QUEUE_INDEX -> {
                val idx = command.trackIndex ?: return
                val queue = musicPlayer.state.value.queue
                if (idx in queue.indices) {
                    withContext(Dispatchers.Main.immediate) {
                        musicPlayer.playQueue(queue, startIndex = idx, sourceLabel = musicPlayer.state.value.sourceLabel)
                    }
                }
            }
            PlaybackCommand.Action.PLAY_PLAYLIST -> {
                val playlistId = command.playlistId ?: return
                playPlaylistInternal(playlistId, startIndex = command.trackIndex ?: 0)
            }
            PlaybackCommand.Action.PLAY_TRACK -> {
                val playlistId = command.playlistId
                if (!playlistId.isNullOrBlank()) {
                    playPlaylistInternal(playlistId, startIndex = command.trackIndex ?: 0, matchSongId = command.songId)
                    return
                }
                val targetId = command.songId ?: return
                val queue = musicPlayer.state.value.queue
                val queueIndex = queue.indexOfFirst { it.videoId == targetId || it.internalTrackId == targetId }
                if (queueIndex >= 0) {
                    withContext(Dispatchers.Main.immediate) {
                        musicPlayer.playQueue(queue, startIndex = queueIndex, sourceLabel = musicPlayer.state.value.sourceLabel)
                    }
                    return
                }
                val downloaded = withContext(Dispatchers.IO) {
                    downloadedTrackDao.getAllList().firstOrNull { it.trackKey == targetId }
                }
                if (downloaded != null) {
                    val playable = PlayableTrack(
                        title = downloaded.title,
                        artist = downloaded.artist,
                        album = downloaded.album,
                        artworkUrl = downloaded.artworkUrl,
                        videoId = downloaded.trackKey,
                        playbackUrl = downloaded.filePath,
                        durationMs = downloaded.durationMs,
                    )
                    withContext(Dispatchers.Main.immediate) { musicPlayer.play(playable) }
                    return
                }
                val directVid = targetId.takeIf { it.isNotBlank() && !it.contains(":") && !it.contains("_") }
                if (directVid != null || !command.title.isNullOrBlank()) {
                    val playable = PlayableTrack(
                        title = command.title?.ifBlank { "Track" } ?: "Track",
                        artist = command.artist?.ifBlank { "Artist" } ?: "Artist",
                        videoId = directVid,
                    )
                    withContext(Dispatchers.Main.immediate) { musicPlayer.play(playable) }
                }
            }
            PlaybackCommand.Action.PLAY_RADIO -> {
                playRadioInternal()
            }
        }
    }

    private suspend fun playPlaylistInternal(
        playlistId: String,
        startIndex: Int = 0,
        matchSongId: String? = null,
    ) {
        if (playlistId.startsWith("radio_")) {
            playRadioInternal()
            return
        }

        val (title, tracks) = withContext(Dispatchers.IO) {
            when (playlistId) {
                "liked_songs" -> {
                    "Liked Songs" to (playlistRepository.getLikedSongs()?.tracks?.map { it.toPlayableTrack() } ?: emptyList())
                }
                "local_songs" -> {
                    "Device Songs" to (playlistRepository.getLocalSongs()?.tracks?.map { it.toPlayableTrack() } ?: emptyList())
                }
                "downloaded_songs" -> {
                    val dl = downloadedTrackDao.getAllList().map {
                        PlayableTrack(
                            title = it.title,
                            artist = it.artist,
                            album = it.album,
                            artworkUrl = it.artworkUrl,
                            videoId = it.trackKey,
                            playbackUrl = it.filePath,
                            durationMs = it.durationMs,
                        )
                    }
                    "Downloaded" to dl
                }
                else -> {
                    val plIdLong = playlistId.toLongOrNull()
                    val p = plIdLong?.let { playlistRepository.getById(it) }
                    (p?.title ?: "Playlist") to (p?.tracks?.map { it.toPlayableTrack() } ?: emptyList())
                }
            }
        }

        if (tracks.isNotEmpty()) {
            val resolvedIndex = matchSongId?.let { id ->
                tracks.indexOfFirst { it.videoId == id || it.internalTrackId == id }.takeIf { it >= 0 }
            } ?: startIndex.coerceIn(0, tracks.lastIndex)
            withContext(Dispatchers.Main.immediate) {
                musicPlayer.playQueue(tracks, startIndex = resolvedIndex, sourceLabel = title)
            }
        }
    }

    private suspend fun playRadioInternal() {
        val pool = withContext(Dispatchers.IO) {
            val liked = playlistRepository.getLikedSongs()?.tracks?.map { it.toPlayableTrack() } ?: emptyList()
            val queue = musicPlayer.state.value.queue
            val local = playlistRepository.getLocalSongs()?.tracks?.map { it.toPlayableTrack() } ?: emptyList()
            val downloaded = runCatching { downloadedTrackDao.getAllList() }.getOrDefault(emptyList()).map {
                PlayableTrack(
                    title = it.title,
                    artist = it.artist,
                    album = it.album,
                    artworkUrl = it.artworkUrl,
                    videoId = it.trackKey,
                    playbackUrl = it.filePath,
                    durationMs = it.durationMs,
                )
            }
            (queue + liked + local + downloaded)
                .filter { !it.videoId.isNullOrBlank() }
                .distinctBy { it.videoId }
                .shuffled()
        }

        if (pool.isNotEmpty()) {
            withContext(Dispatchers.Main.immediate) {
                musicPlayer.playQueue(
                    tracks = pool.take(30),
                    startIndex = 0,
                    sourceLabel = "Quick Mix Radio",
                    enableRadioContinuation = true,
                )
            }
        }
    }
}
