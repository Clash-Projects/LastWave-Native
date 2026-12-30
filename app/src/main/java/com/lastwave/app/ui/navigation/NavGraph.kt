package com.lastwave.app.ui.navigation

import androidx.compose.ui.zIndex
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NamedNavArgument
import androidx.compose.runtime.DisposableEffect
import com.lastwave.app.ui.common.BackPreview
import com.lastwave.app.ui.common.destinationBlur
import com.lastwave.app.ui.common.LocalBackPreview
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.LocalOwnersProvider
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.model.AuthState
import com.lastwave.app.ui.auth.AuthViewModel
import com.lastwave.app.ui.auth.LoginScreen
import com.lastwave.app.ui.settings.SettingsScreen
import com.lastwave.app.ui.search.SearchScreen
import com.lastwave.app.ui.discover.DiscoverScreen
import com.lastwave.app.ui.genres.GenresScreen
import com.lastwave.app.ui.shell.MainShell
import com.lastwave.app.ui.common.BackDispatchGate
import com.lastwave.app.data.skin.SkinReplace
import com.lastwave.app.ui.skin.LocalSkinNavigate
import com.lastwave.app.ui.skin.SkinPageSlot
import com.lastwave.app.ui.common.LocalPredictiveBackCommitSink
import com.lastwave.app.ui.common.LocalPredictiveBackProgressSink
import com.lastwave.app.ui.common.PredictiveBackScreen
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.genres.GenreExplorer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Thin bridge so LastWaveNavHost (a plain composable, no direct Hilt
 *  singleton access) can observe GenreExplorer's pending genre and
 *  navigate. */
@HiltViewModel
class GenreExplorerNavBridge @Inject constructor(genreExplorer: GenreExplorer) : ViewModel() {
    val pendingGenre = genreExplorer.pendingGenre
}

@HiltViewModel
class ArtistAlbumNavBridge @Inject constructor(val navigator: ArtistAlbumNavigator) : ViewModel()

@HiltViewModel
class AppRouteNavBridge @Inject constructor(val routeNavigator: AppRouteNavigator) : ViewModel()

/** Opens the app for connected accounts, returning guests, and users with enabled addons. */
@HiltViewModel
class LaunchGateViewModel @Inject constructor(
    authRepository: com.lastwave.app.data.repository.AuthRepository,
    sessionPreferences: com.lastwave.app.data.local.SessionPreferences,
    ytAuthManager: com.lastwave.app.data.ytmusic.YtMusicAuthManager,
    settingsPreferences: SettingsPreferences,
) : ViewModel() {
    sealed interface GateTarget {
        data object Loading : GateTarget
        data object Login : GateTarget
        data object MainShell : GateTarget
    }

    val gateTarget: kotlinx.coroutines.flow.StateFlow<GateTarget> =
        kotlinx.coroutines.flow.combine(
            authRepository.authState,
            sessionPreferences.session,
            sessionPreferences.guestMode,
            ytAuthManager.connection,
            settingsPreferences.settings.map { it.enabledHttpAddons.isNotEmpty() }.distinctUntilChanged(),
        ) { authState, session, guestMode, ytConnection, hasAddon ->
            when {
                !session.isLoaded || authState is AuthState.Unknown -> GateTarget.Loading
                authState is AuthState.SignedIn || guestMode || ytConnection.isConnected || hasAddon -> GateTarget.MainShell
                else -> GateTarget.Login
            }
        }.stateIn(
            scope = viewModelScope,
            started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000),
            initialValue = GateTarget.Loading,
        )
}

private var lastPopTimeMs = 0L

/** An async result may only navigate while the shell entry that asked is still the current one. */
internal fun shouldNavigateFromShell(currentEntryId: String?, shellEntryId: String): Boolean =
    currentEntryId == shellEntryId

/**
 * Safely pops the back stack to prevent blank black screens from consecutive back presses.
 * - Prevents popping the root screen (MainShell, Splash, Login).
 * - Prevents popping when there is no previous destination.
 * - Prevents stale clicks from exiting screens (fromEntry != currentBackStackEntry).
 * - Debounces rapid multi-taps (< 300ms) during transition animations.
 */
private fun NavController.safePopBackStack(fromEntry: NavBackStackEntry? = null): Boolean {
    val now = android.os.SystemClock.elapsedRealtime()
    if (now - lastPopTimeMs < 300L) {
        return false
    }
    val current = currentDestination?.route
    if (current == null ||
        current == Screen.MainShell.route ||
        current == Screen.Splash.route ||
        current == Screen.Login.route
    ) {
        return false
    }
    if (fromEntry != null) {
        if (currentBackStackEntry != fromEntry) {
            return false
        }
        if (!fromEntry.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            return false
        }
    }
    if (previousBackStackEntry == null) {
        return false
    }
    val currentEntry = currentBackStackEntry
    if (currentEntry != null && !currentEntry.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
        return false
    }
    lastPopTimeMs = now
    return popBackStack()
}

