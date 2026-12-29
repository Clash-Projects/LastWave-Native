package com.lastwave.app.ui.sdui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.lastwave.app.data.sdui.SDUI_HOST
import com.lastwave.app.data.sdui.SduiAction
import com.lastwave.app.data.sdui.SduiColor
import com.lastwave.app.data.sdui.SduiContent
import com.lastwave.app.data.sdui.SduiEdges
import com.lastwave.app.data.sdui.SduiLook
import com.lastwave.app.data.sdui.SduiNode
import com.lastwave.app.data.sdui.SduiSize
import com.lastwave.app.data.sdui.SduiTextStyle
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import com.lastwave.app.ui.skin.LocalSkinOutline
import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.ui.theme.ThemedButton
import com.lastwave.app.ui.theme.ThemedFilledTonalButton
import com.lastwave.app.ui.theme.ThemedIcon
import com.lastwave.app.ui.theme.ThemedOutlinedButton
import com.lastwave.app.ui.theme.ThemedTextButton
import java.util.Locale
import kotlinx.coroutines.delay

/** What every element needs to know about the campaign it is part of. */
internal class SduiContext(
    val tablet: Boolean,
    val dark: Boolean,
    val language: String,
    /** The campaign shows for the first time: entrances play. */
    val play: Boolean,
    val now: () -> Long,
    val act: (SduiAction) -> Unit,
)

/** Where an element sits; decides its default size. */
private enum class Inside { COLUMN, ROW, SCROLL, BOX, CANVAS }

/** The width a canvas is designed for. */
private val ARTBOARD = 360.dp
private const val LOOP_ROUNDS = 3
private val EnterEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Draws a layout. */
@Composable
internal fun SduiLayout(root: SduiNode, context: SduiContext) {
    if (root.shows(context)) Element(root, context, Inside.COLUMN, bounded = false, card = true)
}

private fun SduiNode.shows(context: SduiContext) =
    (look.form == null || (look.form == "tablet") == context.tablet) &&
        (look.theme == null || (look.theme == "dark") == context.dark)

@Composable
private fun SduiColor?.or(context: SduiContext, default: Color): Color =
    this?.resolve(MaterialTheme.colorScheme, context.dark) ?: default

/**
 * One element with its margin, size, look and padding, in that order.
 * [bounded] is false while the parent grows with its content, where a share of the height means nothing.
 */
