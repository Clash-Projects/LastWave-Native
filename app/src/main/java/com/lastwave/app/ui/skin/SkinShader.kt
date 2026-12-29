package com.lastwave.app.ui.skin

import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinShaderRef
import com.lastwave.app.diagnostics.AppLog
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.io.File

/** The last finger on the page, in the space of [area]. */
internal class SkinTouch {
    var at by mutableStateOf<Offset?>(null)
    var area: LayoutCoordinates? = null
}

/** Watches touches on their way to whatever they are for; never takes one. */
internal fun Modifier.trackSkinTouch(touch: SkinTouch): Modifier = onPlaced { touch.area = it }.pointerInput(touch) {
    awaitPointerEventScope {
        while (true) touch.at = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed }?.position
    }
}

/** What the skinned player tells the shaders on it; elsewhere in the app there is none. */
internal data class SkinShaderInputs(
    val progress: StateFlow<PlaybackProgressState>,
    val playing: Boolean,
    val accent: Color,
    val active: Boolean,
    val touch: SkinTouch,
)

internal val LocalSkinShaderInputs = compositionLocalOf<SkinShaderInputs?> { null }

/** False on the skinned player, whose covers are drawn by the skin. */
internal val LocalSkinCovers = staticCompositionLocalOf { true }

/**
 * A modifier that runs a skin's AGSL shader on Android 13+: over what it draws when the shader reads
 * `uniform shader content;`, on top of it otherwise. Nothing changes without a skin, on older Android,
 * or when the shader is missing or broken. Not [live] gives one still picture, cheap enough for lists.
 */
@Composable
fun rememberSkinShader(skin: Skin?, ref: SkinShaderRef?, live: Boolean = true): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || skin == null || ref == null) return Modifier
    val program = rememberProgram(skin, ref) ?: return Modifier
    if (program.runtime == null) {
        val color = ref.fallback?.takeIf { !program.filters }?.toColor() ?: return Modifier
        return Modifier.drawWithContent {
            drawContent()
            drawRect(color)
        }
    }
    val inputs = rememberUniformValues(skin, program, ref, live)
    // Values are read while drawing, so a moving shader redraws one layer and recomposes nothing.
    return if (program.filters) {
        inputs.modifier.graphicsLayer { renderEffect = program.effect(inputs.read(size.width, size.height)) }
    } else {
        val paint = remember(program) { Paint() }
        inputs.modifier.graphicsLayer { }.drawWithContent {
            drawContent()
            if (program.paintWith(paint, inputs.read(size.width, size.height))) {
                drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
            }
        }
    }
}

/** [content] with the shader over it. Before Android 13 only shaders that don't read `content` run. */
@Composable
fun SkinShaderBox(
    skin: Skin?,
    ref: SkinShaderRef?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.then(rememberSkinShader(skin, ref))) {
        content()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && skin != null && ref != null) {
            SkinGlShader(skin, ref, Modifier.matchParentSize())
        }
    }
}

/**
 * A skin's AGSL shader as a brush for text, Android 13+. The caller adds uniforms only it knows, such as
 * the word being sung, while drawing. Null where it can't run, so the caller keeps its plain colour.
 */
@Composable
internal fun rememberSkinTextBrush(skin: Skin, ref: SkinShaderRef?): ((Size, Map<String, FloatArray>) -> Brush?)? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ref == null) return null
    val program = rememberProgram(skin, ref) ?: return null
    if (program.runtime == null || program.filters) return null
    val inputs = rememberUniformValues(skin, program, ref, live = true)
    return remember(program, inputs) {
        { size: Size, extra: Map<String, FloatArray> ->
            val values = inputs.read(size.width, size.height).toMutableMap()
            extra.forEach { (name, value) -> program.uniforms[name]?.let { values[name] = value.copyOf(it.components) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) program.set(values)?.let { ShaderBrush(it) } else null
        }
    }
}

