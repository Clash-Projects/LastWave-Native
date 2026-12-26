package com.lastwave.app.ui.skin

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import com.lastwave.app.ui.skin.SkinDropdownMenu as DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.data.skin.SkinAlign
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.data.skin.SkinLimits
import com.lastwave.app.data.skin.SkinLoop
import com.lastwave.app.data.skin.SkinLoopType
import com.lastwave.app.data.skin.SkinPlayer
import com.lastwave.app.data.skin.SkinPlayerElement
import com.lastwave.app.data.skin.SkinSound
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import java.util.Date
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** A Now Playing page whose elements sit wherever the skin puts them. */
@Composable
internal fun SkinFreePage(page: SkinPage, elements: List<SkinElement>, modifier: Modifier) {
    val area = remember { SkinArea() }
    CompositionLocalProvider(LocalSkinArea provides area) {
        Box(modifier.measureSkinArea(area)) {
            elements.forEach { SkinLayeredElement(it, page) }
        }
    }
}

/** An element that lies over its neighbours, so it can fade in and out. */
@Composable
internal fun SkinLayeredElement(element: SkinElement, page: SkinPage, slot: Modifier? = null) {
    if (element.group == null && element.conditions.isEmpty()) {
        SkinElementView(element, page, slot)
    } else {
        AnimatedVisibility(
            visible = page.shows(element),
            enter = SkinTransitions.enter(page.skin.theme) ?: fadeIn(),
            exit = SkinTransitions.exit(page.skin.theme) ?: fadeOut(),
        ) { SkinElementView(element, page, slot) }
    }
}

/** [slot] is the place a container gives the element; null puts it where its x and y say. */
@Composable
internal fun SkinElementView(element: SkinElement, page: SkinPage, slot: Modifier? = null) {
    var menuOpen by remember { mutableStateOf(false) }
    val sounds = LocalSkinSounds.current
    val run: (() -> Unit)? = when {
        element.menu.isNotEmpty() -> { { menuOpen = true } }
        element.toggle != null -> { { page.toggle(element.toggle) } }
        element.go != null -> { { page.go(element.go) } }
        element.extra.command != null -> { { page.actions.command = element.extra.command } }
        element.action != null -> { { page.run(element.action) } }
        else -> null
    }
    val onTap = run?.let { tap -> { sounds?.play(SkinSound.TAP); tap() } }
    val label = element.action?.let { actionLabel(it, page) } ?: element.toggle ?: element.go?.let { page.goLabel(it) } ?: element.extra.command?.let { commandLabel(it) }
    Box(
        (slot?.sizeInContainer(element, element.pageWidth(page.spec), LocalSkinArea.current)
            ?: Modifier.placeOnPage(element, element.pageWidth(page.spec)))
            .skinLoop(element, page.active, rememberElementMotion(element, page) { page.state(it) })
            .then(if (onTap != null) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onTap) else Modifier),
        propagateMinConstraints = true,
    ) {
        when (element.type) {
            SkinPlayerElement.TEXT -> SkinText(element, page)
            SkinPlayerElement.IMAGE -> SkinPicture(element, page)
            SkinPlayerElement.BOX, SkinPlayerElement.ROW, SkinPlayerElement.COLUMN, SkinPlayerElement.STACK,
            SkinPlayerElement.SCROLL, SkinPlayerElement.VOLUME, SkinPlayerElement.PROGRESS, SkinPlayerElement.BUTTON,
            SkinPlayerElement.VECTOR,
            -> SkinBlockView(element, page, inside = slot != null, label)
            SkinPlayerElement.LYRICS -> SkinLyricsElement(element, page)
            SkinPlayerElement.QUEUE -> SkinQueueElement(element, page)
            SkinPlayerElement.SHADER -> SkinShaderElement(element, page)
            SkinPlayerElement.SURFACE -> SkinCodeSurface(element, page)
            SkinPlayerElement.BLUR -> SkinBlurBand(element, page)
            SkinPlayerElement.BOTTOMBAR -> SkinBottomBar(element, page)
            SkinPlayerElement.APP_LYRICS, SkinPlayerElement.APP_QUEUE -> SkinAppView(element, page)
            else -> SkinPlayerPart(element.type, page, artworkWidth = 1f)
        }
        if (element.menuLook != null) {
            if (menuOpen) SkinBubbleMenu(element.menuLook, element.menu, page) { menuOpen = false }
        } else if (element.menu.isNotEmpty()) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                element.menu.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.action?.let { actionLabel(it, page) } ?: item.toggle ?: item.go?.let { page.goLabel(it) }.orEmpty()) },
                        onClick = {
                            menuOpen = false
                            item.action?.let { page.run(it) }
                            item.toggle?.let { page.toggle(it) }
                            item.go?.let { page.go(it) }
                        },
                    )
                }
            }
        }
    }
}

