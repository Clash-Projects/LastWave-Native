@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.player

import com.lastwave.app.ui.common.destinationBlur
import com.lastwave.app.data.skin.SkinPart
import com.lastwave.app.ui.theme.SkinPartTheme
import com.lastwave.app.data.local.SeekbarStyle
import com.lastwave.app.ui.support.SupportPromptHost
import com.lastwave.app.ui.player.automix.rememberAutoMixWaveforms
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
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
import com.lastwave.app.ui.common.PredictiveBackStyle
import com.lastwave.app.playback.haptics.MusicHapticsConfig
import com.lastwave.app.playback.haptics.MusicHapticsEngineMode
import com.lastwave.app.playback.haptics.MusicHapticsIntensity
import com.lastwave.app.playback.haptics.MusicHapticsMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.animation.core.spring
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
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
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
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
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import com.lastwave.app.playback.hasActiveSleepTimer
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
import com.lastwave.app.playback.resolve.MetadataLog
import com.lastwave.app.ui.common.ArtworkImage
import com.lastwave.app.ui.common.ArtworkViewModel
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
import com.lastwave.app.ui.theme.LocalLiquidTabsNavBar
import com.lastwave.app.ui.theme.LocalMd3NavBar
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.IntBuffer
import kotlin.time.Duration.Companion.seconds
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

enum class FullPlayerTab {
    NOW_PLAYING,
    LYRICS,
    QUEUE
}

internal val LocalPlayerOpen = compositionLocalOf { false }
val LocalMusicPlayer = staticCompositionLocalOf<MusicPlayer> {
    error("MusicPlayer is only available inside PlayerHost")
}

val LocalAddToPlaylist = staticCompositionLocalOf<(PlayableTrack) -> Unit> {
    error("Add-to-playlist is only available inside PlayerHost")
}

/** The queue's swipe-to-add needs the view model's playlist state; null outside PlayerHost. */
val LocalPlayerViewModel = staticCompositionLocalOf<PlayerViewModel?> { null }

/**
 * Extra list-end clearance needed while the collapsed player overlays a
 * screen. The Material 3 bar is about 86dp tall; 88dp clears it without
 * leaving a large empty band at the end of short lists.
 */
// Dynamic, not static: these follow the route and the player sheet, and a static change
// recomposed every screen under PlayerHost on each push, pop and player open.
val LocalMiniPlayerScrollClearance = compositionLocalOf { 0.dp }
val LocalMiniPlayerSnackbarClearance = compositionLocalOf { 0.dp }


val LocalBottomNavSlot = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<BottomNavigationContent>> {
    error("LocalBottomNavSlot not provided")
}

/** Lets a screen hide the mini player and bottom dock while it owns the bottom edge (e.g. keyboard search). */
val LocalBottomChromeHidden = staticCompositionLocalOf<MutableState<Boolean>> { mutableStateOf(false) }

