package com.lastwave.app.ui.common

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalDensity
import com.lastwave.app.ui.skin.LocalSkinCorners
import com.lastwave.app.ui.skin.SkinScreen
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/**
 * Optional host callback provided by parent containers (such as LastWaveNavHost)
 * so underlying destinations stay placed while a predictive back drag is active.
 */
val LocalPredictiveBackProgressSink = compositionLocalOf<((Float) -> Unit)?> { null }
val LocalPredictiveBackCommitSink = compositionLocalOf<((Boolean) -> Unit)?> { null }
val LocalPredictiveBackActive = compositionLocalOf { false }
val LocalPredictiveBackEnabled = compositionLocalOf { true }
internal val LocalPredictiveBackBlur = compositionLocalOf { false }

// Quantize only the effect, never gesture progress or navigation. Index zero clears the layer.
internal fun backBlurStep(progress: Float, exit: Float): Int =
    (progress.coerceIn(0f, 1f) * (1f - exit.coerceIn(0f, 1f)) * 24f + 0.5f).toInt()


internal val LocalBackPreview = compositionLocalOf { false }

// Return to zero at either endpoint. A cancelled gesture simply retraces the same curve.
internal fun previewBlurStep(progress: Float): Int =
    backBlurStep((1f - kotlin.math.abs(2f * progress - 1f)).coerceIn(0f, 1f), 0f)

@Composable
internal fun Modifier.destinationBlur(progress: () -> Float): Modifier {
    val blurEnabled = LocalPredictiveBackBlur.current && android.os.Build.VERSION.SDK_INT >= 31 &&
        !com.lastwave.app.ui.player.rememberPlayerReduceMotion()
    val density = LocalDensity.current.density
    val blurEffects = remember(blurEnabled, density) {
        if (blurEnabled) Array(25) { step ->
            val radius = density * step / 3f
            if (step == 0) null else BlurEffect(radius, radius, TileMode.Clamp)
        } else null
    }
    if (blurEffects == null) return this
    return graphicsLayer { renderEffect = blurEffects[previewBlurStep(progress())] }
}

@Composable
internal fun BackPreview(progress: () -> Float, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().destinationBlur(progress)
            .graphicsLayer { translationX = -size.width * 0.25f * (1f - progress()) }
            .background(MaterialTheme.colorScheme.background)
            .clearAndSetSemantics { },
    ) {
        BackDispatchGate(suppressed = true) {
            CompositionLocalProvider(
                LocalBackPreview provides true,
                LocalPredictiveBackProgressSink provides null,
                LocalPredictiveBackCommitSink provides null,
                content = content,
            )
        }
    }
}

enum class PredictiveBackStyle {
    /** Default Material 3 card scale + shift away from the swiped edge. */
    CardShift,
    /** Full-width sheet slides straight down with rounded top corners. */
    VerticalSlide,
}

internal data class PredictiveBackTransform(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val cornerRadius: Dp,
)

/**
 * Computes vertical slide-down predictive back parameters matching a modal player sheet:
 * stays full-width (`scale = 1f`, `translationX = 0f`), rounds top corners smoothly to 28dp,
 * and translates straight down to reveal the screen behind the top edge.
 */
internal fun computeVerticalSlidePredictiveBackTransform(
    progress: Float,
    heightPx: Float,
): PredictiveBackTransform {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f) {
        return PredictiveBackTransform(
            scale = 1f,
            translationX = 0f,
            translationY = 0f,
            cornerRadius = 0.dp,
        )
    }
    val cornerFraction = (p * 3f).coerceIn(0f, 1f)
    return PredictiveBackTransform(
        scale = 1f,
        translationX = 0f,
        translationY = 0.28f * heightPx.coerceAtLeast(1f) * p,
        cornerRadius = lerp(0.dp, 28.dp, cornerFraction),
    )
}

/**
 * Computes horizontal slide-out Predictive Back parameters:
 * - Keeps full screen height (`scale = 1f`, `translationY = 0f`).
 * - Always slides left-to-right (`+0.85 * width * p`) regardless of which edge
 *   initiated the gesture, revealing the underlying screen cleanly from the left.
 * - Smoothly rounds corners to 28dp while detaching from the edge.
 */
internal fun computePredictiveBackTransform(
    progress: Float,
    swipeEdge: Int,
    touchYFraction: Float,
    widthPx: Float,
    heightPx: Float,
    edgeMarginPx: Float,
): PredictiveBackTransform {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f) {
        return PredictiveBackTransform(
            scale = 1f,
            translationX = 0f,
            translationY = 0f,
            cornerRadius = 0.dp,
        )
    }
    val cornerFraction = (p * 4f).coerceIn(0f, 1f)
    return PredictiveBackTransform(
        scale = 1f,
        translationX = widthPx.coerceAtLeast(1f) * 0.85f * p,
        translationY = 0f,
        cornerRadius = lerp(0.dp, 28.dp, cornerFraction),
    )
}

/**
 * Wraps a pushed screen or overlay with Material 3 Predictive Back visuals:
 * as the user drags from either screen edge, the surface scales down toward 90%,
 * rounds its corners to 28dp, and shifts away from the swiped edge while dimming
 * a scrim over whatever sits underneath.
 */
