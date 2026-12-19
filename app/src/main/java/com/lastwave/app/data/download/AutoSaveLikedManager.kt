package com.lastwave.app.data.download

import android.util.Log
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.local.AUTO_SAVE_QUALITY_OVERRIDES
import com.lastwave.app.data.local.DOWNLOAD_QUALITY_MATCH_PLAYING
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.data.playlist.TrackLikeController
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.isFlacLikeCodec
import com.lastwave.app.playback.isLocalTrack
import com.lastwave.app.playback.isSpatialAudioCodec
import com.lastwave.app.playback.toGeneratedTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Watches playback and automatically downloads tracks that belong to the user's
 * Liked Songs playlist using either the active playing quality tier or the user's
 * explicit auto-save quality override.
 *
 * Waits a brief settle window while playback is actively advancing without an
 * in-flight quality upgrade so quick skips are ignored and fast-start streams
 * settle before saving (and reuse bytes already cached by playback).
 */
@Singleton
class AutoSaveLikedManager internal constructor(
    private val musicPlayer: MusicPlayer,
    private val trackLikeController: TrackLikeController,
    private val trackDownloadManager: TrackDownloadManager,
    private val settingsPreferences: SettingsPreferences,
    private val applicationScope: CoroutineScope,
    private val settleDelayMs: Long,
) {
    @Inject
    constructor(
        musicPlayer: MusicPlayer,
        trackLikeController: TrackLikeController,
        trackDownloadManager: TrackDownloadManager,
        settingsPreferences: SettingsPreferences,
        applicationScope: CoroutineScope,
    ) : this(
        musicPlayer = musicPlayer,
        trackLikeController = trackLikeController,
        trackDownloadManager = trackDownloadManager,
        settingsPreferences = settingsPreferences,
        applicationScope = applicationScope,
        settleDelayMs = DEFAULT_SETTLE_DELAY_MS,
    )

    @Volatile private var started = false
    private var observerJob: Job? = null
    private var pendingJob: Job? = null
    private var pendingSignature: String? = null
    @Volatile private var lastSessionKey: String? = null
    @Volatile private var lastCompletedSignature: String? = null

    @Synchronized
    fun start() {
        if (started) return
        started = true
        observerJob = applicationScope.launch(Dispatchers.Main.immediate) {
            combine(
                musicPlayer.stateWithoutProgress,
                trackLikeController.likedTrackKeys,
                settingsPreferences.settings
                    .map { it.autoSaveLikedOnPlay to it.autoSaveLikedQuality }
                    .distinctUntilChanged(),
            ) { state, likedKeys, autoSaveConfig ->
                Triple(state, likedKeys, autoSaveConfig)
            }.collect { (state, likedKeys, autoSaveConfig) ->
                onSnapshot(state, likedKeys, autoSaveConfig.first, autoSaveConfig.second)
            }
        }
    }

    private fun onSnapshot(
        state: MusicPlayerState,
        likedKeys: Set<String>,
        enabled: Boolean,
        configuredQuality: Int,
    ) {
        if (!enabled) {
            cancelPending()
            lastSessionKey = null
            lastCompletedSignature = null
            return
        }

        val track = state.current
        if (track == null || !isEligibleForAutoSave(track)) {
            cancelPending()
            return
        }

        val sessionKey = sessionKeyFor(state) ?: return
        if (sessionKey != lastSessionKey) {
            lastSessionKey = sessionKey
            lastCompletedSignature = null
        }

        if (!trackLikeController.isLiked(track, likedKeys)) {
            cancelPending()
            return
        }

        if (!state.isPlaying || state.isBuffering || state.isCasting ||
            state.qualitySwitch != null || state.isQualityUpgradePending
        ) {
            cancelPending()
            return
        }

        val quality = resolveAutoSaveDownloadQuality(state, configuredQuality) ?: run {
            cancelPending()
            return
        }

        val signature = "$sessionKey|$quality"
        if (signature == lastCompletedSignature) {
            cancelPending()
            return
        }
        if (signature == pendingSignature && pendingJob?.isActive == true) {
            return
        }

        cancelPending()
        pendingSignature = signature
        pendingJob = applicationScope.launch(Dispatchers.Main.immediate) {
            try {
                if (settleDelayMs > 0L) delay(settleDelayMs)
                val alreadyHandled = withContext(Dispatchers.IO) {
                    trackDownloadManager.isDownloading(track.title, track.artist) ||
                        trackDownloadManager.isTrackDownloaded(track.title, track.artist)
                }
                if (!alreadyHandled) {
                    val videoId = track.videoId?.takeIf { it.isNotBlank() }
                        ?: track.toGeneratedTrack().youtubeVideoIdOrNull()
                    val durationMs = track.durationMs?.takeIf { it > 0L }
                        ?: state.durationMs.takeIf { it > 0L }
                    trackDownloadManager.downloadTrack(
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        artworkUrl = track.artworkUrl,
                        videoId = videoId,
                        durationMs = durationMs,
                        qualityOverride = quality,
                    )
                }
                lastCompletedSignature = signature
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Auto-save check failed for ${track.title} by ${track.artist}", e)
            } finally {
                if (pendingSignature == signature) {
                    pendingSignature = null
                }
            }
        }
    }

    private fun cancelPending() {
        pendingJob?.cancel()
        pendingJob = null
        pendingSignature = null
    }

    companion object {
        private const val TAG = "AutoSaveLikedManager"
        internal const val DEFAULT_SETTLE_DELAY_MS = 2_500L

        internal fun isEligibleForAutoSave(track: PlayableTrack): Boolean =
            track.title.isNotBlank() &&
                track.artist.isNotBlank() &&
                track.mediaType == MediaType.SONG &&
                track.showId.isNullOrBlank() &&
                !track.artist.equals("Podcast", ignoreCase = true) &&
                !track.isLocalTrack()

        internal fun sessionKeyFor(state: MusicPlayerState): String? {
            val track = state.current ?: return null
            val idPart = track.videoId?.takeIf { it.isNotBlank() }
                ?: track.internalTrackId?.takeIf { it.isNotBlank() }
                ?: "${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}"
            return "${state.currentIndex}|$idPart"
        }

        /**
         * Resolves the target download quality from the active [AutoSaveLikedManager]
         * preference: honors an explicit override in [AUTO_SAVE_QUALITY_OVERRIDES],
         * or falls back to [resolvePlayingDownloadQuality] for [DOWNLOAD_QUALITY_MATCH_PLAYING].
         */
        internal fun resolveAutoSaveDownloadQuality(
            state: MusicPlayerState,
            configuredQuality: Int,
        ): Int? = when {
            configuredQuality in AUTO_SAVE_QUALITY_OVERRIDES -> configuredQuality
            configuredQuality == DOWNLOAD_QUALITY_MATCH_PLAYING -> resolvePlayingDownloadQuality(state)
            else -> resolvePlayingDownloadQuality(state)
        }

        /**
         * Maps the live [MusicPlayerState] quality metadata to the closest
         * download tier in [AUTO_SAVE_QUALITY_OVERRIDES], returning `null` until
         * the active stream's quality is known.
         */
        internal fun resolvePlayingDownloadQuality(state: MusicPlayerState): Int? {
            state.playingQualityTier?.takeIf { it in AUTO_SAVE_QUALITY_OVERRIDES }?.let { return it }
            val codec = state.audioCodec
            val rateKHz = state.samplingRateKHz
            val depth = state.bitDepth
            val bitrate = state.bitrateKbps

            return when {
                isSpatialAudioCodec(codec) -> LosslessMusicApi.QUALITY_DOLBY_ATMOS
                state.isLossless || isFlacLikeCodec(codec) -> when {
                    (rateKHz ?: 0.0) > 96.0 -> LosslessMusicApi.QUALITY_MAX_HI_RES
                    (depth ?: 0) > 16 || (rateKHz ?: 0.0) > 48.0 -> LosslessMusicApi.QUALITY_HI_RES_96
                    else -> LosslessMusicApi.QUALITY_CD_LOSSLESS
                }
                codec?.contains("OPUS", ignoreCase = true) == true ->
                    if (bitrate != null && bitrate in 1..96) LosslessMusicApi.QUALITY_DATA_SAVER
                    else LosslessMusicApi.QUALITY_YOUTUBE
                bitrate != null && bitrate in 1..96 -> LosslessMusicApi.QUALITY_DATA_SAVER
                codec?.contains("MP3", ignoreCase = true) == true || (bitrate ?: 0) >= 280 ->
                    LosslessMusicApi.QUALITY_MP3_320
                codec != null || bitrate != null -> LosslessMusicApi.QUALITY_YOUTUBE
                else -> null
            }
        }
    }
}