@Composable
private fun Element(
    node: SduiNode,
    context: SduiContext,
    inside: Inside,
    bounded: Boolean,
    place: Modifier = Modifier,
    /** The campaign itself, which lies on the page like the app's own cards. */
    card: Boolean = false,
) {
    val look = node.look
    val content = node.content
    val scheme = MaterialTheme.colorScheme
    val shape = look.radius?.let { SkinCornerShape(it.dp) } ?: RectangleShape
    val background = remember(look.background, scheme, context.dark) { look.background?.brush(scheme, context.dark) }
    val on = look.background?.colors?.singleOrNull()?.on(scheme) ?: LocalContentColor.current
    val label = look.label?.get(context.language)?.takeIf { it.isNotBlank() }

    var modifier = place.inset(look.margin).sized(look, content, inside).motion(look, context)
    if (look.radius != null) modifier = modifier.clip(shape)
    if (background != null) modifier = modifier.background(background, shape)
    look.border?.let { modifier = modifier.border(it.width.dp, it.color.or(context, scheme.outlineVariant), shape) }
    // An outline skin draws cards as lines and gives their fills the page's own color, which would hide them.
    val outline = LocalSkinOutline.current
    if (outline != null && look.border == null && background != null &&
        (card || look.background?.colors?.singleOrNull()?.resolve(scheme, context.dark) == scheme.surface)
    ) {
        modifier = modifier.border(outline, shape)
    }
    // Images and icons announce their own label; a button has its text.
    if (label != null && content !is SduiContent.Image && content !is SduiContent.Icon) {
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = label }
    }
    val action = look.action
    if (action != null && content !is SduiContent.Button && content !is SduiContent.Html) {
        modifier = modifier.clickable(role = Role.Button) { context.act(action) }
    }
    modifier = modifier.inset(look.padding)

    val inner = when (look.height) {
        is SduiSize.Fixed -> true
        SduiSize.Fill -> bounded
        else -> look.aspect != null || look.h != null
    }
    CompositionLocalProvider(LocalContentColor provides on) {
        when (content) {
            is SduiContent.Stack -> Stack(content, context, inner, modifier)
            is SduiContent.Layers -> Box(modifier) {
                content.children.forEach {
                    if (it.shows(context)) Element(it, context, Inside.BOX, inner, Modifier.align(it.look.position.toAlignment()))
                }
            }
            is SduiContent.Canvas -> Canvas(content, context, modifier)
            is SduiContent.Text -> Text(
                text = content.text.get(context.language).let { if (content.rich) richText(it) else AnnotatedString(it) },
                modifier = modifier,
                style = content.style.resolve(context).copy(
                    fontStyle = if (content.italic) FontStyle.Italic else null,
                    textDecoration = if (content.underline) TextDecoration.Underline else null,
                ),
                maxLines = content.maxLines,
                overflow = TextOverflow.Ellipsis,
            )
            is SduiContent.Countdown -> Countdown(content, context, modifier)
            is SduiContent.Image -> Image(content, context, label, modifier)
            is SduiContent.Icon -> sduiIcon(content.name)?.let {
                val size = if (inside == Inside.CANVAS) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.size(content.size.dp)
                Box(modifier) { ThemedIcon(it, label, size, content.color.or(context, on)) }
            } ?: Spacer(modifier)
            is SduiContent.Button -> Button(content, action, context, modifier)
            is SduiContent.Spacer -> Spacer(if (content.size == null) modifier else modifier.size(content.size.dp))
            is SduiContent.Divider -> Spacer(modifier.fillMaxHeight().background(content.color.or(context, scheme.outlineVariant)))
            is SduiContent.Progress -> Box(modifier.clip(CircleShape).background(content.track.or(context, scheme.surfaceContainerHighest))) {
                Box(Modifier.fillMaxWidth(content.value).fillMaxHeight().background(content.color.or(context, scheme.primary), CircleShape))
            }
            is SduiContent.Carousel -> Carousel(content, context, modifier)
            is SduiContent.Html -> SduiHtml(content, action, context, modifier) {
                content.fallback?.takeIf { it.shows(context) }?.let { Element(it, context, Inside.COLUMN, bounded = true) }
            }
        }
    }
}

private fun Modifier.inset(edges: SduiEdges?) =
    if (edges == null) this else padding(edges.start.dp, edges.top.dp, edges.end.dp, edges.bottom.dp)

/** Whether an element takes the full width when the payload does not say. */
private fun fills(content: SduiContent) = when (content) {
    is SduiContent.Text -> content.style.align != "start"
    is SduiContent.Countdown -> content.style.align != "start"
    is SduiContent.Button, is SduiContent.Icon, is SduiContent.Spacer -> false
    else -> true
}

private fun Modifier.sized(look: SduiLook, content: SduiContent, inside: Inside): Modifier {
    // The canvas already gave its children an exact width.
    if (inside == Inside.CANVAS) return if (look.h == null && look.aspect != null) aspectRatio(look.aspect) else this
    var m = this
    val alignedText = content is SduiContent.Text || content is SduiContent.Countdown
    val width = look.width
        ?: if (fills(content) && (inside == Inside.COLUMN || (inside == Inside.BOX && !alignedText))) SduiSize.Fill else SduiSize.Wrap
    // A scrolling row offers endless width, which nothing here may accept.
    val limit = look.maxWidth ?: if (inside == Inside.SCROLL) ARTBOARD.value else null
    if (limit != null) m = m.widthIn(max = limit.dp)
    when (width) {
        is SduiSize.Fixed -> m = m.width(width.dp.dp)
        SduiSize.Fill -> if (inside == Inside.COLUMN || inside == Inside.BOX) m = m.fillMaxWidth()
        SduiSize.Wrap -> Unit
    }
    val height = look.height
    return when {
        height is SduiSize.Fixed -> m.height(height.dp.dp)
        height == SduiSize.Fill -> m.fillMaxHeight()
        look.aspect != null -> m.aspectRatio(look.aspect)
        content is SduiContent.Divider -> m.height(content.thickness.dp)
        content is SduiContent.Progress -> m.height(8.dp)
        else -> m
    }
}

