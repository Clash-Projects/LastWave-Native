package com.lastwave.app.ui.wrapped

import android.app.Activity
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.lastwave.app.BuildConfig
import com.lastwave.app.R
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.isSystemAnimatorEnabled
import com.lastwave.app.ui.wrapped.animation.rememberWrappedMotionPolicy
import com.lastwave.app.ui.wrapped.components.AnimatedMeshGradient
import com.lastwave.app.ui.wrapped.components.WrappedFooterNav
import com.lastwave.app.ui.wrapped.components.WrappedHeader
import com.lastwave.app.ui.wrapped.data.ArchetypeId
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import com.lastwave.app.ui.wrapped.data.WrappedPalettes
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.slides.FinalVerdictSlide
import com.lastwave.app.ui.wrapped.slides.ListeningArchetypeSlide
import com.lastwave.app.ui.wrapped.slides.ListeningHabitsSlide
import com.lastwave.app.ui.wrapped.slides.ListeningTimeSlide
import com.lastwave.app.ui.wrapped.slides.MostPlayedSongSlide
import com.lastwave.app.ui.wrapped.slides.OpeningSlide
import com.lastwave.app.ui.wrapped.slides.TopArtistSlide
import com.lastwave.app.ui.wrapped.slides.TopArtistsSlide
import com.lastwave.app.ui.wrapped.slides.TopSongsSlide
import com.lastwave.app.ui.wrapped.slides.YearSummarySlide
import com.lastwave.app.ui.wrapped.state.PauseReason
import com.lastwave.app.ui.wrapped.state.WrappedStoryStateMachine
import com.lastwave.app.ui.wrapped.state.WrappedStoryTiming
import com.lastwave.app.ui.wrapped.theme.WrappedTheme
import com.lastwave.app.ui.wrapped.theme.WrappedType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private const val TOTAL_SLIDES = 10
private const val SLIDE_NAV_DURATION_MS = 240

private data class SlideFrameKey(
    val index: Int,
    val archetype: ArchetypeId,
    val generationId: Long,
    val direction: Int,
)

private data class WrappedChromeSpec(
    val label: String,
    val labelColor: Color,
    val barActiveColor: Color,
    val barCurrentColor: Color = barActiveColor,
    val barInactiveColor: Color,
    val buttonContainerColor: Color,
    val buttonContentColor: Color,
    val prevColor: Color,
    val nextColor: Color,
    val nextLabel: String = "Next",
    val nextIsReplay: Boolean = false,
)

