package com.lastwave.app.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.RoundedCornerShape
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import com.lastwave.app.R
import com.lastwave.app.data.skin.SkinAnimation
import com.lastwave.app.data.skin.SkinNavButton
import com.lastwave.app.data.skin.SkinNavPage
import com.lastwave.app.data.skin.SkinPose
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import com.lastwave.app.ui.skin.SkinShaderBox
import com.lastwave.app.ui.skin.add
import com.lastwave.app.ui.skin.advanceTo
import com.lastwave.app.ui.skin.skinGlass
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinNav
import com.lastwave.app.data.skin.SkinNavIndicator
import com.lastwave.app.data.skin.SkinNavLabels
import com.lastwave.app.data.skin.SkinTab
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.skin.inkOn
import com.lastwave.app.ui.skin.skinGradient
import com.lastwave.app.ui.skin.toColor
import com.lastwave.app.ui.theme.LayerBackdrop
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import com.lastwave.app.ui.theme.liquidGlassChrome

/** The shell's tabs as a skin orders them, or all of them. */
internal fun SkinNav?.mainTabs(): List<MainTab> = this?.tabs?.map { MainTab.valueOf(it.name) } ?: MainTab.entries

/** The tab bar as a skin draws it; the shell keeps its scroll collapse and tab switching. */
@Composable
internal fun SkinNavBar(
    skin: Skin,
    spec: SkinNav,
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onScrubSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    onStandalone: (SkinNavPage) -> Unit = {},
) {
    val edgeToEdge = spec.margin == 0f
    val insets = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
    val shape = if (edgeToEdge) {
        RoundedCornerShape(topStart = spec.corner.dp, topEnd = spec.corner.dp)
    } else {
        RoundedCornerShape(spec.corner.dp)
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scrub by rememberUpdatedState(onScrubSelect)
    Row(
        modifier.fillMaxWidth()
            .then(if (edgeToEdge) Modifier else insets.padding(horizontal = spec.margin.dp, vertical = spec.gap.dp)),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .then(if (edgeToEdge) Modifier else Modifier.widthIn(max = 600.dp))
                .weight(1f)
                .navSurface(skin, spec, shape, backdrop),
        ) {
            if (spec.shader != null) SkinShaderBox(skin, spec.shader, Modifier.matchParentSize()) {}
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (edgeToEdge) insets else Modifier)
                    .height(spec.height.dp)
                    .selectableGroup()
                    // Sliding along the bar opens the tab under the finger on release, as on LastWave's own bar.
                    .pointerInput(tabs.size, isRtl) {
                        var x = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { x = it.x },
                            onDragEnd = {
                                val position = liquidNavigationRawPosition(x, size.width.toFloat(), tabs.size)
                                scrub(liquidNavigationIndex(position, tabs.size, isRtl))
                            },
                        ) { change, _ -> x = change.position.x }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    SkinNavItem(skin, spec, tab, selectedIndex == index, { onSelect(index) }, Modifier.weight(1f))
                }
            }
        }
        spec.standalone?.let { button ->
            SkinNavStandalone(skin, spec, button, backdrop, { onStandalone(button.page) }, Modifier.then(if (edgeToEdge) insets else Modifier))
        }
    }
}

/** A page the skin puts beside the tabs, as its own round button. */
@Composable
private fun SkinNavStandalone(skin: Skin, spec: SkinNav, button: SkinNavButton, backdrop: LayerBackdrop?, onClick: () -> Unit, modifier: Modifier) {
    val label = stringResource(
        when (button.page) {
            SkinNavPage.SEARCH -> R.string.search_cd
            SkinNavPage.DISCOVER -> R.string.skin_act_discover
            SkinNavPage.SETTINGS -> R.string.settings
        },
    )
    val image = remember(skin, button.icon) { skin.file(button.icon) }
    Box(
        modifier.size(spec.height.dp).navSurface(skin, spec, CircleShape, backdrop).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            AsyncImage(model = image, contentDescription = label, modifier = Modifier.size(spec.iconSize.dp))
        } else {
            val icon = when (button.page) {
                SkinNavPage.SEARCH -> Icons.Rounded.Search
                SkinNavPage.DISCOVER -> Icons.Rounded.Explore
                SkinNavPage.SETTINGS -> Icons.Rounded.Settings
            }
            Icon(icon, contentDescription = label, tint = spec.activeInk(), modifier = Modifier.size(spec.iconSize.dp))
        }
    }
}

