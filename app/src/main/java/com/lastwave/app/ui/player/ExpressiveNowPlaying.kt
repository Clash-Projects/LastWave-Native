package com.lastwave.app.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.canvas.CanvasArtwork
import com.lastwave.app.data.local.NowPlayingDesign
import com.lastwave.app.data.local.SeekbarStyle
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.support.SupportPromptArtwork
import com.lastwave.app.ui.theme.Md3SchemeBuilder
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun ExpressiveNowPlaying(
    design: NowPlayingDesign,
    track: PlayableTrack,
    state: MusicPlayerState,
    player: MusicPlayer,
    progressState: StateFlow<PlaybackProgressState>,
    lyricsState: LyricsUiState = LyricsUiState.Idle,
    lyricsOffsetMs: Long = 0L,
    nowPlayingMiniLyricsEnabled: Boolean = false,
    seekbarStyle: SeekbarStyle,
    canvas: CanvasArtwork?,
    isFullBleedVideo: Boolean,
    isInlineVideo: Boolean,
    onCloseVideo: () -> Unit,
    onEnterFullscreen: () -> Unit,
    ambientColor: Color,
    backgroundColorScheme: ColorScheme? = null,
    isLiked: Boolean,
    onToggleLiked: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenAudioControls: () -> Unit,
    onOpenSignalPath: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = backgroundColorScheme ?: remember(ambientColor) {
        Md3SchemeBuilder.buildDarkScheme(
            hex = String.format("#%06X", ambientColor.toArgb() and 0xFFFFFF),
            amoled = false,
            useLegacyColors = true,
        )
    }
    MaterialTheme(colorScheme = scheme) {
        BoxWithConstraints(modifier) {
            val wide = maxWidth >= 600.dp
            val heroHeight = (maxHeight * if (wide) 0.85f else 0.44f).coerceIn(160.dp, 420.dp)
            val artwork: @Composable () -> Unit = {
                SupportPromptArtwork(
                    modifier = Modifier.fillMaxWidth().then(
                        if (isInlineVideo) Modifier.aspectRatio(16f / 9f) else Modifier.height(heroHeight),
                    ),
                    accent = ambientColor,
                ) {
                if (isFullBleedVideo) {
                    Spacer(Modifier.height(heroHeight))
                } else if (isInlineVideo) {
                    SyncedCoverVideoPlayer(track, player, onCloseVideo, onEnterFullscreen, Modifier.fillMaxWidth())
                } else {
                    DesignArtwork(design, track, canvas, state.isPlaying, heroHeight)
                }
                }
            }
            val controls: @Composable () -> Unit = {
                val deckShape = when (design) {
                    NowPlayingDesign.MOSAIC -> RoundedCornerShape(topStart = 48.dp, topEnd = 12.dp, bottomEnd = 48.dp, bottomStart = 12.dp)
                    NowPlayingDesign.FOCUS -> RoundedCornerShape(36.dp)
                    NowPlayingDesign.GALLERY -> RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
                    else -> RoundedCornerShape(28.dp)
                }
                val deckColor = when (design) {
                    NowPlayingDesign.FOCUS -> scheme.surfaceContainerHigh.copy(alpha = if (isFullBleedVideo) 0.82f else 1f)
                    NowPlayingDesign.MOSAIC -> scheme.secondaryContainer.copy(alpha = if (isFullBleedVideo) 0.78f else 0.82f)
                    else -> if (isFullBleedVideo) scheme.surfaceContainerLowest.copy(alpha = 0.62f) else Color.Transparent
                }
                Surface(shape = deckShape, color = deckColor) {
                    Column(
                        Modifier.fillMaxWidth().padding(if (design == NowPlayingDesign.FOCUS || design == NowPlayingDesign.MOSAIC || isFullBleedVideo) 20.dp else 4.dp),
                        horizontalAlignment = if (design == NowPlayingDesign.ORBIT) Alignment.CenterHorizontally else Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DesignTrackTitle(design, track, onOpenArtist)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            PlayerLikeButton(isLiked, hapticClick(action = onToggleLiked), size = 48.dp)
                            IconButton(onClick = hapticClick(action = onOpenLyrics)) {
                                Icon(Icons.Rounded.FormatQuote, "Show lyrics", tint = scheme.onSurface)
                            }
                            IconButton(onClick = hapticClick(action = onOpenSignalPath)) {
                                Icon(Icons.Rounded.GraphicEq, "Details & Audio Specs", tint = scheme.onSurface)
                            }
                            IconButton(onClick = hapticClick(action = onOpenQueue)) {
                                Icon(Icons.Rounded.QueueMusic, "Open queue", tint = scheme.onSurface)
                            }
                        }
                        Column(Modifier.fillMaxWidth()) {
                            NowPlayingMiniLyrics(
                                enabled = nowPlayingMiniLyricsEnabled,
                                trackKey = lyricsTrackKey(track),
                                lyricsState = lyricsState,
                                progressState = progressState,
                                isPlaying = state.isPlaying,
                                lyricsOffsetMs = lyricsOffsetMs,
                                onOpenFullLyrics = onOpenLyrics,
                                textColor = scheme.onSurface.copy(alpha = 0.88f),
                                textAlign = if (design == NowPlayingDesign.ORBIT) TextAlign.Center else TextAlign.Start,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                            )
                            SeekBar(
                                progressState = progressState,
                                isPlaying = state.isPlaying,
                                trackKey = track.videoId ?: "${track.artist}|${track.title}",
                                seekbarStyle = seekbarStyle,
                                wavyEnabled = seekbarStyle == SeekbarStyle.WAVY,
                                onSeek = player::seekTo,
                                isTranslucent = isFullBleedVideo,
                                fallbackDurationMs = track.durationMs ?: state.durationMs,
                                primaryColor = scheme.primary,
                                secondaryColor = scheme.secondary,
                                tertiaryColor = scheme.tertiary,
                                telemetry = state.deckBlendTelemetry,
                            )
                        }
                        DesignTransport(design, state, player)
                        PlayerUtilityControls(
                            state = state,
                            player = player,
                            isTranslucent = isFullBleedVideo,
                            onOpenAudioControls = onOpenAudioControls,
                        )
                    }
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { artwork() }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) { controls() }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (design == NowPlayingDesign.FOCUS) 24.dp else 16.dp),
                ) {
                    artwork()
                    controls()
                }
            }
        }
    }
}

