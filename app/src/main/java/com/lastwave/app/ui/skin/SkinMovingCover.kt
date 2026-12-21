package com.lastwave.app.ui.skin

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.view.TextureView
import android.widget.ImageView
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import com.lastwave.app.data.canvas.CanvasArtwork
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinMedia
import com.lastwave.app.data.skin.SkinMediaType
import com.lastwave.app.data.skin.SkinPlayer
import com.lastwave.app.data.skin.SkinPlayerElement
import com.lastwave.app.data.skin.allElements
import com.lastwave.app.diagnostics.AppLog
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.player.CanvasArtworkPlayer
import com.lastwave.app.ui.player.CanvasMotionBackdrop
import com.lastwave.app.ui.player.CanvasMotionSource
import com.lastwave.app.ui.player.LocalCanvasMotionSource
import com.lastwave.app.ui.player.SyncedVideoUiState
import com.lastwave.app.ui.player.SyncedVideoViewModel
import com.lastwave.app.ui.player.VIDEO_PRELOAD_DELAY_MS
import com.lastwave.app.ui.player.applyCenterCrop
import com.lastwave.app.ui.player.videoAspectRatio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/** The song's animated cover, and the user's say over moving covers. */
internal data class SkinMediaInputs(val canvas: CanvasArtwork?, val enabled: Boolean, val overCellular: Boolean)

private data class SkinMediaHost(
    val track: PlayableTrack,
    val player: MusicPlayer,
    val active: Boolean,
    val inputs: SkinMediaInputs?,
    /** Which cover plays each media; one decoder is enough for any number of covers. */
    val playing: MutableMap<SkinMedia, Any>,
    val motion: CanvasMotionSource,
    /** What the page's cover plays, null when there is no cover on it. */
    val cover: SkinMedia?,
)

private val LocalSkinMediaHost = compositionLocalOf<SkinMediaHost?> { null }

/** Everything shaders and moving covers on the skinned page read from it. */
@Composable
internal fun rememberSkinPageLocals(page: SkinPage, media: SkinMediaInputs?, touch: SkinTouch): Array<ProvidedValue<*>> {
    val playing = remember { mutableStateMapOf<SkinMedia, Any>() }
    val motion = remember { CanvasMotionSource() }
    return arrayOf(
        LocalSkinCovers provides false,
        LocalSkinShaderInputs provides SkinShaderInputs(page.progressState, page.state.isPlaying, page.accent, page.active, touch),
        LocalSkinMediaHost provides SkinMediaHost(page.track, page.player, page.active, media, playing, motion, page.spec.coverMedia),
        LocalCanvasMotionSource provides motion,
    )
}

private val SkinPlayer.coverMedia: SkinMedia?
    get() = artwork.media?.takeIf {
        if (pages.isEmpty()) SkinPlayerElement.ARTWORK in layout else allElements.any { it.type == SkinPlayerElement.ARTWORK }
    }

/**
 * A canvas, music video or the skin's own loop over a still cover or background, which stays visible
 * until the first frame. Plays only while the page is active. A [background] asking for what the cover
 * plays draws a soft copy of the cover's picture instead of a second player.
 */
@Composable
internal fun SkinMovingCover(
    skin: Skin,
    media: SkinMedia?,
    modifier: Modifier,
    background: Boolean = false,
) {
    val host = LocalSkinMediaHost.current
    if (media == null || host == null) return
    if (background && media == host.cover) {
        CanvasMotionBackdrop(host.motion, isPlaying = host.active, modifier = modifier)
        return
    }
    if (!rememberPlaysHere(host.playing, media)) return
    when (media.type) {
        SkinMediaType.CANVAS -> host.inputs?.canvas?.let { canvas ->
            val tall = canvas.tallUrl?.takeIf { background && it.isNotBlank() }
            CanvasArtworkPlayer(remember(canvas, tall) { if (tall == null) canvas else canvas.copy(url = tall) }, host.active, modifier)
        }
        SkinMediaType.VIDEO -> if (host.inputs?.enabled == true) SkinMusicVideo(host, host.inputs.overCellular, modifier)
        SkinMediaType.LOOP -> remember(skin, media.loop) { skin.file(media.loop) }?.let { SkinLoopPicture(it, skin.stamp, host.active, modifier) }
    }
}

/** True for the first cover that asks to play [media]; the next one takes over when it leaves. */
@Composable
private fun rememberPlaysHere(playing: MutableMap<SkinMedia, Any>, media: SkinMedia): Boolean {
    val me = remember { Any() }
    val free = playing[media] == null
    LaunchedEffect(media, free) { if (playing[media] == null) playing[media] = me }
    DisposableEffect(media) { onDispose { if (playing[media] === me) playing.remove(media) } }
    return playing[media] === me
}

