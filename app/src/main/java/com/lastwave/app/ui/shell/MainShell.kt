package com.lastwave.app.ui.shell

import androidx.compose.ui.res.stringResource
import android.os.Build
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Send
import com.lastwave.app.R
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import android.view.HapticFeedbackConstants
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalView
import android.graphics.Bitmap
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.core.graphics.scale
import com.lastwave.app.ui.theme.drawInteractiveGlass
import com.lastwave.app.ui.theme.liquidGlass
import com.lastwave.app.ui.theme.rememberGlassInteraction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.IntBuffer
import kotlin.time.Duration.Companion.seconds
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.common.AmbientAnimationsGate
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.common.launchBrandVisible
import com.lastwave.app.ui.common.PredictiveBackScreen
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.feed.FeedScreen
import com.lastwave.app.ui.home.HomeScreen
import com.lastwave.app.ui.player.LocalChromeCollapse
import com.lastwave.app.ui.player.collapsedNavPill
import com.lastwave.app.ui.player.collapsingNavBar
import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import com.lastwave.app.ui.playlist.PlaylistScreen
import androidx.compose.foundation.shape.CornerBasedShape
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.sign
import com.lastwave.app.ui.theme.LocalIsDarkTheme
import com.lastwave.app.ui.theme.LocalLiquidGlass
import com.lastwave.app.ui.theme.LocalMd3NavBar
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.liquidGlassChrome
import com.lastwave.app.ui.theme.GlassEdge
import com.lastwave.app.ui.theme.hideGlassEdgeRim
import com.lastwave.app.ui.theme.liquidGlassContainerColor
import com.lastwave.app.ui.theme.LayerBackdrop
import com.lastwave.app.ui.theme.SquircleShape
import com.lastwave.app.ui.theme.rememberLayerBackdrop
import com.lastwave.app.ui.theme.isDeviceAgslGlassCapable
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import com.lastwave.app.ui.theme.liquidGlassFallbackSurface
import com.lastwave.app.ui.theme.liquidGlassSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.rememberLiquidState
import javax.inject.Inject

/** Thin bridge exposing AppUpdateManager's live update state to MainShell */
@HiltViewModel
class MainShellViewModel @Inject constructor(
    val appUpdateManager: com.lastwave.app.data.update.AppUpdateManager,
    val ytAuthManager: com.lastwave.app.data.ytmusic.YtMusicAuthManager,
    val settingsPreferences: com.lastwave.app.data.local.SettingsPreferences,
) : ViewModel() {
    val updateInfo = appUpdateManager.updateInfo
    val ytConnection = ytAuthManager.connection
    val settings = settingsPreferences.settings

    fun dismissUpdate(version: String) {
        appUpdateManager.dismissUpdate(version)
    }

    fun openUpdate(context: android.content.Context) {
        appUpdateManager.openUpdate(context)
    }

    fun setSuppressYouTubeLoginPrompt(suppress: Boolean) {
        viewModelScope.launch {
            settingsPreferences.setSuppressYouTubeLoginPrompt(suppress)
        }
    }

    fun setDismissedJoinSupportPrompt(dismissed: Boolean = true) {
        viewModelScope.launch {
            settingsPreferences.setDismissedJoinSupportPrompt(dismissed)
        }
    }
}

private enum class MainTab(val labelRes: Int) {
    FEED(R.string.nav_feed),
    STATS(R.string.nav_stats),
    PLAYLISTS(R.string.nav_playlists),
}

/** Shared with any screen hosted inside [MainShell] so their scrolling
 *  lists know how much bottom content padding to reserve — the nav
 *  overlays content (it's not a Scaffold bottomBar reserving space), so
 *  each screen leaves this much room for its last item to clear it. */
object FloatingNavDefaults {
    val ContentBottomPadding = 112.dp

    /**
     * Full bottom clearance for edge-to-edge scrolling content: the floating
     * dock's visual height + margins ([ContentBottomPadding]) PLUS the live
     * navigation-bar (gesture area) inset. Screens that let their list draw
     * beneath the transparent gesture area must use this instead of the raw
     * constant, otherwise the last row hides behind the dock/gesture bar.
     */
    @Composable
    fun contentBottomPadding(): Dp {
        val hideNav = com.lastwave.app.ui.theme.LocalHideNavTabs.current
        val basePadding = when {
            hideNav -> 16.dp
            LocalMd3NavBar.current -> ContentBottomPadding
            !LocalLiquidGlass.current -> 94.dp
            else -> 80.dp
        }
        return basePadding +
            LocalMiniPlayerScrollClearance.current +
            WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
    }
}

