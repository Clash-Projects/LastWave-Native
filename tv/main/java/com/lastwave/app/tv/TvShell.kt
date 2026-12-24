package com.lastwave.app.tv

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.lastwave.app.R
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.navigation.Screen

internal const val TV_PLAYER_ROUTE = "tv_player"

private data class TvMenuItem(val label: String, val icon: ImageVector, val route: String)

private val tvMenu = listOf(
    TvMenuItem("Search", Icons.Rounded.Search, Screen.Search.createRoute()),
    TvMenuItem("Home", Icons.Rounded.Home, Screen.MainShell.route),
    TvMenuItem("Explore", Icons.Rounded.Explore, "tv_explore"),
    TvMenuItem("Library", Icons.Rounded.LibraryMusic, Screen.Playlist.route),
    TvMenuItem("Settings", Icons.Rounded.Settings, Screen.Settings.route),
)

/** The menu entry [route] belongs to, or null for pages opened from another page. */
internal fun tvMenuRoute(route: String?): String? =
    tvMenu.firstOrNull { it.route.substringBefore('?') == route?.substringBefore('?') }?.route

/** Page area with the side menu over its left edge: icons only, opening while it holds the focus. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvShell(
    selected: String,
    playing: PlayableTrack?,
    showMenu: Boolean,
    onMenuPage: Boolean,
    onNavigate: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    val menu = remember { TvMenuState() }
    val atHome = onMenuPage && selected == Screen.MainShell.route
    SideEffect {
        menu.onMenuPage = onMenuPage && showMenu
        menu.home = if (atHome) null else { { onNavigate(Screen.MainShell.route) } }
    }
    val colors = MaterialTheme.colorScheme
    // Read only while placing and drawing, so opening the menu does not rebuild anything on every frame.
    val open = animateFloatAsState(if (menu.inUse) 1f else 0f, tween(200, easing = LinearOutSlowInEasing), label = "tvMenu")
    Box(Modifier.fillMaxSize().onPreviewKeyEvent {
        // Only a press to the side opens the menu. Focus that lands there by itself goes back to the page.
        if (!menu.focused) menu.reached = it.type == KeyEventType.KeyDown && (it.key == Key.DirectionLeft || it.key == Key.DirectionRight)
        false
    }) {
        Box(Modifier.fillMaxSize().onFocusChanged { menu.pageFocused = it.hasFocus }) {
            CompositionLocalProvider(LocalTvMenu provides menu, LocalTvPlaying provides playing) { content() }
        }
        if (!showMenu) return@Box
        val memory = remember { TvFocusMemory() }
        Box(Modifier.fillMaxSize().drawWithCache {
            // Solid behind the names, a soft edge after them, and the rest of the page dimmed.
            val shade = Brush.horizontalGradient(
                0f to colors.background, 0.55f to colors.background, 0.8f to colors.background.copy(alpha = 0.72f), 1f to colors.background.copy(alpha = 0.5f),
                endX = 500.dp.toPx(),
            )
            onDrawBehind { if (open.value > 0f) drawRect(shade, alpha = open.value) }
        })
        CompositionLocalProvider(LocalTvMenu provides menu, LocalTvFocusMemory provides memory) { Column(
            Modifier.layout { measurable, limits ->
                // Closed, every entry is as wide as it is high: a circle around its icon.
                val wide = lerp(76.dp, 248.dp, open.value).roundToPx()
                val placed = measurable.measure(limits.copy(minWidth = wide, maxWidth = wide))
                layout(placed.width, placed.height) { placed.place(0, 0) }
            }.fillMaxHeight().padding(start = 24.dp, top = 27.dp, bottom = 27.dp)
                .onFocusChanged { menu.focused = it.hasFocus; if (!it.hasFocus) menu.reached = false }
                .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) menu.reached = true; false }
                .focusProperties { onEnter = { if (menu.pageFocused && !menu.reached) cancelFocusChange() else menu.selected.requestFocus() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) {
                    if (LocalTvTouch.current && !atHome) TvBackButton(44.dp)
                    else Icon(painterResource(R.drawable.ic_lastwave_logo_mono), contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
                }
                Text("LastWave", Modifier.tvMenuLabel(open), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Spacer(Modifier.height(12.dp))
            tvMenu.forEach { item ->
                if (item.route == Screen.Settings.route) Spacer(Modifier.weight(1f))
                val here = item.route == selected
                TvMenuButton(item.label, open, here, {
                    // Letting go of the menu lets the page take the focus.
                    menu.reached = false
                    if (!here || !onMenuPage) onNavigate(item.route)
                }, if (here) Modifier.focusRequester(menu.selected) else Modifier) {
                    Icon(item.icon, contentDescription = null, modifier = Modifier.size(26.dp))
                }
            }
            if (playing != null) {
                TvMenuButton(playing.title, open, false, { menu.reached = false; onNavigate(TV_PLAYER_ROUTE) }, Modifier, "Now playing: ${playing.title}", playing.artist) {
                    TvArtwork(rememberTvCover(playing), Modifier.size(36.dp), RoundedCornerShape(8.dp), sizePx = 128)
                }
            }
        } }
    }
}

/** The remote's Back key, for a finger. */
@Composable
internal fun TvBackButton(size: Dp, modifier: Modifier = Modifier) {
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    TvIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", { back?.onBackPressed() }, modifier, size)
}

/** Names are always laid out, so opening the menu measures no text: they only fade and slide in. */
private fun Modifier.tvMenuLabel(open: State<Float>): Modifier = clearAndSetSemantics { }.layout { measurable, limits ->
    val name = measurable.measure(Constraints(maxWidth = 152.dp.roundToPx(), maxHeight = limits.maxHeight))
    layout(0, name.height) {
        name.placeWithLayer(4.dp.roundToPx(), 0) {
            alpha = open.value
            translationX = -16.dp.toPx() * (1f - open.value)
        }
    }
}

@Composable
private fun TvMenuButton(
    label: String,
    open: State<Float>,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    description: String = label,
    detail: String? = null,
    icon: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TvAction(
        label, onClick, modifier.fillMaxWidth().height(52.dp).semantics { contentDescription = description },
        shape = RoundedCornerShape(26.dp), focusScale = 1f,
        color = if (selected) colors.primaryContainer else Color.Transparent,
        contentColor = if (selected) colors.onSurface else colors.onSurfaceVariant,
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(52.dp).fillMaxHeight(), contentAlignment = Alignment.Center) { icon() }
            Column(Modifier.tvMenuLabel(open)) {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
