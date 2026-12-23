package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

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

    CompositionLocalProvider(
        LocalMusicPlayer provides player.player,
        LocalTvPlayerViewModel provides player,
        LocalAddToPlaylist provides { addTrack = it },
        LocalArtworkViewModel provides artwork,
        LocalArtworkCellular provides cellular,
        LocalLiquidGlass provides false,
    ) {
        MaterialTheme(colorScheme = tvColors(MaterialTheme.colorScheme), typography = tvTypography(), shapes = MaterialTheme.shapes) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                val playing by remember(player) { player.chromeState.map { it.current }.distinctUntilChanged() }
                    .collectAsStateWithLifecycle(player.chromeState.value.current)
                var menuRoute by rememberSaveable { mutableStateOf(Screen.MainShell.route) }
                LaunchedEffect(route) { tvMenuRoute(route)?.let { menuRoute = it } }
                val menu = route !in listOf(null, Screen.Splash.route, Screen.Login.route, TV_PLAYER_ROUTE)
                TvShell(menuRoute, playing, menu, tvMenuRoute(route) != null, { target ->
                    if (target == TV_PLAYER_ROUTE) navigate(target) else nav.navigate(target) {
                        popUpTo(Screen.MainShell.route) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }) { TvNavHost(nav) }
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