/** App-wide collapsed + maximized player layered over every navigation route. */
@Composable
fun PlayerHost(
    viewModel: PlayerViewModel = hiltViewModel(),
    hasBottomNavigation: Boolean = false,
    material3NavigationEnabled: Boolean = false,
    hideMiniPlayer: Boolean = false,
    /**
     * A screen built around a WebView (Spotify / YouTube sign-in). The mini player is
     * hidden and the liquid-glass backdrop stops capturing the page: re-recording a
     * WebView into an offscreen layer every frame (the mini player animates while
     * music plays) makes the page stutter and jitter on some GPUs/ROMs.
     */
    webContentScreen: Boolean = false,
    content: @Composable () -> Unit,
) {
    @Suppress("NAME_SHADOWING")
    val hideMiniPlayer = hideMiniPlayer || webContentScreen
    val state by viewModel.chromeState.collectAsStateWithLifecycle()
    val autoMixView = state.deckBlendTelemetry.view
    if (autoMixView != null) {
        // Prepare cue windows while the mini player is shown, before the popup can be tapped.
        val autoMixQueue = remember(autoMixView.outgoing, autoMixView.incoming, autoMixView.cueOutMs) {
            viewModel.player.state.value.queue
        }
        rememberAutoMixWaveforms(autoMixView, viewModel.player, autoMixQueue)
    }
    val playbackState by viewModel.player.stateWithoutProgress.collectAsStateWithLifecycle()
    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    com.lastwave.app.ui.skin.SkinSoundOnChange(
        expanded,
        if (expanded) com.lastwave.app.data.skin.SkinSound.OPEN else com.lastwave.app.data.skin.SkinSound.CLOSE,
    )
    var currentTab by rememberSaveable { mutableStateOf(FullPlayerTab.NOW_PLAYING) }
    // Lyrics shown inline on Now Playing. Kept beside currentTab, not as a tab,
    // so the regular lyrics tab returns to it on back.
    var playerLyrics by rememberSaveable { mutableStateOf(false) }
    // Only line-synced lyrics need the 60 ms playhead; on Now Playing each
    // tick redrew the whole full player to move the seek bar under a pixel.
    val lyricsOpen = expanded &&
        (currentTab == FullPlayerTab.LYRICS || (currentTab == FullPlayerTab.NOW_PLAYING && playerLyrics))
    DisposableEffect(lyricsOpen) {
        com.lastwave.app.playback.PlaybackUiDemand.needsHighFrequency = lyricsOpen
        onDispose { com.lastwave.app.playback.PlaybackUiDemand.needsHighFrequency = false }
    }
    var playlistTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val keepLyricsAwake = lyricsOpen && settings.keepLyricsScreenAwake
    val currentView = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(keepLyricsAwake) {
        if (keepLyricsAwake) {
            currentView.keepScreenOn = true
        }
        onDispose {
            if (keepLyricsAwake) {
                currentView.keepScreenOn = false
            }
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val expandPlayer = remember(focusManager, keyboardController) {
        {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            expanded = true
        }
    }
    val requestAddToPlaylist = remember(viewModel) {
        { track: PlayableTrack ->
            viewModel.prepareCustomPlaylists()
            playlistTrack = track
        }
    }
    val syncedVideoVm: SyncedVideoViewModel = hiltViewModel()
    LaunchedEffect(viewModel, syncedVideoVm) {
        viewModel.fullPlayerState
            .distinctUntilChangedBy { Triple(it.currentIndex, it.current, it.currentQueueEntryId) }
            .collect { syncedVideoVm.onTrackChanged(it) }
    }
    LaunchedEffect(viewModel, syncedVideoVm, expandPlayer) {
        viewModel.player.explicitPlays.collect { requested ->
            val snapshot = viewModel.player.state.value
            val current = snapshot.current ?: return@collect
            if (current.videoEntry() != requested.videoEntry()) return@collect
            syncedVideoVm.onTrackChanged(snapshot, explicitPlay = true)
            if (current.startInVideoMode) {
                currentTab = FullPlayerTab.NOW_PLAYING
                playerLyrics = false
                expandPlayer()
            }
        }
    }
    val trackKey = state.current?.let { it.videoId ?: "${it.artist}|${it.title}" }
    LaunchedEffect(trackKey) {
        if (trackKey == null) {
            expanded = false
            currentTab = FullPlayerTab.NOW_PLAYING
        }
    }
    LaunchedEffect(expanded) {
        if (expanded) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        } else {
            currentTab = FullPlayerTab.NOW_PLAYING
            playerLyrics = false
        }
    }
    LaunchedEffect(Unit) {
        viewModel.navEvents.collect {
            expanded = false
            currentTab = FullPlayerTab.NOW_PLAYING
        }
    }
    LaunchedEffect(Unit) {
        viewModel.genreExplorer.pendingGenre.collect { genre ->
            if (genre != null) {
                expanded = false
                currentTab = FullPlayerTab.NOW_PLAYING
            }
        }
    }
    LaunchedEffect(Unit) {
        com.lastwave.app.widget.wave.WaveWidgetNavigation.requests.collect { requestId ->
            if (requestId <= 0L) return@collect
            val hasTrack = viewModel.player.state.value.current != null ||
                withTimeoutOrNull(2_000L) {
                    viewModel.player.state.first { it.current != null }
                    true
                } == true
            if (hasTrack && com.lastwave.app.widget.wave.WaveWidgetNavigation.consume(requestId)) {
                currentTab = FullPlayerTab.NOW_PLAYING
                expandPlayer()
            }
        }
    }
    // A skin that draws the mini player needs the bar it is drawn on.
    val buttonPlayer = settings.buttonNowPlayingEnabled && com.lastwave.app.ui.skin.LocalSkin.current?.mini == null
    // A screen can ask the chrome to step aside while it owns the bottom edge (e.g. keyboard search).
    val bottomChromeHidden = remember { mutableStateOf(false) }
    val miniPlayerInUse = state.current != null && !buttonPlayer && !hideMiniPlayer && !bottomChromeHidden.value
    val miniPlayerVisible = miniPlayerInUse && !expanded

    // Sibling pattern: ONE backdrop capturing feed content,
    // consumed by the sibling MiniPlayer. Unconditional remember keeps composition stable.
    val miniBackdropColor = MaterialTheme.colorScheme.background
    val miniBackdrop = rememberLayerBackdrop {
        drawRect(miniBackdropColor)
        drawContent()
    }
    val miniGlass = LocalLiquidGlass.current && isLiquidGlassBackdropSupported() && !webContentScreen

    // Player presentation (open / close): driven by sheet expansion progress (0..1).
    // The player slides smoothly from the bottom over the content like a native
    // sheet with spring physics (matching PixelMusic), while the page behind
    // receives a clean dimming scrim without blur or zoom distortions.
    val playerOpen = expanded && state.current != null
    val playerExpansion = remember { Animatable(if (playerOpen) 1f else 0f) }
    val expansionTarget = if (playerOpen) 1f else 0f
    var isPlayerDragging by remember { mutableStateOf(false) }
    var isSheetDismissDragging by remember { mutableStateOf(false) }
    var isSheetExpandDragging by remember { mutableStateOf(false) }
    var hostHeightPx by remember { mutableFloatStateOf(0f) }
    val pendingReleaseVelocity = remember { floatArrayOf(0f) }
    val dragScope = rememberCoroutineScope()
    val dismissFlingThresholdPx = with(LocalDensity.current) { 650.dp.toPx() }
    val expandFlingThresholdPx = with(LocalDensity.current) { 250.dp.toPx() }
    val onExpandDragStart = remember {
        {
            isSheetExpandDragging = true
        }
    }
    val onExpandDragDelta = remember {
        { dyPx: Float ->
            val height = hostHeightPx.coerceAtLeast(1f)
            val next = (playerExpansion.value - dyPx / height).coerceIn(0f, 1f)
            dragScope.launch(start = CoroutineStart.UNDISPATCHED) {
                playerExpansion.snapTo(next)
            }
            next
        }
    }
    val onExpandDragEnd = remember(expandFlingThresholdPx, focusManager, keyboardController) {
        { velocityYPx: Float, completed: Boolean ->
            val current = playerExpansion.value
            val shouldExpand = completed && (
                velocityYPx < -expandFlingThresholdPx ||
                    (velocityYPx <= expandFlingThresholdPx && current >= 0.40f)
                )
            val height = hostHeightPx.coerceAtLeast(1f)
            pendingReleaseVelocity[0] = if (completed) (-velocityYPx / height).coerceIn(-8f, 8f) else 0f
            isSheetExpandDragging = false
            if (shouldExpand) {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                expanded = true
            } else {
                expanded = false
            }
        }
    }
    val onDismissDragStart = remember {
        {
            isSheetDismissDragging = true
        }
    }
    val onDismissDragDelta = remember {
        { dyPx: Float ->
            val height = hostHeightPx.coerceAtLeast(1f)
            val next = (playerExpansion.value - dyPx / height).coerceIn(0f, 1f)
            dragScope.launch(start = CoroutineStart.UNDISPATCHED) {
                playerExpansion.snapTo(next)
            }
            next
        }
    }
    val onDismissDragEnd = remember(dismissFlingThresholdPx) {
        { velocityYPx: Float, completed: Boolean ->
            val current = playerExpansion.value
            val shouldCollapse = completed && (
                velocityYPx > dismissFlingThresholdPx ||
                    (velocityYPx >= -dismissFlingThresholdPx && current < 0.72f)
                )
            val height = hostHeightPx.coerceAtLeast(1f)
            pendingReleaseVelocity[0] = if (completed) (-velocityYPx / height).coerceIn(-8f, 8f) else 0f
            isSheetDismissDragging = false
            if (shouldCollapse) {
                expanded = false
            }
        }
    }
    // The full player is heavy to compose. Mount it (invisible, expansion still 0) and let it
    // finish its first composition/measure before the spring starts, so that cost lands before
    // the animation instead of inside its first frames (the open stutter/freeze).
    var playerMounted by remember { mutableStateOf(playerOpen) }
    LaunchedEffect(expansionTarget, isSheetDismissDragging, isSheetExpandDragging) {
        if (isSheetDismissDragging || isSheetExpandDragging) {
            if (isSheetExpandDragging && !playerMounted) {
                playerMounted = true
            }
            return@LaunchedEffect
        }
        val initialVelocity = pendingReleaseVelocity[0]
        pendingReleaseVelocity[0] = 0f
        if (expansionTarget == 1f) {
            if (!playerMounted) {
                playerMounted = true
                withFrameNanos { }
            }
        }
        playerExpansion.animateTo(
            targetValue = expansionTarget,
            animationSpec = if (expansionTarget == 1f) PlayerSheetOpenSpec else PlayerSheetCloseSpec,
            initialVelocity = initialVelocity,
        )
        if (expansionTarget == 0f) playerMounted = false
    }

    var playerPredictiveProgress by remember { mutableFloatStateOf(0f) }
    val playerLayerShown by remember { derivedStateOf { playerExpansion.value > 0f } }
    val playerSettled by remember { derivedStateOf { playerExpansion.value >= 1f } }
    val contentCovered by remember {
        derivedStateOf {
            playerExpansion.value >= 1f &&
                !isPlayerDragging &&
                !isSheetDismissDragging &&
                !isSheetExpandDragging &&
                playerPredictiveProgress <= 0f
        }
    }
    val showMiniPlayer by remember { derivedStateOf { playerExpansion.value < 0.45f } }
    // Keep the mini player placed while an upward drag is active so its pointerInput isn't cancelled at 0.45f.
    val placeMiniPlayer by remember { derivedStateOf { showMiniPlayer || isSheetExpandDragging } }
    val showBottomNav by remember { derivedStateOf { (state.current == null || playerExpansion.value < 0.625f) && !bottomChromeHidden.value } }
    // Mini player rides above the growing card for the first half of the morph.
    val miniOnTop by remember { derivedStateOf { playerExpansion.value > 0f && playerExpansion.value < 0.5f } }

    // Container-transform morph: the full player grows out of the mini player card
    // (PixelMusic-style). Bounds are captured only while the player is at rest so
    // the mini player's own follow-the-card translation can't feed back into them.
    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    var miniCardBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val morphCardColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val isDark = LocalIsDarkTheme.current
    val glassMorphStartColor = remember(isDark) {
        if (isDark) Color.Black.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.34f)
    }
    val glassMorphEndColor = MaterialTheme.colorScheme.surface

    val bottomNavSlot = remember { mutableStateOf<BottomNavigationContent>({ _ -> }) }
    // Off: progress stays at 0, which is the classic full bar + full mini player layout.
    val chromeCollapse = rememberChromeCollapseState(enabled = hasBottomNavigation && settings.collapsingNavBar)
    // While docking, the card slides down over the fading bar, not under it.
    val chromeDocking by remember { derivedStateOf { chromeCollapse.progress() > 0f } }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.toastMessage.collect { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.snackbarEvent.collect {
            snackbarHostState.showSnackbar(
                message = context.getString(com.lastwave.app.R.string.zero_volume_play_blocked),
                duration = androidx.compose.material3.SnackbarDuration.Short,
            )
        }
    }
    val skinNav = com.lastwave.app.ui.skin.LocalSkin.current?.chrome?.navBar
    val miniBottomPadding = if (hasBottomNavigation) {
        when {
            skinNav != null -> skinNav.clearance.dp
            LocalLiquidTabsNavBar.current || LocalLiquidGlass.current -> 84.dp
            material3NavigationEnabled -> 84.dp
            !LocalLiquidGlass.current -> 94.dp
            else -> 80.dp
        }
    } else {
        14.dp
    }
    SupportPromptHost(artworkVisible = expanded && currentTab == FullPlayerTab.NOW_PLAYING && !playerLyrics) {
    CompositionLocalProvider(
        LocalMusicPlayer provides viewModel.player,
        LocalPlayerOpen provides playerOpen,
        LocalAddToPlaylist provides requestAddToPlaylist,
        LocalPlayerViewModel provides viewModel,
        LocalMiniPlayerScrollClearance provides if (miniPlayerInUse) 98.dp else 0.dp,
        LocalMiniPlayerSnackbarClearance provides if (miniPlayerVisible) {
            // Keep snackbars clear of the tray: its bottom lift plus its ~80dp card.
            miniBottomPadding + 80.dp
        } else {
            0.dp
        },
        LocalBottomNavSlot provides bottomNavSlot,
        LocalBottomChromeHidden provides bottomChromeHidden,
        LocalChromeCollapse provides chromeCollapse,
        LocalLiquidGlassBackdrop provides (if (miniGlass) miniBackdrop else null),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    hostOrigin = coords.boundsInRoot().topLeft
                    hostHeightPx = coords.size.height.toFloat()
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .destinationBlur { playerPredictiveProgress }
                    .drawWithContent {
                        // Under the opaque full player the shell is invisible, but drawing it anyway
                        // re-rendered the whole feed every frame.
                        if (!contentCovered) drawContent()
                    },
            ) {
                Box(Modifier.fillMaxSize().liquidGlassSource(if (miniGlass) miniBackdrop else null)) {
                    com.lastwave.app.ui.common.AmbientAnimationsGate(visible = { !contentCovered }) {
                        com.lastwave.app.ui.common.BackDispatchGate(suppressed = playerOpen) {
                            content()
                        }
                    }
                }
            }
            // Scrim alpha as a layer property: a per-frame draw read would re-record its parent.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (contentCovered) 0f else {
                            0.45f * playerExpansion.value.coerceIn(0f, 1f) * (1f - 0.55f * playerPredictiveProgress)
                        }
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .background(Color.Black),
            )
            // Kept composed and only left unplaced past the fade-out point: removing it there
            // rebuilt the whole mini player (glass, artwork) halfway through every close.
            if (miniPlayerInUse) com.lastwave.app.ui.common.AmbientAnimationsGate(visible = { showMiniPlayer }) {
                MiniPlayer(
                    state = state,
                    progressState = viewModel.miniProgressState,
                    onExpand = expandPlayer,
                    onToggle = viewModel.player::togglePlayPause,
                    onPrevious = viewModel.player::previous,
                    onNext = viewModel.player::next,
                    onClose = viewModel.player::stopAndClear,
                    bottomPadding = miniBottomPadding,
                    edgeToEdge = !hasBottomNavigation,
                    timelineEnabled = settings.miniPlayerTimelineEnabled && !LocalLiquidGlass.current,
                    backdrop = if (miniGlass) miniBackdrop else null,
                    onCardBounds = { rootBounds ->
                        if (playerExpansion.value == 0f) {
                            miniCardBounds = rootBounds.translate(-hostOrigin)
                        }
                    },
                    onExpandDragStart = if (miniGlass) onExpandDragStart else null,
                    onExpandDragDelta = if (miniGlass) onExpandDragDelta else null,
                    onExpandDragEnd = if (miniGlass) onExpandDragEnd else null,
                    compactProgress = chromeCollapse.progress,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(if (miniOnTop || chromeDocking) 1f else 0f)
                        .graphicsLayer {
                            val p = playerExpansion.value.coerceIn(0f, 1f)
                            alpha = (1f - p * 2.2f).coerceIn(0f, 1f)
                            // Follow the morphing card's top edge as it rises.
                            translationY = -(miniCardBounds?.top ?: 0f) * p
                        }
                        .dockBesidePill(miniBottomPadding, chromeCollapse.progress, besidePill = skinNav?.mergeMini != true)
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                if (placeMiniPlayer) placeable.place(0, 0)
                            }
                        },
                )
            }

            // Sleep Timer Overlay Button (shown whenever timer is active, regardless of mini-player or button mode)
            if (!expanded && playbackState.hasActiveSleepTimer) {
                DraggableSleepTimerOverlay(
                    sleepTimerRemainingMs = playbackState.sleepTimerRemainingMs,
                    sleepTimerMode = playbackState.sleepTimerMode,
                    onCycleTimer = { viewModel.player.cycleSleepTimer() },
                    onCloseTimer = { viewModel.player.setSleepTimerMinutes(0) },
                )
            }
            val currentTrack = state.current
            if (currentTrack != null && !expanded && buttonPlayer) {
                DraggableNowPlayingButton(
                    track = currentTrack,
                    progressState = viewModel.miniProgressState,
                    isPlaying = state.isPlaying,
                    onExpand = expandPlayer,
                    onClose = viewModel.player::stopAndClear,
                )
            }
            if (activeDownloads.isNotEmpty() && !expanded) {
                val latestProgress = activeDownloads.firstOrNull()?.progressPercent ?: 0
                com.lastwave.app.ui.download.DraggableDownloadOverlay(
                    activeDownloadsCount = activeDownloads.size,
                    latestProgressPercent = latestProgress,
                    onOpenDownloads = { viewModel.navigateToDownloads() },
                )
            }
            if ((playerLayerShown || playerMounted) && state.current != null) {
                val sheetDensity = LocalDensity.current
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = playerExpansion.value.coerceIn(0f, 1f)
                            // Start rect = mini player card; fallback (button mode / no mini)
                            // = zero-height strip at the bottom, i.e. a reveal from below.
                            // The last card rect outlives the mini player, so without the gate the
                            // player shrank into a dark card where the old mini player used to sit.
                            val start = miniCardBounds.takeIf { miniPlayerInUse }
                                ?: androidx.compose.ui.geometry.Rect(0f, size.height, size.width, size.height)
                            val left = androidx.compose.ui.util.lerp(start.left, 0f, p)
                            val right = androidx.compose.ui.util.lerp(start.right, size.width, p)
                            val top = androidx.compose.ui.util.lerp(start.top, 0f, p)
                            val bottom = androidx.compose.ui.util.lerp(start.bottom, size.height, p)
                            val startRadius = minOf(start.height / 2f, PLAYER_SHEET_CORNER_RADIUS.toPx() + 8.dp.toPx())
                            // Content is anchored to the card's top edge and clipped to the card.
                            translationY = top
                            // Pre-mount frames (p == 0): composed and measured, but not drawn over the mini player.
                            alpha = if (p == 0f) 0f else 1f
                            val morphing = p < 0.998f
                            shape = if (morphing) {
                                PlayerMorphShape(left, right, bottom - top, androidx.compose.ui.util.lerp(startRadius, 0f, p))
                            } else {
                                RectangleShape
                            }
                            clip = morphing
                        }
                        .drawBehind {
                            // Blend from the translucent glass tint into the full player surface in Liquid Glass mode.
                            if (!playerSettled) {
                                val color = if (miniGlass) {
                                    lerp(glassMorphStartColor, glassMorphEndColor, playerExpansion.value.coerceIn(0f, 1f))
                                } else {
                                    morphCardColor
                                }
                                drawRect(color)
                            }
                        },
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                // Skip drawing heavy video/4K canvas content while the sheet is still below its fade-in threshold.
                                if (playerExpansion.value > 0.25f) drawContent()
                            }
                            .graphicsLayer {
                                val p = playerExpansion.value.coerceIn(0f, 1f)
                                // Full player: invisible until 25% expanded, opaque at 100%,
                                // with a 24dp upward settle (PixelMusic FullPlayerVisualState).
                                val contentAlpha = ((p - 0.25f) / 0.75f).coerceIn(0f, 1f)
                                alpha = contentAlpha
                                val settlePx = with(sheetDensity) { 24.dp.toPx() }
                                translationY = androidx.compose.ui.util.lerp(settlePx, 0f, contentAlpha)
                            },
                    ) {
                        // Inline Player Lyrics uses plain BackHandler (no predictive gesture).
                        BackHandler(enabled = playerOpen && currentTab == FullPlayerTab.NOW_PLAYING && playerLyrics) {
                            playerLyrics = false
                        }
                        PredictiveBackScreen(
                            enabled = playerOpen && currentTab == FullPlayerTab.NOW_PLAYING && !playerLyrics,
                            backgroundColor = Color.Transparent,
                            cardBackgroundColor = MaterialTheme.colorScheme.surface,
                            resetKey = playerOpen to playerLyrics,
                            animateCommitExit = false,
                            style = PredictiveBackStyle.VerticalSlide,
                            onProgress = { playerPredictiveProgress = it },
                            // The player's only back handler: leave Player Lyrics first, then slide down into miniplayer.
                            onBack = { if (playerLyrics) playerLyrics = false else expanded = false },
                        ) {
                            ExpandedPlayer(
                                viewModel = viewModel,
                                currentTab = currentTab,
                                onTabChange = { currentTab = it },
                                playerLyrics = playerLyrics,
                                onPlayerLyricsChange = { playerLyrics = it },
                                onRetryLyrics = viewModel::retryLyrics,
                                onCollapse = { expanded = false },
                                onOpenArtist = { artist ->
                                    if (!com.lastwave.app.util.ArtistHelper.isUnknownArtist(artist)) {
                                        expanded = false
                                        viewModel.openArtist(artist)
                                    }
                                },
                                onDragStatusChange = { isPlayerDragging = it },
                                onDismissDragStart = onDismissDragStart,
                                onDismissDragDelta = onDismissDragDelta,
                                onDismissDragEnd = onDismissDragEnd,
                                isOpen = expanded,
                            )
                        }
                    }
                }
            }

            com.lastwave.app.ui.common.AmbientAnimationsGate(visible = { showBottomNav }) {
                val bottomNavReveal by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (hasBottomNavigation && showBottomNav) 1f else 0f,
                    animationSpec = ExpressiveMotion.effectsFast(),
                    label = "bottomNavReveal",
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        // Kept composed off Home and under the open player, only left unplaced:
                        // rebuilding the bar was most of the work in the first frame back.
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                if (hasBottomNavigation && showBottomNav) placeable.place(0, 0)
                            }
                        }
                        .graphicsLayer {
                            val p = if (state.current == null) 1f else (1f - playerExpansion.value * 1.6f).coerceIn(0f, 1f)
                            val e = if (state.current == null) 0f else playerExpansion.value.coerceIn(0f, 1f)
                            alpha = p * bottomNavReveal
                            // Nav bar sinks off the bottom as the player card grows, and rises gently when returning to Home.
                            translationY = e * 96.dp.toPx() + (1f - bottomNavReveal) * 12.dp.toPx()
                        },
                ) {
                    CompositionLocalProvider(LocalMd3NavBar provides material3NavigationEnabled) {
                        bottomNavSlot.value(material3NavigationEnabled)
                    }
                }
            }
            
            playlistTrack?.let { track ->
                AddToPlaylistDialogHost(
                    viewModel = viewModel,
                    track = track,
                    onDismiss = {
                        viewModel.cancelQuickPlaylistChange()
                        playlistTrack = null
                    },
                    onAdd = { playlistIds, duplicatePlaylistIds ->
                        viewModel.addToPlaylists(playlistIds, duplicatePlaylistIds, track)
                        playlistTrack = null
                    },
                    onFindDuplicates = { playlistIds ->
                        viewModel.findDuplicatePlaylistIds(playlistIds, track)
                    },
                    onFindCachedDuplicates = { playlistIds ->
                        viewModel.findCachedDuplicatePlaylistIds(playlistIds, track)
                    },
                    onCreate = { title ->
                        viewModel.createPlaylistAndAdd(title, track)
                        playlistTrack = null
                    },
                )
            }

            MiniPlayerAwareSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(100f),
            )
        }
    }
    }
}

