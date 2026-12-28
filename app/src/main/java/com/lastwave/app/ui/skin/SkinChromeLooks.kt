package com.lastwave.app.ui.skin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.size
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinDropdown
import com.lastwave.app.data.skin.SkinShaderRef
import com.lastwave.app.data.skin.pick

/** The cover shader whose rule holds; outside the player only the skin's `$settings` count. */
internal fun Skin.coverShader(state: (String) -> String? = { setting(it) }): SkinShaderRef? = chrome.coverShaders.pick(theme.coverShader, state)

internal fun screenShaderOf(skin: Skin): SkinShaderRef? = skin.chrome.screenShaders.pick(skin.theme.screenShader, skin::setting)

private fun Skin.setting(name: String): String? = if (name.startsWith("$")) values[name.removePrefix("$")] else null

/** The line around a dropdown trigger under an `outlined` skin; null keeps the app's fill. */
@Composable
internal fun skinDropdownBorder(): BorderStroke? {
    val skin = LocalSkin.current ?: return null
    if (skin.chrome.dropdown != SkinDropdown.OUTLINED) return null
    return BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
}

/** A trigger's fill: clear when it is outlined. */
@Composable
internal fun skinDropdownFill(fill: Color): Color = if (skinDropdownBorder() != null) Color.Transparent else fill

/**
 * The arrow of a dropdown trigger: the skin's closed and open pictures when it has them, else [icon]
 * in [tint]. [modifier] keeps the app's turn, which a pair of pictures does not need.
 */
@Composable
internal fun SkinDropdownChevron(open: Boolean, icon: ImageVector, size: Dp, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val skin = LocalSkin.current
    val picture = remember(skin, open) { skin?.let { it.file(if (open) it.chrome.chevronOpen ?: it.chrome.chevron else it.chrome.chevron) } }
    if (picture != null) {
        AsyncImage(model = picture, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Icon(icon, contentDescription = null, tint = tint, modifier = modifier.size(size))
    }
}
