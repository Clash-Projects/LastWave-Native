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
import androidx.compose.material3.Icon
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
    Box(
        modifier.fillMaxWidth()
            .then(if (edgeToEdge) Modifier else insets.padding(horizontal = spec.margin.dp, vertical = spec.gap.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .then(if (edgeToEdge) Modifier else Modifier.widthIn(max = 600.dp))
                .fillMaxWidth()
                .navSurface(spec, shape, backdrop)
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
        modifier.navSurface(spec, RoundedCornerShape(spec.corner.dp), backdrop).clickable(onClick = onClick),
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
    Column(
        modifier
            .fillMaxHeight()
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .drawBehind { if (on.value > 0f) indicator(spec.indicator, indicatorColor, on.value.coerceAtMost(1f)) }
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
        Icon(tab.icon(selected), contentDescription = description, tint = tint, modifier = Modifier.size(size.dp))
    }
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
private fun Modifier.navSurface(spec: SkinNav, shape: Shape, backdrop: LayerBackdrop?): Modifier {
    val scheme = MaterialTheme.colorScheme
    val glass = spec.glass && LocalLiquidGlass.current && backdrop != null && isLiquidGlassBackdropSupported()
    val fill = spec.background?.toColor() ?: if (glass) Color.Transparent else scheme.surfaceContainer
    val gradient = remember(spec) { if (spec.colors.isEmpty()) Modifier else Modifier.background(skinGradient(spec.colors, spec.angle)) }
    return liquidGlassChrome(shape, glass, LiquidGlassPreset.BottomNavigation, backdrop)
        .clip(shape)
        .background(fill)
        .then(gradient)
        .then(if (spec.borderWidth > 0f) Modifier.border(spec.borderWidth.dp, spec.borderColor?.toColor() ?: scheme.outline, shape) else Modifier)
}

// Ink the skin did not choose follows its fill, so icons never vanish into it.

@Composable
private fun SkinNav.restInk(): Color = ink?.toColor()
    ?: (colors.firstOrNull() ?: background)?.let { inkOn(it.toColor()).copy(alpha = 0.7f) }
    ?: MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun SkinNav.activeInk(): Color = active?.toColor()
    ?: ink?.toColor()
    ?: (colors.firstOrNull() ?: background)?.let { inkOn(it.toColor()) }
    ?: MaterialTheme.colorScheme.primary
