package com.lastwave.app.ui.shell

import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import com.lastwave.app.ui.theme.LocalIosTheme
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.lastwave.app.ui.player.CompactPillSize
import com.lastwave.app.ui.player.CompactRowBottomMargin
import com.lastwave.app.ui.player.CompactRowStartMargin
import com.lastwave.app.ui.player.LocalChromeCollapse
import com.lastwave.app.ui.player.computeNavCollapseFrame
import com.lastwave.app.ui.player.computeNavCollapseGeometry
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.isDeviceGlassCapable
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private val TabCapsuleShape = Capsule()

internal val LocalLiquidBottomTabScale = staticCompositionLocalOf { { 1f } }

private class LiquidTabCollapseContext(
    val progress: () -> Float,
    val anchorIndex: () -> Int,
    val iconTranslationX: () -> Float,
    val iconTranslationY: () -> Float,
    val onIconOffsetY: (Float) -> Unit,
)

private val LocalLiquidTabCollapse = staticCompositionLocalOf<LiquidTabCollapseContext?> { null }

@Composable
internal fun RowScope.LiquidBottomTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int = -1,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scale = LocalLiquidBottomTabScale.current
    val collapse = LocalLiquidTabCollapse.current
    Column(
        modifier
            .graphicsLayer {
                val active = collapse != null && collapse.progress() > 0.001f
                shape = TabCapsuleShape
                clip = !active
            }
            .selectable(
                selected = selected,
                interactionSource = null,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .fillMaxHeight()
            .weight(1f)
            .graphicsLayer {
                val s = scale()
                scaleX = s
                scaleY = s
                if (collapse != null && index >= 0 && index != collapse.anchorIndex()) {
                    alpha = computeNavCollapseFrame(collapse.progress()).otherTabsAlpha
                }
            },
        verticalArrangement = Arrangement.spacedBy(2f.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

internal enum class NavigationStyle(val liquid: Boolean) {
    DEFAULT(false), MATERIAL(false), LIQUID(true), COMPACT_LIQUID(true)
}

internal fun navigationStyle(material: Boolean, tabs: Boolean, glass: Boolean): NavigationStyle = when {
    material && (tabs || glass) -> NavigationStyle.COMPACT_LIQUID
    tabs || glass -> NavigationStyle.LIQUID
    material -> NavigationStyle.MATERIAL
    else -> NavigationStyle.DEFAULT
}

// RapleifyGlassNavBar (115cdd8): 5dp inset around 64–98dp tabs, 20dp side margins.
internal fun compactTabsWidth(available: Dp, count: Int): Dp {
    val n = count.coerceAtLeast(1)
    return (((available - 10.dp) / n).coerceIn(64.dp, 98.dp) * n + 10.dp).coerceAtMost(available)
}

@Composable
internal fun LiquidBottomTabs(
    compact: Boolean,
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    onSelectedTabTapped: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    isDark: Boolean,
    accentColor: Color,
    blurEnabled: Boolean,
    liquidGlassEnabled: Boolean,
    modifier: Modifier = Modifier,
    collapseProgress: () -> Float = { 0f },
    content: @Composable RowScope.() -> Unit,
) {
    if (tabsCount <= 0) return

    val isLightTheme = !isDark
    val barPad = if (compact) 5.dp else 4.dp
    val barHeight = if (compact) 62.dp else 64.dp
    val tabHeight = barHeight - barPad * 2
    val blurRadiusDp = 6f
    val containerColor = when {
        !blurEnabled -> MaterialTheme.colorScheme.surfaceContainerHigh
        isLightTheme -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.50f)
    }

    val chromeCollapse = LocalChromeCollapse.current
    val barShadow = remember(isLightTheme) {
        Shadow(
            radius = 12.dp,
            color = Color.Black.copy(alpha = if (isLightTheme) 0.12f else 0.42f),
        )
    }
    val restingHighlight = remember { Highlight.Default.copy(alpha = 0.25f) }
    val hiddenHighlight = remember { Highlight.Default.copy(alpha = 0f) }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val maxW = constraints.maxWidth.coerceAtLeast(1)
        val tabWidth = with(density) {
            ((maxW.toFloat() - 2 * barPad.toPx()) / tabsCount).coerceAtLeast(1f)
        }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, maxW) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / maxW.toFloat()).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val currentTabWidth by rememberUpdatedState(tabWidth)
        val currentIsLtr by rememberUpdatedState(isLtr)
        val currentSelectedTabIndex by rememberUpdatedState(selectedTabIndex)
        val currentOnTabSelected by rememberUpdatedState(onTabSelected)
        val currentOnSelectedTabTapped by rememberUpdatedState(onSelectedTabTapped)

        val animationScope = rememberCoroutineScope()
        var currentIndex by remember { mutableIntStateOf(selectedTabIndex().fastCoerceIn(0, tabsCount - 1)) }
        val dampedDragAnimation = remember(animationScope, tabsCount) {
            var dragged = false
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = currentSelectedTabIndex().fastCoerceIn(0, tabsCount - 1).toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f,
                onDragStarted = { dragged = false },
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    currentIndex = targetIndex
                    animateToValue(targetIndex.toFloat())
                    val currentSelected = currentSelectedTabIndex()
                    if (dragged) {
                        // Only a drag may move the pager via scrub. Pager updates must never call
                        // back into onTabSelected, otherwise every page passed mid-animation retargets.
                        if (targetIndex != currentSelected) {
                            currentOnTabSelected(targetIndex)
                        }
                    } else {
                        // The lens sits above the active tab and intercepts its tap; forward plain
                        // taps so Feed re-tap refresh / return-to-home works identically.
                        currentOnSelectedTabTapped(currentSelected)
                    }
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                },
                onDrag = { _, dragAmount ->
                    if (abs(dragAmount.x) > 1f) dragged = true
                    updateValue(
                        (targetValue + dragAmount.x / currentTabWidth * if (currentIsLtr) 1f else -1f)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat()),
                    )
                    animationScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                },
            )
        }
        // Pager -> bar: follow the pager, but never scroll it back from here.
        LaunchedEffect(tabsCount) {
            snapshotFlow { currentSelectedTabIndex().fastCoerceIn(0, tabsCount - 1) }
                .collectLatest { index ->
                    currentIndex = index
                }
        }
        // Bar -> droplet: keep the glass pill in sync for both drags and tab clicks.
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentIndex }
                .drop(1)
                .collectLatest { index ->
                    dampedDragAnimation.animateToValue(index.toFloat())
                }
        }

        val interactiveHighlight = remember(animationScope, dampedDragAnimation, density, maxW) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        if (currentIsLtr) (dampedDragAnimation.value + 0.5f) * currentTabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * currentTabWidth + panelOffset,
                        size.height / 2f,
                    )
                },
            )
        }

        val pillSizePx = with(density) { CompactPillSize.toPx() }
        val barHeightPx = with(density) { barHeight.toPx() }
        val barPadPx = with(density) { barPad.toPx() }
        val barBottomMarginPx = with(density) { (if (compact) 12.dp else 10.dp).toPx() }
        val targetStartMarginPx = with(density) { CompactRowStartMargin.toPx() }
        val targetBottomMarginPx = with(density) { CompactRowBottomMargin.toPx() }
        val currentCollapseProgress by rememberUpdatedState(collapseProgress)
        val iconOffsetHolder = remember { floatArrayOf(0f) }
        val computeGeometry = {
            val frame = computeNavCollapseFrame(currentCollapseProgress())
            val anchorIdx = currentSelectedTabIndex().fastCoerceIn(0, tabsCount - 1)
            val restIconX = barPadPx + (if (currentIsLtr) anchorIdx + 0.5f else tabsCount - anchorIdx - 0.5f) * currentTabWidth
            val restIconY = barHeightPx * 0.5f - iconOffsetHolder[0]
            computeNavCollapseGeometry(
                frame = frame,
                barWidthPx = maxW.toFloat(),
                barHeightPx = barHeightPx,
                safeWidthPx = chromeCollapse?.safeWidthPx ?: 0f,
                pillSizePx = pillSizePx,
                barBottomMarginPx = barBottomMarginPx,
                targetStartMarginPx = targetStartMarginPx,
                targetBottomMarginPx = targetBottomMarginPx,
                restIconCenterX = restIconX,
                restIconCenterY = restIconY,
                isLtr = currentIsLtr,
            )
        }
        val fullCollapseContext = remember(currentTabWidth, currentIsLtr, maxW, tabsCount) {
            LiquidTabCollapseContext(
                progress = { currentCollapseProgress() },
                anchorIndex = { currentSelectedTabIndex().fastCoerceIn(0, tabsCount - 1) },
                iconTranslationX = { computeGeometry().iconTranslationX },
                iconTranslationY = { computeGeometry().iconTranslationY },
                onIconOffsetY = { iconOffsetHolder[0] = it },
            )
        }

        // Capture the tinted tab magnification layer only while the droplet is pressed/animating;
        // skipping it at rest avoids a second full-bar blur/vibrancy pass on every scroll frame.
        val tabsBackdrop = rememberLayerBackdrop {
            if (dampedDragAnimation.pressProgress > 0.001f) {
                drawContent()
            }
        }
        val combinedDropletBackdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop)

        // Outer floating capsule with Kyant0 reflective specular Highlight + lens refraction.
        // Kept as a sibling behind the icons so its real Capsule() glass rim shrinks seamlessly
        // from the right edge into a circle without clipping the tabs.
        Box(
            Modifier
                .layout { measurable, _ ->
                    val geom = computeGeometry()
                    val w = geom.capsuleWidthPx.roundToInt().coerceAtLeast(1)
                    val h = geom.capsuleHeightPx.roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(maxW, barHeightPx.roundToInt()) {
                        placeable.place(geom.capsuleLeftPx.roundToInt(), geom.capsuleTopPx.roundToInt())
                    }
                }
                .graphicsLayer { translationX = panelOffset }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { TabCapsuleShape },
                    effects = {
                        if (blurEnabled) {
                            vibrancy()
                            blur(blurRadiusDp.dp.toPx())
                        }
                        if (liquidGlassEnabled) {
                            lens(20f.dp.toPx(), 24f.dp.toPx())
                        }
                    },
                    highlight = {
                        if (liquidGlassEnabled) Highlight.Default else restingHighlight
                    },
                    shadow = { barShadow },
                    layerBlock = {
                        if (liquidGlassEnabled && size.width > 0f && currentCollapseProgress() <= 0.001f) {
                            val progress = dampedDragAnimation.pressProgress
                            val scale = lerp(1f, 1f + 16f.dp.toPx() / size.width, progress)
                            scaleX = scale
                            scaleY = scale
                        }
                    },
                    onDrawSurface = { drawRect(containerColor) },
                )
                .then(if (liquidGlassEnabled) interactiveHighlight.modifier else Modifier),
        )

        // Visible tab icons & labels placed above the shrinking glass capsule.
        CompositionLocalProvider(LocalLiquidTabCollapse provides fullCollapseContext) {
            Row(
                Modifier
                    .graphicsLayer { translationX = panelOffset }
                    .height(barHeight)
                    .fillMaxWidth()
                    .padding(barPad)
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        // Offscreen tinted tab layer captured for magnification + chromatic dispersion inside the lens.
        CompositionLocalProvider(
            LocalLiquidBottomTabScale provides {
                lerp(1f, 1.2f, dampedDragAnimation.pressProgress)
            },
        ) {
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { translationX = panelOffset }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { TabCapsuleShape },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            if (progress > 0.001f) {
                                if (blurEnabled) {
                                    vibrancy()
                                    blur(blurRadiusDp.dp.toPx())
                                }
                                if (liquidGlassEnabled) {
                                    lens(24f.dp.toPx() * progress, 24f.dp.toPx() * progress)
                                }
                            }
                        },
                        onDrawBackdrop = { drawBackdrop ->
                            if (dampedDragAnimation.pressProgress > 0.001f) {
                                drawBackdrop()
                            }
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            if (progress > 0.001f) Highlight.Default.copy(alpha = progress) else hiddenHighlight
                        },
                        onDrawSurface = {
                            if (dampedDragAnimation.pressProgress > 0.001f) {
                                drawRect(containerColor)
                            }
                        },
                    )
                    .then(if (liquidGlassEnabled) interactiveHighlight.modifier else Modifier)
                    .height(tabHeight)
                    .fillMaxWidth()
                    .padding(horizontal = barPad)
                    .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        // Draggable / active Liquid Glass reflective lens droplet.
        Box(
            Modifier
                .padding(horizontal = barPad)
                .graphicsLayer {
                    translationX =
                        if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 1f) * tabWidth + panelOffset
                    alpha = computeNavCollapseFrame(currentCollapseProgress()).indicatorAlpha
                }
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDragAnimation.modifier)
                .drawBackdrop(
                    backdrop = combinedDropletBackdrop,
                    shape = { TabCapsuleShape },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        if (liquidGlassEnabled && progress > 0.001f) {
                            lens(
                                12f.dp.toPx() * progress,
                                16f.dp.toPx() * progress,
                                chromaticAberration = true,
                            )
                        }
                    },
                    onDrawBackdrop = { drawBackdrop ->
                        // At rest the droplet draws only the translucent indicator tint + highlight;
                        // skip compositing two offscreen backdrops while scrolling.
                        if (liquidGlassEnabled && dampedDragAnimation.pressProgress > 0.001f) {
                            drawBackdrop()
                        }
                    },
                    highlight = {
                        if (liquidGlassEnabled) {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = lerp(0.38f, 1f, progress))
                        } else {
                            hiddenHighlight
                        }
                    },
                    shadow = {
                        val progress = dampedDragAnimation.pressProgress
                        if (liquidGlassEnabled && progress > 0.001f) Shadow(alpha = progress) else Shadow(alpha = 0f)
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 8f.dp * progress,
                            alpha = if (liquidGlassEnabled) progress else 0f,
                        )
                    },
                    layerBlock = {
                        if (liquidGlassEnabled) {
                            scaleX = dampedDragAnimation.scaleX
                            scaleY = dampedDragAnimation.scaleY
                            val vel = dampedDragAnimation.velocity / 10f
                            scaleX /= 1f - (vel * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                            scaleY *= 1f - (vel * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                        }
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(
                            if (isLightTheme) Color.Black.copy(0.08f) else Color.White.copy(0.10f),
                            alpha = 1f - progress,
                        )
                        if (liquidGlassEnabled && progress > 0.001f) {
                            drawRect(Color.Black.copy(alpha = 0.03f * progress))
                        }
                    },
                )
                .height(tabHeight)
                .fillMaxWidth(1f / tabsCount),
        )
    }
}