@Composable
internal fun SkinShaderElement(element: SkinElement, page: SkinPage) {
    val image = remember(page.skin, element.image) { page.skin.file(element.image) }
    SkinShaderBox(page.skin, element.shader, Modifier.fillMaxSize().clip(RoundedCornerShape(element.corner.dp))) {
        if (image != null) {
            AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** The theme's cover shader as one still picture, for covers outside the skinned player. */
@Composable
internal fun Modifier.skinCover(): Modifier {
    val skin = LocalSkin.current
    val shader = skin?.coverShader() ?: return this
    return if (LocalSkinCovers.current) then(rememberSkinShader(skin, shader, live = false)) else this
}

@Composable
private fun SkinGlShader(skin: Skin, ref: SkinShaderRef, modifier: Modifier) {
    val program = rememberProgram(skin, ref) ?: return
    if (program.filters) return
    if (program.glsl == null) {
        ref.fallback?.let { Box(modifier.background(it.toColor())) }
        return
    }
    val inputs = rememberUniformValues(skin, program, ref, live = true)
    var size by remember { mutableStateOf(IntSize.Zero) }
    key(program) {
        val context = LocalContext.current
        val view = remember { SkinGlView(context, program.glsl, program.uniforms) { SkinShaders.giveUp(skin, ref.file, it) } }
        AndroidView(factory = { view }, modifier = modifier.then(inputs.modifier).onSizeChanged { size = it })
        LaunchedEffect(view, inputs) {
            // Draws again only when something the shader reads has changed, at most 30 times a second.
            snapshotFlow {
                if (size == IntSize.Zero) return@snapshotFlow null
                SkinGlFrame(size.width.toFloat(), size.height.toFloat(), inputs.read(size.width.toFloat(), size.height.toFloat()))
            }.filterNotNull().collect {
                view.show(it)
                delay(GL_FRAME_MS)
            }
        }
    }
}

@Composable
internal fun rememberProgram(skin: Skin, ref: SkinShaderRef): SkinShaderProgram? {
    val program by remember(skin.dir, skin.stamp, ref.file) { SkinShaders.program(skin, ref.file) }.collectAsState()
    return program
}

@Composable
internal fun rememberUniformValues(skin: Skin, program: SkinShaderProgram, ref: SkinShaderRef, live: Boolean): UniformValues {
    val names = program.uniforms.keys
    val page = if (live) LocalSkinShaderInputs.current else null
    val active = live && page?.active != false && LocalAmbientAnimationsActive.current && com.lastwave.app.ui.theme.LocalRenderingPolicy.current.decorativeMotion
    val time = if (live && ref.animated && "time" in names) rememberShaderSeconds(skin, ref, active) else null
    val beat = if (live && ref.beat) LocalSkinBeat.current else null
    if (beat != null && Bands.any { it in names }) {
        DisposableEffect(beat) {
            beat.bandUsers++
            onDispose { beat.bandUsers-- }
        }
    }
    val progress = if (page != null && "progress" in names) page.progress.collectAsStateWithLifecycle() else null
    val ownTouch = remember { SkinTouch() }
    val touch = if (live && "touch" in names) page?.touch ?: ownTouch else null
    val accent = page?.accent ?: MaterialTheme.colorScheme.primary
    val playing = page?.playing == true
    return remember(program, ref, time, beat, progress, touch, accent, playing) {
        UniformValues(program.uniforms, ref, time, beat, progress, touch, accent, playing, tracksTouch = touch === ownTouch)
    }
}

/** The numbers a shader asked for, as they are now. */
internal class UniformValues(
    private val uniforms: Map<String, SkinUniform>,
    private val ref: SkinShaderRef,
    private val time: FloatState?,
    private val beat: SkinBeat?,
    private val progress: State<PlaybackProgressState>?,
    private val touch: SkinTouch?,
    private val accent: Color,
    private val playing: Boolean,
    tracksTouch: Boolean,
) {
    private var area: LayoutCoordinates? = null

    /** Goes on whatever the shader draws, so touches can be told in its own pixels. */
    val modifier: Modifier = when {
        touch == null -> Modifier
        tracksTouch -> Modifier.onPlaced { area = it }.trackSkinTouch(touch)
        else -> Modifier.onPlaced { area = it }
    }

    // Each uniform gets a value every time: covers share one compiled shader and must not see each other's.
    fun read(width: Float, height: Float): Map<String, FloatArray> = uniforms.mapValues { (name, uniform) ->
        val value = ref.uniforms[name]?.let { floatArrayOf(it) } ?: when (name) {
            "resolution" -> floatArrayOf(width, height)
            "time" -> floatArrayOf(time?.floatValue ?: 0f)
            "beat" -> floatArrayOf(beat?.level ?: 0f)
            "bass" -> floatArrayOf(beat?.band(0, 7) ?: 0f)
            "mid" -> floatArrayOf(beat?.band(7, 17) ?: 0f)
            "treble" -> floatArrayOf(beat?.band(17, 24) ?: 0f)
            "progress" -> floatArrayOf(progress?.value?.fraction() ?: 0f)
            "playing" -> floatArrayOf(if (playing) 1f else 0f)
            "touch" -> touchHere().let { floatArrayOf(it.x, it.y) }
            "accent" -> floatArrayOf(accent.red, accent.green, accent.blue, accent.alpha)
            else -> FloatArray(0)
        }
        value.copyOf(uniform.components)
    }

    private fun touchHere(): Offset {
        val at = touch?.at ?: return NoTouch
        val from = touch.area?.takeIf { it.isAttached } ?: return NoTouch
        return area?.takeIf { it.isAttached }?.localPositionOf(from, at) ?: NoTouch
    }
}

private val Bands = listOf("bass", "mid", "treble")
private val NoTouch = Offset(-1f, -1f)

private fun PlaybackProgressState.fraction(): Float =
    if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

/** Seconds spent [active]. A shader that keeps the app below 20 frames a second is turned off. */
@Composable
private fun rememberShaderSeconds(skin: Skin, ref: SkinShaderRef, active: Boolean): FloatState {
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, skin.dir, skin.stamp, ref.file) {
        if (!active || currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        var slow = 0
        while (true) {
            val now = withFrameNanos { it }
            // Capped, so coming back to the app does not jump ahead.
            seconds.floatValue += ((now - last) / 1e9f).coerceAtMost(0.1f)
            slow = if (now - last > SLOW_FRAME_NANOS) slow + 1 else 0
            last = now
            if (slow >= SLOW_FRAMES) {
                SkinShaders.giveUp(skin, ref.file, "it kept the app below 20 frames a second")
                return@LaunchedEffect
            }
        }
    }
    return seconds
}

/** A shader ready to draw: [runtime] on Android 13+, [glsl] before. With neither it can't run here. */
internal class SkinShaderProgram(val source: SkinShaderSource?, val runtime: Any? = null, val glsl: String? = null) {
    val uniforms: Map<String, SkinUniform> = source?.uniforms.orEmpty()
    val filters: Boolean = source?.filters == true

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun effect(values: Map<String, FloatArray>): androidx.compose.ui.graphics.RenderEffect? =
        set(values)?.let { RenderEffect.createRuntimeShaderEffect(it, "content").asComposeRenderEffect() }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun paintWith(paint: Paint, values: Map<String, FloatArray>): Boolean {
        paint.shader = set(values) ?: return false
        return true
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun set(values: Map<String, FloatArray>): RuntimeShader? {
        val shader = runtime as RuntimeShader
        return runCatching {
            values.forEach { (name, value) ->
                val uniform = uniforms.getValue(name)
                when {
                    uniform.isColor -> value.copyOf(4).let { shader.setColorUniform(name, android.graphics.Color.valueOf(it[0], it[1], it[2], it[3])) }
                    uniform.isInt -> shader.setIntUniform(name, IntArray(value.size) { value[it].toInt() })
                    else -> shader.setFloatUniform(name, value)
                }
            }
            shader
        }.getOrNull()
    }
}

/** Every shader read so far, compiled once per skin version, away from the UI thread. */
internal object SkinShaders {
    private data class Key(val dir: File, val stamp: Long, val file: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val programs = object : LinkedHashMap<Key, MutableStateFlow<SkinShaderProgram?>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, MutableStateFlow<SkinShaderProgram?>>) = size > MAX_PROGRAMS
    }

    /** Null until it has been read. */
    @Synchronized
    fun program(skin: Skin, file: String): StateFlow<SkinShaderProgram?> = programs.getOrPut(Key(skin.dir, skin.stamp, file)) {
        MutableStateFlow<SkinShaderProgram?>(null).also { slot -> scope.launch { slot.value = load(skin, file) } }
    }

    /** Stops a shader that turned out not to work, until the skin changes or the app restarts. */
    @Synchronized
    fun giveUp(skin: Skin, file: String, reason: String) {
        AppLog.w(TAG, "skin ${skin.id}: shader $file turned off: $reason")
        programs[Key(skin.dir, skin.stamp, file)]?.let { it.value = SkinShaderProgram(it.value?.source) }
    }

    private fun load(skin: Skin, path: String): SkinShaderProgram {
        var source: SkinShaderSource? = null
        return try {
            val file = requireNotNull(skin.file(path)) { "no such file in the skin" }
            require(file.length() <= MAX_SOURCE_BYTES) { "larger than ${MAX_SOURCE_BYTES / 1024} KB" }
            val text = file.readText()
            source = SkinShaderSource(text)
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> SkinShaderProgram(source, runtime = RuntimeShader(text))
                source.filters -> SkinShaderProgram(source)
                else -> SkinShaderProgram(source, glsl = source.toGlsl())
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "skin ${skin.id}: shader $path does not work: ${e.message}")
            SkinShaderProgram(source)
        }
    }

    private const val TAG = "SkinShader"
    private const val MAX_PROGRAMS = 32
    private const val MAX_SOURCE_BYTES = 64 * 1024
}

private const val GL_FRAME_MS = 33L
private const val SLOW_FRAME_NANOS = 50_000_000L
private const val SLOW_FRAMES = 60
