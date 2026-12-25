package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Black, white and glass. The accent colour is left for what is playing, how far it is, and what is switched on. */
@Composable
internal fun tvColors(theme: ColorScheme): ColorScheme = remember(theme) {
    val dark = theme.background.luminance() < 0.5f
    val ink = if (dark) Color.White else Color.Black
    val base = when {
        theme.background == Color.Black -> Color.Black
        dark -> Color(0xFF0A0A0C)
        else -> Color(0xFFF5F5F7)
    }
    fun glass(strength: Float) = ink.copy(alpha = strength)
    fun solid(strength: Float) = glass(strength).compositeOver(base)
    theme.copy(
        background = base, onBackground = solid(0.95f),
        surface = base, onSurface = solid(0.95f), onSurfaceVariant = solid(0.68f),
        surfaceContainerLowest = base,
        surfaceContainerLow = glass(0.05f),
        // Panels and dialogs lie over a page, so theirs is solid.
        surfaceContainer = solid(0.07f),
        surfaceContainerHigh = glass(0.09f),
        surfaceContainerHighest = glass(0.17f),
        primaryContainer = glass(0.24f), onPrimaryContainer = solid(0.98f),
        // The empty part of a progress bar.
        secondaryContainer = glass(0.17f), onSecondaryContainer = solid(0.95f),
        outline = glass(0.32f), outlineVariant = glass(0.16f),
        inverseSurface = solid(0.92f), inverseOnSurface = base,
    )
}