/** LastWave shell adapter hosting [MainTab] items in [LiquidBottomTabs]. */
@Composable
internal fun LiquidBottomTabsBar(
    compact: Boolean,
    backdrop: Backdrop,
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onScrubSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    collapseProgress: () -> Float = { 0f },
) {
    val isDark = LocalIsDarkTheme.current
    val glassCapable = isDeviceGlassCapable() &&
        (!LocalIosTheme.current || com.lastwave.app.ui.theme.LocalLiquidGlass.current)
    val accentColor = if (LocalIosTheme.current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (LocalIosTheme.current) 0.55f else if (isDark) 0.85f else 0.78f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 20.dp)
            .padding(top = if (compact) 0.dp else 10.dp, bottom = if (compact) 12.dp else 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        LiquidBottomTabs(
            compact = compact,
            selectedTabIndex = { selectedIndex },
            onTabSelected = onScrubSelect,
            onSelectedTabTapped = onSelect,
            backdrop = backdrop,
            tabsCount = tabs.size,
            isDark = isDark,
            accentColor = accentColor,
            blurEnabled = glassCapable,
            liquidGlassEnabled = glassCapable,
            collapseProgress = collapseProgress,
            modifier = Modifier
                .widthIn(max = if (compact) compactTabsWidth(maxWidth, tabs.size) else 360.dp)
                .fillMaxWidth()
                .testTag("liquid_bottom_tabs_bar"),
        ) {
            tabs.forEachIndexed { idx, tab ->
                val selected = selectedIndex == idx
                val tint = if (selected) accentColor else inactiveColor
                val label = stringResource(tab.labelRes)
                LiquidBottomTab(
                    selected = selected,
                    onClick = { onSelect(idx) },
                    index = idx,
                ) {
                    val collapse = LocalLiquidTabCollapse.current
                    Icon(
                        imageVector = tab.icon(selected),
                        tabSelected = selected,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier
                            .size(if (compact) 23.dp else 22.dp)
                            .onGloballyPositioned { coords ->
                                if (collapse != null && idx == collapse.anchorIndex() && collapse.progress() <= 0.001f) {
                                    val parent = coords.parentLayoutCoordinates
                                    if (parent != null && parent.size.height > 0) {
                                        val iconCenterY = coords.positionInParent().y + coords.size.height * 0.5f
                                        collapse.onIconOffsetY(parent.size.height * 0.5f - iconCenterY)
                                    }
                                }
                            }
                            .graphicsLayer {
                                if (collapse != null && idx == collapse.anchorIndex()) {
                                    translationX = collapse.iconTranslationX()
                                    translationY = collapse.iconTranslationY()
                                }
                            },
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (compact) 11.sp else MaterialTheme.typography.labelSmall.fontSize,
                            lineHeight = if (compact) 13.sp else MaterialTheme.typography.labelSmall.lineHeight,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer {
                            if (collapse != null && idx == collapse.anchorIndex()) {
                                alpha = computeNavCollapseFrame(collapse.progress()).labelAlpha
                            }
                        },
                    )
                }
            }
        }
    }
}
