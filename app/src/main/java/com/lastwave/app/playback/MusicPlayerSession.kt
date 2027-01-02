package com.lastwave.app.playback

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import com.lastwave.app.data.local.musicHapticsConfig
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricsResult
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import android.media.MediaCodecList
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import com.lastwave.app.R
import com.lastwave.app.data.download.Fmp4IndexBuilder
import com.lastwave.app.data.plugin.SegmentedMpdBuilder
import coil.imageLoader
import coil.request.ImageRequest
import com.lastwave.app.data.discover.DiscoverRepository
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.CacheStoragePolicy
import com.lastwave.app.data.local.AdaptiveCacheEvictor
import com.lastwave.app.data.local.EqualizerPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.ConfirmedUnplayableMediaException
import com.lastwave.app.data.music.YouTubeAudioStream
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YOUTUBE_WEB_USER_AGENT
import com.lastwave.app.data.lossless.LosslessAudioStream
import com.lastwave.app.data.lossless.LosslessMusicApi
import com.lastwave.app.data.network.NetworkMonitor
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.plugin.ModuleDrmFactory
import com.lastwave.app.data.plugin.SegmentedDashBridge
import com.lastwave.app.data.plugin.stableCacheKey
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.playback.resolve.MetadataLog
import com.lastwave.app.playback.resolve.PlaybackStartupLog
import com.lastwave.app.playback.resolve.StreamCache
import com.lastwave.app.playback.resolve.StreamResolveCoordinator
import com.lastwave.app.playback.resolve.TrackIdentity
import com.lastwave.app.playback.resolve.playbackIdentity
import com.lastwave.app.playback.resolve.toYouTubeAudioStream
import com.lastwave.app.playback.usb.UsbExclusivePrefs
import com.lastwave.app.widget.WidgetUpdater
import kotlinx.coroutines.flow.first
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.isActive
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random


internal data class RestoredSessionSnapshot(
    val session: PersistedPlaybackSession,
    val restoredQueue: List<PlayableTrack>,
    val restoredIndex: Int,
    val restoredDuration: Long,
)

internal fun MusicPlayer.readRestoredSessionSnapshot(): RestoredSessionSnapshot? {
    val raw = playbackPreferences.getString(PLAYBACK_SESSION_KEY, null) ?: return null
    val session = runCatching {
        persistenceJson.decodeFromString<PersistedPlaybackSession>(raw)
    }.getOrElse {
        return null
    }.let { saved ->
        // Sessions saved before the position moved to its own file only carry it inline.
        saved.copy(positionMs = playbackPositionPreferences.getLong(PLAYBACK_POSITION_KEY, saved.positionMs))
    }
    val restoredQueue = session.queue
        .filter { it.title.isNotBlank() && it.artist.isNotBlank() }
        .map { it.persistable() }
    if (restoredQueue.isEmpty()) return null
    val restoredIndex = session.currentIndex.coerceIn(restoredQueue.indices)
    val restoredDuration = session.durationMs.takeIf { it > 0L }
        ?: restoredQueue[restoredIndex].durationMs
        ?: findKnownDuration(restoredQueue[restoredIndex])
        ?: 0L
    return RestoredSessionSnapshot(
        session = session,
        restoredQueue = restoredQueue,
        restoredIndex = restoredIndex,
        restoredDuration = restoredDuration,
    )
}

internal fun MusicPlayer.applyRestoredSessionSnapshot(snapshot: RestoredSessionSnapshot): Boolean {
    val (session, restoredQueue, restoredIndex, restoredDuration) = snapshot
    clearManualQueueState()
    discoverQueueActive = session.isEndlessQueue && session.sourceLabel == "Discover"
    explicitMixActive = session.isEndlessQueue && session.isExplicitMix
    radioQueueActive = session.isEndlessQueue && session.sourceLabel != "Discover" &&
        (autoplaySimilarEnabled || explicitMixActive)
    _state.update { live -> MusicPlayerState(
        current = restoredQueue[restoredIndex],
        queue = restoredQueue,
        currentIndex = restoredIndex,
        sourceLabel = session.sourceLabel,
        previewSessionId = session.previewSessionId.ifBlank { java.util.UUID.randomUUID().toString() },
        isEndlessQueue = session.isEndlessQueue,
        positionMs = session.positionMs.coerceAtLeast(0),
        durationMs = restoredDuration,
        shuffleEnabled = session.shuffleEnabled,
        repeatMode = session.repeatMode,
        speed = session.speed,
        pitch = session.pitch,
    ).withSubsystemStateFrom(live) }
    durationOwnerMediaId = restoredQueue[restoredIndex].mediaIdKey()
    val prepared = session.copy(
        queue = restoredQueue,
        currentIndex = restoredIndex,
    )
    if (playerDelegate.isInitialized() && player.mediaItemCount == 0 &&
        android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
    ) {
        pendingRestoredSession = null
        applyRestoredSessionToPlayer(player, prepared)
    } else {
        pendingRestoredSession = prepared
    }
    restoredQueue[restoredIndex].videoId?.takeIf(String::isNotBlank)?.let { videoId ->
        applicationScope.launch(Dispatchers.IO) { innerTube.warmPlaybackCipher(videoId) }
    }
    return true
}

