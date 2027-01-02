@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.player

import com.lastwave.app.ui.common.ExplicitTitle
import com.lastwave.app.ui.common.explicitTitleWidth
import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.R
import com.lastwave.app.data.local.SeekbarStyle
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import com.lastwave.app.data.playlist.isLikedIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.combinedClickable
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.lastwave.app.ui.common.LocalPredictiveBackActive
import com.lastwave.app.ui.common.PredictiveBackScreen
import com.lastwave.app.playback.haptics.MusicHapticsConfig
import com.lastwave.app.playback.haptics.MusicHapticsEngineMode
import com.lastwave.app.playback.haptics.MusicHapticsIntensity
import com.lastwave.app.playback.haptics.MusicHapticsMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.layout.boundsInRoot
import com.lastwave.app.ui.player.automix.AutoMixPopupState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import com.lastwave.app.ui.common.playingMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.isTabletOrWideScreen
import com.lastwave.app.ui.theme.LocalMd3NavBar
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.VolumeMute
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.media3.common.Player
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.lyrics.LyricsRepository
import com.lastwave.app.data.lyrics.LyricsResult
import com.lastwave.app.data.lyrics.LyricsSyncType
import kotlinx.coroutines.flow.update
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlaybackChromeState
import com.lastwave.app.playback.formatSampleRateKHz
import com.lastwave.app.playback.withoutProgress
import com.lastwave.app.playback.isSpatialAudioCodec
import com.lastwave.app.playback.qualityBadgeLabel
import com.lastwave.app.playback.SignalPathReport
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toGeneratedTrack
import com.lastwave.app.playback.resolve.MetadataLog
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ArtworkViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.support.SupportPromptArtwork
import com.lastwave.app.ui.common.PlaylistCover
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.common.groupShape
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.LiquidGlassSurface
import com.lastwave.app.ui.theme.liquidGlass
import com.lastwave.app.ui.theme.liquidGlassChrome
import com.lastwave.app.ui.theme.liquidGlassContainerColor
import com.lastwave.app.ui.theme.liquidGlassSource
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import com.lastwave.app.ui.theme.LocalLiquidGlassBackdrop
import com.lastwave.app.ui.theme.LocalLiquidGlassOverlayBackdrop
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.Backdrop
import com.lastwave.app.ui.theme.rememberLayerBackdrop
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.scale
import kotlinx.coroutines.isActive
import java.nio.IntBuffer
import kotlin.time.Duration.Companion.seconds
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.abs


