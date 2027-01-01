package com.lastwave.app.ui.wrapped

import androidx.compose.ui.unit.toIntSize
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.ui.common.LocalArtworkViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.lastwave.app.BuildConfig
import com.lastwave.app.R
import com.lastwave.app.playback.WrappedSoundtrack
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.isSystemAnimatorEnabled
import com.lastwave.app.ui.wrapped.animation.rememberWrappedMotionPolicy
import com.lastwave.app.ui.wrapped.components.MeshBackdrop
import com.lastwave.app.ui.wrapped.components.Xp
import com.lastwave.app.ui.wrapped.components.rememberSlidePalette
import com.lastwave.app.ui.common.ExpressiveMotion
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.unit.IntOffset
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import com.lastwave.app.ui.wrapped.components.WrappedFooterNav
import com.lastwave.app.ui.wrapped.components.WrappedHeader
import com.lastwave.app.ui.wrapped.data.ArchetypeId
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedPalettes
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.slides.FinalVerdictSlide
import com.lastwave.app.ui.wrapped.slides.INTRO_REVEAL_MS
import com.lastwave.app.ui.wrapped.slides.ListeningArchetypeSlide
import com.lastwave.app.ui.wrapped.slides.ListeningHabitsSlide
import com.lastwave.app.ui.wrapped.slides.ListeningTimeSlide
import com.lastwave.app.ui.wrapped.slides.MostPlayedSongSlide
import com.lastwave.app.ui.wrapped.slides.OpeningSlide
import com.lastwave.app.ui.wrapped.slides.TopArtistSlide
import com.lastwave.app.ui.wrapped.slides.TopArtistsSlide
import com.lastwave.app.ui.wrapped.slides.TopSongsSlide
import com.lastwave.app.ui.wrapped.slides.YearSummarySlide
import com.lastwave.app.ui.wrapped.slides.WrappedIntroSlide
import com.lastwave.app.ui.wrapped.state.PauseReason
import com.lastwave.app.ui.wrapped.state.WrappedStoryStateMachine
import com.lastwave.app.ui.wrapped.state.WrappedStoryTiming
import com.lastwave.app.ui.wrapped.theme.WrappedTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private const val TOTAL_SLIDES = 10
private const val SLIDE_NAV_DURATION_MS = 560

private class SlideClock(active: Long, ambient: Long) {
    var activeMs by mutableLongStateOf(active)
    var ambientMs by mutableLongStateOf(ambient)
}

private data class SlideFrameKey(
    val index: Int,
    val archetype: ArchetypeId,
    val generationId: Long,
    val direction: Int,
    val clock: SlideClock,
)

private fun nextLabelFor(index: Int): String = when (index) {
    8 -> "Verdict"
    9 -> "Replay"
    else -> "Next"
}

/** Each slide draws its colours from its own artwork where it has one, so no two slides share a backdrop. */
/** Cover that colours a slide: (lookup name, artist, saved url), the same key the app resolves covers by. */
private fun artworkFor(index: Int, stats: WrappedStats): Triple<String, String, String?>? {
    fun song(i: Int) = stats.songs.getOrNull(i)?.let { Triple(it.title, it.artist, it.coverUrl) }
    fun artist(i: Int) = stats.artists.getOrNull(i)?.let { Triple("artist:${it.name}", it.name, it.portraitUrl) }
    return when (index) {
        0, 2, 3 -> song(0)
        4, 5 -> artist(0)
        1 -> song(1)
        6 -> song(2)
        8 -> artist(1)
        9 -> Triple("", "", stats.verdict.artworkUrl)
        else -> null
    }
}

@Composable
private fun resolvedArtworkUrl(art: Triple<String, String, String?>?): String? {
    // The app provides this for every screen; tests and previews have none and use the saved URL.
    val vm = LocalArtworkViewModel.current ?: return art?.third
    val resolved by vm.resolved.collectAsStateWithLifecycle()
    if (art == null) return null
    if (art.first.isBlank()) return art.third
    return resolved[ArtworkNormalizer.cacheKey(art.first, art.second)]?.takeIf { it.isNotBlank() } ?: art.third
}

