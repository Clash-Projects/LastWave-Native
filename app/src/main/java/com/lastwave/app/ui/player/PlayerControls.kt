@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.player

import androidx.compose.ui.res.painterResource
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.R
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import com.lastwave.app.data.playlist.isLikedIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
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
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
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
import androidx.hilt.navigation.compose.hiltViewModel
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toGeneratedTrack
import com.lastwave.app.playback.resolve.MetadataLog
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ArtworkViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.common.PlaylistCover
import com.lastwave.app.ui.common.TrackContextMenuSheet
import com.lastwave.app.ui.common.TrackMenuCapabilities
import com.lastwave.app.ui.common.TrackMenuTarget
import com.lastwave.app.ui.common.GroupGap
import com.lastwave.app.ui.common.groupPositionFor
import com.lastwave.app.ui.common.groupShape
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
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.scale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.IntBuffer
import kotlin.time.Duration.Companion.seconds
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt


/** [action] behind a haptic tick, so a player control is felt as it is pressed. */
@Composable
internal fun hapticClick(
    type: HapticFeedbackType = HapticFeedbackType.ContextClick,
    action: () -> Unit,
): () -> Unit {
    val haptics = LocalHapticFeedback.current
    return {
        haptics.performHapticFeedback(type)
        action()
    }
}

@Composable
internal fun MainControls(state: MusicPlayerState, player: MusicPlayer, isTranslucent: Boolean = false, design: com.lastwave.app.data.local.NowPlayingDesign = com.lastwave.app.data.local.NowPlayingDesign.CLASSIC) {
    TransportRow(state, design, player::previous, player::togglePlayPause, player::next, isTranslucent)
}

