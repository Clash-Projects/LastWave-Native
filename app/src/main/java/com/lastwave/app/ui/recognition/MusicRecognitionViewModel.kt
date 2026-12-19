package com.lastwave.app.ui.recognition

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.recognition.AudioPlaybackCaptureService
import com.lastwave.app.data.recognition.AudioSignature
import com.lastwave.app.data.recognition.AudioSourceDetector
import com.lastwave.app.data.recognition.MicCapture
import com.lastwave.app.data.recognition.PcmResampler
import com.lastwave.app.data.recognition.RecognitionClient
import com.lastwave.app.data.recognition.RecognitionFailure
import com.lastwave.app.data.recognition.RecognizedSong
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.widget.wave.WaveWidgetNavigation
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class RecognitionError { PERMISSION, MICROPHONE, SILENCE, NO_MATCH, RATE_LIMITED, NETWORK, PLAYBACK }

sealed interface RecognitionState {
    data object Idle : RecognitionState
    data object Listening : RecognitionState
    data object Identifying : RecognitionState
    data class Found(
        val song: RecognizedSong,
        val isResolving: Boolean = false,
        val error: RecognitionError? = null,
    ) : RecognitionState
    data class Failed(val error: RecognitionError) : RecognitionState
}

@HiltViewModel
class MusicRecognitionViewModel @Inject constructor(
    private val client: RecognitionClient,
    private val innerTube: InnerTubeMusicApi,
    private val musicPlayer: MusicPlayer,
) : ViewModel() {

    private val _state = MutableStateFlow<RecognitionState>(RecognitionState.Idle)
    val state: StateFlow<RecognitionState> = _state.asStateFlow()

    private var job: Job? = null
    private var activeMediaProjection: MediaProjection? = null
    private var activeContext: Context? = null
    var hasPlaybackCaptureGrant: Boolean = false
        private set

    fun shouldUseInternalPlaybackCapture(context: Context): Boolean =
        AudioSourceDetector.shouldUseInternalPlaybackCapture(context)

    fun shouldUseInternalPlaybackCapture(audioManager: AudioManager): Boolean =
        AudioSourceDetector.shouldUseInternalPlaybackCapture(audioManager)

    /** Caller must already hold RECORD_AUDIO. */
    fun start(mediaProjection: MediaProjection? = null, context: Context? = null) {
        launchRecognition(context?.applicationContext, autoRoute = true, expectsProjection = mediaProjection != null) {
            mediaProjection
        }
    }

    /** The foreground service must be ready before obtaining the audio capture projection. */
    fun startWithProjectionResult(context: Context, resultCode: Int, data: Intent, autoRoute: Boolean = false) {
        val appContext = context.applicationContext
        launchRecognition(appContext, autoRoute, expectsProjection = true) {
            try {
                ContextCompat.startForegroundService(
                    appContext,
                    Intent(appContext, AudioPlaybackCaptureService::class.java),
                )
                val ready = withTimeoutOrNull(3000L) {
                    AudioPlaybackCaptureService.isForegroundReady.first { it }
                } == true
                if (ready) {
                    val manager = appContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                    manager?.getMediaProjection(resultCode, data)
                } else null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                null
            }.also { projection ->
                if (projection == null) AudioPlaybackCaptureService.stop(appContext)
            }
        }
    }

    private fun launchRecognition(
        appContext: Context?,
        autoRoute: Boolean,
        expectsProjection: Boolean,
        acquireProjection: suspend () -> MediaProjection?,
    ) {
        val previousJob = job
        previousJob?.cancel()
        job = viewModelScope.launch {
            // Wait for the old recorder's cleanup so it cannot stop the new session's service.
            withContext(NonCancellable) { previousJob?.join() }
            currentCoroutineContext().ensureActive()
            activeContext = appContext
            hasPlaybackCaptureGrant = expectsProjection
            _state.value = RecognitionState.Listening
            try {
                val projection = acquireProjection()
                activeMediaProjection = projection
                hasPlaybackCaptureGrant = projection != null
                executeRecognition(appContext, projection, autoRoute)
            } finally {
                runCatching { activeMediaProjection?.stop() }
                activeMediaProjection = null
                hasPlaybackCaptureGrant = false
                activeContext = null
                appContext?.let { AudioPlaybackCaptureService.stop(it) }
            }
        }
    }

    private suspend fun executeRecognition(appContext: Context?, mediaProjection: MediaProjection?, autoRoute: Boolean) {
        _state.value = try {
            val clip = MicCapture.record(LISTEN_MS, mediaProjection, appContext, autoRoute)
            if (MicCapture.isSilent(clip.samples)) {
                RecognitionState.Failed(RecognitionError.SILENCE)
            } else {
                _state.value = RecognitionState.Identifying
                val (signature, sampleMs) = withContext(Dispatchers.Default) {
                    val pcm = PcmResampler.resample(clip.samples, clip.sampleRate, AudioSignature.SAMPLE_RATE)
                    AudioSignature.toDataUri(pcm) to pcm.size * 1000L / AudioSignature.SAMPLE_RATE
                }
                val song = client.recognize(signature, sampleMs)
                currentCoroutineContext().ensureActive()
                RecognitionState.Found(song)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            RecognitionState.Failed(when (e) {
                is MicCapture.CaptureException -> RecognitionError.MICROPHONE
                is RecognitionFailure.NoMatch -> RecognitionError.NO_MATCH
                is RecognitionFailure.RateLimited -> RecognitionError.RATE_LIMITED
                else -> RecognitionError.NETWORK
            })
        }
    }

    fun onPermissionDenied() {
        dismiss()
        _state.value = RecognitionState.Failed(RecognitionError.PERMISSION)
    }

    fun playSong(song: RecognizedSong) = withPlayableSong(song) { track ->
        musicPlayer.play(track, sourceLabel = "Music recognition")
        WaveWidgetNavigation.requestOpen()
    }

    fun addToQueue(song: RecognizedSong) = withPlayableSong(song, musicPlayer::addToQueue)

    fun playNext(song: RecognizedSong) = withPlayableSong(song, musicPlayer::playNext)

    private fun withPlayableSong(song: RecognizedSong, action: (PlayableTrack) -> Unit) {
        val found = _state.value as? RecognitionState.Found ?: return
        if (found.song != song || found.isResolving) return
        _state.value = found.copy(isResolving = true, error = null)
        job = viewModelScope.launch {
            try {
                val match = innerTube.findBestMatch(song.title, song.artist, prefetchStreams = false)
                currentCoroutineContext().ensureActive()
                action(PlayableTrack(
                    title = match.title,
                    artist = match.artist,
                    album = match.album ?: song.album,
                    artworkUrl = match.artworkUrl ?: song.coverUrl,
                    videoId = match.videoId,
                    durationMs = match.durationSeconds?.takeIf { it > 0 }?.times(1_000L),
                ))
                _state.value = RecognitionState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                _state.value = found.copy(error = RecognitionError.PLAYBACK)
            }
        }
    }

    /** Stops listening or identifying and closes the sheet. */
    fun dismiss(context: Context? = null) {
        job?.cancel()
        runCatching { activeMediaProjection?.stop() }
        activeMediaProjection = null
        hasPlaybackCaptureGrant = false
        (context ?: activeContext)?.let { AudioPlaybackCaptureService.stop(it) }
        _state.value = RecognitionState.Idle
    }

    override fun onCleared() {
        dismiss()
        super.onCleared()
    }

    private companion object {
        const val LISTEN_MS = 10_000L
    }
}