@Composable
fun LastWaveNavHost(
    navController: NavHostController = rememberNavController(),
) {
    val appRouteBridge: AppRouteNavBridge = hiltViewModel()
    val pendingAppRoute by appRouteBridge.routeNavigator.pendingRoute.collectAsStateWithLifecycle()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    LaunchedEffect(pendingAppRoute, currentRoute) {
        val route = pendingAppRoute
        if (route != null && currentRoute != null &&
            currentRoute != Screen.Splash.route && currentRoute != Screen.Login.route
        ) {
            if (currentRoute != route) {
                navController.navigate(route) {
                    launchSingleTop = true
                }
            }
            appRouteBridge.routeNavigator.consumeRoute()
        }
    }
    // "Explore this genre" from any track's context menu, anywhere in the
    // app — Home, Discover, Playlist, Search — routes here since Genres
    // is a pushed destination on THIS nav controller and none of those
    // screens hold a reference to it. See GenreExplorer's doc comment.
    val genreExplorerBridge: GenreExplorerNavBridge = hiltViewModel()
    val pendingGenre by genreExplorerBridge.pendingGenre.collectAsStateWithLifecycle()
    LaunchedEffect(pendingGenre) {
        if (pendingGenre != null) {
            navController.navigate(Screen.Genres.route) {
                launchSingleTop = true
            }
        }
    }

    val navBridge: ArtistAlbumNavBridge = hiltViewModel()
    LaunchedEffect(Unit) {
        navBridge.navigator.events.collect { target ->
            // Drill-down destinations MUST push a fresh back-stack entry every
            // time: launchSingleTop would collapse Artist A -> Artist B (or
            // Album X -> Album Y) into the top entry since they share one
            // destination node, leaving taps on similar artists / more-by
            // albums visibly dead and the detail ViewModel showing stale data.
            // Rapid double-tap dedup already lives in ArtistAlbumNavigator.
            when (target) {
                is ArtistAlbumNavTarget.Artist -> {
                    navController.navigate(Screen.ArtistDetail.createRoute(target.name, target.browseId))
                }
                is ArtistAlbumNavTarget.Album -> {
                    navController.navigate(Screen.AlbumDetail.createRoute(target.title, target.artist, target.browseId))
                }
            }
        }
    }

    // Home stays composed under pushed screens and only stops drawing while covered:
    // when NavHost disposed it, every back press rebuilt the Feed in one ~90 ms frame.
    val visibleEntries = navController.visibleEntries.collectAsState()
    val shellEntry = remember(currentBackStackEntry) {
        runCatching { navController.getBackStackEntry(Screen.MainShell.route) }.getOrNull()
    }
    val settingsEntry = remember(currentBackStackEntry) {
        runCatching { navController.getBackStackEntry(Screen.Settings.route) }.getOrNull()
    }
    var navPredictiveProgress by remember { mutableFloatStateOf(0f) }
    var navPredictiveCommitted by remember { mutableStateOf(false) }
    var navPredictiveToShell by remember { mutableStateOf(false) }
    var navPredictiveToSettings by remember { mutableStateOf(false) }
    var settingsPredictiveProgress by remember { mutableFloatStateOf(0f) }
    var settingsPredictiveCommitted by remember { mutableStateOf(false) }
    LaunchedEffect(currentBackStackEntry?.id) {
        if (navPredictiveCommitted || navPredictiveToShell || navPredictiveToSettings || settingsPredictiveCommitted) {
            withFrameNanos { }
            withFrameNanos { }
            navPredictiveCommitted = false
            navPredictiveToShell = false
            navPredictiveToSettings = false
            settingsPredictiveCommitted = false
        }
    }
    val shellStateHolder = rememberSaveableStateHolder()
    val settingsStateHolder = rememberSaveableStateHolder()
    // A skin page's links: only from a settled screen, so a double tap cannot push twice.
    val skinNavigate = remember(navController) {
        { route: String ->
            if (navController.currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true) navController.navigate(route)
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalSkinNavigate provides skinNavigate) { Box(Modifier.fillMaxSize()) {
        if (shellEntry != null) key(shellEntry.id) {
            KeptShell(
                navController = navController,
                entry = shellEntry,
                stateHolder = shellStateHolder,
                visibleEntries = visibleEntries,
                predictiveProgress = {
                    if (navController.currentDestination?.route == Screen.Settings.route) {
                        settingsPredictiveProgress
                    } else {
                        navPredictiveProgress
                    }
                },
                isPredictiveCommitted = { navPredictiveCommitted || settingsPredictiveCommitted },
                isPredictiveRevealed = {
                    (navPredictiveProgress > 0f &&
                        navController.previousBackStackEntry?.destination?.route == Screen.MainShell.route) ||
                        (settingsPredictiveProgress > 0f &&
                            navController.currentDestination?.route == Screen.Settings.route) ||
                        navPredictiveToShell
                },
            )
        }
        CompositionLocalProvider(
            LocalPredictiveBackProgressSink provides { p ->
                val prevRoute = navController.previousBackStackEntry?.destination?.route
                if (p > 0f) {
                    if (prevRoute == Screen.MainShell.route) navPredictiveToShell = true
                    if (prevRoute == Screen.Settings.route) navPredictiveToSettings = true
                } else if (!navPredictiveCommitted) {
                    navPredictiveToShell = false
                    navPredictiveToSettings = false
                }
                navPredictiveProgress = p
            },
            LocalPredictiveBackCommitSink provides { committed ->
                val prevRoute = navController.previousBackStackEntry?.destination?.route
                if (committed) {
                    if (prevRoute == Screen.MainShell.route) navPredictiveToShell = true
                    if (prevRoute == Screen.Settings.route) navPredictiveToSettings = true
                }
                navPredictiveCommitted = committed
            },
        ) {
            // Pushed destinations still draw above retained Settings. Register
            // Settings after NavHost so its placeholder cannot pop a subsection.
            Box(Modifier.fillMaxSize().zIndex(1f)) {
                RootNavHost(
                    navController,
                    isPredictiveCommitted = { navPredictiveCommitted || settingsPredictiveCommitted },
                    progress = { navPredictiveProgress },
                )
            }
        }
        if (settingsEntry != null) key(settingsEntry.id) {
            KeptSettings(
                navController = navController,
                entry = settingsEntry,
                stateHolder = settingsStateHolder,
                visibleEntries = visibleEntries,
                predictiveProgress = { navPredictiveProgress },
                isChildPredictiveCommitted = { navPredictiveCommitted },
                isSelfPredictiveCommitted = { settingsPredictiveCommitted },
                isPredictiveRevealed = {
                    (navPredictiveProgress > 0f &&
                        navController.previousBackStackEntry?.destination?.route == Screen.Settings.route) ||
                        navPredictiveToSettings
                },
                onSelfProgress = { p ->
                    if (p > 0f) navPredictiveToShell = true
                    else if (!settingsPredictiveCommitted) navPredictiveToShell = false
                    settingsPredictiveProgress = p
                },
                onSelfCommit = { committed ->
                    if (committed) navPredictiveToShell = true
                    settingsPredictiveCommitted = committed
                },
            )
        }
    } }
}

// Its own restart scope: LastWaveNavHost recomposes on every navigation, and
// re-running Home from there redrew every visible Feed row on each push and pop.
@Composable
private fun KeptShell(
    navController: NavHostController,
    entry: NavBackStackEntry,
    stateHolder: SaveableStateHolder,
    visibleEntries: State<List<NavBackStackEntry>>,
    predictiveProgress: () -> Float,
    isPredictiveCommitted: () -> Boolean,
    isPredictiveRevealed: () -> Boolean,
) {
    val currentEntry = navController.currentBackStackEntryAsState()
    val isShellCurrent = currentEntry.value?.id == entry.id
    val shellParallax = remember { Animatable(if (isShellCurrent) 0f else -1f) }
    LaunchedEffect(isShellCurrent) {
        val target = if (isShellCurrent) 0f else -1f
        if (isShellCurrent && isPredictiveCommitted()) {
            shellParallax.snapTo(0f)
        } else {
            shellParallax.animateTo(target, ExpressiveMotion.pageSlideFloatSpec())
        }
    }
    val showShell by remember(isPredictiveRevealed) {
        derivedStateOf {
            currentEntry.value?.id == entry.id ||
                visibleEntries.value.any { it.id == entry.id } ||
                isPredictiveRevealed()
        }
    }
    Box(
        // Still measured while covered, so coming back only re-places it; the read sits in
        // placement so a flip never recomposes Home.
        Modifier.fillMaxSize()
            .destinationBlur { if (isPredictiveRevealed()) predictiveProgress() else 0f }
            .graphicsLayer {
                val p = predictiveProgress().coerceIn(0f, 1f)
                val isRevealedByPredictive = p > 0f &&
                    (navController.previousBackStackEntry?.destination?.route == Screen.MainShell.route ||
                        navController.currentDestination?.route == Screen.Settings.route) &&
                    currentEntry.value?.id != entry.id
                translationX = when {
                    isRevealedByPredictive -> -size.width * 0.25f * (1f - p)
                    isPredictiveCommitted() -> 0f
                    else -> size.width * 0.25f * shellParallax.value
                }
            }
            .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                if (showShell) placeable.place(0, 0)
            }
        },
    ) {
        BackDispatchGate(suppressed = !isShellCurrent) {
        entry.LocalOwnersProvider(stateHolder) {
            // A skin that reorders or hides tabs changes what every page index means, so the shell starts over.
            key(com.lastwave.app.ui.skin.LocalSkin.current?.chrome?.navBar?.tabs?.joinToString { it.name }) {
            MainShell(
                isCurrent = { currentEntry.value?.id == entry.id },
                onOpenSettings = {
                    navController.navigate(Screen.Settings.route) { launchSingleTop = true }
                },
                onOpenSearch = { navController.navigate(Screen.Search.createRoute()) },
                onOpenDiscover = { navController.navigate(Screen.Discover.route) },
                onOpenGenres = { navController.navigate(Screen.Genres.route) },
                onOpenListeningStats = { navController.navigate(Screen.ListeningStats.route) },
                onOpenWrapped = { navController.navigate(Screen.Wrapped.route) { launchSingleTop = true } },
                onOpenPlaylist = { playlistId ->
                    navController.navigate(Screen.PlaylistDetail.createRoute(playlistId))
                },
                onOpenFeedPlaylist = { playlistId ->
                    // The id resolves asynchronously; if the user already left this shell entry,
                    // navigating from it throws "State must be at least CREATED to be moved to DESTROYED".
                    if (shouldNavigateFromShell(currentEntry.value?.id, entry.id)) {
                        navController.navigate(Screen.FeedPlaylistDetail.createRoute(playlistId))
                    }
                },
                onOpenNewReleases = {
                    navController.navigate(Screen.NewReleases.route)
                },
                onOpenDownloads = {
                    navController.navigate(Screen.Downloads.route)
                },
                onOpenPodcasts = {
                    navController.navigate(Screen.Podcasts.route)
                },
                onOpenPodcastShow = { showId ->
                    navController.navigate(Screen.PodcastShow.createRoute(showId))
                },
                onOpenYouTubeLogin = {
                    navController.navigate(Screen.YouTubeLogin.route)
                },
                onReturnToHome = {
                    if (navController.currentDestination?.route != Screen.MainShell.route) {
                        navController.popBackStack(Screen.MainShell.route, inclusive = false)
                    } else {
                        false
                    }
                },
            )
            }
        }
        }
    }
}

