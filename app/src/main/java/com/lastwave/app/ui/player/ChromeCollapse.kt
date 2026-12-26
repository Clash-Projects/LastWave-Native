package com.lastwave.app.ui.player

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Decides compact vs expanded chrome from list scroll deltas. Direction must hold for
 * [thresholdPx] before the state flips, so fling tails and finger jitter never toggle it.
 */
internal class ScrollCollapseTracker(private val thresholdPx: Float) {
    var collapsed = false
        private set
    private var travel = 0f

    /**
     * [consumedY] is what the list (and anything nested in it) scrolled, negative towards
     * the list end. [availableY] is what nobody consumed: positive means the list is
     * already at its top, which always expands.
     */
    fun onScroll(consumedY: Float, availableY: Float): Boolean {
        if (availableY > 0f) return reset()
        if (consumedY == 0f) return collapsed
        if (travel * consumedY < 0f) travel = 0f
        travel += consumedY
        if (abs(travel) >= thresholdPx) {
            collapsed = travel < 0f
            travel = 0f
        }
        return collapsed
    }

    fun reset(): Boolean {
        travel = 0f
        collapsed = false
        return false
    }
}

/**
 * Scroll-driven collapse of the nav bar + mini player. Everything reads the single
 * [progress] (0 expanded, 1 compact) from layout/draw lambdas, never in composition.
 */
@Stable
internal class ChromeCollapseState(thresholdPx: Float) {
    private val tracker = ScrollCollapseTracker(thresholdPx)
    internal val animatable = Animatable(0f)
    internal var collapsed by mutableStateOf(false)
        private set
    /** Safe-area width of the navigation overlay host so centered bars slide accurately to the corner. */
    internal var safeWidthPx: Float = 0f

    val progress: () -> Float = { animatable.value }

    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            collapsed = tracker.onScroll(consumed.y, available.y)
            return Offset.Zero
        }
    }

    fun expand() {
        collapsed = tracker.reset()
    }
}

internal val LocalChromeCollapse = staticCompositionLocalOf<ChromeCollapseState?> { null }

// Slightly softer critically damped spring so both stages (shrink to circle -> slide to corner)
// read clearly with no overshoot and preserve velocity when interrupted mid-scroll.
private val ChromeCollapseSpec = spring<Float>(
    dampingRatio = 0.90f,
    stiffness = 220f,
    visibilityThreshold = 0.001f,
)

/** [enabled] is false off the main tabs; the chrome then snaps back to expanded. */
@Composable
internal fun rememberChromeCollapseState(enabled: Boolean): ChromeCollapseState {
    val thresholdPx = with(LocalDensity.current) { 28.dp.toPx() }
    val state = remember { ChromeCollapseState(thresholdPx) }
    LaunchedEffect(state, enabled) {
        state.expand()
        if (!enabled) {
            state.animatable.snapTo(0f)
            return@LaunchedEffect
        }
        snapshotFlow { state.collapsed }.collect { collapsed ->
            // A new animateTo preempts the running one and starts from its velocity.
            launch { state.animatable.animateTo(if (collapsed) 1f else 0f, ChromeCollapseSpec) }
        }
    }
    return state
}

// Compact row geometry, shared by the nav pill and the mini player that docks beside it.
internal val CompactPillSize = 56.dp
internal val CompactRowStartMargin = 14.dp
internal val CompactRowBottomMargin = 12.dp
internal val CompactRowGap = 8.dp

