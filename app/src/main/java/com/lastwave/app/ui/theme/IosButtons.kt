package com.lastwave.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

// LiquidControls.kt, Rapleify 115cdd8. Keep Material's actual defaults and overloads
// for the original path, including callers that provide expressive morphing shapes.
@Composable
internal fun IosHeaderButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = source,
        modifier = Modifier.size(48.dp).pressScale(source, 0.88f),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.primary,
        shape = CircleShape,
        border = GlassRim,
        shadowElevation = 2.dp,
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
internal fun ThemedIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val source = interactionSource ?: if (LocalIosTheme.current) remember { MutableInteractionSource() } else null
    IconButton(
        onClick = onClick, enabled = enabled, interactionSource = source,
        modifier = if (source != null) modifier.pressScale(source, 0.88f) else modifier,
        content = content,
    )
}

@Composable
internal fun ThemedFilledTonalIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = IconButtonDefaults.filledShape,
    shapes: IconButtonShapes? = null,
    colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(),
    content: @Composable () -> Unit,
) {
    if (LocalIosTheme.current) {
        val source = remember { MutableInteractionSource() }
        FilledTonalIconButton(onClick, modifier.pressScale(source, 0.88f), enabled, CircleShape, colors, source, content)
    } else if (shapes != null) {
        FilledTonalIconButton(onClick, shapes, modifier, enabled, colors, content = content)
    } else {
        FilledTonalIconButton(onClick, modifier, enabled, shape, colors, content = content)
    }
}

@Composable
internal fun ThemedFilledIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = IconButtonDefaults.filledShape,
    shapes: IconButtonShapes? = null,
    colors: IconButtonColors = IconButtonDefaults.filledIconButtonColors(),
    content: @Composable () -> Unit,
) {
    if (LocalIosTheme.current) {
        val source = remember { MutableInteractionSource() }
        FilledIconButton(onClick, modifier.pressScale(source, 0.88f), enabled, CircleShape, colors, source, content)
    } else if (shapes != null) {
        FilledIconButton(onClick, shapes, modifier, enabled, colors, content = content)
    } else {
        FilledIconButton(onClick, modifier, enabled, shape, colors, content = content)
    }
}

@Composable
private fun LiquidButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    colors: ButtonColors,
    padding: PaddingValues?,
    interactionSource: MutableInteractionSource?,
    content: @Composable RowScope.() -> Unit,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = source,
        modifier = modifier.pressScale(source),
        shape = CircleShape,
        color = if (enabled) colors.containerColor else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (enabled) colors.contentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        border = if (enabled) GlassRim else null,
        shadowElevation = if (enabled) 2.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(padding ?: PaddingValues(horizontal = 14.dp, vertical = 9.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) { content() }
        }
    }
}

@Composable
internal fun ThemedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    shapes: ButtonShapes? = null,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalIosTheme.current) {
        LiquidButton(onClick, modifier, enabled, colors, contentPadding, interactionSource, content)
        return
    }
    if (shapes != null) {
        Button(
            onClick, shapes, modifier, enabled, colors, elevation,
            contentPadding = contentPadding ?: ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
            interactionSource = interactionSource, content = content,
        )
        return
    }
    Button(
        onClick, modifier, enabled, shape, colors, elevation,
        contentPadding = contentPadding ?: ButtonDefaults.ContentPadding,
        interactionSource = interactionSource, content = content,
    )
}

@Composable
internal fun ThemedFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.filledTonalShape,
    shapes: ButtonShapes? = null,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    elevation: ButtonElevation? = ButtonDefaults.filledTonalButtonElevation(),
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalIosTheme.current) {
        LiquidButton(onClick, modifier, enabled, colors, contentPadding, interactionSource, content)
        return
    }
    if (shapes != null) {
        FilledTonalButton(
            onClick, shapes, modifier, enabled, colors, elevation,
            contentPadding = contentPadding ?: ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
            interactionSource = interactionSource, content = content,
        )
        return
    }
    FilledTonalButton(
        onClick, modifier, enabled, shape, colors, elevation,
        contentPadding = contentPadding ?: ButtonDefaults.ContentPadding,
        interactionSource = interactionSource, content = content,
    )
}

@Composable
internal fun ThemedOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    shapes: ButtonShapes? = null,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val source = interactionSource ?: if (LocalIosTheme.current) remember { MutableInteractionSource() } else null
    val target = if (source == null) modifier else modifier.pressScale(source)
    if (shapes != null) {
        OutlinedButton(
            onClick, shapes, target, enabled, colors, null,
            contentPadding = contentPadding ?: ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
            interactionSource = source, content = content,
        )
        return
    }
    OutlinedButton(
        onClick, target, enabled, shape, colors, null,
        contentPadding = contentPadding ?: ButtonDefaults.ContentPadding,
        interactionSource = source, content = content,
    )
}

@Composable
internal fun ThemedTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val source = interactionSource ?: if (LocalIosTheme.current) remember { MutableInteractionSource() } else null
    val target = if (source == null) modifier else modifier.pressScale(source)
    TextButton(
        onClick, target, enabled, shape, colors, null,
        contentPadding = contentPadding ?: ButtonDefaults.TextButtonContentPadding,
        interactionSource = source, content = content,
    )
}
