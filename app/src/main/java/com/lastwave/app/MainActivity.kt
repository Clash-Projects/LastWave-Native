package com.lastwave.app

import com.lastwave.app.ui.common.LaunchBrandHost
import com.lastwave.app.ui.common.launchBrandVisible
import com.lastwave.app.ui.common.shouldAnimateLaunch
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.common.LocalArtworkViewModel
import com.lastwave.app.ui.common.LocalArtworkCellular
import com.lastwave.app.util.AppLocaleManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.lastwave.app.data.local.AppIconManager
import com.lastwave.app.data.repository.LastFmAuthCallbackCoordinator
import com.lastwave.app.ui.navigation.LastWaveNavHost
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.PlayerHost
import com.lastwave.app.ui.theme.LastWaveTheme
import com.lastwave.app.ui.theme.ThemeViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject


// Last.fm redirects its Custom Tab to this Activity after approval.
@AndroidEntryPoint
open class MainShellActivity : androidx.fragment.app.FragmentActivity() {

    @Inject
    lateinit var lastFmAuthCallback: LastFmAuthCallbackCoordinator

    @Inject
    lateinit var linkPlaybackResolver: dagger.Lazy<com.lastwave.app.playback.LinkPlaybackResolver>

    @Inject
    lateinit var appRouteNavigator: dagger.Lazy<com.lastwave.app.ui.navigation.AppRouteNavigator>

    @Inject
    lateinit var settingsPreferences: com.lastwave.app.data.local.SettingsPreferences

    @Inject
    lateinit var appLocaleManager: AppLocaleManager

    @Inject
    lateinit var trackDownloadManager: dagger.Lazy<com.lastwave.app.data.download.TrackDownloadManager>

    @Inject
    lateinit var musicPlayer: dagger.Lazy<com.lastwave.app.playback.MusicPlayer>

    @Inject
    lateinit var sdui: dagger.Lazy<com.lastwave.app.data.sdui.SduiRepository>

    private val launchIcon by lazy { AppIconManager.currentIcon(this) }

