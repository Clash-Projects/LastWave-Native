package com.lastwave.app.sync

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.core.graphics.drawable.toBitmap
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.lyrics.LyricsRepository
import com.lastwave.app.data.lyrics.LyricsResult
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.TrackLikeController
import com.lastwave.app.data.ytmusic.YtMusicLibraryManager
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.core.sync.*
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class PhoneWearableBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playerProvider: Lazy<MusicPlayer>,
    private val settingsPreferences: SettingsPreferences,
    private val playlistRepository: PlaylistRepository,
    private val downloadedTrackDao: DownloadedTrackDao,
    private val trackLikeController: TrackLikeController,
    private val lyricsProvider: Lazy<LyricsRepository>,
    private val libraryProvider: Lazy<YtMusicLibraryManager>,
) : WearPhoneEndpoint {
    private val player get() = playerProvider.get()
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private val capabilityClient by lazy { Wearable.getCapabilityClient(context) }
    private val messageClient by lazy { Wearable.getMessageClient(context) }
    private val audioManager get() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val visibleNodes = mutableSetOf<String>()
    private var observers: Job? = null
    private var cachedLyrics: WearLyricsPayload? = null
    private var handover: Job? = null
    private val artworkCache = object : LinkedHashMap<String, Asset?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Asset?>): Boolean = size > 24
    }
    private val _connectedWatches = MutableStateFlow<List<Node>>(emptyList())
    val connectedWatches = _connectedWatches.asStateFlow()

    private val capabilityListener = CapabilityClient.OnCapabilityChangedListener { info ->
        scope.launch {
            _connectedWatches.value = info.nodes.toList()
            visibleNodes.retainAll(info.nodes.map { it.id }.toSet())
            if (visibleNodes.isEmpty()) stopObservers()
        }
    }

    suspend fun refreshConnectedWatches(): List<Node> = withContext(Dispatchers.IO) {
        try {
            capabilityClient.getCapability(WearableProtocol.CAPABILITY_WEAR_APP, CapabilityClient.FILTER_REACHABLE)
                .await().nodes.toList().also { _connectedWatches.value = it }
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            emptyList()
        }
    }

    override suspend fun setVisible(nodeId: String, visible: Boolean) = withContext(Dispatchers.Main.immediate) {
        Log.i("PhoneWearableBridge", "Watch visibility changed: node=$nodeId visible=$visible")
        if (visible) {
            visibleNodes.add(nodeId)
            if (observers?.isActive != true) startObservers()
            sendSnapshot(nodeId)
        } else {
            visibleNodes.remove(nodeId)
            if (visibleNodes.isEmpty()) stopObservers()
        }
    }

    private fun stopObservers() {
        observers?.cancel()
        observers = null
        cachedLyrics = null
        capabilityClient.removeListener(capabilityListener, WearableProtocol.CAPABILITY_WEAR_APP)
    }

    private fun startObservers() {
        capabilityClient.addListener(capabilityListener, WearableProtocol.CAPABILITY_WEAR_APP)
        observers = scope.launch {
            launch {
                var lastState: WearPlaybackState? = null
                var lastQueue: List<PlayableTrack>? = null
                var lastIndex = -2
                var lastWall = 0L
                combine(player.state, trackLikeController.likedTrackKeys) { state, liked -> state to liked }
                    .collect { (state, liked) ->
                        val next = playbackState(state, liked)
                        val previous = lastState
                        val now = SystemClock.elapsedRealtime()
                        val expected = previous?.let {
                            it.positionMs + if (it.isPlaying && !it.isBuffering) ((now - lastWall) * it.playbackSpeed).toLong() else 0L
                        } ?: 0L
                        val metadataChanged = previous == null || next.copy(positionMs = 0, updatedAtEpochMs = 0) !=
                            previous.copy(positionMs = 0, updatedAtEpochMs = 0)
                        if (metadataChanged || abs(next.positionMs - expected) > 1_500L) {
                            if (attempt { publish(WearableProtocol.PATH_PLAYBACK_STATE, json.encodeToString(next), artwork = state.current?.artworkUrl) }) {
                                lastState = next
                                lastWall = now
                            }
                        }
                        if (state.queue != lastQueue || state.currentIndex != lastIndex) {
                            if (attempt { publish(WearableProtocol.PATH_QUEUE_STATE, json.encodeToString(queueState(state))) }) {
                                lastQueue = state.queue
                                lastIndex = state.currentIndex
                            }
                        }
                        if (cachedLyrics?.songId != next.songId) cachedLyrics = null
                    }
            }
            @OptIn(FlowPreview::class)
            launch {
                combine(settingsPreferences.watchSyncedPlaylistIdsSelection, playlistRepository.playlists,
                    downloadedTrackDao.getAll(), libraryProvider.get().playlists) { _, _, _, _ -> Unit }
                    .debounce(300L)
                    .collect { pushSyncedPlaylistsToWatch() }
            }
        }
    }

    fun playbackState(
        state: MusicPlayerState = player.state.value,
        liked: Set<String> = trackLikeController.likedTrackKeys.value,
    ): WearPlaybackState {
        val current = state.current
        return WearPlaybackState(
            songId = current?.wearId(), title = current?.title.orEmpty().take(500),
            artist = current?.artist.orEmpty().take(500), album = current?.album.orEmpty().take(500),
            artworkUrl = current?.artworkUrl.smallArtwork(PLAYING_ARTWORK_PX)?.let {
                if (it.length <= 2_048) it else "wear-art:playing:${current?.wearId()}"
            }, isPlaying = state.isPlaying,
            isBuffering = state.isBuffering, positionMs = state.positionMs, durationMs = state.durationMs,
            playbackSpeed = state.speed, isLiked = current != null && trackLikeController.isLiked(current, liked),
            shuffleEnabled = state.shuffleEnabled, repeatMode = state.repeatMode,
            volumeFraction = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
            queueIndex = state.currentIndex, queueSize = state.queue.size, updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    fun queueState(state: MusicPlayerState = player.state.value): WearQueuePayload {
        val first = queueWindowStart(state.queue.size, state.currentIndex)
        return WearQueuePayload(startIndex = first, currentIndex = state.currentIndex - first,
            tracks = state.queue.subList(first, (first + 40).coerceAtMost(state.queue.size)).map { it.toWearTrackItem() }, sourceLabel = state.sourceLabel).forWearTransport()
    }

    override suspend fun sendSnapshot(nodeId: String): Unit = withContext(Dispatchers.Main.immediate) {
        val playlists = getSyncedWatchPlaylists()
        Log.i("PhoneWearableBridge", "Sending watch snapshot to $nodeId (${playlists.size} playlists)")
        attempt { send(nodeId, WearableProtocol.PATH_PLAYBACK_MESSAGE, json.encodeToString(playbackState())) }
        attempt { send(nodeId, WearableProtocol.PATH_QUEUE_MESSAGE, json.encodeToString(queueState())) }
        attempt { send(nodeId, WearableProtocol.PATH_PLAYLISTS_RESPONSE, json.encodeToString(WearPlaylistsPayload(playlists).forWearTransport())) }
    }

    suspend fun getAvailableWatchPlaylists(): List<WearPlaylistItem> = withContext(Dispatchers.IO) {
        val local = playlistRepository.getAll()
        val remote = libraryProvider.get().playlists.value.filterNot { r ->
            local.any { l -> l.id == r.id || (l.remotePlaylistId != null && l.remotePlaylistId == r.remotePlaylistId) }
        }
        val playlists = (local + remote).map { p ->
            WearPlaylistItem(id = p.id.toString(), title = p.title.take(200),
                artworkUrl = (p.customCoverUri ?: p.remoteArtworkUrl ?: p.tracks.firstOrNull()?.artworkUrl).smallArtwork(),
                trackCount = p.remoteTrackCount ?: p.tracks.size, contentVersion = 31 * p.tracks.hashCode() + (p.remoteTrackCount ?: 0))
        }.toMutableList()
        val downloads = downloadedTrackDao.getAllList()
        if (downloads.isNotEmpty()) playlists.add(WearPlaylistItem(id = "downloaded_songs", title = "Downloaded",
            artworkUrl = downloads.first().artworkUrl.smallArtwork(), trackCount = downloads.size, contentVersion = downloads.hashCode()))
        playlists
    }

    override suspend fun getSyncedWatchPlaylists(): List<WearPlaylistItem> {
        val available = getAvailableWatchPlaylists()
        val selection = settingsPreferences.watchSyncedPlaylistIdsSelection.first()
        // Before the user customizes Wear settings, sync available playlists by default.
        return if (selection == null) available.take(100) else selectWatchPlaylists(available, selection).take(100)
    }

    suspend fun pushSyncedPlaylistsToWatch(): Boolean {
        if (withContext(Dispatchers.Main.immediate) { visibleNodes.isEmpty() }) return false
        return attempt {
            val selected = getSyncedWatchPlaylists()
            publish(WearableProtocol.PATH_SYNCED_PLAYLISTS, json.encodeToString(WearPlaylistsPayload(selected).forWearTransport()),
                artworkItems = selected.mapIndexedNotNull { index, p -> p.artworkUrl?.let { "art_$index" to it } }.toMap())
        }
    }

    private suspend fun playlistTracks(id: String): Pair<String, List<PlayableTrack>> = withContext(Dispatchers.IO) {
        val selection = settingsPreferences.watchSyncedPlaylistIdsSelection.first()
        if (selection != null && id !in selection) return@withContext "Playlist" to emptyList()
        if (id == "downloaded_songs") return@withContext "Downloaded" to downloadedTrackDao.getAllList().map { it.toPhoneTrack() }
        val numericId = id.toLongOrNull() ?: return@withContext "Playlist" to emptyList()
        val local = playlistRepository.getById(numericId)
        val playlist = if (local != null && local.tracks.isNotEmpty()) local else libraryProvider.get().loadDetail(numericId) ?: local
        (playlist?.title ?: "Playlist") to playlist?.tracks.orEmpty().map { it.toPlayableTrack() }
    }

    override suspend fun playlistPage(request: WearPlaylistTracksRequest): WearPlaylistTracksResponse {
        val (title, tracks) = playlistTracks(request.playlistId)
        val offset = request.offset.coerceIn(0, tracks.size)
        val pageTracks = WearQueuePayload(tracks = tracks.subList(offset, (offset + 40).coerceAtMost(tracks.size))
            .map { it.toWearTrackItem() }).forWearTransport().tracks
        val response = WearPlaylistTracksResponse(
            playlistId = request.playlistId,
            playlistTitle = title.take(200),
            offset = offset,
            totalCount = tracks.size,
            tracks = pageTracks,
        )
        return if (json.encodeToString(response).toByteArray(Charsets.UTF_8).size <= 90_000) {
            response
        } else {
            response.copy(tracks = pageTracks.map { it.copy(artworkUrl = null) })
        }
    }

    override suspend fun cachePlaylistPage(page: WearPlaylistTracksResponse) {
        val artworkItems = page.tracks.mapIndexedNotNull { index, track ->
            track.artworkUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                ?.let { "art_$index" to it }
        }.toMap()
        publish(
            "${WearableProtocol.PATH_PLAYLIST_SNAPSHOT_PREFIX}${page.playlistId}/${page.offset}",
            json.encodeToString(page),
            artworkItems = artworkItems,
        )
    }
    override suspend fun lyrics(request: WearLyricsRequest): WearLyricsPayload = withContext(Dispatchers.IO) {
        val playing = player.state.value.current?.takeIf { it.wearId() == request.songId }
        val song = playing ?: watchSong(request.songId, request.title, request.artist, request.album)
        if (song.title.isBlank()) return@withContext WearLyricsPayload(request.songId)
        var payload = cachedLyrics?.takeIf { it.songId == request.songId }
        if (payload == null) {
            val result = lyricsProvider.get().getLyrics(title = song.title, artist = song.artist, album = song.album,
                durationSeconds = if (playing != null) (player.state.value.durationMs / 1000).toInt().takeIf { it > 0 } else request.durationSec,
                wordByWord = false, videoId = song.videoId, localAudioUrl = song.playbackUrl)
            payload = if (result is LyricsResult.Success) WearLyricsPayload(songId = request.songId,
                isSynced = result.isSynced, lines = result.lines.map { WearLyricLine(it.timeMs, it.text.take(1_000)) },
                plainLyrics = result.plainLyrics ?: result.lines.joinToString("\n") { it.text },
                isInstrumental = result.isInstrumental, source = result.source) else WearLyricsPayload(request.songId)
            cachedLyrics = payload
        }
        val offset = settingsPreferences.settings.first().lyricsOffsetMs
        payload.windowAt(request.positionMs + offset).let { window ->
            window.copy(lines = window.lines.map { it.copy(timeMs = (it.timeMs - offset).coerceAtLeast(0)) })
        }
    }

    override suspend fun like(request: WearLikeRequest): WearLikeState = withContext(Dispatchers.Main.immediate) {
        val song = player.state.value.current?.takeIf { it.wearId() == request.songId }
            ?: watchSong(request.songId, request.title, request.artist)
        val liked = when {
            song.title.isBlank() -> false
            request.toggle -> trackLikeController.toggle(song)
            else -> trackLikeController.isLiked(song)
        }
        WearLikeState(request.songId, liked)
    }

    /** Goes on with the song the watch was playing: in the queue when it is there, else in its playlist, else alone. */
    private suspend fun continueFromWatch(command: PlaybackCommand) {
        val songId = command.songId ?: return
        val position = command.positionMs?.coerceAtLeast(0L) ?: 0L
        val state = player.state.value
        if (state.current?.wearId() == songId) {
            player.seekTo(position)
            player.resume()
            return
        }
        val queued = state.queue.indexOfFirst { it.wearId() == songId }
        val (title, tracks) = if (queued < 0 && command.playlistId != null) playlistTracks(command.playlistId!!) else "" to emptyList<PlayableTrack>()
        val listed = tracks.indexOfFirst { it.wearId() == songId }
        when {
            queued >= 0 -> player.seekToQueueItem(queued)
            listed >= 0 -> player.playQueue(tracks, startIndex = listed, sourceLabel = title)
            command.title.isNullOrBlank() -> return
            else -> {
                player.play(watchSong(songId, command.title!!, command.artist.orEmpty()), sourceLabel = "Watch", startPositionMs = position)
                return
            }
        }
        // The song starts from the beginning and only accepts a place once it plays.
        handover?.cancel()
        handover = scope.launch {
            withTimeoutOrNull(15_000L) { player.state.first { it.current?.wearId() == songId && it.isPlaying } } ?: return@launch
            player.seekTo(position)
        }
    }

    override suspend fun command(command: PlaybackCommand): Unit = withContext(Dispatchers.Main.immediate) {
        when (command.action) {
            PlaybackCommand.Action.PLAY -> player.resume()
            PlaybackCommand.Action.PAUSE -> player.pause()
            PlaybackCommand.Action.TOGGLE_PLAY_PAUSE -> player.togglePlayPause()
            PlaybackCommand.Action.SKIP_NEXT -> player.next()
            PlaybackCommand.Action.SKIP_PREVIOUS -> player.previous()
            PlaybackCommand.Action.SEEK -> if (command.songId == null || command.songId == player.state.value.current?.wearId()) {
                command.positionMs?.takeIf { it >= 0 }?.let { player.seekTo(it) }
            }
            PlaybackCommand.Action.TOGGLE_SHUFFLE -> player.toggleShuffle()
            PlaybackCommand.Action.CYCLE_REPEAT -> player.cycleRepeatMode()
            PlaybackCommand.Action.TOGGLE_LIKE -> player.state.value.current?.let {
                if (command.songId == null || command.songId == it.wearId()) trackLikeController.toggle(it)
            }
            PlaybackCommand.Action.ADJUST_VOLUME -> command.volumeDelta?.takeIf { it.isFinite() && it != 0f }?.let {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    if (it > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            }
            PlaybackCommand.Action.CONTINUE_ON_PHONE -> continueFromWatch(command)
            PlaybackCommand.Action.PLAY_QUEUE_INDEX -> {
                command.queueTargetIndex(player.state.value.queue)?.let { player.seekToQueueItem(it) }
            }
            PlaybackCommand.Action.PLAY_PLAYLIST, PlaybackCommand.Action.PLAY_TRACK -> {
                val id = command.playlistId ?: return@withContext
                val (title, tracks) = playlistTracks(id)
                val index = command.trackIndex ?: 0
                val target = tracks.getOrNull(index) ?: return@withContext
                if (command.songId != null && target.wearId() != command.songId) return@withContext
                player.playQueue(tracks, startIndex = index, sourceLabel = title)
            }
        }
    }

    override suspend fun sendPlaybackState(nodeId: String): Unit = withContext(Dispatchers.Main.immediate) {
        send(nodeId, WearableProtocol.PATH_PLAYBACK_MESSAGE, json.encodeToString(playbackState()))
    }

    override suspend fun send(nodeId: String, path: String, payload: String) = withContext(Dispatchers.IO) {
        val bytes = payload.toByteArray(Charsets.UTF_8)
        require(bytes.size <= 90_000) { "Wear message exceeds safe transport size" }
        messageClient.sendMessage(nodeId, path, bytes).await()
        Unit
    }

    private suspend fun publish(path: String, payload: String, artwork: String? = null, artworkItems: Map<String, String> = emptyMap()) =
        withContext(Dispatchers.IO) {
            require(payload.toByteArray(Charsets.UTF_8).size <= 90_000)
            val request = PutDataMapRequest.create(path)
            request.dataMap.putString("payload", payload)
            artwork?.let { uri -> artworkAsset(uri, PLAYING_ARTWORK_PX)?.let { request.dataMap.putAsset("artwork", it) } }
            for ((key, uri) in artworkItems) artworkAsset(uri)?.let { request.dataMap.putAsset(key, it) }
            dataClient.putDataItem(request.asPutDataRequest().setUrgent()).await()
            Unit
        }

    private suspend fun artworkAsset(uri: String, px: Int = LIST_ARTWORK_PX): Asset? {
        val key = "$px:$uri"
        synchronized(artworkCache) { if (artworkCache.containsKey(key)) return artworkCache[key] }
        val result = context.imageLoader.execute(
            ImageRequest.Builder(context).data(uri).size(px).allowHardware(false).build(),
        )
        val asset = (result as? SuccessResult)?.drawable?.toBitmap(px, px)?.let { bitmap ->
            ByteArrayOutputStream().use { bytes ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, bytes)
                Asset.createFromBytes(bytes.toByteArray())
            }
        }
        synchronized(artworkCache) { artworkCache[key] = asset }
        return asset
    }

    private suspend fun attempt(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        Log.w("PhoneWearableBridge", "Wear sync failed", error)
        false
    }
}

internal fun PlayableTrack.wearId(): String {
    val stable = videoId ?: internalTrackId
    if (stable != null && stable.length <= 128) return stable
    val local = stable ?: playbackUrl ?: "$artist|$title"
    return "local:" + java.security.MessageDigest.getInstance("SHA-256").digest(local.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

private fun PlayableTrack.toWearTrackItem() = WearTrackItem(id = wearId(), title = title.take(500),
    artist = artist.take(500), album = album.orEmpty().take(500), artworkUrl = artworkUrl.smallArtwork(), durationMs = durationMs ?: 0)

private fun DownloadedTrackEntity.toPhoneTrack() = PlayableTrack(title = title, artist = artist, album = album,
    artworkUrl = artworkUrl, internalTrackId = trackKey, playbackUrl = mediaStoreUri ?: filePath, durationMs = durationMs)

private const val LIST_ARTWORK_PX = 96
/** The playing song's cover fills the watch screen. */
private const val PLAYING_ARTWORK_PX = 320

private fun String?.smallArtwork(px: Int = LIST_ARTWORK_PX): String? = this?.replace(Regex("=w\\d+-h\\d+"), "=w$px-h$px")

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** A song only the watch is playing. Its id is a YouTube id, or one that means nothing outside the watch. */
internal fun watchSong(songId: String, title: String, artist: String, album: String? = null) =
    PlayableTrack(title = title, artist = artist, album = album, videoId = songId.takeIf(VIDEO_ID::matches))

internal fun PlaybackCommand.queueTargetIndex(queue: List<PlayableTrack>): Int? {
    val index = trackIndex ?: return null
    val track = queue.getOrNull(index) ?: return null
    return index.takeIf { songId != null && track.wearId() == songId }
}