@Composable
fun WrappedRoute(
    onClose: () -> Unit,
    viewModel: WrappedViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val motionPolicy = rememberWrappedMotionPolicy()
    var closed by remember { mutableStateOf(false) }
    val handleClose: () -> Unit = {
        viewModel.cancel()
        if (!closed) {
            closed = true
            onClose()
        }
    }

    AnimatedContent(
        targetState = uiState,
        contentKey = { it::class },
        transitionSpec = {
            if (!motionPolicy.entranceAnimated) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                fadeIn(tween(240, delayMillis = 40, easing = WrappedMotionSpec.EditorialSettleEase)) togetherWith
                    fadeOut(tween(140, easing = WrappedMotionSpec.EditorialSettleEase))
            }
        },
        label = "wrappedRouteTransition",
    ) { state ->
        when (state) {
            is WrappedUiState.Preparing -> WrappedPreparationScreen(
                message = state.message,
                onCancel = handleClose,
            )
            is WrappedUiState.Empty -> WrappedEmptyScreen(
                year = state.year,
                sourceStatusNote = state.sourceStatusNote,
                onRetry = viewModel::retry,
                onClose = handleClose,
                onDebugPreview = if (BuildConfig.DEBUG) viewModel::openDebugPrototype else null,
            )
            is WrappedUiState.Error -> WrappedErrorScreen(
                message = state.message,
                onRetry = viewModel::retry,
                onClose = handleClose,
            )
            is WrappedUiState.Ready -> WrappedScreen(
                onClose = handleClose,
                stats = state.stats,
                legacyBlurBitmap = state.legacyBlurBitmap,
                soundtrack = if (state.stats.soundtrack.isNotEmpty() && !closed) viewModel.soundtrack else null,
                // Daytime listeners bring the sun; late-night ones ride the night.
                initialArchetype = if (state.stats.habits.peakHour24 in 5..17) ArchetypeId.SUN_BRINGER else ArchetypeId.NIGHT_RIDER,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WrappedPreparationScreen(
    message: String,
    onCancel: () -> Unit,
    motionEnabled: Boolean = true,
) {
    val palette = rememberSlidePalette(null, WrappedPalettes.forSlide(0, ArchetypeId.NIGHT_RIDER), WrappedPalettes.hueFor(0, ArchetypeId.NIGHT_RIDER))
    val motionPolicy = rememberWrappedMotionPolicy(motionEnabled = motionEnabled)
    var ambientElapsedMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(motionPolicy.ambientAnimated) {
        if (!motionPolicy.ambientAnimated) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                if (lastNs != 0L) {
                    ambientElapsedMs += ((nowNs - lastNs).coerceAtLeast(0L) / 1_000_000L).coerceAtMost(100L)
                }
                lastNs = nowNs
            }
        }
    }

    // One-shot logo expansion + staggered indicator fade; message changes never restart this.
    val logoScale = remember { Animatable(if (motionPolicy.entranceAnimated) 0.005f else 1f) }
    val logoAlpha = remember { Animatable(if (motionPolicy.entranceAnimated) 0f else 1f) }
    val indicatorAlpha = remember { Animatable(if (motionPolicy.entranceAnimated) 0f else 1f) }

    LaunchedEffect(Unit) {
        if (!motionPolicy.entranceAnimated) return@LaunchedEffect
        launch { logoAlpha.animateTo(1f, tween(520, easing = WrappedMotionSpec.EditorialEaseOut)) }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = 1000
                    0.005f at 0 using FastOutSlowInEasing
                    1.08f at 660 using WrappedMotionSpec.EditorialEaseOut
                    1.0f at 1000 using WrappedMotionSpec.EditorialSettleEase
                },
            )
        }
        delay(620)
        indicatorAlpha.animateTo(1f, tween(380, easing = WrappedMotionSpec.EditorialEaseOut))
    }

    LaunchedEffect(motionPolicy.entranceAnimated) {
        if (!motionPolicy.entranceAnimated) {
            logoScale.snapTo(1f)
            logoAlpha.snapTo(1f)
            indicatorAlpha.snapTo(1f)
        }
    }

    val density = LocalDensity.current
    val slideOffsetPx = remember(density) { with(density) { 6.dp.toPx().toInt() } }

    WrappedTheme(palette = palette, animated = motionPolicy.ambientAnimated) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.base),
            contentAlignment = Alignment.Center,
        ) {
            MeshBackdrop(
                palette = palette,
                animated = motionPolicy.ambientAnimated,
                elapsedMsProvider = { ambientElapsedMs },
                decorIndex = 0,
            )
            Column(
                modifier = Modifier.padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.wrapped_logo_default),
                    contentDescription = "LastWave",
                    modifier = Modifier
                        .size(56.dp)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin.Center
                            scaleX = logoScale.value
                            scaleY = logoScale.value
                            alpha = logoAlpha.value
                        },
                )
                Spacer(Modifier.height(22.dp))
                ContainedLoadingIndicator(
                    modifier = Modifier
                        .size(72.dp)
                        .graphicsLayer { alpha = indicatorAlpha.value },
                    containerColor = palette.accent,
                    indicatorColor = palette.base,
                )
                Spacer(Modifier.height(18.dp))
                // Fixed height keeps 1-line and 2-line messages from shifting logo, spinner, or Cancel.
                Box(
                    modifier = Modifier
                        .widthIn(max = 310.dp)
                        .height(56.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = message,
                        transitionSpec = {
                            if (!motionPolicy.entranceAnimated) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                (fadeIn(tween(400, easing = WrappedMotionSpec.EditorialSettleEase)) +
                                    slideInVertically(tween(400, easing = WrappedMotionSpec.EditorialSettleEase)) { slideOffsetPx })
                                    .togetherWith(
                                        fadeOut(tween(400, easing = WrappedMotionSpec.EditorialSettleEase)) +
                                            slideOutVertically(tween(400, easing = WrappedMotionSpec.EditorialSettleEase)) { -slideOffsetPx },
                                    )
                                    .using(SizeTransform(clip = false))
                            }
                        },
                        label = "prepMessage",
                    ) { currentMessage ->
                        Text(
                            text = currentMessage,
                            style = Xp.soft(22.sp),
                            color = palette.fg,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                WrappedStatusButton("Cancel", primary = false, onClick = onCancel)
            }
        }
    }
}

