package com.lastwave.wear.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.WearApp
import com.lastwave.wear.ui.MainActivity
import java.io.IOException

internal enum class AfterError { RETRY, SKIP, STOP }

/** One bad song must not end the music, but without a connection every song would fail, so then it waits. */
internal fun afterError(offline: Boolean, refused: Boolean, failures: Int, hasNext: Boolean): AfterError = when {
    offline || failures > MAX_FAILURES -> AfterError.STOP
    // A link can run out in the middle of a song. A new one usually works.
    !refused && failures == 1 -> AfterError.RETRY
    hasNext -> AfterError.SKIP
    else -> AfterError.STOP
}

private const val MAX_FAILURES = 6

/** The cover for the player. The phone's own copies are only big enough for lists. */
internal fun WearTrackItem.fullCover(): String? =
    remoteArtworkUrl?.takeIf { it.startsWith("http") }?.replace(Regex("=w\\d+-h\\d+"), "=w320-h320")
        ?: artworkUrl?.replace(Regex("=w\\d+-h\\d+"), "=w320-h320")

@OptIn(UnstableApi::class)
class WearPlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    @Volatile private var lastResolveFailure: Pair<String, WatchStreamResult.Failure>? = null
    /** Songs or attempts that failed since something last played. */
    private var failures = 0
    private var queueTracks: List<WearTrackItem> = emptyList()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .build(),
        )
        val app = WearApp.instance
        val defaultSource = DefaultDataSource.Factory(
            this,
            DefaultHttpDataSource.Factory().setUserAgent("LastWave Wear"),
        )
        val upstream = DataSource.Factory { WatchChunkedRangeDataSource(defaultSource.createDataSource()) }
        val resolving = ResolvingDataSource.Factory(upstream) { spec ->
            if (spec.uri.scheme != WATCH_SCHEME) return@Factory spec
            val id = spec.uri.getQueryParameter("id").orEmpty()
            when (val result = runBlockingResolve(app, spec.uri)) {
                is WatchStreamResult.Success -> {
                    lastResolveFailure = null
                    spec.buildUpon()
                        .setUri(Uri.parse(result.stream.url))
                        .setHttpRequestHeaders(result.stream.requestHeaders)
                        .setKey(id)
                        .build()
                }
                is WatchStreamResult.Failure -> {
                    lastResolveFailure = id to result
                    throw IOException(result.reason)
                }
            }
        }
        val cached = CacheDataSource.Factory()
            .setCache(app.cacheManager.getCache())
            .setCacheKeyFactory(CacheKeyFactory { spec -> spec.key ?: spec.uri.toString() })
            .setUpstreamDataSourceFactory(resolving)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cached))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    failures = 0
                    app.repository.setPlaybackError(null)
                }
                publishWatchState()
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = publishWatchState()
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) = publishWatchState()
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                queueTracks = (0 until exoPlayer.mediaItemCount).map { trackOf(exoPlayer.getMediaItemAt(it)) }
                publishWatchState()
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) app.repository.setPlaybackError(null)
                publishWatchState()
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = publishWatchState()
            override fun onRepeatModeChanged(repeatMode: Int) = publishWatchState()
            override fun onPlayerError(error: PlaybackException) {
                val currentId = exoPlayer.currentMediaItem?.mediaId
                if (currentId != null) app.streamResolver.invalidate(currentId)
                val refused = lastResolveFailure?.takeIf { it.first == currentId }?.second
                val message = refused?.reason ?: error.cause?.message?.takeIf { it.isNotBlank() }
                    ?: "Watch playback failed (${error.errorCodeName})"
                Log.w(TAG, "Standalone watch playback failed ($currentId): $message", error)
                app.repository.setPlaybackError(message)
                failures++
                val offline = refused?.isNetworkError == true ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                when (afterError(offline, refused != null, failures, exoPlayer.hasNextMediaItem())) {
                    AfterError.RETRY -> exoPlayer.prepare()
                    AfterError.SKIP -> { exoPlayer.seekToNextMediaItem(); exoPlayer.prepare() }
                    AfterError.STOP -> { failures = 0; publishWatchState() }
                }
            }
        })
        player = exoPlayer
        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
    }

    private fun runBlockingResolve(app: WearApp, uri: Uri): WatchStreamResult = kotlinx.coroutines.runBlocking {
        app.streamResolver.resolveResult(
            uri.getQueryParameter("id").orEmpty(), uri.getQueryParameter("title").orEmpty(), uri.getQueryParameter("artist").orEmpty(),
        )
    }

    private fun trackOf(media: MediaItem): WearTrackItem {
        val details = media.mediaMetadata
        return WearTrackItem(
            id = media.mediaId,
            title = details.title?.toString().orEmpty(),
            artist = details.artist?.toString().orEmpty(),
            album = details.albumTitle?.toString().orEmpty(),
            artworkUrl = details.artworkUri?.toString(),
        )
    }

    private fun publishWatchState() {
        val current = player ?: return
        val item = current.currentMediaItem
        val metadata = item?.mediaMetadata
        val audioManager = getSystemService(AudioManager::class.java)
        val volume = if (audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) > 0) audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) else 0f
        WearApp.instance.repository.updateWatchPlaybackState(
            WearPlaybackState(
                songId = item?.mediaId,
                title = metadata?.title?.toString().orEmpty(),
                artist = metadata?.artist?.toString().orEmpty(),
                album = metadata?.albumTitle?.toString().orEmpty(),
                artworkUrl = metadata?.artworkUri?.toString(),
                isPlaying = current.isPlaying,
                isBuffering = current.playbackState == Player.STATE_BUFFERING,
                positionMs = current.currentPosition.coerceAtLeast(0L),
                durationMs = current.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L,
                playbackSpeed = current.playbackParameters.speed,
                shuffleEnabled = current.shuffleModeEnabled,
                repeatMode = current.repeatMode,
                volumeFraction = volume,
                queueIndex = current.currentMediaItemIndex,
                queueSize = current.mediaItemCount,
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
        WearApp.instance.repository.updateWatchQueue(
            WearQueuePayload(
                currentIndex = current.currentMediaItemIndex,
                tracks = queueTracks,
                sourceLabel = "Watch",
            ),
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun createNotificationChannel() {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "LastWave Watch Playback", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Controls for music playing on this watch" },
        )
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        WearApp.instance.cacheManager.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WearPlaybackService"
        const val CHANNEL_ID = "lastwave_wear_playback"
        const val WATCH_SCHEME = "lastwave-watch"

        fun buildMediaItem(track: WearTrackItem): MediaItem {
            val uri = Uri.Builder()
                .scheme(WATCH_SCHEME)
                .authority("track")
                .appendQueryParameter("id", track.id)
                .appendQueryParameter("title", track.title)
                .appendQueryParameter("artist", track.artist)
                .build()
            return MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(uri)
                .setCustomCacheKey(track.id)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .setArtworkUri(track.fullCover()?.let(Uri::parse))
                        .build(),
                )
                .build()
        }
    }
}