@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.ui.player

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clipToBounds
import com.lastwave.app.ui.theme.LocalRadioSurfaces
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.toIntSize
import com.lastwave.app.ui.theme.floatingGlass
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.consumeWindowInsets
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.common.ExplicitTitle
import com.lastwave.app.ui.common.explicitTitleWidth
import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.R

import com.lastwave.app.data.local.NowPlayingDesign
import com.lastwave.app.data.local.NowPlayingBackgroundStyle
import com.lastwave.app.data.local.NowPlayingMonetMode
import com.lastwave.app.data.local.SeekbarStyle
import com.lastwave.app.ui.theme.Md3SchemeBuilder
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
import com.lastwave.app.ui.theme.SystemBarIconAppearance
import com.lastwave.app.playback.haptics.MusicHapticsConfig
import com.lastwave.app.playback.haptics.MusicHapticsEngineMode
import com.lastwave.app.playback.haptics.MusicHapticsIntensity
import com.lastwave.app.playback.haptics.MusicHapticsMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.animation.core.updateTransition
import com.lastwave.app.ui.player.automix.AutoMixPopupHost
import com.lastwave.app.ui.player.automix.AutoMixPopupState
import com.lastwave.app.ui.player.automix.autoMixIdentity
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.layout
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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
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
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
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
import androidx.compose.material3.dynamicDarkColorScheme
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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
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
import androidx.compose.ui.input.pointer.PointerEventPass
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import com.lastwave.app.ui.support.LocalSupportPrompt
import com.lastwave.app.ui.support.SupportPromptArtwork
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
import com.lastwave.app.ui.theme.isDeviceGlassCapable
import com.lastwave.app.ui.theme.LocalLiquidGlassBackdrop
import com.lastwave.app.data.repository.pickArtworkAccent
import com.lastwave.app.ui.theme.LocalLiquidGlassMediaBackdrop
import com.lastwave.app.ui.theme.LocalLiquidGlassClearControls
import com.lastwave.app.ui.theme.LocalLiquidGlassOverlayBackdrop
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.Backdrop
import com.lastwave.app.ui.theme.rememberLayerBackdrop
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.core.graphics.scale
import kotlinx.coroutines.isActive
import java.nio.IntBuffer
import kotlin.time.Duration.Companion.seconds
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.abs


