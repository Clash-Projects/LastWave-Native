package com.lastwave.app.ui.skin

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinShaderRef

/**
 * A modifier that runs a skin's AGSL shader over what it draws, on Android 13+.
 * The shader samples that content as `uniform shader content;` and may read
 * `float2 resolution`, when animated `float time` (seconds) and when asked `float beat`. Older Android,
 * no skin, a missing file or a shader that doesn't compile give a plain Modifier.
 */
@Composable
fun rememberSkinShader(skin: Skin?, ref: SkinShaderRef?): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || skin == null || ref == null) return Modifier
    val program = remember(skin.dir, skin.stamp, ref) { SkinShaders.compile(skin, ref) } ?: return Modifier
    val beat = if (ref.beat) LocalSkinBeat.current else null
    val time = if (ref.animated) rememberShaderSeconds() else null
    return Modifier.graphicsLayer {
        // Read here, not in composition, so a ticking shader redraws one layer and recomposes nothing.
        renderEffect = SkinShaders.effect(program, size.width, size.height, time?.value ?: 0f, beat?.level ?: 0f)
    }
}

@Composable
fun SkinShaderBox(
    skin: Skin?,
    ref: SkinShaderRef?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.then(rememberSkinShader(skin, ref))) { content() }
}

@Composable
private fun rememberShaderSeconds(): State<Float> = produceState(0f) {
    val start = withFrameNanos { it }
    while (true) value = withFrameNanos { (it - start) / 1_000_000_000f }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object SkinShaders {

    fun compile(skin: Skin, ref: SkinShaderRef): RuntimeShader? {
        val source = skin.file(ref.file)?.takeIf { it.length() <= MAX_SOURCE_BYTES }?.readText() ?: return null
        return runCatching {
            RuntimeShader(source).also { shader -> ref.uniforms.forEach { (name, value) -> shader.trySet(name, value) } }
        }.onFailure { Log.w("SkinShader", "skin shader ${ref.file} did not compile", it) }.getOrNull()
    }

    fun effect(shader: RuntimeShader, width: Float, height: Float, seconds: Float, beat: Float): androidx.compose.ui.graphics.RenderEffect {
        shader.trySet("resolution", width, height)
        shader.trySet("time", seconds)
        shader.trySet("beat", beat)
        return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }

    // A skin need not declare every uniform; setting an undeclared one throws.
    private fun RuntimeShader.trySet(name: String, vararg values: Float) {
        runCatching {
            when (values.size) {
                1 -> setFloatUniform(name, values[0])
                else -> setFloatUniform(name, values[0], values[1])
            }
        }
    }

    private const val MAX_SOURCE_BYTES = 64 * 1024
}
