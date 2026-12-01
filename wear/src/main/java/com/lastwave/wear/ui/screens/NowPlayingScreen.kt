package com.lastwave.wear.ui.screens

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.wear.data.OutputMode
import com.lastwave.wear.ui.theme.LastWaveWearTheme
import com.lastwave.wear.ui.theme.LocalArtworkAccentColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

@Composable
fun NowPlayingScreen(
    state: WearPlaybackState,
    outputMode: OutputMode,
    isPhoneConnected: Boolean,
    showAlbumArtBackground: Boolean = true,
    onToggleOutputMode: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleLike: () -> Unit,
    onAdjustVolume: (Float) -> Unit,
    onOpenBrowse: () -> Unit,
    onOpenLyrics: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    val accent = LocalArtworkAccentColor.current

    var showVolumeArc by remember { mutableStateOf(false) }
    var displayVolume by remember(state.volumeFraction) {
        mutableFloatStateOf(
            if (outputMode == OutputMode.WATCH) readWatchVolumeFraction(context) else state.volumeFraction,
        )
    }
    var accumulatedRotary by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(showVolumeArc, displayVolume) {
        if (showVolumeArc) {
            delay(1500L)
            showVolumeArc = false
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val trackBgColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)

    ScreenScaffold { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .requestFocusOnHierarchyActive()
                .focusRequester(focusRequester)
                .onRotaryScrollEvent { event ->
                    val delta = event.verticalScrollPixels
                    accumulatedRotary += delta
                    if (abs(accumulatedRotary) >= 24f) {
                        val step = if (accumulatedRotary > 0f) 0.06f else -0.06f
                        displayVolume = (displayVolume + step).coerceIn(0f, 1f)
                        showVolumeArc = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAdjustVolume(accumulatedRotary)
                        accumulatedRotary = 0f
                    }
                    true
                }
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            if (showAlbumArtBackground && !state.artworkUrl.isNullOrBlank()) {
                val bgRequest = remember(state.artworkUrl) {
                    ImageRequest.Builder(context)
                        .data(state.artworkUrl)
                        .size(256)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = bgRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.55f),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.32f),
                                    Color.Black.copy(alpha = 0.72f),
                                    Color.Black.copy(alpha = 0.90f),
                                ),
                            )
                        )
                )
            } else if (showAlbumArtBackground) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.22f),
                                    Color.Black.copy(alpha = 0.80f),
                                    Color.Black,
                                ),
                            )
                        )
                )
            }

            // Isolated 270-degree bezel progress / volume overlay so ticker updates never recompose controls
            BezelArcOverlay(
                state = state,
                showVolumeArc = showVolumeArc,
                displayVolume = displayVolume,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                trackBgColor = trackBgColor,
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top output target chip (below TimeText)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
                        .clickable(onClick = onToggleOutputMode)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = if (outputMode == OutputMode.WATCH) Icons.Rounded.Watch else Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = if (outputMode == OutputMode.WATCH) "Watch" else if (isPhoneConnected) "Phone" else "Offline",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                // Track title & artist
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .clickable {
                            if (state.title.isBlank()) onOpenBrowse() else onOpenLyrics()
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = state.title.ifBlank { "LastWave" },
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (state.title.isBlank()) "Tap Browse to play" else state.artist.ifBlank { "Unknown Artist" },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = if (state.title.isBlank()) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }

                // Transport controls row (>= 48 dp touch targets)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = onSkipPrevious,
                        modifier = Modifier.size(48.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(contentAlignment = Alignment.Center) {
                        FilledIconButton(
                            onClick = {
                                if (state.title.isBlank() && outputMode == OutputMode.WATCH) {
                                    onOpenBrowse()
                                } else {
                                    onTogglePlayPause()
                                }
                            },
                            modifier = Modifier.size(56.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = primaryColor,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        if (state.isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(62.dp),
                                strokeWidth = 2.5.dp,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    FilledTonalIconButton(
                        onClick = onSkipNext,
                        modifier = Modifier.size(48.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                // Bottom action dock: Browse, Like, Lyrics
                Row(
                    modifier = Modifier.fillMaxWidth(0.84f),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = onOpenBrowse,
                        modifier = Modifier.size(44.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Browse Library",
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onToggleLike,
                        modifier = Modifier.size(44.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (state.isLiked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = if (state.isLiked) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        Icon(
                            imageVector = if (state.isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (state.isLiked) "Unlike" else "Like",
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onOpenLyrics,
                        modifier = Modifier.size(44.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = "Lyrics",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BezelArcOverlay(
    state: WearPlaybackState,
    showVolumeArc: Boolean,
    displayVolume: Float,
    primaryColor: Color,
    secondaryColor: Color,
    trackBgColor: Color,
) {
    var positionMs by remember(state.songId, state.positionMs, state.updatedAtEpochMs, state.isPlaying) {
        mutableLongStateOf(state.extrapolatedPositionMs())
    }
    LaunchedEffect(state.songId, state.positionMs, state.updatedAtEpochMs, state.isPlaying) {
        positionMs = state.extrapolatedPositionMs()
        if (!state.isPlaying) return@LaunchedEffect
        while (isActive) {
            delay(500L)
            positionMs = state.extrapolatedPositionMs()
        }
    }

    val progress = if (state.durationMs > 0L) {
        (positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Canvas(modifier = Modifier.fillMaxSize()) {
        val stroke = 3.dp.toPx()
        val inset = stroke / 2f + 2.dp.toPx()
        val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
        val topLeft = Offset(inset, inset)
        val startAngle = 135f
        val totalSweep = 270f

        drawArc(
            color = trackBgColor,
            startAngle = startAngle,
            sweepAngle = totalSweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )

        val sweepFraction = if (showVolumeArc) displayVolume else progress
        val activeColor = if (showVolumeArc) secondaryColor else primaryColor
        if (sweepFraction > 0f) {
            drawArc(
                color = activeColor,
                startAngle = startAngle,
                sweepAngle = totalSweep * sweepFraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}

private fun readWatchVolumeFraction(context: Context): Float {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0.7f
    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
    return cur.toFloat() / max.toFloat()
}

@WearPreviewDevices
@Composable
internal fun NowPlayingScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            NowPlayingScreen(
                state = WearPlaybackState(
                    songId = "demo",
                    title = "Midnight City",
                    artist = "M83",
                    isPlaying = true,
                    positionMs = 92_000L,
                    durationMs = 243_000L,
                    isLiked = true,
                ),
                outputMode = OutputMode.PHONE,
                isPhoneConnected = true,
                onToggleOutputMode = {},
                onTogglePlayPause = {},
                onSkipNext = {},
                onSkipPrevious = {},
                onToggleLike = {},
                onAdjustVolume = {},
                onOpenBrowse = {},
                onOpenLyrics = {},
            )
        }
    }
}
