@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.player

import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.common.ExplicitTitle
import com.lastwave.app.ui.common.explicitTitleWidth
import com.lastwave.app.ui.skin.SkinCornerShape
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
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.lastwave.app.ui.theme.ThemedFilledTonalIconButton as FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CoroutineStart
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
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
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
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign

internal enum class MiniPlayerDragAxis {
    HORIZONTAL,
    VERTICAL,
}

internal enum class MiniPlayerSwipeAction {
    NONE,
    DISMISS,
    EXPAND,
    NEXT,
    PREVIOUS,
}

internal data class MiniPlayerSwipeThresholds(
    val dismissDistancePx: Float,
    val dismissFlingDistancePx: Float,
    val dismissFlingVelocityPxPerSec: Float,
    val cancelReverseVelocityPxPerSec: Float,
    val actionDistancePx: Float,
)

internal fun miniPlayerSwipeThresholds(density: androidx.compose.ui.unit.Density): MiniPlayerSwipeThresholds =
    with(density) {
        MiniPlayerSwipeThresholds(
            // Near the bottom inset there is limited room below the bar before hitting
            // system navigation, so downward dismiss needs a shorter distance than expand.
            dismissDistancePx = 24.dp.toPx(),
            dismissFlingDistancePx = 14.dp.toPx(),
            dismissFlingVelocityPxPerSec = 360.dp.toPx(),
            cancelReverseVelocityPxPerSec = 240.dp.toPx(),
            actionDistancePx = 72.dp.toPx(),
        )
    }

internal fun miniPlayerDragAxis(dx: Float, dy: Float): MiniPlayerDragAxis =
    if (abs(dy) >= abs(dx)) MiniPlayerDragAxis.VERTICAL else MiniPlayerDragAxis.HORIZONTAL

internal fun resolveMiniPlayerSwipe(
    axis: MiniPlayerDragAxis?,
    dragX: Float,
    dragY: Float,
    velocityY: Float,
    thresholds: MiniPlayerSwipeThresholds,
): MiniPlayerSwipeAction = when (axis) {
    MiniPlayerDragAxis.VERTICAL -> when {
        // Require either a deliberate downward pull (without an upward cancel flick)
        // or a crisp downward flick past the minimum fling distance.
        dragY > thresholds.dismissDistancePx &&
            velocityY > -thresholds.cancelReverseVelocityPxPerSec -> MiniPlayerSwipeAction.DISMISS
        dragY >= thresholds.dismissFlingDistancePx &&
            velocityY >= thresholds.dismissFlingVelocityPxPerSec -> MiniPlayerSwipeAction.DISMISS
        dragY < -thresholds.actionDistancePx -> MiniPlayerSwipeAction.EXPAND
        else -> MiniPlayerSwipeAction.NONE
    }
    MiniPlayerDragAxis.HORIZONTAL -> when {
        dragX < -thresholds.actionDistancePx -> MiniPlayerSwipeAction.NEXT
        dragX > thresholds.actionDistancePx -> MiniPlayerSwipeAction.PREVIOUS
        else -> MiniPlayerSwipeAction.NONE
    }
    null -> MiniPlayerSwipeAction.NONE
}