@Composable
private fun WrappedEmptyScreen(
    year: Int,
    sourceStatusNote: String?,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onDebugPreview: (() -> Unit)?,
) {
    val palette = rememberSlidePalette(null, WrappedPalettes.forSlide(0, ArchetypeId.NIGHT_RIDER), WrappedPalettes.hueFor(0, ArchetypeId.NIGHT_RIDER))
    WrappedTheme(palette = palette, animated = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.base),
            contentAlignment = Alignment.Center,
        ) {
            MeshBackdrop(palette = palette, animated = false)
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.wrapped_logo_default),
                    contentDescription = "LastWave",
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = if (sourceStatusNote != null) "No dated listening history for $year" else "No listening history yet for $year",
                    style = Xp.hero(34.sp),
                    color = palette.fg,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = sourceStatusNote ?: "Play music in LastWave or connect Last.fm, ListenBrainz, or Libre.fm in Settings to build your $year archive.",
                    style = Xp.body,
                    color = palette.fgMuted,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WrappedStatusButton("Refresh", primary = true, onClick = onRetry)
                    WrappedStatusButton("Close", primary = false, onClick = onClose)
                }
                if (onDebugPreview != null) {
                    Spacer(Modifier.height(4.dp))
                    WrappedStatusButton("Prototype preview", primary = false, onClick = onDebugPreview)
                }
            }
        }
    }
}

