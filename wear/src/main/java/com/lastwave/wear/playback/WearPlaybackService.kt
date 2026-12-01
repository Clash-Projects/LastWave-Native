package com.lastwave.wear.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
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
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.WearApp
import com.lastwave.wear.ui.MainActivity
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "WearPlaybackService"

@OptIn(UnstableApi::class)
class WearPlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    /** Per-resolved-URL headers (User-Agent, etc.) returned by the stream resolver. */
    private val resolvedHeadersByUrl = ConcurrentHashMap<String, Map<String, String>>()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val app = WearApp.instance
        app.cacheManager.onBeforeCacheReset = {
            player?.stop()
            player?.clearMediaItems()
        }
        app.cacheManager.onAfterCacheReset = {
            rebuildPlayerMediaSourceIfNeeded()
        }

        val exo = buildExoPlayer()
        player = exo
        mediaSession = MediaSession.Builder(this, exo)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
            .build()
    }

    private fun buildMediaSourceFactory(): DefaultMediaSourceFactory {
        val app = WearApp.instance
        val okHttpFactory = OkHttpDataSource.Factory(app.okHttpClient)

        val headerAwareHttpFactory = DataSource.Factory {
            val base = okHttpFactory.createDataSource()
            object : DataSource by base {
                override fun open(dataSpec: DataSpec): Long {
                    val headers = resolvedHeadersByUrl[dataSpec.uri.toString()].orEmpty()
                    val finalSpec = if (headers.isNotEmpty()) {
                        dataSpec.buildUpon().setHttpRequestHeaders(headers).build()
                    } else {
                        dataSpec
                    }
                    return base.open(finalSpec)
                }
            }
        }

        val chunkedFactory = DataSource.Factory {
            WatchChunkedRangeDataSource(headerAwareHttpFactory.createDataSource())
        }

        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(app.cacheManager.getCache())
            .setUpstreamDataSourceFactory(chunkedFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val resolvingFactory = ResolvingDataSource.Factory(cacheDataSourceFactory) { dataSpec ->
            val uri = dataSpec.uri
            if (uri.scheme != WATCH_SCHEME) return@Factory dataSpec

            val songId = uri.getQueryParameter("id").orEmpty().ifBlank { dataSpec.key ?: "" }
            val title = uri.getQueryParameter("title").orEmpty()
            val artist = uri.getQueryParameter("artist").orEmpty()

            // 1. Offline fast-path: if already cached under songId, keep a valid HTTP placeholder URI so CacheDataSource hits cache without network.
            if (songId.isNotBlank() && app.cacheManager.isTrackCached(songId)) {
                return@Factory dataSpec.buildUpon()
                    .setUri(Uri.parse("https://cached.lastwave.local/$songId"))
                    .setKey(songId)
                    .build()
            }

            // 2. Direct standalone resolution on watch over Wi-Fi/LTE.
            val directResolved = runBlocking {
                val targetVideoId = if (app.innerTubeClient.isYouTubeVideoId(songId)) {
                    songId
                } else if (title.isNotBlank()) {
                    val q = "$artist $title".trim()
                    app.innerTubeClient.searchSongs(q, limit = 3).firstOrNull()?.id
                } else {
                    null
                }
                if (targetVideoId != null) {
                    app.innerTubeClient.resolveAudioStream(targetVideoId)
                } else {
                    null
                }
            }

            if (directResolved != null) {
                if (directResolved.requestHeaders.isNotEmpty()) {
                    resolvedHeadersByUrl[directResolved.url] = directResolved.requestHeaders
                }
                return@Factory dataSpec.buildUpon()
                    .setUri(Uri.parse(directResolved.url))
                    .setKey(songId.ifBlank { null })
                    .build()
            }

            // 3. Phone fallback (e.g. age-restricted ciphered track or BT-tethered watch without Wi-Fi/LTE).
            val resolved = runBlocking {
                app.syncClient.resolveStream(songId = songId, title = title, artist = artist)
            }
            val url = resolved?.streamUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                ?: throw IOException(resolved?.error ?: "Could not resolve stream for $title")

            if (resolved.requestHeaders.isNotEmpty()) {
                resolvedHeadersByUrl[url] = resolved.requestHeaders
            }

            dataSpec.buildUpon()
                .setUri(Uri.parse(url))
                .setKey(songId.ifBlank { null })
                .build()
        }

        return DefaultMediaSourceFactory(resolvingFactory)
    }

    private fun buildExoPlayer(): ExoPlayer {
        val renderersFactory = DefaultRenderersFactory(this).apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        }

        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(buildMediaSourceFactory())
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

        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = publishWatchState()
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = publishWatchState()
            override fun onPlaybackStateChanged(playbackState: Int) = publishWatchState()
            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "Watch ExoPlayer error: ${error.message}", error)
                publishWatchState()
            }
        })
        return exo
    }

    private fun rebuildPlayerMediaSourceIfNeeded() {
        val old = player ?: return
        val wasMediaCount = old.mediaItemCount
        if (wasMediaCount == 0) return
        // Player was stopped before cache reset; re-create player isn't needed since DefaultMediaSourceFactory is only used on prepare().
    }

    private fun publishWatchState() {
        val p = player ?: return
        val repo = WearApp.instance.repository
        val currentMedia = p.currentMediaItem
        val metadata = currentMedia?.mediaMetadata
        val mime = p.audioFormat?.sampleMimeType.orEmpty()
        val isFlac = mime.contains("flac", ignoreCase = true)

        val state = WearPlaybackState(
            songId = currentMedia?.mediaId,
            title = metadata?.title?.toString() ?: "",
            artist = metadata?.artist?.toString() ?: "",
            album = metadata?.albumTitle?.toString() ?: "",
            artworkUrl = metadata?.artworkUri?.toString(),
            isPlaying = p.isPlaying,
            isBuffering = p.playbackState == Player.STATE_BUFFERING,
            positionMs = p.currentPosition.coerceAtLeast(0L),
            durationMs = p.duration.coerceAtLeast(0L),
            playbackSpeed = p.playbackParameters.speed,
            qualityBadge = if (isFlac) "FLAC" else if (currentMedia != null) "WATCH" else "",
            isLossless = isFlac,
            isLiked = repo.isSongLiked(currentMedia?.mediaId),
            queueIndex = p.currentMediaItemIndex,
            queueSize = p.mediaItemCount,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        repo.updateWatchPlaybackState(state)

        val queueTracks = (0 until p.mediaItemCount).mapNotNull { i ->
            val item = p.getMediaItemAt(i)
            val md = item.mediaMetadata
            WearTrackItem(
                id = item.mediaId,
                title = md.title?.toString() ?: "Track",
                artist = md.artist?.toString() ?: "",
                album = md.albumTitle?.toString() ?: "",
                artworkUrl = md.artworkUri?.toString(),
            )
        }
        repo.updateWatchQueue(
            WearQueuePayload(
                currentIndex = p.currentMediaItemIndex,
                tracks = queueTracks,
                sourceLabel = "Watch",
            )
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "LastWave Watch Playback",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Standalone watch media playback controls"
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        WearApp.instance.cacheManager.onBeforeCacheReset = null
        WearApp.instance.cacheManager.onAfterCacheReset = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        player = null
        super.onDestroy()
    }

    companion object {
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
                        .setArtworkUri(track.artworkUrl?.let { Uri.parse(it) })
                        .build()
                )
                .build()
        }
    }
}
