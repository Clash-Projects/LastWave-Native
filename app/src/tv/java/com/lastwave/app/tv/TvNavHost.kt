package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.lastwave.app.ui.auth.AuthViewModel
import com.lastwave.app.ui.common.ExpressiveLoadingIndicator
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.navigation.*
import com.lastwave.app.ui.settings.SettingsScreen

private fun NavController.safePopBackStack(fromEntry: NavBackStackEntry? = null): Boolean {
    if (fromEntry != null && currentBackStackEntry != fromEntry) return false
    return previousBackStackEntry != null && popBackStack()
}

@Composable
internal fun TvNavHost(navController: NavHostController) {
    NavHost(
        navController = navController,
        startDestination = Screen.Splash.route,
        enterTransition = { ExpressiveMotion.forwardEnter() },
        exitTransition = { ExpressiveMotion.forwardExit() },
        popEnterTransition = { ExpressiveMotion.backEnter() },
        popExitTransition = { ExpressiveMotion.backExit() },
    ) {

        composable(Screen.Playlist.route) { TvFocusScope { TvLibraryScreen({ navController.navigate(it) }) } }
        composable(Screen.Settings.route) { TvFocusScope { TvSettingsScreen({ navController.navigate(it) }) } }
        composable("tv_explore") { TvFocusScope { TvExploreScreen({ navController.navigate(it) }) } }
        composable("tv_player") { TvFocusScope { TvNowPlayingScreen({ navController.navigate(it) }) } }
        composable("tv_automix") { TvFocusScope { TvAutomixScreen({ navController.navigate(it) }) } }
        composable("tv_youtube_account") { TvFocusScope { TvYouTubeAccountScreen({ navController.navigate(it) }) } }
        composable("tv_spotify_account") { TvFocusScope { TvSpotifyAccountScreen({ navController.navigate(it) }) } }
        composable("tv_permissions") { TvFocusScope { TvPermissionsScreen() } }
        composable("tv_local_music") { TvFocusScope { TvLocalMusicScreen({ navController.navigate(it) }) } }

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

            TvFocusScope { TvLoginScreen(onNavigate = { navController.navigate(it) }, viewModel = authViewModel) }
        }

        composable(Screen.MainShell.route) { TvFocusScope { TvHomeScreen({ navController.navigate(it) }) } }

        composable(Screen.Create.route) { backStackEntry ->
            TvFocusScope {
                TvGenerateScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.Friends.route) { backStackEntry ->
            val parentEntry = remember(backStackEntry) {
                navController.getBackStackEntry(Screen.MainShell.route)
            }
            val homeViewModel: com.lastwave.app.ui.home.HomeViewModel = hiltViewModel(parentEntry)
            TvFocusScope {
                com.lastwave.app.ui.home.FriendsScreen(
                    viewModel = homeViewModel,
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenFriendProfile = { username, displayName, avatarUrl ->
                        navController.navigate(Screen.FriendProfile.createRoute(username, displayName, avatarUrl))
                    },
                )
            }
        }

        composable(
            route = Screen.FriendProfile.route,
            arguments = listOf(
                androidx.navigation.navArgument("username") { type = androidx.navigation.NavType.StringType },
                androidx.navigation.navArgument("displayName") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
                androidx.navigation.navArgument("avatarUrl") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            val username = backStackEntry.arguments?.getString("username").orEmpty()
            val displayName = backStackEntry.arguments?.getString("displayName")?.takeIf(String::isNotBlank)
            val avatarUrl = backStackEntry.arguments?.getString("avatarUrl")?.takeIf(String::isNotBlank)
            TvFocusScope {
                com.lastwave.app.ui.home.FriendProfileScreen(
                    username = username,
                    initialDisplayName = displayName,
                    initialAvatarUrl = avatarUrl,
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenArtist = { artistName ->
                        navController.navigate(Screen.ArtistDetail.createRoute(artistName))
                    },
                    onOpenAlbum = { albumTitle, artistName ->
                        navController.navigate(Screen.AlbumDetail.createRoute(albumTitle, artistName))
                    },
                )
            }
        }

        composable(Screen.Genres.route) { backStackEntry ->
            TvFocusScope {
                TvGenresScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.ListeningStats.route) { backStackEntry ->
            TvFocusScope {
                TvStatsScreen({ navController.navigate(it) })
            }
        }

        composable("tv_native_settings") { backStackEntry ->
            TvFocusScope {
                SettingsScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onLoggedOut = {
                        navController.navigate(Screen.Login.route) {
                            popUpTo(Screen.MainShell.route) { inclusive = true }
                        }
                    },
                    onOpenDownloads = { navController.navigate(Screen.Downloads.route) },
                    onOpenStorage = { navController.navigate(Screen.Storage.route) },
                    onOpenModules = { navController.navigate(Screen.ProviderModules.route) },
                    onOpenHomeSections = { navController.navigate(Screen.HomeSections.route) },
                    onOpenExcludedSongs = { navController.navigate(Screen.ExcludedSongs.route) },
                    onOpenYouTubeImport = { navController.navigate(Screen.YouTubeImport.route) },
                    onOpenYouTubeLogin = { navController.navigate("tv_youtube_account") },
                    onOpenSpotifyLogin = { navController.navigate(Screen.SpotifyLogin.route) },
                    onOpenSpotifyTokenImport = { navController.navigate("tv_spotify_account") },
                    onOpenExternalImport = { navController.navigate(Screen.ExternalPlaylistImport.route) },
                    onOpenJam = { navController.navigate(Screen.Jam.createRoute()) },
                )
            }
        }

      composable(Screen.SpotifyLogin.route) { backStackEntry ->
      TvFocusScope {
      com.lastwave.app.ui.settings.SpotifyLoginScreen(
      onBack = { navController.safePopBackStack(backStackEntry) },
      onConnected = { navController.safePopBackStack(backStackEntry) },
      )
      }
      }

      composable(Screen.SpotifyTokenImport.route) { backStackEntry ->
      TvFocusScope {
      com.lastwave.app.ui.settings.SpotifyLoginScreen(
      onBack = { navController.safePopBackStack(backStackEntry) },
      onConnected = { navController.safePopBackStack(backStackEntry) },
      openManualEntryInitially = true,
      )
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
            val jamViewModel: com.lastwave.app.ui.jam.LastWaveJamViewModel = hiltViewModel()
            androidx.compose.runtime.LaunchedEffect(code) {
                if (!code.isNullOrBlank()) {
                    jamViewModel.setPendingCode(code)
                }
            }
            com.lastwave.app.ui.jam.JamScreen(
                viewModel = jamViewModel,
                onBack = { navController.safePopBackStack(backStackEntry) },
            )
        }

        composable(Screen.YouTubeImport.route) { backStackEntry ->
            TvFocusScope {
                com.lastwave.app.ui.settings.YouTubePlaylistImportScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onImportSuccess = {
                        navController.safePopBackStack(backStackEntry)
                    },
                )
            }
        }

        composable(Screen.YouTubeLogin.route) { backStackEntry ->
            TvFocusScope {
                com.lastwave.app.ui.settings.YouTubeLoginScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onConnected = { navController.safePopBackStack(backStackEntry) },
                )
            }
        }

        composable(Screen.ExternalPlaylistImport.route) { backStackEntry ->
            TvFocusScope {
                com.lastwave.app.ui.settings.ExternalPlaylistImportScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onImportSuccess = {
                        navController.safePopBackStack(backStackEntry)
                    },
                    onOpenSpotifyLogin = {
                        navController.navigate(Screen.SpotifyLogin.route)
                    },
                )
            }
        }

        composable(Screen.Downloads.route) { backStackEntry ->
            TvFocusScope {
                com.lastwave.app.ui.settings.DownloadsScreen(onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }

        composable(Screen.Storage.route) { backStackEntry ->
            TvFocusScope {
                com.lastwave.app.ui.settings.StorageScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenDownloads = { navController.navigate(Screen.Downloads.route) },
                )
            }
        }

        composable(Screen.ProviderModules.route) { backStackEntry ->
            TvFocusScope {
                com.lastwave.app.ui.settings.ModulesScreen(onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }

        composable(Screen.HomeSections.route) { backStackEntry ->
            TvFocusScope {
                com.lastwave.app.ui.settings.HomeSectionsScreen(onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }

        composable(Screen.ExcludedSongs.route) { backStackEntry ->
            TvFocusScope {
                com.lastwave.app.ui.settings.ExcludedSongsScreen(onBack = { navController.safePopBackStack(backStackEntry) })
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
                TvSearchScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.Discover.route) { backStackEntry ->
            TvFocusScope {
                TvDiscoverScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.NewReleases.route) { backStackEntry ->
            TvFocusScope {
                TvNewReleasesScreen({ navController.navigate(it) })
            }
        }

        composable(com.lastwave.app.ui.moods.MoodsRoutes.GROUPS) { backStackEntry ->
            TvFocusScope {
                TvMoodsScreen({ navController.navigate(it) })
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
                TvMoodCategoryScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.Podcasts.route) { backStackEntry ->
            TvFocusScope {
                TvPodcastsScreen({ navController.navigate(it) })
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
                TvPodcastShowScreen(showId, { navController.navigate(it) })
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
            TvFocusScope {
                TvFeedPlaylistScreen(playlistId, { navController.navigate(it) })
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
            TvFocusScope {
                TvPlaylistDetailScreen(playlistId, { navController.navigate(it) })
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
            TvFocusScope {
                TvArtistDetailScreen(artistName, browseId, { navController.navigate(it) })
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
            TvFocusScope {
                TvAlbumDetailScreen(albumTitle, artistName, browseId, { navController.navigate(it) })
            }
        }
    }
}

@Composable
private fun LaunchGate() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 6.dp,
                shadowElevation = 10.dp,
                modifier = Modifier.size(88.dp),
            ) {
                androidx.compose.foundation.Image(
                    painter = painterResource(com.lastwave.app.R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text("LastWave", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(20.dp))
            ExpressiveLoadingIndicator(message = "Preparing your music")
        }
    }
}