@Composable
private fun Modifier.motion(look: SduiLook, context: SduiContext): Modifier {
    val enter = look.enter
    val loop = look.loop
    if (enter == null && loop == null && look.opacity == 1f && look.rotate == 0f) return this
    val entered = remember { Animatable(if (enter != null && context.play) 0f else 1f) }
    // Waits for the tab to be on screen, or nobody would see it.
    if (enter != null && LocalAmbientAnimationsActive.current) LaunchedEffect(Unit) {
        entered.animateTo(1f, tween(enter.duration, enter.delay, EnterEasing))
    }
    val spin = loop?.type == "spin"
    val phase = remember { Animatable(0f) }
    // Draws the eye when the campaign first shows, then rests: an endless one redraws every frame.
    val rounds = remember { intArrayOf(if (context.play) LOOP_ROUNDS else 0) }
    if (loop != null && LocalAmbientAnimationsActive.current) LaunchedEffect(loop) {
        while (rounds[0] > 0) {
            phase.snapTo(0f)
            if (spin) phase.animateTo(1f, tween(loop.duration, easing = LinearEasing))
            else for (target in listOf(1f, 0f)) phase.animateTo(target, tween(loop.duration / 2, easing = FastOutSlowInEasing))
            // Counted once complete, so an interrupted round replays instead of freezing halfway.
            rounds[0]--
        }
    }
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    return graphicsLayer {
        val left = 1f - entered.value
        val p = phase.value
        alpha = look.opacity * (1f - left) * if (loop?.type == "blink") 1f - 0.65f * p else 1f
        rotationZ = look.rotate + if (spin) 360f * p else 0f
        val scale = (if (enter?.type == "scale") 1f - 0.15f * left else 1f) * if (loop?.type == "pulse") 1f + 0.06f * p else 1f
        scaleX = scale
        scaleY = scale
        val travel = 24.dp.toPx() * left
        when (enter?.type) {
            "slideUp" -> translationY = travel
            "slideDown" -> translationY = -travel
            "slideStart" -> translationX = -travel * forward
            "slideEnd" -> translationX = travel * forward
        }
        if (loop?.type == "float") translationY -= 6.dp.toPx() * p
    }
}

@Composable
private fun Stack(stack: SduiContent.Stack, context: SduiContext, bounded: Boolean, modifier: Modifier) {
    val children = stack.children.filter { it.shows(context) }
    if (!stack.row) {
        Column(modifier, verticalArrangement(stack), stack.items.toHorizontal()) {
            children.forEach { child ->
                val weight = child.look.weight?.takeIf { bounded }
                Element(
                    child, context, Inside.COLUMN, bounded = weight != null || (bounded && child.look.height == SduiSize.Fill),
                    place = Modifier.align((child.look.align ?: stack.items).toHorizontal())
                        .then(if (weight != null) Modifier.weight(weight) else Modifier),
                )
            }
        }
        return
    }
    val inside = if (stack.scroll) Inside.SCROLL else Inside.ROW
    val shares = children.any { it.look.weight != null || it.look.width == SduiSize.Fill }
    Row(
        if (stack.scroll) modifier.horizontalScroll(rememberScrollState()) else modifier,
        horizontalArrangement(stack),
        stack.items.toVertical(),
    ) {
        children.forEachIndexed { i, child ->
            val weight = child.look.weight ?: if (child.look.width == SduiSize.Fill) 1f else null
            // A row measures left to right: without this a long text would leave nothing for what follows it.
            val yields = !shares && i < children.lastIndex && child.look.width == null && when (child.content) {
                is SduiContent.Text, is SduiContent.Countdown, is SduiContent.Stack -> true
                else -> false
            }
            Element(
                child, context, inside, bounded = bounded && child.look.height == SduiSize.Fill,
                place = Modifier.align((child.look.align ?: stack.items).toVertical()).then(
                    when {
                        stack.scroll -> Modifier
                        weight != null -> Modifier.weight(weight)
                        yields -> Modifier.weight(1f, fill = false)
                        else -> Modifier
                    },
                ),
            )
        }
    }
}

private fun verticalArrangement(s: SduiContent.Stack): Arrangement.Vertical = when (s.justify) {
    "between" -> Arrangement.SpaceBetween
    "around" -> Arrangement.SpaceAround
    "evenly" -> Arrangement.SpaceEvenly
    else -> Arrangement.spacedBy(s.gap.dp, s.justify.toVertical())
}

private fun horizontalArrangement(s: SduiContent.Stack): Arrangement.Horizontal = when (s.justify) {
    "between" -> Arrangement.SpaceBetween
    "around" -> Arrangement.SpaceAround
    "evenly" -> Arrangement.SpaceEvenly
    else -> Arrangement.spacedBy(s.gap.dp, s.justify.toHorizontal())
}

