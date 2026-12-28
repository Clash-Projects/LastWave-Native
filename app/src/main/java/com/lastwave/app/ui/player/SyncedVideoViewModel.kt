package com.lastwave.app.ui.player

import kotlinx.coroutines.Job
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import com.lastwave.app.playback.ChunkedRangeDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.lastwave.app.R
import com.lastwave.app.data.music.YouTubeVideoStream
import com.lastwave.app.data.music.TextMatch
import com.lastwave.app.data.video.SyncedVideoRepository
import com.lastwave.app.data.video.VideoSearchCandidate
import com.lastwave.app.data.video.extractYoutubeVideoId
import com.lastwave.app.data.video.shouldPreloadVideo
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.mediaIdKey
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs

private const val TAG = "SyncedVideoViewModel"


sealed interface SyncedVideoUiState {
    data object Loading : SyncedVideoUiState
    data class Ready(
        val bundle: com.lastwave.app.data.music.SyncedVideoStreamBundle,
        val activeStream: YouTubeVideoStream,
        val selectedHeight: Int? = null,
        val adaptiveFailed: Boolean = false,
    ) : SyncedVideoUiState {
        val stream: YouTubeVideoStream get() = activeStream
        val isAuto: Boolean get() = selectedHeight == null || selectedHeight <= 0
        private val adaptiveUri: String?
            get() = bundle.adaptiveManifestUri.takeIf { isAuto && !adaptiveFailed }
        val usesAdaptive: Boolean get() = adaptiveUri != null
        val playbackUri: String get() = adaptiveUri ?: activeStream.url
        val playbackMimeType: String?
            get() = if (usesAdaptive) MimeTypes.APPLICATION_MPD else activeStream.mimeType?.takeIf { it.isNotBlank() }
        val currentQualityLabel: String
            get() = if (isAuto) "Auto" else activeStream.displayQuality
    }
    data class Error(val message: String, val noMatchingVideo: Boolean = false) : SyncedVideoUiState
}

sealed interface VideoPickerUiState {
    data object Hidden : VideoPickerUiState
    data object Loading : VideoPickerUiState
    data class Results(val candidates: List<VideoSearchCandidate>, val savedVideoId: String?) : VideoPickerUiState
    data class Error(val message: String) : VideoPickerUiState
}

internal data class VideoEntry(val mediaId: String, val startInVideoMode: Boolean)

internal fun PlayableTrack.videoEntry() = VideoEntry(mediaIdKey(), startInVideoMode)

internal fun PlayableTrack.selectedVideoId(savedOverride: () -> String?): String? =
    if (startInVideoMode) videoId else savedOverride()

