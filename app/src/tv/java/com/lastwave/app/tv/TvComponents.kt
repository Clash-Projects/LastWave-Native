package com.lastwave.app.tv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import android.app.ActivityManager
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.LocalArtworkViewModel
import com.lastwave.app.ui.player.BlurTransformation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class TvFocusMemory {
    var lastFocused by mutableStateOf<String?>(null)
}

internal val LocalTvFocusMemory = staticCompositionLocalOf { TvFocusMemory() }

/** What a page and the side menu need to know about each other. */
internal class TvMenuState {
    var focused by mutableStateOf(false)
    var reached by mutableStateOf(false)

    /** The viewer is in the menu, so a loading page must not take the focus back. */
    val inUse: Boolean get() = focused && reached

    /** A page the menu itself opens. Back there goes to the menu; elsewhere it goes to the page before. */
    var onMenuPage by mutableStateOf(false)

    /** The newest page. One that is still fading out no longer asks for the focus. */
    var page: Any? = null

    val selected = FocusRequester()

    fun open() {
        reached = true
        selected.requestFocus()
    }
}

internal val LocalTvMenu = staticCompositionLocalOf { TvMenuState() }

/** The song in the player, so lists can mark it. */
internal val LocalTvPlaying = compositionLocalOf<PlayableTrack?> { null }

/** Text sizes for reading from the sofa. */
@Composable
internal fun tvTypography(): Typography {
    val type = MaterialTheme.typography
    return remember(type) {
        type.copy(
            bodyLarge = type.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
            bodyMedium = type.bodyMedium.copy(fontSize = 17.sp, lineHeight = 24.sp),
            bodySmall = type.bodySmall.copy(fontSize = 15.sp, lineHeight = 20.sp),
            titleMedium = type.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp),
            titleLarge = type.titleLarge.copy(fontSize = 23.sp, lineHeight = 30.sp),
            labelLarge = type.labelLarge.copy(fontSize = 17.sp, lineHeight = 22.sp),
            labelSmall = type.labelSmall.copy(fontSize = 14.sp, lineHeight = 18.sp),
        )
    }
}

/** Each destination owns its saved focus identity, independently of the navigation rail.
 *  Pages keep clear of the side menu and the TV's edges unless they are [fullScreen]. */
@Composable
internal fun TvFocusScope(fullScreen: Boolean = false, content: @Composable () -> Unit) {
    var lastFocused by rememberSaveable { mutableStateOf<String?>(null) }
    val memory = remember { TvFocusMemory().apply { this.lastFocused = lastFocused } }
    val fallback = remember { FocusRequester() }
    val menu = LocalTvMenu.current
    val context = LocalContext.current
    val page = remember { Any() }
    var hasFocus by remember { mutableStateOf(false) }
    // Declared before the page, so a page's own Back handling comes first.
    BackHandler(menu.onMenuPage || menu.inUse) {
        when {
            !menu.inUse -> menu.open()
            // The music keeps playing, as it does with the Home key.
            menu.onMenuPage -> context.findActivity()?.moveTaskToBack(true)
            else -> menu.reached = false
        }
    }
    LaunchedEffect(memory.lastFocused) { lastFocused = memory.lastFocused }
    LaunchedEffect(Unit) { menu.page = page }
    LaunchedEffect(hasFocus, menu.inUse) {
        withFrameNanos { }
        // A page that is still loading has nothing to focus yet, and a row that reloads can lose it.
        var tries = 0
        while (!hasFocus && !menu.inUse && menu.page === page) {
            fallback.requestFocus()
            // Usually only the first layout is missing, so the next frames come first.
            if (tries++ < 10) withFrameNanos { } else delay(150)
        }
    }
    CompositionLocalProvider(LocalTvFocusMemory provides memory) {
        Box(Modifier.fillMaxSize().focusRequester(fallback).onFocusChanged { hasFocus = it.hasFocus }.focusRestorer().focusGroup()
            .then(if (fullScreen) Modifier else Modifier.tvPage())) { content() }
    }
}

private tailrec fun Context.findActivity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.findActivity()