@Composable
fun PredictiveBackScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
    /** The main tab shown, for a skin's app background; pushed screens go by their route. */
    tab: String? = null,
    cardBackgroundColor: Color = Color.Unspecified,
    resetKey: Any? = Unit,
    animateCommitExit: Boolean = true,
    style: PredictiveBackStyle = PredictiveBackStyle.CardShift,
    onProgress: ((Float) -> Unit)? = null,
    onPredictiveCommit: (() -> Unit)? = null,
    preview: (@Composable () -> Unit)? = null,
    // An edge-to-edge surface can already be painted behind this inset content.
    previewCover: Modifier? = null,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val commitExit = remember { Animatable(0f) }
    val gestureScope = rememberCoroutineScope()
    var resetJob by remember { mutableStateOf<Job?>(null) }
    var committing by remember { mutableStateOf(false) }
    var predictiveBackActive by remember { mutableStateOf(false) }

    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var touchYFraction by remember { mutableFloatStateOf(0.5f) }
    var containerHeightPx by remember { mutableFloatStateOf(1f) }

    val latestOnBack by rememberUpdatedState(onBack)
    val latestOnProgress by rememberUpdatedState(onProgress)
    val latestOnPredictiveCommit by rememberUpdatedState(onPredictiveCommit)
    val progressSink = LocalPredictiveBackProgressSink.current
    val latestSink by rememberUpdatedState(progressSink)
    val commitSink = LocalPredictiveBackCommitSink.current
    val latestCommitSink by rememberUpdatedState(commitSink)
    val globalEnabled = LocalPredictiveBackEnabled.current
    val interactiveEnabled = enabled && globalEnabled && !LocalBackPreview.current

    val notifyProgress: (Float) -> Unit = { value ->
        latestOnProgress?.invoke(value)
        latestSink?.invoke(value)
    }

    LaunchedEffect(interactiveEnabled, resetKey) {
        if (!committing && (!interactiveEnabled || progress.value > 0f || commitExit.value > 0f)) {
            progress.snapTo(0f)
            commitExit.snapTo(0f)
            predictiveBackActive = false
            notifyProgress(0f)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            predictiveBackActive = false
            if (progress.value > 0f || commitExit.value > 0f || committing) {
                notifyProgress(0f)
            }
        }
    }

    BackHandler(enabled = enabled && !globalEnabled) {
        latestOnBack()
    }

    PredictiveBackHandler(enabled = interactiveEnabled) { backEvents ->
        resetJob?.cancelAndJoin()
        resetJob = null
        committing = false
        predictiveBackActive = false
        commitExit.snapTo(0f)
        var committed = false
        var hadDragProgress = false
        try {
            backEvents.collect { event ->
                if (event.progress > 0f) {
                    hadDragProgress = true
                    predictiveBackActive = true
                }
                edge = event.swipeEdge
                touchYFraction = (event.touchY / containerHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                progress.snapTo(event.progress)
                notifyProgress(event.progress)
            }
            committed = true
            // Skip the predictive exit slide when Back completed without drag progress
            // (e.g. three-button navigation) so hosts never animate over a blank background.
            if (animateCommitExit && hadDragProgress) {
                // Smoothly slide the opaque rounded card all the way off-screen before popping
                // so the underlying page is revealed cleanly without fading or flashing.
                committing = true
                val startProgress = progress.value
                commitExit.animateTo(1f, ExpressiveMotion.pageSlideCommitSpec()) {
                    notifyProgress(startProgress + (1f - startProgress) * value)
                }
                notifyProgress(1f)
                latestCommitSink?.invoke(true)
                latestOnPredictiveCommit?.invoke()
                latestOnBack()
                // Run the reset in gestureScope so flipping enabled = false in latestOnBack()
                // does not cancel the 2-frame hold and strand commitExit at 1f.
                gestureScope.launch {
                    withFrameNanos { }
                    withFrameNanos { }
                    progress.snapTo(0f)
                    commitExit.snapTo(0f)
                    predictiveBackActive = false
                    notifyProgress(0f)
                    committing = false
                }
            } else if (!animateCommitExit && hadDragProgress) {
                // Relax the predictive card transform smoothly alongside the host's own
                // collapse motion (e.g. PlayerHost's miniplayer morph) instead of snapping to 1.0x.
                committing = true
                latestOnBack()
                resetJob = gestureScope.launch {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.94f,
                            stiffness = 340f,
                            visibilityThreshold = 0.002f,
                        ),
                    ) {
                        notifyProgress(value)
                    }
                    commitExit.snapTo(0f)
                    predictiveBackActive = false
                    notifyProgress(0f)
                    committing = false
                }
            } else {
                latestOnBack()
                progress.snapTo(0f)
                commitExit.snapTo(0f)
                predictiveBackActive = false
                notifyProgress(0f)
                committing = false
            }
        } finally {
            if (!committed && progress.value > 0f) {
                resetJob = gestureScope.launch {
                    // Use non-bouncy tween so cancel never overshoots below 0f and flickers clip/shadow.
                    progress.animateTo(0f, ExpressiveMotion.pageSlideFloatSpec()) {
                        notifyProgress(value.coerceAtLeast(0f))
                    }
                    predictiveBackActive = false
                    notifyProgress(0f)
                }
            } else if (!committed) {
                predictiveBackActive = false
            }
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .then(if (backgroundColor != Color.Transparent) Modifier.background(backgroundColor) else Modifier)
            .onGloballyPositioned { coords -> containerHeightPx = coords.size.height.toFloat() },
    ) {
        if (backgroundColor == Color.Transparent && preview == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = progress.value
                        val exit = commitExit.value
                        val ramp = (p * 4f).coerceIn(0f, 1f)
                        alpha = when {
                            p <= 0f -> 0f
                            style == PredictiveBackStyle.VerticalSlide -> ramp * 0.14f * (1f - 0.5f * p) * (1f - exit)
                            else -> ramp * 0.22f * (1f - p) * (1f - exit)
                        }
                    }
                    .background(Color.Black),
            )
        }
        // Only the destination receives a blur. The screen under the finger stays crisp.
        val showPreview by remember { androidx.compose.runtime.derivedStateOf { progress.value > 0f } }
        if (showPreview && preview != null) {
            BackPreview({ progress.value + (1f - progress.value) * commitExit.value }, preview)
        }
        val corners = LocalSkinCorners.current
        val resolvedCardBg = when {
            cardBackgroundColor != Color.Unspecified -> cardBackgroundColor
            backgroundColor != Color.Transparent -> backgroundColor
            else -> Color.Transparent
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value
                    val exit = commitExit.value
                    if (p > 0f || exit > 0f) {
                        if (style == PredictiveBackStyle.VerticalSlide) {
                            val transform = computeVerticalSlidePredictiveBackTransform(
                                progress = p,
                                heightPx = size.height,
                            )
                            val targetExitY = size.height * 1.05f
                            scaleX = 1f
                            scaleY = 1f
                            translationX = 0f
                            translationY = transform.translationY + (targetExitY - transform.translationY) * exit
                            alpha = 1f
                            val topRadius = transform.cornerRadius.coerceAtLeast(28.dp * exit)
                            shape = RoundedCornerShape(
                                topStart = topRadius,
                                topEnd = topRadius,
                                bottomStart = 0.dp,
                                bottomEnd = 0.dp,
                            )
                            clip = true
                            shadowElevation = 24f * (p * 4f).coerceIn(0f, 1f).coerceAtLeast(exit)
                        } else {
                            val transform = computePredictiveBackTransform(
                                progress = p,
                                swipeEdge = edge,
                                touchYFraction = touchYFraction,
                                widthPx = size.width,
                                heightPx = size.height,
                                edgeMarginPx = 8.dp.toPx(),
                            )
                            val targetExitX = size.width * 1.05f
                            scaleX = transform.scale
                            scaleY = transform.scale
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                            translationX = transform.translationX + (targetExitX - transform.translationX) * exit
                            translationY = transform.translationY * (1f - exit)
                            alpha = 1f
                            shape = corners.single(transform.cornerRadius.coerceAtLeast(28.dp * exit))
                            clip = true
                            shadowElevation = 24f * (p * 4f).coerceIn(0f, 1f).coerceAtLeast(exit)
                        }
                    } else {
                        scaleX = 1f
                        scaleY = 1f
                        translationX = 0f
                        translationY = 0f
                        alpha = 1f
                        clip = false
                        shadowElevation = 0f
                    }
                }
                .then(when {
                    previewCover != null -> if (showPreview) previewCover else Modifier
                    resolvedCardBg != Color.Transparent -> Modifier.background(resolvedCardBg)
                    else -> Modifier
                }),
        ) {
            CompositionLocalProvider(
                LocalPredictiveBackProgressSink provides null,
                LocalPredictiveBackCommitSink provides null,
                LocalPredictiveBackActive provides predictiveBackActive,
            ) {
                // Inside the card, whose own fill would otherwise cover a skin's background.
                SkinScreen(tab, content)
            }
        }
    }
}

/**
 * Suppresses back handlers inside [content] while [suppressed] is true by routing them
 * to a disconnected [OnBackPressedDispatcher] that is never attached to the window.
 */
@Composable
fun BackDispatchGate(
    suppressed: Boolean,
    content: @Composable () -> Unit,
) {
    val realOwner = LocalOnBackPressedDispatcherOwner.current
    if (realOwner == null) {
        content()
        return
    }
    val suppressedOwner = remember(realOwner) {
        createSuppressedBackDispatcherOwner(realOwner.lifecycle)
    }
    val activeOwner = if (suppressed) suppressedOwner else realOwner
    CompositionLocalProvider(
        LocalOnBackPressedDispatcherOwner provides activeOwner,
        content = content,
    )
}

internal fun createSuppressedBackDispatcherOwner(
    lifecycle: Lifecycle,
): OnBackPressedDispatcherOwner = object : OnBackPressedDispatcherOwner {
    override val lifecycle: Lifecycle = lifecycle
    override val onBackPressedDispatcher: OnBackPressedDispatcher = OnBackPressedDispatcher()
}