/** The collapsed bar: the same surface holding only the open tab's icon. */
@Composable
internal fun SkinNavPill(
    skin: Skin,
    spec: SkinNav,
    tab: MainTab,
    onClick: () -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.navSurface(skin, spec, RoundedCornerShape(spec.corner.dp), backdrop).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SkinNavIcon(skin, spec, tab, selected = true, tint = spec.activeInk(), size = 24f, description = stringResource(tab.labelRes))
    }
}

@Composable
private fun SkinNavItem(
    skin: Skin,
    spec: SkinNav,
    tab: MainTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val on = animateFloatAsState(if (selected) 1f else 0f, ExpressiveMotion.effectsDefault(), label = "skinNavItem")
    val active = spec.activeInk()
    val tint = if (selected) active else spec.restInk()
    // A solid pill in the icon's own colour would swallow it.
    val indicatorColor = spec.indicatorColor?.toColor()
        ?: if (spec.indicator == SkinNavIndicator.PILL) active.copy(alpha = 0.18f) else active
    val label = stringResource(tab.labelRes)
    val labelled = spec.labels == SkinNavLabels.ALWAYS || (selected && spec.labels == SkinNavLabels.SELECTED)
    // The icon gives way so a label still fits a low bar.
    val room = spec.height - if (spec.labels == SkinNavLabels.NEVER) 12f else 30f
    var presses by remember { mutableIntStateOf(0) }
    val motion = rememberTabMotion(spec, selected, presses)
    Column(
        modifier
            .fillMaxHeight()
            .selectable(selected = selected, role = Role.Tab, onClick = { presses++; onClick() })
            .drawBehind { if (on.value > 0f) indicator(spec.indicator, indicatorColor, on.value.coerceAtMost(1f)) }
            .then(if (motion != null) Modifier.graphicsLayer(motion) else Modifier)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SkinNavIcon(skin, spec, tab, selected, tint, spec.iconSize.coerceAtMost(room), label.takeUnless { labelled })
        AnimatedVisibility(visible = labelled) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The skin's picture for [tab] as it is, else LastWave's icon in [tint]. */
@Composable
private fun SkinNavIcon(skin: Skin, spec: SkinNav, tab: MainTab, selected: Boolean, tint: Color, size: Float, description: String?) {
    val image = remember(skin, spec, tab, selected) {
        val role = SkinTab.valueOf(tab.name)
        (if (selected) skin.file(spec.activeIcons[role]) else null) ?: skin.file(spec.icons[role])
    }
    if (image != null) {
        AsyncImage(model = image, contentDescription = description, modifier = Modifier.size(size.dp))
    } else {
        Icon(tab.icon(selected), tabSelected = selected, contentDescription = description, tint = tint, modifier = Modifier.size(size.dp))
    }
}

/** A tab's `press`, `select` and `idle` animations from the skin, as a step of its layer; null with none. */
@Composable
private fun rememberTabMotion(spec: SkinNav, selected: Boolean, presses: Int): (GraphicsLayerScope.() -> Unit)? {
    if (spec.animations.isEmpty()) return null
    val press = rememberTabClip(spec.animations["press"], presses, presses > 0)
    val select = rememberTabClip(spec.animations["select"], selected, selected)
    val idle = rememberTabClip(spec.animations["idle"], Unit, selected && LocalAmbientAnimationsActive.current, loop = true)
    val pose = remember { SkinPose() }
    return {
        pose.reset()
        listOfNotNull(press, select).forEach { it.addTo(pose, once = true) }
        idle?.addTo(pose, once = false)
        add(pose)
    }
}

private class TabClip(val animation: SkinAnimation) {
    val ms = mutableLongStateOf(-1L)

    fun addTo(pose: SkinPose, once: Boolean) {
        val elapsed = ms.longValue
        if (elapsed >= 0) animation.addTo(pose, animation.positionAt(elapsed, once))
    }
}

/** Plays from the start each time [key] changes while [run]; a one-shot goes back to rest when done. */
@Composable
private fun rememberTabClip(animation: SkinAnimation?, key: Any, run: Boolean, loop: Boolean = false): TabClip? {
    if (animation == null) return null
    val clip = remember(animation) { TabClip(animation) }
    LaunchedEffect(clip, key, run) {
        if (!run) {
            clip.ms.longValue = -1L
            return@LaunchedEffect
        }
        clip.ms.longValue = 0L
        clip.ms.advanceTo(if (loop) Long.MAX_VALUE else animation.roundMs)
        if (!loop) clip.ms.longValue = -1L
    }
    return clip
}

private fun DrawScope.indicator(kind: SkinNavIndicator, color: Color, amount: Float) {
    when (kind) {
        SkinNavIndicator.NONE -> Unit
        SkinNavIndicator.PILL -> {
            val width = (size.width - 8.dp.toPx()).coerceIn(0f, 120.dp.toPx()) * (0.7f + 0.3f * amount)
            val height = size.height - 10.dp.toPx()
            drawRoundRect(color, Offset(center.x - width / 2, center.y - height / 2), Size(width, height), CornerRadius(height / 2), alpha = amount)
        }
        SkinNavIndicator.DOT -> drawCircle(color, 2.5.dp.toPx() * amount, Offset(center.x, size.height - 5.dp.toPx()), alpha = amount)
        SkinNavIndicator.LINE -> {
            val width = 28.dp.toPx() * amount
            val thick = 3.dp.toPx()
            drawRoundRect(color, Offset(center.x - width / 2, size.height - thick), Size(width, thick), CornerRadius(thick / 2), alpha = amount)
        }
        SkinNavIndicator.GLOW -> {
            val radius = size.minDimension * 0.7f
            val glow = Brush.radialGradient(listOf(color.copy(alpha = color.alpha * 0.55f), color.copy(alpha = 0f)), center, radius)
            drawCircle(glow, radius, alpha = amount)
        }
    }
}

@Composable
private fun Modifier.navSurface(skin: Skin, spec: SkinNav, shape: Shape, backdrop: LayerBackdrop?): Modifier {
    val scheme = MaterialTheme.colorScheme
    val border = if (spec.borderWidth > 0f) Modifier.border(spec.borderWidth.dp, spec.borderColor?.toColor() ?: scheme.outline, shape) else Modifier
    spec.glassLook?.let { glass ->
        val gradient = if (spec.colors.isEmpty()) Modifier else Modifier.background(skinGradient(spec.colors, spec.angle))
        return skinGlass(skin, glass, shape, backdrop, spec.background?.toColor() ?: scheme.surfaceContainer)
            .then(spec.background?.let { Modifier.background(it.toColor()) } ?: Modifier)
            .then(gradient)
            .then(border)
    }
    val glass = spec.glass && LocalLiquidGlass.current && backdrop != null && isLiquidGlassBackdropSupported()
    val fill = spec.background?.toColor() ?: if (glass) Color.Transparent else scheme.surfaceContainer
    val gradient = remember(spec) { if (spec.colors.isEmpty()) Modifier else Modifier.background(skinGradient(spec.colors, spec.angle)) }
    return liquidGlassChrome(shape, glass, LiquidGlassPreset.BottomNavigation, backdrop)
        .clip(shape)
        .background(fill)
        .then(gradient)
        .then(border)
}

// Ink the skin did not choose follows its fill, so icons never vanish into it.

@Composable
private fun SkinNav.restInk(): Color = ink?.toColor()
    ?: (colors.firstOrNull() ?: background)?.let { inkOn(it.toColor()).copy(alpha = 0.7f) }
    ?: MaterialTheme.colorScheme.onSurfaceVariant

@Composable
internal fun SkinNav.activeInk(): Color = active?.toColor()
    ?: ink?.toColor()
    ?: (colors.firstOrNull() ?: background)?.let { inkOn(it.toColor()) }
    ?: MaterialTheme.colorScheme.primary
