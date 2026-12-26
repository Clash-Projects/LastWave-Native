package com.lastwave.app.ui.skin

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.effect
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinGlass
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported

/**
 * The skin's glass: the app's own backdrop capture blurred, then run through the skin's shader on Android 13+.
 * Without a backdrop, on older Android, or with the user's glass off, a plain tint in [fallback] instead.
 */
@Composable
internal fun Modifier.skinGlass(skin: Skin, glass: SkinGlass, shape: Shape, backdrop: Backdrop?, fallback: Color): Modifier {
    val tint = glass.tint?.toColor()
    if (backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !isLiquidGlassBackdropSupported()) {
        return clip(shape).background(tint ?: fallback)
    }
    val ref = glass.shader
    val program = ref?.let { rememberProgram(skin, it) }?.takeIf { it.runtime != null && it.filters }
    val values = if (program != null && ref != null) rememberUniformValues(skin, program, ref, live = true) else null
    // Read from the user's settings each time the skin is built, so a slider moves the glass.
    val bound = remember(skin.values, glass.bindings) {
        glass.bindings.mapNotNull { (uniform, id) -> skin.values[id]?.toFloatOrNull()?.takeIf { it.isFinite() }?.let { uniform to it } }.toMap()
    }
    return then(values?.modifier ?: Modifier)
        .drawPlainBackdrop(backdrop, { shape }, {
            padding = glass.margin.dp.toPx()
            if (glass.blur > 0f) blur(glass.blur.dp.toPx())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && program != null && values != null) {
                val read = values.read(size.width, size.height).mapValues { (name, value) ->
                    bound[name]?.let { floatArrayOf(it).copyOf(value.size) } ?: value
                }
                program.effect(read)?.let { effect(it) }
            }
        })
        .clip(shape)
        .then(if (tint != null) Modifier.background(tint) else Modifier)
}
