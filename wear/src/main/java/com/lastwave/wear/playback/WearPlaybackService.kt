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
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.WearApp
import com.lastwave.wear.ui.MainActivity
import java.io.IOException

@OptIn(UnstableApi::class)
class WearPlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val app = WearApp.instance
        val defaultSource = DefaultDataSource.Factory(
            this,
            DefaultHttpDataSource.Factory().setUserAgent("LastWave Wear"),
        )
        val upstream = DataSource.Factory { WatchChunkedRangeDataSource(defaultSource.createDataSource()) }
        val resolving = ResolvingDataSource.Factory(upstream) { spec ->
            if (spec.uri.scheme != WATCH_SCHEME) return@Factory spec
            val id = spec.uri.getQueryParameter("id").orEmpty()
            val resolved = runBlockingResolve(app, id)
                ?: throw IOException("This track is unavailable for standalone watch playback")
            spec.buildUpon()
                .setUri(Uri.parse(resolved.url))
                .setHttpRequestHeaders(resolved.requestHeaders)
                .setKey(id)
                .build()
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
            override fun onIsPlayingChanged(isPlaying: Boolean) = publishWatchState()
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = publishWatchState()
            override fun onPlaybackStateChanged(playbackState: Int) = publishWatchState()
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = publishWatchState()
            override fun onRepeatModeChanged(repeatMode: Int) = publishWatchState()
            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "Standalone watch playback failed", error)
                publishWatchState()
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

    private fun runBlockingResolve(app: WearApp, videoId: String): ResolvedWatchStream? =
        kotlinx.coroutines.runBlocking { app.streamResolver.resolve(videoId) }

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
                qualityBadge = if (item == null) "" else "WATCH",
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
                tracks = (0 until current.mediaItemCount).map { index -> current.getMediaItemAt(index) }
                    .map { media ->
                        val details = media.mediaMetadata
                        WearTrackItem(
                            id = media.mediaId,
                            title = details.title?.toString().orEmpty(),
                            artist = details.artist?.toString().orEmpty(),
                            album = details.albumTitle?.toString().orEmpty(),
                            artworkUrl = details.artworkUri?.toString(),
                        )
                    },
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
                        .setArtworkUri(track.artworkUrl?.let(Uri::parse))
                        .build(),
                )
                .build()
        }
    }
}