    private val audioPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { trackDownloadManager.get().restoreDownloadsAfterReinstall() }
            }
        }
        com.lastwave.app.util.BatteryOptimizationHelper.requestUnrestrictedOnce(this)
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        checkAndRequestAudioPermission()
    }

    override fun attachBaseContext(newBase: Context) {
        // FragmentActivity gets no AppCompat locale backport, so pin the
        // selected locale here on every creation (all API levels).
        super.attachBaseContext(AppLocaleManager.wrap(newBase))
    }

    // Discard corrupted Compose/SavedState bundles (e.g. across app upgrade or icon-alias swap).
    private fun sanitizeSavedState(bundle: Bundle?): Bundle? {
        bundle ?: return null
        return try {
            unparcelRecursively(bundle)
            bundle
        } catch (error: Throwable) {
            android.util.Log.w(STARTUP_TAG, "Discarding incompatible savedInstanceState", error)
            null
        }
    }

    private fun unparcelRecursively(bundle: Bundle) {
        bundle.classLoader = classLoader
        @Suppress("DEPRECATION")
        for (key in bundle.keySet()) {
            val value = bundle.get(key)
            if (value is Bundle) unparcelRecursively(value)
            else if (value is ArrayList<*>) {
                value.forEach { if (it is Bundle) unparcelRecursively(it) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        StartupTrail.mark("activity.onCreate.start")
        setTheme(launchIcon.splashThemeRes)
        // Must be called before super.onCreate() and before setContent().
        val splashScreen = runCatching { installSplashScreen() }
            .onFailure { android.util.Log.e(STARTUP_TAG, "Splash compatibility layer unavailable", it) }
            .getOrNull()
        val restoredState = sanitizeSavedState(savedInstanceState)
        super.onCreate(restoredState)
        AppIconManager.updateSplashTheme(this, launchIcon)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Adopt choices made via system Settings -> App languages so the
            // in-app picker shows the truth. The framework recreates us itself.
            lifecycleScope.launch {
                runCatching { appLocaleManager.syncFromSystemIfNeeded() }
            }
        } else {
            // No framework per-app locales here: recreate once per language
            // change so attachBaseContext re-wraps with the new locale.
            // drop(1) skips the initial emission — recreation never loops.
            lifecycleScope.launch {
                runCatching {
                    settingsPreferences.settings
                        .map { it.appLanguageTag }
                        .distinctUntilChanged()
                        .drop(1)
                        .collect { recreate() }
                }
            }
        }
        // Launch intents (play-from-search, shared/opened links, deep nav) must
        // only be consumed on the first creation. On rotation or config-change
        // recreation (savedInstanceState != null) re-running them would re-fire
        // playback or re-navigate; subsequent intents arrive via onNewIntent.
        if (savedInstanceState == null) {
            runCatching { lastFmAuthCallback.capture(intent) }
                .onFailure { android.util.Log.e(STARTUP_TAG, "Auth callback ignored during startup", it) }
            handlePlaybackIntent(intent)
            handleNavigationIntent(intent)
        }
        val animate = shouldAnimateLaunch(intent, savedInstanceState != null)
        val pending = androidx.compose.runtime.mutableStateOf(animate && splashScreen != null)
        val handoff = androidx.compose.runtime.mutableStateOf<androidx.core.splashscreen.SplashScreenViewProvider?>(null)
        if (pending.value) {
            runCatching {
                splashScreen?.setOnExitAnimationListener { provider ->
                    if (pending.value && !isFinishing && !isDestroyed) handoff.value = provider
                    else provider.remove()
                    pending.value = false
                }
            }.onFailure { pending.value = false }
            // Some OEMs omit the callback. The first Compose frame already holds the mark.
            window.decorView.postDelayed({ pending.value = false }, 2500L)
        }
        var waitingForRoute = savedInstanceState == null
        val deadline = android.os.SystemClock.uptimeMillis() + 1200L
        splashScreen?.setKeepOnScreenCondition {
            waitingForRoute && android.os.SystemClock.uptimeMillis() < deadline
        }
        runCatching {
            enableEdgeToEdge(
                statusBarStyle = androidx.activity.SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ),
                navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ),
            )
        }
        val firstRun = com.lastwave.app.data.local.FirstRun(this)
        val settingUp = androidx.compose.runtime.mutableStateOf(firstRun.step != null)
        if (restoredState == null && !settingUp.value) {
            val needsNotificationPermission = !firstRun.completed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

            if (needsNotificationPermission) {
                runCatching { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    .onFailure {
                        android.util.Log.w(STARTUP_TAG, "Notification permission request skipped", it)
                        checkAndRequestAudioPermission()
                    }
            } else {
                checkAndRequestAudioPermission()
            }
        }

        // Defer MusicPlayer and SDUI construction until onboarding finishes so the
        // Welcome screen doesn't pull in the entire playback/network graph.
        lifecycleScope.launch {
            androidx.compose.runtime.snapshotFlow { settingUp.value }.first { !it }
            repeatOnLifecycle(Lifecycle.State.STARTED) { musicPlayer.get().desktop.keepSynced() }
        }
        lifecycleScope.launch {
            androidx.compose.runtime.snapshotFlow { settingUp.value }.first { !it }
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                sdui.get().keepFresh()
            }
        }

        setContent {
            val themeViewModel: ThemeViewModel = hiltViewModel()
            val themeState by themeViewModel.uiState.collectAsStateWithLifecycle()
            val skins by themeViewModel.skins.collectAsStateWithLifecycle()

            LastWaveTheme(themeState = themeState, skins = skins) {
                val currentConfig = androidx.compose.ui.platform.LocalViewConfiguration.current
                val customViewConfig = androidx.compose.runtime.remember(currentConfig) {
                    object : androidx.compose.ui.platform.ViewConfiguration by currentConfig {
                        override val touchSlop: Float
                            get() = currentConfig.touchSlop * 1.5f
                        override val minimumTouchTargetSize: androidx.compose.ui.unit.DpSize
                            get() = androidx.compose.ui.unit.DpSize(48.dp, 48.dp)
                    }
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalViewConfiguration provides customViewConfig
                ) {
                    val navController = rememberNavController()
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
                    val currentRoute = backStackEntry?.destination?.route
                    val hasBottomNavigation = currentRoute == Screen.MainShell.route &&
                        !com.lastwave.app.ui.theme.LocalHideNavTabs.current &&
                        visibleEntries.none { it.destination.route != Screen.MainShell.route }
                    val isJamScreen = currentRoute == Screen.Jam.route || currentRoute?.startsWith("jam") == true
                    val isWrappedScreen = currentRoute == Screen.Wrapped.route

                    val isWebLoginScreen = currentRoute == Screen.SpotifyLogin.route ||
                        currentRoute == Screen.SpotifyTokenImport.route ||
                        currentRoute == Screen.YouTubeLogin.route

                    val artworkVm: ArtworkViewModel = hiltViewModel()
                    val artworkCellular by artworkVm.isCellular.collectAsStateWithLifecycle()

                    CompositionLocalProvider(
                        LocalArtworkViewModel provides artworkVm,
                        LocalArtworkCellular provides artworkCellular,
                    ) {
                        val ready = settingUp.value || (currentRoute != null && currentRoute != Screen.Splash.route)
                        androidx.compose.runtime.SideEffect { if (ready) waitingForRoute = false }
                        LaunchBrandHost(
                            animate = animate,
                            splash = handoff.value,
                            pending = pending.value,
                            onHandoff = { handoff.value = null },
                            appIcon = launchIcon,
                            hasHeader = currentRoute == Screen.MainShell.route,
                        ) {
                            if (settingUp.value) {
                                com.lastwave.app.ui.setup.SetupHost(firstRun) {
                                    settingUp.value = false
                                    checkAndRequestAudioPermission()
                                }
                                return@LaunchBrandHost
                            }
                            PlayerHost(
                                hasBottomNavigation = hasBottomNavigation,
                                material3NavigationEnabled = themeState.md3NavBar,
                                hideMiniPlayer = isJamScreen || isWrappedScreen || currentRoute == Screen.DesktopRemote.route,
                                webContentScreen = isWebLoginScreen,
                            ) {
                                LastWaveNavHost(navController)
                            }
                            val interactive = ready && !launchBrandVisible()
                            if (interactive) com.lastwave.app.ui.update.AppUpdateDialogHost()
                            com.lastwave.app.ui.skin.SkinIntro(com.lastwave.app.ui.skin.LocalSkin.current, ready = interactive)
                        }
                    }
                }
            }
        }
        StartupTrail.mark("activity.content.set")
        // First drawn frame: if the process dies between content.set and
        // here, the killer lives in first composition (theme/backdrop/mini
        // player init). Past this point the UI is alive.
        runCatching {
            window.decorView.viewTreeObserver.addOnPreDrawListener(
                object : android.view.ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        runCatching {
                            window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
                        }
                        StartupTrail.mark("activity.firstFrame")
                        return true
                    }
                },
            )
        }
    }

    /** Display mode id already applied to this window; avoids re-applying on every resume. */
    private var appliedDisplayModeId: Int = -1

    override fun onResume() {
        super.onResume()
        // Apply the display-mode preference only after the first post-resume frame has been
        // committed to HWUI's RenderThread, so changing window attributes does not race the
        // surface being recreated (seen as a native SIGTRAP in libhwui on resume,
        // LASTWAVE-ANDROID-1).
        runAfterNextFrameCommit {
            if (!isFinishing && !isDestroyed) requestHighestSupportedRefreshRate()
        }
    }

    /**
     * Runs [action] once, on the UI thread, after the next frame has been committed to the
     * RenderThread (one-shot ViewTreeObserver frame-commit callback, API 29 = default minSdk).
     * Builds with a lower `-PminSdk` override fall back to a plain UI-thread post.
     */
    private fun runAfterNextFrameCommit(action: () -> Unit) {
        val decorView = window.decorView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            decorView.viewTreeObserver.registerFrameCommitCallback { action() }
            // Make sure a frame is actually scheduled so the callback is not left waiting.
            decorView.invalidate()
        } else {
            decorView.post { action() }
        }
    }

    /**
     * Buffered log records are written on a 200ms cadence, so anything logged
     * just before the app leaves the foreground would otherwise sit unwritten
     * until the next launch.
     */
    override fun onStop() {
        super.onStop()
        com.lastwave.app.diagnostics.AppLog.flushAsync()
    }

    /**
     * Marks the session as ended on purpose, so the next launch does not report
     * a phantom "ended without a clean-shutdown marker".
     *
     * `isFinishing` excludes configuration changes, which destroy and recreate
     * this activity while the session is plainly still alive.
     */
    override fun onDestroy() {
        if (isFinishing) {
            com.lastwave.app.diagnostics.Diagnostics.markCleanShutdown(this)
        }
        super.onDestroy()
    }

    /**
     * Ask the window scheduler for the panel's fastest supported rate. This is
     * a preference, not a forced mode: Android can still lower it for battery,
     * thermals or a user's display setting, and 60 Hz panels remain at 60 Hz.
     */
    @Suppress("DEPRECATION")
    private fun requestHighestSupportedRefreshRate() {
        runCatching {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display ?: windowManager.defaultDisplay
            } else {
                windowManager.defaultDisplay
            }
            val currentMode = display.mode
            val matchingModes = display.supportedModes.filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }
            val highestMode = matchingModes.maxByOrNull { it.refreshRate } ?: currentMode
            if (highestMode.modeId == appliedDisplayModeId) return@runCatching
            val attributes = window.attributes
            var changed = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && attributes.preferredDisplayModeId != highestMode.modeId) {
                attributes.preferredDisplayModeId = highestMode.modeId
                changed = true
            }
            if (attributes.preferredRefreshRate != highestMode.refreshRate) {
                attributes.preferredRefreshRate = highestMode.refreshRate
                changed = true
            }
            if (changed) {
                io.sentry.Sentry.addBreadcrumb(
                    io.sentry.Breadcrumb().apply {
                        category = "ui.display"
                        message = "preferred display mode change"
                        level = io.sentry.SentryLevel.INFO
                        setData("from_mode_id", currentMode.modeId)
                        setData("to_mode_id", highestMode.modeId)
                        setData("refresh_rate", highestMode.refreshRate)
                    },
                )
                window.attributes = attributes
            }
            appliedDisplayModeId = highestMode.modeId
        }
    }

    private fun handlePlaybackIntent(intent: Intent?) {
        if (intent?.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            val playbackIntent = Intent(this, com.lastwave.app.playback.MusicPlaybackService::class.java)
                .setAction(intent.action)
            intent.extras?.let { playbackIntent.putExtras(it) }
            androidx.core.content.ContextCompat.startForegroundService(this, playbackIntent)
            return
        }
        val uri = intent?.data ?: intent?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        val scheme = uri?.scheme.orEmpty().lowercase()
        val host = uri?.host.orEmpty().lowercase()
        val isSupportedMusicLink = intent?.action == Intent.ACTION_VIEW &&
            (scheme == "http" || scheme == "https") &&
            (host == "youtube.com" || host == "www.youtube.com" ||
                host == "m.youtube.com" || host == "music.youtube.com" || host == "youtu.be" ||
                host == "open.spotify.com" || host == "spotify.link")
        val isLocalAudioIntent = intent?.action == Intent.ACTION_VIEW &&
            (scheme == "content" || scheme == "file") &&
            uri != null
        val hasPlaybackTarget = isSupportedMusicLink || isLocalAudioIntent || intent?.action == Intent.ACTION_SEND
        if (hasPlaybackTarget) {
            runCatching { linkPlaybackResolver.get().handleIntent(intent) }
        }
    }

    private fun handleNavigationIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == com.lastwave.app.data.newreleases.NewReleaseNotifications.ACTION_OPEN) {
            val destination = com.lastwave.app.data.newreleases.NewReleaseNotifications.destination(intent)
            runCatching { appRouteNavigator.get().navigateTo(destination) }
            return
        }
        if (intent.getStringExtra("widget_navigation") == "search") {
            runCatching { appRouteNavigator.get().navigateTo(Screen.Search.createRoute()) }
            return
        }
        if (intent.action == com.lastwave.app.widget.wave.WaveWidgetNavigation.ACTION_OPEN_NOW_PLAYING) {
            com.lastwave.app.widget.wave.WaveWidgetNavigation.requestOpen()
            return
        }
        val uri = intent.data
        val isJamDeepLink = (uri?.scheme == "lastwave" && (uri.host == "jam" || uri.host == "sync")) ||
            ((uri?.scheme == "https" || uri?.scheme == "http") && (uri?.host == "jam.clashgram.org" || uri?.host == "jam.clashprojects.qd.je"))
        if (isJamDeepLink) {
            val code = uri?.getQueryParameter("code")
            runCatching { appRouteNavigator.get().navigateTo(Screen.Jam.createRoute(code)) }
            return
        }
        if (uri?.scheme == "lastwave" && uri.host == "sdui") {
            val code = uri.getQueryParameter("preview").orEmpty()
            lifecycleScope.launch {
                when (sdui.get().openPreview(code)) {
                    "home" -> appRouteNavigator.get().tabRequests.emit(com.lastwave.app.ui.shell.MainTab.FEED)
                    "settings" -> appRouteNavigator.get().navigateTo(Screen.Settings.route)
                }
            }
            return
        }
        val isDownloadsTarget = intent.action == com.lastwave.app.data.download.TrackDownloadManager.ACTION_VIEW_DOWNLOADS ||
            intent.getStringExtra(com.lastwave.app.data.download.TrackDownloadManager.EXTRA_NAVIGATE_TO) == Screen.Downloads.route
        if (isDownloadsTarget) {
            runCatching { appRouteNavigator.get().navigateTo(Screen.Downloads.route) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runCatching { lastFmAuthCallback.capture(intent) }
        handlePlaybackIntent(intent)
        handleNavigationIntent(intent)
    }

    private fun checkAndRequestAudioPermission() {
        if (hasPromptedAudioThisSession) return
        hasPromptedAudioThisSession = true

        if (com.lastwave.app.data.download.TrackDownloadManager.isDownloadsScanned(this)) {
            com.lastwave.app.util.BatteryOptimizationHelper.requestUnrestrictedOnce(this)
            return
        }

        val requiredPermission = com.lastwave.app.data.download.TrackDownloadManager.getRequiredAudioPermission()
        if (checkSelfPermission(requiredPermission) == PackageManager.PERMISSION_GRANTED) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { trackDownloadManager.get().restoreDownloadsAfterReinstall() }
            }
            com.lastwave.app.util.BatteryOptimizationHelper.requestUnrestrictedOnce(this)
            return
        }

        runCatching {
            audioPermissionLauncher.launch(requiredPermission)
        }.onFailure {
            android.util.Log.w(STARTUP_TAG, "Audio permission request skipped", it)
            com.lastwave.app.util.BatteryOptimizationHelper.requestUnrestrictedOnce(this)
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            val player = runCatching { musicPlayer.get() }.getOrNull()
            if (player != null && player.state.value.isCasting) {
                when (event.keyCode) {
                    android.view.KeyEvent.KEYCODE_VOLUME_UP -> {
                        val current = player.state.value.appVolume
                        player.setAppVolume((current + 0.05f).coerceIn(0f, 1f))
                        return true
                    }
                    android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> {
                        val current = player.state.value.appVolume
                        player.setAppVolume((current - 0.05f).coerceIn(0f, 1f))
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private companion object {
        const val STARTUP_TAG = "LastWaveStartup"
        @Volatile
        var hasPromptedAudioThisSession = false
    }
}

// Manifest themes let Android draw the selected icon before the process starts.
@AndroidEntryPoint
class MainShellActivityDesktop : MainShellActivity()

@AndroidEntryPoint
class MainShellActivityWhite : MainShellActivity()

@AndroidEntryPoint
class MainShellActivityBlack : MainShellActivity()

/** Legacy alias class retained for backwards compatibility with any explicit intents. */
@AndroidEntryPoint
class MainActivity : MainShellActivity()