@Composable
internal fun TransportRow(
    state: MusicPlayerState,
    design: com.lastwave.app.data.local.NowPlayingDesign,
    onPrevious: () -> Unit,
    onPlay: () -> Unit,
    onNext: () -> Unit,
    isTranslucent: Boolean = false,
) {
    val textContext = LocalContext.current
    val ios = design == com.lastwave.app.data.local.NowPlayingDesign.IOS &&
        LocalIosTheme.current && com.lastwave.app.ui.skin.LocalSkin.current == null
    if (design != com.lastwave.app.data.local.NowPlayingDesign.CLASSIC &&
        design != com.lastwave.app.data.local.NowPlayingDesign.IOS) {
        ExpressiveTransportControls(design, state, onPrevious, onPlay, onNext, isTranslucent)
        return
    }
    val playerForeground = LocalPlayerForeground.current
    val solidContainer = LocalPlayerButtonContainer.current
    val solidContent = LocalPlayerButtonContent.current
    // The player background can be dark even while the app uses a light surface scheme.
    val sideContainer = if (ios) Color.Transparent else liquidGlassContainerColor(
        if (!isTranslucent && solidContainer != null) solidContainer else playerForeground.copy(alpha = 0.14f),
    )
    val sideContent = if (ios) playerForeground else if (!isTranslucent && solidContent != null) solidContent else playerForeground
    val scope = rememberCoroutineScope()
    val prevInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val isPrevPressed by prevInteraction.collectIsPressedAsState()
    val prevScale by animateFloatAsState(if (isPrevPressed) 0.85f else 1.0f, ExpressiveMotion.spatialSpring(), label = "prevScale")
    val prevNudge = remember { Animatable(0f) }

    val playInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val isPlayPressed by playInteraction.collectIsPressedAsState()
    val playScale by animateFloatAsState(
        targetValue = if (isPlayPressed) 0.88f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "playScale",
    )
    val playPulse = remember { Animatable(1f) }

    val nextInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val isNextPressed by nextInteraction.collectIsPressedAsState()
    val nextScale by animateFloatAsState(if (isNextPressed) 0.85f else 1.0f, ExpressiveMotion.spatialSpring(), label = "nextScale")
    val nextNudge = remember { Animatable(0f) }

    // Adaptive transport row: fixed 58+188+58dp used to overflow narrow
    // screens (320dp class + parent padding), clipping the side buttons so
    // Next looked crushed against the edge. The pill now flexes between a
    // legible floor and its design width; prev/next never clip on any
    // screen size or Android version.
    val sideSize = if (isTranslucent) 54.dp else 58.dp
    val gapSize = if (isTranslucent) 18.dp else 16.dp
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val pillWidth = (maxWidth - sideSize * 2 - gapSize * 2)
            .coerceIn(112.dp, if (isTranslucent) 180.dp else 188.dp)
        Row(
            horizontalArrangement = Arrangement.spacedBy(gapSize, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        LiquidGlassSurface(
            glassModifier = Modifier.liquidGlassChrome(CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.PlayerControls, interactionSource = prevInteraction),
            onClick = hapticClick {
                scope.launch {
                    prevNudge.snapTo(-10f)
                    prevNudge.animateTo(0f, ExpressiveMotion.spatialFast())
                }
                onPrevious()
            },
            interactionSource = prevInteraction,
            shape = CircleShape,
            color = sideContainer,
            contentColor = sideContent,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .size(sideSize)
                .playerLikeNextTarget()
                .graphicsLayer {
                    scaleX = prevScale
                    scaleY = prevScale
                },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.SkipPrevious,
                    textContext.getString(R.string.desc_previous),
                    Modifier.size(if (ios) 44.dp else if (isTranslucent) 28.dp else 31.dp).graphicsLayer { translationX = prevNudge.value },
                )
            }
        }
        val pillCorner by animateDpAsState(
            targetValue = if (state.isPlaying) 18.dp else 30.dp,
            animationSpec = ExpressiveMotion.spatialSpring(),
            label = "classicPlayCorner",
        )
        val pillShape = SkinCornerShape(pillCorner)
        // Single source of truth for "glass is actually refracting": the
        // container helper returns Transparent only when setting + device
        // capability + backdrop all hold. The old contentColor checked only
        // the *setting*, so setting-ON with an inactive effect (incapable
        // device, missing backdrop) rendered a white icon on the solid-white
        // fallback below â€” the "whole white" play button. Gating content on
        // the same active flag closes that mismatch for every path.
        val isPillGlassActive = LocalLiquidGlass.current &&
            isLiquidGlassBackdropSupported() &&
            LocalLiquidGlassBackdrop.current != null
        LiquidGlassSurface(
            glassModifier = Modifier.liquidGlassChrome(pillShape, LocalLiquidGlass.current, LiquidGlassPreset.FloatingControls, interactionSource = playInteraction),
            onClick = hapticClick(if (state.isPlaying) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn) {
                scope.launch {
                    playPulse.snapTo(1.07f)
                    playPulse.animateTo(1f, spring(dampingRatio = 0.50f, stiffness = 420f))
                }
                onPlay()
            },
            interactionSource = playInteraction,
            shape = pillShape,
            // Fallback matches the sibling prev/next buttons (14% white veil,
            // never solid white): on the full player's dark scrim the white
            // icon stays readable with or without refraction.
            color = if (ios) Color.Transparent else liquidGlassContainerColor(if (isTranslucent) playerForeground.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primary),
            contentColor = if (ios) playerForeground else if (isPillGlassActive) {
                if (isTranslucent) playerForeground else MaterialTheme.colorScheme.primary
            } else if (isTranslucent) playerForeground.copy(alpha = 0.94f) else MaterialTheme.colorScheme.onPrimary,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .width(pillWidth)
                .height(if (isTranslucent) 56.dp else 60.dp)
                .playerLikePauseTarget()
                .graphicsLayer {
                    val s = playScale * playPulse.value
                    scaleX = s
                    scaleY = s
                },
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (state.isBuffering) {
                    ExpressiveInlineLoadingIndicator(
                        size = if (isTranslucent) 28.dp else 30.dp,
                        color = androidx.compose.material3.LocalContentColor.current,
                        strokeWidth = 3.dp,
                    )
                } else if (ios) {
                    AnimatedPlayPauseIcon(state.isPlaying, Modifier.size(46.dp))
                } else {
                    AnimatedPlayPauseIcon(state.isPlaying, Modifier.size(if (isTranslucent) 28.dp else 30.dp))
                    Spacer(Modifier.width(8.dp))
                    AnimatedContent(
                        targetState = state.isPlaying,
                        transitionSpec = { (fadeIn(tween(140)) + scaleIn(initialScale = 0.90f)) togetherWith (fadeOut(tween(110)) + scaleOut(targetScale = 0.90f)) },
                        label = "classicPlayLabel",
                    ) { isPlaying ->
                        Text(
                            text = if (isPlaying) textContext.getString(R.string.wave_widget_pause) else textContext.getString(R.string.wave_widget_play),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = androidx.compose.material3.LocalContentColor.current,
                        )
                    }
                }
            }
        }
        LiquidGlassSurface(
            glassModifier = Modifier.liquidGlassChrome(CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.PlayerControls, interactionSource = nextInteraction),
            onClick = hapticClick {
                scope.launch {
                    nextNudge.snapTo(10f)
                    nextNudge.animateTo(0f, ExpressiveMotion.spatialFast())
                }
                onNext()
            },
            interactionSource = nextInteraction,
            shape = CircleShape,
            color = sideContainer,
            contentColor = sideContent,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .size(sideSize)
                .playerLikeNextTarget()
                .graphicsLayer {
                    scaleX = nextScale
                    scaleY = nextScale
                },
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.SkipNext,
                    textContext.getString(R.string.desc_next),
                    Modifier.size(if (ios) 44.dp else if (isTranslucent) 28.dp else 31.dp).graphicsLayer { translationX = nextNudge.value },
                )
            }
        }
        }
    }
}

