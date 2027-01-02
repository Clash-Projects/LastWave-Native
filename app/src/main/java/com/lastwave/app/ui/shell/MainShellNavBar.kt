package com.lastwave.app.ui.shell

import androidx.compose.foundation.indication
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import com.lastwave.app.ui.theme.LocalIosTheme
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Leaderboard
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.player.CompactPillSize
import com.lastwave.app.ui.player.CompactRowBottomMargin
import com.lastwave.app.ui.player.CompactRowStartMargin
import com.lastwave.app.ui.player.LocalChromeCollapse
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import com.lastwave.app.ui.player.computeFlatNavCollapseGeometry
import com.lastwave.app.ui.player.computeNavCollapseFrame
import com.lastwave.app.ui.player.computeNavCollapseGeometry
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.CornerBasedShape
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.LocalLiquidTabsNavBar
import com.lastwave.app.ui.theme.LocalMd3NavBar
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.liquidGlassChrome
import com.lastwave.app.ui.theme.liquidGlassContainerColor
import com.lastwave.app.ui.theme.LayerBackdrop

/** Shared with any screen hosted inside [MainShell] so their scrolling
 *  lists know how much bottom content padding to reserve — the nav
 *  overlays content (it's not a Scaffold bottomBar reserving space), so
 *  each screen leaves this much room for its last item to clear it. */
object FloatingNavDefaults {
    val ContentBottomPadding = 112.dp

    /**
     * Full bottom clearance for edge-to-edge scrolling content: the floating
     * dock's visual height + margins ([ContentBottomPadding]) PLUS the live
     * navigation-bar (gesture area) inset. Screens that let their list draw
     * beneath the transparent gesture area must use this instead of the raw
     * constant, otherwise the last row hides behind the dock/gesture bar.
     */
    @Composable
    fun contentBottomPadding(): Dp {
        val hideNav = com.lastwave.app.ui.theme.LocalHideNavTabs.current
        val skinNav = com.lastwave.app.ui.skin.LocalSkin.current?.chrome?.navBar
        val basePadding = when {
            hideNav -> 16.dp
            skinNav != null -> skinNav.clearance.dp
            LocalLiquidTabsNavBar.current || LocalLiquidGlass.current -> 84.dp
            LocalMd3NavBar.current -> ContentBottomPadding
            !LocalLiquidGlass.current -> 94.dp
            else -> 80.dp
        }
        return basePadding +
            LocalMiniPlayerScrollClearance.current +
            WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
    }
}

private val DockShape: CornerBasedShape @Composable @ReadOnlyComposable get() = SkinCornerShape(32.dp)

internal fun flatNavigation(ios: Boolean, material: Boolean, tabs: Boolean, glass: Boolean) =
    !material && (!ios || (!tabs && !glass))

private fun <T> navSpring() = ExpressiveMotion.spatialSpring<T>()