@Composable
private fun KeptSettings(
    navController: NavHostController,
    entry: NavBackStackEntry,
    stateHolder: SaveableStateHolder,
    visibleEntries: State<List<NavBackStackEntry>>,
    predictiveProgress: () -> Float,
    isChildPredictiveCommitted: () -> Boolean,
    isSelfPredictiveCommitted: () -> Boolean,
    isPredictiveRevealed: () -> Boolean,
    onSelfProgress: (Float) -> Unit,
    onSelfCommit: (Boolean) -> Unit,
) {
    val currentEntry = navController.currentBackStackEntryAsState()
    val isSettingsCurrent = currentEntry.value?.id == entry.id
    val inVisibleEntries = visibleEntries.value.any { it.id == entry.id }
    val isExitingToMainShell = !isSettingsCurrent &&
        inVisibleEntries &&
        currentEntry.value?.destination?.route == Screen.MainShell.route
    // 1f = offscreen right (initial push), 0f = settled, -1f = parallax left under child route.
    val settingsSlide = remember { Animatable(1f) }
    LaunchedEffect(isSettingsCurrent, isExitingToMainShell) {
        when {
            isSettingsCurrent && isChildPredictiveCommitted() -> settingsSlide.snapTo(0f)
            isSettingsCurrent -> settingsSlide.animateTo(0f, ExpressiveMotion.pageSlideFloatSpec())
            isExitingToMainShell && isSelfPredictiveCommitted() -> settingsSlide.snapTo(1f)
            isExitingToMainShell -> settingsSlide.animateTo(1f, ExpressiveMotion.pageSlideFloatSpec())
            else -> settingsSlide.animateTo(-1f, ExpressiveMotion.pageSlideFloatSpec())
        }
    }
    val showSettings by remember(isSettingsCurrent, inVisibleEntries, isExitingToMainShell, isPredictiveRevealed) {
        derivedStateOf {
            (isSettingsCurrent || inVisibleEntries || isPredictiveRevealed()) &&
                !(isExitingToMainShell && isSelfPredictiveCommitted())
        }
    }
    Box(
        Modifier.fillMaxSize()
            .destinationBlur { if (isPredictiveRevealed()) predictiveProgress() else 0f }
            .graphicsLayer {
                val p = predictiveProgress().coerceIn(0f, 1f)
                val childRevealsSettings = p > 0f &&
                    navController.previousBackStackEntry?.destination?.route == Screen.Settings.route &&
                    !isSettingsCurrent
                translationX = when {
                    childRevealsSettings -> -size.width * 0.25f * (1f - p)
                    isSettingsCurrent && isChildPredictiveCommitted() -> 0f
                    settingsSlide.value > 0f -> size.width * settingsSlide.value
                    else -> size.width * 0.25f * settingsSlide.value
                }
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    if (showSettings) placeable.place(0, 0)
                }
            },
    ) {
        BackDispatchGate(suppressed = !isSettingsCurrent) {
            entry.LocalOwnersProvider(stateHolder) {
                CompositionLocalProvider(
                    LocalPredictiveBackProgressSink provides onSelfProgress,
                    LocalPredictiveBackCommitSink provides onSelfCommit,
                ) {
                    SettingsScreen(
                        onBack = {
                            // Entry identity already prevents double pops. A child route may
                            // have just closed inside the global debounce interval.
                            if (navController.currentBackStackEntry === entry &&
                                entry.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                                navController.previousBackStackEntry != null) navController.popBackStack()
                        },
                        onLoggedOut = {
                            navController.navigate(Screen.Login.route) {
                                popUpTo(Screen.MainShell.route) { inclusive = true }
                            }
                        },
                        onOpenDownloads = { navController.navigate(Screen.Downloads.route) },
                        onOpenStorage = { navController.navigate(Screen.Storage.route) },
                        onOpenModules = { navController.navigate(Screen.ProviderModules.route) },
                        onOpenMarketplace = { navController.navigate(Screen.Marketplace.route) },
                        onOpenHomeSections = { navController.navigate(Screen.HomeSections.route) },
                        onOpenExcludedSongs = { navController.navigate(Screen.ExcludedSongs.route) },
                        onOpenYouTubeImport = { navController.navigate(Screen.YouTubeImport.route) },
                        onOpenYouTubeLogin = { navController.navigate(Screen.YouTubeLogin.route) },
                        onOpenSpotifyLogin = { navController.navigate(Screen.SpotifyLogin.route) },
                        onOpenSpotifyTokenImport = { navController.navigate(Screen.SpotifyTokenImport.route) },
                        onOpenExternalImport = { navController.navigate(Screen.ExternalPlaylistImport.route) },
                        onOpenJam = { navController.navigate(Screen.Jam.createRoute()) },
                        onOpenCompanion = { navController.navigate(Screen.DesktopRemote.route) },
                    )
                }
            }
        }
    }
}

