package com.lastwave.app.ui.skin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.skin.SkinLoopType
import com.lastwave.app.data.skin.SkinPlayer
import com.lastwave.app.data.skin.SkinPlayerElement
import com.lastwave.app.data.skin.SkinVisualizer
import com.lastwave.app.data.skin.SkinVisualizerStyle
import com.lastwave.app.data.skin.allElements
import com.lastwave.app.playback.rhythm.FluidRhythmEngine
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** The music as the skinned player draws it. Read it while drawing, never in composition. */
@Stable
internal class SkinBeat {
    var level by mutableFloatStateOf(0f)

    /** Changes whenever [FluidRhythmEngine.bands] does, which is a plain array. */
    var frame by mutableIntStateOf(0)

    /** Shaders on the page that read the spectrum. */
    var bandUsers by mutableIntStateOf(0)

    /** Mean level of the bands from [from] up to [until], low to high. */
    fun band(from: Int, until: Int): Float {
        // `bands` is no state, so this is what makes a reader draw again.
        if (frame < 0) return 0f
        var sum = 0f
        for (i in from until until) sum += FluidRhythmEngine.bands[i]
        return sum / (until - from)
    }
}

internal val LocalSkinBeat = compositionLocalOf<SkinBeat?> { null }

/** How far an element grows at full beat and full amount. */
internal const val BEAT_SWELL = 0.25f

internal val SkinPlayer.hasVisualizer: Boolean
    get() = if (pages.isEmpty()) SkinPlayerElement.VISUALIZER in layout else allElements.any { it.type == SkinPlayerElement.VISUALIZER }

internal val SkinPlayer.followsMusic: Boolean
    get() = hasVisualizer || artwork.beat > 0f || backgroundShader?.beat == true || artwork.shader?.beat == true ||
        background.shader?.beat == true || background.layers.any { it.shader?.beat == true } ||
        allElements.any { it.loop?.type == SkinLoopType.BEAT || it.shader?.beat == true || it.type == SkinPlayerElement.SURFACE }

/** Advances the app's one beat engine for the skinned page; null when the skin does not use the beat. */
@Composable
internal fun rememberSkinBeat(active: Boolean, enabled: Boolean, spectrum: Boolean): SkinBeat? {
    if (!enabled) return null
    val beat = remember { SkinBeat() }
    val bands = spectrum || beat.bandUsers > 0
    DisposableEffect(active, bands) {
        FluidRhythmEngine.isEnabled = active
        FluidRhythmEngine.wantsSpectrum = active && bands
        onDispose {
            FluidRhythmEngine.isEnabled = false
            FluidRhythmEngine.wantsSpectrum = false
        }
    }
    LaunchedEffect(active) {
        var last = withFrameNanos { it }
        // Paused: long enough for everything to settle, then no more frames.
        var settling = SETTLE_FRAMES
        while (active || settling-- > 0) {
            delay(FRAME_INTERVAL_MS)
            val now = withFrameNanos { it }
            beat.level = FluidRhythmEngine.tick((now - last) / 1e9f, active)
            beat.frame++
            last = now
        }
    }
    return beat
}

@Composable
internal fun SkinVisualizerView(spec: SkinVisualizer, accent: Color) {
    val beat = LocalSkinBeat.current ?: return
    val color = spec.color?.toColor() ?: accent
    val path = remember { Path() }
    Canvas(Modifier.fillMaxWidth().height(spec.height.dp)) {
        @Suppress("UNUSED_VARIABLE") val frame = beat.frame
        val bands = FluidRhythmEngine.bands
        val slot = size.width / bands.size
        val stroke = slot * spec.thickness
        when (spec.style) {
            SkinVisualizerStyle.BARS, SkinVisualizerStyle.MIRROR -> bands.forEachIndexed { i, level ->
                val x = slot * (i + 0.5f)
                val length = (size.height - stroke).coerceAtLeast(0f) * level
                val bottom = if (spec.style == SkinVisualizerStyle.BARS) size.height - stroke / 2 else (size.height + length) / 2
                drawLine(color, Offset(x, bottom), Offset(x, bottom - length), stroke, StrokeCap.Round)
            }
            SkinVisualizerStyle.LINE -> {
                path.rewind()
                bands.forEachIndexed { i, level ->
                    val x = size.width * i / (bands.size - 1)
                    val y = size.height * (1f - level * 0.95f)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(stroke * 0.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            SkinVisualizerStyle.DOTS -> {
                // A column of dots per band, lit from the bottom up.
                val rows = (size.height / slot).toInt().coerceAtLeast(1)
                bands.forEachIndexed { i, level ->
                    repeat((level * rows).toInt().coerceIn(0, rows)) { row ->
                        drawCircle(color, stroke / 2, Offset(slot * (i + 0.5f), size.height - slot * (row + 0.5f)))
                    }
                }
            }
            SkinVisualizerStyle.RING -> {
                // Both halves carry every band, so the ring has no seam between lowest and highest.
                val outer = min(size.width, size.height) / 2
                val inner = outer * 0.72f
                val width = (PI * inner / bands.size).toFloat() * spec.thickness
                for (i in 0 until bands.size * 2) {
                    val level = bands[if (i < bands.size) i else bands.size * 2 - 1 - i]
                    val angle = PI * (i + 0.5) / bands.size - PI / 2
                    val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    val reach = inner + (outer - inner - width / 2) * level
                    drawLine(color, center + direction * inner, center + direction * reach, width, StrokeCap.Round)
                }
            }
        }
    }
}

private const val FRAME_INTERVAL_MS = 33L
private const val SETTLE_FRAMES = 30