@Composable
internal fun FloatingNavBar(
    backdrop: LayerBackdrop?,
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    collapseProgress: () -> Float = { 0f },
) {
    val liquidGlass = LocalLiquidGlass.current
    val ios = LocalIosTheme.current
    val md3NavBar = LocalMd3NavBar.current
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val chromeCollapse = LocalChromeCollapse.current
    val pillSizePx = with(density) { CompactPillSize.toPx() }
    val targetStartMarginPx = with(density) { CompactRowStartMargin.toPx() }
    val targetBottomMarginPx = with(density) { CompactRowBottomMargin.toPx() }
    val dockInteraction = remember { MutableInteractionSource() }
    val glassNavBounds = remember { mutableStateMapOf<Int, Rect>() }

    // Liquid tabs are normally rendered by MainShell. Preserve their fallback dock.
    if (flatNavigation(ios, md3NavBar, LocalLiquidTabsNavBar.current, liquidGlass)) {
        val barHeightDp = if (liquidGlass) 66.dp else 80.dp
        val barHeightPx = with(density) { barHeightDp.toPx() }
        val bottomInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        val navContainerColor = liquidGlassContainerColor(
            MaterialTheme.colorScheme.surfaceContainer,
            enabled = liquidGlass,
            backdrop = backdrop,
        )
        val sizeHolder = remember { floatArrayOf(0f, 0f) } // [barW, barH] updated synchronously by matchParentSize layout
        val barCoordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
        val iconLocalCenters = remember { HashMap<Int, Offset>() } // local to the outer bar Box so ancestor transforms never shift it
        val computeBarGeometry = { barW: Float, barH: Float ->
            val frame = computeNavCollapseFrame(collapseProgress())
            val w = barW.takeIf { it > 0f } ?: pillSizePx
            val h = barH.takeIf { it > 0f } ?: barHeightPx
            val bottomInsetPx = bottomInset.getBottom(density).toFloat()
            val recorded = iconLocalCenters[selectedIndex]
            val restIconX = recorded?.x ?: (w * (selectedIndex + 0.5f) / tabs.size.coerceAtLeast(1))
            val restIconY = recorded?.y ?: ((h - bottomInsetPx) * 0.5f)
            computeFlatNavCollapseGeometry(
                frame = frame,
                barWidthPx = w,
                barHeightPx = h,
                bottomInsetPx = bottomInsetPx,
                pillSizePx = pillSizePx,
                targetStartMarginPx = targetStartMarginPx,
                targetBottomMarginPx = targetBottomMarginPx,
                restIconCenterX = restIconX,
                restIconCenterY = restIconY,
                isLtr = isLtr,
            )
        }
        // Corner-based so the glass lens takes the same morphing outline as the surface.
        val activeCapsuleShape = remember(collapseProgress) {
            RoundedCornerShape(object : CornerSize {
                override fun toPx(shapeSize: Size, density: Density) =
                    shapeSize.minDimension * 0.5f * computeNavCollapseFrame(collapseProgress()).shrinkFraction
            })
        }
        Box(
            modifier = modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    barCoordsHolder[0] = coords
                }
                .graphicsLayer { clip = false },
        ) {
            Surface(
                modifier = Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val barW = constraints.maxWidth.toFloat()
                        val barH = constraints.maxHeight.toFloat()
                        sizeHolder[0] = barW
                        sizeHolder[1] = barH
                        val geom = computeBarGeometry(barW, barH)
                        val w = geom.capsuleWidthPx.roundToInt().coerceAtLeast(1)
                        val h = geom.capsuleHeightPx.roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(w, h))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(geom.capsuleLeftPx.roundToInt(), geom.capsuleTopPx.roundToInt())
                        }
                    }
                    .then(
                        if (liquidGlass) {
                            Modifier.liquidGlassChrome(
                                activeCapsuleShape,
                                liquidGlass,
                                LiquidGlassPreset.BottomNavigation,
                                backdrop,
                                interactionSource = dockInteraction,
                                highlight = null,
                            )
                        } else {
                            Modifier
                        },
                    ),
                shape = activeCapsuleShape,
                color = navContainerColor,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                tonalElevation = if (liquidGlass) 0.dp else 3.dp,
            ) {
                Box(Modifier)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barHeightDp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val interaction = remember(index) { MutableInteractionSource() }
                        val onClick = { onSelect(index) }
                        val selected = selectedIndex == index
                        val indicatorColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(
                                alpha = if (liquidGlass) 0.35f else 1f,
                            ) else Color.Transparent,
                            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            label = "md3IndicatorColor_$index",
                        )
                        val indicatorWidth by animateDpAsState(
                            targetValue = if (selected) 64.dp else 32.dp,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "md3IndicatorWidth_$index",
                        )
                        val iconTint by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            label = "md3IconTint_$index",
                        )
                        val labelColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            label = "md3LabelColor_$index",
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    if (index != selectedIndex) {
                                        alpha = computeNavCollapseFrame(collapseProgress()).otherTabsAlpha
                                    }
                                }
                                .selectable(
                                    selected = selected,
                                    role = Role.Tab,
                                    interactionSource = interaction,
                                    indication = null,
                                    onClick = onClick,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(32.dp)
                                    .width(indicatorWidth)
                                    .drawBehind {
                                        val indAlpha = computeNavCollapseFrame(collapseProgress()).indicatorAlpha
                                        if (indicatorColor.alpha > 0f && indAlpha > 0f) {
                                            drawRoundRect(
                                                color = indicatorColor.copy(alpha = indicatorColor.alpha * indAlpha),
                                                cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f),
                                            )
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    Modifier.matchParentSize().clip(CircleShape)
                                        .indication(interaction, androidx.compose.material3.ripple(bounded = false)),
                                )
                                Icon(
                                    imageVector = tab.icon(),
                                    tabSelected = selected,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .onGloballyPositioned { coords ->
                                            if (collapseProgress() <= 0.001f) {
                                                val barCoords = barCoordsHolder[0]
                                                if (barCoords != null && barCoords.isAttached && coords.isAttached) {
                                                    iconLocalCenters[index] = barCoords.localPositionOf(
                                                        coords,
                                                        Offset(coords.size.width * 0.5f, coords.size.height * 0.5f),
                                                    )
                                                }
                                            }
                                        }
                                        .graphicsLayer {
                                            if (index == selectedIndex) {
                                                val geom = computeBarGeometry(sizeHolder[0], sizeHolder[1])
                                                translationX = geom.iconTranslationX
                                                translationY = geom.iconTranslationY
                                            }
                                        },
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.graphicsLayer {
                                    if (index == selectedIndex) {
                                        alpha = computeNavCollapseFrame(collapseProgress()).labelAlpha
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val dockSizeHolder = remember { floatArrayOf(0f, 0f) } // [dockW, dockH] updated synchronously by matchParentSize layout
    val dockCoordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val dockAnchorIconLocalHolder = remember { floatArrayOf(Float.NaN, Float.NaN) } // local to dock Box so ancestor transforms never shift it
    val barBottomMarginPx = with(density) { 12.dp.toPx() }
    val computeDockGeometry = { barW: Float, barH: Float ->
        val frame = computeNavCollapseFrame(collapseProgress())
        val dockW = barW.takeIf { it > 0f } ?: pillSizePx
        val dockH = barH.takeIf { it > 0f } ?: with(density) { 60.dp.toPx() }
        val restIconX = if (dockAnchorIconLocalHolder[0].isFinite()) {
            dockAnchorIconLocalHolder[0]
        } else {
            with(density) { 38.dp.toPx() }
        }
        val restIconY = if (dockAnchorIconLocalHolder[1].isFinite()) {
            dockAnchorIconLocalHolder[1]
        } else {
            dockH * 0.5f
        }
        computeNavCollapseGeometry(
            frame = frame,
            barWidthPx = dockW,
            barHeightPx = dockH,
            safeWidthPx = chromeCollapse?.safeWidthPx ?: 0f,
            pillSizePx = pillSizePx,
            barBottomMarginPx = barBottomMarginPx,
            targetStartMarginPx = targetStartMarginPx,
            targetBottomMarginPx = targetBottomMarginPx,
            restIconCenterX = restIconX,
            restIconCenterY = restIconY,
            isLtr = isLtr,
        )
    }

    Box(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        // No animateContentSize here: the dock pills already animate their own
        // width. Animating this outer wrapper at the same time squeezes the Row
        // mid-transition, clipping the dock to a narrow rectangle.
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.onGloballyPositioned { coords ->
                dockCoordsHolder[0] = coords
            },
        ) {
            Surface(
                shape = DockShape,
                color = liquidGlassContainerColor(
                    if (ios) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerHigh,
                    enabled = liquidGlass,
                    backdrop = backdrop,
                ),
                tonalElevation = if (ios || liquidGlass) 0.dp else 6.dp,
                shadowElevation = if (liquidGlass) 0.dp else 12.dp,
                modifier = Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val barW = constraints.maxWidth.toFloat()
                        val barH = constraints.maxHeight.toFloat()
                        dockSizeHolder[0] = barW
                        dockSizeHolder[1] = barH
                        val geom = computeDockGeometry(barW, barH)
                        val w = geom.capsuleWidthPx.roundToInt().coerceAtLeast(1)
                        val h = geom.capsuleHeightPx.roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(w, h))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(geom.capsuleLeftPx.roundToInt(), geom.capsuleTopPx.roundToInt())
                        }
                    }
                    .liquidGlassChrome(DockShape, liquidGlass, LiquidGlassPreset.BottomNavigation, backdrop, interactionSource = dockInteraction),
            ) {
                Box(Modifier)
            }
            Row(
                modifier = Modifier
                    .then(if (ios && !md3NavBar) Modifier.widthIn(max = 360.dp).fillMaxWidth(0.92f) else Modifier)
                    .pointerInput(tabs, selectedIndex) {
                        val bridge = 8.dp.toPx()
                        val hitIndex: (Offset) -> Int? = { pos ->
                            glassNavBounds.entries
                                .firstOrNull { it.value.inflate(bridge).contains(pos) }
                                ?.key
                        }
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val initialHit = hitIndex(down.position)
                            if (initialHit != null && initialHit != selectedIndex) {
                                onSelect(initialHit)
                            }
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) break
                                val currentHit = hitIndex(change.position)
                                if (currentHit != null && currentHit != selectedIndex) {
                                    onSelect(currentHit)
                                }
                            }
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = if (ios && !md3NavBar) Arrangement.SpaceEvenly else Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val onClick = { onSelect(index) }
                    val isAnchor = index == selectedIndex
                    FloatingNavItem(
                        label = stringResource(tab.labelRes),
                        icon = tab.icon(),
                        selected = isAnchor,
                        onClick = onClick,
                        collapseProgress = collapseProgress,
                        isCollapseAnchor = isAnchor,
                        onAnchorIconPositioned = { iconCoords ->
                            if (isAnchor && collapseProgress() <= 0.001f) {
                                val dockCoords = dockCoordsHolder[0]
                                if (dockCoords != null && dockCoords.isAttached && iconCoords.isAttached) {
                                    val center = dockCoords.localPositionOf(
                                        iconCoords,
                                        Offset(iconCoords.size.width * 0.5f, iconCoords.size.height * 0.5f),
                                    )
                                    dockAnchorIconLocalHolder[0] = center.x
                                    dockAnchorIconLocalHolder[1] = center.y
                                }
                            }
                        },
                        anchorIconTranslation = {
                            if (isAnchor) {
                                val geom = computeDockGeometry(dockSizeHolder[0], dockSizeHolder[1])
                                Offset(geom.iconTranslationX, geom.iconTranslationY)
                            } else {
                                Offset.Zero
                            }
                        },
                        modifier = Modifier.onGloballyPositioned { coords ->
                            glassNavBounds[index] = coords.boundsInParent()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    collapseProgress: () -> Float = { 0f },
    isCollapseAnchor: Boolean = selected,
    onAnchorIconPositioned: (LayoutCoordinates) -> Unit = {},
    anchorIconTranslation: () -> Offset = { Offset.Zero },
) {
    val ios = LocalIosTheme.current
    val ink = MaterialTheme.colorScheme.onSurface
    val backgroundColor by animateColorAsState(
        targetValue = if (ios && selected) ink.copy(alpha = 0.10f)
        else if (selected) MaterialTheme.colorScheme.primaryContainer.copy(
            alpha = if (LocalLiquidGlass.current) 0.28f else 1f,
        ) else Color.Transparent,
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "navItemBackground",
    )
    val contentColor by animateColorAsState(
        targetValue = if (ios) ink.copy(alpha = if (selected) 1f else 0.52f)
        else if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "navItemContent",
    )
    // Animate the pill padding instead of jumping it: combined with the label
    // expand below this gives one smooth width change. (Previously this
    // Surface also had animateContentSize on top of the label expand — the two
    // competing width animations clipped the pill to a rectangle and cut the
    // label mid-switch.)
    val horizontalPadding by animateDpAsState(
        targetValue = if (selected) 18.dp else if (ios) 16.dp else 12.dp,
        animationSpec = navSpring(),
        label = "navItemPadding",
    )

    Box(
        modifier = modifier
            .height(48.dp)
            .then(if (ios) Modifier.semantics {
                role = Role.Tab
                this.selected = selected
            } else Modifier)
            .graphicsLayer {
                if (!isCollapseAnchor) {
                    alpha = computeNavCollapseFrame(collapseProgress()).otherTabsAlpha
                }
            }
            .drawBehind {
                val indAlpha = computeNavCollapseFrame(collapseProgress()).indicatorAlpha
                if (backgroundColor.alpha > 0f && indAlpha > 0f) {
                    drawRoundRect(
                        color = backgroundColor.copy(alpha = backgroundColor.alpha * indAlpha),
                        cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f),
                    )
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = if (ios) androidx.compose.foundation.LocalIndication.current else null,
                onClick = onClick,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(horizontal = horizontalPadding)
                .height(48.dp),
        ) {
            val iconTint = contentColor
            Icon(
                imageVector = icon,
                tabSelected = selected,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier
                    .size(24.dp)
                    .onGloballyPositioned { coords ->
                        onAnchorIconPositioned(coords)
                    }
                    .graphicsLayer {
                        if (isCollapseAnchor) {
                            val offset = anchorIconTranslation()
                            translationX = offset.x
                            translationY = offset.y
                        }
                    },
            )
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(animationSpec = navSpring()) + expandHorizontally(
                    animationSpec = navSpring(),
                    expandFrom = Alignment.Start,
                    clip = false,
                ),
                exit = fadeOut(animationSpec = tween(90)) + shrinkHorizontally(
                    animationSpec = navSpring(),
                    shrinkTowards = Alignment.Start,
                    clip = false,
                ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .graphicsLayer {
                            if (isCollapseAnchor) {
                                alpha = computeNavCollapseFrame(collapseProgress()).labelAlpha
                            }
                        },
                ) {
                    Text(
                        text = label,
                        style = if (ios) MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp, lineHeight = 22.sp) else MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

internal fun MainTab.icon(selected: Boolean = true): ImageVector = when (this) {
    MainTab.FEED -> if (selected) Icons.Rounded.Home else Icons.Rounded.Home
    MainTab.STATS -> if (selected) Icons.Rounded.Leaderboard else Icons.Rounded.Leaderboard
    MainTab.PLAYLISTS -> if (selected) Icons.AutoMirrored.Rounded.QueueMusic else Icons.AutoMirrored.Rounded.QueueMusic
}