private fun smoothStep(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

internal data class NavCollapseFrame(
    /** Stage 1 (0.00 -> 0.56): bar right (end) edge shrinks inward to CompactPillSize. */
    val shrinkFraction: Float,
    /** Stage 2 (0.50 -> 1.00): the single circular Feed pill slides to the start corner. */
    val slideFraction: Float,
    /** Non-anchor tabs (Stats, Library) fade cleanly before the shrinking edge reaches them. */
    val otherTabsAlpha: Float,
    /** Anchor tab text label ("Feed") fades cleanly. */
    val labelAlpha: Float,
    /** Inner selection droplet / pill highlight melts softly into the circle. */
    val indicatorAlpha: Float,
    /** Single anchor icon glides smoothly from its rest position to circle dead center. */
    val iconCenterFraction: Float,
)

internal data class NavCollapseGeometry(
    val capsuleWidthPx: Float,
    val capsuleHeightPx: Float,
    val capsuleLeftPx: Float,
    val capsuleTopPx: Float,
    val iconTranslationX: Float,
    val iconTranslationY: Float,
)

/**
 * Single-element collapse choreography: the bar itself shrinks from its end edge into a
 * [CompactPillSize] circle around the anchor (Feed / selected) icon, then that exact same
 * circle and icon slide smoothly to the start corner with no crossfade or duplicate icon.
 */
internal fun computeNavCollapseFrame(progress: Float): NavCollapseFrame {
    val p = progress.coerceIn(0f, 1f)
    return NavCollapseFrame(
        shrinkFraction = smoothStep((p / 0.56f).coerceIn(0f, 1f)),
        slideFraction = smoothStep(((p - 0.50f) / 0.50f).coerceIn(0f, 1f)),
        otherTabsAlpha = 1f - smoothStep((p / 0.22f).coerceIn(0f, 1f)),
        labelAlpha = 1f - smoothStep((p / 0.22f).coerceIn(0f, 1f)),
        indicatorAlpha = 1f - smoothStep(((p - 0.12f) / 0.28f).coerceIn(0f, 1f)),
        iconCenterFraction = smoothStep(((p - 0.04f) / 0.44f).coerceIn(0f, 1f)),
    )
}

/**
 * Computes the capsule bounds and anchor icon translation relative to the bar's inner capsule
 * coordinate space so capsule and icon move as one rigid circle during Stage 2.
 */
internal fun computeNavCollapseGeometry(
    frame: NavCollapseFrame,
    barWidthPx: Float,
    barHeightPx: Float,
    safeWidthPx: Float,
    pillSizePx: Float,
    barBottomMarginPx: Float,
    targetStartMarginPx: Float,
    targetBottomMarginPx: Float,
    restIconCenterX: Float,
    restIconCenterY: Float,
    isLtr: Boolean,
): NavCollapseGeometry {
    val effectiveSafeW = if (safeWidthPx > 0f) safeWidthPx else barWidthPx
    val barStartXInSafe = ((effectiveSafeW - barWidthPx) * 0.5f).coerceAtLeast(0f)
    val capsuleW = lerp(barWidthPx, pillSizePx, frame.shrinkFraction)
    val capsuleH = lerp(barHeightPx, pillSizePx, frame.shrinkFraction)
    val slideDx = if (isLtr) {
        (targetStartMarginPx - barStartXInSafe) * frame.slideFraction
    } else {
        (barStartXInSafe - targetStartMarginPx) * frame.slideFraction
    }
    val slideDy = (barBottomMarginPx - targetBottomMarginPx) * frame.slideFraction
    val capsuleLeft = (if (isLtr) 0f else barWidthPx - capsuleW) + slideDx
    val capsuleTop = (barHeightPx - capsuleH) + slideDy
    val circleRestCenterX = if (isLtr) pillSizePx * 0.5f else barWidthPx - pillSizePx * 0.5f
    val circleRestCenterY = barHeightPx - pillSizePx * 0.5f
    val iconTx = (circleRestCenterX - restIconCenterX) * frame.iconCenterFraction + slideDx
    val iconTy = (circleRestCenterY - restIconCenterY) * frame.iconCenterFraction + slideDy
    return NavCollapseGeometry(
        capsuleWidthPx = capsuleW,
        capsuleHeightPx = capsuleH,
        capsuleLeftPx = capsuleLeft,
        capsuleTopPx = capsuleTop,
        iconTranslationX = iconTx,
        iconTranslationY = iconTy,
    )
}

/**
 * Computes collapse geometry for a full-width edge-to-edge bottom bar whose surface includes
 * [bottomInsetPx]. Lifts the capsule out of the gesture area during Stage 1 so the anchor icon
 * glides cleanly into the collapsed circle without dipping down and bouncing back up.
 */
internal fun computeFlatNavCollapseGeometry(
    frame: NavCollapseFrame,
    barWidthPx: Float,
    barHeightPx: Float,
    bottomInsetPx: Float,
    pillSizePx: Float,
    targetStartMarginPx: Float,
    targetBottomMarginPx: Float,
    restIconCenterX: Float,
    restIconCenterY: Float,
    isLtr: Boolean,
): NavCollapseGeometry {
    val capsuleW = lerp(barWidthPx, pillSizePx, frame.shrinkFraction)
    val capsuleH = lerp(barHeightPx, pillSizePx, frame.shrinkFraction)
    val targetLiftPx = bottomInsetPx + targetBottomMarginPx
    val liftPx = targetLiftPx * frame.shrinkFraction
    val slideDx = if (isLtr) {
        targetStartMarginPx * frame.slideFraction
    } else {
        -targetStartMarginPx * frame.slideFraction
    }
    val capsuleLeft = (if (isLtr) 0f else barWidthPx - capsuleW) + slideDx
    val capsuleTop = barHeightPx - capsuleH - liftPx
    val circleRestCenterX = if (isLtr) pillSizePx * 0.5f else barWidthPx - pillSizePx * 0.5f
    val circleRestCenterY = barHeightPx - targetLiftPx - pillSizePx * 0.5f
    val iconTx = (circleRestCenterX - restIconCenterX) * frame.iconCenterFraction + slideDx
    val iconTy = (circleRestCenterY - restIconCenterY) * frame.iconCenterFraction
    return NavCollapseGeometry(
        capsuleWidthPx = capsuleW,
        capsuleHeightPx = capsuleH,
        capsuleLeftPx = capsuleLeft,
        capsuleTopPx = capsuleTop,
        iconTranslationX = iconTx,
        iconTranslationY = iconTy,
    )
}

/** Horizontal shift starts as the pill slides to the corner so room opens beside it. */
internal fun computeDockBesidePillShiftXFraction(progress: Float): Float =
    smoothStep(((progress.coerceIn(0f, 1f) - 0.50f) / 0.50f).coerceIn(0f, 1f))

/** Vertical drop lags slightly behind shiftX so the mini player never overlaps the Feed pill. */
internal fun computeDockBesidePillShiftYFraction(progress: Float): Float =
    smoothStep(((progress.coerceIn(0f, 1f) - 0.60f) / 0.40f).coerceIn(0f, 1f))

/**
 * Transparent clickable target positioned over the collapsed circle so tapping it reliably
 * expands the nav bar without triggering tab-scrub gestures inside the bar.
 */
@Composable
internal fun CollapsedNavPillHitTarget(
    progress: () -> Float,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(start = CompactRowStartMargin, bottom = CompactRowBottomMargin)
            .size(CompactPillSize)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    if (progress() > 0.55f) placeable.place(0, 0)
                }
            }
            .clip(CircleShape)
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    )
}