/** The one focusable surface every TV control is built from. Holding OK, or Menu, calls [onHold]. */
@Composable
internal fun TvAction(
    identity: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHold: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(16.dp),
    focusScale: Float = 1.05f,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    focusedColor: Color = MaterialTheme.colorScheme.onSurface,
    focusedContentColor: Color = MaterialTheme.colorScheme.surface,
    focusedBorder: Color? = null,
    content: @Composable (focused: Boolean) -> Unit,
) {
    val memory = LocalTvFocusMemory.current
    val inDialog = LocalView.current.parent is DialogWindowProvider
    val slot = currentCompositeKeyHash
    val focusIdentity = "$slot:$identity"
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    // Read only while drawing, so a moving focus does not rebuild the buttons on every frame.
    val lift = animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "tvFocus")
    val menu = LocalTvMenu.current
    LaunchedEffect(focusIdentity) {
        if (!inDialog && !menu.inUse) {
            if (focused) memory.lastFocused = focusIdentity
            else if (memory.lastFocused == focusIdentity) requester.requestFocus()
        }
    }
    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = 1f + (focusScale - 1f) * lift.value
                scaleY = scaleX
                // A soft glow. Only under a solid fill: it would show through a see-through one.
                if (focusedColor.alpha == 1f) {
                    shadowElevation = 16.dp.toPx() * lift.value
                    this.shape = shape
                    ambientShadowColor = focusedColor
                    spotShadowColor = focusedColor
                }
            }
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) pressed = false
                if (it.isFocused && !inDialog) memory.lastFocused = focusIdentity
            }
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.Menu -> if (onHold == null) false else {
                        if (event.type == KeyEventType.KeyUp) onHold()
                        true
                    }
                    // The OK press that opened a panel is still held when the panel takes the focus.
                    // Without this its release would also press the panel's first button.
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> when {
                        event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 -> { pressed = true; false }
                        event.type == KeyEventType.KeyUp -> (!pressed).also { pressed = false }
                        else -> !pressed
                    }
                    else -> false
                }
            }
            .clip(shape)
            .combinedClickable(onLongClick = onHold, onClick = onClick),
        shape = shape,
        color = if (focused) focusedColor else color,
        contentColor = if (focused) focusedContentColor else contentColor,
        border = focusedBorder?.takeIf { focused }?.let { BorderStroke(2.dp, it) },
    ) { content(focused) }
}

@Composable
fun TvButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    TvAction(
        label, onClick, modifier.defaultMinSize(minHeight = 48.dp),
        shape = RoundedCornerShape(24.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(
                label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.Bold else null,
            )
        }
    }
}

@Composable
internal fun TvIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    selected: Boolean = false,
    filled: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    TvAction(
        label, onClick, modifier.size(size).semantics { contentDescription = label },
        shape = CircleShape, focusScale = 1.06f,
        color = if (filled) colors.surfaceContainerHighest else Color.Transparent,
        contentColor = if (selected) colors.primary else colors.onSurface,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(size * 0.52f))
        }
    }
}