@Composable
internal fun AnimatedPlayPauseIcon(isPlaying: Boolean, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = isPlaying,
        transitionSpec = {
            (fadeIn(tween(220)) +
                scaleIn(spring(dampingRatio = 0.55f, stiffness = 420f), initialScale = 0.55f)) togetherWith
                (fadeOut(tween(150)) +
                    scaleOut(tween(150), targetScale = 0.55f))
        },
        label = "playPauseIcon",
        modifier = modifier,
    ) { playing ->
        val spin = remember(playing) { androidx.compose.animation.core.Animatable(if (playing) -22f else 22f) }
        androidx.compose.runtime.LaunchedEffect(playing) {
            spin.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 460f))
        }
        Icon(
            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = stringResource(com.lastwave.app.R.string.player_play_pause_cd),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = spin.value },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MiniPlayer(
    state: PlaybackChromeState,
    progressState: StateFlow<PlaybackProgressState>,
    onExpand: () -> Unit,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
    edgeToEdge: Boolean,
    timelineEnabled: Boolean = false,
    backdrop: Backdrop? = LocalLiquidGlassBackdrop.current,
    /** Root bounds of the visible card (after padding), for the open/close morph. */
    onCardBounds: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
    /** Optional continuous upward-drag tracking hooks (used when Liquid Glass is enabled). */
    onExpandDragStart: (() -> Unit)? = null,
    onExpandDragDelta: ((dyPx: Float) -> Float)? = null,
    onExpandDragEnd: ((velocityYPx: Float, completed: Boolean) -> Unit)? = null,
    /** 0 = full card, 1 = slim card docked beside the collapsed nav pill. Read in layout/draw only. */
    compactProgress: () -> Float = { 0f },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val track = state.current ?: return
    val windowActive = rememberPlayerWindowActive()
    // Haptics for every mini-player control and swipe gesture.
    val miniHaptic = LocalHapticFeedback.current
    val rawOnToggle by rememberUpdatedState(onToggle)
    val rawOnNext by rememberUpdatedState(onNext)
    val rawOnPrevious by rememberUpdatedState(onPrevious)
    val rawOnExpand by rememberUpdatedState(onExpand)
    val rawOnClose by rememberUpdatedState(onClose)
    @Suppress("NAME_SHADOWING")
    val onToggle: () -> Unit = remember(miniHaptic) {
        { miniHaptic.performHapticFeedback(HapticFeedbackType.ContextClick); rawOnToggle() }
    }
    @Suppress("NAME_SHADOWING")
    val onNext: () -> Unit = remember(miniHaptic) {
        { miniHaptic.performHapticFeedback(HapticFeedbackType.ContextClick); rawOnNext() }
    }
    @Suppress("NAME_SHADOWING")
    val onPrevious: () -> Unit = remember(miniHaptic) {
        { miniHaptic.performHapticFeedback(HapticFeedbackType.ContextClick); rawOnPrevious() }
    }
    @Suppress("NAME_SHADOWING")
    val onExpand: () -> Unit = remember(miniHaptic) {
        { miniHaptic.performHapticFeedback(HapticFeedbackType.ContextClick); rawOnExpand() }
    }
    @Suppress("NAME_SHADOWING")
    val onClose: () -> Unit = remember(miniHaptic) {
        { miniHaptic.performHapticFeedback(HapticFeedbackType.GestureEnd); rawOnClose() }
    }
    val latestOnExpand by rememberUpdatedState(onExpand)
    val latestOnExpandDragStart by rememberUpdatedState(onExpandDragStart)
    val latestOnExpandDragDelta by rememberUpdatedState(onExpandDragDelta)
    val latestOnExpandDragEnd by rememberUpdatedState(onExpandDragEnd)
    val latestOnPrevious by rememberUpdatedState(onPrevious)
    val latestOnNext by rememberUpdatedState(onNext)
    val latestOnClose by rememberUpdatedState(onClose)
    // MiniPlayer: single glass card sampling sibling feed content.
    // Luminance loop (5x5 avg, 0.3..0.8, tween 500, 1s).
    val liquidGlass = LocalLiquidGlass.current
    val skin = com.lastwave.app.ui.skin.LocalSkin.current
    val skinMini = skin?.mini
    val ios = LocalIosTheme.current && skinMini == null
    val isGlass = skinMini == null && liquidGlass && isLiquidGlassBackdropSupported() && backdrop != null
    val luminance = 0.5f // Fixed luminance to avoid heavy GPU readback which causes stuttering
    val barInteraction = remember { MutableInteractionSource() }
    // Drag offsets live in Animatables read only in the graphicsLayer below, so a drag
    // moves the card without recomposing the whole mini player on every pointer event.
    val dragScope = rememberCoroutineScope()
    val dragX = remember(track.videoId, track.title) { Animatable(0f) }
    val dragY = remember(track.videoId, track.title) { Animatable(0f) }
    fun settleDrag() {
        dragScope.launch { dragX.animateTo(0f, ExpressiveMotion.spatialDefault()) }
        dragScope.launch { dragY.animateTo(0f, ExpressiveMotion.spatialDefault()) }
    }
    val density = LocalDensity.current
    val swipeThresholds = remember(density) { miniPlayerSwipeThresholds(density) }
    val isTablet = isTabletOrWideScreen()
    val shape = SkinCornerShape(100)
    val positionedModifier = modifier
        .windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
        )
        .padding(horizontal = (skinMini?.margin ?: 14f).dp)
        .padding(bottom = if (isTablet && edgeToEdge) 14.dp else bottomPadding)
        .widthIn(max = 680.dp)
        .fillMaxWidth()
    val boxCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    Box(
        modifier = positionedModifier
            .onGloballyPositioned { coords ->
                boxCoords[0] = coords
                if (onCardBounds != null) {
                    onCardBounds(coords.boundsInRoot())
                }
            }
            .pointerInput(track.videoId, track.title, swipeThresholds) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val velocityTracker = VelocityTracker()
                    val rootVelocityTracker = VelocityTracker()
                    velocityTracker.addPointerInputChange(down)
                    var lastRootY = boxCoords[0]?.takeIf { it.isAttached }?.localToRoot(down.position)?.y
                    if (lastRootY != null) {
                        rootVelocityTracker.addPosition(down.uptimeMillis, Offset(0f, lastRootY))
                    }
                    val touchSlop = viewConfiguration.touchSlop
                    var totalDx = 0f
                    var totalDy = 0f
                    var lockedAxis: MiniPlayerDragAxis? = null
                    var isExpandDragging = false
                    var currentX = 0f
                    var currentY = 0f
                    var completed = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            if (!change.pressed) {
                                val releaseRootY = boxCoords[0]?.takeIf { it.isAttached }?.localToRoot(change.position)?.y
                                if (releaseRootY != null) {
                                    rootVelocityTracker.addPosition(change.uptimeMillis, Offset(0f, releaseRootY))
                                }
                                completed = true
                                break
                            }
                            velocityTracker.addPointerInputChange(change)
                            val delta = change.positionChange()
                            val curRootY = boxCoords[0]?.takeIf { it.isAttached }?.localToRoot(change.position)?.y
                            val rootDeltaY = if (curRootY != null && lastRootY != null) {
                                curRootY - lastRootY
                            } else {
                                delta.y
                            }
                            if (curRootY != null) {
                                lastRootY = curRootY
                                rootVelocityTracker.addPosition(change.uptimeMillis, Offset(0f, curRootY))
                            }
                            if (lockedAxis == null) {
                                totalDx += delta.x
                                totalDy += delta.y
                                if (hypot(totalDx, totalDy) >= touchSlop) {
                                    val axis = miniPlayerDragAxis(totalDx, totalDy)
                                    lockedAxis = axis
                                    when (axis) {
                                        MiniPlayerDragAxis.VERTICAL -> {
                                            val expandDelta = latestOnExpandDragDelta
                                            if (totalDy < 0f && expandDelta != null) {
                                                // Continuous finger-tracking expansion in root coordinates so
                                                // the rising card's own translation never feeds back into delta.
                                                isExpandDragging = true
                                                latestOnExpandDragStart?.invoke()
                                                val startDy = totalDy - sign(totalDy) * minOf(abs(totalDy), touchSlop)
                                                expandDelta(startDy)
                                            } else {
                                                currentY = totalDy - sign(totalDy) * minOf(abs(totalDy), touchSlop)
                                                dragScope.launch(start = CoroutineStart.UNDISPATCHED) { dragY.snapTo(currentY) }
                                            }
                                        }
                                        MiniPlayerDragAxis.HORIZONTAL -> {
                                            currentX = totalDx - sign(totalDx) * minOf(abs(totalDx), touchSlop)
                                            dragScope.launch(start = CoroutineStart.UNDISPATCHED) { dragX.snapTo(currentX) }
                                        }
                                    }
                                    change.consume()
                                }
                            } else {
                                change.consume()
                                when (lockedAxis) {
                                    MiniPlayerDragAxis.VERTICAL -> {
                                        if (isExpandDragging) {
                                            latestOnExpandDragDelta?.invoke(rootDeltaY)
                                        } else {
                                            currentY += delta.y
                                            dragScope.launch(start = CoroutineStart.UNDISPATCHED) { dragY.snapTo(currentY) }
                                        }
                                    }
                                    MiniPlayerDragAxis.HORIZONTAL -> {
                                        currentX += delta.x
                                        dragScope.launch(start = CoroutineStart.UNDISPATCHED) { dragX.snapTo(currentX) }
                                    }
                                }
                            }
                        }
                    } finally {
                        if (isExpandDragging) {
                            val rootVelY = if (completed) rootVelocityTracker.calculateVelocity().y else 0f
                            latestOnExpandDragEnd?.invoke(rootVelY, completed)
                        } else {
                            if (completed && lockedAxis != null) {
                                val velocity = velocityTracker.calculateVelocity()
                                when (
                                    resolveMiniPlayerSwipe(
                                        axis = lockedAxis,
                                        dragX = currentX,
                                        dragY = currentY,
                                        velocityY = velocity.y,
                                        thresholds = swipeThresholds,
                                    )
                                ) {
                                    MiniPlayerSwipeAction.DISMISS -> latestOnClose()
                                    MiniPlayerSwipeAction.EXPAND -> latestOnExpand()
                                    MiniPlayerSwipeAction.NEXT -> latestOnNext()
                                    MiniPlayerSwipeAction.PREVIOUS -> latestOnPrevious()
                                    MiniPlayerSwipeAction.NONE -> Unit
                                }
                            }
                            if (lockedAxis != null) {
                                settleDrag()
                            }
                        }
                    }
                }
            }
            .graphicsLayer {
                translationX = dragX.value
                translationY = dragY.value.coerceAtLeast(0f)
                val xProgress = abs(dragX.value) / (swipeThresholds.actionDistancePx * 4f)
                val yProgress = dragY.value.coerceAtLeast(0f) / (swipeThresholds.dismissDistancePx * 4f)
                alpha = (1f - xProgress - yProgress).coerceIn(0.55f, 1f)
            },
        contentAlignment = Alignment.Center,
    ) {
        if (skin != null && skinMini != null) {
            com.lastwave.app.ui.skin.SkinMiniPlayer(
                skin = skin,
                spec = skinMini,
                track = track,
                state = state,
                progressState = progressState,
                onToggle = onToggle,
                onPrevious = onPrevious,
                onNext = onNext,
                onExpand = onExpand,
                backdrop = backdrop,
                compactProgress = compactProgress,
                modifier = Modifier
                    .fillMaxWidth()
                    .collapseHeight(skinMini.height.dp, minOf(skinMini.height, 56f).dp, compactProgress)
                    .clickable(interactionSource = barInteraction, indication = null, onClick = onExpand),
            )
        } else if (isGlass || ios) {
            Surface(
                shape = shape,
                color = if (isGlass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 0.dp,
                shadowElevation = if (isGlass) 0.dp else 10.dp,
                modifier = Modifier.fillMaxWidth().then(
                    if (isGlass && backdrop != null) {
                        Modifier.liquidGlass(backdrop, luminance, shape)
                    } else Modifier
                )
                .clickable(interactionSource = barInteraction, indication = null, onClick = onExpand),
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp)
                            .collapseVerticalPadding(if (ios) 4.dp else 6.dp, 2.5.dp, compactProgress),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.collapseSquare(if (ios) 54.dp else 56.dp, 40.dp, compactProgress)) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                tonalElevation = 2.dp,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                PlayerArtwork(
                                    track = track,
                                    modifier = Modifier.fillMaxSize(),
                                    corner = 0.dp,
                                )
                            }
                        }
                        val miniTitleColor = if (ios) MaterialTheme.colorScheme.onSurface else if (LocalIsDarkTheme.current) Color.White else Color.Black
                        val miniArtistColor = if (ios) miniTitleColor.copy(alpha = 0.72f) else if (LocalIsDarkTheme.current) Color.White.copy(alpha = 0.7f)
                            else Color.Black.copy(alpha = 0.7f)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            ExplicitTitle(track.isExplicit, tagColor = miniArtistColor) {
                                Text(
                                    track.title,
                                    style = if (ios) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                                    fontWeight = if (ios) FontWeight.SemiBold else FontWeight.Bold,
                                    color = miniTitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.explicitTitleWidth(track.isExplicit).playingMarquee(state.isPlaying && windowActive),
                                )
                            }
                            Text(
                                track.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = miniArtistColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().playingMarquee(state.isPlaying && windowActive),
                            )
                        }
                        // Inner controls sit plain on the glass card (no nested glass).
                        Surface(
                            onClick = onToggle,
                            shape = CircleShape,
                            color = if (ios) Color.Transparent else MaterialTheme.colorScheme.primary,
                            contentColor = if (ios) miniTitleColor else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(if (ios) 48.dp else 46.dp).collapseScale(0.85f, compactProgress),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (state.isBuffering) {
                                    ExpressiveInlineLoadingIndicator(
                                        size = 24.dp,
                                        color = androidx.compose.material3.LocalContentColor.current,
                                        strokeWidth = 2.5.dp,
                                    )
                                } else {
                                    AnimatedPlayPauseIcon(state.isPlaying, Modifier.size(if (ios) 24.dp else 27.dp))
                                }
                            }
                        }
                        FilledTonalIconButton(
                            onClick = onNext,
                            enabled = state.queueSize > 1,
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (ios) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = if (ios) miniTitleColor else MaterialTheme.colorScheme.onSecondaryContainer,
                                disabledContainerColor = if (ios) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            ),
                            modifier = Modifier
                                .padding(start = if (ios) 0.dp else 8.dp)
                                .size(if (ios) 48.dp else 46.dp)
                                .collapseScale(0.85f, compactProgress),
                        ) {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                modifier = Modifier.size(if (ios) 29.dp else 24.dp),
                            )
                        }
                    }
                    if (!ios || !timelineEnabled) MiniPlayerProgress(progressState)
                }
            }
            if (ios && timelineEnabled) {
                MiniPlayerTimeline(
                    progressState = progressState,
                    trackKey = track.videoId ?: track.internalTrackId ?: "${track.title}:${track.artist}",
                    fallbackDurationMs = track.durationMs ?: 0L,
                    isPlaying = state.isPlaying && !state.isBuffering,
                    modifier = Modifier.matchParentSize(),
                )
            }
        } else {
            // Material 3 (non-Liquid Glass) Mini-Player
            val timelineTrackKey = track.videoId ?: track.internalTrackId ?: "${track.title}:${track.artist}"
            val m3ArtworkScale = animateFloatAsState(
                targetValue = if (state.isPlaying) 1f else 0.92f,
                animationSpec = ExpressiveMotion.spatialDefault(),
                label = "m3MiniArtworkScale",
            )
            val m3PlayPauseCornerPercent by animateIntAsState(
                targetValue = if (state.isPlaying) 32 else 50,
                animationSpec = ExpressiveMotion.spatialDefault(),
                label = "m3MiniPlayPauseCorner",
            )

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                tonalElevation = 0.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .collapseHeight(68.dp, 56.dp, compactProgress)
                    .clickable(interactionSource = barInteraction, indication = null, onClick = onExpand),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Keep the classic non-glass pill compact; the larger 80dp
                    // variant made the restored Material You tray feel oversized.
                    Box(
                        modifier = Modifier
                            .collapseSquare(54.dp, 40.dp, compactProgress)
                            .graphicsLayer {
                                scaleX = m3ArtworkScale.value
                                scaleY = scaleX
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlayerArtwork(
                            track = track,
                            modifier = Modifier.fillMaxSize(),
                            corner = 0.dp,
                        )
                    }

                    // Typography Hierarchy: 15.sp bold title (-0.2.sp letterSpacing) + 13.sp medium artist + 1.dp space
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        ExplicitTitle(track.isExplicit, tagColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                            Text(
                                text = track.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.explicitTitleWidth(track.isExplicit).playingMarquee(state.isPlaying && windowActive),
                            )
                        }
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = track.artist,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().playingMarquee(state.isPlaying && windowActive),
                        )
                    }

                    // Solid vibrant play/pause button matching the theme primary color
                    Box(
                        modifier = Modifier.size(42.dp).collapseScale(0.9f, compactProgress),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            onClick = onToggle,
                            shape = SkinCornerShape(percent = m3PlayPauseCornerPercent),
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (state.isBuffering) {
                                    ExpressiveInlineLoadingIndicator(
                                        size = 20.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    AnimatedPlayPauseIcon(state.isPlaying, Modifier.size(24.dp))
                                }
                            }
                        }
                    }

                    // Material You Expressive Next button with morphing shapes and rounded SkipNext icon
                    FilledTonalIconButton(
                        onClick = onNext,
                        enabled = state.queueSize > 1,
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            disabledContainerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.38f),
                        ),
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(42.dp)
                            .collapseScale(0.9f, compactProgress),
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
            if (timelineEnabled) {
                MiniPlayerTimeline(
                    progressState = progressState,
                    trackKey = timelineTrackKey,
                    fallbackDurationMs = track.durationMs ?: 0L,
                    isPlaying = state.isPlaying && !state.isBuffering,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
    }
}