@Composable
internal fun ExpandedPlayer(
    viewModel: PlayerViewModel,
    currentTab: FullPlayerTab,
    onTabChange: (FullPlayerTab) -> Unit,
    playerLyrics: Boolean,
    onPlayerLyricsChange: (Boolean) -> Unit,
    onRetryLyrics: () -> Unit,
    onCollapse: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onDragStatusChange: (Boolean) -> Unit = {},
    onDismissDragStart: (() -> Unit)? = null,
    onDismissDragDelta: ((Float) -> Float)? = null,
    onDismissDragEnd: ((Float, Boolean) -> Unit)? = null,
    isOpen: Boolean = true,
) {
    // LastWave's own player opens lyrics inside Now Playing, not as the tab.
    val lyricsOpen = currentTab == FullPlayerTab.LYRICS || (currentTab == FullPlayerTab.NOW_PLAYING && playerLyrics)
    SkinPartTheme(if (lyricsOpen) SkinPart.LYRICS else SkinPart.PLAYER) {
        ExpandedPlayerPages(
            viewModel, currentTab, onTabChange, playerLyrics, onPlayerLyricsChange, lyricsOpen, onRetryLyrics, onCollapse, onOpenArtist,
            onDragStatusChange, onDismissDragStart, onDismissDragDelta, onDismissDragEnd, isOpen,
        )
    }
}