/** The element's share of the page's width, or null to fit its content. */
internal fun SkinElement.pageWidth(player: SkinPlayer): Float? = width ?: when (type) {
    SkinPlayerElement.TEXT, SkinPlayerElement.IMAGE, SkinPlayerElement.BOX, SkinPlayerElement.SHADER, SkinPlayerElement.SPACER,
    SkinPlayerElement.ROW, SkinPlayerElement.COLUMN, SkinPlayerElement.STACK, SkinPlayerElement.SCROLL, SkinPlayerElement.BUTTON,
    SkinPlayerElement.VECTOR,
    -> null
    SkinPlayerElement.ARTWORK -> player.artwork.size
    SkinPlayerElement.BLUR -> 1f
    else -> 0.88f
}

/** The exact size a skin asks for, or up to [room] where it asks for none, either held within its [limits]. */
internal fun skinSize(w: Int?, h: Int?, limits: SkinLimits, density: Float, room: Constraints): Constraints {
    fun px(dp: Float?) = dp?.let { (it * density).roundToInt() }
    // The largest wins over a smallest above it, and an exact size may pass the room: skins draw past the edge on purpose.
    val lowW = px(limits.minWidth) ?: 0
    val lowH = px(limits.minHeight) ?: 0
    val highW = px(limits.maxWidth) ?: Constraints.Infinity
    val highH = px(limits.maxHeight) ?: Constraints.Infinity
    val width = w?.coerceAtLeast(lowW)?.coerceAtMost(highW)
    val height = h?.coerceAtLeast(lowH)?.coerceAtMost(highH)
    val maxW = width ?: minOf(room.maxWidth, highW)
    val maxH = height ?: minOf(room.maxHeight, highH)
    return Constraints(
        minWidth = width ?: maxOf(room.minWidth, lowW).coerceAtMost(maxW),
        maxWidth = maxW,
        minHeight = height ?: maxOf(room.minHeight, lowH).coerceAtMost(maxH),
        maxHeight = maxH,
    )
}

/** Sizes the element as a fraction of the page and centres it on its point; the skin's left is always left. */
internal fun Modifier.placeOnPage(element: SkinElement, width: Float?) = layout { measurable, page ->
    val w = width?.let { (page.maxWidth * it).roundToInt() }
    val h = element.height?.let { (page.maxHeight * it).roundToInt() }
    val placeable = measurable.measure(skinSize(w, h, element.limits, density, Constraints(maxWidth = page.maxWidth, maxHeight = page.maxHeight)))
    layout(page.maxWidth, page.maxHeight) {
        placeable.place(
            (page.maxWidth * element.x - placeable.width / 2f).roundToInt(),
            (page.maxHeight * element.y - placeable.height / 2f).roundToInt(),
        )
    }
}

/**
 * Runs 0 to 1 every [seconds] while [running]. Each round starts from where the last
 * pause left it, so pausing never snaps a disc back.
 */