private fun chromeSpecForSlide(index: Int, archetype: ArchetypeId): WrappedChromeSpec = when (index) {
    0 -> WrappedChromeSpec(
        label = "LastWave",
        labelColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.9f),
        barActiveColor = WrappedColors.IridescentPlatinum,
        barInactiveColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.3f),
        buttonContainerColor = WrappedColors.DarkSurfaceContainer.copy(alpha = 0.6f),
        buttonContentColor = WrappedColors.IridescentPlatinum,
        prevColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.75f),
        nextColor = WrappedColors.ArcticCyan,
    )
    1 -> WrappedChromeSpec(
        label = "LastWave // 02",
        labelColor = WrappedColors.SilkIvory.copy(alpha = 0.9f),
        barActiveColor = WrappedColors.SilkIvory,
        barCurrentColor = WrappedColors.SilkCeladon,
        barInactiveColor = WrappedColors.SilkIvory.copy(alpha = 0.25f),
        buttonContainerColor = WrappedColors.SilkTeal.copy(alpha = 0.5f),
        buttonContentColor = WrappedColors.SilkIvory,
        prevColor = WrappedColors.SilkIvory.copy(alpha = 0.85f),
        nextColor = WrappedColors.SilkCeladon,
    )
    2 -> WrappedChromeSpec(
        label = "03 / Most Played Track",
        labelColor = WrappedColors.SupernovaChampagne,
        barActiveColor = WrappedColors.IridescentPlatinum,
        barInactiveColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.3f),
        buttonContainerColor = WrappedColors.DarkSurfaceContainer.copy(alpha = 0.6f),
        buttonContentColor = WrappedColors.IridescentPlatinum,
        prevColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.75f),
        nextColor = WrappedColors.SupernovaChampagne,
    )
    3 -> WrappedChromeSpec(
        label = "04 / Top Five Songs",
        labelColor = WrappedColors.UltramarinePeriwinkle,
        barActiveColor = WrappedColors.UltramarineIce,
        barInactiveColor = WrappedColors.UltramarineIce.copy(alpha = 0.3f),
        buttonContainerColor = WrappedColors.DarkSurfaceContainer.copy(alpha = 0.6f),
        buttonContentColor = WrappedColors.UltramarineIce,
        prevColor = WrappedColors.UltramarineIce.copy(alpha = 0.75f),
        nextColor = WrappedColors.UltramarinePeriwinkle,
    )
    4 -> WrappedChromeSpec(
        label = "05 / Artist of the Year",
        labelColor = WrappedColors.IridescentPlatinum,
        barActiveColor = WrappedColors.IridescentPlatinum,
        barInactiveColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.3f),
        buttonContainerColor = WrappedColors.DarkSurfaceContainer.copy(alpha = 0.6f),
        buttonContentColor = WrappedColors.IridescentPlatinum,
        prevColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.75f),
        nextColor = WrappedColors.SupernovaChampagne,
    )
    5 -> WrappedChromeSpec(
        label = "06 / Top Five Artists",
        labelColor = WrappedColors.OceanicJadeAccent,
        barActiveColor = WrappedColors.OceanicJadeAccent,
        barInactiveColor = WrappedColors.OceanicJadeAccent.copy(alpha = 0.28f),
        buttonContainerColor = WrappedColors.DarkSurfaceContainer.copy(alpha = 0.6f),
        buttonContentColor = Color(0xFFF2F8F3),
        prevColor = Color(0xFFF2F8F3).copy(alpha = 0.75f),
        nextColor = WrappedColors.OceanicJadeAccent,
    )
    6 -> WrappedChromeSpec(
        label = "07 / Listening Rhythm",
        labelColor = WrappedColors.GoldenChampagne,
        barActiveColor = WrappedColors.GoldenChampagne,
        barInactiveColor = WrappedColors.GoldenChampagne.copy(alpha = 0.3f),
        buttonContainerColor = WrappedColors.DarkSurfaceContainer.copy(alpha = 0.6f),
        buttonContentColor = WrappedColors.GoldenChampagne,
        prevColor = WrappedColors.GoldenChampagne.copy(alpha = 0.75f),
        nextColor = WrappedColors.GoldenChampagne,
    )
    7 -> if (archetype == ArchetypeId.SUN_BRINGER) {
        WrappedChromeSpec(
            label = "08 / Listening Archetype",
            labelColor = WrappedColors.GoldenChampagne,
            barActiveColor = WrappedColors.GoldenChampagne,
            barInactiveColor = WrappedColors.GoldenChampagne.copy(alpha = 0.30f),
            buttonContainerColor = WrappedColors.DarkSurfaceContainer.copy(alpha = 0.6f),
            buttonContentColor = WrappedColors.GoldenChampagne,
            prevColor = WrappedColors.GoldenChampagne.copy(alpha = 0.80f),
            nextColor = WrappedColors.SupernovaChampagne,
            nextLabel = "Final Frame",
        )
    } else {
        WrappedChromeSpec(
            label = "08 / Listening Archetype",
            labelColor = WrappedColors.LunarSilver,
            barActiveColor = WrappedColors.LunarSilver,
            barInactiveColor = WrappedColors.LunarSilver.copy(alpha = 0.30f),
            buttonContainerColor = WrappedColors.DarkSurfaceContainer.copy(alpha = 0.6f),
            buttonContentColor = WrappedColors.IridescentPlatinum,
            prevColor = WrappedColors.LunarSilver.copy(alpha = 0.75f),
            nextColor = WrappedColors.IridescentPlatinum,
            nextLabel = "Final Frame",
        )
    }
    8 -> WrappedChromeSpec(
        label = "09 / Glass Archive",
        labelColor = WrappedColors.SupernovaChampagne,
        barActiveColor = WrappedColors.IridescentPlatinum,
        barInactiveColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.30f),
        buttonContainerColor = WrappedColors.DarkSurfaceContainer.copy(alpha = 0.65f),
        buttonContentColor = WrappedColors.IridescentPlatinum,
        prevColor = WrappedColors.IridescentPlatinum.copy(alpha = 0.75f),
        nextColor = WrappedColors.SupernovaChampagne,
        nextLabel = "Final Verdict",
    )
    else -> WrappedChromeSpec(
        label = "10 / The Final Verdict",
        labelColor = WrappedColors.VerdictIvory.copy(alpha = 0.9f),
        barActiveColor = WrappedColors.VerdictIvory.copy(alpha = 0.8f),
        barCurrentColor = WrappedColors.VerdictChampagne,
        barInactiveColor = WrappedColors.VerdictIvory.copy(alpha = 0.25f),
        buttonContainerColor = WrappedColors.VerdictCharcoal.copy(alpha = 0.7f),
        buttonContentColor = WrappedColors.VerdictIvory,
        prevColor = WrappedColors.VerdictIvory.copy(alpha = 0.75f),
        nextColor = WrappedColors.VerdictChampagne,
        nextLabel = "Replay",
        nextIsReplay = true,
    )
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
    val palette = WrappedPalettes.forSlide(0, ArchetypeId.NIGHT_RIDER)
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
            AnimatedMeshGradient(
                palette = palette,
                animated = motionPolicy.ambientAnimated,
                elapsedMsProvider = { ambientElapsedMs },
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
                        .size(44.dp)
                        .graphicsLayer { alpha = indicatorAlpha.value },
                    containerColor = WrappedColors.ArcticCyan.copy(alpha = 0.18f),
                    indicatorColor = WrappedColors.ArcticCyan,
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
                            style = WrappedType.bodyLg,
                            color = WrappedColors.IridescentPlatinum,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                WrappedStatusPillButton(
                    label = "Cancel",
                    accent = WrappedColors.IridescentPlatinum.copy(alpha = 0.78f),
                    onClick = onCancel,
                )
            }
        }
    }
}