@Composable
internal fun PlayerModeButton(
    active: Boolean,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    background: Color,
    foreground: Color,
    iconSize: androidx.compose.ui.unit.Dp,
    shape: Shape = CircleShape,
    modifier: Modifier = Modifier,
    useGlass: Boolean = true,
    isTranslucent: Boolean = false,
    haptic: HapticFeedbackType = if (active) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.92f else 1f, ExpressiveMotion.spatialSpring(), label = "modePress",
    )
    val glassActive = useGlass && isLiquidGlassBackdropSupported() && LocalLiquidGlassBackdrop.current != null
    val translucent = isTranslucent || glassActive
    val tonalSurface = LocalMonetUtilitySurface.current
    val selectedTone = if (active) LocalSelectedUtility.current else null
    val container by animateColorAsState(
        selectedTone?.fill ?: if (active && translucent) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        else if (active && tonalSurface != null) androidx.compose.ui.graphics.lerp(
            tonalSurface, MaterialTheme.colorScheme.primary, 0.28f,
        )
        else if (active) MaterialTheme.colorScheme.primaryContainer
        else if (useGlass) liquidGlassContainerColor(background)
        else background,
        label = "modeContainer",
    )
    val content by animateColorAsState(
        selectedTone?.ink ?: if (active && translucent) MaterialTheme.colorScheme.primary
        else if (active && tonalSurface != null) MaterialTheme.colorScheme.onSurface
        else if (active) MaterialTheme.colorScheme.onPrimaryContainer else foreground, label = "modeContent",
    )
    val glassModifier = if (useGlass) {
        Modifier.liquidGlassChrome(shape, LocalLiquidGlass.current, LiquidGlassPreset.PlayerControls, interactionSource = interaction)
    } else {
        Modifier
    }
    LiquidGlassSurface(
        glassModifier = glassModifier,
        onClick = hapticClick(haptic, onClick),
        interactionSource = interaction,
        shape = shape,
        color = selectedTone?.fill ?: container,
        contentColor = selectedTone?.ink ?: content,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics {
                selected = active
                stateDescription = description
            },
    ) {
        // The glass layer is drawn above Surface's color. Tint that layer too.
        val veil = if (glassActive && selectedTone != null) selectedTone.fill else Color.Transparent
        Box(Modifier.fillMaxSize().background(veil), contentAlignment = Alignment.Center) {
            if (LocalIosTheme.current && com.lastwave.app.ui.skin.LocalSkin.current == null) {
                val glyph = when (icon) {
                    Icons.Rounded.Shuffle -> R.drawable.ic_player_ios_shuffle
                    Icons.Rounded.Tune -> R.drawable.ic_player_ios_tune
                    Icons.Rounded.VolumeUp -> R.drawable.ic_player_ios_volume
                    Icons.Rounded.RepeatOne -> R.drawable.ic_player_ios_repeat_one
                    else -> R.drawable.ic_player_ios_repeat
                }
                val optical = if (icon == Icons.Rounded.Tune) 1.09f else 1.04f
                androidx.compose.material3.Icon(painterResource(glyph), description, Modifier.size(iconSize)
                    .graphicsLayer { scaleX = optical; scaleY = optical })
            } else Icon(icon, description, Modifier.size(iconSize))
            if (active) {
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp)
                        .size(4.dp).background(selectedTone?.ink ?: content, CircleShape),
                )
            }
        }
    }
}