private fun String?.toHorizontal() = when (this) {
    "center" -> Alignment.CenterHorizontally
    "end" -> Alignment.End
    else -> Alignment.Start
}

private fun String?.toVertical() = when (this) {
    "center" -> Alignment.CenterVertically
    "end" -> Alignment.Bottom
    else -> Alignment.Top
}

private fun String?.toAlignment() = when (this) {
    "topCenter" -> Alignment.TopCenter
    "topEnd" -> Alignment.TopEnd
    "centerStart" -> Alignment.CenterStart
    "center" -> Alignment.Center
    "centerEnd" -> Alignment.CenterEnd
    "bottomStart" -> Alignment.BottomStart
    "bottomCenter" -> Alignment.BottomCenter
    "bottomEnd" -> Alignment.BottomEnd
    else -> Alignment.TopStart
}

/** An artboard: everything inside is laid out as if it were 360 dp wide, then drawn at the real size. */
@Composable
private fun Canvas(canvas: SduiContent.Canvas, context: SduiContext, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val scale = if (constraints.hasBoundedWidth) maxWidth / ARTBOARD else 1f
        if (scale <= 0f) return@BoxWithConstraints
        val density = LocalDensity.current.density * scale
        // Font size is part of the picture here; the system's own scale would push words over each other.
        CompositionLocalProvider(LocalDensity provides remember(density) { Density(density, 1f) }) {
            val children = canvas.children.filter { it.shows(context) }
            Layout(
                content = {
                    children.forEach { child ->
                        Box(propagateMinConstraints = true) { Element(child, context, Inside.CANVAS, bounded = child.look.h != null) }
                    }
                },
            ) { measurables, limits ->
                val width = if (limits.hasBoundedWidth) limits.maxWidth else ARTBOARD.roundToPx()
                val height = if (limits.hasBoundedHeight) limits.maxHeight else width
                val placeables = measurables.mapIndexed { i, measurable ->
                    val look = children[i].look
                    val w = (width * look.w / 100f).toInt().coerceAtLeast(1)
                    val h = look.h?.let { (height * it / 100f).toInt().coerceAtLeast(1) }
                    measurable.measure(Constraints(w, w, h ?: 0, h ?: Constraints.Infinity))
                }
                layout(width, height) {
                    placeables.forEachIndexed { i, p ->
                        val look = children[i].look
                        p.place((width * look.x / 100f).toInt(), (height * look.y / 100f).toInt())
                    }
                }
            }
        }
    }
}

@Composable
private fun SduiTextStyle.resolve(context: SduiContext): TextStyle {
    val base = MaterialTheme.typography.sdui(style) ?: MaterialTheme.typography.bodyMedium
    val fontSize = size?.sp ?: base.fontSize
    return base.copy(
        color = color.or(context, LocalContentColor.current),
        fontSize = fontSize,
        fontWeight = weight?.let(::FontWeight) ?: base.fontWeight,
        lineHeight = when {
            lineHeight != null -> fontSize * lineHeight
            size != null && base.fontSize.isSpecified && base.lineHeight.isSpecified -> base.lineHeight * (size / base.fontSize.value)
            else -> base.lineHeight
        },
        letterSpacing = letterSpacing?.sp ?: base.letterSpacing,
        textAlign = when (align) {
            "center" -> TextAlign.Center
            "end" -> TextAlign.End
            else -> TextAlign.Start
        },
    )
}

private val MARKS = Regex("\\*\\*([^*]+)\\*\\*|\\*([^*]+)\\*")

internal fun richText(text: String): AnnotatedString = buildAnnotatedString {
    var from = 0
    for (match in MARKS.findAll(text)) {
        append(text.substring(from, match.range.first))
        val bold = match.groups[1]?.value
        if (bold != null) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
        else withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(match.groups[2]?.value.orEmpty()) }
        from = match.range.last + 1
    }
    append(text.substring(from))
}

internal fun remaining(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val days = if (s >= 86_400) "${s / 86_400}d " else ""
    return days + String.format(Locale.ROOT, "%02dh %02dm %02ds", s / 3600 % 24, s / 60 % 60, s % 60)
}

