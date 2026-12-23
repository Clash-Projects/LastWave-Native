package com.lastwave.app.tv

import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.lastwave.app.ui.auth.AuthViewModel
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.navigation.*

/** Opens [route]. An address no page answers to, such as an artist without a name, is ignored and does not close the app. */
internal fun NavController.tvOpen(route: String, options: NavOptionsBuilder.() -> Unit = {}) {
    try {
        navigate(route, options)
    } catch (unknown: IllegalArgumentException) {
        android.util.Log.w("LastWaveTv", "No page for this address", unknown)
    }
}

@Composable
internal fun TvNavHost(navController: NavHostController) {
    // A second press while the pages change would open the page twice, or crash on the one that is leaving.
    val open: (String) -> Unit = { route ->
        if (navController.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) navController.tvOpen(route) {
            // After signing out or clearing the app there is nothing to go back to.
            if (route == Screen.Login.route) popUpTo(navController.graph.id) { inclusive = true }
        }
    }
    NavHost(
        navController = navController,
        startDestination = Screen.Splash.route,
        // The new page comes up quickly while the old one goes, so the screen is never empty in between.
        enterTransition = { fadeIn(tween(180, easing = LinearOutSlowInEasing)) },
        exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(180, easing = LinearOutSlowInEasing)) },
        popExitTransition = { fadeOut(tween(120)) },
    ) {

        composable(Screen.Playlist.route) { TvFocusScope { TvLibraryScreen(open) } }
        composable(Screen.Settings.route) { TvFocusScope { TvSettingsScreen(open) } }
        composable("tv_history") { TvFocusScope { TvHistoryScreen(open) } }
        composable("tv_explore") { TvFocusScope { TvExploreScreen(open) } }
        composable(TV_PLAYER_ROUTE) { TvFocusScope(fullScreen = true) { TvNowPlayingScreen(open) } }
        composable("tv_automix") { TvFocusScope { TvAutomixScreen(open) } }
        composable("tv_audio_settings") { TvFocusScope { TvAudioSettingsScreen(open) } }
        composable("tv_youtube_account") { TvFocusScope { TvYouTubeAccountScreen() } }
        composable("tv_permissions") { TvFocusScope { TvPermissionsScreen() } }
        composable("tv_updates") { TvFocusScope { TvUpdateScreen() } }
        composable("tv_recognition") { TvFocusScope { TvRecognitionScreen() } }
        composable("tv_local_music") { TvFocusScope { TvLocalMusicScreen(open) } }

        composable(Screen.Splash.route) {
            val gateViewModel: LaunchGateViewModel = hiltViewModel()
            val gateTarget by gateViewModel.gateTarget.collectAsStateWithLifecycle()

            LaunchedEffect(gateTarget) {
                when (gateTarget) {
                    LaunchGateViewModel.GateTarget.MainShell -> navController.navigate(Screen.MainShell.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                    LaunchGateViewModel.GateTarget.Login -> navController.navigate(Screen.Login.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                    LaunchGateViewModel.GateTarget.Loading -> Unit // keep waiting
                }
            }

            LaunchGate()
        }

        composable(Screen.Login.route) {
            val authViewModel: AuthViewModel = hiltViewModel()
            val gateViewModel: LaunchGateViewModel = hiltViewModel()
            val gateTarget by gateViewModel.gateTarget.collectAsStateWithLifecycle()
            val webAuthState by authViewModel.webAuthState.collectAsStateWithLifecycle()

            LaunchedEffect(gateTarget, webAuthState) {
                if (gateTarget == LaunchGateViewModel.GateTarget.MainShell &&
                    webAuthState == com.lastwave.app.ui.auth.WebAuthState.Idle
                ) {
                    navController.navigate(Screen.MainShell.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    }
                }
            }

            TvFocusScope { TvLoginScreen(onNavigate = open, viewModel = authViewModel) }
        }

        composable(Screen.MainShell.route) { TvFocusScope(fullScreen = true) { TvHomeScreen(open) } }

        composable(Screen.Genres.route) { backStackEntry ->
            TvFocusScope {
                TvGenresScreen(open)
            }
        }

        composable(Screen.ListeningStats.route) { backStackEntry ->
            TvFocusScope {
                TvStatsScreen(open)
            }
        }

        composable("tv_native_settings") { backStackEntry ->
            TvFocusScope {
                TvIntegrationsScreen(open)
            }
        }


        composable(
            route = Screen.Jam.route,
            arguments = listOf(
                androidx.navigation.navArgument("code") {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStackEntry ->
            val code = backStackEntry.arguments?.getString("code")
            TvFocusScope { TvJamScreen(open, code) }
        }

        composable(Screen.YouTubeImport.route) { backStackEntry ->
            TvFocusScope {
                TvYouTubeImportScreen(open)
            }
        }

        composable(Screen.YouTubeLogin.route) { TvFocusScope { TvYouTubeAccountScreen() } }

        composable(Screen.ExternalPlaylistImport.route) { backStackEntry ->
            TvFocusScope {
                TvExternalImportScreen(open)
            }
        }

        composable(Screen.Downloads.route) { backStackEntry ->
            TvFocusScope {
                TvDownloadsScreen(open)
            }
        }

        composable(Screen.Storage.route) { backStackEntry ->
            TvFocusScope {
                TvStorageScreen(open)
            }
        }

        composable(Screen.ProviderModules.route) { backStackEntry ->
            TvFocusScope {
                TvModulesScreen(open)
            }
        }

        composable(Screen.HomeSections.route) { backStackEntry ->
            TvFocusScope {
                TvHomeSectionsScreen()
            }
        }

        composable(Screen.ExcludedSongs.route) { backStackEntry ->
            TvFocusScope {
                TvExcludedSongsScreen()
            }
        }

        composable(
            route = Screen.Search.route,
            arguments = listOf(
                androidx.navigation.navArgument("q") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            TvFocusScope {
                TvSearchScreen(open)
            }
        }

        composable(Screen.Discover.route) { backStackEntry ->
            TvFocusScope {
                TvDiscoverScreen(open)
            }
        }

        composable(Screen.NewReleases.route) { backStackEntry ->
            TvFocusScope {
                TvNewReleasesScreen(open)
            }
        }

        composable(com.lastwave.app.ui.moods.MoodsRoutes.GROUPS) { backStackEntry ->
            TvFocusScope {
                TvMoodsScreen(open)
            }
        }

        composable(
            route = com.lastwave.app.ui.moods.MoodsRoutes.CATEGORY,
            arguments = listOf("browseId", "params", "title").map { name ->
                androidx.navigation.navArgument(name) {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                }
            },
        ) { backStackEntry ->
            TvFocusScope {
                TvMoodCategoryScreen(open)
            }
        }

        composable(Screen.Podcasts.route) { backStackEntry ->
            TvFocusScope {
                TvPodcastsScreen(open)
            }
        }

        composable(
            route = Screen.PodcastShow.route,
            arguments = listOf(
                androidx.navigation.navArgument("showId") {
                    type = androidx.navigation.NavType.StringType
                },
            ),
        ) { backStackEntry ->
            val showId = backStackEntry.arguments?.getString("showId").orEmpty()
            TvFocusScope {
                TvPodcastShowScreen(showId, open)
            }
        }

        composable(
            route = Screen.FeedPlaylistDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("playlistId") {
                    type = androidx.navigation.NavType.StringType
                },
            ),
        ) { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getString("playlistId").orEmpty()
            TvFocusScope(fullScreen = true) {
                TvFeedPlaylistScreen(playlistId, open)
            }
        }

        composable(
            route = Screen.PlaylistDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("playlistId") {
                    type = androidx.navigation.NavType.LongType
                },
            ),
        ) { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getLong("playlistId") ?: return@composable
            TvFocusScope(fullScreen = true) {
                TvPlaylistDetailScreen(playlistId, open)
            }
        }

        composable(
            route = Screen.ArtistDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("artistName") { type = androidx.navigation.NavType.StringType },
                androidx.navigation.navArgument("browseId") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            val artistName = backStackEntry.arguments?.getString("artistName").orEmpty()
            val browseId = backStackEntry.arguments?.getString("browseId")?.takeIf(String::isNotBlank)
            TvFocusScope(fullScreen = true) {
                TvArtistDetailScreen(artistName, browseId, open)
            }
        }

        composable(
            route = Screen.AlbumDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("albumTitle") { type = androidx.navigation.NavType.StringType },
                androidx.navigation.navArgument("artistName") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
                androidx.navigation.navArgument("browseId") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            val albumTitle = backStackEntry.arguments?.getString("albumTitle").orEmpty()
            val artistName = backStackEntry.arguments?.getString("artistName").orEmpty()
            val browseId = backStackEntry.arguments?.getString("browseId")?.takeIf(String::isNotBlank)
            TvFocusScope(fullScreen = true) {
                TvAlbumDetailScreen(albumTitle, artistName, browseId, open)
            }
        }
    }
}

@Composable
private fun LaunchGate() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                painterResource(com.lastwave.app.R.drawable.ic_lastwave_logo_mono), contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp),
            )
            Spacer(Modifier.height(18.dp))
            Text("LastWave", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(20.dp))
            ExpressiveLoadingIndicator(message = "Preparing your music")
        }
    }
}