@Composable
private fun ExpandedPlayerPages(
    viewModel: PlayerViewModel,
    currentTab: FullPlayerTab,
    onTabChange: (FullPlayerTab) -> Unit,
    playerLyrics: Boolean,
    onPlayerLyricsChange: (Boolean) -> Unit,
    lyricsOpen: Boolean,
    onRetryLyrics: () -> Unit,
    onCollapse: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onDragStatusChange: (Boolean) -> Unit,
    onDismissDragStart: (() -> Unit)?,
    onDismissDragDelta: ((Float) -> Float)?,
    onDismissDragEnd: ((Float, Boolean) -> Unit)?,
    isOpen: Boolean,
) {
    val state by viewModel.fullPlayerState.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val lyricsProviderStatuses by viewModel.lyricsProviderStatuses.collectAsStateWithLifecycle()
    val policy = com.lastwave.app.ui.theme.LocalRenderingPolicy.current
    val canvas = if (policy.animatedArt) viewModel.canvasState.collectAsStateWithLifecycle().value else null
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val likedTrackKeys by viewModel.likedTrackKeys.collectAsStateWithLifecycle()
    val currentTrack = state.current
    val isLiked = currentTrack != null && viewModel.isLiked(currentTrack, likedTrackKeys)
    val youTubeLiked by viewModel.youTubeLiked.collectAsStateWithLifecycle()
    val lyricsOffsetMs by viewModel.liveLyricsOffsetMs.collectAsStateWithLifecycle()
    // A skin's own pages; any it leaves out stay LastWave's.
    val skin = com.lastwave.app.ui.skin.LocalSkin.current
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val skinPlayer = remember(skin, landscape) { skin?.player?.turned(landscape) }
    // Custom player pages can omit the video surface altogether.
    if (skin != null && skinPlayer != null && currentTrack?.startInVideoMode != true &&
        currentTab == FullPlayerTab.NOW_PLAYING && !playerLyrics
    ) {
        com.lastwave.app.ui.skin.SkinPlayerScreen(
            skin = skin,
            spec = skinPlayer,
            state = state,
            progressState = viewModel.progressState,
            player = viewModel.player,
            isLiked = isLiked,
            onToggleLiked = { currentTrack?.let(viewModel::toggleLiked) },
            onOpenLyrics = { onTabChange(FullPlayerTab.LYRICS) },
            onOpenQueue = { onTabChange(FullPlayerTab.QUEUE) },
            onCollapse = onCollapse,
            isOpen = isOpen,
            lyrics = com.lastwave.app.ui.skin.SkinLyricsSource(lyricsState, lyricsOffsetMs, settings.translationLanguage, settings.lyricsFontScale),
            media = com.lastwave.app.ui.skin.SkinMediaInputs(canvas, policy.animatedArt && settings.canvasEnabled, settings.canvasOverCellular),
        )
        return
    }
    val skinLyrics = skin?.theme?.lyrics
    if (skin != null && skinLyrics != null && lyricsOpen) {
        com.lastwave.app.ui.skin.SkinTerminalLyrics(
            skin = skin,
            spec = skinLyrics,
            lyrics = com.lastwave.app.ui.skin.SkinLyricsSource(lyricsState, lyricsOffsetMs, settings.translationLanguage, settings.lyricsFontScale),
            progressState = viewModel.progressState,
            state = state,
            player = viewModel.player,
            onClose = {
                onPlayerLyricsChange(false)
                onTabChange(FullPlayerTab.NOW_PLAYING)
            },
        )
        return
    }
    val lyricsLook = skin?.theme?.lyricsLook
    if (skin != null && lyricsLook != null && lyricsOpen) {
        com.lastwave.app.ui.skin.SkinLyricsPage(
            skin = skin,
            look = lyricsLook,
            lyrics = com.lastwave.app.ui.skin.SkinLyricsSource(lyricsState, lyricsOffsetMs, settings.translationLanguage, settings.lyricsFontScale),
            progressState = viewModel.progressState,
            state = state,
            player = viewModel.player,
            isOpen = isOpen,
            onClose = {
                onPlayerLyricsChange(false)
                onTabChange(FullPlayerTab.NOW_PLAYING)
            },
        )
        return
    }
    val queueLook = skin?.theme?.queueLook
    if (skin != null && queueLook != null && currentTab == FullPlayerTab.QUEUE) {
        com.lastwave.app.ui.skin.SkinQueuePage(
            skin = skin,
            look = queueLook,
            state = state,
            player = viewModel.player,
            onClose = { onTabChange(FullPlayerTab.NOW_PLAYING) },
        )
        return
    }
    val skinQueue = skin?.theme?.queue
    if (skin != null && skinQueue != null && currentTab == FullPlayerTab.QUEUE) {
        com.lastwave.app.ui.skin.SkinTreeQueue(
            skin = skin,
            spec = skinQueue,
            state = state,
            player = viewModel.player,
            onClose = { onTabChange(FullPlayerTab.NOW_PLAYING) },
        )
        return
    }
    FullPlayer(
        state = state,
        progressState = viewModel.progressState,
        player = viewModel.player,
        lyricsState = lyricsState,
        lyricsProviderStatuses = lyricsProviderStatuses,
        onProbeLyricsProviders = viewModel::probeLyricsProviders,
        lyricsStyle = settings.lyricsStyle,
        onSetLyricsStyle = viewModel::setLyricsStyle,
        seekbarStyle = settings.seekbarStyle,
        wavySeekbarEnabled = settings.wavySeekbarEnabled,
        nowPlayingBackgroundStyle = settings.nowPlayingBackgroundStyle,
        nowPlayingMediaGlassEnabled = settings.nowPlayingMediaGlassEnabled,
        nowPlayingDesign = settings.nowPlayingDesign,
        musicVideoFullBleed = settings.musicVideoFullBleed,
        showSongVideoSwitch = settings.showSongVideoSwitch,
        nowPlayingMonetMode = settings.nowPlayingMonetMode,
        nowPlayingMonetColorHex = settings.nowPlayingMonetColorHex,
        rotatingBackgroundEnabled = policy.animatedArt && settings.rotatingBackgroundEnabled,
        fluidBeatSyncEnabled = settings.fluidBeatSyncEnabled,
        lyricsOffsetMs = lyricsOffsetMs,
        onSetLyricsOffsetMs = viewModel::setLyricsOffsetMs,
        lyricsFontScale = settings.lyricsFontScale,
        onSetLyricsFontScale = viewModel::setLyricsFontScale,
        lyricsCentered = settings.lyricsCentered,
        onSetLyricsCentered = viewModel::setLyricsCentered,
        lyricsButtonsAutoHideSeconds = settings.lyricsButtonsAutoHideSeconds,
        translationLanguage = settings.translationLanguage,
        alwaysRomanizeLyrics = settings.alwaysRomanizeLyrics,
        nowPlayingMiniLyricsEnabled = settings.nowPlayingMiniLyricsEnabled,
        canvas = canvas,
        canvasEnabled = policy.animatedArt && settings.canvasEnabled,
        canvasFullBleedEnabled = settings.canvasFullBleed,
        canvasGradientBlurEnabled = policy.liveGlass && settings.canvasGradientBlurEnabled,
        currentTab = currentTab,
        onTabChange = onTabChange,
        playerLyrics = playerLyrics,
        onPlayerLyricsChange = onPlayerLyricsChange,
        onRetryLyrics = onRetryLyrics,
        onCollapse = onCollapse,
        onOpenArtist = onOpenArtist,
        isLiked = isLiked,
        // One saved state drives the heart and YouTube sync.
        onToggleLiked = { onResult -> currentTrack?.let { viewModel.toggleLiked(it, onResult) } },
        onDoubleTapLike = { currentTrack?.let(viewModel::like) },
        youTubeLiked = youTubeLiked,
        onToggleYouTubeLike = { currentTrack?.let(viewModel::toggleYouTubeLike) },
        onDragStatusChange = onDragStatusChange,
        onDismissDragStart = onDismissDragStart,
        onDismissDragDelta = onDismissDragDelta,
        onDismissDragEnd = onDismissDragEnd,
        isOpen = isOpen,
        onSelectLyricsProvider = viewModel::selectLyricsProvider,
        onTryAnotherLyricsSource = viewModel::tryAnotherLyricsSource,
    )
}
