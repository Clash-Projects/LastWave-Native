package com.lastwave.app.playback

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.HeartRating
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Media3 [SimpleBasePlayer] backed by [MusicPlayer.state] as the single source of
 * truth for [MusicPlaybackService]'s [MediaLibrarySession], keeping lockscreen,
 * widgets, Android Auto, and OriginOS synchronized across ExoPlayer deck swaps,
 * Cast, USB DAC, and direct output modes.
 */
@OptIn(UnstableApi::class)
internal class PlaybackSessionPlayer(
    private val service: MusicPlaybackService,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    private val engine: MusicPlayer get() = service.musicPlayer
    private var lastArtSource: Bitmap? = null
    private var lastArtBytes: ByteArray? = null
    private var encodingArtSource: Bitmap? = null

    fun publish() = invalidateState()

    override fun getState(): State {
        val state = engine.state.value
        val queue = state.queue.ifEmpty { state.current?.let(::listOf).orEmpty() }
        val index = if (queue.isEmpty()) C.INDEX_UNSET else state.currentIndex.coerceIn(queue.indices)
        val suppressed = !state.isCasting && engine.isPlaybackFocusSuppressed
        val error = state.error?.let {
            PlaybackException(it, null, PlaybackException.ERROR_CODE_UNSPECIFIED)
        }
        // Hoist service-wide IPC/state reads out of the per-queue-item loop (LASTWAVE-ANDROID-S).
        val inCar = service.isCarMode()
        val likedKeys = service.trackLikeController.likedTrackKeys.value
        val loopMode = OriginOsMusicCard.loopModeOf(state.shuffleEnabled, state.repeatMode).toLong()
        val colorOsSupported = ColorOsLyrics.isSupportedDevice()
        val playlist = queue.mapIndexed { itemIndex, track ->
            val current = itemIndex == index
            val duration = if (current) state.durationMs else (track.durationMs ?: 0L)
            MediaItemData.Builder("${itemIndex}:${track.mediaIdKey()}")
                .setMediaItem(
                    sessionItem(
                        track = track,
                        index = itemIndex,
                        isCurrent = current,
                        state = state,
                        inCar = inCar,
                        likedKeys = likedKeys,
                        loopMode = loopMode,
                        colorOsSupported = colorOsSupported,
                    ),
                )
                .setDurationUs(if (duration > 0L) duration * 1_000L else C.TIME_UNSET)
                .setIsSeekable(true)
                .build()
        }
        val commands = Player.Commands.Builder().addAll(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_PREPARE,
            Player.COMMAND_STOP,
            Player.COMMAND_SET_MEDIA_ITEM,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SET_REPEAT_MODE,
            Player.COMMAND_SET_SHUFFLE_MODE,
            Player.COMMAND_SET_SPEED_AND_PITCH,
            Player.COMMAND_GET_VOLUME,
            Player.COMMAND_SET_VOLUME,
            Player.COMMAND_GET_AUDIO_ATTRIBUTES,
            Player.COMMAND_GET_DEVICE_VOLUME,
        ).apply {
            if (state.isCasting) {
                addAll(
                    Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
                    Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
                )
            }
        }.build()

        // Media3 SimpleBasePlayer.State.Builder rejects a non-null playerError outside STATE_IDLE.
        val playbackState = when {
            queue.isEmpty() || error != null -> STATE_IDLE
            state.isBuffering -> STATE_BUFFERING
            else -> STATE_READY
        }
        val deviceInfo = if (state.isCasting) {
            DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
                .setMaxVolume(100)
                .build()
        } else {
            DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_LOCAL).build()
        }

        return State.Builder()
            .setAvailableCommands(commands)
            .setPlaylist(playlist)
            .setPlaylistMetadata(MediaMetadata.Builder().setTitle(state.sourceLabel).build())
            .setCurrentMediaItemIndex(index)
            .setPlaybackState(playbackState)
            .setPlayWhenReady(
                error == null && (state.isPlaying || state.isBuffering || suppressed),
                PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )
            .setPlaybackSuppressionReason(
                if (suppressed) PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
                else PLAYBACK_SUPPRESSION_REASON_NONE,
            )
            .setPlayerError(error)
            .setRepeatMode(state.repeatMode)
            .setShuffleModeEnabled(state.shuffleEnabled)
            .setPlaybackParameters(PlaybackParameters(state.speed.coerceAtLeast(0.25f), state.pitch.coerceAtLeast(0.25f)))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setVolume(state.appVolume)
            .setDeviceInfo(deviceInfo)
            .setDeviceVolume((state.appVolume * 100f).roundToInt().coerceIn(0, 100))
            .setContentPositionMs { engine.currentPositionMs().coerceAtLeast(0L) }
            .setContentBufferedPositionMs { engine.state.value.bufferedPositionMs.coerceAtLeast(0L) }
            .build()
    }

    private fun sessionItem(
        track: PlayableTrack,
        index: Int,
        isCurrent: Boolean,
        state: MusicPlayerState,
        inCar: Boolean,
        likedKeys: Set<String>,
        loopMode: Long,
        colorOsSupported: Boolean,
    ): MediaItem {
        val liked = service.trackLikeController.isLiked(track, likedKeys)
        val carSubtitle = if (isCurrent && inCar) {
            if (service.carLyricsOn) service.loadCarLyrics(track, state.durationMs)
            carSubtitle(
                artist = track.artist,
                badge = qualityBadgeLabel(state),
                lyric = if (service.carLyricsOn) lyricLineAt(service.carLyricsLines, state.positionMs) else null,
            )
        } else null

        val artUri = (if (isCurrent) service.artworkUrl else null) ?: track.artworkUrl
        val artBytes = if (isCurrent) currentArtworkBytes() else null
        val extras = Bundle().apply {
            putLong(OriginOsMusicCard.KEY_SUPPORT_EVENT, OriginOsMusicCard.SUPPORTED_EVENTS)
            putLong(OriginOsMusicCard.KEY_LOOP_MODE, loopMode)
            if (isCurrent && colorOsSupported) {
                putString(ColorOsLyrics.KEY, service.colorLyrics.payload(track, service.packageName))
            }
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setUserRating(HeartRating(liked))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(
                if (track.mediaType == MediaType.PODCAST_EPISODE) MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE
                else MediaMetadata.MEDIA_TYPE_MUSIC,
            )
            .setExtras(extras)
            .apply {
                if (carSubtitle != null) {
                    setDisplayTitle(track.title)
                    setSubtitle(carSubtitle)
                }
                if (!artUri.isNullOrBlank()) {
                    setArtworkUri(Uri.parse(artUri))
                }
                if (artBytes != null) {
                    setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
            .build()

        return MediaItem.Builder()
            .setMediaId(OriginOsMusicCard.mediaIdOf(index, track))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun currentArtworkBytes(): ByteArray? {
        val rawArt = service.artworkBitmap?.takeIf { !it.isRecycled } ?: return null
        if (lastArtSource === rawArt && lastArtBytes != null) return lastArtBytes
        if (encodingArtSource !== rawArt) {
            encodingArtSource = rawArt
            val limit = service.sessionArtworkLimitPx
            service.scope.launch(Dispatchers.Default) {
                val bytes = runCatching {
                    if (rawArt.isRecycled) return@runCatching null
                    val scaled = if (rawArt.width > limit || rawArt.height > limit) {
                        val scale = limit.toFloat() / maxOf(rawArt.width, rawArt.height)
                        Bitmap.createScaledBitmap(
                            rawArt,
                            (rawArt.width * scale).toInt().coerceAtLeast(1),
                            (rawArt.height * scale).toInt().coerceAtLeast(1),
                            true,
                        )
                    } else rawArt
                    ByteArrayOutputStream().use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
                        out.toByteArray()
                    }
                }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (encodingArtSource === rawArt) {
                        encodingArtSource = null
                    }
                    if (bytes != null && service.artworkBitmap === rawArt) {
                        lastArtSource = rawArt
                        lastArtBytes = bytes
                        publish()
                    }
                }
            }
        }
        return null
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) engine.resume() else engine.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        engine.resume()
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        // External controller stop pauses without tearing down the queue.
        engine.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        if (mediaItems.isEmpty()) {
            engine.stopAndClear(clearSession = false)
            return Futures.immediateVoidFuture()
        }
        val currentQueue = engine.state.value.queue
        if (startIndex != C.INDEX_UNSET && startIndex in currentQueue.indices && mediaItems.size == currentQueue.size) {
            if (startIndex != engine.state.value.currentIndex) {
                engine.seekToQueueItem(startIndex)
            }
            if (startPositionMs != C.TIME_UNSET && startPositionMs > 0L) {
                engine.seekTo(startPositionMs)
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: @Player.Command Int,
    ): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            -> engine.next()
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            -> engine.previous()
            Player.COMMAND_SEEK_TO_MEDIA_ITEM -> {
                if (mediaItemIndex != C.INDEX_UNSET && mediaItemIndex != engine.state.value.currentIndex) {
                    engine.seekToQueueItem(mediaItemIndex)
                }
                if (positionMs != C.TIME_UNSET && positionMs > 0L) {
                    engine.seekTo(positionMs)
                }
            }
            else -> {
                if (positionMs != C.TIME_UNSET) {
                    engine.seekTo(positionMs.coerceAtLeast(0L))
                }
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: @Player.RepeatMode Int): ListenableFuture<*> {
        engine.setRepeatMode(repeatMode)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        engine.setShuffleEnabled(shuffleModeEnabled)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        engine.setPlaybackParameters(playbackParameters.speed, playbackParameters.pitch)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetVolume(volume: Float): ListenableFuture<*> {
        engine.setAppVolume(volume)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetDeviceVolume(deviceVolume: Int, flags: @C.VolumeFlags Int): ListenableFuture<*> {
        engine.setAppVolume((deviceVolume / 100f).coerceIn(0f, 1f))
        return Futures.immediateVoidFuture()
    }

    override fun handleIncreaseDeviceVolume(flags: @C.VolumeFlags Int): ListenableFuture<*> {
        engine.setAppVolume((engine.state.value.appVolume + 0.05f).coerceIn(0f, 1f))
        return Futures.immediateVoidFuture()
    }

    override fun handleDecreaseDeviceVolume(flags: @C.VolumeFlags Int): ListenableFuture<*> {
        engine.setAppVolume((engine.state.value.appVolume - 0.05f).coerceIn(0f, 1f))
        return Futures.immediateVoidFuture()
    }
}