@Composable
private fun WrappedErrorScreen(
    message: String,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = rememberSlidePalette(null, WrappedPalettes.forSlide(0, ArchetypeId.NIGHT_RIDER), WrappedPalettes.hueFor(0, ArchetypeId.NIGHT_RIDER))
    WrappedTheme(palette = palette, animated = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.base),
            contentAlignment = Alignment.Center,
        ) {
            MeshBackdrop(palette = palette, animated = false)
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = message,
                    style = Xp.soft(22.sp),
                    color = palette.fg,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WrappedStatusButton("Retry", primary = true, onClick = onRetry)
                    WrappedStatusButton("Close", primary = false, onClick = onClose)
                }
            }
        }
    }
}

@Composable
private fun WrappedStatusButton(label: String, primary: Boolean, onClick: () -> Unit) {
    val palette = rememberSlidePalette(null, WrappedPalettes.forSlide(0, ArchetypeId.NIGHT_RIDER), WrappedPalettes.hueFor(0, ArchetypeId.NIGHT_RIDER))
    val textStyle = Xp.label.copy(fontSize = 16.sp)
    if (primary) {
        Button(
            onClick = onClick,
            modifier = Modifier.height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.base),
        ) { Text(label, style = textStyle) }
    } else {
        FilledTonalButton(
            onClick = onClick,
            modifier = Modifier.height(56.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = palette.fg.copy(alpha = 0.14f), contentColor = palette.fg),
        ) { Text(label, style = textStyle) }
    }
}

