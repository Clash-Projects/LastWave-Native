package com.lastwave.app.ui.player

import com.lastwave.app.ui.theme.LiquidSlider
import com.lastwave.app.ui.skin.SkinCornerShape
import android.os.SystemClock
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.common.ExpressiveMotion
import kotlinx.coroutines.Job
import android.util.Log
import android.view.SurfaceView
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.ExpandMore
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.collectIsPressedAsState
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import com.lastwave.app.R
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

/**
 * True Edge-to-Edge Fullscreen Landscape Video Player with YouTube-style controls.
 * - Fits the screen completely in sensor landscape.
 * - Top bar features a prominent Minimize button (`Icons.Rounded.ExpandMore`) to smoothly
 *   minimize back to the Now Playing screen.
 * - YouTube-style transport: -10s, Master Play/Pause, +10s, interactive scrubbing timeline,
 *   resolution selector, and double-tap seeking.
 */
@OptIn(UnstableApi::class)
@Composable
fun FullscreenLandscapeVideoStage(
    track: PlayableTrack,
    musicPlayer: MusicPlayer,
    onMinimize: () -> Unit,
    onCloseVideo: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SyncedVideoViewModel = hiltViewModel(),
) {
    val textContext = LocalContext.current

    val context = LocalContext.current
    val videoState by viewModel.uiState.collectAsStateWithLifecycle()
    val uiState = viewModel.stateFor(track, videoState)
    val playerState by musicPlayer.stateWithoutProgress.collectAsStateWithLifecycle()
    val progressState by musicPlayer.progressState.collectAsStateWithLifecycle()

    var controlsVisible by remember { mutableStateOf(true) }
    var isRendered by remember { mutableStateOf(false) }
    var isUserScrubbing by remember { mutableStateOf(false) }
    var scrubProgress by remember { mutableFloatStateOf(0f) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var doubleTapSide by remember { mutableStateOf<VideoSeekSide?>(null) }
    var seekResetJob by remember { mutableStateOf<Job?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var lastHardSeekTime by remember { mutableLongStateOf(0L) }

    LaunchedEffect(track.videoEntry()) {
        viewModel.loadVideo(track)
    }

    // Auto-hide controls in fullscreen after 3.5s
    LaunchedEffect(controlsVisible, isUserScrubbing) {
        if (controlsVisible && !isUserScrubbing) {
            delay(3500L)
            controlsVisible = false
        }
    }

    val activeStream = (uiState as? SyncedVideoUiState.Ready)?.activeStream
    val requestHeaders = activeStream?.requestHeaders ?: mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0",
        textContext.getString(R.string.player_origin) to "https://www.youtube.com",
        "Referer" to "https://www.youtube.com/watch?v=${activeStream?.videoId ?: track.videoId}",
    )

    var isBuffering by remember { mutableStateOf(false) }

    val httpFactory = viewModel.httpFactory
    val videoPlayer = viewModel.player

    var videoAspectRatio by remember(activeStream) {
        val initial = videoAspectRatio(videoPlayer.videoSize)
            ?: activeStream?.let { s ->
                val w = s.width
                val h = s.height
                if (w != null && h != null && w > 0 && h > 0) w.toFloat() / h.toFloat() else null
            }
            ?: (16f / 9f)
        mutableFloatStateOf(initial)
    }

    var isRenderedLocal = videoPlayer.playbackState == Player.STATE_READY
            && videoPlayer.currentMediaItem != null
    if (isRenderedLocal) isRendered = true

    DisposableEffect(videoPlayer) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoAspectRatio(videoSize)?.let { aspect ->
                    videoAspectRatio = aspect
                }
            }

            override fun onRenderedFirstFrame() {
                isRendered = true
                isBuffering = false
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = (playbackState == Player.STATE_BUFFERING)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.w("SyncedVideo", "Fullscreen video player error: ${error.message}", error)
                viewModel.onVideoPlaybackError()
            }

            // No error fires when no decoder takes the track: the player just
            // runs with nothing to show, which is a black screen.
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                if (!tracks.isEmpty && !tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) {
                    viewModel.onNoVideoTrackSelected(videoPlayer.currentMediaItem?.localConfiguration?.uri?.toString())
                }
            }
        }
        videoPlayer.addListener(listener)
        onDispose {
            videoPlayer.removeListener(listener)
            videoPlayer.clearVideoSurfaceView(null)
            // Do NOT release – the ViewModel owns the player's lifecycle
            videoPlayer.playWhenReady = false
        }
    }

    // PLL sync loop with frame-accurate intro skit offset
    val introOffsetMs = (uiState as? SyncedVideoUiState.Ready)?.bundle?.introOffsetMs ?: 0L

    val syncActive = playerState.isPlaying && rememberIsForeground()

    // Consecutive copies can share a URL even after the renderer has reached STATE_ENDED.
    LaunchedEffect(uiState, introOffsetMs, playerState.currentQueueEntryId ?: playerState.currentIndex) {
        val state = uiState
        if (state is SyncedVideoUiState.Ready) {
            val stream = state.activeStream
            val currentMediaUri = videoPlayer.currentMediaItem?.localConfiguration?.uri?.toString()
            // Idle means the last attempt failed, so the same URI still needs loading.
            if (currentMediaUri == state.playbackUri && videoPlayer.playbackState != Player.STATE_IDLE) {
                val target = (musicPlayer.currentPositionMs() + introOffsetMs).coerceAtLeast(0L)
                if (abs(videoPlayer.currentPosition - target) > 100L) videoPlayer.seekTo(target)
                videoPlayer.playWhenReady = syncActive
                return@LaunchedEffect
            }

            val streamUa = stream.requestHeaders["User-Agent"]
                ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
            httpFactory.setUserAgent(streamUa)
            httpFactory.setDefaultRequestProperties(stream.requestHeaders)

            isRendered = false
            val audioPos = musicPlayer.currentPositionMs()
            val targetPos = (audioPos + introOffsetMs).coerceAtLeast(0L)
            val mediaItem = MediaItem.Builder()
                .setUri(state.playbackUri)
                .apply {
                    state.playbackMimeType?.let { setMimeType(it) }
                }
                .build()
            videoPlayer.setMediaItem(mediaItem, targetPos)
            videoPlayer.prepare()
            videoPlayer.playWhenReady = syncActive
        }
    }

    LaunchedEffect(videoPlayer, syncActive, uiState, introOffsetMs) {
        if (uiState !is SyncedVideoUiState.Ready) return@LaunchedEffect
        // Paused or in the background: hold the frame instead of polling every 50 ms.
        if (!syncActive) {
            videoPlayer.playWhenReady = false
            return@LaunchedEffect
        }
        while (isActive) {
            if (videoPlayer.playbackState == Player.STATE_READY) {
                val audioPos = musicPlayer.currentPositionMs()
                val targetVideoPos = (audioPos + introOffsetMs).coerceAtLeast(0L)
                val videoPos = videoPlayer.currentPosition
                val driftMs = videoPos - targetVideoPos
                val now = SystemClock.elapsedRealtime()

                if (!videoPlayer.playWhenReady) videoPlayer.playWhenReady = true

                // Phase-Locked Loop (PLL)
                if (abs(driftMs) > 600L) {
                    if (now - lastHardSeekTime > 1200L) {
                        videoPlayer.seekTo(targetVideoPos)
                        lastHardSeekTime = now
                    }
                } else if (abs(driftMs) > 200L) {
                    val targetSpeed = if (driftMs < 0) 1.15f else 0.85f
                    if (videoPlayer.playbackParameters.speed != targetSpeed) {
                        videoPlayer.playbackParameters = PlaybackParameters(targetSpeed)
                    }
                } else if (abs(driftMs) > 60L) {
                    val targetSpeed = if (driftMs < 0) 1.05f else 0.95f
                    if (videoPlayer.playbackParameters.speed != targetSpeed) {
                        videoPlayer.playbackParameters = PlaybackParameters(targetSpeed)
                    }
                } else {
                    if (videoPlayer.playbackParameters.speed != 1.0f) {
                        videoPlayer.playbackParameters = PlaybackParameters(1.0f)
                    }
                }
            }
            delay(50L)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )

    // Position is read only inside the timeline bar: read here, it recomposed the whole stage every tick.
    val durationSafe by remember { derivedStateOf { progressState.durationMs.coerceAtLeast(1L) } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .videoTapGestures(
                onTap = { controlsVisible = !controlsVisible },
                onDoubleTap = { offset, width ->
                    val isRightSide = offset.x > width / 2f
                    val delta = if (isRightSide) 10_000L else -10_000L
                    val newPos = (musicPlayer.currentPositionMs() + delta)
                        .coerceIn(0L, durationSafe)
                    musicPlayer.seekTo(newPos)
                    videoPlayer.seekTo(newPos)
                    lastHardSeekTime = SystemClock.elapsedRealtime()
                    doubleTapSide = if (isRightSide) VideoSeekSide.FORWARD else VideoSeekSide.REWIND
                    seekResetJob?.cancel()
                    seekResetJob = coroutineScope.launch {
                        delay(650L)
                        doubleTapSide = null
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        when (uiState) {
            is SyncedVideoUiState.Loading -> {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(48.dp),
                )
            }

            is SyncedVideoUiState.Error -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text(
                        text = (uiState as SyncedVideoUiState.Error).message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = { viewModel.retry(track) },
                    ) {
                        Text(textContext.getString(R.string.video_retry))
                    }
                }
            }
            is SyncedVideoUiState.Ready -> {
                AndroidView(
                    modifier = Modifier.aspectRatio(videoAspectRatio),
                    factory = { viewContext ->
                        SurfaceView(viewContext).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            videoPlayer.setVideoSurfaceView(this)
                        }
                    },
                    update = { surfaceView ->
                        videoPlayer.setVideoSurfaceView(surfaceView)
                    },
                    onRelease = { sv -> videoPlayer.clearVideoSurfaceView(sv) },
                )
                if (isBuffering) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }
        }

        // Animated double-tap seek side bubbles
        AnimatedVisibility(
            visible = doubleTapSide == VideoSeekSide.REWIND,
            enter = fadeIn(tween(100)) + scaleIn(ExpressiveMotion.spatialSpring(), initialScale = 0.88f),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(0.35f)
                .fillMaxHeight(0.85f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(SkinCornerShape(topStart = 0.dp, bottomStart = 0.dp, topEnd = 70.dp, bottomEnd = 70.dp))
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.FastRewind, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("-10s", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }

        AnimatedVisibility(
            visible = doubleTapSide == VideoSeekSide.FORWARD,
            enter = fadeIn(tween(100)) + scaleIn(ExpressiveMotion.spatialSpring(), initialScale = 0.88f),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(0.35f)
                .fillMaxHeight(0.85f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(SkinCornerShape(topEnd = 0.dp, bottomEnd = 0.dp, topStart = 70.dp, bottomStart = 70.dp))
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("+10s", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }

        // YouTube-Style Top Bar (Minimize button, Track metadata, Quality & Close)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Prominent Minimize Button (Chevron Down)
                Surface(
                    onClick = onMinimize,
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f)),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = textContext.getString(R.string.player_minimize_to_player),
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                // Song Title & Artist
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                // Live Sync Tag
                Surface(
                    shape = SkinCornerShape(50),
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f)),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF00E676).copy(alpha = pulseAlpha))
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.video_sync_tag),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                            ),
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))
                if (!track.startInVideoMode) Surface(
                    onClick = { viewModel.openVideoPicker(track) },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f)),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Search, contentDescription = textContext.getString(R.string.player_choose_a_different_video), tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(Modifier.width(8.dp))

                // Quality Selector
                if (uiState is SyncedVideoUiState.Ready) {
                    Surface(
                        onClick = { showQualityDialog = true },
                        shape = SkinCornerShape(50),
                        color = Color.Black.copy(alpha = 0.55f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                Icons.Rounded.HighQuality,
                                contentDescription = stringResource(R.string.video_quality),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = (uiState as SyncedVideoUiState.Ready).currentQualityLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }

                // Close Button (revert to cover art)
                Surface(
                    onClick = onCloseVideo,
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f)),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = textContext.getString(R.string.player_close_video),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // YouTube-Style Center Transport Controls (-10s, Master Play/Pause, +10s)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val transportScope = rememberCoroutineScope()
            val rewindInteraction = remember { MutableInteractionSource() }
            val rewindPressed by rewindInteraction.collectIsPressedAsState()
            val rewindScale by animateFloatAsState(if (rewindPressed) 0.86f else 1f, ExpressiveMotion.spatialSpring(), label = "fsRewScale")
            val rewindNudge = remember { Animatable(0f) }

            val playInteraction = remember { MutableInteractionSource() }
            val playPressed by playInteraction.collectIsPressedAsState()
            val playScale by animateFloatAsState(if (playPressed) 0.88f else 1f, ExpressiveMotion.spatialSpring(), label = "fsPlayScale")
            val playPulse = remember { Animatable(1f) }

            val forwardInteraction = remember { MutableInteractionSource() }
            val forwardPressed by forwardInteraction.collectIsPressedAsState()
            val forwardScale by animateFloatAsState(if (forwardPressed) 0.86f else 1f, ExpressiveMotion.spatialSpring(), label = "fsFwdScale")
            val forwardNudge = remember { Animatable(0f) }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(36.dp),
            ) {
                // Replay 10s
                Surface(
                    onClick = {
                        transportScope.launch {
                            rewindNudge.snapTo(-8f)
                            rewindNudge.animateTo(0f, ExpressiveMotion.spatialFast())
                        }
                        val newPos = (musicPlayer.currentPositionMs() - 10_000L).coerceAtLeast(0L)
                        musicPlayer.seekTo(newPos)
                        videoPlayer.seekTo(newPos)
                    },
                    interactionSource = rewindInteraction,
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f)),
                    modifier = Modifier.size(52.dp).graphicsLayer { scaleX = rewindScale; scaleY = rewindScale },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Replay10,
                            contentDescription = "-10s",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp).graphicsLayer { translationX = rewindNudge.value },
                        )
                    }
                }

                // Master Play / Pause Button
                Surface(
                    onClick = {
                        transportScope.launch {
                            playPulse.snapTo(0.92f)
                            playPulse.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 480f))
                        }
                        musicPlayer.togglePlayPause()
                    },
                    interactionSource = playInteraction,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 8.dp,
                    modifier = Modifier.size(68.dp).graphicsLayer {
                        val s = playScale * playPulse.value
                        scaleX = s
                        scaleY = s
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = playerState.isPlaying,
                            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.82f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.82f)) },
                            label = "fsPlayPauseIcon",
                        ) { isPlaying ->
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) textContext.getString(R.string.wave_widget_pause) else textContext.getString(R.string.wave_widget_play),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }
                }

                // Forward 10s
                Surface(
                    onClick = {
                        transportScope.launch {
                            forwardNudge.snapTo(8f)
                            forwardNudge.animateTo(0f, ExpressiveMotion.spatialFast())
                        }
                        val newPos = (musicPlayer.currentPositionMs() + 10_000L).coerceAtMost(durationSafe)
                        musicPlayer.seekTo(newPos)
                        videoPlayer.seekTo(newPos)
                    },
                    interactionSource = forwardInteraction,
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f)),
                    modifier = Modifier.size(52.dp).graphicsLayer { scaleX = forwardScale; scaleY = forwardScale },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Forward10,
                            contentDescription = "+10s",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp).graphicsLayer { translationX = forwardNudge.value },
                        )
                    }
                }
            }
        }

        // YouTube-Style Bottom Timeline Bar
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            val currentPosition = if (isUserScrubbing) (scrubProgress * durationSafe).toLong() else progressState.positionMs
            val sliderValue = if (isUserScrubbing) scrubProgress else (currentPosition.toFloat() / durationSafe).coerceIn(0f, 1f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatTime(currentPosition),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.9f),
                    )

                    LiquidSlider(
                        value = sliderValue,
                        onValueChange = {
                            isUserScrubbing = true
                            scrubProgress = it
                        },
                        onValueChangeFinished = {
                            isUserScrubbing = false
                            val target = (scrubProgress * durationSafe).toLong()
                            musicPlayer.seekTo(target)
                            videoPlayer.seekTo(target)
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                    )

                    Text(
                        text = formatTime(durationSafe),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.75f),
                    )

                    Spacer(Modifier.width(8.dp))

                    // Exit Fullscreen / Minimize
                    Surface(
                        onClick = onMinimize,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.20f)),
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.FullscreenExit,
                                contentDescription = textContext.getString(R.string.player_exit_fullscreen),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showQualityDialog && uiState is SyncedVideoUiState.Ready) {
        val ready = uiState as SyncedVideoUiState.Ready
        VideoQualityDialog(
            bundle = ready.bundle,
            selectedHeight = ready.selectedHeight,
            onSelectQuality = { height -> viewModel.selectQuality(height) },
            onDismiss = { showQualityDialog = false },
        )
    }
    if (!track.startInVideoMode) VideoCandidatePickerDialog(viewModel, track)
}
