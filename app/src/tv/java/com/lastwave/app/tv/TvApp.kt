package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.common.LocalArtworkCellular
import com.lastwave.app.ui.common.LocalArtworkViewModel
import com.lastwave.app.ui.navigation.*
import com.lastwave.app.ui.player.LocalAddToPlaylist
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.theme.LocalLiquidGlass
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay

@Composable
fun TvApp() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val player: PlayerViewModel = hiltViewModel()
    val artwork: ArtworkViewModel = hiltViewModel()
    val cellular by artwork.isCellular.collectAsStateWithLifecycle()
    var addTrack by remember { mutableStateOf<PlayableTrack?>(null) }
    var playbackNotice by remember { mutableStateOf<String?>(null) }
    val bridge: AppRouteNavBridge = hiltViewModel()
    val pendingRoute by bridge.routeNavigator.pendingRoute.collectAsStateWithLifecycle()
    val artists: ArtistAlbumNavBridge = hiltViewModel()
    val genres: GenreExplorerNavBridge = hiltViewModel()
    val genre by genres.pendingGenre.collectAsStateWithLifecycle()
    val mixes: MixLauncherNavBridge = hiltViewModel()
    val seed by mixes.mixLauncher.pendingSeed.collectAsStateWithLifecycle()
    val navigate: (String) -> Unit = { target -> nav.navigate(target) { launchSingleTop = true } }

    LaunchedEffect(pendingRoute, route) {
        if (pendingRoute != null && route != null && route != Screen.Splash.route && route != Screen.Login.route) {
            navigate(pendingRoute!!)
            bridge.routeNavigator.consumeRoute()
        }
    }
    LaunchedEffect(Unit) {
        artists.navigator.events.collect { target ->
            when (target) {
                is ArtistAlbumNavTarget.Artist -> nav.navigate(Screen.ArtistDetail.createRoute(target.name, target.browseId))
                is ArtistAlbumNavTarget.Album -> nav.navigate(Screen.AlbumDetail.createRoute(target.title, target.artist, target.browseId))
            }
        }
    }
    LaunchedEffect(player) { player.toastMessage.collect { playbackNotice = it } }
    LaunchedEffect(playbackNotice) {
        if (playbackNotice != null) { delay(4_000); playbackNotice = null }
    }
    LaunchedEffect(genre) { if (genre != null) navigate(Screen.Genres.route) }
    LaunchedEffect(seed) { if (seed != null) navigate(Screen.Create.route) }

    val type = MaterialTheme.typography
    val tvType = remember(type) {
        type.copy(
            bodyLarge = type.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
            bodyMedium = type.bodyMedium.copy(fontSize = 18.sp, lineHeight = 26.sp),
            titleMedium = type.titleMedium.copy(fontSize = 20.sp, lineHeight = 28.sp),
            titleLarge = type.titleLarge.copy(fontSize = 24.sp, lineHeight = 32.sp),
            labelLarge = type.labelLarge.copy(fontSize = 18.sp, lineHeight = 24.sp),
        )
    }
    CompositionLocalProvider(
        LocalMusicPlayer provides player.player,
        LocalTvPlayerViewModel provides player,
        LocalAddToPlaylist provides { addTrack = it },
        LocalArtworkViewModel provides artwork,
        LocalArtworkCellular provides cellular,
        LocalLiquidGlass provides false,
    ) {
        MaterialTheme(colorScheme = MaterialTheme.colorScheme, typography = tvType, shapes = MaterialTheme.shapes) {
            Surface(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 27.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    val rail = listOf(
                        "Home" to Screen.MainShell.route,
                        "Library" to Screen.Playlist.route,
                        "Search" to Screen.Search.createRoute(),
                        "Now Playing" to "tv_player",
                        "Automix" to "tv_automix",
                        "Explore" to "tv_explore",
                        "Settings" to Screen.Settings.route,
                    )
                    val railFocus = remember { FocusRequester() }
                    LazyColumn(
                        Modifier.width(156.dp).fillMaxHeight().focusRequester(railFocus).focusRestorer().focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(4.dp),
                    ) {
                        item { Text("LastWave", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(vertical = 16.dp)) }
                        if (route !in listOf(Screen.Splash.route, Screen.Login.route)) {
                            items(rail, key = { it.second }) { (title, target) ->
                                TvButton(title, {
                                    nav.navigate(target) {
                                        popUpTo(Screen.MainShell.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }, Modifier.fillMaxWidth())
                            }
                            if (nav.previousBackStackEntry != null) item { TvButton("Back", { nav.popBackStack() }) }
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) { TvNavHost(nav) }
                }
                addTrack?.let { track -> TvAddToPlaylistDialog(track, { addTrack = null }, player) }
                playbackNotice?.let { message ->
                    Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.BottomCenter) {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
                            Text(message, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
}
