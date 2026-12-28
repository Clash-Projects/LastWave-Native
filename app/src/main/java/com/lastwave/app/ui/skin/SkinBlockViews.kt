package com.lastwave.app.ui.skin

import com.lastwave.app.data.skin.SkinBlock
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.Layout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.skin.SkinAction
import com.lastwave.app.data.skin.SkinArrange
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinPlayerElement
import com.lastwave.app.data.skin.SkinProgressStyle
import com.lastwave.app.ui.player.VolumeSlider
import com.lastwave.app.ui.player.rememberThrottledProgress
import com.lastwave.app.ui.theme.LayerBackdrop
import com.lastwave.app.ui.theme.LocalLiquidGlassBackdrop
import com.lastwave.app.ui.theme.liquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The room the page has, so sizes mean the same share of it however deep an element sits. */
internal class SkinArea {
    var size by mutableStateOf(IntSize.Zero)
}

internal val LocalSkinArea = staticCompositionLocalOf { SkinArea() }

/** The page's background as glass blocks see it; null when no block is glass. */
internal val LocalSkinGlass = compositionLocalOf<LayerBackdrop?> { null }

internal fun Modifier.measureSkinArea(area: SkinArea) = layout { measurable, constraints ->
    area.size = IntSize(constraints.maxWidth, constraints.maxHeight)
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** Sizes an element inside a container, which then places it. */
internal fun Modifier.sizeInContainer(element: SkinElement, width: Float?, area: SkinArea) = layout { measurable, room ->
    val w = width?.let { (area.size.width * it).roundToInt().coerceIn(room.minWidth, room.maxWidth) }
    val h = element.height?.let { (area.size.height * it).roundToInt().coerceIn(room.minHeight, room.maxHeight) }
    // A scroll in a scroll would get endless room, which a scroll cannot take.
    val scrolls = element.type == SkinPlayerElement.SCROLL
    val maxWidth = if (scrolls && !room.hasBoundedWidth) maxOf(area.size.width, room.minWidth) else room.maxWidth
    val maxHeight = if (scrolls && !room.hasBoundedHeight) maxOf(area.size.height, room.minHeight) else room.maxHeight
    // Things laid on top of each other get smaller together, as one picture, so none slips out of place.
    val layered = element.type == SkinPlayerElement.STACK || element.type == SkinPlayerElement.BOX
    if (element.shrink && layered && element.block.children.isNotEmpty() && room.hasBoundedHeight) {
        val whole = room.copy(minHeight = 0, maxHeight = maxOf(room.maxHeight, area.size.height))
        val wanted = element.height?.let { (area.size.height * it).roundToInt() }
        val placeable = measurable.measure(skinSize(w, wanted, element.limits, density, whole))
        val scale = if (placeable.height > room.maxHeight) room.maxHeight / placeable.height.toFloat() else 1f
        return@layout layout((placeable.width * scale).roundToInt(), minOf(placeable.height, room.maxHeight)) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
    val size = skinSize(w, h, element.limits, density, room.copy(maxWidth = maxWidth, maxHeight = maxHeight))
    // Inside a container nothing outgrows its room, and a cover or drawing that has to give up height stays square.
    val square = element.type == SkinPlayerElement.ARTWORK || element.type == SkinPlayerElement.SURFACE && element.height == null
    val widest = if (element.shrink && square) minOf(maxWidth, maxHeight) else maxWidth
    val placeable = measurable.measure(
        Constraints(
            minWidth = size.minWidth.coerceAtMost(widest), maxWidth = size.maxWidth.coerceAtMost(widest),
            minHeight = size.minHeight.coerceAtMost(maxHeight), maxHeight = size.maxHeight.coerceAtMost(maxHeight),
        ),
    )
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** Containers and the blocks made for free-form pages. [inside] is true within a container. */
@Composable
internal fun SkinBlockView(element: SkinElement, page: SkinPage, inside: Boolean, label: String?) {
    val block = element.block
    when (element.type) {
        SkinPlayerElement.BOX, SkinPlayerElement.STACK -> Box(
            // A bare box on the page has always filled the room it was given.
            (if (block.children.isEmpty() && !inside) Modifier.fillMaxSize() else Modifier)
                .skinSurface(element, page)
                .spoken(label.takeIf { block.children.isEmpty() }),
            contentAlignment = BiasAbsoluteAlignment(block.arrange.bias, block.align.bias),
        ) {
            block.children.forEach { SkinLayeredElement(it, page, Modifier) }
        }
        SkinPlayerElement.ROW -> SkinRow(element, page, Modifier.skinSurface(element, page))
        SkinPlayerElement.COLUMN -> SkinColumn(element, page, Modifier.skinSurface(element, page))
        SkinPlayerElement.SCROLL ->
            if (block.sideways) SkinRow(element, page, Modifier.skinSurface(element, page).horizontalScroll(rememberScrollState()))
            else SkinColumn(element, page, Modifier.skinSurface(element, page).verticalScroll(rememberScrollState()))
        SkinPlayerElement.VOLUME -> SkinVolume(element, page)
        SkinPlayerElement.PROGRESS -> SkinProgress(element, page)
        SkinPlayerElement.BUTTON -> SkinButton(element, page, label)
        SkinPlayerElement.VECTOR -> SkinVector(element, page, label)
        else -> Unit
    }
}

// What a row or column shows comes and goes at once: fading, two buttons that take turns would sit side by side for a moment.
@Composable
private fun SkinRow(element: SkinElement, page: SkinPage, modifier: Modifier) {
    val block = element.block
    Row(
        modifier,
        horizontalArrangement = when (block.arrange) {
            SkinArrange.BETWEEN -> Arrangement.Absolute.SpaceBetween
            SkinArrange.AROUND -> Arrangement.Absolute.SpaceAround
            SkinArrange.EVENLY -> Arrangement.Absolute.SpaceEvenly
            else -> Arrangement.Absolute.spacedBy(block.gap.dp, BiasAbsoluteAlignment.Horizontal(block.arrange.bias))
        },
        verticalAlignment = BiasAlignment.Vertical(block.align.bias),
    ) {
        block.children.forEach { child ->
            if (page.shows(child)) SkinElementView(child, page, child.weight?.let { Modifier.weight(it) } ?: Modifier)
        }
    }
}

@Composable
private fun SkinColumn(element: SkinElement, page: SkinPage, modifier: Modifier) {
    val block = element.block
    val arrangement = when (block.arrange) {
        SkinArrange.BETWEEN -> Arrangement.SpaceBetween
        SkinArrange.AROUND -> Arrangement.SpaceAround
        SkinArrange.EVENLY -> Arrangement.SpaceEvenly
        else -> Arrangement.spacedBy(block.gap.dp, BiasAlignment.Vertical(block.arrange.bias))
    }
    if (block.children.any { it.shrink }) return SkinShrinkingColumn(block, page, arrangement, modifier)
    Column(
        modifier,
        verticalArrangement = arrangement,
        horizontalAlignment = BiasAbsoluteAlignment.Horizontal(block.align.bias),
    ) {
        block.children.forEach { child ->
            if (page.shows(child)) SkinElementView(child, page, child.weight?.let { Modifier.weight(it) } ?: Modifier)
        }
    }
}

/**
 * A column that measures its `shrink` children after the ones of a fixed size, so on a short page
 * those get smaller and the controls below them keep theirs. Weights share what is left at the end.
 */
@Composable
private fun SkinShrinkingColumn(block: SkinBlock, page: SkinPage, arrangement: Arrangement.Vertical, modifier: Modifier) {
    val shown = block.children.filter { page.shows(it) }
    Layout(content = { shown.forEach { key(it) { Box(propagateMinConstraints = true) { SkinElementView(it, page, Modifier) } } } }, modifier = modifier) { measurables, room ->
        val gap = arrangement.spacing.roundToPx() * (shown.size - 1).coerceAtLeast(0)
        var left = if (room.hasBoundedHeight) (room.maxHeight - gap).coerceAtLeast(0) else Constraints.Infinity
        val placeables = arrayOfNulls<Placeable>(shown.size)
        fun measure(index: Int, min: Int, max: Int) {
            val placeable = measurables[index].measure(Constraints(maxWidth = room.maxWidth, minHeight = min, maxHeight = max))
            placeables[index] = placeable
            if (left != Constraints.Infinity) left = (left - placeable.height).coerceAtLeast(0)
        }
        shown.indices.filter { !shown[it].shrink && shown[it].weight == null }.forEach { measure(it, 0, left) }
        shown.indices.filter { shown[it].shrink }.forEach { measure(it, 0, left) }
        val weighted = shown.indices.filter { placeables[it] == null }
        val share = left
        val total = weighted.sumOf { shown[it].weight?.toDouble() ?: 0.0 }
        weighted.forEach {
            val height = if (share == Constraints.Infinity) null else (share * (shown[it].weight ?: 0f) / total).toInt()
            measure(it, height ?: 0, height ?: Constraints.Infinity)
        }
        val heights = IntArray(shown.size) { placeables[it]?.height ?: 0 }
        val width = (placeables.maxOfOrNull { it?.width ?: 0 } ?: 0).coerceIn(room.minWidth, room.maxWidth)
        val height = maxOf(heights.sum() + gap, if (weighted.isNotEmpty() && room.hasBoundedHeight) room.maxHeight else 0)
            .coerceIn(room.minHeight, room.maxHeight)
        val tops = IntArray(shown.size)
        with(arrangement) { arrange(height, heights, tops) }
        val across = BiasAbsoluteAlignment.Horizontal(block.align.bias)
        layout(width, height) {
            placeables.forEachIndexed { i, it -> it?.place(across.align(it.width, width, layoutDirection), tops[i]) }
        }
    }
}

private val SkinArrange.bias: Float
    get() = when (this) {
        SkinArrange.START -> -1f
        SkinArrange.END -> 1f
        else -> 0f
    }

/** The element's glass, fill, line and padding, in that order from the back. */
@Composable
private fun Modifier.skinSurface(element: SkinElement, page: SkinPage): Modifier {
    val block = element.block
    val shape = remember(element.corner) { RoundedCornerShape(element.corner.dp) }
    val gradient = remember(block.gradient, block.angle) { skinGradient(block.gradient.map { it.toColor() }, block.angle) }
    val bare = element.type == SkinPlayerElement.BOX && block.children.isEmpty() && gradient == null && !block.glass && block.borderWidth == 0f
    val fill = element.color?.toColor() ?: if (bare) Color.Black else null
    val backdrop = LocalSkinGlass.current
    var surface = this
    if (block.glass) {
        surface = if (backdrop != null) surface.liquidGlass(backdrop, shape, interactive = false, forceDark = page.foreground.luminance() > 0.5f)
        else surface.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f))
    }
    if (fill != null) surface = surface.background(fill, shape)
    if (gradient != null) surface = surface.background(gradient, shape)
    if (block.borderWidth > 0f) surface = surface.border(block.borderWidth.dp, block.borderColor?.toColor() ?: page.foreground, shape)
    // Only a rounded container clips: a square one lets its children swell and turn past its edge.
    if (element.corner > 0f && block.children.isNotEmpty()) surface = surface.clip(shape)
    return if (block.padding > 0f) surface.padding(block.padding.dp) else surface
}

/** [angle] 0 runs top to bottom, turning clockwise like the page background's. */
private fun skinGradient(colors: List<Color>, angle: Float): Brush? {
    if (colors.isEmpty()) return null
    if (colors.size == 1) return SolidColor(colors[0])
    val radians = Math.toRadians(angle.toDouble())
    return object : ShaderBrush() {
        override fun createShader(size: Size): Shader {
            val reach = Offset((sin(radians) * size.width / 2).toFloat(), (cos(radians) * size.height / 2).toFloat())
            val center = Offset(size.width / 2, size.height / 2)
            return LinearGradientShader(center - reach, center + reach, colors)
        }
    }
}

private fun Modifier.spoken(label: String?): Modifier = if (label == null) this else semantics { contentDescription = label }

@Composable
private fun SkinButton(element: SkinElement, page: SkinPage, label: String?) {
    val action = element.action
    val on = page.isOn(action)
    val path = element.activeImage?.takeIf { on } ?: element.image ?: action?.let { page.ownIcon(it) }
    val file = remember(page.skin, path) { page.skin.file(path) }
    val size = element.block.size.dp
    Box(Modifier.size(maxOf(size, 48.dp)), contentAlignment = Alignment.Center) {
        if (file != null) {
            AsyncImage(model = file, contentDescription = label, modifier = Modifier.size(size))
        } else if (action != null || element.menu.isNotEmpty() || element.go != null || element.extra.command != null) {
            Icon(
                action?.let { page.icon(it) } ?: Icons.Rounded.MoreVert,
                contentDescription = label,
                tint = if (on && action != SkinAction.PLAY) page.accent else element.color?.toColor() ?: page.foreground,
                modifier = Modifier.size(size * 0.6f),
            )
        }
    }
}

@Composable
private fun SkinVolume(element: SkinElement, page: SkinPage) {
    val color = element.color?.toColor() ?: page.accent
    val style = element.block.style
    if (style == null) {
        // The slider would otherwise look through glass at the screen behind the player.
        CompositionLocalProvider(LocalLiquidGlassBackdrop provides LocalSkinGlass.current) {
            VolumeSlider(volume = page.state.appVolume, onVolumeChange = page.player::setAppVolume, primaryColor = color)
        }
        return
    }
    val volume by rememberUpdatedState(page.state.appVolume)
    SkinBar(
        element, style, color, stringResource(R.string.skin_block_volume),
        fraction = { volume },
        spoken = { volume },
        onMove = page.player::setAppVolume,
        onDone = page.player::setAppVolume,
    )
}

@Composable
private fun SkinProgress(element: SkinElement, page: SkinPage) {
    val track = page.track
    val style = element.block.style ?: SkinProgressStyle.LINE
    val progress = rememberThrottledProgress(page.progressState, track.durationMs ?: 0L)
    // A drag begun in one song must not seek the next.
    key(track.videoId, track.title, track.artist) {
        SkinBar(
            element, style, element.color?.toColor() ?: page.accent, stringResource(R.string.skin_block_progress),
            fraction = { progress.fraction.floatValue },
            spoken = { progress.sliderFraction.floatValue },
            onDone = { to: Float ->
                val duration = progress.durationMs.longValue
                if (duration > 0L) page.player.seekTo((to * duration).toLong())
            }.takeIf { element.block.seek },
            // A ring is about three times as long as it is wide.
            modifier = Modifier.onSizeChanged { progress.barWidthPx.intValue = if (style == SkinProgressStyle.RING) it.width * 3 else it.width },
        )
    }
}

/** A bar or ring filled to [fraction], which is read while drawing. With [onDone] a finger can set it. */
@Composable
private fun SkinBar(
    element: SkinElement,
    style: SkinProgressStyle,
    color: Color,
    label: String,
    fraction: () -> Float,
    spoken: () -> Float,
    onDone: ((Float) -> Unit)?,
    modifier: Modifier = Modifier,
    onMove: (Float) -> Unit = {},
) {
    val block = element.block
    val rest = block.track?.toColor() ?: color.copy(alpha = color.alpha * 0.24f)
    val ring = style == SkinProgressStyle.RING
    var held by remember { mutableStateOf<Float?>(null) }
    val move by rememberUpdatedState(onMove)
    val commit by rememberUpdatedState(onDone)
    fun at(point: Offset, size: IntSize): Float =
        if (ring) ((atan2(point.y - size.height / 2f, point.x - size.width / 2f) / (2 * PI).toFloat()) + 1.25f) % 1f
        else (point.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
    fun hold(value: Float) {
        held = value
        move(value)
    }
    fun release() {
        held?.let { commit?.invoke(it) }
        held = null
    }
    val touch = if (onDone == null) Modifier else Modifier
        .pointerInput(ring) { detectTapGestures { commit?.invoke(at(it, size)) } }
        .pointerInput(ring) {
            val start: (Offset) -> Unit = { hold(at(it, size)) }
            // Only a ring is dragged up and down; on a bar that still closes the player.
            if (ring) detectDragGestures(start, ::release, { held = null }) { change, _ ->
                change.consume()
                hold(at(change.position, size))
            } else detectHorizontalDragGestures(start, ::release, { held = null }) { change, _ ->
                change.consume()
                hold(at(change.position, size))
            }
        }
    Canvas(
        modifier
            .fillMaxWidth()
            .then(if (ring) Modifier.aspectRatio(1f) else Modifier.height(if (onDone != null) 48.dp else block.thickness.dp))
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(spoken().coerceIn(0f, 1f), 0f..1f)
                if (onDone != null) setProgress {
                    onDone(it.coerceIn(0f, 1f))
                    true
                }
            }
            .then(touch),
    ) {
        val full = (held ?: fraction()).coerceIn(0f, 1f)
        val stroke = min(block.thickness.dp.toPx(), size.minDimension)
        val middle = size.height / 2
        when (style) {
            SkinProgressStyle.LINE, SkinProgressStyle.KNOB -> {
                val knob = if (style == SkinProgressStyle.KNOB) min(stroke * 1.5f, size.minDimension / 2) else stroke / 2
                val from = Offset(knob, middle)
                val to = Offset(size.width - knob, middle)
                val head = Offset(knob + (size.width - 2 * knob) * full, middle)
                drawLine(rest, from, to, stroke, StrokeCap.Round)
                if (full > 0f) drawLine(color, from, head, stroke, StrokeCap.Round)
                if (style == SkinProgressStyle.KNOB) drawCircle(color, knob, head)
            }
            SkinProgressStyle.DOTS, SkinProgressStyle.SEGMENTS -> {
                val slot = size.width / block.steps
                repeat(block.steps) { i ->
                    val ink = if (i < full * block.steps) color else rest
                    if (style == SkinProgressStyle.DOTS) drawCircle(ink, min(stroke, slot) / 2, Offset(slot * (i + 0.5f), middle))
                    else drawRect(ink, Offset(slot * (i + 0.1f), middle - stroke / 2), Size(slot * 0.8f, stroke))
                }
            }
            SkinProgressStyle.RING -> {
                val side = size.minDimension - stroke
                val corner = Offset(center.x - side / 2, center.y - side / 2)
                val line = Stroke(stroke, cap = StrokeCap.Round)
                drawArc(rest, 0f, 360f, false, corner, Size(side, side), style = line)
                if (full > 0f) drawArc(color, -90f, 360f * full, false, corner, Size(side, side), style = line)
            }
            SkinProgressStyle.FILL -> {
                drawRect(rest)
                drawRect(color, size = Size(size.width * full, size.height))
            }
        }
    }
}

@Composable
private fun SkinVector(element: SkinElement, page: SkinPage, label: String?) {
    val block = element.block
    val box = block.viewBox
    // Path data is the skin's own text, so it is read off the main thread and may be nonsense.
    val path by produceState<Path?>(null, block.path) {
        value = withContext(Dispatchers.Default) { runCatching { PathParser().parsePathString(block.path).toPath() }.getOrNull() }
    }
    val color = element.color?.toColor() ?: if (page.isOn(element.action)) page.accent else page.foreground
    val brush = remember(block.gradient, block.angle, color) {
        skinGradient(block.gradient.map { it.toColor() }, block.angle) ?: SolidColor(color)
    }
    val sized = when {
        element.width != null && element.height != null -> Modifier.fillMaxSize()
        element.width == null && element.height == null && element.weight == null -> Modifier.size(24.dp)
        else -> Modifier.aspectRatio((box.width / box.height).coerceIn(0.05f, 20f))
    }
    Spacer(
        sized.spoken(label).drawWithCache {
            val fit = min(size.width / box.width, size.height / box.height)
            val placed = Path()
            path?.let { drawing ->
                placed.addPath(drawing)
                placed.transform(
                    Matrix().apply {
                        translate((size.width - box.width * fit) / 2, (size.height - box.height * fit) / 2)
                        scale(fit, fit)
                        translate(-box.x, -box.y)
                    },
                )
            }
            val style = if (block.stroke > 0f) Stroke(block.stroke.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round) else Fill
            onDrawBehind { drawPath(placed, brush, style = style) }
        },
    )
}