internal fun MusicPlayer.restorePlaybackSession(): Boolean {
    sessionRestoreGeneration++
    if (!playbackPreferences.contains(PLAYBACK_SESSION_KEY)) return false
    val snapshot = readRestoredSessionSnapshot()
    if (snapshot == null) {
        clearPersistedPlaybackSession()
        return false
    }
    return applyRestoredSessionSnapshot(snapshot)
}

internal fun MusicPlayer.restorePlaybackSessionAsync() {
    if (sessionRestoreJob?.isActive == true) return
    val startGeneration = sessionRestoreGeneration
    sessionRestoreJob = applicationScope.launch(Dispatchers.IO) {
        val hasSavedKey = runCatching {
            playbackPreferences.contains(PLAYBACK_SESSION_KEY)
        }.getOrDefault(false)
        if (!hasSavedKey) return@launch
        val snapshot = runCatching { readRestoredSessionSnapshot() }.getOrElse { error ->
            android.util.Log.e("MusicPlayer", "Playback restore failed", error)
            null
        }
        withContext(Dispatchers.Main.immediate) {
            if (sessionRestoreGeneration != startGeneration || _state.value.current != null) {
                return@withContext
            }
            if (snapshot == null) {
                clearPersistedPlaybackSession()
            } else {
                applyRestoredSessionSnapshot(snapshot)
            }
        }
    }
}

    /**
     * Narrow gate for the dead-videoId rematch: only explicit unplayability
     * (video removed, region-locked, no playable format) â€” never transient
     * network trouble, which must reach the normal retry path untouched.
     */
internal fun MusicPlayer.isDeadVideoIdFailure(error: Throwable): Boolean =
        error.causeChain().any { cause ->
            cause is ConfirmedUnplayableMediaException ||
                (cause is java.io.IOException && cause.message?.let { msg ->
                    msg.contains("Unable to resolve a playable audio stream", ignoreCase = true) ||
                    msg.contains("No reliable YouTube Music match found", ignoreCase = true) ||
                    msg.contains("No playable match found", ignoreCase = true)
                } == true)
        }

internal fun MusicPlayer.isExplicitlyUnplayableFailure(error: Throwable): Boolean =
        error.causeChain().any { cause ->
            cause is ConfirmedUnplayableMediaException ||
                (cause is java.io.IOException && cause.message?.let { msg ->
                    msg.contains("No reliable YouTube Music match found", ignoreCase = true) ||
                    msg.contains("No playable match found", ignoreCase = true) ||
                    msg.contains("Unable to resolve a playable audio stream", ignoreCase = true) ||
                    msg.contains("No video ID or search query available", ignoreCase = true) ||
                    msg.contains("Rejected mismatched stream", ignoreCase = true) ||
                    msg.contains("No audio stream available", ignoreCase = true)
                } == true)
        }

internal fun MusicPlayer.isUnsupportedMediaFailure(error: Throwable): Boolean =
        error.causeChain().filterIsInstance<PlaybackException>().any {
            it.errorCode in PERMANENT_PLAYBACK_ERROR_CODES
        }

internal fun Throwable.causeChain(): Sequence<Throwable> =
        generateSequence(this) { it.cause }.take(12)

/** Remote stream URLs expire, so only local file/content URLs survive a restart. */
internal fun PlayableTrack.persistable(): PlayableTrack {
    val isLocal = playbackUrl?.let { url ->
        url.startsWith("/") || url.startsWith("content://") || url.startsWith("file://")
    } == true
    return if (isLocal) this else copy(playbackUrl = null, playbackMimeType = null)
}

