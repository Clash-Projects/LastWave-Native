package com.lastwave.app.tv

import com.lastwave.app.ui.common.ExplicitTitle
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The control a page last had the focus on. */
internal class TvFocusMemory(var lastFocused: String? = null) {
    /** Where the viewer left the page, until that control is back or they press a key. Others may hold the focus while it loads. */
    var returning: String? = lastFocused

    fun wants(identity: String) = identity == lastFocused || identity == returning

    fun reached(identity: String) {
        lastFocused = identity
        if (returning == identity) returning = null
    }
}

private val TvFocusMemorySaver = Saver<TvFocusMemory, String>({ it.lastFocused }, { TvFocusMemory(it) })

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
    var page by mutableStateOf<Any?>(null)

    /** The focus is on the page, so only a press to the side may bring it into the menu. */
    var pageFocused = false

    val selected = FocusRequester()

    /** Goes to Home, or null while Home is open. A finger has no focus to bring to the menu, so Back does this. */
    var home: (() -> Unit)? = null

    fun open() {
        reached = true
        selected.requestFocus()
    }
}

internal val LocalTvMenu = staticCompositionLocalOf { TvMenuState() }

/** The screen is being touched, until the next press of the remote's arrows. */
internal val LocalTvTouch = compositionLocalOf { false }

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
    val memory = rememberSaveable(saver = TvFocusMemorySaver) { TvFocusMemory() }
    val fallback = remember { FocusRequester() }
    val menu = LocalTvMenu.current
    val context = LocalContext.current
    val touch = LocalTvTouch.current
    val page = remember { Any() }
    var hasFocus by remember { mutableStateOf(false) }
    // Declared before the page, so a page's own Back handling comes first.
    BackHandler(menu.onMenuPage || menu.inUse) {
        when {
            !menu.inUse && touch -> menu.home?.invoke() ?: context.findActivity()?.moveTaskToBack(true)
            !menu.inUse -> menu.open()
            // The music keeps playing, as it does with the Home key.
            menu.onMenuPage -> context.findActivity()?.moveTaskToBack(true)
            else -> menu.reached = false
        }
    }
    DisposableEffect(Unit) {
        menu.page = page
        onDispose { if (menu.page === page) menu.page = null }
    }
    // Back can return to a page that had not finished fading out, once the one over it is gone.
    val newest = menu.page.let { it == null || it === page }
    LaunchedEffect(hasFocus, menu.inUse, newest, touch) {
        withFrameNanos { }
        // A page that is still loading has nothing to focus yet, and a row that reloads can lose it.
        var tries = 0
        // Under a finger nothing holds the focus, and asking for it would scroll the page away.
        while (!hasFocus && !menu.inUse && newest && !touch) {
            fallback.requestFocus()
            // Usually only the first layout is missing, so the next frames come first. Frames also stop in the background.
            if (tries++ >= 10) delay(150)
            withFrameNanos { }
        }
    }
    CompositionLocalProvider(LocalTvFocusMemory provides memory, LocalBringIntoViewSpec provides TvPageScroll) {
        Box(Modifier.fillMaxSize()
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) memory.returning = null; false }
            .focusRequester(fallback).onFocusChanged { hasFocus = it.hasFocus }.focusRestorer().focusGroup()
            .then(if (fullScreen) Modifier else Modifier.tvPage())) { content() }
    }
}

/** The focused entry of a list rests here, so what comes before it stays in view. */
private val TvPageScroll = TvScrollTo(0.3f)

private tailrec fun Context.findActivity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.findActivity()

/** Notes [identity] as the page's focused control, and gives it the focus back when the page or its list returns. */
@Composable
internal fun Modifier.tvFocusMemory(identity: String, focused: Boolean, onFocus: (Boolean) -> Unit): Modifier {
    val memory = LocalTvFocusMemory.current
    val menu = LocalTvMenu.current
    val inDialog = LocalView.current.parent is DialogWindowProvider
    val focusIdentity = "$currentCompositeKeyHash:$identity"
    val requester = remember { FocusRequester() }
    // Decided now: by the time an effect runs, a reloading list may have put the focus on its first entry.
    val restores = remember(focusIdentity) { !inDialog && !focused && memory.wants(focusIdentity) }
    if (restores) LaunchedEffect(focusIdentity) { if (!menu.inUse) requester.requestFocus() }
    if (focused && !inDialog) SideEffect { memory.lastFocused = focusIdentity }
    return focusRequester(requester).onFocusChanged {
        if (it.isFocused && !inDialog) memory.reached(focusIdentity)
        onFocus(it.isFocused)
    }
}

