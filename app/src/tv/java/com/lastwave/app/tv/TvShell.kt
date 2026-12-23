package com.lastwave.app.tv

import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    SideEffect { menu.onMenuPage = onMenuPage && showMenu }
    val open = menu.inUse
    val colors = MaterialTheme.colorScheme
    val width = animateDpAsState(if (open) 248.dp else 92.dp, tween(180), label = "tvMenu")
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { if (it.key == Key.DirectionLeft) menu.reached = true; false }) {
        CompositionLocalProvider(LocalTvMenu provides menu, LocalTvPlaying provides playing) { content() }
        if (!showMenu) return@Box
        val memory = remember { TvFocusMemory() }
        if (open) Box(
            Modifier.fillMaxHeight().width(420.dp)
                .background(Brush.horizontalGradient(0f to colors.background, 0.55f to colors.background.copy(alpha = 0.94f), 1f to Color.Transparent)),
        )
        CompositionLocalProvider(LocalTvMenu provides menu, LocalTvFocusMemory provides memory) { Column(
            Modifier.layout { measurable, limits ->
                val wide = width.value.roundToPx()
                val placed = measurable.measure(limits.copy(minWidth = wide, maxWidth = wide))
                layout(placed.width, placed.height) { placed.place(0, 0) }
            }.fillMaxHeight().padding(start = 24.dp, top = 27.dp, bottom = 27.dp)
                .onFocusChanged { menu.focused = it.hasFocus; if (!it.hasFocus) menu.reached = false }
                .onPreviewKeyEvent { menu.reached = true; false }
                .focusProperties { onEnter = { menu.selected.requestFocus() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.height(44.dp).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_lastwave_logo_mono), contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
                if (open) Text("LastWave", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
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

@Composable
private fun TvMenuButton(
    label: String,
    open: Boolean,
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
            if (open) Column(Modifier.weight(1f).padding(start = 4.dp, end = 16.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