@HiltViewModel
class SyncedVideoViewModel @Inject constructor(
    private val videoRepository: SyncedVideoRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
) : ViewModel() {
    private val _uiState = MutableStateFlow<SyncedVideoUiState>(SyncedVideoUiState.Loading)
    val uiState: StateFlow<SyncedVideoUiState> = _uiState.asStateFlow()

    private val _isVideoActive = MutableStateFlow(false)
    val isVideoActive: StateFlow<Boolean> = _isVideoActive.asStateFlow()

    private val videoPrefs by lazy { appContext.getSharedPreferences(VIDEO_PREFS_NAME, android.content.Context.MODE_PRIVATE) }
    private val videoOverridePrefs by lazy {
        appContext.getSharedPreferences(VIDEO_OVERRIDE_PREFS_NAME, android.content.Context.MODE_PRIVATE)
    }
    private val _videoPickerState = MutableStateFlow<VideoPickerUiState>(VideoPickerUiState.Hidden)
    val videoPickerState: StateFlow<VideoPickerUiState> = _videoPickerState.asStateFlow()
    private var linkRefreshesLeft = 0
    private var refreshLinks: ((String?) -> Unit)? = null
    private var alignJob: Job? = null
    private var alignedVideoId: String? = null
    private var currentAudioVideoId: String? = null
    private var videoPickerRequest: PlayableTrack? = null
    private var videoSearchJob: Job? = null

    private var playingEntry: VideoEntry? = null
    private var playingIndex = -1
    private var playingQueueEntryId: Long? = null
    private var currentKey: Pair<VideoEntry, String?>? = null
    private var loadJob: Job? = null
    private var preloadJob: Job? = null

    /** Shared HTTP factory for video streams – reused across cover and fullscreen players. */
    val httpFactory by lazy { OkHttpDataSource.Factory(videoMediaHttp(appContext)) }

    private var _playerInitialized = false

    /** Shared ExoPlayer surviving composition exits. Released only when ViewModel is cleared. */
    @OptIn(UnstableApi::class)
    val player: ExoPlayer by lazy {
        _playerInitialized = true
        val defaultDataSourceFactory = DefaultDataSource.Factory(appContext, httpFactory)
        val chunkedFactory = DataSource.Factory {
            ChunkedRangeDataSource(defaultDataSourceFactory.createDataSource(), chunkSize = 256 * 1024L)
        }
        adaptiveVideoPlayerBuilder(appContext, chunkedFactory)
            .build()
            .apply {
                volume = 0f
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
            }
    }

    // Track transitions also arrive while Now Playing is collapsed or the activity is stopped.
    internal fun onTrackChanged(state: MusicPlayerState, explicitPlay: Boolean = false) {
        val entry = state.current?.videoEntry()
        val queueEntryChanged = if (state.currentQueueEntryId != null && playingQueueEntryId != null) {
            state.currentQueueEntryId != playingQueueEntryId
        } else {
            // The initial snapshot precedes Media3 assigning an ID. Keep any choice made while loading.
            state.currentIndex != playingIndex &&
                state.queue.getOrNull(playingIndex)?.videoEntry() == entry
        }
        playingIndex = state.currentIndex
        playingQueueEntryId = state.currentQueueEntryId
        if (entry == playingEntry && !queueEntryChanged && !explicitPlay) return
        playingEntry = entry
        preloadJob?.cancel()
        dismissVideoPicker()
        if (currentKey?.first != entry) clearVideo()
        _isVideoActive.value = entry?.startInVideoMode == true
    }

    private fun clearVideo() {
        loadJob?.cancel()
        alignJob?.cancel()
        alignedVideoId = null
        currentKey = null
        refreshLinks = null
        _uiState.value = SyncedVideoUiState.Loading
        if (_playerInitialized) {
            player.stop()
            player.clearMediaItems()
        }
    }

    fun setVideoActive(active: Boolean) {
        _isVideoActive.value = active
        if (active) {
            val nowMs = System.currentTimeMillis()
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                videoPrefs.edit().putLong(PREF_VIDEO_LAST_USED_MS, nowMs).apply()
            }
            startAlignmentIfNeeded()
        }
    }

    internal fun stateFor(track: PlayableTrack, state: SyncedVideoUiState): SyncedVideoUiState =
        if (currentKey?.first == track.videoEntry()) state else SyncedVideoUiState.Loading

    fun isVideoUnavailableFor(track: PlayableTrack, state: SyncedVideoUiState): Boolean =
        state is SyncedVideoUiState.Error && state.noMatchingVideo && currentKey?.first == track.videoEntry()

    /** Readies the video before the tap, only for people likely to want one. */
    fun preloadVideo(track: PlayableTrack) {
        preloadJob?.cancel()
        preloadJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val lastUsedMs = videoPrefs.getLong(PREF_VIDEO_LAST_USED_MS, -1L).takeIf { it >= 0L }
            val batterySaverOn = appContext.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
            val preload = shouldPreloadVideo(lastUsedMs, System.currentTimeMillis(), batterySaverOn)
            Log.i(TAG, "Preload ${if (preload) "started" else "skipped"} for '${track.title}' (lastUsed=$lastUsedMs batterySaver=$batterySaverOn)")
            if (preload) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive == true) {
                        loadVideo(track)
                    }
                }
            }
        }
    }

    /** Downloads a few MB, so it waits for an open video unless the network is unmetered. */
    private fun startAlignmentIfNeeded() {
        val bundle = (_uiState.value as? SyncedVideoUiState.Ready)?.bundle ?: return
        val unmetered = appContext.getSystemService(android.net.ConnectivityManager::class.java)
            ?.isActiveNetworkMetered == false
        if ((!_isVideoActive.value && !unmetered) || alignedVideoId == bundle.videoId) return
        alignedVideoId = bundle.videoId
        val audioVideoId = currentAudioVideoId
        alignJob?.cancel()
        alignJob = viewModelScope.launch {
            // The sync loop seeks to the new offset once it lands.
            videoRepository.measureContentOffsetMs(bundle, audioVideoId)?.let { offsetMs ->
                val ready = _uiState.value as? SyncedVideoUiState.Ready
                if (isActive && ready?.bundle?.videoId == bundle.videoId) {
                    _uiState.value = ready.copy(bundle = ready.bundle.copy(introOffsetMs = offsetMs))
                }
            }
        }
    }

    fun loadVideo(track: PlayableTrack) {
        preloadJob?.cancel()
        val selectedVideoId = track.selectedVideoId { savedVideoOverride(track.title, track.artist) }
        val key = track.videoEntry() to selectedVideoId
        // Reattaching a surface or learning the duration must not restart a pending resolve.
        if (currentKey == key && (_uiState.value is SyncedVideoUiState.Ready || loadJob?.isActive == true)) return
        clearVideo()
        currentAudioVideoId = track.videoId
        currentKey = key
        linkRefreshesLeft = MAX_LINK_REFRESHES_PER_SONG
        refreshLinks = { avoidClientName -> resolveStream(track, selectedVideoId, avoidClientName) }
        resolveStream(track, selectedVideoId, avoidClientName = null)
    }

    private fun resolveStream(track: PlayableTrack, selectedVideoId: String?, avoidClientName: String?) {
        loadJob = viewModelScope.launch {
            _uiState.value = SyncedVideoUiState.Loading
            videoRepository.resolveVideo(
                track.title,
                track.artist,
                track.videoId,
                expectedDurationMs = track.durationMs,
                avoidClientName = avoidClientName,
                selectedVideoId = selectedVideoId,
            )
                .onSuccess { resolved ->
                    if (!isActive) return@launch
                    // A saved offset applies before the video starts, so there is no jump.
                    val savedOffset = videoRepository.savedOffsetMs(resolved, track.videoId)
                    if (savedOffset != null) Log.i(TAG, "Using saved offset $savedOffset ms for ${resolved.videoId}")
                    val bundle = savedOffset?.let { resolved.copy(introOffsetMs = it) } ?: resolved
                    _uiState.value = SyncedVideoUiState.Ready(
                        bundle = bundle,
                        activeStream = bundle.defaultStream,
                        selectedHeight = null,
                    )
                    startAlignmentIfNeeded()
                }
                .onFailure { error ->
                    if (!isActive) return@launch
                    _uiState.value = SyncedVideoUiState.Error(
                        message = error.message ?: "Unable to resolve video stream",
                        noMatchingVideo = error.message?.startsWith("No verified music video found") == true,
                    )
                }
        }
    }

    fun selectQuality(height: Int?) {
        val current = _uiState.value as? SyncedVideoUiState.Ready ?: return
        val targetStream = if (height == null || height <= 0) {
            current.bundle.defaultStream
        } else {
            current.bundle.availableStreams.firstOrNull { (it.height ?: 0) == height }
                ?: current.bundle.availableStreams.minByOrNull { abs((it.height ?: 0) - height) }
                ?: current.bundle.defaultStream
        }
        _uiState.value = current.copy(
            activeStream = targetStream,
            selectedHeight = height,
        )
    }

    /** A chosen quality falls back to Auto; a failed Auto stream surfaces Retry instead of a black frame. */
    fun onVideoPlaybackError() {
        val ready = _uiState.value as? SyncedVideoUiState.Ready ?: return
        if (ready.selectedHeight != null) {
            selectQuality(null)
            return
        }
        videoRepository.invalidate(ready.bundle.videoId)
        if (_playerInitialized) {
            player.stop()
            player.clearMediaItems()
        }
        // Links can die mid-song, so get new ones. The sync loop and load effect resume at the audio's position.
        if (linkRefreshesLeft > 0) {
            linkRefreshesLeft--
            Log.w(TAG, "Refreshing video links after ${ready.bundle.clientName} failed ($linkRefreshesLeft refreshes left)")
            refreshLinks?.invoke(ready.bundle.clientName)
            return
        }
        if (ready.usesAdaptive) {
            // The default stream passed its probe, so try it before giving up.
            _uiState.value = ready.copy(adaptiveFailed = true)
            return
        }
        if (fallBackToLowerStream(ready)) return
        _uiState.value = SyncedVideoUiState.Error(appContext.getString(R.string.video_stream_unavailable))
    }

    /** New links can't help a decoder that refuses the track, so this skips straight to other streams. */
    fun onNoVideoTrackSelected(playingUri: String?) {
        val ready = _uiState.value as? SyncedVideoUiState.Ready ?: return
        if (playingUri != ready.playbackUri) return
        Log.w(TAG, "No decoder took ${ready.activeStream.height}p (${ready.activeStream.codec}), adaptive=${ready.usesAdaptive}")
        if (ready.usesAdaptive) {
            _uiState.value = ready.copy(adaptiveFailed = true)
            return
        }
        if (fallBackToLowerStream(ready)) return
        if (_playerInitialized) player.stop()
        _uiState.value = SyncedVideoUiState.Error(appContext.getString(R.string.video_stream_unavailable))
    }

    private fun fallBackToLowerStream(ready: SyncedVideoUiState.Ready): Boolean {
        val failed = ready.activeStream
        val remaining = ready.bundle.availableStreams.filter { it.url != failed.url }
        val failedHeight = failed.height ?: 0
        val next = remaining.filter { (it.height ?: 0) < failedHeight }.maxByOrNull { it.height ?: 0 }
            ?: remaining.firstOrNull()
            ?: return false
        Log.w(TAG, "Video stream ${failed.height}p (${failed.codec}) failed; trying ${next.height}p (${next.codec})")
        _uiState.value = ready.copy(
            bundle = ready.bundle.copy(
                availableStreams = remaining,
                defaultStream = if (ready.bundle.defaultStream.url == failed.url) next else ready.bundle.defaultStream,
            ),
            activeStream = next,
            selectedHeight = null,
            adaptiveFailed = true,
        )
        return true
    }

    fun retry(track: PlayableTrack) {
        videoRepository.invalidate(track.videoId)
        currentKey = null
        loadVideo(track)
    }

    fun openVideoPicker(request: PlayableTrack) {
        videoSearchJob?.cancel()
        videoPickerRequest = request
        _videoPickerState.value = VideoPickerUiState.Loading
        videoSearchJob = viewModelScope.launch {
            val candidates = runCatching {
                videoRepository.searchVideoCandidates(request.title, request.artist, request.durationMs)
            }.getOrElse { error ->
                if (videoPickerRequest == request) {
                    _videoPickerState.value = VideoPickerUiState.Error(error.message ?: "Could not search videos")
                }
                return@launch
            }
            if (videoPickerRequest != request || _videoPickerState.value != VideoPickerUiState.Loading) return@launch
            _videoPickerState.value = VideoPickerUiState.Results(
                candidates = candidates,
                savedVideoId = savedVideoOverride(request.title, request.artist),
            )
        }
    }

    fun dismissVideoPicker() {
        videoSearchJob?.cancel()
        videoSearchJob = null
        _videoPickerState.value = VideoPickerUiState.Hidden
        videoPickerRequest = null
    }

    fun selectVideo(candidate: VideoSearchCandidate) {
        saveVideoOverride(candidate.videoId)
    }

    fun selectVideoUrl(input: String): Boolean {
        val videoId = extractYoutubeVideoId(input) ?: return false
        saveVideoOverride(videoId)
        return true
    }

    private fun saveVideoOverride(videoId: String) {
        val request = videoPickerRequest ?: return
        videoOverridePrefs.edit().putString(videoOverrideKey(request.title, request.artist), videoId).apply()
        dismissVideoPicker()
        loadVideo(request)
    }

    fun clearVideoOverride() {
        val request = videoPickerRequest ?: return
        videoOverridePrefs.edit().remove(videoOverrideKey(request.title, request.artist)).apply()
        dismissVideoPicker()
        loadVideo(request)
    }

    private fun savedVideoOverride(title: String, artist: String): String? =
        videoOverridePrefs.getString(videoOverrideKey(title, artist), null)

    private fun videoOverrideKey(title: String, artist: String): String =
        "${TextMatch.normalize(title)}|${TextMatch.normalize(artist)}"

    @OptIn(UnstableApi::class)
    override fun onCleared() {
        super.onCleared()
        if (_playerInitialized) {
            player.release()
        }
    }
}