private fun navBarFade(progress: Float) = (progress / 0.5f).coerceIn(0f, 1f)

/**
 * For a skin's own bar; LastWave's bars collapse themselves.
 * The full bar shrinks towards its start edge and fades out over the first half.
 * Once invisible it is left unplaced, so the compact player row under it takes the touches.
 */
internal fun Modifier.collapsingNavBar(progress: () -> Float): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val pivotX = if (layoutDirection == LayoutDirection.Ltr) 0f else 1f
        layout(placeable.width, placeable.height) {
            if (navBarFade(progress()) < 1f) {
                placeable.placeWithLayer(0, 0) {
                    val t = navBarFade(progress())
                    alpha = 1f - t
                    scaleX = lerp(1f, 0.7f, t)
                    scaleY = scaleX
                    transformOrigin = TransformOrigin(pivotX, 1f)
                }
            }
        }
    }

/** Positions and sizes the compact nav pill; it grows in as the bar fades and is unplaced while expanded. */
@Composable
internal fun Modifier.collapsedNavPill(progress: () -> Float): Modifier = this
    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
    .padding(start = CompactRowStartMargin, bottom = CompactRowBottomMargin)
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (progress() > 0f) {
                placeable.placeWithLayer(0, 0) {
                    val t = ((progress() - 0.3f) / 0.5f).coerceIn(0f, 1f)
                    alpha = t
                    scaleX = lerp(0.6f, 1f, t)
                    scaleY = scaleX
                }
            }
        }
    }
    .size(CompactPillSize)

/**
 * Moves the mini player into the collapsed nav row, beside the pill. [lift] is its expanded
 * gap above the bottom inset. Done in layout, not as a draw translation, so the card's touch
 * bounds and the bounds the full player morphs from follow it.
 */
internal fun Modifier.dockBesidePill(lift: Dp, progress: () -> Float, besidePill: Boolean = true): Modifier =
    layout { measurable, constraints ->
        val p = progress()
        // A skin's merged bar has no pill: the card takes the whole row.
        val shiftX = if (besidePill) ((CompactPillSize + CompactRowGap).toPx() * computeDockBesidePillShiftXFraction(p)).roundToInt() else 0
        val shiftY = ((lift - CompactRowBottomMargin).toPx() * computeDockBesidePillShiftYFraction(p)).roundToInt()
        val placeable = measurable.measure(constraints.offset(horizontal = -shiftX))
        // Reporting less height than measured drops the card by shiftY; only the empty
        // bottom padding hangs below the screen edge.
        layout(placeable.width + shiftX, (placeable.height - shiftY).coerceAtLeast(0)) {
            placeable.placeRelative(shiftX, 0)
        }
    }

/** Draw-phase scale towards [compact]; the control keeps its laid-out touch target. */
internal fun Modifier.collapseScale(compact: Float, progress: () -> Float): Modifier =
    graphicsLayer {
        scaleX = lerp(1f, compact, progress())
        scaleY = scaleX
    }

/** Square box whose side follows [progress]; measured in the layout phase only. */
internal fun Modifier.collapseSquare(expanded: Dp, compact: Dp, progress: () -> Float): Modifier =
    layout { measurable, _ ->
        val side = lerp(expanded.toPx(), compact.toPx(), progress()).roundToInt()
        val placeable = measurable.measure(Constraints.fixed(side, side))
        layout(side, side) { placeable.place(0, 0) }
    }

/** Fixed height that follows [progress]. */
internal fun Modifier.collapseHeight(expanded: Dp, compact: Dp, progress: () -> Float): Modifier =
    layout { measurable, constraints ->
        val height = lerp(expanded.toPx(), compact.toPx(), progress()).roundToInt()
        val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(placeable.width, height) { placeable.place(0, 0) }
    }

/** Equal top and bottom padding that follows [progress]. */
internal fun Modifier.collapseVerticalPadding(expanded: Dp, compact: Dp, progress: () -> Float): Modifier =
    layout { measurable, constraints ->
        val pad = lerp(expanded.toPx(), compact.toPx(), progress()).roundToInt()
        val placeable = measurable.measure(constraints.offset(vertical = -2 * pad))
        layout(placeable.width, constraints.constrainHeight(placeable.height + 2 * pad)) {
            placeable.place(0, pad)
        }
    }