private val DockShape: CornerBasedShape = RoundedCornerShape(32.dp)
private val PillShape: Shape = CircleShape

private fun <T> navSpring() = ExpressiveMotion.spatialSpring<T>()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenListeningStats: () -> Unit = {},
    onOpenWrapped: () -> Unit = {},
    onOpenFeedPlaylist: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenGenerator: () -> Unit = {},
    onOpenNewReleases: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenPodcasts: () -> Unit = {},
    onOpenPodcastShow: (String) -> Unit = {},
    onOpenYouTubeLogin: () -> Unit = {},
    onReturnToHome: () -> Boolean = { false },
    /** True once Home is the only screen showing; false while a page covers it or slides over it. */
    isCurrent: () -> Boolean = { true },
    mainShellViewModel: MainShellViewModel = hiltViewModel(),
) {
    val textContext = LocalContext.current

    val tabs = MainTab.entries
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val feedTapEvents = remember { kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Drive the dock selection from an explicit tab index instead of
    // pagerState.currentPage. currentPage flips mid-scroll (halfway through
    // animateScrollToPage), which re-triggers the pill width animation + the
    // generator FAB enter/exit while the pager is still moving — the two
    // competing size animations clip the dock (rectangular, limited) and let
    // the FAB draw over the pill. Updating immediately on tap and syncing from
    // settledPage on swipe keeps one clean transition.
    var selectedTabIndex by remember { mutableIntStateOf(pagerState.currentPage) }
    var liquidNavigationJob by remember { mutableStateOf<Job?>(null) }
    var liquidNavigationRequest by remember { mutableIntStateOf(0) }
    LaunchedEffect(pagerState.settledPage, pagerState.isScrollInProgress, liquidNavigationJob) {
        if (!pagerState.isScrollInProgress && liquidNavigationJob?.isActive != true &&
            selectedTabIndex != pagerState.settledPage
        ) {
            selectedTabIndex = pagerState.settledPage
        }
    }
    val musicPlayer = com.lastwave.app.ui.player.LocalMusicPlayer.current
    var showAccountMenu by remember { mutableStateOf(false) }
    var showJamSheet by remember { mutableStateOf(false) }
    val ytConnection by mainShellViewModel.ytConnection.collectAsStateWithLifecycle()
    val settings by mainShellViewModel.settings.collectAsStateWithLifecycle(initialValue = null)
    var promptDismissedThisSession by rememberSaveable { mutableStateOf(false) }
    var joinSupportDismissedThisSession by rememberSaveable { mutableStateOf(false) }

    val profileImageViewModel: com.lastwave.app.ui.home.ProfileImageViewModel = hiltViewModel()
    val customProfileImage by profileImageViewModel.image.collectAsStateWithLifecycle()
    val profileImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            profileImageViewModel.savePickedImage(context, uri) {
                android.widget.Toast.makeText(context, textContext.getString(R.string.ui_unable_to_read_this_image), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    val launching = launchBrandVisible()
    val currentSettings = settings
    val shouldShowJoinSupport = currentSettings != null &&
        !currentSettings.hasDismissedJoinSupportPrompt &&
        !joinSupportDismissedThisSession

    if (shouldShowJoinSupport && !launching) {
        JoinSupportDialog(
            onDismiss = {
                mainShellViewModel.setDismissedJoinSupportPrompt(true)
                joinSupportDismissedThisSession = true
            },
        )
    }

    val shouldShowLoginPrompt = currentSettings != null &&
        !shouldShowJoinSupport &&
        !ytConnection.isConnected &&
        currentSettings.enabledHttpAddons.isEmpty() &&
        !currentSettings.suppressYouTubeLoginPrompt &&
        !promptDismissedThisSession

    if (shouldShowLoginPrompt && !launching) {
        var dontShowAgain by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {
                if (dontShowAgain) mainShellViewModel.setSuppressYouTubeLoginPrompt(true)
                promptDismissedThisSession = true
            },
            shape = RoundedCornerShape(28.dp),
            containerColor = if (LocalLiquidGlass.current) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            title = {
                Text(
                    text = textContext.getString(R.string.profile_get_better_recommendations),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = textContext.getString(R.string.youtube_login_personalization_sub),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { dontShowAgain = !dontShowAgain }
                            .padding(vertical = 4.dp),
                    ) {
                        Checkbox(
                            checked = dontShowAgain,
                            onCheckedChange = { dontShowAgain = it },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = textContext.getString(R.string.profile_do_not_show_again),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (dontShowAgain) mainShellViewModel.setSuppressYouTubeLoginPrompt(true)
                        promptDismissedThisSession = true
                        onOpenYouTubeLogin()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(textContext.getString(R.string.profile_take_me_to_yt_music_login))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (dontShowAgain) mainShellViewModel.setSuppressYouTubeLoginPrompt(true)
                        promptDismissedThisSession = true
                    },
                ) {
                    Text(textContext.getString(R.string.profile_ok_thanks))
                }
            },
        )
    }

    val backgroundColor = MaterialTheme.colorScheme.background
    val hideNavTabs = com.lastwave.app.ui.theme.LocalHideNavTabs.current
    val useLiquidNavigation = isDeviceAgslGlassCapable() && LocalLiquidGlass.current && !hideNavTabs
    val navigationLiquidState = if (useLiquidNavigation) rememberLiquidState() else null
    // Only one renderer records the pager for navigation. The bar is hosted by
    // PlayerHost as a sibling, never below its own liquefiable source.
    val navigationBackdrop = if (!useLiquidNavigation) {
        rememberLayerBackdrop {
            drawRect(backgroundColor)
            drawContent()
        }
    } else null
    val navGlass = isLiquidGlassBackdropSupported()
    val chromeCollapse = LocalChromeCollapse.current
    // Each tab keeps its own scroll offset: a compact bar carried onto a tab
    // resting at its top would have nothing to scroll back up to expand it.
    LaunchedEffect(chromeCollapse, pagerState.settledPage) { chromeCollapse?.expand() }

    Box(Modifier.fillMaxSize()) {
        val feedIndex = tabs.indexOf(MainTab.FEED)
        // Warm adjacent tabs after the launch frame, then retain them. Waiting for
        // the first tap to compose both made the dock's selection visibly stall.
        var warmedTabCount by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            delay(100)
            warmedTabCount = tabs.size - 1
        }
        val retainedTabCount = if (selectedTabIndex != feedIndex || pagerState.isScrollInProgress) {
            tabs.size - 1
        } else warmedTabCount
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = retainedTabCount,
            modifier = Modifier.fillMaxSize()
                .then(if (chromeCollapse != null) Modifier.nestedScroll(chromeCollapse.connection) else Modifier)
                .then(
                if (navigationLiquidState != null) {
                    // Kept attached while KeptShell is offscreen to avoid tearing down and
                    // recomposing the entire pager whenever Settings or a sub-route pushes/pops.
                    Modifier.liquefiable(navigationLiquidState).background(backgroundColor)
                } else {
                    Modifier.liquidGlassSource(if (navGlass) navigationBackdrop else null)
                },
            ),
        ) { page ->
            // derivedStateOf: reading currentPage directly recomposed every
            // page's whole tab each time it flipped halfway through a swipe.
            val isCurrent by remember(page) { derivedStateOf { page == pagerState.currentPage } }
            val pageShown by remember(page) {
                derivedStateOf { page == pagerState.currentPage || pagerState.isScrollInProgress }
            }
            AmbientAnimationsGate(visible = { pageShown && isCurrent() }) {
                PredictiveBackScreen(
                    enabled = isCurrent && tabs[page] != MainTab.FEED,
                    onBack = { scope.launch { pagerState.animateScrollToPage(feedIndex) } },
                ) {
                    when (tabs[page]) {
                        MainTab.FEED -> FeedScreen(
                            onOpenSettings = { showAccountMenu = true },
                            onOpenSearch = onOpenSearch,
                            onOpenDiscover = onOpenDiscover,
                            onOpenGenres = onOpenGenres,
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenFeedPlaylist = onOpenFeedPlaylist,
                            onOpenGenerator = onOpenGenerator,
                            onOpenNewReleases = onOpenNewReleases,
                            onOpenDownloads = onOpenDownloads,
                            onOpenPodcasts = onOpenPodcasts,
                            onOpenPodcastShow = onOpenPodcastShow,
                            onOpenYouTubeLogin = onOpenYouTubeLogin,
                            feedTapEvents = feedTapEvents,
                        )
                        MainTab.STATS -> HomeScreen(
                            onOpenSettings = { showAccountMenu = true },
                            onOpenSearch = onOpenSearch,
                            onOpenDiscover = onOpenDiscover,
                            onOpenGenres = onOpenGenres,
                            onOpenListeningStats = onOpenListeningStats,
                            onOpenDownloads = onOpenDownloads,
                            avatarUrl = ytConnection.photoUrl.takeIf { ytConnection.isConnected },
                        )
                        MainTab.PLAYLISTS -> PlaylistScreen(
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenFeedPlaylist = onOpenFeedPlaylist,
                            onOpenGenerator = onOpenGenerator,
                        )
                    }
                }
            }
        }

        // The update prompt is the app-wide dialog (ui/update/AppUpdateDialog), opened on launch.

        val bottomNavSlot = com.lastwave.app.ui.player.LocalBottomNavSlot.current
        val md3NavBar = LocalMd3NavBar.current
        val clearance = com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance.current
        val isMiniPlayerActive = clearance > 0.dp
        val systemBottomInset = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()

        val currentSelectedIndex by androidx.compose.runtime.rememberUpdatedState(selectedTabIndex)
        val navHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        val currentOnSelect by androidx.compose.runtime.rememberUpdatedState { index: Int ->
            navHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
            if (tabs[index] == MainTab.FEED) {
                val wasOnDetail = onReturnToHome()
                if (wasOnDetail) {
                    if (selectedTabIndex != feedIndex) selectedTabIndex = feedIndex
                    scope.launch { pagerState.scrollToPage(feedIndex) }
                    return@rememberUpdatedState
                }
                if (pagerState.currentPage != feedIndex) {
                    if (selectedTabIndex != feedIndex) selectedTabIndex = feedIndex
                    scope.launch { pagerState.scrollToPage(feedIndex) }
                    return@rememberUpdatedState
                }
                feedTapEvents.tryEmit(Unit)
            } else {
                if (index != selectedTabIndex) selectedTabIndex = index
                scope.launch { pagerState.scrollToPage(index) }
            }
            Unit
        }
        val currentOnOpenGenerator by androidx.compose.runtime.rememberUpdatedState(onOpenGenerator)

        // A scrub commits once on release. It must never use Feed's re-tap
        // refresh action, or enqueue a page animation at every crossed tab.
        fun selectLiquidTab(index: Int, refreshIfSelected: Boolean) {
            navHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
            val isFeed = tabs[index] == MainTab.FEED
            val returnedFromDetail = isFeed && onReturnToHome()
            val alreadySettled = selectedTabIndex == index &&
                pagerState.settledPage == index && !pagerState.isScrollInProgress
            if (refreshIfSelected && isFeed && alreadySettled && !returnedFromDetail) {
                feedTapEvents.tryEmit(Unit)
                return
            }
            val request = ++liquidNavigationRequest
            liquidNavigationJob?.cancel()
            selectedTabIndex = index
            liquidNavigationJob = scope.launch {
                try {
                    pagerState.scrollToPage(index)
                } finally {
                    // A previous canceled request must not reset a newer target.
                    // Also reconcile when a content swipe interrupts this request.
                    if (request == liquidNavigationRequest) {
                        selectedTabIndex = pagerState.settledPage
                    }
                }
            }
        }
        val currentOnLiquidSelect by androidx.compose.runtime.rememberUpdatedState { index: Int ->
            selectLiquidTab(index, refreshIfSelected = true)
        }
        val currentOnScrubSelect by androidx.compose.runtime.rememberUpdatedState { index: Int ->
            selectLiquidTab(index, refreshIfSelected = false)
        }

        val tabLabels = tabs.map { stringResource(it.labelRes) }
        val liquidItems = remember(tabs, tabLabels) {
            tabs.mapIndexed { idx, tab ->
                LiquidNavigationItem(
                    label = tabLabels[idx],
                    icon = tab.icon(),
                )
            }
        }
        val currentIsCurrent by androidx.compose.runtime.rememberUpdatedState(isCurrent)
        androidx.compose.runtime.DisposableEffect(navigationBackdrop, navigationLiquidState, tabs, hideNavTabs, liquidItems) {
            if (!hideNavTabs) {
                bottomNavSlot.value = { material3NavigationEnabled ->
                    // Placement follows the current destination so the dock returns
                    // immediately when a detail screen starts closing.
                    Box(
                        Modifier.fillMaxSize().layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                if (currentIsCurrent()) placeable.place(0, 0)
                            }
                        },
                    ) {
                        val collapse = LocalChromeCollapse.current
                        val collapseProgress = collapse?.progress ?: { 0f }
                        val barModifier = Modifier.align(Alignment.BottomCenter).collapsingNavBar(collapseProgress)
                        val pillModifier = Modifier.align(Alignment.BottomStart).collapsedNavPill(collapseProgress)
                        val expand = { collapse?.expand(); Unit }
                        if (navigationLiquidState != null) {
                            LiquidNavigationBar(
                                liquidState = navigationLiquidState,
                                items = liquidItems,
                                selectedIndex = currentSelectedIndex,
                                onSelect = currentOnLiquidSelect,
                                onScrubSelect = currentOnScrubSelect,
                                modifier = barModifier,
                                style = if (material3NavigationEnabled) {
                                    LiquidNavigationStyle.Material3
                                } else {
                                    LiquidNavigationStyle.Tabs
                                },
                            )
                            LiquidNavigationPill(navigationLiquidState, liquidItems[currentSelectedIndex], expand, pillModifier)
                        } else {
                            FloatingNavBar(
                                backdrop = navigationBackdrop,
                                tabs = tabs,
                                selectedIndex = currentSelectedIndex,
                                onSelect = currentOnSelect,
                                onOpenGenerator = currentOnOpenGenerator,
                                modifier = barModifier,
                            )
                            FloatingNavPill(navigationBackdrop, tabs[currentSelectedIndex], expand, pillModifier)
                        }
                    }
                }
            } else {
                bottomNavSlot.value = { _ -> }
            }
            onDispose { bottomNavSlot.value = { _ -> } }
        }
    }

    if (showAccountMenu) {
        ModalBottomSheet(
            onDismissRequest = { showAccountMenu = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(com.lastwave.app.ui.common.GroupGap),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = textContext.getString(R.string.common_quick_actions),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(onClick = { showAccountMenu = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = textContext.getString(R.string.common_close))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.Start),
                ) {
                    com.lastwave.app.ui.home.ProfileAvatar(
                        avatarUrl = ytConnection.photoUrl.takeIf { ytConnection.isConnected },
                        modifier = Modifier.size(64.dp),
                    )
                    Column(
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { com.lastwave.app.ui.common.launchSafely(profileImagePicker, arrayOf("image/*"), context) }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = textContext.getString(R.string.profile_picture_change),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = customProfileImage != null) {
                                    profileImageViewModel.resetImage(context)
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = textContext.getString(R.string.common_reset),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (customProfileImage != null) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                },
                            )
                        }
                    }
                }

                // Featured entry to native LastWave Wrapped 2026 story experience
                Surface(
                    onClick = {
                        showAccountMenu = false
                        onOpenWrapped()
                    },
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF07142B),
                                        Color(0xFF103B8C),
                                        Color(0xFF0E476B),
                                    ),
                                ),
                            ),
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(R.drawable.wrapped_opening_ribbon),
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            alpha = 0.28f,
                            modifier = Modifier.matchParentSize(),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x2E67E8F9)),
                                contentAlignment = Alignment.Center,
                            ) {
                                androidx.compose.foundation.Image(
                                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_lastwave_logo_mono),
                                    contentDescription = null,
                                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color(0xFF67E8F9)),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Wrapped 2026",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF1F5F9),
                                )
                                Text(
                                    text = "Your year in music",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xCC67E8F9),
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                                contentDescription = null,
                                tint = Color(0xFF67E8F9),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                // 1. Settings
                Surface(
                    onClick = {
                        showAccountMenu = false
                        onOpenSettings()
                    },
                    shape = com.lastwave.app.ui.common.groupShape(com.lastwave.app.ui.common.GroupPosition.TOP),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(textContext.getString(R.string.settings), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(textContext.getString(R.string.profile_settings_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // 2. Jam
                Surface(
                    onClick = {
                        showAccountMenu = false
                        showJamSheet = true
                    },
                    shape = com.lastwave.app.ui.common.groupShape(com.lastwave.app.ui.common.GroupPosition.MIDDLE),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Group,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(textContext.getString(R.string.menu_quick_jam), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(textContext.getString(R.string.jam_listen_together), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // 3. Listening stats
                Surface(
                    onClick = {
                        showAccountMenu = false
                        onOpenListeningStats()
                    },
                    shape = com.lastwave.app.ui.common.groupShape(com.lastwave.app.ui.common.GroupPosition.MIDDLE),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Leaderboard,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(textContext.getString(R.string.common_listening_stats), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(textContext.getString(R.string.profile_top_artists_tracks_recaps), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // 4. Cast
                var castAvailable by remember(musicPlayer) { mutableStateOf(musicPlayer.isCastInitialized) }
                LaunchedEffect(musicPlayer) {
                    if (!castAvailable) castAvailable = musicPlayer.initializeCastAsync()
                }
                var routeButton by remember { mutableStateOf<androidx.mediarouter.app.MediaRouteButton?>(null) }
                Surface(
                    onClick = {
                        showAccountMenu = false
                        if (castAvailable) routeButton?.performClick()
                        else android.widget.Toast.makeText(context, context.getString(R.string.cast_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                    },
                    shape = com.lastwave.app.ui.common.groupShape(com.lastwave.app.ui.common.GroupPosition.BOTTOM),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (castAvailable) {
                                androidx.compose.ui.viewinterop.AndroidView(
                                    modifier = Modifier.size(24.dp),
                                    factory = { viewContext ->
                                        androidx.mediarouter.app.MediaRouteButton(viewContext).apply {
                                            background = null
                                            com.google.android.gms.cast.framework.CastButtonFactory.setUpMediaRouteButton(viewContext, this)
                                            routeButton = this
                                        }
                                    },
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Cast,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(textContext.getString(R.string.menu_cast_short), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(textContext.getString(R.string.profile_stream_to_tv_or_speaker), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

            }
        }
    }

    if (showJamSheet) {
        com.lastwave.app.ui.jam.LastWaveJamSheet(
            onDismiss = { showJamSheet = false },
        )
    }
}


@Composable
private fun FloatingNavBar(
    backdrop: LayerBackdrop?,
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onOpenGenerator: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val liquidGlass = LocalLiquidGlass.current
    val md3NavBar = LocalMd3NavBar.current
    val glassHoverIndex = remember(liquidGlass) { mutableStateOf<Int?>(null) }
    val glassNavBounds = remember { mutableStateMapOf<Int, Rect>() }
    val dockInteraction = remember { MutableInteractionSource() }
    val fabInteraction = remember { MutableInteractionSource() }
    
    if (!md3NavBar) {
        if (!liquidGlass) {
            NavigationBar(
                modifier = modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val selected = selectedIndex == index
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onSelect(index) },
                        icon = { Icon(tab.icon(selected), contentDescription = null) },
                        label = {
                            Text(
                                text = stringResource(tab.labelRes),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
            return
        }
        val navGlassSupported = isLiquidGlassBackdropSupported() && backdrop != null
        val navContainerColor = if (liquidGlass && !navGlassSupported) {
            Color.Transparent
        } else {
            liquidGlassContainerColor(
                MaterialTheme.colorScheme.surfaceContainer,
                enabled = liquidGlass,
                backdrop = backdrop,
            )
        }
        Surface(
            modifier = modifier
                .fillMaxWidth()
                // Let the vertical glass rails extend into the screen above the dock.
                .graphicsLayer { clip = false }
                .then(
                    if (liquidGlass && navGlassSupported) {
                        // Zero-radius CornerBasedShape, NOT RectangleShape: the
                        // glass lens SDF only accepts corner-based shapes and
                        // crashes the render pass for a plain rectangle.
                        Modifier.liquidGlassChrome(
                            RoundedCornerShape(0.dp),
                            liquidGlass,
                            LiquidGlassPreset.BottomNavigation,
                            backdrop,
                            interactionSource = dockInteraction,
                        )
                    } else if (liquidGlass) {
                        Modifier.liquidGlassFallbackSurface(RoundedCornerShape(0.dp))
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (liquidGlass && navGlassSupported) {
                        Modifier.hideGlassEdgeRim(GlassEdge.Bottom, navContainerColor)
                    } else {
                        Modifier
                    }
                ),
            shape = RoundedCornerShape(0.dp),
            color = navContainerColor,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            tonalElevation = if (liquidGlass) 0.dp else 3.dp,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val onClick = { onSelect(index) }
                        val selected = selectedIndex == index
                        val indicatorColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(
                                alpha = if (liquidGlass) 0.35f else 1f,
                            ) else Color.Transparent,
                            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            label = "md3IndicatorColor_$index",
                        )
                        val indicatorWidth by animateDpAsState(
                            targetValue = if (selected) 64.dp else 32.dp,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "md3IndicatorWidth_$index",
                        )
                        val iconTint by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            label = "md3IconTint_$index",
                        )
                        val labelColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                            label = "md3LabelColor_$index",
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = remember(index) { MutableInteractionSource() },
                                    indication = androidx.compose.material3.ripple(bounded = false, radius = 32.dp),
                                    onClick = onClick,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(32.dp)
                                    .width(indicatorWidth)
                                    .clip(CircleShape)
                                    .background(indicatorColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = tab.icon(),
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        return
    }

    Box(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        // No animateContentSize here: the dock pills already animate their own
        // width and the FAB animates its enter/exit size. Animating this outer
        // wrapper at the same time squeezes the Row mid-transition, clipping
        // the dock to a narrow rectangle and pushing the FAB over the pill.
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Surface(
                shape = DockShape,
                color = liquidGlassContainerColor(
                    MaterialTheme.colorScheme.surfaceContainerHigh,
                    enabled = liquidGlass,
                    backdrop = backdrop,
                ),
                tonalElevation = if (liquidGlass) 0.dp else 6.dp,
                shadowElevation = if (liquidGlass) 0.dp else 12.dp,
                modifier = Modifier.liquidGlassChrome(DockShape, liquidGlass, LiquidGlassPreset.BottomNavigation, backdrop, interactionSource = dockInteraction),
            ) {
                Row(
                    modifier = Modifier
                        .pointerInput(tabs, selectedIndex) {
                            val bridge = 8.dp.toPx()
                            val hitIndex: (Offset) -> Int? = { pos ->
                                glassNavBounds.entries
                                    .firstOrNull { it.value.inflate(bridge).contains(pos) }
                                    ?.key
                            }
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val initialHit = hitIndex(down.position)
                                if (initialHit != null && initialHit != selectedIndex) {
                                    onSelect(initialHit)
                                }
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null || !change.pressed) break
                                    val currentHit = hitIndex(change.position)
                                    if (currentHit != null && currentHit != selectedIndex) {
                                        onSelect(currentHit)
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val onClick = { onSelect(index) }
                        FloatingNavItem(
                            label = stringResource(tab.labelRes),
                            icon = tab.icon(),
                            selected = selectedIndex == index,
                            onClick = onClick,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                glassNavBounds[index] = coords.boundsInParent()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The collapsed dock: one glass circle holding only the active tab's icon. */
@Composable
private fun FloatingNavPill(
    backdrop: LayerBackdrop?,
    tab: MainTab,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val liquidGlass = LocalLiquidGlass.current
    Surface(
        onClick = onClick,
        shape = PillShape,
        color = liquidGlassContainerColor(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            enabled = liquidGlass,
            backdrop = backdrop,
        ),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (liquidGlass) 0.dp else 6.dp,
        shadowElevation = if (liquidGlass) 0.dp else 12.dp,
        modifier = modifier.liquidGlassChrome(CircleShape, liquidGlass, LiquidGlassPreset.BottomNavigation, backdrop),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = tab.icon(),
                contentDescription = stringResource(tab.labelRes),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun FloatingNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backgroundColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(
            alpha = if (LocalLiquidGlass.current) 0.28f else 1f,
        ) else Color.Transparent,
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "navItemBackground",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "navItemContent",
    )
    // Animate the pill padding instead of jumping it: combined with the label
    // expand below this gives one smooth width change. (Previously this
    // Surface also had animateContentSize on top of the label expand — the two
    // competing width animations clipped the pill to a rectangle and cut the
    // label mid-switch.)
    val horizontalPadding by animateDpAsState(
        targetValue = if (selected) 18.dp else 12.dp,
        animationSpec = navSpring(),
        label = "navItemPadding",
    )

    Surface(
        onClick = onClick,
        shape = PillShape,
        color = backgroundColor,
        modifier = modifier.height(48.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(horizontal = horizontalPadding)
                .height(48.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(24.dp),
            )
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(animationSpec = navSpring()) + expandHorizontally(
                    animationSpec = navSpring(),
                    expandFrom = Alignment.Start,
                    clip = false,
                ),
                exit = fadeOut(animationSpec = tween(90)) + shrinkHorizontally(
                    animationSpec = navSpring(),
                    shrinkTowards = Alignment.Start,
                    clip = false,
                ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

private fun MainTab.icon(selected: Boolean = true): ImageVector = when (this) {
    MainTab.FEED -> if (selected) Icons.Rounded.Home else Icons.Rounded.Home
    MainTab.STATS -> if (selected) Icons.Rounded.Leaderboard else Icons.Rounded.Leaderboard
    MainTab.PLAYLISTS -> if (selected) Icons.AutoMirrored.Rounded.QueueMusic else Icons.AutoMirrored.Rounded.QueueMusic
}

@Composable
private fun JoinSupportDialog(
    onDismiss: () -> Unit,
) {
    val textContext = LocalContext.current

    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = textContext.getString(R.string.profile_join_support),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = textContext.getString(R.string.profile_connect_with_us),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = textContext.getString(R.string.common_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = textContext.getString(R.string.set_community_support_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(2.dp))

                // Telegram Channel: MaterialYouApp
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            openMaterialYouChannel(context)
                            onDismiss()
                        },
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.70f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF24A1DE).copy(alpha = 0.18f),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = textContext.getString(R.string.profile_material_you_channel),
                                    tint = Color(0xFF24A1DE),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = textContext.getString(R.string.profile_material_you_apps),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "t.me/MaterialYouApp",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }

                // Telegram Support: ClashProjects
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            openTelegramSupport(context)
                            onDismiss()
                        },
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.70f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF24A1DE).copy(alpha = 0.18f),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = textContext.getString(R.string.profile_telegram_support),
                                    tint = Color(0xFF24A1DE),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = textContext.getString(R.string.profile_clashprojects_support),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = textContext.getString(R.string.profile_clashprojects_on_telegram),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }

                // Discord Community
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            openDiscordSupport(context)
                            onDismiss()
                        },
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.70f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF5865F2).copy(alpha = 0.18f),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Group,
                                    contentDescription = textContext.getString(R.string.set_discord_support),
                                    tint = Color(0xFF5865F2),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = textContext.getString(R.string.profile_lastwave_discord),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = textContext.getString(R.string.profile_community_and_discussions),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            FilledTonalButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    text = textContext.getString(R.string.common_close),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
    )
}

private fun openMaterialYouChannel(context: android.content.Context) {
    val tgIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("tg://resolve?domain=MaterialYouApp")).apply {
        setPackage("org.telegram.messenger")
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val genericTgIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("tg://resolve?domain=MaterialYouApp")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val webIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/MaterialYouApp")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val success = runCatching { context.startActivity(tgIntent); true }.getOrDefault(false) ||
        runCatching { context.startActivity(genericTgIntent); true }.getOrDefault(false) ||
        runCatching { context.startActivity(webIntent); true }.getOrDefault(false)
    if (!success) {
        android.widget.Toast.makeText(context, com.lastwave.app.util.AppLocaleManager.wrap(context).getString(R.string.profile_no_browser), android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun openTelegramSupport(context: android.content.Context) {
    val tgIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("tg://resolve?domain=clashprojects")).apply {
        setPackage("org.telegram.messenger")
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val genericTgIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("tg://resolve?domain=clashprojects")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val webIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/clashprojects")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val success = runCatching { context.startActivity(tgIntent); true }.getOrDefault(false) ||
        runCatching { context.startActivity(genericTgIntent); true }.getOrDefault(false) ||
        runCatching { context.startActivity(webIntent); true }.getOrDefault(false)
    if (!success) {
        android.widget.Toast.makeText(context, com.lastwave.app.util.AppLocaleManager.wrap(context).getString(R.string.profile_no_browser), android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun openDiscordSupport(context: android.content.Context) {
    val discordIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://discord.gg/DmyM2p2fMe")).apply {
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val success = runCatching { context.startActivity(discordIntent); true }.getOrDefault(false)
    if (!success) {
        android.widget.Toast.makeText(context, com.lastwave.app.util.AppLocaleManager.wrap(context).getString(R.string.profile_browser_hint), android.widget.Toast.LENGTH_SHORT).show()
    }
}