/** A setting: a real switch when [value] is On or Off, otherwise the current value and an arrow. */
@Composable
internal fun TvSettingRow(title: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    TvAction(
        title, onClick, modifier.fillMaxWidth().heightIn(min = 60.dp), onHold, focusScale = 1.015f,
        color = colors.surfaceContainerLow, focusedColor = colors.surfaceContainerHighest,
        focusedContentColor = colors.onSurface, focusedBorder = colors.onSurface,
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (value == enabled(true) || value == enabled(false)) {
                Switch(checked = value == enabled(true), onCheckedChange = null)
            } else {
                Text(value, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun TvHeading(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
fun TvMessage(text: String, onRetry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onRetry != null) TvButton("Retry", onRetry)
    }
}

/** Covers are squeezed into the square, never cropped. */
@Composable
fun TvArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    sizePx: Int = 384,
    fallbackIcon: ImageVector = Icons.Rounded.MusicNote,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    Box(modifier.clip(shape).background(colors.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Icon(fallbackIcon, contentDescription = null, tint = colors.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.fillMaxSize(0.36f))
        if (!url.isNullOrBlank()) AsyncImage(
            model = remember(url, sizePx, context) { ImageRequest.Builder(context).data(url).size(sizePx).crossfade(160).build() },
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The best cover known for [track]: the looked-up one when there is one, else the track's own. */
@Composable
internal fun rememberTvCover(track: PlayableTrack?): String? {
    val own = track?.artworkUrl?.takeIf(ArtworkNormalizer::isRealImage)?.let(ArtworkNormalizer::upscaleYoutubeArtwork)
    val lookup = LocalArtworkViewModel.current
    if (track == null || lookup == null || own?.startsWith("file://") == true) return own
    val key = ArtworkNormalizer.cacheKey(track.title, track.artist)
    LaunchedEffect(key) { lookup.resolve(track.title, track.artist) }
    val found by remember(key) { lookup.resolved.map { it[key] }.distinctUntilChanged() }.collectAsState(lookup.resolved.value[key])
    return found?.takeIf(String::isNotBlank) ?: own
}

/** A soft wash of the cover behind a page, fading into the theme's background and from one cover to the next.
 *  With [drift] it also wanders slowly, which costs one small picture moved by the graphics chip. */
@Composable
internal fun TvBackdrop(url: String?, modifier: Modifier = Modifier, strength: Float = 0.5f, drift: Boolean = false) {
    val background = MaterialTheme.colorScheme.background
    val context = LocalContext.current
    val weak = remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
    val wander = if (drift && !weak) rememberInfiniteTransition(label = "tvAmbient").animateFloat(
        0f, (2 * PI).toFloat(), infiniteRepeatable(tween(60_000, easing = LinearEasing)), label = "tvAmbient",
    ) else null
    Box(modifier.fillMaxSize().clipToBounds()) {
        Crossfade(url, animationSpec = tween(600), label = "tvBackdrop") { cover ->
            if (!cover.isNullOrBlank()) AsyncImage(
                model = remember(cover, context) {
                    ImageRequest.Builder(context).data(cover).size(128)
                        .transformations(BlurTransformation(radius = 24, maxDimension = 96)).crossfade(300).build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = strength,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val turn = wander?.value ?: return@graphicsLayer
                    scaleX = 1.35f
                    scaleY = 1.35f
                    translationX = cos(turn) * size.width * 0.12f
                    translationY = sin(turn) * size.height * 0.12f
                },
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(background.copy(alpha = 0.15f), background.copy(alpha = 0.9f)))))
    }
}

@Composable
fun TvCard(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    round: Boolean = false,
    onHold: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = if (round) CircleShape else RoundedCornerShape(12.dp)
    TvAction(
        "$title:$subtitle", onClick, modifier.width(152.dp), onHold = onHold, focusScale = 1.06f,
        color = Color.Transparent, focusedColor = Color.Transparent, focusedContentColor = colors.onSurface,
    ) { focused ->
        Column(
            Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            TvArtwork(
                artworkUrl,
                Modifier.fillMaxWidth().aspectRatio(1f)
                    .border(3.dp, if (focused) colors.onSurface else Color.Transparent, shape),
                shape,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = colors.onSurface,
            )
            if (!subtitle.isNullOrBlank()) Text(
                subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A song or list row. With [track] set, holding OK opens that song's options. */
@Composable
fun TvTrackRow(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    track: PlayableTrack? = null,
    onHold: (() -> Unit)? = null,
    playing: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val current = LocalTvPlaying.current
    val marked = playing || (track != null && current != null && track.title == current.title && track.artist == current.artist)
    var options by remember { mutableStateOf(false) }
    val hold = onHold ?: track?.let { { options = true } }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TvAction(
            "$title:$subtitle", onClick, Modifier.weight(1f).heightIn(min = 64.dp), onHold = hold, focusScale = 1.015f,
            color = Color.Transparent, focusedColor = colors.surfaceContainerHighest,
            focusedContentColor = colors.onSurface, focusedBorder = colors.onSurface,
        ) { focused ->
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvArtwork(artworkUrl, Modifier.size(48.dp), RoundedCornerShape(8.dp), sizePx = 128)
                Column(Modifier.weight(1f)) {
                    Text(
                        title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = if (marked) colors.primary else colors.onSurface,
                    )
                    if (!subtitle.isNullOrBlank()) Text(
                        subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (focused && hold != null) Icon(Icons.Rounded.MoreVert, contentDescription = "Hold OK for options", tint = colors.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
    if (options && track != null) TvTrackActions(track, { options = false })
}

/** Clears the side menu and the TV's edges. For pages whose background runs under both. */
internal fun Modifier.tvPage(): Modifier = padding(start = 100.dp, end = 40.dp, top = 27.dp)