private val TvLift = tween<Float>(140, easing = LinearOutSlowInEasing)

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
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    // Read only while drawing, so a moving focus does not rebuild the buttons on every frame.
    val lift = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    fun raise(to: Float) { scope.launch { lift.animateTo(to, TvLift) } }
    Box(
        modifier
            .graphicsLayer {
                scaleX = 1f + (focusScale - 1f) * lift.value
                scaleY = scaleX
                this.shape = shape
                clip = true
                // A soft glow. Only under a solid fill: it would show through a see-through one.
                if (focusedColor.alpha == 1f) {
                    shadowElevation = 16.dp.toPx() * lift.value
                    ambientShadowColor = focusedColor
                    spotShadowColor = focusedColor
                }
            }
            .tvFocusMemory(identity, focused) {
                if (it != focused) {
                    focused = it
                    pressed = false
                    raise(if (it) 1f else 0f)
                }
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
                        event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 -> { pressed = true; raise(0.4f); false }
                        event.type == KeyEventType.KeyUp -> (!pressed).also { pressed = false; raise(1f) }
                        else -> !pressed
                    }
                    else -> false
                }
            }
            // The focus and press looks are drawn here, so the usual grey wash would only dull them.
            .combinedClickable(
                interactionSource = null, indication = null,
                // The panel this opens gets the release of OK, so the button has to rise by itself.
                onLongClick = onHold?.let { hold -> { raise(1f); hold() } },
                onClick = onClick,
            )
            .background(if (focused) focusedColor else color, shape)
            .then(if (focused && focusedBorder != null) Modifier.border(2.dp, focusedBorder, shape) else Modifier),
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (focused) focusedContentColor else contentColor) { content(focused) }
    }
}

/** Lets a long title glide past twice, calmly, once the viewer has stopped on it. */
internal fun Modifier.tvMarquee(focused: Boolean): Modifier =
    if (focused) basicMarquee(iterations = 2, repeatDelayMillis = 1_500, initialDelayMillis = 1_200) else this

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

private val TvCoverSize = Regex("=w\\d+-h\\d+")

/** Google sends a cover in the size its address asks for, so a small one need not download and shrink a big one. */
internal fun tvCoverUrl(url: String, sizePx: Int): String =
    if ("googleusercontent.com" in url || "ggpht.com" in url) url.replaceFirst(TvCoverSize, "=w$sizePx-h$sizePx") else url

/** Covers are squeezed into the square, never cropped. */
@Composable
fun TvArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    sizePx: Int = 320,
    fallbackIcon: ImageVector = Icons.Rounded.MusicNote,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    Box(modifier.clip(shape).background(colors.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Icon(fallbackIcon, contentDescription = null, tint = colors.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.fillMaxSize(0.36f))
        if (!url.isNullOrBlank()) AsyncImage(
            model = remember(url, sizePx, context) { ImageRequest.Builder(context).data(tvCoverUrl(url, sizePx)).size(sizePx).crossfade(160).build() },
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The best cover known for [track]: the looked-up one when there is one, else the track's own. */
@Composable
internal fun rememberTvCover(track: PlayableTrack?): String? {
    val own = remember(track?.artworkUrl) { track?.artworkUrl?.takeIf(ArtworkNormalizer::isRealImage)?.let(ArtworkNormalizer::upscaleYoutubeArtwork) }
    val lookup = LocalArtworkViewModel.current
    if (track == null || lookup == null || own?.startsWith("file://") == true) return own
    val key = ArtworkNormalizer.cacheKey(track.title, track.artist)
    LaunchedEffect(key) { lookup.resolve(track.title, track.artist) }
    val found by remember(key) { lookup.resolved.map { it[key] }.distinctUntilChanged() }.collectAsState(lookup.resolved.value[key])
    return found?.takeIf(String::isNotBlank) ?: own
}

/** The "E" after explicit songs, readable from the sofa. */
internal val TvTagSize = 11.sp

@Composable
fun TvCard(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    round: Boolean = false,
    onHold: (() -> Unit)? = null,
    isExplicit: Boolean = false,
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
                Modifier.fillMaxWidth().aspectRatio(1f).then(if (focused) Modifier.tvRing(colors.onSurface, round) else Modifier),
                shape,
            )
            Spacer(Modifier.height(4.dp))
            ExplicitTitle(isExplicit, tagSize = TvTagSize) {
                Text(
                    title, Modifier.tvMarquee(focused), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = if (focused) colors.onSurface else colors.onSurface.copy(alpha = 0.85f),
                )
            }
            if (!subtitle.isNullOrBlank()) Text(
                subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A white line around the cover with a thin gap, inside the 4 dp a card keeps free. */
private fun Modifier.tvRing(color: Color, round: Boolean): Modifier = drawBehind {
    val line = 2.5.dp.toPx()
    val out = 4.dp.toPx() - line / 2
    drawRoundRect(
        color, Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2),
        CornerRadius(if (round) size.width / 2 + out else 12.dp.toPx() + out), Stroke(line),
    )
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
    isExplicit: Boolean = track?.isExplicit == true,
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
                    ExplicitTitle(isExplicit, tagSize = TvTagSize) {
                        Text(
                            title, Modifier.tvMarquee(focused), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, color = if (marked) colors.primary else colors.onSurface,
                        )
                    }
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