@Composable
private fun SkinLoopPicture(file: File, stamp: Long, active: Boolean, modifier: Modifier) {
    if (file.extension.equals("mp4", ignoreCase = true)) {
        // The canvas cache goes by address, and an edited skin may put a new clip under the same name.
        val clip = remember(file, stamp) {
            CanvasArtwork(Uri.fromFile(file).buildUpon().appendQueryParameter("v", "$stamp-${file.length()}").build().toString())
        }
        CanvasArtworkPlayer(clip, active, modifier)
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val picture by produceState<Drawable?>(null, file, stamp) { value = withContext(Dispatchers.IO) { decodeLoop(file) } }
        val shown = picture ?: return
        AndroidView(
            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            modifier = modifier,
            update = { it.setImageDrawable(shown) },
        )
        DisposableEffect(shown, active) {
            val animated = shown as? AnimatedImageDrawable
            if (active) animated?.start()
            onDispose { animated?.stop() }
        }
    } else {
        AsyncImage(model = file, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun decodeLoop(file: File): Drawable? = runCatching {
    ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val scale = MAX_LOOP_SIDE / maxOf(info.size.width, info.size.height)
        if (scale < 1f) {
            decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
        }
    }.also { (it as? AnimatedImageDrawable)?.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE }
}.onFailure { AppLog.w("SkinMedia", "skin loop ${file.name} unreadable: ${it.message}") }.getOrNull()

/** The song's music video, silent and in step with the audio, on the app's one synced video player. */
@OptIn(UnstableApi::class)
@Composable
private fun SkinMusicVideo(
    host: SkinMediaHost,
    overCellular: Boolean,
    modifier: Modifier,
    viewModel: SyncedVideoViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val track = host.track
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val song = Triple(track.videoId, track.title, track.durationMs)
    // Until this song's video was asked for, the view model still holds the last one's.
    var asked by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(song, host.active, overCellular) {
        val hasVideo = track.mediaType != MediaType.PODCAST_EPISODE && track.artworkUrl?.startsWith("file://") != true
        if (!host.active || asked == song || !hasVideo) return@LaunchedEffect
        // Waits out rapid skips, so only a song the user stays on spends the lookup.
        delay(VIDEO_PRELOAD_DELAY_MS)
        val metered = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != false
        if (metered && !overCellular) return@LaunchedEffect
        viewModel.loadVideo(track.title, track.artist, track.videoId, track.durationMs)
        asked = song
    }
    val ready = (state as? SyncedVideoUiState.Ready)?.takeIf { asked == song } ?: return

    val video = viewModel.player
    var rendered by remember(ready.playbackUri) { mutableStateOf(false) }
    var aspect by remember { mutableFloatStateOf(videoAspectRatio(video.videoSize) ?: 0f) }
    val motion = host.motion
    var texture by remember { mutableStateOf<TextureView?>(null) }
    DisposableEffect(video) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoAspectRatio(videoSize)?.let { aspect = it }
            }

            override fun onRenderedFirstFrame() {
                rendered = true
            }

            override fun onPlayerError(error: PlaybackException) = viewModel.onVideoPlaybackError()

            override fun onTracksChanged(tracks: Tracks) {
                if (!tracks.isEmpty && !tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) {
                    viewModel.onNoVideoTrackSelected(video.currentMediaItem?.localConfiguration?.uri?.toString())
                }
            }
        }
        video.addListener(listener)
        onDispose {
            video.removeListener(listener)
            video.playWhenReady = false
        }
    }
    DisposableEffect(texture, rendered) {
        val surface = texture?.takeIf { rendered }
        if (surface != null) motion.surface = surface
        onDispose { if (surface != null && motion.surface === surface) motion.surface = null }
    }
    LaunchedEffect(ready.playbackUri) {
        val loaded = video.currentMediaItem?.localConfiguration?.uri?.toString()
        // Idle means the last attempt failed, so the same address still needs loading.
        if (loaded == ready.playbackUri && video.playbackState != Player.STATE_IDLE) return@LaunchedEffect
        val headers = ready.activeStream.requestHeaders
        headers["User-Agent"]?.let { viewModel.httpFactory.setUserAgent(it) }
        viewModel.httpFactory.setDefaultRequestProperties(headers)
        val item = MediaItem.Builder().setUri(ready.playbackUri).apply { ready.playbackMimeType?.let { setMimeType(it) } }.build()
        video.setMediaItem(item, (host.player.currentPositionMs() + ready.bundle.introOffsetMs).coerceAtLeast(0L))
        video.prepare()
    }
    LaunchedEffect(ready.playbackUri, ready.bundle.introOffsetMs, host.active) {
        video.playWhenReady = host.active
        while (host.active) {
            var wait = SYNC_MS
            if (video.playbackState == Player.STATE_READY) {
                val target = (host.player.currentPositionMs() + ready.bundle.introOffsetMs).coerceAtLeast(0L)
                val drift = video.currentPosition - target
                if (abs(drift) > 600L) {
                    video.seekTo(target)
                    wait = SEEK_SETTLE_MS
                } else {
                    // A small drift is walked off instead of jumped over.
                    val step = if (abs(drift) > 200L) 0.15f else if (abs(drift) > 60L) 0.05f else 0f
                    val speed = if (drift > 0) 1f - step else 1f + step
                    if (video.playbackParameters.speed != speed) video.playbackParameters = PlaybackParameters(speed)
                }
            }
            delay(wait)
        }
    }
    AndroidView(
        modifier = modifier.graphicsLayer { alpha = if (rendered) 1f else 0f },
        factory = { viewContext: Context ->
            TextureView(viewContext).also {
                it.isOpaque = false
                it.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> applyCenterCrop(view as TextureView, aspect) }
                video.setVideoTextureView(it)
                texture = it
            }
        },
        update = { applyCenterCrop(it, aspect) },
        onRelease = { video.clearVideoTextureView(it) },
    )
}

private const val MAX_LOOP_SIDE = 1080f
private const val SYNC_MS = 100L
private const val SEEK_SETTLE_MS = 1_200L