@Composable
private fun DesignArtwork(design: NowPlayingDesign, track: PlayableTrack, canvas: CanvasArtwork?, playing: Boolean, height: Dp) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        when (design) {
            NowPlayingDesign.ORBIT -> {
                Box(Modifier.size(minOf(height, maxWidth)).clip(CircleShape).background(scheme.primaryContainer).padding(12.dp)) {
                    PlayerArtwork(track, Modifier.fillMaxSize().clip(CircleShape), 0.dp, canvas = canvas, isPlaying = playing)
                }
            }
            NowPlayingDesign.MOSAIC -> {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                    PlayerArtwork(track, Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(topStart = 12.dp, topEnd = 56.dp, bottomEnd = 12.dp, bottomStart = 56.dp)), 0.dp, canvas = canvas, isPlaying = playing)
                    Column(Modifier.width(60.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("NOW\nPLAYING", style = MaterialTheme.typography.labelLarge, color = scheme.primary, fontWeight = FontWeight.Bold)
                        Box(Modifier.width(48.dp).height(8.dp).clip(CircleShape).background(scheme.tertiary))
                        Text(track.album.orEmpty(), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            NowPlayingDesign.FOCUS -> {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlayerArtwork(track, Modifier.size((height * 0.60f).coerceIn(96.dp, 128.dp)), 28.dp, canvas = canvas, isPlaying = playing)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("IN FOCUS", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                        Text(track.album?.takeIf(String::isNotBlank) ?: "Your listening space", style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            else -> {
                PlayerArtwork(track, Modifier.height(height).aspectRatio(0.82f).clip(RoundedCornerShape(topStart = CornerSize(50), topEnd = CornerSize(50), bottomEnd = CornerSize(8), bottomStart = CornerSize(8))), 0.dp, canvas = canvas, isPlaying = playing)
            }
        }
    }
}

@Composable
private fun DesignTrackTitle(design: NowPlayingDesign, track: PlayableTrack, onOpenArtist: (String) -> Unit) {
    val centered = design == NowPlayingDesign.ORBIT
    val alignment = if (centered) TextAlign.Center else TextAlign.Start
    Text(
        track.title,
        Modifier.fillMaxWidth(),
        style = when (design) {
            NowPlayingDesign.MOSAIC -> MaterialTheme.typography.headlineLarge
            NowPlayingDesign.ORBIT -> MaterialTheme.typography.headlineMedium
            else -> MaterialTheme.typography.headlineSmall
        },
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = alignment,
    )
    Text(
        track.artist,
        Modifier.fillMaxWidth().clickable(onClick = hapticClick { onOpenArtist(track.artist) }).padding(vertical = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = alignment,
    )
}

@Composable
private fun DesignTransport(design: NowPlayingDesign, state: MusicPlayerState, player: MusicPlayer) {
    val shape: Shape = when (design) {
        NowPlayingDesign.ORBIT -> CircleShape
        NowPlayingDesign.MOSAIC -> RoundedCornerShape(topStart = 32.dp, topEnd = 8.dp, bottomEnd = 32.dp, bottomStart = 8.dp)
        NowPlayingDesign.FOCUS -> RoundedCornerShape(50)
        else -> RoundedCornerShape(24.dp)
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.90f else 1f, ExpressiveMotion.spatialSpring(), label = "designPlayPress")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = hapticClick(action = player::previous), modifier = Modifier.size(52.dp)) {
            Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(28.dp))
        }
        Surface(
            onClick = hapticClick(action = player::togglePlayPause),
            interactionSource = interaction,
            shape = shape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.weight(1f, fill = false).widthIn(min = 72.dp, max = if (design == NowPlayingDesign.ORBIT) 80.dp else 160.dp).height(72.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (state.isBuffering) CircularProgressIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.onPrimary)
                else Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) "Pause" else "Play", Modifier.size(36.dp))
            }
        }
        FilledTonalIconButton(onClick = hapticClick(action = player::next), modifier = Modifier.size(52.dp)) {
            Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(28.dp))
        }
    }
}