/** A text field that opens the keyboard only on OK, so moving past it never covers the screen. */
@Composable
internal fun TvTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    icon: ImageVector? = null,
    secret: Boolean = false,
    number: Boolean = false,
    error: Boolean = false,
    action: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    val button = remember { FocusRequester() }
    val field = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    val style = MaterialTheme.typography.bodyLarge
    val inset = PaddingValues(start = if (icon == null) 22.dp else 54.dp, end = 22.dp)
    fun finish() {
        button.requestFocus()
        editing = false
    }
    Box(modifier.height(56.dp), contentAlignment = Alignment.CenterStart) {
        TvAction(
            "field:$label", { editing = true },
            Modifier.fillMaxSize().focusRequester(button).semantics {
                contentDescription = label
                if (value.isNotEmpty() && !secret) stateDescription = value
            },
            shape = shape, focusScale = 1.015f,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.padding(start = 18.dp).size(24.dp))
                if (!editing) Column(Modifier.padding(inset)) {
                    if (value.isNotEmpty()) Text(
                        label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (error) colors.error else LocalContentColor.current.copy(alpha = 0.7f),
                    )
                    Text(
                        when { value.isEmpty() -> label; secret -> "•".repeat(value.length.coerceAtMost(24)); else -> value },
                        style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (editing) {
            BackHandler(onBack = ::finish)
            var text by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
            var entered by remember { mutableStateOf(false) }
            BasicTextField(
                text, { if (it.text != text.text) onChange(it.text); text = it },
                Modifier.fillMaxSize().focusRequester(field)
                    .onFocusChanged { if (it.isFocused) entered = true else if (entered) editing = false }
                    .border(2.dp, if (error) colors.error else colors.onSurface, shape),
                textStyle = style.copy(color = colors.onSurface), singleLine = true, cursorBrush = SolidColor(colors.primary),
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = when { secret -> KeyboardType.Password; number -> KeyboardType.Number; else -> KeyboardType.Text },
                    imeAction = action,
                ),
                keyboardActions = KeyboardActions(onAny = { finish(); onDone() }),
            ) { input ->
                Column(Modifier.fillMaxSize().padding(inset), verticalArrangement = Arrangement.Center) {
                    if (text.text.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box {
                        if (text.text.isEmpty()) Text(label, style = style, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        input()
                    }
                }
            }
            LaunchedEffect(Unit) { field.requestFocus() }
        }
    }
}

/** A bar moved by a tap or a sideways drag. [onSlide] gets the finger's place, 0 at the start and 1 at the end; [onDone] its lifting. */
@Composable
internal fun Modifier.tvTouchSlide(onDone: () -> Unit, onSlide: (Float) -> Unit): Modifier {
    val slide by rememberUpdatedState(onSlide)
    val done by rememberUpdatedState(onDone)
    return pointerInput(Unit) {
        detectTapGestures { slide((it.x / size.width).coerceIn(0f, 1f)); done() }
    }.pointerInput(Unit) {
        detectHorizontalDragGestures(onDragEnd = { done() }, onDragCancel = { done() }) { change, _ ->
            change.consume()
            slide((change.position.x / size.width).coerceIn(0f, 1f))
        }
    }
}

/** A number changed in place with left and right, or by a finger, whose lifting calls [onDone].
 *  Up and down leave it. A range through zero fills from its zero. */
@Composable
internal fun TvSliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    label: String,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
    onChange: (Float) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    var focused by remember { mutableStateOf(false) }
    val at = tvSliderAt(value, range)
    val zero = tvSliderAt(0f, range)
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).clip(shape)
            .background(if (focused) colors.surfaceContainerHighest else colors.surfaceContainerLow)
            .border(2.dp, if (focused) colors.onSurface else Color.Transparent, shape)
            .tvFocusMemory(title, focused) { focused = it }
            .onPreviewKeyEvent { event ->
                val change = when (event.key) {
                    Key.DirectionLeft -> -step
                    Key.DirectionRight -> step
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) {
                    val next = tvSliderStep(value, change, range)
                    if (next != value) onChange(next)
                }
                true
            }
            .focusable()
            .semantics(mergeDescendants = true) { progressBarRangeInfo = ProgressBarRangeInfo(value, range) }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(title, Modifier.weight(0.45f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.weight(0.55f).tvTouchSlide(onDone) {
            val next = tvSliderTouched(it, range, step)
            if (next != value) onChange(next)
        }.padding(vertical = 19.dp).height(6.dp).drawBehind {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(colors.outlineVariant, cornerRadius = round)
            drawRoundRect(
                if (focused) colors.primary else colors.onSurfaceVariant, Offset(size.width * minOf(at, zero), 0f),
                Size(size.width * abs(at - zero), size.height), round,
            )
            drawCircle(if (focused) colors.onSurface else colors.onSurfaceVariant, (if (focused) 8.dp else 5.dp).toPx(), Offset(size.width * at, size.height / 2))
        })
        Text(label, Modifier.widthIn(min = 72.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Where [value] lies on the slider: 0 at its start, 1 at its end. */
internal fun tvSliderAt(value: Float, range: ClosedFloatingPointRange<Float>): Float =
    ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)

/** The next value on the slider's steps, inside its [range]. */
internal fun tvSliderStep(value: Float, change: Float, range: ClosedFloatingPointRange<Float>): Float =
    (Math.round((value + change) / change) * change + 0f).coerceIn(range)

/** The slider's step nearest to a finger [at] this part of it. */
internal fun tvSliderTouched(at: Float, range: ClosedFloatingPointRange<Float>, step: Float): Float =
    (Math.round((range.start + at * (range.endInclusive - range.start)) / step) * step).coerceIn(range)

internal enum class TvLoadingShape { ROWS, SHELVES, CARDS, DETAIL, LINE }

/** Grey shapes where the content will be. They hold the focus, so the remote still works while a page loads. */
@Composable
internal fun TvLoading(label: String, shape: TvLoadingShape = TvLoadingShape.ROWS, modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "tvLoading")
        .animateFloat(0.45f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "tvLoading")
    Column(
        modifier.fillMaxWidth().semantics { contentDescription = label }
            // A line comes after songs that are there already. Holding the focus, it would lose it for them when it goes.
            .then(if (shape == TvLoadingShape.LINE) Modifier else Modifier.focusable())
            // The shapes never overlap, so each can fade by itself without a second full-size picture.
            .graphicsLayer { alpha = pulse.value; compositingStrategy = CompositingStrategy.ModulateAlpha },
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (shape) {
            TvLoadingShape.LINE -> TvLoadingRows(1)
            TvLoadingShape.ROWS -> TvLoadingRows(6)
            TvLoadingShape.SHELVES -> repeat(2) {
                Column {
                    Box(Modifier.height(48.dp), contentAlignment = Alignment.CenterStart) { TvLoadingBlock(180.dp, 22.dp) }
                    TvLoadingCards()
                    Spacer(Modifier.height(6.dp))
                }
            }
            TvLoadingShape.CARDS -> repeat(2) { TvLoadingCards() }
            // The same places as in TvDetailLayout.
            TvLoadingShape.DETAIL -> Row(horizontalArrangement = Arrangement.spacedBy(68.dp)) {
                Column(Modifier.width(264.dp)) {
                    TvLoadingBlock(200.dp, 200.dp, 16.dp)
                    Spacer(Modifier.height(18.dp))
                    TvLoadingBlock(180.dp, 22.dp)
                    Spacer(Modifier.height(9.dp))
                    TvLoadingBlock(130.dp, 14.dp)
                    Spacer(Modifier.height(17.dp))
                    TvLoadingBlock(264.dp, 48.dp, 24.dp)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { repeat(3) { TvLoadingBlock(44.dp, 44.dp, 22.dp) } }
                }
                TvLoadingRows(7, top = 1.dp)
            }
        }
    }
}

/** As high and as far apart as [TvTrackRow]. */
@Composable
private fun TvLoadingRows(count: Int, top: Dp = 8.dp) = Column(Modifier.padding(start = 8.dp, end = 8.dp, top = top, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
    repeat(count) { index ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TvLoadingBlock(48.dp, 48.dp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TvLoadingBlock((190 + index % 3 * 34).dp, 14.dp)
                TvLoadingBlock((120 + index % 2 * 30).dp, 11.dp)
            }
        }
    }
}

/** As high and as far apart as [TvCard]. */
@Composable
private fun TvLoadingCards() = Row(Modifier.height(206.dp).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
    repeat(5) {
        Column {
            TvLoadingBlock(144.dp, 144.dp, 12.dp)
            Spacer(Modifier.height(13.dp))
            TvLoadingBlock(110.dp, 14.dp)
            Spacer(Modifier.height(11.dp))
            TvLoadingBlock(76.dp, 11.dp)
        }
    }
}

@Composable
private fun TvLoadingBlock(width: Dp, height: Dp, corner: Dp = 8.dp) =
    Box(Modifier.size(width, height).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(corner)))