@Composable
internal fun FullPlayerLandscape(
    track: PlayableTrack,
    state: MusicPlayerState,
    player: MusicPlayer,
    progressState: StateFlow<PlaybackProgressState>?,
    lyricsState: LyricsUiState = LyricsUiState.Idle,
    lyricsOffsetMs: Long = 0L,
    nowPlayingMiniLyricsEnabled: Boolean = false,
    /** When false, hides the "Best part" jump pill over the artwork. */
    showBestPartButton: Boolean = true,
    seekbarStyle: SeekbarStyle = SeekbarStyle.DEFAULT,
    nowPlayingDesign: com.lastwave.app.data.local.NowPlayingDesign = com.lastwave.app.data.local.NowPlayingDesign.CLASSIC,
    wavySeekbarEnabled: Boolean = (seekbarStyle == SeekbarStyle.WAVY),
    showSleeveCanvas: Boolean,
    canvas: com.lastwave.app.data.canvas.CanvasArtwork?,
    /** Off = framed sleeve in the left pane, like the single-column layout. */
    canvasFullBleed: Boolean = true,
    hideArtwork: Boolean = false,
    ambientColor: Color,
    isLiked: Boolean,
    onToggleLiked: () -> Unit,
    onDoubleTapLike: () -> Unit,
    youTubeLiked: Boolean?,
    onToggleYouTubeLike: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onTabChange: (FullPlayerTab) -> Unit,
    dismissPaused: Boolean,
    swipeThreshold: Float,
    onOpenSignalPath: () -> Unit = {},
    autoMixUi: AutoMixPopupState,
    onOpenAudioControls: () -> Unit = {},
    isVideoActive: Boolean = false,
    onCloseVideo: () -> Unit = {},
    onEnterFullscreen: () -> Unit = {},
    resolvedArtworkUrl: String? = null,
) {
    val textContext = LocalContext.current

    val playerForeground = LocalPlayerForeground.current
    val solidContainer = LocalPlayerButtonContainer.current
    val solidContent = LocalPlayerButtonContent.current
    val overlayControls = LocalLiquidGlass.current || solidContainer == null
    val windowActive = rememberPlayerWindowActive()

    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SupportPromptArtwork(Modifier.weight(1f).fillMaxHeight(), accent = ambientColor) {
        Box(Modifier.fillMaxSize()) {
        if (hideArtwork) {
            Spacer(Modifier.fillMaxSize())
        } else LandscapeArtworkPane(
            track = track,
            state = state,
            player = player,
            canvas = if (showSleeveCanvas) canvas else null,
            fullBleed = canvasFullBleed,
            resolvedArtworkUrl = resolvedArtworkUrl,
            onDoubleTapLike = onDoubleTapLike,
            dismissPaused = dismissPaused,
            swipeThreshold = swipeThreshold,
            isVideoActive = isVideoActive,
            onCloseVideo = onCloseVideo,
            onEnterFullscreen = onEnterFullscreen,
            modifier = Modifier.fillMaxSize(),
        )
        if (!isVideoActive && showBestPartButton) {
            BestPartButton(
                track = track,
                lyricsState = lyricsState,
                progressState = progressState ?: player.progressState,
                lyricsOffsetMs = lyricsOffsetMs,
                onSeek = player::seekTo,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
            )
        }
        }
        }

        // Right Column: Controls & Metadata
        BoxWithConstraints(Modifier.weight(1.15f).fillMaxHeight()) {
        // Landscape phones are shorter than the controls, which pushed the bottom buttons off
        // screen. Only the gaps give way, so every button keeps its touch size.
        val short = maxHeight < if (nowPlayingMiniLyricsEnabled) 400.dp else 352.dp
        val edge = if (short) 2.dp else 12.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 32.dp, top = edge, bottom = edge),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val resolvedProgressState = progressState ?: player.progressState

            Column(
                modifier = Modifier.fillMaxWidth().offset(y = if (short) 0.dp else (-8).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            NowPlayingMiniLyrics(
                enabled = nowPlayingMiniLyricsEnabled,
                trackKey = lyricsTrackKey(track),
                lyricsState = lyricsState,
                progressState = resolvedProgressState,
                isPlaying = state.isPlaying && !state.isBuffering,
                playbackSpeed = state.speed,
                lyricsOffsetMs = lyricsOffsetMs,
                onOpenFullLyrics = { onTabChange(FullPlayerTab.LYRICS) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
            )
            if (nowPlayingMiniLyricsEnabled) {
                Spacer(Modifier.height(6.dp))
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    ExplicitTitle(track.isExplicit, tagColor = playerForeground) {
                        Text(
                            track.title,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                letterSpacing = (-0.35).sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                            color = playerForeground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .explicitTitleWidth(track.isExplicit)
                                .playingMarquee(state.isPlaying && windowActive),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    val splitArtists = remember(track.artist) {
                        com.lastwave.app.util.ArtistHelper.splitArtists(track.artist)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .playingMarquee(state.isPlaying && windowActive),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        splitArtists.forEachIndexed { index, artName ->
                            Text(
                                text = artName,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = playerForeground.copy(alpha = 0.72f),
                                maxLines = 1,
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                        indication = null,
                                        onClick = hapticClick { onOpenArtist(artName) },
                                    ),
                            )
                            if (index < splitArtists.lastIndex) {
                                Text(
                                    text = ", ",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Normal,
                                    ),
                                    color = playerForeground.copy(alpha = 0.50f),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.width(16.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerLikeButton(
                        liked = isLiked,
                        onClick = onToggleLiked,
                        size = 50.dp,
                    )
                    val lyricsInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    val isLyricsPressed by lyricsInteraction.collectIsPressedAsState()
                    val lyricsScale by animateFloatAsState(
                        targetValue = if (isLyricsPressed) 0.82f else 1.0f,
                        animationSpec = ExpressiveMotion.spatialSpring(),
                        label = "landscapeLyricsScale",
                    )
                    LiquidGlassSurface(
                        glassModifier = Modifier.liquidGlassChrome(CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.PlayerControls, interactionSource = lyricsInteraction),
                        onClick = hapticClick { onTabChange(FullPlayerTab.LYRICS) },
                        interactionSource = lyricsInteraction,
                        shape = CircleShape,
                        color = liquidGlassContainerColor(solidContainer ?: playerForeground.copy(alpha = 0.14f)),
                        contentColor = (solidContent ?: playerForeground).copy(alpha = 0.90f),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp,
                        modifier = Modifier
                            .size(50.dp)
                            .graphicsLayer {
                                scaleX = lyricsScale
                                scaleY = lyricsScale
                            },
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.FormatQuote,
                                contentDescription = textContext.getString(R.string.player_show_lyrics_cd),
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(if (short) 4.dp else if (nowPlayingMiniLyricsEnabled) 12.dp else 18.dp))

            val inlineIosBadge = seekbarStyle != SeekbarStyle.WAVEFORM &&
                seekbarStyle != SeekbarStyle.WAVY &&
                !wavySeekbarEnabled &&
                LocalIosTheme.current &&
                com.lastwave.app.ui.skin.LocalSkin.current == null
            SeekBar(
                progressState = resolvedProgressState,
                isPlaying = state.isPlaying,
                trackKey = track.videoId ?: "${track.artist}|${track.title}",
                seekbarStyle = seekbarStyle,
                wavyEnabled = wavySeekbarEnabled,
                onSeek = player::seekTo,
                isTranslucent = overlayControls,
                fallbackDurationMs = track.durationMs ?: state.durationMs,
                primaryColor = ambientColor,
                secondaryColor = ambientColor,
                tertiaryColor = ambientColor,
                telemetry = state.deckBlendTelemetry,
                centerBadge = if (inlineIosBadge) {
                    {
                        AppleMusicQualityBadge(
                            state = state,
                            signalPathFlow = player.signalPath,
                            isTranslucent = overlayControls,
                            autoMixUi = autoMixUi,
                            progressState = progressState,
                            onClick = onOpenSignalPath,
                        )
                    }
                } else null,
            )

            if (!inlineIosBadge) {
                Spacer(Modifier.height(0.dp))

                AppleMusicQualityBadge(
                    state = state,
                    signalPathFlow = player.signalPath,
                    isTranslucent = overlayControls,
                    autoMixUi = autoMixUi,
                    progressState = progressState,
                    onClick = onOpenSignalPath,
                    modifier = Modifier.offset(y = (-2).dp),
                )
            }
            Spacer(Modifier.height(if (short) 4.dp else if (nowPlayingMiniLyricsEnabled) 10.dp else 14.dp))

            MainControls(state, player, isTranslucent = overlayControls, design = nowPlayingDesign)
            }

            Spacer(Modifier.height(if (short) 0.dp else if (nowPlayingMiniLyricsEnabled) 8.dp else 18.dp))

            PlayerUtilityControls(
                state = state,
                player = player,
                isTranslucent = overlayControls,
                onOpenAudioControls = onOpenAudioControls,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        }
    }
}

/**
 * Landscape's left half: the cover, Canvas or music video full-bleed, cropped
 * from the top so the upper part of the art always shows, its right edge
 * fading out into the player background so both halves read as one surface.
 * The same pane in Now Playing and in the lyrics split, so the art never
 * moves.
 */
@Composable
internal fun LandscapeArtworkPane(
    track: PlayableTrack,
    state: MusicPlayerState,
    player: MusicPlayer,
    canvas: com.lastwave.app.data.canvas.CanvasArtwork?,
    resolvedArtworkUrl: String?,
    onDoubleTapLike: () -> Unit,
    dismissPaused: Boolean,
    swipeThreshold: Float,
    isVideoActive: Boolean,
    onCloseVideo: () -> Unit,
    onEnterFullscreen: () -> Unit,
    /** On = edge-to-edge art behind the controls; off = framed sleeve card. */
    fullBleed: Boolean,
    modifier: Modifier = Modifier,
) {
    val textContext = LocalContext.current

    val haptics = LocalHapticFeedback.current
    var isArtworkDragging by remember { mutableStateOf(false) }
    var artworkDragX by remember { mutableFloatStateOf(0f) }
    val shownArtworkX by animateFloatAsState(
        targetValue = artworkDragX,
        animationSpec = if (isArtworkDragging) snap() else ExpressiveMotion.spatialDefault(),
        label = "landscapeArtworkDragX",
    )
    var seekOverlaySeconds by remember { mutableIntStateOf(5) }
    var seekOverlayDirection by remember { mutableStateOf<SeekDirection?>(null) }
    var lastTapSide by remember { mutableStateOf<SeekDirection?>(null) }
    var lastTapTimestamp by remember { mutableLongStateOf(0L) }
    var lastLikeTapTimestamp by remember { mutableLongStateOf(0L) }
    var seekResetJob by remember { mutableStateOf<Job?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val predictiveBackActive = LocalPredictiveBackActive.current
    val latestPredictiveBackActive by rememberUpdatedState(predictiveBackActive)
    val artworkView = LocalView.current
    val artworkRootLeftPx = remember { FloatArray(1) }
    val edgeBackExclusionPx = with(LocalDensity.current) { 36.dp.toPx() }
    LaunchedEffect(predictiveBackActive) {
        if (predictiveBackActive) {
            isArtworkDragging = false
            artworkDragX = 0f
        }
    }

    Box(modifier.fillMaxHeight().clipToBounds().playerLikeArtwork()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                    .onGloballyPositioned { coordinates ->
                        artworkRootLeftPx[0] = coordinates.positionInRoot().x
                    }
                    .pointerInput(track.videoId, track.title, isVideoActive) {
                        if (isVideoActive) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downRootX = artworkRootLeftPx[0] + down.position.x
                            val windowWidth = artworkView.width.toFloat()
                            val nearSystemEdge = windowWidth > 0f &&
                                (downRootX < edgeBackExclusionPx || downRootX > windowWidth - edgeBackExclusionPx)
                            if (nearSystemEdge || latestPredictiveBackActive) return@awaitEachGesture
                            var isDrag = false
                            var releasedNormally = false
                            val touchSlop = viewConfiguration.touchSlop
                            val initialX = down.position.x
                            val initialY = down.position.y

                            try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                                if (!change.pressed) {
                                    releasedNormally = true
                                    if (isDrag) {
                                        isArtworkDragging = false
                                        when {
                                            artworkDragX < -swipeThreshold -> player.next()
                                            artworkDragX > swipeThreshold -> player.previous()
                                        }
                                        artworkDragX = 0f
                                    } else {
                                        val now = SystemClock.elapsedRealtime()
                                        val side = when {
                                            initialX < size.width * 0.34f -> SeekDirection.REWIND
                                            initialX > size.width * 0.66f -> SeekDirection.FORWARD
                                            else -> null
                                        }

                                        if (side == null) {
                                            lastTapSide = null
                                            lastTapTimestamp = 0L
                                            if (lastLikeTapTimestamp != 0L && now - lastLikeTapTimestamp < 450L) {
                                                lastLikeTapTimestamp = 0L
                                                onDoubleTapLike()
                                            } else {
                                                lastLikeTapTimestamp = now
                                            }
                                        } else {
                                            lastLikeTapTimestamp = 0L
                                            if (lastTapSide != side) {
                                                seekResetJob?.cancel()
                                                seekOverlayDirection = null
                                                lastTapSide = side
                                                lastTapTimestamp = now
                                            } else if (now - lastTapTimestamp < 450L) {
                                                val newSeconds = if (seekOverlayDirection == side) seekOverlaySeconds + 5 else 5
                                                seekOverlaySeconds = newSeconds
                                                seekOverlayDirection = side
                                                lastTapTimestamp = now
                                                val deltaMs = if (side == SeekDirection.FORWARD) 5_000L else -5_000L
                                                val newPos = (player.state.value.positionMs + deltaMs).coerceIn(0L, player.state.value.durationMs.coerceAtLeast(0L))
                                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                player.seekTo(newPos)

                                                seekResetJob?.cancel()
                                                seekResetJob = coroutineScope.launch {
                                                    delay(700L)
                                                    seekOverlayDirection = null
                                                    lastTapSide = null
                                                }
                                            } else {
                                                lastTapTimestamp = now
                                                lastTapSide = side
                                                seekOverlayDirection = null
                                            }
                                        }
                                    }
                                    break
                                }

                                if (change.isConsumed || latestPredictiveBackActive) {
                                    isArtworkDragging = false
                                    artworkDragX = 0f
                                    lastLikeTapTimestamp = 0L
                                    lastTapTimestamp = 0L
                                    lastTapSide = null
                                    break
                                }

                                val dx = change.position.x - initialX
                                val dy = change.position.y - initialY
                                if (!isDrag) {
                                    if (kotlin.math.abs(dx) > touchSlop && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                                        isDrag = true
                                        isArtworkDragging = true
                                        lastLikeTapTimestamp = 0L
                                        lastTapTimestamp = 0L
                                        lastTapSide = null
                                        change.consume()
                                    }
                                } else {
                                    change.consume()
                                    artworkDragX = dx
                                }
                            }
                            } finally {
                                if (!releasedNormally) {
                                    isArtworkDragging = false
                                    artworkDragX = 0f
                                }
                            }
                        }
                    },
        ) {
            if (fullBleed || isVideoActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // A hint of the swipe under the finger; the art itself stays put.
                            translationX = shownArtworkX * 0.35f
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            // Fade to transparent rather than to a colour: the real
                            // player background shows through, so the blend is exact.
                            drawRect(
                                Brush.horizontalGradient(0.58f to Color.Black, 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn,
                            )
                            // Same for the top and bottom, so the pane has no hard edges or corners.
                            drawRect(
                                Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.88f to Color.Black, 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                ) {
                    LandscapeArtworkContent(
                        track = track,
                        state = state,
                        player = player,
                        canvas = canvas,
                        resolvedArtworkUrl = resolvedArtworkUrl,
                        isVideoActive = isVideoActive,
                        pausedForTransition = dismissPaused,
                        onCloseVideo = onCloseVideo,
                        onEnterFullscreen = onEnterFullscreen,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                // Full Screen Artwork off: the same rounded sleeve as the
                // single-column layout, floating in the pane.
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val sleeveSize = (minOf(maxWidth, maxHeight) * 0.84f).coerceAtMost(560.dp)
                    Surface(
                        shape = SkinCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f),
                        tonalElevation = 6.dp,
                        shadowElevation = if (state.isPlaying) 28.dp else 12.dp,
                        modifier = Modifier
                            .size(sleeveSize)
                            .graphicsLayer {
                                translationX = shownArtworkX
                                rotationZ = shownArtworkX / 80f
                            },
                    ) {
                        LandscapeArtworkContent(
                            track = track,
                            state = state,
                            player = player,
                            canvas = canvas,
                            resolvedArtworkUrl = resolvedArtworkUrl,
                            isVideoActive = false,
                            pausedForTransition = dismissPaused,
                            onCloseVideo = onCloseVideo,
                            onEnterFullscreen = onEnterFullscreen,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

            androidx.compose.animation.AnimatedVisibility(
                visible = seekOverlayDirection == SeekDirection.REWIND,
                enter = fadeIn(tween(100)) + scaleIn(ExpressiveMotion.spatialSpring(), initialScale = 0.88f),
                exit = fadeOut(tween(200)),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(0.42f)
                    .height(130.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(SkinCornerShape(topStart = 32.dp, bottomStart = 32.dp, topEnd = 72.dp, bottomEnd = 72.dp))
                        .background(Color.Black.copy(alpha = 0.58f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.22f),
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.FastRewind,
                                    contentDescription = textContext.getString(R.string.player_seek_back_cd),
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "-${seekOverlaySeconds}s",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                        )
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = seekOverlayDirection == SeekDirection.FORWARD,
                enter = fadeIn(tween(100)) + scaleIn(ExpressiveMotion.spatialSpring(), initialScale = 0.88f),
                exit = fadeOut(tween(200)),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.42f)
                    .height(130.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(SkinCornerShape(topEnd = 32.dp, bottomEnd = 32.dp, topStart = 72.dp, bottomStart = 72.dp))
                        .background(Color.Black.copy(alpha = 0.58f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.22f),
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.FastForward,
                                    contentDescription = textContext.getString(R.string.player_seek_fwd_cd),
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "+${seekOverlaySeconds}s",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                        )
                    }
                }
            }
    }
}

/**
 * Static cover with the Canvas crossfading over it, or the synced video —
 * identical in the edge-to-edge pane and in the framed sleeve.
 */
@Composable
private fun LandscapeArtworkContent(
    track: PlayableTrack,
    state: MusicPlayerState,
    player: MusicPlayer,
    canvas: com.lastwave.app.data.canvas.CanvasArtwork?,
    resolvedArtworkUrl: String?,
    isVideoActive: Boolean,
    pausedForTransition: Boolean,
    onCloseVideo: () -> Unit,
    onEnterFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isVideoActive) {
        SyncedCoverVideoPlayer(
            track = track,
            musicPlayer = player,
            onCloseVideo = onCloseVideo,
            onEnterFullscreen = onEnterFullscreen,
            modifier = modifier,
        )
        return
    }
    // Static cover first, Canvas on top, handing over as the video fades in.
    var canvasCover by remember(canvas?.url) { mutableFloatStateOf(0f) }
    StaticArtworkHero(
        name = track.title,
        artist = track.artist,
        embeddedUrl = track.artworkUrl,
        resolvedUrl = resolvedArtworkUrl,
        bottomFade = 0f,
        alpha = if (canvasCover >= 0.95f) 0f else (1f - canvasCover).coerceIn(0f, 1f),
        modifier = modifier,
    )
    if (canvas != null) {
        CanvasArtworkPlayer(
            canvas = canvas,
            isPlaying = state.isPlaying,
            contentMode = CanvasContentMode.CROP,
            alignPortraitTop = true,
            pausedForTransition = pausedForTransition,
            onCoverChanged = { canvasCover = it },
            modifier = modifier,
        )
    }
}