@Composable
private fun WrappedEmptyScreen(
    year: Int,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onDebugPreview: (() -> Unit)?,
) {
    val palette = WrappedPalettes.forSlide(0, ArchetypeId.NIGHT_RIDER)
    WrappedTheme(palette = palette, animated = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.base),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedMeshGradient(palette = palette, animated = false)
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.wrapped_logo_default),
                    contentDescription = "LastWave",
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = "No listening history yet for $year",
                    style = WrappedType.headlineLg,
                    color = WrappedColors.IridescentPlatinum,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Play music in LastWave or connect Last.fm, ListenBrainz, or Libre.fm in Settings to build your $year archive.",
                    style = WrappedType.bodyMd,
                    color = WrappedColors.IridescentSilver,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WrappedStatusPillButton("Refresh", WrappedColors.ArcticCyan, onRetry)
                    WrappedStatusPillButton("Close", WrappedColors.IridescentPlatinum, onClose)
                }
                if (onDebugPreview != null) {
                    Spacer(Modifier.height(4.dp))
                    WrappedStatusPillButton("Prototype Preview", WrappedColors.SupernovaChampagne, onDebugPreview)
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
    val palette = WrappedPalettes.forSlide(0, ArchetypeId.NIGHT_RIDER)
    WrappedTheme(palette = palette, animated = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.base),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedMeshGradient(palette = palette, animated = false)
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = message,
                    style = WrappedType.bodyLg,
                    color = WrappedColors.IridescentPlatinum,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WrappedStatusPillButton("Retry", WrappedColors.ArcticCyan, onRetry)
                    WrappedStatusPillButton("Close", WrappedColors.IridescentPlatinum, onClose)
                }
            }
        }
    }
}