@Composable
internal fun MiniPlayerProgress(progressState: StateFlow<PlaybackProgressState>) {
    val ios = LocalIosTheme.current
    val progressFractionState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(progressState) {
        // Each update re-renders every glass blur on screen (~30 ms of GPU), so normal
        // playback moves the line once a second; seeks and track changes still jump at once.
        var lastStepMs = 0L
        progressState.collect { s ->
            val p = if (s.durationMs > 0) s.positionMs.toFloat() / s.durationMs else 0f
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastStepMs >= 1_000L || abs(p - progressFractionState.floatValue) > 0.02f) {
                progressFractionState.floatValue = p
                lastStepMs = now
            }
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = if (ios) 30.dp else 16.dp)
            .height(if (ios) 2.dp else 3.dp)
            .clip(CircleShape)
            .background(if (ios) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant),
    ) {
        // Scale an already measured layer instead of changing its width and
        // forcing the mini-player through measure/layout on every ticker tick.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = progressFractionState.floatValue.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(if (ios) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f) else MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
fun PlayingWaveBars(
    modifier: Modifier = Modifier,
    waveColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    shape: Shape = CircleShape,
) {
    val active = com.lastwave.app.ui.common.LocalAmbientAnimationsActive.current &&
        rememberPlayerWindowActive()
    val first: androidx.compose.runtime.State<Float>
    val second: androidx.compose.runtime.State<Float>
    val third: androidx.compose.runtime.State<Float>
    if (active) {
        val transition = rememberInfiniteTransition(label = "miniArtworkWave")
        first = transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "miniWaveFirst",
        )
        second = transition.animateFloat(
            initialValue = 0.95f,
            targetValue = 0.30f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 640, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "miniWaveSecond",
        )
        third = transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 530, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "miniWaveThird",
        )
    } else {
        first = remember { mutableFloatStateOf(0.25f) }
        second = remember { mutableFloatStateOf(0.95f) }
        third = remember { mutableFloatStateOf(0.35f) }
    }

    val content: @Composable () -> Unit = {
        // Fixed small badge content so it can never expand to fill the cover.
        // Outer Box is 26x22 (16+5+5, 12+5+5) â€” always tiny, bottom-end aligned by caller.
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .padding(horizontal = 5.dp, vertical = 5.dp)
                .size(16.dp, 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Canvas(
                Modifier.fillMaxSize(),
            ) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val barCount = 3
            val barWidth = (size.width / 5.2f).coerceAtLeast(1.5f)
            val barGap = barWidth * 0.9f
            val totalContentWidth = barCount * barWidth + (barCount - 1) * barGap
            val startX = ((size.width - totalContentWidth) / 2f).coerceAtLeast(0f)

            repeat(barCount) { index ->
                val fraction = when (index) {
                    0 -> first.value
                    1 -> second.value
                    else -> third.value
                }
                val barHeight = (size.height * fraction).coerceIn(minOf(barWidth, size.height), size.height)
                drawRoundRect(
                    color = waveColor,
                    topLeft = androidx.compose.ui.geometry.Offset(
                        x = startX + index * (barWidth + barGap),
                        y = size.height - barHeight,
                    ),
                    size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f, barWidth / 2f),
                )
            }
            }
        }
    }

    if (containerColor == Color.Transparent) {
        Box(
            modifier = modifier.defaultMinSize(minWidth = 24.dp, minHeight = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            modifier = modifier.defaultMinSize(minWidth = 26.dp, minHeight = 22.dp),
        ) {
            content()
        }
    }
}