@Composable
internal fun rememberSkinPhase(running: Boolean, seconds: Float): State<Float> {
    val phase = remember { Animatable(0f) }
    LaunchedEffect(running, seconds) {
        // With system animations off a round ends at once and this would spin for nothing.
        if (!running || currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        while (true) {
            val from = phase.value % 1f
            phase.snapTo(from)
            phase.animateTo(from + 1f, tween((seconds * 1000).toInt(), easing = LinearEasing))
        }
    }
    return phase.asState()
}

/** The element's fixed turn and fade, its loop and its [motion], all in one layer so nothing recomposes. */
@Composable
private fun Modifier.skinLoop(element: SkinElement, active: Boolean, motion: (GraphicsLayerScope.() -> Unit)?): Modifier {
    val loop = element.loop
    val phase = rememberSkinPhase(active && loop != null && loop.type != SkinLoopType.BEAT, loop?.seconds ?: 1f)
    val beat = LocalSkinBeat.current
    if (loop == null && motion == null && element.rotation == 0f && element.alpha == 1f) return this
    return graphicsLayer {
        rotationZ = element.rotation
        alpha = element.alpha
        transformOrigin = TransformOrigin(element.extra.originX, element.extra.originY)
        if (loop == null) {
            motion?.invoke(this)
            return@graphicsLayer
        }
        val wave = sin(phase.value * 2 * PI).toFloat() * loop.amount
        when (loop.type) {
            SkinLoopType.SPIN -> rotationZ += phase.value * 360f
            SkinLoopType.PULSE -> { scaleX = 1f + wave * 0.2f; scaleY = scaleX }
            SkinLoopType.FLOAT -> translationY = wave * 24.dp.toPx()
            SkinLoopType.SWAY -> rotationZ += wave * 20f
            SkinLoopType.BLINK -> if (active && phase.value % 1f >= 0.5f) alpha *= 1f - loop.amount
            SkinLoopType.BEAT -> { scaleX = 1f + (beat?.level ?: 0f) * loop.amount * BEAT_SWELL; scaleY = scaleX }
            SkinLoopType.SHAKE -> translationX = sin(phase.value * 12 * PI).toFloat() * loop.amount * 6.dp.toPx()
            SkinLoopType.DRIFT -> {
                translationX = wave * 24.dp.toPx()
                translationY = sin(phase.value * 4 * PI).toFloat() * loop.amount * 12.dp.toPx()
            }
            SkinLoopType.ZOOM -> { scaleX = 1f + (1f - cos(phase.value * 2 * PI).toFloat()) / 2 * loop.amount * 0.3f; scaleY = scaleX }
        }
        motion?.invoke(this)
    }
}

@Composable
private fun SkinPicture(element: SkinElement, page: SkinPage) {
    if (element.extra.source != null) return SkinQueuePicture(element, page)
    val path = element.activeImage?.takeIf { page.isOn(element.action) } ?: element.image
    val file = remember(page.skin, path) { page.skin.file(path) } ?: return
    AsyncImage(
        model = file,
        contentDescription = element.action?.let { actionLabel(it, page) },
        // With only a width, the height follows the picture.
        contentScale = if (element.height == null) ContentScale.FillWidth else ContentScale.Fit,
        modifier = Modifier.clip(RoundedCornerShape(element.corner.dp)),
    )
}

@Composable
private fun SkinText(element: SkinElement, page: SkinPage) {
    val color = element.color?.toColor() ?: if (page.isOn(element.action)) page.accent else page.foreground
    Text(
        text = skinText(element.text, page),
        color = color,
        fontSize = element.textSize.sp,
        lineHeight = (element.textSize * 1.25f).sp,
        fontWeight = if (element.bold) FontWeight.Bold else FontWeight.Normal,
        letterSpacing = element.extra.spacing.em,
        fontFamily = rememberSkinFont(page.skin, element.font) ?: MaterialTheme.typography.bodyLarge.fontFamily,
        textAlign = if (element.align == SkinAlign.START) TextAlign.Start else TextAlign.Center,
        overflow = TextOverflow.Ellipsis,
        maxLines = if (element.height == null) 1 else Int.MAX_VALUE,
        modifier = if (element.width != null) Modifier.fillMaxWidth() else Modifier,
    )
}

@Composable
private fun skinText(template: String, page: SkinPage): String {
    val track = page.track
    val state = page.state
    // Only text that shows a time follows the playhead, and only once a second.
    val seconds = if (listOf("{time}", "{left}", "{percent}").any { it in template }) {
        val progress = page.progressState.collectAsStateWithLifecycle()
        val second by remember(page.progressState) { derivedStateOf { progress.value.positionMs / 1000 } }
        second
    } else 0L
    val clock = if ("{clock}" in template) rememberClock(DateFormat::getTimeFormat) else ""
    val date = if ("{date}" in template) rememberClock(DateFormat::getMediumDateFormat) else ""
    val lyrics = rememberLyricTokens(template, page)
    val facts = rememberFactTokens(template, page)
    val duration = (track.durationMs?.takeIf { it > 0 } ?: state.durationMs) / 1000
    return fillSkinText(template) { token ->
        when (token) {
            "title" -> track.title
            "artist" -> track.artist
            "album" -> track.album.orEmpty()
            "source" -> state.sourceLabel
            "time" -> minutes(seconds)
            "left" -> minutes((duration - seconds).coerceAtLeast(0))
            "duration" -> minutes(duration)
            "index" -> "${state.currentIndex + 1}"
            "count" -> "${state.queue.size}"
            "codec" -> state.audioCodec.orEmpty()
            "clock" -> clock
            "date" -> date
            "percent" -> "${if (duration > 0) (seconds * 100 / duration).coerceIn(0, 100) else 0}"
            else -> lyrics[token] ?: stateToken(token, state, page::nextTrack) ?: page.queueToken(token) ?: facts[token]
                ?: page.code?.token(token)
        }
    }
}

@Composable
private fun rememberClock(format: (Context) -> java.text.DateFormat): String {
    val context = LocalContext.current
    val clock by produceState("") {
        val formatter = format(context)
        while (true) {
            value = formatter.format(Date())
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    return clock
}

private val Token = Regex("\\{([a-z][a-z0-9]*(?:\\.[a-z0-9_]+)?)\\}")

/** Replaces `{token}`s; one that [value] does not know stays as written. */
internal fun fillSkinText(template: String, value: (String) -> String?): String =
    Token.replace(template) { value(it.groupValues[1]) ?: it.value }

internal fun minutes(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)
