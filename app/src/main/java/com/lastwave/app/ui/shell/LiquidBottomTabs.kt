package com.lastwave.app.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.isDeviceGlassCapable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

internal val LocalLiquidBottomTabScale = staticCompositionLocalOf { { 1f } }

@Composable
internal fun RowScope.LiquidBottomTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scale = LocalLiquidBottomTabScale.current
    Column(
        modifier
            .clip(Capsule())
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
            },
        verticalArrangement = Arrangement.spacedBy(2f.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

@Composable
internal fun LiquidBottomTabs(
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
    content: @Composable RowScope.() -> Unit,
) {
    if (tabsCount <= 0) return

    val isLightTheme = !isDark
    val blurRadiusDp = 8f
    val containerColor = when {
        !blurEnabled -> MaterialTheme.colorScheme.surfaceContainerHigh
        isLightTheme -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.50f)
    }

    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val maxW = constraints.maxWidth.coerceAtLeast(1)
        val tabWidth = with(density) {
            ((maxW.toFloat() - 8f.dp.toPx()) / tabsCount).coerceAtLeast(1f)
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
                    animationScope.launch {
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

        // Outer floating capsule with Kyant0 reflective specular Highlight + lens refraction.
        Row(
            Modifier
                .graphicsLayer { translationX = panelOffset }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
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
                        if (liquidGlassEnabled) Highlight.Default
                        else Highlight.Default.copy(alpha = 0.25f)
                    },
                    shadow = {
                        Shadow(
                            radius = 18.dp,
                            color = Color.Black.copy(alpha = if (isLightTheme) 0.12f else 0.42f),
                        )
                    },
                    layerBlock = {
                        if (liquidGlassEnabled && size.width > 0f) {
                            val progress = dampedDragAnimation.pressProgress
                            val scale = lerp(1f, 1f + 16f.dp.toPx() / size.width, progress)
                            scaleX = scale
                            scaleY = scale
                        }
                    },
                    onDrawSurface = { drawRect(containerColor) },
                )
                .then(if (liquidGlassEnabled) interactiveHighlight.modifier else Modifier)
                .height(64f.dp)
                .fillMaxWidth()
                .padding(4f.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )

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
                        shape = { Capsule() },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            if (blurEnabled) {
                                vibrancy()
                                blur(blurRadiusDp.dp.toPx())
                            }
                            if (liquidGlassEnabled && progress > 0.001f) {
                                lens(24f.dp.toPx() * progress, 24f.dp.toPx() * progress)
                            }
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        onDrawSurface = { drawRect(containerColor) },
                    )
                    .then(if (liquidGlassEnabled) interactiveHighlight.modifier else Modifier)
                    .height(56f.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4f.dp)
                    .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }

        // Draggable / active Liquid Glass reflective lens droplet.
        Box(
            Modifier
                .padding(horizontal = 4f.dp)
                .graphicsLayer {
                    translationX =
                        if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 1f) * tabWidth + panelOffset
                }
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDragAnimation.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { Capsule() },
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
                    highlight = {
                        if (liquidGlassEnabled) {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = lerp(0.38f, 1f, progress))
                        } else {
                            Highlight.Default.copy(alpha = 0f)
                        }
                    },
                    shadow = {
                        val progress = dampedDragAnimation.pressProgress
                        Shadow(alpha = if (liquidGlassEnabled) progress else 0f)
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
                        if (liquidGlassEnabled) {
                            drawRect(Color.Black.copy(alpha = 0.03f * progress))
                        }
                    },
                )
                .height(56f.dp)
                .fillMaxWidth(1f / tabsCount),
        )
    }
}

/** LastWave shell adapter hosting [MainTab] items in [LiquidBottomTabs]. */
@Composable
internal fun LiquidBottomTabsBar(
    backdrop: Backdrop,
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onScrubSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val glassCapable = isDeviceGlassCapable()
    val accentColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.85f else 0.78f)

    Box(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        LiquidBottomTabs(
            selectedTabIndex = { selectedIndex },
            onTabSelected = onScrubSelect,
            onSelectedTabTapped = onSelect,
            backdrop = backdrop,
            tabsCount = tabs.size,
            isDark = isDark,
            accentColor = accentColor,
            blurEnabled = glassCapable,
            liquidGlassEnabled = glassCapable,
            modifier = Modifier
                .widthIn(max = 360.dp)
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
                ) {
                    Icon(
                        imageVector = tab.icon(selected),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Matching collapsed glass pill shown beside the docked mini player while scrolling. */
@Composable
internal fun LiquidBottomTabsPill(
    backdrop: Backdrop,
    tab: MainTab,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val isLightTheme = !isDark
    val glassCapable = isDeviceGlassCapable()
    val accentColor = MaterialTheme.colorScheme.primary
    val containerColor = when {
        !glassCapable -> MaterialTheme.colorScheme.surfaceContainerHigh
        isLightTheme -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.50f)
    }

    Box(
        modifier = modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { Capsule() },
                effects = {
                    if (glassCapable) {
                        vibrancy()
                        blur(8f.dp.toPx())
                        lens(16f.dp.toPx(), 20f.dp.toPx())
                    }
                },
                highlight = {
                    if (glassCapable) Highlight.Default
                    else Highlight.Default.copy(alpha = 0.25f)
                },
                shadow = {
                    Shadow(
                        radius = 18.dp,
                        color = Color.Black.copy(alpha = if (isLightTheme) 0.12f else 0.42f),
                    )
                },
                onDrawSurface = { drawRect(containerColor) },
            )
            .clip(Capsule())
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = tab.icon(selected = true),
            contentDescription = stringResource(tab.labelRes),
            tint = accentColor,
            modifier = Modifier.size(24.dp),
        )
    }
}