internal fun MusicPlayer.persistPlaybackSession() {
        val snapshot = _state.value
        // The desktop saves its own queue; the phone's saved session waits for sync to end.
        if (snapshot.isDesktopSync) return
        val sourceQueue = snapshot.queue.ifEmpty {
            snapshot.current?.let(::listOf).orEmpty()
        }
        if (sourceQueue.isEmpty()) return
        val sourceIndex = snapshot.currentIndex.coerceIn(sourceQueue.indices)
        previewQueueRepository.get().recordQueue(sourceQueue, snapshot.sourceLabel, sourceIndex, snapshot.previewSessionId)
        // A queue that fits is saved whole. Trimming played songs off the
        // front shrank playlists after a restart, and under shuffle those
        // "earlier" list positions are usually songs that have not played yet.
        val startIndex = if (sourceQueue.size <= MAX_PERSISTED_QUEUE_SIZE) 0
        else (sourceIndex - RESTORED_PREVIOUS_TRACKS).coerceAtLeast(0)
        val endIndex = minOf(sourceQueue.size, startIndex + MAX_PERSISTED_QUEUE_SIZE)
        val persistedIndex = sourceIndex - startIndex
        val persistedShuffleOrder = if (
            snapshot.shuffleEnabled && startIndex == 0 && endIndex == sourceQueue.size &&
            Looper.myLooper() == Looper.getMainLooper() && playerDelegate.isInitialized() &&
            player.shuffleModeEnabled && player.mediaItemCount == sourceQueue.size
        ) currentPlayOrder() else emptyList()
        val currentDuration = snapshot.durationMs.takeIf { it > 0L }
            ?: snapshot.current?.durationMs
            ?: 0L
        val positionMs = snapshot.positionMs.coerceAtLeast(0)
        // Position is kept out of the signature and saved to its own tiny file:
        // bucketing it in here re-encoded the whole queue and rewrote the session
        // file every 5 s of playback.
        val signature = buildString {
            append(endIndex - startIndex).append('|')
            append(persistedIndex).append('|')
            append(sourceQueue[sourceIndex].persistable().queueKey()).append('|')
            append(sourceQueue[sourceIndex].startInVideoMode).append('|')
            append(snapshot.previewSessionId).append('|')
            append(snapshot.sourceLabel).append('|')
            append(snapshot.isEndlessQueue).append('|')
            append(explicitMixActive).append('|')
            append(snapshot.shuffleEnabled).append('|')
            append(snapshot.repeatMode).append('|')
            append(snapshot.speed).append('|')
            append(snapshot.pitch).append('|')
            append(currentDuration).append('|')
            append(persistedShuffleOrder.hashCode())
        }
        val positionBucket = positionMs / POSITION_PERSIST_INTERVAL_MS
        if (signature != lastPersistedSignature) {
            val session = PersistedPlaybackSession(
                queue = sourceQueue.subList(startIndex, endIndex).map { it.persistable() },
                currentIndex = persistedIndex,
                positionMs = positionMs,
                sourceLabel = snapshot.sourceLabel,
                previewSessionId = snapshot.previewSessionId,
                isEndlessQueue = snapshot.isEndlessQueue,
                isExplicitMix = explicitMixActive,
                shuffleEnabled = snapshot.shuffleEnabled,
                repeatMode = snapshot.repeatMode,
                speed = snapshot.speed,
                pitch = snapshot.pitch,
                durationMs = currentDuration,
                shuffleOrder = persistedShuffleOrder,
            )
            lastPersistedSignature = signature
            val generation = ++persistenceGeneration
            playbackPersistenceJob?.cancel()
            playbackPersistenceJob = applicationScope.launch(Dispatchers.IO) {
                val encoded = runCatching { persistenceJson.encodeToString(session) }.getOrNull()
                    ?: return@launch
                synchronized(playbackPersistenceLock) {
                    if (generation == persistenceGeneration) {
                        playbackPreferences.edit().putString(PLAYBACK_SESSION_KEY, encoded).apply()
                    }
                }
            }
        } else if (positionBucket == lastPersistedPositionBucket) {
            return
        }
        lastPersistedPositionBucket = positionBucket
        playbackPositionPreferences.edit().putLong(PLAYBACK_POSITION_KEY, positionMs).apply()
    }

internal fun MusicPlayer.clearPersistedPlaybackSession() {
        sessionRestoreGeneration++
        sessionRestoreJob?.cancel()
        sessionRestoreJob = null
        pendingRestoredSession = null
        persistenceGeneration++
        playbackPersistenceJob?.cancel()
        playbackPersistenceJob = null
        lastPersistedSignature = ""
        lastPersistedPositionBucket = -1L
        synchronized(playbackPersistenceLock) {
            playbackPreferences.edit().remove(PLAYBACK_SESSION_KEY).apply()
            playbackPositionPreferences.edit().remove(PLAYBACK_POSITION_KEY).apply()
        }
    }