internal fun previewEntryId(current: String?, previous: String?, route: String?, progress: Float): String? =
    previous?.takeIf {
        progress > 0f && current != null && current != previous && route != null &&
            route != Screen.MainShell.route && route != Screen.Settings.route && route != Screen.Splash.route
    }

private typealias RouteBody = @Composable (NavBackStackEntry) -> Unit

@Composable
private fun RootNavHost(
    navController: NavHostController,
    isPredictiveCommitted: () -> Boolean = { false },
    progress: () -> Float,
) {
    val skinTheme = com.lastwave.app.ui.skin.LocalSkin.current?.theme
    val transitions = com.lastwave.app.ui.theme.LocalRenderingPolicy.current.decorativeMotion
    val skinEnter = com.lastwave.app.ui.skin.SkinTransitions.enter(skinTheme)
    val skinExit = com.lastwave.app.ui.skin.SkinTransitions.exit(skinTheme)
    com.lastwave.app.ui.skin.SkinSoundOnChange(
        navController.currentBackStackEntryAsState().value?.destination?.route,
        com.lastwave.app.data.skin.SkinSound.SCREEN,
    )
    // Navigation 2.7 disposes pushed content after its exit transition. Register the same
    // body for previews, with the previous entry’s arguments, ViewModels and saved scroll state.
    val bodies = remember(navController) { mutableMapOf<String, RouteBody>() }
    val pages = rememberSaveableStateHolder()
    val previewOwners = rememberSaveableStateHolder()
    fun NavGraphBuilder.page(
        route: String,
        arguments: List<NamedNavArgument> = emptyList(),
        content: RouteBody,
    ) {
        bodies[route] = content
        composable(route, arguments = arguments) { entry ->
            pages.SaveableStateProvider(entry.id) { content(entry) }
            DisposableEffect(entry) {
                onDispose {
                    if (entry.lifecycle.currentState == Lifecycle.State.DESTROYED) pages.removeState(entry.id)
                }
            }
        }
    }
    val dragging by remember(progress) { derivedStateOf { progress() > 0f } }
    val current by navController.currentBackStackEntryAsState()
    if (dragging && !isPredictiveCommitted()) {
        val previous = navController.previousBackStackEntry
        val route = previous?.destination?.route
        val id = previewEntryId(current?.id, previous?.id, route, 1f)
        val body = route?.let(bodies::get)
        if (id != null && previous != null && body != null && navController.visibleEntries.value.none { it.id == id }) {
            key(id) {
                BackPreview(progress) {
                    previous.LocalOwnersProvider(previewOwners) {
                        pages.SaveableStateProvider(id) { body(previous) }
                    }
                }
            }
        }
    }
    NavHost(
        navController = navController,
        startDestination = Screen.Splash.route,
        modifier = Modifier.fillMaxSize(),
        enterTransition = {
            if (!transitions || initialState.destination.route == Screen.Splash.route) EnterTransition.None
            else skinEnter ?: ExpressiveMotion.forwardEnter()
        },
        exitTransition = {
            if (!transitions || initialState.destination.route == Screen.Splash.route) ExitTransition.None
            else skinExit ?: ExpressiveMotion.forwardExit()
        },
        popEnterTransition = {
            if (!transitions || isPredictiveCommitted()) {
                EnterTransition.None
            } else {
                skinEnter ?: ExpressiveMotion.backEnter()
            }
        },
        popExitTransition = {
            if (!transitions || isPredictiveCommitted()) {
                ExitTransition.None
            } else {
                skinExit ?: ExpressiveMotion.backExit()
            }
        },
    ) {

        // Wait for stored account and addon settings to avoid flashing Login.
        page(Screen.Splash.route) {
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
        }

        page(Screen.Login.route) {
            val authViewModel: AuthViewModel = hiltViewModel()
            val gateViewModel: LaunchGateViewModel = hiltViewModel()
            val gateTarget by gateViewModel.gateTarget.collectAsStateWithLifecycle()
            val webAuthState by authViewModel.webAuthState.collectAsStateWithLifecycle()

            // YouTube sign-in pops back here before forwarding to MainShell.
            if (!LocalBackPreview.current) LaunchedEffect(gateTarget, webAuthState) {
                if (gateTarget == LaunchGateViewModel.GateTarget.MainShell &&
                    webAuthState == com.lastwave.app.ui.auth.WebAuthState.Idle
                ) {
                    navController.navigate(Screen.MainShell.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    }
                }
            }

            val restoreError = (webAuthState as? com.lastwave.app.ui.auth.WebAuthState.Error)?.message
            val restoring = webAuthState == com.lastwave.app.ui.auth.WebAuthState.RestoringBackup
            LoginScreen(
                onLoginWithYouTube = {
                    navController.navigate(Screen.YouTubeLogin.route)
                },
                onContinueAsGuest = {
                    authViewModel.continueAsGuest()
                },
                onRestoreBackupAndSignIn = authViewModel::restoreBackupOnly,
                onDismissError = authViewModel::dismissError,
                errorMessage = restoreError,
                isBusy = restoring,
                onOpenDownloads = {
                    navController.navigate(Screen.Downloads.route)
                },
            )
        }

        // Post-login container: Material3 bottom nav with Home/
        // Playlists as swipeable tabs. Settings, Search, and Discover are
        // NOT tabs — they're pushed screens reached from Home's top app bar
        // (profile icon / search icon / discover icon), on this same root
        // nav controller, so they can pop back cleanly and (on log out /
        // clear session) return all the way to Login.
        // Drawn by LastWaveNavHost underneath, so it survives pushes.
        // Keep full size so NavHost never shrinks its animated clip box to 0x0 at TopStart.
        page(Screen.MainShell.route) {
            Box(Modifier.fillMaxSize())
        }

        // Every pushed-on-top destination below is wrapped in
        // PredictiveBackScreen so Android's predictive back gesture (drag
        // in from the edge) scales/rounds/dims the screen in real time
        // instead of using a canned pop transition — see its doc comment
        // for exactly what it does and does not animate. The screen's own
        // onBack (its toolbar back button) still pops directly; the wrap
        // only adds the gesture-driven path, it doesn't replace the
        // button's.
        page(Screen.Genres.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                GenresScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                )
            }
        }

        page(Screen.ListeningStats.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.stats.ListeningStatsScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                )
            }
        }

        // Drawn by KeptSettings underneath RootNavHost so routes pushed from Settings
        // (Provider Modules, Jam, Desktop remote, Downloads, etc.) reveal it on predictive back.
        page(Screen.Settings.route) {
            Box(Modifier.fillMaxSize())
        }

        page(Screen.DesktopRemote.route) { backStackEntry ->
            val onBack: () -> Unit = { navController.safePopBackStack(backStackEntry) }
            PredictiveBackScreen(
                onBack = onBack,
                backgroundColor = Color.Transparent,
                cardBackgroundColor = MaterialTheme.colorScheme.background,
            ) {
                com.lastwave.app.ui.companion.CompanionScreen(onBack = onBack)
            }
        }

      page(Screen.SpotifyLogin.route) { backStackEntry ->
      PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
      com.lastwave.app.ui.settings.SpotifyLoginScreen(
      onBack = { navController.safePopBackStack(backStackEntry) },
      onConnected = { navController.safePopBackStack(backStackEntry) },
      )
      }
      }

      page(Screen.SpotifyTokenImport.route) { backStackEntry ->
      PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
      com.lastwave.app.ui.settings.SpotifyLoginScreen(
      onBack = { navController.safePopBackStack(backStackEntry) },
      onConnected = { navController.safePopBackStack(backStackEntry) },
      openManualEntryInitially = true,
      )
      }
      }

        page(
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
            if (!LocalBackPreview.current) androidx.compose.runtime.LaunchedEffect(code) {
                if (!code.isNullOrBlank()) {
                    jamViewModel.setPendingCode(code)
                }
            }
            com.lastwave.app.ui.jam.JamScreen(
                viewModel = jamViewModel,
                onBack = { navController.safePopBackStack(backStackEntry) },
                predictiveBackBackgroundColor = Color.Transparent,
                predictiveBackCardBackgroundColor = MaterialTheme.colorScheme.background,
            )
        }

        page(Screen.YouTubeImport.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.settings.YouTubePlaylistImportScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onImportSuccess = {
                        navController.safePopBackStack(backStackEntry)
                    },
                )
            }
        }

        page(Screen.YouTubeLogin.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.settings.YouTubeLoginScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onConnected = { navController.safePopBackStack(backStackEntry) },
                )
            }
        }

        page(Screen.ExternalPlaylistImport.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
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

        page(Screen.Downloads.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.settings.DownloadsScreen(onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }

        page(Screen.Storage.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.settings.StorageScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenDownloads = { navController.navigate(Screen.Downloads.route) },
                )
            }
        }

        page(Screen.ProviderModules.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.settings.ModulesScreen(onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }

        page(Screen.Marketplace.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.skin.MarketplaceScreen(onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }

        page(Screen.SkinPage.route) { backStackEntry ->
            val id = backStackEntry.arguments?.getString("id").orEmpty()
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.skin.SkinOwnPage(id, onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }

        page(Screen.HomeSections.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.settings.HomeSectionsScreen(onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }

        page(Screen.ExcludedSongs.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.settings.ExcludedSongsScreen(onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }


        page(
            route = Screen.Search.route,
            arguments = listOf(
                androidx.navigation.navArgument("q") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                SkinPageSlot(SkinReplace.SEARCH, onBack = { navController.safePopBackStack(backStackEntry) }) { SearchScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenArtist = { name, browseId ->
                        navController.navigate(Screen.ArtistDetail.createRoute(name, browseId))
                    },
                    onOpenAlbum = { title, artist, browseId ->
                        navController.navigate(Screen.AlbumDetail.createRoute(title, artist, browseId))
                    },
                    onOpenPlaylist = { playlistId ->
                        navController.navigate(Screen.FeedPlaylistDetail.createRoute(playlistId))
                    },
                ) }
            }
        }

        page(Screen.Discover.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                DiscoverScreen(onBack = { navController.safePopBackStack(backStackEntry) })
            }
        }

        page(Screen.NewReleases.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.newreleases.NewReleasesScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                )
            }
        }

        page(com.lastwave.app.ui.moods.MoodsRoutes.GROUPS) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.moods.MoodsScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                )
            }
        }

        page(
            route = com.lastwave.app.ui.moods.MoodsRoutes.CATEGORY,
            arguments = listOf("browseId", "params", "title").map { name ->
                androidx.navigation.navArgument(name) {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                }
            },
        ) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.moods.MoodsCategoryScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenPlaylist = { playlistId ->
                        navController.navigate(Screen.FeedPlaylistDetail.createRoute(playlistId))
                    },
                    onOpenAlbum = { title, artist, browseId ->
                        navController.navigate(Screen.AlbumDetail.createRoute(title, artist, browseId))
                    },
                )
            }
        }

        page(Screen.Podcasts.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.podcast.PodcastsScreen(
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenShow = { showId ->
                        navController.navigate(Screen.PodcastShow.createRoute(showId))
                    },
                )
            }
        }

        page(
            route = Screen.PodcastShow.route,
            arguments = listOf(
                androidx.navigation.navArgument("showId") {
                    type = androidx.navigation.NavType.StringType
                },
            ),
        ) { backStackEntry ->
            val showId = backStackEntry.arguments?.getString("showId").orEmpty()
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.podcast.PodcastShowScreen(
                    showId = showId,
                    onBack = { navController.safePopBackStack(backStackEntry) },
                )
            }
        }

        page(
            route = Screen.FeedPlaylistDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("playlistId") {
                    type = androidx.navigation.NavType.StringType
                },
            ),
        ) { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getString("playlistId").orEmpty()
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                SkinPageSlot(SkinReplace.PLAYLIST, { navController.safePopBackStack(backStackEntry) }, { com.lastwave.app.ui.skin.feedPlaylistSubject(playlistId) }) {
                com.lastwave.app.ui.feed.FeedPlaylistDetailScreen(
                    playlistId = playlistId,
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenYouTubeLogin = { navController.navigate(Screen.YouTubeLogin.route) },
                ) }
            }
        }

        page(
            route = Screen.PlaylistDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("playlistId") {
                    type = androidx.navigation.NavType.LongType
                },
                androidx.navigation.navArgument("offlineId") {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getLong("playlistId") ?: return@page
            val offlineId = backStackEntry.arguments?.getString("offlineId")
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                SkinPageSlot(SkinReplace.PLAYLIST, { navController.safePopBackStack(backStackEntry) }, { com.lastwave.app.ui.skin.playlistSubject(playlistId) }) {
                com.lastwave.app.ui.playlist.PlaylistDetailScreen(
                    playlistId = playlistId,
                    initialOfflinePlaylistId = offlineId,
                    onBack = { navController.safePopBackStack(backStackEntry) },
                ) }
            }
        }

        page(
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
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                SkinPageSlot(SkinReplace.ARTIST, { navController.safePopBackStack(backStackEntry) }, { com.lastwave.app.ui.skin.artistSubject(artistName, browseId) }) {
                com.lastwave.app.ui.artist.ArtistDetailScreen(
                    artistName = artistName,
                    browseId = browseId,
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenAlbum = { title, artist, id ->
                        navController.navigate(Screen.AlbumDetail.createRoute(title, artist, id))
                    },
                    onOpenArtist = { name, id ->
                        navController.navigate(Screen.ArtistDetail.createRoute(name, id))
                    },
                ) }
            }
        }

        page(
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
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                SkinPageSlot(SkinReplace.ALBUM, { navController.safePopBackStack(backStackEntry) }, { com.lastwave.app.ui.skin.albumSubject(albumTitle, artistName, browseId) }) {
                com.lastwave.app.ui.album.AlbumDetailScreen(
                    albumTitle = albumTitle,
                    artistName = artistName,
                    browseId = browseId,
                    onBack = { navController.safePopBackStack(backStackEntry) },
                    onOpenArtist = { name, id ->
                        navController.navigate(Screen.ArtistDetail.createRoute(name, id))
                    },
                    onOpenAlbum = { title, artist, id ->
                        navController.navigate(Screen.AlbumDetail.createRoute(title, artist, id))
                    },
                ) }
            }
        }

        page(Screen.Wrapped.route) { backStackEntry ->
            PredictiveBackScreen(onBack = { navController.safePopBackStack(backStackEntry) }, backgroundColor = Color.Transparent, cardBackgroundColor = MaterialTheme.colorScheme.background) {
                com.lastwave.app.ui.wrapped.WrappedRoute(
                    onClose = { navController.safePopBackStack(backStackEntry) },
                )
            }
        }
    }
}