@Composable
internal fun PlayerUtilityControls(
    state: MusicPlayerState,
    player: MusicPlayer,
    isTranslucent: Boolean = false,
    onOpenAudioControls: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val textContext = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val glass = LocalLiquidGlass.current
    val ios = LocalIosTheme.current && com.lastwave.app.ui.skin.LocalSkin.current == null
    val monet = LocalMonetUtilitySurface.current
    val translucent = glass || (!ios && isTranslucent && monet == null)
    val solidContainer = LocalPlayerButtonContainer.current
    val solidContent = LocalPlayerButtonContent.current
    val pillForeground = when {
        translucent -> LocalPlayerForeground.current
        monet != null -> colors.onSurface
        ios && solidContent == null -> colors.onSurface
        else -> solidContent ?: colors.onSecondaryContainer
    }
    val railColor = when {
        translucent || ios -> Color.Transparent
        LocalSelectedUtility.current != null -> colors.surfaceContainerLowest
        monet != null -> monet
        else -> colors.surfaceContainerLow
    }
    val segmentColor = when {
        translucent -> pillForeground.copy(alpha = if (ios) 0.09f else 0.14f)
        monet != null -> androidx.compose.ui.graphics.lerp(monet, colors.surfaceContainerLowest, 0.72f)
        ios -> solidContainer ?: colors.surfaceContainerHigh
        else -> solidContainer ?: colors.secondaryContainer
    }
    val iconSize = if (isTranslucent) 19.dp else 20.dp
    val pillHeight = if (ios) 52.dp else if (isTranslucent) 58.dp else 62.dp

    Surface(
        shape = CircleShape,
        color = railColor,
        contentColor = pillForeground,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(pillHeight),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .then(if (ios) Modifier else Modifier.padding(horizontal = 6.dp, vertical = 5.dp)),
            horizontalArrangement = Arrangement.spacedBy(if (ios) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerModeButton(
                active = state.shuffleEnabled,
                description = if (state.shuffleEnabled) textContext.getString(R.string.player_shuffle_on) else textContext.getString(R.string.player_shuffle_off),
                icon = Icons.Rounded.Shuffle,
                onClick = player::toggleShuffle,
                background = segmentColor,
                foreground = pillForeground,
                shape = SkinCornerShape(
                    topStart = CornerSize(50), bottomStart = CornerSize(50),
                    topEnd = CornerSize(8.dp), bottomEnd = CornerSize(8.dp),
                ),
                iconSize = iconSize,
                useGlass = glass,
                isTranslucent = translucent,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            val eqEnabled by remember(player) { player.isEqualizerEnabled }
                .collectAsStateWithLifecycle(initialValue = false)
            val autoEqEnabled by player.isAutoEqEnabled.collectAsStateWithLifecycle()
            val reverbOn by remember(player) { player.reverb.map { it.enabled } }
                .collectAsStateWithLifecycle(initialValue = false)
            val isCustomAudio = state.speed != 1f || state.pitch != 1f || eqEnabled || autoEqEnabled || reverbOn
            val audioDescription = when {
                eqEnabled && autoEqEnabled -> "Equalizer and Auto EQ active"
                eqEnabled -> "Equalizer active"
                autoEqEnabled -> "Auto EQ active"
                isCustomAudio -> "Audio controls active"
                else -> textContext.getString(R.string.player_audio_controls)
            }
            PlayerModeButton(
                active = isCustomAudio,
                description = audioDescription,
                icon = if (isCustomAudio) Icons.Rounded.Tune else Icons.Rounded.VolumeUp,
                onClick = onOpenAudioControls,
                background = segmentColor,
                foreground = pillForeground,
                shape = SkinCornerShape(8.dp),
                iconSize = iconSize,
                useGlass = glass,
                isTranslucent = translucent,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                haptic = HapticFeedbackType.ContextClick,
            )
            PlayerModeButton(
                active = state.repeatMode != Player.REPEAT_MODE_OFF,
                description = when (state.repeatMode) {
                    Player.REPEAT_MODE_ONE -> textContext.getString(R.string.player_repeat_one)
                    Player.REPEAT_MODE_ALL -> textContext.getString(R.string.player_repeat_all)
                    else -> textContext.getString(R.string.player_repeat_off)
                },
                icon = if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                onClick = player::cycleRepeatMode,
                background = segmentColor,
                foreground = pillForeground,
                shape = SkinCornerShape(
                    topStart = CornerSize(8.dp), bottomStart = CornerSize(8.dp),
                    topEnd = CornerSize(50), bottomEnd = CornerSize(50),
                ),
                iconSize = iconSize,
                useGlass = glass,
                isTranslucent = translucent,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                // Repeat one is the last stop before off.
                haptic = if (state.repeatMode == Player.REPEAT_MODE_ONE) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
            )
        }
    }
}

@Composable
internal fun DeckWaveform(
    deckLabel: String,
    channelColor: Color,
    secondaryColor: Color,
    trackTitle: String,
    trackArtist: String,
    isPlaying: Boolean,
    isBlending: Boolean,
    progress: Float,
    isDeckA: Boolean,
    phase: Float,
    cueMs: Long? = null,
    modifier: Modifier = Modifier,
) {
    val textContext = LocalContext.current

    Surface(
        shape = SkinCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Deck Channel Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = SkinCornerShape(4.dp),
                        color = channelColor.copy(alpha = 0.22f),
                    ) {
                        Text(
                            text = deckLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp,
                            ),
                            color = channelColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = if (trackTitle.isNotBlank()) textContext.getString(R.string.set_clarity_row, (trackTitle).toString(), (trackArtist).toString()) else textContext.getString(R.string.player_standby_deck_empty),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (isDeckA && isBlending && progress >= 0.65f) {
                    Surface(
                        shape = SkinCornerShape(4.dp),
                        color = Color(0xFFDDD6FE).copy(alpha = 0.25f),
                    ) {
                        Text(
                            text = textContext.getString(R.string.player_echo_freeze_tail),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFFDDD6FE),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                } else if (!isDeckA && (cueMs ?: 0L) in 100L..15000L) {
                    Surface(
                        shape = SkinCornerShape(4.dp),
                        color = Color(0xFFFDE68A).copy(alpha = 0.25f),
                    ) {
                        Text(
                            text = textContext.getString(R.string.player_kick_cue_value_ms, (cueMs).toString()),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFFFDE68A),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            // Real-time Canvas Waveform: 24 animated frequency spectrum bars + continuous curve
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(SkinCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.25f)),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val barCount = 24
                    val spacing = 3.dp.toPx()
                    val barWidth = ((w - spacing * (barCount + 1)) / barCount).coerceAtLeast(2f)

                    val wavePath = androidx.compose.ui.graphics.Path()
                    val echoPath = if (isDeckA && isBlending && progress >= 0.65f) androidx.compose.ui.graphics.Path() else null

                    for (i in 0 until barCount) {
                        val norm = i.toFloat() / (barCount - 1).toFloat()
                        // Wave physics: bass harmonic + mid harmonic + treble shimmer
                        val bassHarmonic = sin((phase * 2f + norm * 3.14159f).toDouble()).toFloat()
                        val trebleHarmonic = cos((phase * 3.5f + norm * 6.28318f).toDouble()).toFloat() * 0.4f
                        var barAmp = (0.45f + 0.35f * bassHarmonic + 0.20f * trebleHarmonic).coerceIn(0.08f, 1.0f)

                        if (!isPlaying) {
                            barAmp *= 0.15f
                        } else if (isDeckA) {
                            if (isBlending) {
                                // HPF sweeps 30Hz -> 900Hz: lower bars get attenuated
                                val hpfCutoffNorm = (progress * 0.45f).coerceIn(0f, 0.45f)
                                if (norm < hpfCutoffNorm) {
                                    barAmp *= (norm / hpfCutoffNorm.coerceAtLeast(0.01f)).coerceIn(0.1f, 1f)
                                }
                                // Midpoint downbeat bass-swap: attenuate bass (norm < 0.25) by -18dB (0.125f)
                                if (norm < 0.25f && progress >= 0.50f) {
                                    barAmp *= 0.125f
                                }
                                // Overall volume attenuation as transition progresses
                                barAmp *= (1f - progress * 0.70f).coerceAtLeast(0.05f)
                            }
                        } else {
                            // Deck B
                            if (!isBlending) {
                                // Standby prebuffer: subtle pulse
                                barAmp *= 0.30f
                            } else {
                                // LPF opens 1200Hz -> 20000Hz over first 40%
                                val lpfOpenNorm = if (progress <= 0.40f) (0.25f + (progress / 0.40f) * 0.75f) else 1.0f
                                if (norm > lpfOpenNorm) {
                                    barAmp *= (1.0f - (norm - lpfOpenNorm) * 2f).coerceIn(0.05f, 1f)
                                }
                                // Midpoint downbeat bass-swap: duck bass by -18dB until 0.50, then snap to 0dB punch!
                                if (norm < 0.25f) {
                                    if (progress < 0.50f) {
                                        barAmp *= 0.125f
                                    } else {
                                        barAmp *= 1.25f
                                    }
                                }
                                barAmp *= (0.30f + progress * 0.70f).coerceIn(0.1f, 1.0f)
                            }
                        }

                        val barHeight = (barAmp * (h - 8.dp.toPx())).coerceAtLeast(3.dp.toPx())
                        val x = spacing + i * (barWidth + spacing)
                        val y = h - barHeight - 4.dp.toPx()

                        // Draw bar with gradient
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(secondaryColor, channelColor),
                                startY = y,
                                endY = h,
                            ),
                            topLeft = Offset(x, y),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                        )

                        // Build continuous wave curve
                        val peakX = x + barWidth / 2f
                        if (i == 0) {
                            wavePath.moveTo(peakX, y)
                        } else {
                            wavePath.lineTo(peakX, y)
                        }

                        // Build echo freeze envelope
                        if (echoPath != null) {
                            val echoY = y - 4.dp.toPx() * (1f - norm)
                            if (i == 0) echoPath.moveTo(peakX, echoY) else echoPath.lineTo(peakX, echoY)
                        }
                    }

                    // Stroke wave curve
                    drawPath(
                        path = wavePath,
                        color = secondaryColor.copy(alpha = 0.85f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        ),
                    )

                    // Schroeder Echo Freeze shimmer tail
                    if (echoPath != null) {
                        val echoAlpha = (0.55f * ((progress - 0.65f) / 0.35f)).coerceIn(0f, 0.60f)
                        drawPath(
                            path = echoPath,
                            color = Color(0xFFDDD6FE).copy(alpha = echoAlpha),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 3.5.dp.toPx(),
                                cap = StrokeCap.Round,
                            ),
                        )
                    }

                    // Draw kick cue marker on Deck B
                    if (!isDeckA && (cueMs ?: 0L) in 100L..15000L) {
                        val cueFraction = ((cueMs!!.toFloat()) / 15000f).coerceIn(0.05f, 0.95f)
                        val markerX = cueFraction * w
                        drawLine(
                            color = Color(0xFFFDE68A),
                            start = Offset(markerX, 0f),
                            end = Offset(markerX, h),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            // DSP Telemetry Badges Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isDeckA) {
                    val hpfHz = if (isBlending) {
                        (30.0 * Math.pow(30.0, progress.toDouble())).roundToInt()
                    } else 30
                    Text(
                        text = textContext.getString(R.string.player_hpf_value_hz_q_1_35, (hpfHz).toString()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (isBlending && progress >= 0.50f) textContext.getString(R.string.player_bass_18db_cut) else textContext.getString(R.string.player_bass_0db_unity),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBlending && progress >= 0.50f) Color(0xFFF87171) else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isBlending && progress >= 0.50f) FontWeight.Bold else FontWeight.Normal,
                    )
                    Text(
                        text = if (isBlending && progress >= 0.65f) textContext.getString(R.string.player_tail_55_freeze) else textContext.getString(R.string.player_tail_dry),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBlending && progress >= 0.65f) Color(0xFFC084FC) else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isBlending && progress >= 0.65f) FontWeight.Bold else FontWeight.Normal,
                    )
                } else {
                    val lpfHz = if (isBlending) {
                        if (progress <= 0.40f) {
                            (1200.0 * Math.pow(20000.0 / 1200.0, (progress / 0.40).toDouble())).roundToInt()
                        } else 20000
                    } else 20000
                    Text(
                        text = if (isBlending && progress <= 0.40f) textContext.getString(R.string.player_lpf_value_hz, (lpfHz).toString()) else textContext.getString(R.string.player_lpf_20khz_open),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (isBlending) (if (progress < 0.50f) textContext.getString(R.string.player_bass_18db_duck) else textContext.getString(R.string.player_bass_0db_punch)) else textContext.getString(R.string.player_bass_ducked),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBlending && progress >= 0.50f) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isBlending && progress >= 0.50f) FontWeight.Bold else FontWeight.Normal,
                    )
                    Text(
                        text = if ((cueMs ?: 0L) > 0L) textContext.getString(R.string.player_cue_value_ms, (cueMs).toString()) else textContext.getString(R.string.player_cue_beat_1),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFDE68A),
                    )
                }
            }
        }
    }
}

