package com.lastwave.app.ui.skin

import androidx.compose.ui.graphics.Brush
import com.lastwave.app.ui.theme.LocalRadioSurfaces
import com.lastwave.app.ui.theme.LocalRenderingPolicy
import com.lastwave.app.ui.theme.RenderingPolicy
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

/** The line an outline skin draws round cards, or null while cards keep their fills. */
val LocalSkinOutline = compositionLocalOf<BorderStroke?> { null }

// Only neutral, opaque cards receive the wash. Keep explicit action colours,
// custom skins, disabled fills, artwork and translucent cards as supplied.
@Composable
private fun cardWash(colors: CardColors, enabled: Boolean = true): Brush? {
    val tones = LocalRadioSurfaces.current ?: return null
    if (!enabled || LocalRenderingPolicy.current == RenderingPolicy.Performance ||
        MaterialTheme.colorScheme !== tones.scheme || colors.containerColor.alpha != 1f) return null
    return if (colors.containerColor == tones.scheme.surfaceContainer ||
        colors.containerColor == tones.scheme.surfaceContainerLow) tones.wash else null
}

// Material's Card with the skin's outline as its default border; the same
// signatures, so screens swap the name and nothing else. A border a screen
// passes itself still wins.

@Composable
fun SkinCard(
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val wash = cardWash(colors)
    Card(
        modifier = if (wash == null) modifier else modifier.background(wash, shape),
        shape = shape,
        colors = if (wash == null) colors else colors.copy(containerColor = Color.Transparent),
        elevation = elevation,
        border = border ?: LocalSkinOutline.current,
        content = content,
    )
}

@Composable
fun SkinCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val wash = cardWash(colors, enabled)
    Card(
        onClick = onClick,
        modifier = if (wash == null) modifier else modifier.background(wash, shape),
        enabled = enabled,
        shape = shape,
        colors = if (wash == null) colors else colors.copy(containerColor = Color.Transparent),
        elevation = elevation,
        border = border ?: LocalSkinOutline.current,
        interactionSource = interactionSource,
        content = content,
    )
}