@Composable
fun WrappedScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    stats: WrappedStats = WrappedMockData.stats,
    legacyBlurBitmap: ImageBitmap? = null,
    initialSlide: Int = WrappedStoryTiming.INTRO_INDEX,
    initialArchetype: ArchetypeId = ArchetypeId.NIGHT_RIDER,
    motionOverride: Boolean? = null,
    autoPlayEnabled: Boolean = true,
    durationsMs: List<Long> = WrappedStoryTiming.defaultDurationsMs,
    soundtrack: WrappedSoundtrack? = null,
) {
    var savedSlideIndex by rememberSaveable { mutableIntStateOf(initialSlide.coerceIn(WrappedStoryTiming.INTRO_INDEX, TOTAL_SLIDES - 1)) }
    var archetype by rememberSaveable { mutableStateOf(initialArchetype) }
    var shareNote by remember { mutableStateOf<String?>(null) }

    val controller = remember(durationsMs) { WrappedStoryStateMachine(savedSlideIndex, durationsMs) }
    var storyMeta by remember(controller) { mutableStateOf(controller.state) }
    var clock by remember(controller) { mutableStateOf(SlideClock(controller.state.elapsedActiveMs, controller.state.ambientElapsedMs)) }

    val syncFromController: () -> Unit = {
        val st = controller.state
        savedSlideIndex = st.slideIndex
        if (st.generationId != storyMeta.generationId) {
            // The outgoing card keeps its last clock for the duration of its exit transition.
            clock = SlideClock(st.elapsedActiveMs, st.ambientElapsedMs)
        } else {
            clock.activeMs = st.elapsedActiveMs
            clock.ambientMs = st.ambientElapsedMs
        }
        if (
            st.slideIndex != storyMeta.slideIndex ||
            st.direction != storyMeta.direction ||
            st.generationId != storyMeta.generationId ||
            st.pauseReasons != storyMeta.pauseReasons ||
            st.isCompleted != storyMeta.isCompleted
        ) {
            storyMeta = st
        }
    }

    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val isResumed = view.isInEditMode || lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val systemAnimEnabled = remember(view.context, lifecycleState) { isSystemAnimatorEnabled(view.context) }
    val motionActive = (motionOverride ?: true) && systemAnimEnabled

    DisposableEffect(isResumed, autoPlayEnabled) {
        controller.setPauseReason(PauseReason.LIFECYCLE, !isResumed || !autoPlayEnabled)
        syncFromController()
        onDispose { }
    }

    // Single authoritative monotonic frame ticker advancing both story timer and visual clock cleanly
    val isPaused = storyMeta.isPaused
    val currentGen = storyMeta.generationId
    val isIntro = storyMeta.slideIndex == WrappedStoryTiming.INTRO_INDEX
    LaunchedEffect(controller, isPaused, currentGen, motionActive) {
        if (isPaused) return@LaunchedEffect
        var lastNanos = 0L
        var carryNanos = 0L
        while (!controller.state.isPaused && controller.state.generationId == currentGen) {
            if (isIntro && (!motionActive || controller.state.ambientElapsedMs >= INTRO_REVEAL_MS)) break
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val rawDeltaNanos = (frameNanos - lastNanos).coerceIn(0L, 64_000_000L)
                lastNanos = frameNanos
                val totalNanos = rawDeltaNanos + carryNanos
                val deltaMs = totalNanos / 1_000_000L
                carryNanos = totalNanos % 1_000_000L
                if (deltaMs > 0L) {
                    controller.tick(deltaMs, expectedGenerationId = currentGen)
                    syncFromController()
                }
            }
        }
    }

    // Wrapped renders over dark atmospheric surfaces; enforce light status/nav icons and restore on exit
    val hostIsDark = LocalIsDarkTheme.current
    if (!view.isInEditMode) {
        DisposableEffect(view, hostIsDark) {
            val window = (view.context as? Activity)?.window
            val controllerUi = window?.let { WindowCompat.getInsetsController(it, view) }
            controllerUi?.isAppearanceLightStatusBars = false
            controllerUi?.isAppearanceLightNavigationBars = false
            onDispose {
                controllerUi?.isAppearanceLightStatusBars = !hostIsDark
                controllerUi?.isAppearanceLightNavigationBars = !hostIsDark
            }
        }
    }

    LaunchedEffect(shareNote) {
        if (shareNote != null) {
            delay(2400L)
            shareNote = null
        }
    }

    val slideIndex = storyMeta.slideIndex
    var muted by rememberSaveable { mutableStateOf(false) }
    if (soundtrack != null) {
        val current = stats.soundtrack.getOrNull(slideIndex + 1)
        val next = stats.soundtrack.getOrNull(slideIndex + 2)
        val lifecycle = lifecycleOwner.lifecycle
        val context = LocalContext.current
        val pauseSoundtrack by rememberUpdatedState { soundtrack.update(current, next, audible = false) }
        DisposableEffect(soundtrack, lifecycle, context) {
            // Frames can stop before a composable sees the lifecycle state change.
            val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) pauseSoundtrack() }
            val unplug = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                        muted = true
                        soundtrack.onAudioBecomingNoisy()
                    }
                }
            }
            ContextCompat.registerReceiver(
                context, unplug, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                context.unregisterReceiver(unplug)
                pauseSoundtrack()
            }
        }
        val holding = PauseReason.HOLD in storyMeta.pauseReasons && storyMeta.pauseReasons.size == 1
        LaunchedEffect(soundtrack, current, next, muted, isPaused, isResumed, holding) {
            // A navigation tap briefly freezes the clock. Keep its outgoing deck audible for the crossfade.
            if (holding && !muted && isResumed) delay(WrappedStoryTiming.HOLD_THRESHOLD_MS)
            soundtrack.update(current, next, audible = !muted && !isPaused && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
    }
    val haptic = LocalHapticFeedback.current
    var lastTickSlide by remember { mutableIntStateOf(slideIndex) }
    LaunchedEffect(slideIndex) {
        if (slideIndex != lastTickSlide) {
            lastTickSlide = slideIndex
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    val palette = rememberSlidePalette(
        artworkUrl = resolvedArtworkUrl(artworkFor(slideIndex, stats)),
        preset = WrappedPalettes.forSlide(slideIndex, archetype),
        presetHue = WrappedPalettes.hueFor(slideIndex, archetype),
    )
    val density = LocalDensity.current
    val dragThresholdPx = with(density) { 42.dp.toPx() }

    val cardLayer = rememberGraphicsLayer()
    // Where the card sits on screen: the fallback copies these pixels if the layer export is blank.
    var cardBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val shareScope = rememberCoroutineScope()
    val shareContext = LocalContext.current
    val triggerShare: () -> Unit = {
        shareScope.launch {
            val window = (view.context as? Activity)?.window
            if (!shareWrappedCard(shareContext, cardLayer, stats.year, window, cardBounds)) shareNote = "Couldn’t create the share card"
        }
    }

    WrappedTheme(palette = palette, animated = motionActive) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(palette.base),
        ) {
            // Layers 0 and 1 are recorded so the share button can export this slide as a card.
            Box(
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { cardBounds = it.boundsInWindow() }
                    .drawWithContent {
                        cardLayer.record(this, layoutDirection, size.toIntSize()) { this@drawWithContent.drawContent() }
                        drawLayer(cardLayer)
                    },
            ) {
            // Layer 0: mesh gradient in the slide's own tonal family
            MeshBackdrop(
                palette = palette,
                animated = motionActive && !isIntro,
                elapsedMsProvider = { clock.ambientMs },
                decorIndex = slideIndex.takeUnless { isIntro },
            )

            // Layer 1: Unified Story Viewport (left/right tap, hold-to-pause, release-to-resume, swipe)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(controller, dragThresholdPx, isIntro) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            val downTime = down.uptimeMillis
                            val downPos = down.position
                            var isDrag = false
                            var latestPos = downPos
                            var upTime = downTime
                            var cancelled = false

                            controller.setPauseReason(PauseReason.HOLD, true)
                            syncFromController()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        cancelled = true
                                        break
                                    }
                                    if (change.isConsumed) cancelled = true
                                    if (!change.pressed) {
                                        upTime = change.uptimeMillis
                                        latestPos = change.position
                                        break
                                    }
                                    latestPos = change.position
                                    val dx = latestPos.x - downPos.x
                                    val dy = latestPos.y - downPos.y
                                    if (!isDrag && hypot(dx, dy) > touchSlop) {
                                        isDrag = true
                                    }
                                    if (!cancelled && !isIntro && isDrag && abs(dx) > abs(dy) * 1.25f) {
                                        change.consume()
                                    }
                                }
                            } catch (_: CancellationException) {
                                cancelled = true
                            } finally {
                                controller.setPauseReason(PauseReason.HOLD, false)
                                syncFromController()
                            }

                            if (cancelled || isIntro) return@awaitEachGesture

                            val dx = latestPos.x - downPos.x
                            val dy = latestPos.y - downPos.y
                            val heldMs = upTime - downTime

                            if (isDrag) {
                                if (abs(dx) > dragThresholdPx && abs(dx) > abs(dy) * 1.25f) {
                                    if (dx < 0f) controller.swipeNext() else controller.swipePrev()
                                    syncFromController()
                                }
                            } else if (heldMs < WrappedStoryTiming.HOLD_THRESHOLD_MS) {
                                if (downPos.x < size.width * 0.5f) {
                                    controller.tapLeft()
                                } else {
                                    controller.tapRight()
                                }
                                syncFromController()
                            }
                        }
                    },
            ) {
                val frameKey = SlideFrameKey(
                    index = storyMeta.slideIndex,
                    archetype = archetype,
                    generationId = storyMeta.generationId,
                    direction = storyMeta.direction,
                    clock = clock,
                )

                // Holding pauses the story clock itself, so motion freezes in place instead of
                // snapping to phase zero; only reduced motion turns it off.
                val activeContinuousMotion = motionActive

                AnimatedContent(
                    targetState = frameKey,
                    modifier = Modifier.fillMaxSize(),
                    contentKey = { "${it.index}-${it.archetype}-${it.generationId}" },
                    transitionSpec = {
                        val navDir = targetState.direction
                        if (!motionActive) {
                            (EnterTransition.None togetherWith ExitTransition.None).using(SizeTransform(clip = false))
                        } else {
                            // Expressive spring: the new card springs in from a third of the width with a
                            // little overshoot; the old one shrinks back and fades.
                            val slideSpring = spring(dampingRatio = 0.82f, stiffness = 380f, visibilityThreshold = IntOffset.VisibilityThreshold)
                            val enter = slideInHorizontally(slideSpring) { w -> navDir * w / 3 } +
                                fadeIn(tween(260, delayMillis = 60)) +
                                scaleIn(ExpressiveMotion.spatialDefault(), initialScale = 0.92f)
                            val exit = slideOutHorizontally(slideSpring) { w -> -navDir * w / 6 } +
                                fadeOut(tween(180)) +
                                scaleOut(tween(SLIDE_NAV_DURATION_MS / 2), targetScale = 0.92f)
                            (enter togetherWith exit).using(SizeTransform(clip = false))
                        }
                    },
                    label = "wrappedSlideHost",
                ) { state ->
                    val activeElapsedProvider = { state.clock.activeMs }
                    val activeAmbientProvider = { state.clock.ambientMs }
                    when (state.index) {
                        WrappedStoryTiming.INTRO_INDEX -> WrappedIntroSlide(
                            year = stats.year,
                            sourceStatusNote = stats.sourceStatusNote,
                            animated = motionActive,
                            clock = activeAmbientProvider,
                            onStart = {
                                controller.selectSegment(0)
                                syncFromController()
                            },
                        )
                        0 -> OpeningSlide(
                            stats = stats,
                            totalSlides = TOTAL_SLIDES,
                            animated = motionActive,
                            ambientAnimated = activeContinuousMotion,
                            elapsedMsProvider = activeElapsedProvider,
                            ambientElapsedMsProvider = activeAmbientProvider,
                            onNext = {
                                controller.selectSegment(1)
                                syncFromController()
                            },
                        )
                        1 -> ListeningTimeSlide(
                            stats = stats,
                            animated = motionActive,
                            ambientAnimated = activeContinuousMotion,
                            elapsedMsProvider = activeElapsedProvider,
                            ambientElapsedMsProvider = activeAmbientProvider,
                        )
                        2 -> MostPlayedSongSlide(
                            stats = stats,
                            animated = motionActive,
                            elapsedMsProvider = activeElapsedProvider,
                        )
                        3 -> TopSongsSlide(
                            stats = stats,
                            animated = motionActive,
                            ambientAnimated = activeContinuousMotion,
                            elapsedMsProvider = activeElapsedProvider,
                            ambientElapsedMsProvider = activeAmbientProvider,
                        )
                        4 -> TopArtistSlide(
                            stats = stats,
                            animated = motionActive,
                            ambientAnimated = activeContinuousMotion,
                            elapsedMsProvider = activeElapsedProvider,
                            ambientElapsedMsProvider = activeAmbientProvider,
                        )
                        5 -> TopArtistsSlide(
                            stats = stats,
                            animated = motionActive,
                            ambientAnimated = activeContinuousMotion,
                            elapsedMsProvider = activeElapsedProvider,
                            ambientElapsedMsProvider = activeAmbientProvider,
                        )
                        6 -> ListeningHabitsSlide(
                            stats = stats,
                            animated = motionActive,
                            ambientAnimated = activeContinuousMotion,
                            elapsedMsProvider = activeElapsedProvider,
                            ambientElapsedMsProvider = activeAmbientProvider,
                        )
                        7 -> ListeningArchetypeSlide(
                            stats = stats,
                            archetype = state.archetype,
                            ambientAnimated = activeContinuousMotion,
                            ambientElapsedMsProvider = activeAmbientProvider,
                            animated = motionActive,
                            elapsedMsProvider = activeElapsedProvider,
                        )
                        8 -> YearSummarySlide(
                            stats = stats,
                            archetype = state.archetype,
                            animated = motionActive,
                            elapsedMsProvider = activeElapsedProvider,
                            legacyBlurBitmap = legacyBlurBitmap,
                        )
                        else -> FinalVerdictSlide(
                            stats = stats,
                            animated = motionActive,
                            ambientAnimated = activeContinuousMotion,
                            elapsedMsProvider = activeElapsedProvider,
                            ambientElapsedMsProvider = activeAmbientProvider,
                        )
                    }
                }
            }
            }

            // Layer 2: Single Persistent Story Header & Real-Time Segmented Progress Bar (zero transition ghosting)
            WrappedHeader(
                slideIndex = slideIndex,
                totalSlides = TOTAL_SLIDES,
                label = WrappedMockData.slideTitles.getOrElse(slideIndex) { "Wrapped" },
                activeProgressProvider = {
                    val dur = storyMeta.currentDurationMs.toFloat().coerceAtLeast(1f)
                    (clock.activeMs.toFloat() / dur).coerceIn(0f, 1f)
                },
                isCompleted = storyMeta.isCompleted,
                onGoTo = { target ->
                    controller.selectSegment(target)
                    syncFromController()
                },
                onShare = triggerShare,
                muted = muted,
                onToggleMute = if (soundtrack != null) ({ muted = !muted }) else null,
                onClose = onClose,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(10f),
            )

            // Layer 2b: Single Persistent Footer Navigation for Cards 02-10
            if (slideIndex > 0) {
                WrappedFooterNav(
                    onPrev = {
                        controller.selectSegment(slideIndex - 1)
                        syncFromController()
                    },
                    onNext = {
                        if (slideIndex >= TOTAL_SLIDES - 1) {
                            controller.replay()
                        } else {
                            controller.selectSegment(slideIndex + 1)
                        }
                        syncFromController()
                    },
                    nextLabel = nextLabelFor(slideIndex),
                    nextIsReplay = slideIndex >= TOTAL_SLIDES - 1,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(10f),
                )
            }

            // Debug-only Night Rider / Sun Bringer variant switcher on Cards 08 & 09
            if (BuildConfig.DEBUG && (slideIndex == 7 || slideIndex == 8)) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = 18.dp)
                        .zIndex(12f)
                        .clip(CircleShape)
                        .background(palette.base.copy(alpha = 0.9f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DebugArchetypeChip(
                        label = "Night",
                        selected = archetype == ArchetypeId.NIGHT_RIDER,
                        accent = palette.accent,
                        onClick = { archetype = ArchetypeId.NIGHT_RIDER },
                    )
                    DebugArchetypeChip(
                        label = "Sun",
                        selected = archetype == ArchetypeId.SUN_BRINGER,
                        accent = palette.accent,
                        onClick = { archetype = ArchetypeId.SUN_BRINGER },
                    )
                }
            }

            // Share failure notice
            AnimatedVisibility(
                visible = shareNote != null,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 72.dp)
                    .zIndex(20f),
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.accent)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = shareNote.orEmpty(),
                        style = Xp.label,
                        color = palette.base,
                    )
                }
            }
        }
    }
}

@Composable
private fun DebugArchetypeChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 32.dp)
            .clip(CircleShape)
            .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = Xp.label,
            color = if (selected) accent else accent.copy(alpha = 0.6f),
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun WrappedOpeningPreview() {
    WrappedScreen(onClose = {}, initialSlide = 0, motionOverride = false, autoPlayEnabled = false)
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun WrappedMostPlayedPreview() {
    WrappedScreen(onClose = {}, initialSlide = 2, motionOverride = false, autoPlayEnabled = false)
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun WrappedTopSongsPreview() {
    WrappedScreen(onClose = {}, initialSlide = 3, motionOverride = false, autoPlayEnabled = false)
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun WrappedFinalVerdictPreview() {
    WrappedScreen(onClose = {}, initialSlide = 9, motionOverride = false, autoPlayEnabled = false)
}