/**
 * SimpMusic's YouTube Music like button: a check when the song is liked on the
 * connected account, a plus when it is not, and nothing at all when there is
 * no account (or no YouTube id) — [liked] is null then. It toggles ONLY the
 * YouTube Music like; the heart beside it is the local Liked Songs.
 */
@Composable
internal fun YouTubeLikeButton(liked: Boolean?, onClick: () -> Unit, size: androidx.compose.ui.unit.Dp) {
    val textContext = LocalContext.current

    if (liked == null) return
    val playerForeground = LocalPlayerForeground.current
    val solidContainer = LocalPlayerButtonContainer.current
    val solidContent = LocalPlayerButtonContent.current
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    LiquidGlassSurface(
        glassModifier = Modifier.liquidGlassChrome(CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.PlayerControls, interactionSource = interaction),
        onClick = onClick,
        interactionSource = interaction,
        shape = CircleShape,
        color = liquidGlassContainerColor(solidContainer ?: playerForeground.copy(alpha = 0.14f)),
        contentColor = (solidContent ?: playerForeground).copy(alpha = if (liked) 1f else 0.85f),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.size(size),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                if (liked) androidx.compose.material.icons.Icons.Rounded.CheckCircle
                else androidx.compose.material.icons.Icons.Rounded.AddCircleOutline,
                contentDescription = if (liked) textContext.getString(R.string.player_remove_from_youtube_liked) else textContext.getString(R.string.player_add_to_youtube_liked),
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}