@Composable
internal fun FullPlayer(
    state: MusicPlayerState,
    progressState: StateFlow<PlaybackProgressState>,
    player: MusicPlayer,
    lyricsState: LyricsUiState,
    lyricsStyle: LyricsStyle = LyricsStyle.WAVE,
    onSetLyricsStyle: ((LyricsStyle) -> Unit)? = null,
    seekbarStyle: SeekbarStyle = SeekbarStyle.DEFAULT,
    wavySeekbarEnabled: Boolean = (seekbarStyle == SeekbarStyle.WAVY),
    nowPlayingBackgroundStyle: NowPlayingBackgroundStyle = NowPlayingBackgroundStyle.FLUID,
    nowPlayingMediaGlassEnabled: Boolean = false,
    nowPlayingDesign: NowPlayingDesign = NowPlayingDesign.CLASSIC,
    musicVideoFullBleed: Boolean = false,
    showSongVideoSwitch: Boolean = true,
    /** When false, hides the "Best part" jump pill in Now Playing, in both portrait and landscape. */
    showBestPartButton: Boolean = true,
    nowPlayingMonetMode: NowPlayingMonetMode = NowPlayingMonetMode.ARTWORK,
    nowPlayingMonetColorHex: String = "#7C4DFF",
    rotatingBackgroundEnabled: Boolean = true,
    fluidBeatSyncEnabled: Boolean = false,
    lyricsOffsetMs: Long = 0L,
    onSetLyricsOffsetMs: ((Long) -> Unit)? = null,
    lyricsFontScale: Float = 1.0f,
    onSetLyricsFontScale: ((Float) -> Unit)? = null,
    lyricsCentered: Boolean = false,
    onSetLyricsCentered: ((Boolean) -> Unit)? = null,
    /** 0 = floating lyrics buttons never auto-hide; 2..10 = idle seconds. */
    lyricsButtonsAutoHideSeconds: Int = 5,
    /** Language the lyric translate button targets; blank = app language. */
    translationLanguage: String = "",
    /** When true, synced lyrics automatically show romanization when available. */
    alwaysRomanizeLyrics: Boolean = false,
    nowPlayingMiniLyricsEnabled: Boolean = false,
    canvas: com.lastwave.app.data.canvas.CanvasArtwork? = null,
    canvasEnabled: Boolean = true,
    canvasFullBleedEnabled: Boolean = true,
    canvasGradientBlurEnabled: Boolean = false,
    currentTab: FullPlayerTab,
    onTabChange: (FullPlayerTab) -> Unit,
    playerLyrics: Boolean = false,
    onPlayerLyricsChange: (Boolean) -> Unit = {},
    onRetryLyrics: () -> Unit,
    onCollapse: () -> Unit,
    onOpenArtist: (String) -> Unit = {},
    isLiked: Boolean = false,
    onToggleLiked: ((Boolean) -> Unit) -> Unit = {},
    onDoubleTapLike: () -> Unit = {},
    youTubeLiked: Boolean? = null,
    onToggleYouTubeLike: () -> Unit = {},
    onDragStatusChange: (Boolean) -> Unit = {},
    onDismissDragStart: (() -> Unit)? = null,
    onDismissDragDelta: ((Float) -> Float)? = null,
    onDismissDragEnd: ((Float, Boolean) -> Unit)? = null,
    isOpen: Boolean = true,
    lyricsProviderStatuses: Map<com.lastwave.app.data.local.LyricsProvider, LyricsSyncType> = emptyMap(),
    onProbeLyricsProviders: (() -> Unit)? = null,
    onSelectLyricsProvider: ((com.lastwave.app.data.local.LyricsProvider) -> Unit)? = null,
    onTryAnotherLyricsSource: (() -> Unit)? = null,
) {
    val textContext = LocalContext.current

    val track = state.current ?: return
    val supportArtworkVisible = LocalSupportPrompt.current?.artworkVisible == true
    val supportArtworkAlpha by animateFloatAsState(
        targetValue = if (supportArtworkVisible) 0f else 1f,
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "supportArtworkAlpha",
    )
    val haptics = LocalHapticFeedback.current
    val windowActive = rememberPlayerWindowActive()
    val motion = com.lastwave.app.ui.theme.LocalRenderingPolicy.current.decorativeMotion
    val ambientActive = com.lastwave.app.ui.common.LocalAmbientAnimationsActive.current && motion
    val reduceMotion = rememberPlayerReduceMotion()
    val unlikeOverlayActive = isOpen && ambientActive && !reduceMotion
    val trackKey = lyricsTrackKey(track)
    val currentTrackKey by rememberUpdatedState(trackKey)
    val currentUnlikeOverlayActive by rememberUpdatedState(unlikeOverlayActive)
    var likeAnimationTrigger by remember(trackKey) { mutableIntStateOf(0) }
    val likeMotion = remember { PlayerLikeMotion() }
    val onArtworkLike = hapticClick(HapticFeedbackType.Confirm) {
        likeAnimationTrigger++
        onDoubleTapLike()
    }
    val onHeartClick = {
        val tappedTrackKey = currentTrackKey
        onToggleLiked { liked ->
            when (
                resolveLikeToggleAnimation(
                    liked = liked,
                    sameTrack = currentTrackKey == tappedTrackKey,
                    unlikeOverlayActive = currentUnlikeOverlayActive,
                )
            ) {
                LikeToggleAnimation.IGNORE -> Unit
                LikeToggleAnimation.LIKE -> {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    likeMotion.cancelUnlike()
                    likeAnimationTrigger++
                }
                LikeToggleAnimation.UNLIKE -> {
                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOff)
                    likeMotion.triggerUnlike()
                }
                LikeToggleAnimation.NONE -> {
                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOff)
                }
            }
        }
    }
    var showLyricsOffsetDialog by remember { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val isTablet = isTabletOrWideScreen()
    val isTabletLandscape = isLandscape && (isTablet || configuration.screenWidthDp >= 600)
    val isCanvasActive = canvasEnabled && canvas != null
    // The two-column landscape layout has no single art area to replace, so
    // its lyrics button keeps opening the lyrics tab. Not tied to currentTab:
    // Now Playing keeps showing Player Lyrics while it fades out to the lyrics tab.
    val playerLyricsActive = playerLyrics && !isTabletLandscape
    // Rotating into that layout leaves the mode, so the host's back press and
    // its 60 ms playhead never serve an invisible Player Lyrics.
    LaunchedEffect(isTabletLandscape) { if (isTabletLandscape) onPlayerLyricsChange(false) }
    val syncedVideoVm: SyncedVideoViewModel = hiltViewModel()
    val showSyncedVideo by syncedVideoVm.isVideoActive.collectAsStateWithLifecycle()
    val syncedVideoState by syncedVideoVm.uiState.collectAsStateWithLifecycle()
    val entry = track.videoEntry()
    val canWatchVideo = !syncedVideoVm.isVideoUnavailableFor(track, syncedVideoState)
    val showModeSwitch = showSongVideoSwitch &&
        track.mediaType == com.lastwave.app.playback.MediaType.SONG && canWatchVideo
    var videoFullBleedOverride by remember(entry, musicVideoFullBleed) { mutableStateOf<Boolean?>(null) }
    val effectiveVideoFullBleed = videoFullBleedOverride ?: musicVideoFullBleed
    var isVideoFullscreen by remember(entry) { mutableStateOf(false) }
    val videoFullscreenActive = isVideoFullscreen && showSyncedVideo && currentTab != FullPlayerTab.QUEUE
    val isFullBleedVideo = showSyncedVideo && effectiveVideoFullBleed && !videoFullscreenActive
    val isVideoActive = showSyncedVideo && !effectiveVideoFullBleed && !videoFullscreenActive

    fun changeVideoMode(active: Boolean, fullBleed: Boolean? = null) {
        isVideoFullscreen = false
        videoFullBleedOverride = fullBleed
        syncedVideoVm.setVideoActive(active)
    }

    LaunchedEffect(entry, canWatchVideo, showSyncedVideo) {
        if (showSyncedVideo && !canWatchVideo) {
            changeVideoMode(false)
            android.widget.Toast.makeText(textContext, R.string.video_stream_unavailable, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(entry) {
        if (track.startInVideoMode || track.artworkUrl?.startsWith("file://") == true) return@LaunchedEffect
        // Waits out rapid skips, so only a song the user stays on spends the lookup.
        delay(VIDEO_PRELOAD_DELAY_MS)
        if (!syncedVideoVm.isVideoActive.value) syncedVideoVm.preloadVideo(track)
    }
    // This full bleed is the single-column (portrait) hero. The two-column
    // landscape layout draws its own full-bleed art pane on the left
    // (LandscapeArtworkPane), so the portrait hero must not paint behind it.
    val fullBleedBlocked = isTabletLandscape
    val showFullBleed = canvasFullBleedEnabled && !showSyncedVideo && !fullBleedBlocked
    val showSleeveCanvas = isCanvasActive && !showFullBleed && !showSyncedVideo
    // activeCanvas is the single gate every render branch below keys off, so it also
    // carries the Animated Album Canvas toggle. The ViewModel nulls canvasState
    // asynchronously, so without this a disabled toggle still paints one frame of
    // motion artwork over the cover.
    val activeCanvas = remember(canvas, canvasFullBleedEnabled, canvasEnabled) {
        if (!canvasEnabled) {
            null
        } else {
            val tall = canvas?.tallUrl
            // Full Screen Artwork picks the tall clip in every layout, including
            // the tablet's two-column pane.
            if (canvasFullBleedEnabled && canvas != null && !tall.isNullOrBlank()) {
                canvas.copy(url = tall)
            } else {
                canvas
            }
        }
    }
    val canvasMotionVisible = activeCanvas != null && !showSyncedVideo && currentTab == FullPlayerTab.NOW_PLAYING
    val liveCanvasGradientBlur = canvasGradientBlurEnabled && showFullBleed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val canvasMotionSource = remember(activeCanvas, track.videoId) { CanvasMotionSource() }
    var canvasAspect by remember(activeCanvas?.url) { mutableFloatStateOf(0f) }
    // How much of the hero the canvas currently covers â€” its own fade-in alpha
    // times the presentation alpha. The static hero fades out in step with it,
    // so the cover never shows through the video (its bottom fade, its 320 ms
    // reveal, the repaint window on a track change) and the two never fight for
    // the same pixels. A disposed canvas reports 0, so the hero returns the
    // moment a track without a canvas starts.
    var canvasCover by remember { mutableFloatStateOf(0f) }
    val playerLyricsUi = rememberPlayerLyricsUiState(
        trackKey = track.videoId ?: "${track.artist}|${track.title}",
        lyricsState = lyricsState,
        translationLanguage = translationLanguage,
        lyricsFontScale = lyricsFontScale,
        alwaysRomanizeLyrics = alwaysRomanizeLyrics,
    )
    var lyricsFullscreen by remember(currentTab) { mutableStateOf(false) }
    var lyricsControlsVisible by remember(currentTab) { mutableStateOf(true) }
    var headerControlsVisible by remember(track.videoId, track.title, currentTab) { mutableStateOf(true) }
    var headerControlsInteraction by remember(track.videoId, track.title, currentTab) { mutableIntStateOf(0) }
    val accessibilityManager = remember(textContext) {
        textContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager
    }
    LaunchedEffect(isOpen, track.videoId, track.title, currentTab, state.isPlaying, headerControlsInteraction) {
        if (isOpen && currentTab == FullPlayerTab.NOW_PLAYING) {
            headerControlsVisible = true
            // Keep header actions reachable for touch-exploration users.
            if (accessibilityManager?.isTouchExplorationEnabled != true) {
                delay(5_000L)
                headerControlsVisible = false
            }
        }
    }
    var showTrackMenu by remember(track.videoId, track.title) { mutableStateOf(false) }
    val showHeader = !lyricsFullscreen &&
        (currentTab != FullPlayerTab.LYRICS || lyricsControlsVisible || showLyricsOffsetDialog || showTrackMenu) &&
        (currentTab != FullPlayerTab.NOW_PLAYING || headerControlsVisible)
    val hiddenSystemBars = when {
        !isOpen -> 0
        lyricsFullscreen || videoFullscreenActive -> WindowInsetsCompat.Type.systemBars()
        !showHeader -> WindowInsetsCompat.Type.statusBars()
        else -> 0
    }
    val view = LocalView.current
    // One owner prevents fullscreen cleanup from revealing bars while the header is hidden.
    DisposableEffect(view, hiddenSystemBars) {
        val activity = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        val previousBehavior = controller?.systemBarsBehavior
        if (hiddenSystemBars != 0) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(hiddenSystemBars)
        }
        onDispose {
            if (hiddenSystemBars != 0) {
                controller?.show(hiddenSystemBars)
                previousBehavior?.let { controller?.systemBarsBehavior = it }
            }
        }
    }
    DisposableEffect(view, videoFullscreenActive) {
        val activity = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
        val originalOrientation = activity?.requestedOrientation
        if (videoFullscreenActive) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (videoFullscreenActive && originalOrientation != null) {
                activity?.requestedOrientation = originalOrientation
            }
        }
    }
    var showSignalPath by remember { mutableStateOf(false) }
    val autoMixUi = remember { AutoMixPopupState() }
    val autoMixTracks = remember(state.queue, track) {
        if (track in state.queue) state.queue else state.queue + track
    }
    val openBadge = {
        if (!autoMixUi.open(state.deckBlendTelemetry, progressState.value, track.autoMixIdentity())) {
            showSignalPath = true
        }
    }
    var showAudioControls by remember { mutableStateOf(false) }
    var showAutoEq by remember { mutableStateOf(false) }
    var showEqualizer by remember { mutableStateOf(false) }
    var isArtworkDragging by remember(track.videoId, track.title) { mutableStateOf(false) }
    var artworkDragX by remember(track.videoId, track.title) { mutableFloatStateOf(0f) }
    var dismissDragY by remember(track.videoId, track.title) { mutableFloatStateOf(0f) }
    var isDismissDragging by remember { mutableStateOf(false) }
    var seekOverlayDirection by remember(track.videoId, track.title) { mutableStateOf<SeekDirection?>(null) }
    var seekOverlaySeconds by remember(track.videoId, track.title) { mutableIntStateOf(0) }
    var lastTapTimestamp by remember(track.videoId, track.title) { mutableLongStateOf(0L) }
    var lastTapSide by remember(track.videoId, track.title) { mutableStateOf<SeekDirection?>(null) }
    var lastLikeTapTimestamp by remember(track.videoId, track.title) { mutableLongStateOf(0L) }
    var seekResetJob by remember(track.videoId, track.title) { mutableStateOf<Job?>(null) }
    val coroutineScope = rememberCoroutineScope()
    // Animatables fed by snapshotFlow, read only in graphicsLayer: animateFloatAsState
    // read the drag target here, so every pointer move recomposed this whole player.
    val artworkOffset = remember { Animatable(0f) }
    val dismissOffset = remember { Animatable(0f) }
    LaunchedEffect(track.videoId, track.title) {
        launch {
            snapshotFlow { artworkDragX to isArtworkDragging }.collectLatest { (x, dragging) ->
                if (dragging) artworkOffset.snapTo(x) else artworkOffset.animateTo(x, ExpressiveMotion.spatialDefault())
            }
        }
        snapshotFlow { dismissDragY to isDismissDragging }.collectLatest { (y, dragging) ->
            if (dragging) dismissOffset.snapTo(y) else dismissOffset.animateTo(y, ExpressiveMotion.spatialSpring())
        }
    }
    val shownArtworkX by artworkOffset.asState()
    val shownDismissY by dismissOffset.asState()
    val dismissPaused by remember { derivedStateOf { shownDismissY > 1f } }
    // The host stops drawing the shell while the player covers it. After the finger
    // lifts the sheet is still offset while it springs back, so report until it lands.
    val sheetMoving by remember { derivedStateOf { isDismissDragging || shownDismissY > 0.5f } }
    LaunchedEffect(sheetMoving) { onDragStatusChange(sheetMoving) }
    // A swipe-close keeps its offset for the close morph; reopening before that
    // morph ends kept it too and left the player parked at the bottom.
    LaunchedEffect(isOpen) { if (isOpen) dismissDragY = 0f }
    val swipeThreshold = with(LocalDensity.current) { 88.dp.toPx() }
    val dismissFlingVelocity = with(LocalDensity.current) { 650.dp.toPx() }
    val latestOnDismissDragStart by rememberUpdatedState(onDismissDragStart)
    val latestOnDismissDragDelta by rememberUpdatedState(onDismissDragDelta)
    val latestOnDismissDragEnd by rememberUpdatedState(onDismissDragEnd)
    val latestOnCollapse by rememberUpdatedState(onCollapse)
    val latestOnTabChange by rememberUpdatedState(onTabChange)

    // Dominant cover-art color for the ambient background glow. Extracted
    // once per track through the shared Coil loader (normally a cache hit)
    // with Palette; any failure leaves the standard surface gradient.
    val context = LocalContext.current
    val artworkViewModel: ArtworkViewModel = hiltViewModel()
    val artworkKey = remember(track.title, track.artist) { ArtworkNormalizer.cacheKey(track.title, track.artist) }
    val onlineAmbientUrl = androidx.compose.runtime.key(artworkKey) {
        val current by remember(artworkKey) {
            artworkViewModel.resolved.map { it[artworkKey] }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = artworkViewModel.resolved.value[artworkKey])
        current
    }
    // Local songs: the cover embedded in the user's file wins over online art.
    val resolvedAmbientUrl = if (track.artworkUrl?.startsWith("file://") == true) null else onlineAmbientUrl

    val darkMonet = nowPlayingBackgroundStyle == NowPlayingBackgroundStyle.MONET_COLORS
    val cover = ArtworkNormalizer.upscaleYoutubeArtwork(track.artworkUrl)?.takeIf { it.isNotBlank() }
    // A resolved album image may be shared by several recordings. Prefer this track's own cover.
    val paletteUrl = if (darkMonet) cover ?: resolvedAmbientUrl else resolvedAmbientUrl ?: cover
    var ambientPrimary by remember(track.videoId, paletteUrl, track.title, track.artist) { mutableStateOf<Color?>(null) }
    LaunchedEffect(track.videoId, track.title, track.artist, paletteUrl) {
        val url = paletteUrl?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val cached = ambientPaletteCache.get(url)
        if (cached != null) {
            ambientPrimary = cached
            return@LaunchedEffect
        }
        withContext(Dispatchers.Default) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .allowHardware(false)
                    .size(128)
                    .build()
                val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                    ?: return@runCatching
                val palette = Palette.from(bitmap).clearFilters().maximumColorCount(24).generate()
                val accent = pickArtworkAccent(palette.swatches.map { it.rgb to it.population })
                    ?: return@runCatching
                val color = Color(android.graphics.Color.parseColor(accent.seed))
                ambientPrimary = color
                ambientPaletteCache.put(url, color)
            }
        }
    }
    val ambientColor by animateColorAsState(
        targetValue = ambientPrimary ?: MaterialTheme.colorScheme.primary,
        animationSpec = tween(700),
        label = "playerAmbientColor",
    )

    val isSolidBg = nowPlayingBackgroundStyle == NowPlayingBackgroundStyle.SOLID
    val isMonetColorsBg = darkMonet
    val hasTonalControls = isSolidBg || isMonetColorsBg
    val isMonetBg = nowPlayingBackgroundStyle == NowPlayingBackgroundStyle.MONET_DYNAMIC

    val solidSeed = ambientPrimary ?: MaterialTheme.colorScheme.primary
    val solidScheme = remember(solidSeed) {
        Md3SchemeBuilder.buildDarkScheme(
            hex = String.format("#%06X", 0xFFFFFF and solidSeed.toArgb()),
            amoled = false,
            useLegacyColors = true,
        )
    }
    // The target colour, not the 700 ms animated one: keyed on that, the whole Material scheme
    // was rebuilt on the main thread every frame after a song change (stutter opening the player).
    val artworkSeedHex = remember(solidSeed) {
        String.format("#%06X", 0xFFFFFF and solidSeed.toArgb())
    }
    // Dark tonal surfaces follow the track. Wallpaper/custom belong to Monet Dynamic.
    val monetScheme = if (isMonetColorsBg) solidScheme else remember(nowPlayingMonetMode, nowPlayingMonetColorHex, artworkSeedHex, context) {
        when (nowPlayingMonetMode) {
            NowPlayingMonetMode.ARTWORK -> Md3SchemeBuilder.buildDarkScheme(
                hex = artworkSeedHex,
                amoled = false,
                useLegacyColors = true,
            )
            NowPlayingMonetMode.WALLPAPER -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    dynamicDarkColorScheme(context)
                } else {
                    Md3SchemeBuilder.buildDarkScheme(
                        hex = artworkSeedHex,
                        amoled = false,
                        useLegacyColors = true,
                    )
                }
            }
            NowPlayingMonetMode.CUSTOM -> Md3SchemeBuilder.buildDarkScheme(
                hex = nowPlayingMonetColorHex,
                amoled = false,
                useLegacyColors = true,
            )
        }
    }
    val activePaletteScheme = if (isMonetBg || isMonetColorsBg) monetScheme else solidScheme
    val inheritedScheme = LocalRadioSurfaces.current?.original ?: MaterialTheme.colorScheme
    val playerScheme = remember(inheritedScheme, activePaletteScheme, hasTonalControls) {
        inheritedScheme.copy(
            primary = activePaletteScheme.primary,
            onPrimary = activePaletteScheme.onPrimary,
            primaryContainer = activePaletteScheme.primaryContainer,
            onPrimaryContainer = activePaletteScheme.onPrimaryContainer,
            secondary = activePaletteScheme.secondary,
            onSecondary = activePaletteScheme.onSecondary,
            secondaryContainer = if (hasTonalControls) {
                lerp(activePaletteScheme.primaryContainer, activePaletteScheme.surfaceContainerLowest, 0.44f)
            } else {
                activePaletteScheme.secondaryContainer
            },
            onSecondaryContainer = if (hasTonalControls) activePaletteScheme.onPrimaryContainer else activePaletteScheme.onSecondaryContainer,
            tertiary = activePaletteScheme.tertiary,
            onTertiary = activePaletteScheme.onTertiary,
            tertiaryContainer = activePaletteScheme.tertiaryContainer,
            onTertiaryContainer = activePaletteScheme.onTertiaryContainer,
            surfaceContainerLowest = activePaletteScheme.surfaceContainerLowest,
            surfaceContainerLow = activePaletteScheme.surfaceContainerLow,
            surfaceContainer = activePaletteScheme.surfaceContainer,
            surfaceContainerHigh = activePaletteScheme.surfaceContainerHigh,
            surfaceContainerHighest = activePaletteScheme.surfaceContainerHighest,
            surfaceTint = activePaletteScheme.primary,
            // The palette is always dark: taking its surfaces without its content colours
            // left light-theme near-black text on dark menus (track sheet in light mode).
            surface = activePaletteScheme.surface,
            onSurface = activePaletteScheme.onSurface,
            surfaceVariant = activePaletteScheme.surfaceVariant,
            onSurfaceVariant = activePaletteScheme.onSurfaceVariant,
            outline = activePaletteScheme.outline,
            outlineVariant = activePaletteScheme.outlineVariant,
        )
    }
    val solidSurface by animateColorAsState(
        targetValue = solidScheme.primaryContainer,
        animationSpec = tween(700),
        label = "playerSolidSurface",
    )
    val monetColorsSurface by animateColorAsState(
        targetValue = lerp(monetScheme.surfaceContainerLow, monetScheme.primaryContainer, 0.54f),
        animationSpec = tween(700),
        label = "playerMonetColorsSurface",
    )
    val heroArtworkVisible = showFullBleed && currentTab == FullPlayerTab.NOW_PLAYING &&
        (!track.artworkUrl.isNullOrBlank() || !resolvedAmbientUrl.isNullOrBlank() || activeCanvas != null)
    val mediaBackgroundVisible = canvasMotionVisible || (showSyncedVideo && currentTab == FullPlayerTab.NOW_PLAYING)
    val solidBackgroundVisible = isSolidBg && !heroArtworkVisible && !mediaBackgroundVisible
    val monetColorsBackgroundVisible = isMonetColorsBg && !heroArtworkVisible && !mediaBackgroundVisible
    val playerForeground = when {
        solidBackgroundVisible && !(isFullBleedVideo && currentTab == FullPlayerTab.NOW_PLAYING) -> solidScheme.onPrimaryContainer
        monetColorsBackgroundVisible && !(isFullBleedVideo && currentTab == FullPlayerTab.NOW_PLAYING) -> monetScheme.onSurface
        else -> Color.White
    }
    // Artwork and video are dimmed overlays; their raw palette cannot determine text contrast.
    val isThemeLight = solidBackgroundVisible && !isFullBleedVideo && solidSurface.luminance() > 0.5f

    // The player paints its own surface edge to edge, so the system bar icons have to
    // follow that surface instead of the app theme: in a light theme the theme's dark
    // icons sat on dark artwork and vanished (#1011). playerForeground is the colour this
    // screen already draws its own text in, so it is the honest signal. The theme owns the
    // window write; this only states what the visible surface needs, which is why a theme
    // update mid-track no longer reverts the icons.
    DisposableEffect(playerForeground) {
        SystemBarIconAppearance.darkIconsOverride.value = playerForeground.luminance() < 0.5f
        onDispose { SystemBarIconAppearance.darkIconsOverride.value = null }
    }

    fun Modifier.playerVerticalSwipe(enabled: Boolean): Modifier = if (!enabled) this else pointerInput(track.videoId, track.title, currentTab, dismissFlingVelocity) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val velocityTracker = VelocityTracker()
            velocityTracker.addPointerInputChange(down)
            var slopX = 0f
            var slopY = 0f
            var dragging = false
            var drivingHostDismiss = false
            var completed = false
            val directDismissStart = latestOnDismissDragStart
            val directDismissDelta = latestOnDismissDragDelta
            val directDismissEnd = latestOnDismissDragEnd
            val canDirectDismiss = currentTab != FullPlayerTab.QUEUE &&
                directDismissStart != null && directDismissDelta != null && directDismissEnd != null
            try {
                while (true) {
                    // Final pass: a child that scrolled with this move (the lyrics list)
                    // has consumed it by now, and then the gesture stays the child's.
                    val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                    velocityTracker.addPointerInputChange(change)
                    if (!change.pressed) {
                        completed = true
                        break
                    }
                    val delta = change.positionChange()
                    val dy = delta.y
                    if (!dragging) {
                        if (change.isConsumed) return@awaitEachGesture
                        slopX += delta.x
                        slopY += dy
                        val touchSlop = viewConfiguration.touchSlop
                        if (abs(slopX) < touchSlop && abs(slopY) < touchSlop) continue
                        // Let horizontal gestures (e.g. artwork swipe) pass through untouched.
                        if (abs(slopX) > abs(slopY)) return@awaitEachGesture
                        dragging = true
                        if (canDirectDismiss && slopY > 0f) {
                            drivingHostDismiss = true
                            directDismissStart?.invoke()
                            val initialDelta = (slopY - touchSlop).coerceAtLeast(0f)
                            if (initialDelta > 0f) directDismissDelta?.invoke(initialDelta)
                            change.consume()
                            continue
                        }
                        isDismissDragging = true
                    }
                    if (drivingHostDismiss) {
                        directDismissDelta?.invoke(dy)
                        change.consume()
                    } else {
                        val updatedDrag = if (currentTab != FullPlayerTab.NOW_PLAYING) {
                            (dismissDragY + dy).coerceAtLeast(0f)
                        } else {
                            dismissDragY + dy
                        }
                        if (updatedDrag != dismissDragY) change.consume()
                        dismissDragY = updatedDrag
                    }
                }
            } finally {
                if (drivingHostDismiss) {
                    // Cancelled drags (e.g. track/tab change mid-gesture) must settle open without firing release actions.
                    directDismissEnd?.invoke(if (completed) velocityTracker.calculateVelocity().y else 0f, completed)
                } else if (dragging) {
                    isDismissDragging = false
                    var collapsing = false
                    if (completed) {
                        val velocityY = velocityTracker.calculateVelocity().y
                        val fastDown = velocityY > dismissFlingVelocity
                        when {
                            currentTab == FullPlayerTab.QUEUE && (dismissDragY > swipeThreshold || (fastDown && dismissDragY > 0f)) ->
                                latestOnTabChange(FullPlayerTab.NOW_PLAYING)
                            currentTab == FullPlayerTab.NOW_PLAYING && dismissDragY < -swipeThreshold ->
                                latestOnTabChange(FullPlayerTab.QUEUE)
                            dismissDragY > swipeThreshold || (fastDown && dismissDragY > 0f) -> {
                                collapsing = true
                                latestOnCollapse()
                            }
                        }
                    }
                    // Collapsing keeps the dragged offset: the close morph carries
                    // the player away from there instead of it springing back first.
                    if (!collapsing) dismissDragY = 0f
                }
            }
        }
    }

    // Unconditional remember keeps composition stable; usage gated by glass flag.
    // Single backdrop, sibling source below — never nest glass or live TextureView inside its capture.
    val playerBackdrop = rememberLayerBackdrop()
    val fullGlass = (LocalLiquidGlass.current || (nowPlayingMediaGlassEnabled && mediaBackgroundVisible)) &&
        isDeviceGlassCapable()

    if (videoFullscreenActive) {
        PredictiveBackScreen(
            enabled = isOpen,
            backgroundColor = Color.Transparent,
            resetKey = videoFullscreenActive,
            onBack = { isVideoFullscreen = false },
        ) {
            SupportPromptArtwork(Modifier.fillMaxSize(), accent = ambientColor) {
                FullscreenLandscapeVideoStage(
                    track = track,
                    musicPlayer = player,
                    onMinimize = { isVideoFullscreen = false },
                    onCloseVideo = { changeVideoMode(false) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        return
    }
    val isControlsTranslucent = fullGlass || !hasTonalControls || mediaBackgroundVisible
    val controlSurface = if (isMonetColorsBg) monetColorsSurface else solidSurface
    val solidButtonTargetContainer = when {
        hasTonalControls -> if (controlSurface.luminance() > 0.35f) {
            lerp(controlSurface, Color.Black, 0.28f)
        } else {
            lerp(controlSurface, activePaletteScheme.surfaceContainerLowest, 0.46f)
        }
        else -> lerp(activePaletteScheme.surfaceContainerHigh, activePaletteScheme.primaryContainer, 0.72f)
    }
    val solidButtonContainerColor by animateColorAsState(
        targetValue = solidButtonTargetContainer,
        animationSpec = tween(500),
        label = "solidButtonContainer",
    )
    val solidButtonContentColor = if (hasTonalControls && controlSurface.luminance() > 0.35f) {
        Color.White
    } else {
        activePaletteScheme.onPrimaryContainer
    }
    MaterialTheme(colorScheme = playerScheme) {
    CompositionLocalProvider(
        LocalLiquidGlass provides fullGlass,
        LocalLiquidGlassBackdrop provides if (fullGlass) playerBackdrop else null,
        LocalLiquidGlassClearControls provides fullGlass,
        LocalLiquidGlassMediaBackdrop provides mediaBackgroundVisible,
        LocalLiquidGlassOverlayBackdrop provides if (fullGlass) playerBackdrop else null,
        LocalIsDarkTheme provides !isThemeLight,
        LocalPlayerForeground provides playerForeground,
        // The full-bleed hero covers the top. The utility rail still sits over the
        // same bottom scrim even when the header uses white artwork controls.
        LocalSelectedUtility provides if (com.lastwave.app.ui.skin.LocalSkin.current == null && !mediaBackgroundVisible) {
            selectedUtility(controlSurface, activePaletteScheme.primary, LocalIosTheme.current, isSolidBg, isMonetColorsBg)
        } else null,
        LocalMonetUtilitySurface provides when {
            monetColorsBackgroundVisible -> monetColorsSurface
            solidBackgroundVisible && LocalIosTheme.current && com.lastwave.app.ui.skin.LocalSkin.current == null -> solidSurface
            else -> null
        },
        LocalPlayerButtonContainer provides if (!isControlsTranslucent) solidButtonContainerColor else null,
        LocalPlayerButtonContent provides if (!isControlsTranslucent) solidButtonContentColor else null,
        LocalCanvasMotionSource provides if (canvasMotionVisible || isFullBleedVideo) canvasMotionSource else null,
        LocalPlayerLikeMotion provides likeMotion,
        LocalLyricsAlignment provides LyricsAlignment(lyricsCentered, onSetLyricsCentered),
        LocalLyricsStyleState provides LyricsStyleState(lyricsStyle, onSetLyricsStyle),
    ) {
    Surface(
        color = when {
            isSolidBg -> solidSurface
            isMonetColorsBg -> monetColorsSurface
            else -> MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = shownDismissY.coerceAtLeast(0f)
                val playerHeight = size.height.coerceAtLeast(1f)
                alpha = (1f - shownDismissY.coerceAtLeast(0f) / (playerHeight * 1.5f)).coerceIn(0.72f, 1f)
            }
            // Lyrics & queue too: their lists claim vertical drags first, so swiping
            // down anywhere else (top header, art pane, empty state, controls)
            // navigates back / closes the player.
            .playerVerticalSwipe(enabled = true)
            .onFocusChanged {
                if (it.hasFocus && currentTab == FullPlayerTab.NOW_PLAYING) headerControlsInteraction++
            }
            .onPreviewKeyEvent {
                if (currentTab == FullPlayerTab.NOW_PLAYING) headerControlsInteraction++
                false
            }
            .pointerInput(track.videoId, track.title, currentTab) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (currentTab == FullPlayerTab.NOW_PLAYING) headerControlsInteraction++
                }
            },
    ) {
        var heroRootCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { heroRootCoords = it },
        ) {
            val bgWidth = constraints.maxWidth.toFloat()
            val bgHeight = constraints.maxHeight.toFloat()
            // The classic sleeve begins about one eighth down the *whole* player.
            // Subtract the same safe inset and header that the content consumes.
            val headerBottom = WindowInsets.safeDrawing.union(WindowInsets.statusBarsIgnoringVisibility)
                .asPaddingValues().calculateTopPadding() + 58.dp
            val sleeveInset = (maxHeight * 0.1265f - headerBottom).coerceAtLeast(6.dp)
            val bgMaxDimension = maxOf(bgWidth, bgHeight, 1f)
            val density = LocalDensity.current
            val canvasGradientEffect = remember(liveCanvasGradientBlur, bgHeight, density) {
                if (liveCanvasGradientBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    canvasGradientBlur(radius = with(density) { 28.dp.toPx() }, height = bgHeight)
                } else null
            }
            var heroBottomPx by remember { mutableFloatStateOf(0f) }
            var heroTopPx by remember { mutableFloatStateOf(0f) }

            val isLyricsTab = currentTab == FullPlayerTab.LYRICS
            val showLyricsFluid = nowPlayingBackgroundStyle == NowPlayingBackgroundStyle.FLUID && rotatingBackgroundEnabled
            val beatSyncActive = showLyricsFluid && fluidBeatSyncEnabled &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isFluidSupported()
            val mediaContrast = remember {
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.32f),
                    0.32f to Color.Black.copy(alpha = 0.16f),
                    0.62f to Color.Black.copy(alpha = 0.40f),
                    0.80f to Color.Black.copy(alpha = 0.68f),
                    1f to Color.Black.copy(alpha = 0.90f),
                )
            }
            val queueOpen = currentTab == FullPlayerTab.QUEUE
            var queueExitedByPredictiveBack by remember { mutableStateOf(false) }
            val queueTransition = updateTransition(queueOpen, label = "queueOverlay")
            LaunchedEffect(queueOpen, queueTransition.currentState) {
                if (queueOpen || !queueTransition.currentState) queueExitedByPredictiveBack = false
            }
            val heroAlpha by animateFloatAsState(
                targetValue = if (currentTab == FullPlayerTab.NOW_PLAYING && !supportArtworkVisible) 1f else 0f,
                animationSpec = if (queueExitedByPredictiveBack && currentTab == FullPlayerTab.NOW_PLAYING) {
                    snap()
                } else {
                    tween(280, easing = FastOutSlowInEasing)
                },
                label = "heroAlpha",
            )
            val heroHeight = with(LocalDensity.current) {
                val measured = if (heroBottomPx > 0f) heroBottomPx else bgHeight * 0.54f
                maxOf(measured, minOf(bgWidth, bgHeight * 0.85f)).toDp()
            }
            val heroBottomScrim = when {
                isSolidBg && !mediaBackgroundVisible -> solidSurface
                isMonetColorsBg && !mediaBackgroundVisible -> monetColorsSurface
                else -> Color.Black
            }
            val lyricsArtBlur = animateFloatAsState(
                targetValue = if (playerLyricsActive && currentTab == FullPlayerTab.NOW_PLAYING) 1f else 0f,
                animationSpec = tween(320),
                label = "playerLyricsArtBlur",
            )
            val lyricsAreaBlurCache = remember {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LyricsAreaBlurCache() else null
            }
            val canvasAreaBlurCache = remember {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LyricsAreaBlurCache() else null
            }
            val lyricsArtBlurModifier = remember(lyricsAreaBlurCache) {
                Modifier.graphicsLayer {
                    val radius = 6.dp.toPx() * lyricsArtBlur.value
                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        lyricsAreaBlurCache?.get(radius, heroTopPx, heroBottomPx, feather = 24.dp.toPx())
                    } else null
                }
            }

            @Composable
            fun BoxScope.PlayerBackgroundLayer(preview: Boolean = false) {
                val bgMedia = !preview && mediaBackgroundVisible
                val bgLyrics = !preview && isLyricsTab
                val bgFluid = !preview && showLyricsFluid
                val bgBeatSync = !preview && beatSyncActive
                val bgHeroAlpha = if (preview) 1f else heroAlpha
                if (!bgMedia && !isMonetBg && !isMonetColorsBg && !isSolidBg) {
                FluidArtworkBackground(
                    track = track,
                    // Full-screen artwork fades into this background; only the queue hides it.
                    isPlaying = !preview && state.isPlaying && !queueOpen,
                    modifier = Modifier.fillMaxSize(),
                    extraBlur = false,
                    rotatingBackgroundEnabled = bgFluid,
                    lyricsRotatingBackgroundEnabled = bgFluid,
                    fluidBeatSyncEnabled = bgBeatSync,
                    fallback = {
                        val staticBlurTransform = remember(bgLyrics) {
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                                listOf(
                                    BlurTransformation(
                                        radius = if (bgLyrics) 25 else 18,
                                        maxDimension = 100,
                                    )
                                )
                            } else {
                                emptyList()
                            }
                        }
                        PlayerArtwork(
                            track = track,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.35f
                                    scaleY = 1.35f
                                    alpha = 0.9f
                                }
                                .then(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        if (bgLyrics) {
                                            Modifier.blur(36.dp)
                                        } else {
                                            Modifier.blur(20.dp)
                                        }
                                    } else {
                                        Modifier
                                    }
                                ),
                            corner = 0.dp,
                            decodeSizePx = 200,
                            transformations = staticBlurTransform,
                        )
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (bgLyrics) 0.40f else 0.52f)))
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        0f to ambientColor.copy(alpha = 0.58f),
                                        0.45f to ambientColor.copy(alpha = 0.22f),
                                        1f to Color.Transparent,
                                        center = androidx.compose.ui.geometry.Offset(bgWidth * 0.25f, bgHeight * 0.20f),
                                        radius = bgMaxDimension * 0.85f,
                                    )
                                )
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        0f to ambientColor.copy(alpha = 0.52f),
                                        0.50f to ambientColor.copy(alpha = 0.20f),
                                        1f to Color.Transparent,
                                        center = androidx.compose.ui.geometry.Offset(bgWidth * 0.88f, bgHeight * 0.65f),
                                        radius = bgMaxDimension * 0.78f,
                                    )
                                )
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        0f to ambientColor.copy(alpha = 0.42f),
                                        0.55f to ambientColor.copy(alpha = 0.14f),
                                        1f to Color.Transparent,
                                        center = androidx.compose.ui.geometry.Offset(bgWidth * 0.15f, bgHeight * 0.82f),
                                        radius = bgMaxDimension * 0.70f,
                                    )
                                )
                        )
                    }
                )
            }
            if (bgMedia) {
                PlayerArtwork(
                    track = track,
                    modifier = Modifier.fillMaxSize(),
                    corner = 0.dp,
                    decodeSizePx = 100,
                    transformations = remember { listOf(BlurTransformation(radius = 18, maxDimension = 100)) },
                )
                Box(Modifier.fillMaxSize().background(mediaContrast))
            }
                if (!bgMedia && isMonetBg) {
                    Box(Modifier.fillMaxSize().background(monetScheme.surfaceContainerLowest))
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    0f to monetScheme.primaryContainer.copy(alpha = 0.72f),
                                    0.55f to monetScheme.primary.copy(alpha = 0.24f),
                                    1f to Color.Transparent,
                                    center = Offset(bgWidth * 0.20f, bgHeight * 0.18f),
                                    radius = bgMaxDimension * 0.90f,
                                )
                            )
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    0f to monetScheme.primaryContainer.copy(alpha = 0.62f),
                                    0.55f to monetScheme.primaryContainer.copy(alpha = 0.22f),
                                    1f to Color.Transparent,
                                    center = Offset(bgWidth * 0.85f, bgHeight * 0.68f),
                                    radius = bgMaxDimension * 0.85f,
                                )
                            )
                    )
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (bgLyrics) 0.24f else 0.14f)))
                } else if (!bgMedia && isMonetColorsBg) {
                    Box(Modifier.fillMaxSize().background(monetColorsSurface))
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    0f to monetScheme.secondaryContainer.copy(alpha = 0.22f),
                                    0.65f to Color.Transparent,
                                    center = Offset(bgWidth * 0.22f, bgHeight * 0.20f),
                                    radius = bgMaxDimension * 0.85f,
                                )
                            )
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    0f to monetScheme.tertiaryContainer.copy(alpha = 0.16f),
                                    0.65f to Color.Transparent,
                                    center = Offset(bgWidth * 0.85f, bgHeight * 0.78f),
                                    radius = bgMaxDimension * 0.80f,
                                )
                            )
                    )
                } else if (!bgMedia && isSolidBg) {
                    Box(Modifier.fillMaxSize().background(solidSurface))
                } else if (!bgMedia) {
                    // Lyrics keep the same accent as the player as their ambient orbs drift.
                    if (bgFluid) {
                        LyricsDynamicAmbientBackdrop(
                            isLyricsTab = bgLyrics,
                            lyricsState = lyricsState,
                            progressState = progressState,
                            lyricsOffsetMs = lyricsOffsetMs,
                            ambientColor = ambientColor,
                            bgWidth = bgWidth,
                            bgHeight = bgHeight,
                            bgMaxDimension = bgMaxDimension,
                        )
                    }
                    // Beat sync skips both, as Lyra does: its shader already dims the flow.
                    if (!bgBeatSync) {
                        // Contrast scrim gradient (ensures text & controls are clear while preserving vibrant colors).
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.00f to Color.Black.copy(alpha = 0.35f),
                                        0.28f to Color.Black.copy(alpha = 0.15f),
                                        0.65f to Color.Black.copy(alpha = 0.40f),
                                        1.00f to Color.Black.copy(alpha = 0.72f),
                                    )
                                )
                        )
                        // Subtle edge vignette
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        0f to Color.Transparent,
                                        0.65f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.30f),
                                        center = androidx.compose.ui.geometry.Offset(
                                            bgWidth * 0.50f,
                                            bgHeight * 0.40f,
                                        ),
                                        radius = bgMaxDimension * 0.80f,
                                    ),
                                ),
                        )
                    }
                }
                if ((fullGlass || preview) && showFullBleed) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .height(heroHeight),
                    ) {
                        StaticArtworkHero(
                            name = track.title,
                            artist = track.artist,
                            embeddedUrl = track.artworkUrl,
                            resolvedUrl = resolvedAmbientUrl,
                            bottomFade = 0.38f,
                            alpha = bgHeroAlpha,
                            modifier = Modifier.fillMaxSize().then(lyricsArtBlurModifier),
                        )
                    }
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer { alpha = bgHeroAlpha }
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.62f),
                                    0.12f to Color.Black.copy(alpha = 0.48f),
                                    0.44f to Color.Transparent,
                                    0.62f to heroBottomScrim.copy(alpha = 0.24f),
                                    0.80f to heroBottomScrim.copy(alpha = 0.48f),
                                    1f to heroBottomScrim.copy(alpha = 0.72f),
                                )
                            )
                    )
                }
            }

            // Glass needs the artwork beneath the scrims to retain its colours.
            // Capture only backgrounds; controls and live video remain siblings.
            Box(Modifier.matchParentSize().liquidGlassSource(if (fullGlass) playerBackdrop else null)) {
                PlayerBackgroundLayer(preview = false)
            }
            // Gradient mode blurs the live video below; a sampled backdrop trails it by 320 ms
            // and TextureView readbacks can stall playback on the UI thread.
            if (canvasMotionVisible && !liveCanvasGradientBlur) {
                CanvasMotionBackdrop(
                    source = canvasMotionSource,
                    isPlaying = state.isPlaying && windowActive && !dismissPaused,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(mediaContrast))
            }
            if (showFullBleed) {
                val isTallCanvas = remember(activeCanvas, canvasAspect, canvasGradientBlurEnabled) {
                    if (canvasGradientBlurEnabled || activeCanvas == null) false
                    else if (canvasAspect > 0f) {
                        canvasAspect <= 0.72f
                    } else {
                        activeCanvas.source == com.lastwave.app.data.canvas.CanvasSource.SPOTIFY
                    }
                }
                val heroCover =
                    if (canvasCover >= 0.95f) 0f else (1f - canvasCover).coerceIn(0f, 1f)
                if (!fullGlass || activeCanvas != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .height(heroHeight),
                    ) {
                        StaticArtworkHero(
                            name = track.title,
                            artist = track.artist,
                            embeddedUrl = track.artworkUrl,
                            resolvedUrl = resolvedAmbientUrl,
                            bottomFade = 0.38f,
                            alpha = heroAlpha * heroCover,
                            modifier = Modifier.fillMaxSize().then(lyricsArtBlurModifier),
                        )
                    }
                }
                if (activeCanvas != null) {
                    if (isTallCanvas || liveCanvasGradientBlur) {
                        CanvasArtworkPlayer(
                            canvas = activeCanvas,
                            isPlaying = state.isPlaying,
                            contentMode = CanvasContentMode.CROP,
                            alignPortraitTop = true,
                            bottomFade = if (liveCanvasGradientBlur) 0f else 0.42f,
                            presentationAlpha = { heroAlpha },
                            onCoverChanged = { canvasCover = it },
                            onAspectRatioChanged = { canvasAspect = it },
                            pausedForTransition = !isOpen || dismissPaused || currentTab != FullPlayerTab.NOW_PLAYING,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                if (liveCanvasGradientBlur) {
                                    renderEffect = canvasGradientEffect
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val baseRadius = 28.dp.toPx()
                                    val extraRadius = 6.dp.toPx() * lyricsArtBlur.value
                                    renderEffect = canvasAreaBlurCache?.get(
                                        radius = baseRadius + extraRadius,
                                        top = if (extraRadius > 0.5f && heroBottomPx > heroTopPx) heroTopPx else size.height * 0.48f,
                                        bottom = size.height * 1.5f,
                                        feather = size.height * 0.20f,
                                    )
                                }
                            },
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .height(heroHeight),
                        ) {
                            CanvasArtworkPlayer(
                                canvas = activeCanvas,
                                isPlaying = state.isPlaying,
                                contentMode = CanvasContentMode.CROP,
                                alignPortraitTop = true,
                                bottomFade = 0.38f,
                                presentationAlpha = { heroAlpha },
                                onCoverChanged = { canvasCover = it },
                                onAspectRatioChanged = { canvasAspect = it },
                                pausedForTransition = !isOpen || dismissPaused || currentTab != FullPlayerTab.NOW_PLAYING,
                                modifier = Modifier.fillMaxSize().then(lyricsArtBlurModifier),
                            )
                        }
                    }
                }
                if (!fullGlass || activeCanvas != null) {
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer { alpha = heroAlpha }
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.62f),
                                    0.12f to Color.Black.copy(alpha = 0.48f),
                                    0.44f to Color.Transparent,
                                    0.62f to heroBottomScrim.copy(alpha = 0.24f),
                                    0.80f to heroBottomScrim.copy(alpha = 0.48f),
                                    1f to heroBottomScrim.copy(alpha = 0.72f),
                                )
                            )
                    )
                }
            }

            // Player Lyrics puts white text over the art: a scrim keeps it
            // legible without hiding what plays behind. Read only in draw.
            val playerLyricsScrim = animateFloatAsState(
                targetValue = when {
                    !playerLyricsActive || currentTab != FullPlayerTab.NOW_PLAYING -> 0f
                    solidBackgroundVisible && isThemeLight -> 0f
                    // A moving canvas behind text needs a little more than a still cover.
                    showFullBleed -> if (activeCanvas != null) 0.58f else 0.5f
                    else -> 0.2f
                },
                animationSpec = tween(320),
                label = "playerLyricsScrim",
            )
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = playerLyricsScrim.value) })
            // Bottom inset is applied per tab below, so the queue can run under the gesture pill.
            val showError = state.error != null && !lyricsFullscreen
            // One edge-to-edge surface behind the title, controls and rows. The captured
            // artwork layer above is a sibling, so the queue never samples its own blur.
            val queueSurface = if (hasTonalControls) controlSurface else playerScheme.surfaceContainer
            // Reuse the actual glass render on the moving card. A second blur would
            // sample different artwork as the card translates and changes scale.
            val queueGlass = if (fullGlass && playerBackdrop != null && (queueOpen || queueTransition.currentState)) {
                rememberGraphicsLayer()
            } else null
            if (queueOpen && queueGlass != null) {
                // Record at (0, 0) without painting onto the root canvas so the moving
                // Queue card owns every pixel during predictive back.
                Box(
                    Modifier.matchParentSize()
                        .drawWithContent {
                            queueGlass.record(this, layoutDirection, size.toIntSize()) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        .floatingGlass(androidx.compose.ui.graphics.RectangleShape, playerBackdrop, queueSurface),
                )
            }
            val queueInsets = WindowInsets.safeDrawing.union(WindowInsets.statusBarsIgnoringVisibility)
                .union(WindowInsets.navigationBarsIgnoringVisibility)
            val bottomInset = (if (queueOpen) queueInsets else WindowInsets.safeDrawing)
                .asPaddingValues().calculateBottomPadding()
            val tabBottomInset = if (showError) 0.dp else bottomInset
            @Composable
            fun PlayerHeader(tab: FullPlayerTab) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isTabletLandscape) {
                                    Modifier.widthIn(max = 1200.dp).fillMaxWidth()
                                } else {
                                    Modifier.adaptiveContentWidth(maxWidth = 640.dp)
                                }
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .padding(horizontal = when {
                                    isTabletLandscape -> 32.dp
                                    (showModeSwitch && tab == FullPlayerTab.NOW_PLAYING) && isFullBleedVideo && configuration.screenWidthDp < 360 -> 8.dp
                                    else -> 20.dp
                                })
                                .playerVerticalSwipe(enabled = tab == FullPlayerTab.QUEUE),
                        ) {
                            // FullPlayer sits on a dark blurred-artwork scrim in both light and
                            // dark mode, so foreground must use the white overlay palette â€”
                            // never MaterialTheme onSurface (near-black in light mode).
                            val headerBtnContainer = LocalPlayerButtonContainer.current
                            val headerBtnContent = LocalPlayerButtonContent.current
                            val headerBtnColor = headerBtnContainer
                                ?: if (isThemeLight) Color.Black.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.14f)
                            val headerBtnFg = headerBtnContent
                                ?: if (isThemeLight) Color(0xFF222226) else Color.White.copy(alpha = 0.94f)
                            LiquidGlassSurface(
                                onClick = hapticClick {
                                    if (tab != FullPlayerTab.NOW_PLAYING) {
                                        onTabChange(FullPlayerTab.NOW_PLAYING)
                                    } else {
                                        onCollapse()
                                    }
                                },
                                shape = CircleShape,
                                color = liquidGlassContainerColor(headerBtnColor),
                                contentColor = headerBtnFg,
                                glassModifier = Modifier.liquidGlassChrome(
                                    CircleShape,
                                    LocalLiquidGlass.current,
                                    LiquidGlassPreset.FloatingControls,
                                ),
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .size(44.dp),
                            ) {
                                Icon(
                                    if (tab != FullPlayerTab.NOW_PLAYING) Icons.Rounded.ArrowBack else Icons.Rounded.ExpandMore,
                                    if (tab != FullPlayerTab.NOW_PLAYING) textContext.getString(R.string.player_back_to_player) else textContext.getString(R.string.player_minimize_player),
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            if ((showModeSwitch && tab == FullPlayerTab.NOW_PLAYING)) {
                                SongVideoPillSwitcher(
                                    isVideoActive = showSyncedVideo,
                                    onModeChange = { changeVideoMode(it) },
                                    containerColor = headerBtnColor,
                                    contentColor = headerBtnFg,
                                    modifier = Modifier.align(Alignment.Center)
                                        .padding(horizontal = if (isFullBleedVideo) 96.dp else 48.dp),
                                )
                            } else {
                                Column(
                                    Modifier
                                        .align(Alignment.Center)
                                        .fillMaxWidth()
                                        .padding(horizontal = 96.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        when (tab) {
                                            FullPlayerTab.NOW_PLAYING -> textContext.getString(R.string.common_player_heading)
                                            FullPlayerTab.LYRICS -> textContext.getString(R.string.player_lyrics)
                                            FullPlayerTab.QUEUE -> textContext.getString(R.string.player_playing_queue)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isThemeLight) Color(0xFF222226) else Color.White.copy(alpha = 0.95f),
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.9.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (tab == FullPlayerTab.LYRICS) {
                                            textContext.getString(R.string.set_clarity_row, (track.title).toString(), (track.artist).toString())
                                        } else {
                                            state.sourceLabel.takeIf { it.isNotBlank() } ?: "LastWave"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isThemeLight) Color(0xFF444448) else Color.White.copy(alpha = 0.70f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.align(Alignment.CenterEnd),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (tab == FullPlayerTab.LYRICS && onSetLyricsOffsetMs != null) {
                                    LiquidGlassSurface(
                                        onClick = hapticClick { showLyricsOffsetDialog = true },
                                        shape = CircleShape,
                                        color = if (lyricsOffsetMs != 0L) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                        else liquidGlassContainerColor(headerBtnColor),
                                        contentColor = if (lyricsOffsetMs != 0L) MaterialTheme.colorScheme.primary else headerBtnFg,
                                        glassModifier = Modifier.liquidGlassChrome(
                                            CircleShape,
                                            LocalLiquidGlass.current,
                                            LiquidGlassPreset.FloatingControls,
                                        ),
                                        modifier = Modifier.size(44.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Timer,
                                            contentDescription = stringResource(R.string.player_lyrics_offset_cd),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                if (tab == FullPlayerTab.NOW_PLAYING && isFullBleedVideo) {
                                    LiquidGlassSurface(
                                        onClick = hapticClick { videoFullBleedOverride = false },
                                        shape = CircleShape,
                                        color = liquidGlassContainerColor(headerBtnColor),
                                        contentColor = headerBtnFg,
                                        glassModifier = Modifier.liquidGlassChrome(
                                            CircleShape,
                                            LocalLiquidGlass.current,
                                            LiquidGlassPreset.FloatingControls,
                                        ),
                                        modifier = Modifier.size(44.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.FullscreenExit,
                                            contentDescription = textContext.getString(R.string.player_minimize_video_to_16_9),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                LiquidGlassSurface(
                                    onClick = hapticClick { showTrackMenu = true },
                                    shape = CircleShape,
                                    color = liquidGlassContainerColor(headerBtnColor),
                                    contentColor = headerBtnFg,
                                    glassModifier = Modifier.liquidGlassChrome(
                                        CircleShape,
                                        LocalLiquidGlass.current,
                                        LiquidGlassPreset.FloatingControls,
                                    ),
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.MoreVert,
                                        textContext.getString(R.string.pd_song_options_cd),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
            }
            val nowPlaying: @Composable () -> Unit = {
                            if (isTabletLandscape) {
                                FullPlayerLandscape(
                                    track = track,
                                    state = state,
                                    player = player,
                                    progressState = progressState,
                                    lyricsState = lyricsState,
                                    lyricsOffsetMs = lyricsOffsetMs,
                                    nowPlayingMiniLyricsEnabled = nowPlayingMiniLyricsEnabled,
                                    showBestPartButton = showBestPartButton,
                                    seekbarStyle = seekbarStyle,
                                    nowPlayingDesign = nowPlayingDesign,
                                    wavySeekbarEnabled = wavySeekbarEnabled,
                                    showSleeveCanvas = showSleeveCanvas,
                                    canvas = activeCanvas ?: canvas,
                                    canvasFullBleed = canvasFullBleedEnabled,
                                    hideArtwork = isFullBleedVideo,
                                    ambientColor = ambientColor,
                                    isLiked = isLiked,
                                    onToggleLiked = onHeartClick,
                                    onDoubleTapLike = onArtworkLike,
                                    youTubeLiked = youTubeLiked,
                                    onToggleYouTubeLike = onToggleYouTubeLike,
                                    onOpenArtist = onOpenArtist,
                                    onTabChange = onTabChange,
                                    dismissPaused = dismissPaused,
                                    swipeThreshold = swipeThreshold,
                                    onOpenSignalPath = openBadge,
                                    autoMixUi = autoMixUi,
                                    onOpenAudioControls = { showAudioControls = true },
                                    isVideoActive = isVideoActive,
                                    onCloseVideo = { changeVideoMode(false) },
                                    onEnterFullscreen = { isVideoFullscreen = true },
                                    resolvedArtworkUrl = resolvedAmbientUrl,
                                )
                            } else {
                                // â”€â”€ Standard layout (lifted and balanced) â”€â”€â”€â”€â”€â”€
                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = if (isVideoActive) 0.dp else 20.dp)
                                        .padding(bottom = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    val compactSleeve = !showFullBleed && !isVideoActive && !isFullBleedVideo
                                    val compactJump = if (compactSleeve && !playerLyricsActive && showBestPartButton) {
                                        rememberBestPartAhead(track, lyricsState, progressState, lyricsOffsetMs)
                                    } else null
                                    val hasArtwork = !track.artworkUrl.isNullOrBlank() || !resolvedAmbientUrl.isNullOrBlank() || activeCanvas != null
                                    // Player Lyrics takes the sleeve's place and a video moves up. A
                                    // sleeve canvas stays composed, dimmed, so it keeps playing under
                                    // the lyrics instead of being disposed and restarted.
                                    val sleeveAlpha by animateFloatAsState(
                                        targetValue = when {
                                            isFullBleedVideo || (showFullBleed && hasArtwork) -> 0f
                                            playerLyricsActive && !isVideoActive -> if (showSleeveCanvas) 0.3f else 0f
                                            else -> 1f
                                        },
                                        animationSpec = tween(350),
                                        label = "sleeveAlpha",
                                    )
                                    val videoBias by animateFloatAsState(
                                        targetValue = if (playerLyricsActive) -1f else 0f,
                                        animationSpec = tween(320, easing = FastOutSlowInEasing),
                                        label = "videoBias",
                                    )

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

                                    SupportPromptArtwork(
                                        modifier = Modifier.fillMaxWidth().weight(1f),
                                        accent = ambientColor,
                                    ) {
                                    BoxWithConstraints(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .playerLikeArtwork()
                                            .onGloballyPositioned { coordinates ->
                                                val rootPos = coordinates.positionInRoot()
                                                artworkRootLeftPx[0] = rootPos.x
                                                // Measure in FullPlayer's own local coordinate space so parent
                                                // predictive-back scale/translation never shifts or stretches hero artwork.
                                                if (!latestPredictiveBackActive) {
                                                    val localY = heroRootCoords?.takeIf { it.isAttached }
                                                        ?.localPositionOf(coordinates, Offset.Zero)?.y
                                                        ?: return@onGloballyPositioned
                                                    val bottom = localY + coordinates.size.height
                                                    if (bottom > 0f && bottom != heroBottomPx) {
                                                        heroBottomPx = bottom
                                                    }
                                                    if (localY != heroTopPx) heroTopPx = localY
                                                }
                                            }
                                            .pointerInput(track.videoId, track.title, isVideoActive, isFullBleedVideo, playerLyricsActive) {
                                                // Lyric rows own taps in Player Lyrics: a double tap
                                                // there must not seek 5 s or like the song.
                                                if (isVideoActive || isFullBleedVideo || playerLyricsActive) return@pointerInput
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
                                                            if (!isDrag && change.isConsumed) break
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
                                                                    // The center third owns Like only. Clear any pending
                                                                    // side sequence so it can never complete a seek.
                                                                    lastTapSide = null
                                                                    lastTapTimestamp = 0L
                                                                    if (lastLikeTapTimestamp != 0L && now - lastLikeTapTimestamp < 450L) {
                                                                        lastLikeTapTimestamp = 0L
                                                                        onArtworkLike()
                                                                    } else {
                                                                        lastLikeTapTimestamp = now
                                                                    }
                                                                } else {
                                                                    // Preserve the existing edge double-tap seek behavior.
                                                                    // An edge tap cannot complete a center Like sequence.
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
                                        contentAlignment = if (isVideoActive) BiasAlignment(0f, videoBias) else BiasAlignment(0f, if (isTablet) -0.15f else -0.55f),
                                    ) {
                                        // Reserve the same caption slot whether a jump is available
                                        // or not. On short windows only the available height caps the square.
                                        val sizeLimit = if (isTablet) 460.dp else 370.dp
                                        val targetSize = (maxWidth - 6.dp).coerceIn(0.dp, sizeLimit)
                                        val coverTop = if (isTablet) {
                                            ((maxHeight - targetSize - 48.dp) * 0.425f).coerceAtLeast(6.dp)
                                        } else sleeveInset
                                        val artworkSize = if (compactSleeve) {
                                            val labelHeight = MaterialTheme.typography.labelLarge.lineHeight
                                            val captionRoom = if (labelHeight.isSp) {
                                                maxOf(46.dp, with(LocalDensity.current) { labelHeight.toDp() } + 22.dp)
                                            } else 46.dp
                                            minOf(targetSize, (maxHeight - coverTop - captionRoom).coerceAtLeast(0.dp))
                                        } else (minOf(maxWidth, maxHeight) - 6.dp).coerceIn(0.dp, sizeLimit)
                                        val sleevePosition = if (compactSleeve) {
                                            Modifier.align(Alignment.TopCenter).offset(y = coverTop)
                                        } else Modifier

                                        if (sleeveAlpha > 0.001f) {
                                            if (isVideoActive) {
                                                val videoGlowAlpha by animateFloatAsState(
                                                    targetValue = if (state.isPlaying) 0.55f else 0.25f,
                                                    animationSpec = tween(600),
                                                    label = "videoGlowAlpha",
                                                )
                                                // Ambient glow matching playing track colors behind the 16:9 video
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .aspectRatio(16f / 9f)
                                                        .graphicsLayer {
                                                             translationX = shownArtworkX * 0.7f
                                                             alpha = videoGlowAlpha * sleeveAlpha
                                                        }
                                                        .background(
                                                            Brush.radialGradient(
                                                                0.0f to ambientColor.copy(alpha = 0.50f),
                                                                0.60f to ambientColor.copy(alpha = 0.22f),
                                                                1.0f to Color.Transparent,
                                                            ),
                                                        ),
                                                )

                                                Surface(
                                                    shape = SkinCornerShape(0.dp),
                                                    color = Color.Black,
                                                    border = null,
                                                    tonalElevation = 0.dp,
                                                    shadowElevation = 0.dp,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .aspectRatio(16f / 9f)
                                                        .graphicsLayer {
                                                            translationX = shownArtworkX
                                                            rotationZ = shownArtworkX / 80f
                                                            alpha = sleeveAlpha
                                                        },
                                                ) {
                                                    SyncedCoverVideoPlayer(
                                                        track = track,
                                                        musicPlayer = player,
                                                        onCloseVideo = { changeVideoMode(false) },
                                                        onEnterFullscreen = { isVideoFullscreen = true },
                                                        onEnterPortraitFullscreen = { videoFullBleedOverride = true },
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            } else {
                                            val glowAlpha by animateFloatAsState(
                                                targetValue = if (state.isPlaying) 0.65f else 0.35f,
                                                animationSpec = tween(600),
                                                label = "artworkGlowAlpha",
                                            )
                                            Box(
                                                modifier = sleevePosition
                                                    .offset(y = if (compactSleeve) (-14).dp else 0.dp)
                                                    .size(artworkSize + 28.dp)
                                                    .graphicsLayer {
                                                        translationX = shownArtworkX * 0.7f
                                                        alpha = glowAlpha * sleeveAlpha
                                                    }
                                                    .background(
                                                        Brush.radialGradient(
                                                            0.0f to ambientColor.copy(alpha = 0.50f),
                                                            0.50f to ambientColor.copy(alpha = 0.22f),
                                                            1.0f to Color.Transparent,
                                                        ),
                                                        shape = CircleShape,
                                                    ),
                                            )

                                            val artworkPlayingScale by animateFloatAsState(
                                                targetValue = if (state.isPlaying) 1.0f else 0.88f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                                label = "artworkPlayingScale",
                                            )

                                            Surface(
                                                shape = SkinCornerShape(22.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f * sleeveAlpha),
                                                tonalElevation = 6.dp * sleeveAlpha,
                                                shadowElevation = if (state.isPlaying) 28.dp * sleeveAlpha else 12.dp * sleeveAlpha,
                                                modifier = sleevePosition
                                                    .size(artworkSize).testTag("player_sleeve")
                                                    .graphicsLayer {
                                                        scaleX = artworkPlayingScale
                                                        scaleY = artworkPlayingScale
                                                        translationX = shownArtworkX
                                                        rotationZ = shownArtworkX / 80f
                                                        alpha = sleeveAlpha
                                                    },
                                            ) {
                                                PlayerArtwork(
                                                    track = track,
                                                    modifier = Modifier.fillMaxSize(),
                                                    corner = 22.dp,
                                                    canvas = if (showSleeveCanvas) canvas else null,
                                                    isPlaying = state.isPlaying,
                                                    pausedForTransition = !isOpen || dismissPaused || currentTab != FullPlayerTab.NOW_PLAYING,
                                                    onAspectRatioChanged = { canvasAspect = it },
                                                )
                                            }
                                            if (compactSleeve && !playerLyricsActive) {
                                                BestPartButton(
                                                    track, lyricsState, progressState, lyricsOffsetMs, player::seekTo,
                                                    modifier = Modifier.align(Alignment.TopCenter)
                                                        .offset(y = coverTop + artworkSize + 2.dp),
                                                    bestPart = compactJump,
                                                    compact = true,
                                                )
                                            }
                                            }
                                        }

                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = playerLyricsActive,
                                            enter = fadeIn(tween(320, delayMillis = 60)) +
                                                scaleIn(tween(320, easing = FastOutSlowInEasing), initialScale = 0.96f),
                                            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.96f),
                                            modifier = Modifier
                                                .layout { measurable, constraints ->
                                                    // The lyric rows pad themselves 20 dp, as on the lyrics
                                                    // screen; bleed through this column's own 20 dp so the
                                                    // text sits at the same inset there and here.
                                                    val bleed = if (isVideoActive) 0 else 20.dp.roundToPx()
                                                    val width = constraints.maxWidth + bleed * 2
                                                    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                                                    layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
                                                }
                                                .fillMaxSize()
                                                // Below the 16:9 video, never over its controls.
                                                .padding(top = if (isVideoActive) maxWidth * 9f / 16f + 8.dp else 0.dp),
                                        ) {
                                            PlayerInlineLyrics(
                                                state = state,
                                                player = player,
                                                lyricsState = lyricsState,
                                                progressState = progressState,
                                                lyricsOffsetMs = lyricsOffsetMs,
                                                fontScale = playerLyricsUi.fontScale,
                                                subLines = playerLyricsUi.subLines,
                                                secondarySubLines = playerLyricsUi.secondarySubLines,
                                                displayMode = playerLyricsUi.displayMode,
                                                onRetry = onRetryLyrics,
                                                modifier = Modifier.fillMaxSize(),
                                                accentColor = ambientColor,
                                                onLongClickShare = { playerLyricsUi.shareRequestLineIndex = it },
                                            )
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
                                                                contentDescription = stringResource(R.string.player_seek_back_cd),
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
                                                                contentDescription = stringResource(R.string.player_seek_fwd_cd),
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
                                    val showMiniLyricsSlot = nowPlayingMiniLyricsEnabled && !playerLyricsActive
                                    val sleeveGap = if (compactSleeve || showMiniLyricsSlot) 4.dp else 8.dp
                                    val controlLift = sleeveGap + if (canvasFullBleedEnabled) 0.dp else 24.dp
                                    // Reserve the transport lift in measurement so the title clears the sleeve.
                                    Spacer(Modifier.height(if (compactSleeve) 0.dp else sleeveGap))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = if (isVideoActive) 20.dp else 0.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().then(
                                            if (compactSleeve) Modifier else Modifier.offset(y = -controlLift)
                                        ),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                    val inlineBadge = compactSleeve || seekbarStyle != SeekbarStyle.WAVEFORM &&
                                        seekbarStyle != SeekbarStyle.WAVY &&
                                        !wavySeekbarEnabled &&
                                        LocalIosTheme.current &&
                                        com.lastwave.app.ui.skin.LocalSkin.current == null
                                    // Keep the sleeve and transport constraints stable. Move only the
                                    // caption-to-badge column, including its hit targets, at placement time.
                                    val lift = animateDpAsState(
                                        when {
                                            !compactSleeve || playerLyricsActive -> 0.dp
                                            compactJump != null -> 4.dp
                                            showMiniLyricsSlot -> 28.dp
                                            else -> 36.dp
                                        },
                                        animationSpec = if (motion && !reduceMotion) tween(240) else snap(),
                                        label = "Sleeve metadata",
                                    )
                                    Column(
                                        Modifier.fillMaxWidth().offset { IntOffset(0, -lift.value.roundToPx()) },
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                    if (!compactSleeve && !playerLyricsActive && !isVideoActive && showBestPartButton) {
                                        BestPartButton(
                                            track = track,
                                            lyricsState = lyricsState,
                                            progressState = progressState,
                                            lyricsOffsetMs = lyricsOffsetMs,
                                            onSeek = player::seekTo,
                                            // Floats over the artwork's lower edge, so nothing moves when it comes and goes.
                                            modifier = Modifier.layout { measurable, constraints ->
                                                val pill = measurable.measure(constraints.copy(minHeight = 0))
                                                layout(pill.width, 0) { pill.placeRelative(0, -pill.height) }
                                            },
                                        )
                                    }
                                    NowPlayingMiniLyrics(
                                        enabled = showMiniLyricsSlot,
                                        compact = compactSleeve,
                                        trackKey = lyricsTrackKey(track),
                                        lyricsState = lyricsState,
                                        progressState = progressState,
                                        isPlaying = state.isPlaying && !state.isBuffering,
                                        playbackSpeed = state.speed,
                                        lyricsOffsetMs = lyricsOffsetMs,
                                        onOpenFullLyrics = { onTabChange(FullPlayerTab.LYRICS) },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                    )
                                    if (compactSleeve && !showMiniLyricsSlot) {
                                        Spacer(Modifier.height(compactPreviewHeight()))
                                    } else if (showMiniLyricsSlot && !compactSleeve) {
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
                                                    style = if (LocalIosTheme.current) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall.copy(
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
                                            Spacer(Modifier.height(if (compactSleeve) 2.dp else 4.dp))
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
                                                            fontWeight = if (LocalIosTheme.current) FontWeight.Normal else FontWeight.Medium,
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

                                        Spacer(Modifier.width(12.dp))

                                        // Player Lyrics swaps Like + Lyrics for the lyrics screen's Full Screen + options pair.
                                        AnimatedContent(
                                            targetState = playerLyricsActive,
                                            transitionSpec = {
                                                (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.85f)) togetherWith
                                                    (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.85f))
                                            },
                                            contentAlignment = Alignment.CenterEnd,
                                            label = "playerTitleActions",
                                        ) { lyricsActions ->
                                            if (lyricsActions) {
                                                PlayerLyricsActions(
                                                    ui = playerLyricsUi,
                                                    lyricsState = lyricsState,
                                                    track = track,
                                                    progressState = progressState,
                                                    lyricsOffsetMs = lyricsOffsetMs,
                                                    resolvedArtworkUrl = resolvedAmbientUrl,
                                                    primaryColor = ambientColor,
                                                    onOpenFullLyrics = { onTabChange(FullPlayerTab.LYRICS) },
                                                    onLyricsFontScaleChange = onSetLyricsFontScale ?: {},
                                                    onOpenLyricsOffset = { showLyricsOffsetDialog = true },
                                                    lyricsProviderStatuses = lyricsProviderStatuses,
                                                    onProbeLyricsProviders = onProbeLyricsProviders,
                                                    onSelectLyricsProvider = onSelectLyricsProvider,
                                                    onTryAnotherLyricsSource = onTryAnotherLyricsSource,
                                                )
                                            } else Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                PlayerLikeButton(
                                                    liked = isLiked,
                                                    onClick = onHeartClick,
                                                    size = 48.dp,
                                                )
                                                val lyricsInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                                                val isLyricsPressed by lyricsInteraction.collectIsPressedAsState()
                                                val lyricsScale by animateFloatAsState(
                                                    targetValue = if (isLyricsPressed) 0.82f else 1.0f,
                                                    animationSpec = ExpressiveMotion.spatialSpring(),
                                                    label = "lyricsScale",
                                                )
                                                val lyricsContainer = LocalPlayerButtonContainer.current
                                                val lyricsContent = LocalPlayerButtonContent.current
                                                LiquidGlassSurface(
                                                    glassModifier = Modifier.liquidGlassChrome(CircleShape, LocalLiquidGlass.current, LiquidGlassPreset.PlayerControls, interactionSource = lyricsInteraction),
                                                    onClick = hapticClick { onPlayerLyricsChange(true) },
                                                    interactionSource = lyricsInteraction,
                                                    shape = CircleShape,
                                                    color = liquidGlassContainerColor(lyricsContainer ?: playerForeground.copy(alpha = 0.14f)),
                                                    contentColor = (lyricsContent ?: playerForeground).copy(alpha = 0.90f),
                                                    tonalElevation = 0.dp,
                                                    shadowElevation = 0.dp,
                                                    modifier = Modifier
                                                        .size(46.dp)
                                                        .graphicsLayer {
                                                            scaleX = lyricsScale
                                                            scaleY = lyricsScale
                                                        },
                                                ) {
                                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Rounded.FormatQuote,
                                                            contentDescription = stringResource(R.string.player_show_lyrics_cd),
                                                            modifier = Modifier.size(24.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (!compactSleeve) Spacer(Modifier.height(10.dp))
                                    SeekBar(
                                        progressState = progressState,
                                        isPlaying = state.isPlaying,
                                        trackKey = track.videoId ?: "${track.artist}|${track.title}",
                                        seekbarStyle = seekbarStyle,
                                        wavyEnabled = wavySeekbarEnabled,
                                        onSeek = player::seekTo,
                                        isTranslucent = isControlsTranslucent || showFullBleed,
                                        fallbackDurationMs = track.durationMs ?: state.durationMs,
                                        primaryColor = ambientColor,
                                        secondaryColor = ambientColor,
                                        tertiaryColor = ambientColor,
                                        telemetry = state.deckBlendTelemetry,
                                        compactSleeve = compactSleeve,
                                        centerBadge = if (inlineBadge) {
                                            {
                                                AppleMusicQualityBadge(
                                                    state = state,
                                                    signalPathFlow = player.signalPath,
                                                    isTranslucent = isControlsTranslucent || showFullBleed,
                                                    autoMixUi = autoMixUi,
                                                    progressState = progressState,
                                                    onClick = openBadge,
                                                )
                                            }
                                        } else null,
                                    )
                                    if (!inlineBadge) {
                                        Spacer(Modifier.height(0.dp))
                                        AppleMusicQualityBadge(
                                            state = state,
                                            signalPathFlow = player.signalPath,
                                            isTranslucent = isControlsTranslucent || showFullBleed,
                                            autoMixUi = autoMixUi,
                                            progressState = progressState,
                                            onClick = openBadge,
                                            modifier = Modifier.offset(y = (-8).dp),
                                        )
                                    }
                                    }
                                    Spacer(Modifier.height(if (!compactSleeve && inlineBadge) 18.dp else 6.dp))
                                    Box(Modifier.testTag("player_transport")) {
                                        MainControls(state, player, isTranslucent = isControlsTranslucent, design = nowPlayingDesign)
                                    }
                                    }
                                    Spacer(Modifier.height(14.dp + if (compactSleeve) controlLift else 0.dp))
                                    PlayerUtilityControls(
                                        state = state,
                                        player = player,
                                        isTranslucent = isControlsTranslucent,
                                        onOpenAudioControls = { showAudioControls = true },
                                        modifier = Modifier.padding(top = 4.dp).testTag("player_utilities"),
                                    )
                                }
                                }
                            }
                        }
            val lyricsContent: @Composable () -> Unit = {
                            BackHandler(enabled = isOpen && currentTab == FullPlayerTab.LYRICS) {
                                if (lyricsFullscreen) {
                                    lyricsFullscreen = false
                                } else {
                                    onTabChange(FullPlayerTab.NOW_PLAYING)
                                }
                            }
                            // Landscape: lyrics beside the same art pane as Now Playing, fullscreen too.
                            // Tablet fullscreen lyrics span a wide screen; side-staged rows
                            // read as ragged, so they are always centred there.
                            val tabletFullscreen = isTablet && lyricsFullscreen
                            CompositionLocalProvider(
                                LocalLyricsAlignment provides if (tabletFullscreen) LyricsAlignment(centered = true) else LocalLyricsAlignment.current,
                            ) {
                            Row(Modifier.fillMaxSize()) {
                                if (isTabletLandscape) {
                                    LandscapeArtworkPane(
                                        track = track,
                                        state = state,
                                        player = player,
                                        canvas = if (showSleeveCanvas) activeCanvas ?: canvas else null,
                                        resolvedArtworkUrl = resolvedAmbientUrl,
                                        onDoubleTapLike = onArtworkLike,
                                        dismissPaused = dismissPaused,
                                        swipeThreshold = swipeThreshold,
                                        isVideoActive = isVideoActive,
                                        onCloseVideo = { changeVideoMode(false) },
                                        onEnterFullscreen = { isVideoFullscreen = true },
                                        fullBleed = canvasFullBleedEnabled,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                ModernLyricsPanel(
                                    state = state,
                                    player = player,
                                    lyricsState = lyricsState,
                                    lyricsProviderStatuses = lyricsProviderStatuses,
                                    onProbeLyricsProviders = onProbeLyricsProviders,
                                    progressState = progressState,
                                    seekbarStyle = seekbarStyle,
                                    wavySeekbarEnabled = wavySeekbarEnabled,
                                    lyricsStyle = lyricsStyle,
                                    onLyricsStyleChange = onSetLyricsStyle ?: {},
                                    lyricsOffsetMs = lyricsOffsetMs,
                                    lyricsFontScale = lyricsFontScale,
                                    onLyricsFontScaleChange = onSetLyricsFontScale ?: {},
                                    controlsAutoHideSeconds = lyricsButtonsAutoHideSeconds,
                                    controlsVisibleState = lyricsControlsVisible,
                                    onControlsVisibleChange = { lyricsControlsVisible = it },
                                    translationLanguage = translationLanguage,
                                    alwaysRomanizeLyrics = alwaysRomanizeLyrics,
                                    onRetry = onRetryLyrics,
                                    onSelectLyricsProvider = onSelectLyricsProvider,
                                    onTryAnotherLyricsSource = onTryAnotherLyricsSource,
                                    // Full Screen cycles: Player Lyrics -> lyrics -> full screen -> back
                                    // to Player Lyrics. The two-column landscape has no Player Lyrics,
                                    // so it lands on its Now Playing.
                                    onToggleFullscreen = {
                                        if (lyricsFullscreen) {
                                            if (!isTabletLandscape) onPlayerLyricsChange(true)
                                            onTabChange(FullPlayerTab.NOW_PLAYING)
                                        } else {
                                            lyricsFullscreen = true
                                        }
                                    },
                                    isFullscreen = lyricsFullscreen,
                                    onOpenLyricsOffset = { showLyricsOffsetDialog = true },
                                    primaryColor = ambientColor,
                                    secondaryColor = ambientColor,
                                    tertiaryColor = ambientColor,
                                    resolvedArtworkUrl = resolvedAmbientUrl,
                                    modifier = if (isTabletLandscape) {
                                        Modifier
                                            .weight(1.15f)
                                            .fillMaxHeight()
                                    } else {
                                        Modifier
                                            .fillMaxSize()
                                            .adaptiveContentWidth(maxWidth = if (isTabletLandscape) 960.dp else 720.dp)
                                    },
                                )
                                }
                            }
            }
            @Composable
            fun ErrorBanner() {
                state.error?.takeIf { showError }?.let { message ->
                    Surface(
                        onClick = hapticClick(action = player::retry),
                        shape = SkinCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp + bottomInset),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, null, modifier = Modifier.size(21.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(
                                    message,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    textContext.getString(R.string.player_tap_to_retry),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                                )
                            }
                            IconButton(
                                onClick = hapticClick(action = player::clearError),
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(Icons.Rounded.Close, textContext.getString(R.string.player_dismiss_error), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            val queueOverlay: @Composable () -> Unit = {
                val queuePullDown = remember(swipeThreshold) {
                    object : NestedScrollConnection {
                        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                            if (source == NestedScrollSource.UserInput && available.y < 0f && dismissDragY > 0f) {
                                val next = (dismissDragY + available.y).coerceAtLeast(0f)
                                val consumedY = next - dismissDragY
                                dismissDragY = next
                                return Offset(0f, consumedY)
                            }
                            return Offset.Zero
                        }

                        override fun onPostScroll(
                            consumed: Offset,
                            available: Offset,
                            source: NestedScrollSource,
                        ): Offset {
                            if (source == NestedScrollSource.UserInput && available.y > 0f) {
                                isDismissDragging = true
                                dismissDragY = (dismissDragY + available.y).coerceAtLeast(0f)
                                return Offset(0f, available.y)
                            }
                            return Offset.Zero
                        }

                        override suspend fun onPreFling(available: Velocity): Velocity {
                            if (dismissDragY > 0f) {
                                isDismissDragging = false
                                if (dismissDragY > swipeThreshold) {
                                    onTabChange(FullPlayerTab.NOW_PLAYING)
                                }
                                dismissDragY = 0f
                                return available
                            }
                            return Velocity.Zero
                        }
                    }
                }
                PredictiveBackScreen(
                    enabled = isOpen && currentTab == FullPlayerTab.QUEUE,
                    backgroundColor = Color.Transparent,
                    cardBackgroundColor = queueSurface,
                    resetKey = currentTab,
                    onPredictiveCommit = { queueExitedByPredictiveBack = true },
                    preview = {
                        Box(Modifier.fillMaxSize()) {
                            PlayerBackgroundLayer(preview = true)
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(
                                        WindowInsets.safeDrawing.union(WindowInsets.statusBarsIgnoringVisibility)
                                            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                                    ),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.then(if (!canvasFullBleedEnabled) Modifier.height(58.dp) else Modifier)) {
                                    PlayerHeader(tab = FullPlayerTab.NOW_PLAYING)
                                }
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .padding(bottom = tabBottomInset)
                                        .then(
                                            if (isTabletLandscape) Modifier.fillMaxWidth()
                                            else Modifier.adaptiveContentWidth(maxWidth = 680.dp),
                                        ),
                                ) {
                                    nowPlaying()
                                }
                            }
                        }
                    },
                    onBack = { onTabChange(FullPlayerTab.NOW_PLAYING) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val edges = queueInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    Column(
                        Modifier
                            .fillMaxSize()
                            // Paint the recorded backdrop before insets so status and nav bar areas move with the card.
                            .then(
                                if (queueGlass != null) {
                                    Modifier.drawBehind {
                                        if (queueGlass.size.width > 0 && queueGlass.size.height > 0) {
                                            drawLayer(queueGlass)
                                        }
                                    }
                                } else Modifier,
                            )
                            // Reserve the real cutout and bar space inside the moving Queue card.
                            .padding(edges.asPaddingValues())
                            .consumeWindowInsets(edges),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PlayerHeader(tab = FullPlayerTab.QUEUE)
                        QueuePanel(
                            state,
                            player,
                            bottomPadding = tabBottomInset,
                            queueSurface = queueSurface,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .nestedScroll(queuePullDown)
                                .adaptiveContentWidth(maxWidth = if (isTabletLandscape) 960.dp else 680.dp)
                                .padding(horizontal = 12.dp),
                        )
                        ErrorBanner()
                    }
                }
            }
            var lastBaseTab by remember {
                mutableStateOf(if (currentTab == FullPlayerTab.QUEUE) FullPlayerTab.NOW_PLAYING else currentTab)
            }
            if (currentTab != FullPlayerTab.QUEUE) lastBaseTab = currentTab
            val basePlayerContent: @Composable (FullPlayerTab) -> Unit = { baseTab ->
                val baseShowHeader = !lyricsFullscreen &&
                    (baseTab != FullPlayerTab.LYRICS || lyricsControlsVisible || showLyricsOffsetDialog || showTrackMenu) &&
                    (baseTab != FullPlayerTab.NOW_PLAYING || headerControlsVisible)
                Column(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            (if (lyricsFullscreen || videoFullscreenActive) WindowInsets.safeDrawing
                            else WindowInsets.safeDrawing.union(WindowInsets.statusBarsIgnoringVisibility))
                                .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Keep the compact artwork's measured area stable while the header fades.
                    Box(Modifier.then(
                        if (baseTab == FullPlayerTab.NOW_PLAYING && !canvasFullBleedEnabled) {
                            Modifier.height(58.dp)
                        } else Modifier,
                    )) {
                        if (!baseShowHeader && baseTab == FullPlayerTab.NOW_PLAYING) {
                            // Explicit focusable/clickable restore target so keyboard and switch-access
                            // users can always bring back header actions after the 5s auto-hide.
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .semantics { contentDescription = "Show player controls" }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = { headerControlsInteraction++ },
                                    ),
                            )
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = baseShowHeader,
                            enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                            exit = fadeOut(tween(200)) + shrinkVertically(tween(200)),
                        ) {
                            PlayerHeader(tab = baseTab)
                        }
                    }
                    AnimatedContent(
                        targetState = baseTab,
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                // No cap in landscape: the split's art pane must reach the
                                // screen edge, or wide (>1200dp) tablets get a hard-edged band.
                                if (isTabletLandscape) {
                                    Modifier.fillMaxWidth()
                                } else {
                                    Modifier.adaptiveContentWidth(maxWidth = 680.dp)
                                },
                            ),
                        transitionSpec = {
                            if (!motion) return@AnimatedContent fadeIn(tween(95)) togetherWith fadeOut(tween(95))
                            val dur = 280
                            val ease = tween<Float>(dur, easing = FastOutSlowInEasing)
                            if (targetState != FullPlayerTab.NOW_PLAYING) {
                                (slideInVertically(tween(dur, easing = FastOutSlowInEasing)) { it / 8 } +
                                    scaleIn(ease, initialScale = 0.92f, transformOrigin = TransformOrigin(0.5f, 1f)) +
                                    fadeIn(tween(dur))) togetherWith
                                    (scaleOut(ease, targetScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 0f)) +
                                        fadeOut(tween(dur)))
                            } else {
                                (scaleIn(ease, initialScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 0f)) +
                                    fadeIn(tween(dur))) togetherWith
                                    (slideOutVertically(tween(dur, easing = FastOutSlowInEasing)) { it / 8 } +
                                        scaleOut(ease, targetScale = 0.92f, transformOrigin = TransformOrigin(0.5f, 1f)) +
                                        fadeOut(tween(dur)))
                            }
                        },
                        label = "playerTabContent",
                    ) { tab ->
                        Box(Modifier.padding(bottom = tabBottomInset)) {
                            when (tab) {
                                FullPlayerTab.LYRICS -> lyricsContent()
                                FullPlayerTab.NOW_PLAYING, FullPlayerTab.QUEUE -> nowPlaying()
                            }
                        }
                    }
                    ErrorBanner()
                }
            }
            queueTransition.AnimatedContent(
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    if (queueExitedByPredictiveBack && !targetState) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else if (!motion) {
                        fadeIn(tween(95)) togetherWith fadeOut(tween(95))
                    } else {
                        val dur = 280
                        val ease = tween<Float>(dur, easing = FastOutSlowInEasing)
                        if (targetState) {
                            (slideInVertically(tween(dur, easing = FastOutSlowInEasing)) { it / 8 } +
                                scaleIn(ease, initialScale = 0.92f, transformOrigin = TransformOrigin(0.5f, 1f)) +
                                fadeIn(tween(dur))) togetherWith
                                (scaleOut(ease, targetScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 0f)) +
                                    fadeOut(tween(dur)))
                        } else {
                            (scaleIn(ease, initialScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 0f)) +
                                fadeIn(tween(dur))) togetherWith
                                (slideOutVertically(tween(dur, easing = FastOutSlowInEasing)) { it / 8 } +
                                    scaleOut(ease, targetScale = 0.92f, transformOrigin = TransformOrigin(0.5f, 1f)) +
                                    fadeOut(tween(dur)))
                        }
                    }
                },
            ) { showQueue ->
                if (showQueue) {
                    queueOverlay()
                } else if (isFullBleedVideo && !queueOpen && lastBaseTab == FullPlayerTab.NOW_PLAYING) {
                    SyncedCoverVideoPlayer(
                        track = track,
                        musicPlayer = player,
                        onCloseVideo = { changeVideoMode(false) },
                        onEnterFullscreen = { isVideoFullscreen = true },
                        onEnterPortraitFullscreen = { videoFullBleedOverride = false },
                        fullBleed = true,
                        modifier = Modifier.fillMaxSize(),
                        artworkAlpha = supportArtworkAlpha,
                        overlay = { basePlayerContent(lastBaseTab) },
                    )
                } else {
                    basePlayerContent(lastBaseTab)
                }
            }
            PlayerLikeAnimation(
                trigger = likeAnimationTrigger,
                trackKey = lyricsTrackKey(track),
                modifier = Modifier.fillMaxSize(),
                isOpen = isOpen,
            )
        }
    }
    if (showTrackMenu) {
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.title, track.artist, ""),
            capabilities = TrackMenuCapabilities(
                showDeleteScrobble = false,
                showRecommendationExclusion = true,
                showPlayAction = false,
            ),
            playableTrack = track,
            onDismiss = { showTrackMenu = false },
            onPlayInLastWave = { player.play(track, sourceLabel = state.sourceLabel) },
            canWatchVideo = canWatchVideo,
            onWatchVideo = {
                onTabChange(FullPlayerTab.NOW_PLAYING)
                changeVideoMode(true, fullBleed = false)
            },
        )
    }

    if (showLyricsOffsetDialog && onSetLyricsOffsetMs != null) {
        LyricsOffsetDialog(
            currentMs = lyricsOffsetMs,
            onSelect = onSetLyricsOffsetMs,
            onDismiss = { showLyricsOffsetDialog = false },
        )
    }
    AutoMixPopupHost(
        ui = autoMixUi,
        telemetry = state.deckBlendTelemetry,
        progressState = progressState,
        trackKey = track.autoMixIdentity(),
        isPlayerOpen = isOpen,
        player = player,
        tracks = autoMixTracks,
    )
    if (showSignalPath) SignalPathHost(player, onDismiss = { showSignalPath = false })
    if (showAudioControls) {
        AudioControlsSheet(
            player = player,
            state = state,
            onDismiss = { showAudioControls = false },
            onOpenEqualizer = { showEqualizer = true },
            onOpenAutoEq = { showAutoEq = true },
        )
    }
    if (showEqualizer) {
        com.lastwave.app.ui.settings.EqualizerDialog(
            onDismiss = { showEqualizer = false },
            onOpenAutoEq = { showEqualizer = false; showAutoEq = true },
        )
    }
    if (showAutoEq) {
        com.lastwave.app.ui.settings.autoeq.AutoEqDialog(
            onDismiss = { showAutoEq = false },
            onOpenGraphicEq = { showAutoEq = false; showEqualizer = true },
        )
    }
}
}
}