@Composable
private fun WrappedStatusPillButton(
    label: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(CircleShape)
            .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label.uppercase(),
            style = WrappedType.monoSm.copy(letterSpacing = 1.2.sp),
            color = accent,
        )
    }
}

@Composable
fun WrappedScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    stats: WrappedStats = WrappedMockData.stats,
    legacyBlurBitmap: ImageBitmap? = null,
    initialSlide: Int = 0,
    initialArchetype: ArchetypeId = ArchetypeId.NIGHT_RIDER,
    motionOverride: Boolean? = null,
    autoPlayEnabled: Boolean = true,
    durationsMs: List<Long> = WrappedStoryTiming.defaultDurationsMs,
) {
    var savedSlideIndex by rememberSaveable { mutableIntStateOf(initialSlide.coerceIn(0, TOTAL_SLIDES - 1)) }
    var archetype by rememberSaveable { mutableStateOf(initialArchetype) }
    var shareNote by remember { mutableStateOf<String?>(null) }

    val controller = remember(durationsMs) { WrappedStoryStateMachine(savedSlideIndex, durationsMs) }
    var storyMeta by remember(controller) { mutableStateOf(controller.state) }
    val elapsedActiveMsState = remember(controller) { mutableLongStateOf(controller.state.elapsedActiveMs) }
    val ambientElapsedMsState = remember(controller) { mutableLongStateOf(controller.state.ambientElapsedMs) }

    val syncFromController: () -> Unit = {
        val st = controller.state
        savedSlideIndex = st.slideIndex
        elapsedActiveMsState.longValue = st.elapsedActiveMs
        ambientElapsedMsState.longValue = st.ambientElapsedMs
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
    LaunchedEffect(controller, isPaused, currentGen) {
        if (isPaused) return@LaunchedEffect
        var lastNanos = 0L
        var carryNanos = 0L
        while (!controller.state.isPaused && controller.state.generationId == currentGen) {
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
    val palette = WrappedPalettes.forSlide(slideIndex, archetype)
    val chromeSpec = chromeSpecForSlide(slideIndex, archetype)
    val density = LocalDensity.current
    val dragThresholdPx = with(density) { 42.dp.toPx() }

    val triggerShare: () -> Unit = {
        val title = WrappedMockData.slideTitles.getOrElse(slideIndex) { "Wrapped" }
        shareNote = "Share preview ($title) ready in Phase 5"
    }

    WrappedTheme(palette = palette, animated = motionActive) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(palette.base),
        ) {
            // Layer 0: Shared pausable background gradient mesh
            AnimatedMeshGradient(
                palette = palette,
                animated = motionActive && !isPaused,
                elapsedMsProvider = { ambientElapsedMsState.longValue },
            )

            // Layer 1: Unified Story Viewport (left/right tap, hold-to-pause, release-to-resume, swipe)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(controller, dragThresholdPx) {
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
                                    if (isDrag) {
                                        change.consume()
                                    }
                                }
                            } catch (_: CancellationException) {
                                cancelled = true
                            } finally {
                                controller.setPauseReason(PauseReason.HOLD, false)
                                syncFromController()
                            }

                            if (cancelled) return@awaitEachGesture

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
                )

                val activeContinuousMotion = motionActive && !isPaused

                AnimatedContent(
                    targetState = frameKey,
                    modifier = Modifier.fillMaxSize(),
                    contentKey = { "${it.index}-${it.archetype}-${it.generationId}" },
                    transitionSpec = {
                        val dur = if (motionActive) SLIDE_NAV_DURATION_MS else 0
                        val navDir = targetState.direction
                        val enter = slideInHorizontally(tween(dur, easing = WrappedMotionSpec.SlideNavEase)) { fullWidth ->
                            if (motionActive) navDir * fullWidth else 0
                        }
                        val exit = slideOutHorizontally(tween(dur, easing = WrappedMotionSpec.SlideNavEase)) { fullWidth ->
                            if (motionActive) -navDir * fullWidth else 0
                        }
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    },
                    label = "wrappedSlideHost",
                ) { state ->
                    // Freeze exiting slides at their last rendered frame instead of jumping to incoming elapsed=0
                    val isCurrentSlide =
                        state.index == storyMeta.slideIndex && state.generationId == storyMeta.generationId
                    var frozenElapsedMs by remember(state.index, state.generationId) {
                        mutableLongStateOf(elapsedActiveMsState.longValue)
                    }
                    var frozenAmbientMs by remember(state.index, state.generationId) {
                        mutableLongStateOf(ambientElapsedMsState.longValue)
                    }
                    val activeElapsedProvider: () -> Long = {
                        if (isCurrentSlide) {
                            val current = elapsedActiveMsState.longValue
                            frozenElapsedMs = current
                            current
                        } else {
                            frozenElapsedMs
                        }
                    }
                    val activeAmbientProvider: () -> Long = {
                        if (isCurrentSlide) {
                            val current = ambientElapsedMsState.longValue
                            frozenAmbientMs = current
                            current
                        } else {
                            frozenAmbientMs
                        }
                    }
                    when (state.index) {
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
                            ambientAnimated = activeContinuousMotion,
                            elapsedMsProvider = activeElapsedProvider,
                            ambientElapsedMsProvider = activeAmbientProvider,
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

            // Layer 2: Single Persistent Story Header & Real-Time Segmented Progress Bar (zero transition ghosting)
            WrappedHeader(
                slideIndex = slideIndex,
                totalSlides = TOTAL_SLIDES,
                label = chromeSpec.label,
                labelColor = chromeSpec.labelColor,
                barActiveColor = chromeSpec.barActiveColor,
                barCurrentColor = chromeSpec.barCurrentColor,
                barInactiveColor = chromeSpec.barInactiveColor,
                buttonContainerColor = chromeSpec.buttonContainerColor,
                buttonContentColor = chromeSpec.buttonContentColor,
                activeProgressProvider = {
                    val dur = storyMeta.currentDurationMs.toFloat().coerceAtLeast(1f)
                    (elapsedActiveMsState.longValue.toFloat() / dur).coerceIn(0f, 1f)
                },
                isCompleted = storyMeta.isCompleted,
                onGoTo = { target ->
                    controller.selectSegment(target)
                    syncFromController()
                },
                onShare = triggerShare,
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
                        if (chromeSpec.nextIsReplay) {
                            controller.replay()
                        } else {
                            controller.selectSegment(slideIndex + 1)
                        }
                        syncFromController()
                    },
                    prevColor = chromeSpec.prevColor,
                    nextColor = chromeSpec.nextColor,
                    nextLabel = chromeSpec.nextLabel,
                    nextIsReplay = chromeSpec.nextIsReplay,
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
                        .background(Color(0xD90A0E18))
                        .border(1.dp, palette.accent.copy(alpha = 0.35f), CircleShape)
                        .padding(3.dp),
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

            // Non-blocking Phase 5 share-readiness notice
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
                        .background(WrappedColors.DarkSurfaceContainer.copy(alpha = 0.94f))
                        .border(1.dp, WrappedColors.IridescentPlatinum.copy(alpha = 0.22f), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = shareNote.orEmpty(),
                        style = WrappedType.monoSm,
                        color = WrappedColors.IridescentPlatinum,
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
            text = label.uppercase(),
            style = WrappedType.monoSm,
            color = if (selected) accent else WrappedColors.IridescentSilver,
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
