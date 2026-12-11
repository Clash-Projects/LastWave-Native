package com.lastwave.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.LocalLiquidGlassConfig
import com.lastwave.app.ui.theme.liquidGlassSpecularRim


/**
 * Card container that adapts smoothly between Material 3 and Apple Liquid Glass
 * surfaces without triggering backdrop self-capture inside scrolling lists.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    enabled: Boolean = false,
    tintColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedContentColor = if (contentColor.isSpecified) {
        contentColor
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val glassActive = enabled || LocalLiquidGlass.current
    val isDark = LocalIsDarkTheme.current
    val glassConfig = LocalLiquidGlassConfig.current

    val baseColor = when {
        tintColor.isSpecified -> if (glassActive) tintColor.copy(alpha = 0.78f) else tintColor
        glassActive -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isDark) 0.72f else 0.80f)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            role = Role.Button,
            onClick = onClick,
        )
    } else Modifier
    val rimModifier = if (glassActive) {
        Modifier.liquidGlassSpecularRim(
            shape = shape,
            isDark = isDark,
            strength = glassConfig.specularStrength * 0.68f,
        )
    } else Modifier

    Card(
        modifier = modifier.then(rimModifier).then(clickModifier),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = baseColor,
            contentColor = resolvedContentColor,
        ),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}