@Composable
private fun Countdown(countdown: SduiContent.Countdown, context: SduiContext, modifier: Modifier) {
    var left by remember(countdown.to) { mutableLongStateOf(countdown.to - context.now()) }
    if (LocalAmbientAnimationsActive.current) LaunchedEffect(countdown.to) {
        while (true) {
            left = countdown.to - context.now()
            if (left <= 0) break
            delay(left % 1000 + 1)
        }
    }
    Text(
        text = if (left > 0) remaining(left) else countdown.done?.get(context.language).orEmpty(),
        modifier = modifier,
        // Digits of equal width, or the text would tremble every second.
        style = countdown.style.resolve(context).copy(fontFeatureSettings = "tnum"),
    )
}

@Composable
private fun Image(image: SduiContent.Image, context: SduiContext, label: String?, modifier: Modifier) {
    val source = SDUI_HOST + (image.darkSrc?.takeIf { context.dark } ?: image.src)
    val android = LocalContext.current
    AsyncImage(
        model = remember(source) {
            ImageRequest.Builder(android).data(source).crossfade(true).apply {
                when {
                    source.endsWith(".svg") -> decoderFactory(SvgDecoder.Factory())
                    source.endsWith(".gif") || source.endsWith(".webp") -> decoderFactory(
                        if (Build.VERSION.SDK_INT >= 28) ImageDecoderDecoder.Factory() else GifDecoder.Factory(),
                    )
                }
            }.build()
        },
        contentDescription = label,
        modifier = modifier,
        contentScale = when (image.fit) {
            "contain" -> ContentScale.Fit
            "fill" -> ContentScale.FillBounds
            else -> ContentScale.Crop
        },
        colorFilter = image.tint?.resolve(MaterialTheme.colorScheme, context.dark)?.let { ColorFilter.tint(it) },
    )
}

@Composable
private fun Button(button: SduiContent.Button, action: SduiAction?, context: SduiContext, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val onClick = { if (action != null) context.act(action) }
    val filled = button.variant == "filled" || button.variant == "tonal"
    val custom = button.color?.resolve(scheme, context.dark)
    val ink = button.textColor?.resolve(scheme, context.dark)
        ?: if (filled && custom != null) button.color.on(scheme) ?: scheme.onSurface else custom
    val content: @Composable () -> Unit = {
        button.icon?.let(::sduiIcon)?.let {
            ThemedIcon(it, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(button.text.get(context.language), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val padding = PaddingValues(start = if (button.icon != null) 16.dp else 24.dp, end = 24.dp)
    when (button.variant) {
        "tonal" -> ThemedFilledTonalButton(
            onClick, modifier, contentPadding = padding,
            colors = ButtonDefaults.filledTonalButtonColors(custom ?: scheme.secondaryContainer, ink ?: scheme.onSecondaryContainer),
        ) { content() }
        "outlined" -> ThemedOutlinedButton(
            onClick, modifier, contentPadding = padding,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = ink ?: scheme.primary),
        ) { content() }
        "text" -> ThemedTextButton(
            onClick, modifier,
            colors = ButtonDefaults.textButtonColors(contentColor = ink ?: scheme.primary),
        ) { content() }
        else -> ThemedButton(
            onClick, modifier, contentPadding = padding,
            colors = ButtonDefaults.buttonColors(custom ?: scheme.primary, ink ?: scheme.onPrimary),
        ) { content() }
    }
}

@Composable
private fun Carousel(carousel: SduiContent.Carousel, context: SduiContext, modifier: Modifier) {
    val pages = carousel.pages.filter { it.shows(context) }
    if (pages.isEmpty()) return Spacer(modifier)
    val pager = rememberPagerState { pages.size }
    if (carousel.autoplay > 0 && pages.size > 1 && LocalAmbientAnimationsActive.current) {
        // Starts over after every swipe, so a page the user picked stays its full time.
        val dragged by pager.interactionSource.collectIsDraggedAsState()
        LaunchedEffect(pager.settledPage, dragged) {
            if (dragged) return@LaunchedEffect
            delay(carousel.autoplay)
            pager.animateScrollToPage((pager.settledPage + 1) % pages.size)
        }
    }
    Box(modifier) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            Box(Modifier.fillMaxSize()) {
                val node = pages[page]
                Element(node, context, Inside.BOX, bounded = true, place = Modifier.align(node.look.position.toAlignment()))
            }
        }
        if (carousel.dots && pages.size > 1) {
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                repeat(pages.size) { i ->
                    val color = if (i == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                    Box(Modifier.size(6.dp).background(color, CircleShape))
                }
            }
        }
    }
}
