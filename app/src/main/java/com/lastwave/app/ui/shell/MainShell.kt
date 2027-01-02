package com.lastwave.app.ui.shell

import com.lastwave.app.ui.common.BackDispatchGate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.rounded.CastConnected
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.theme.pressScale
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.ui.res.stringResource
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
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
import com.lastwave.app.ui.skin.SkinModalBottomSheet as ModalBottomSheet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RestartAlt
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import com.lastwave.app.ui.skin.SkinDropdownMenu as DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Checkbox
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import com.lastwave.app.ui.theme.ThemedIcon as Icon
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
import com.lastwave.app.ui.common.PredictiveBackScreen
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.feed.FeedScreen
import com.lastwave.app.ui.home.HomeScreen
import com.lastwave.app.ui.player.CollapsedNavPillHitTarget
import com.lastwave.app.ui.player.collapsedNavPill
import com.lastwave.app.ui.player.collapsingNavBar
import com.lastwave.app.ui.player.LocalChromeCollapse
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
import com.lastwave.app.ui.theme.LocalLiquidTabsNavBar
import com.lastwave.app.ui.theme.LocalMd3NavBar
import com.lastwave.app.ui.theme.LiquidGlassPreset
import com.lastwave.app.ui.theme.liquidGlassChrome
import com.lastwave.app.ui.theme.liquidGlassContainerColor
import com.lastwave.app.ui.theme.LayerBackdrop
import com.lastwave.app.ui.theme.SquircleShape
import com.lastwave.app.ui.theme.rememberLayerBackdrop
import com.lastwave.app.ui.theme.isDeviceGlassCapable
import com.lastwave.app.ui.theme.isLiquidGlassBackdropSupported
import com.lastwave.app.ui.theme.layerBackdropCompat
import com.lastwave.app.ui.theme.liquidGlassSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import javax.inject.Inject

/** Thin bridge exposing AppUpdateManager's live update state to MainShell */
@HiltViewModel
class MainShellViewModel @Inject constructor(
    val appUpdateManager: com.lastwave.app.data.update.AppUpdateManager,
    val ytAuthManager: com.lastwave.app.data.ytmusic.YtMusicAuthManager,
    val settingsPreferences: com.lastwave.app.data.local.SettingsPreferences,
    val routeNavigator: com.lastwave.app.ui.navigation.AppRouteNavigator,
    val spotifyPreferences: com.lastwave.app.data.spotify.SpotifyPreferences,
    val spotifyAuthRepository: com.lastwave.app.data.spotify.SpotifyAuthRepository,
) : ViewModel() {
    val updateInfo = appUpdateManager.updateInfo
    val ytConnection = ytAuthManager.connection
    val settings = settingsPreferences.settings
    val spotifyConnected = spotifyPreferences.isConnected
    val spotifyDisplayName = spotifyPreferences.displayName

    fun refreshSpotifyDisplayNameIfNeeded() {
        viewModelScope.launch {
            spotifyAuthRepository.fetchDisplayName()
        }
    }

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

internal enum class MainTab(val labelRes: Int) {
    FEED(R.string.nav_feed),
    STATS(R.string.nav_stats),
    PLAYLISTS(R.string.nav_playlists),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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

    val skin = com.lastwave.app.ui.skin.LocalSkin.current
    val skinNav = skin?.chrome?.navBar
    val tabs = remember(skinNav?.tabs) { skinNav.mainTabs() }
    val pagerState = rememberPagerState(initialPage = tabs.indexOf(MainTab.FEED), pageCount = { tabs.size })
    val feedTapEvents = remember { kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Drive the dock selection from an explicit tab index instead of
    // pagerState.currentPage. currentPage flips mid-scroll (halfway through
    // animateScrollToPage), which re-triggers the pill width animation while
    // the pager is still moving and clips the dock. Updating immediately on tap and syncing from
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
    val spotifyConnected by mainShellViewModel.spotifyConnected.collectAsStateWithLifecycle(initialValue = false)
    val spotifyDisplayName by mainShellViewModel.spotifyDisplayName.collectAsStateWithLifecycle(initialValue = null)
    val settings by mainShellViewModel.settings.collectAsStateWithLifecycle(initialValue = null)
    var promptDismissedThisSession by rememberSaveable { mutableStateOf(false) }
    var joinSupportDismissedThisSession by rememberSaveable { mutableStateOf(false) }

    val profileImageViewModel: com.lastwave.app.ui.home.ProfileImageViewModel = hiltViewModel()
    val customProfileImage by profileImageViewModel.image.collectAsStateWithLifecycle()
    val customDisplayName by profileImageViewModel.displayName.collectAsStateWithLifecycle()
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

    val currentSettings = settings
    val shouldShowJoinSupport = currentSettings != null &&
        !currentSettings.hasDismissedJoinSupportPrompt &&
        !joinSupportDismissedThisSession

    val launching = com.lastwave.app.ui.common.launchBrandVisible()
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
            shape = SkinCornerShape(28.dp),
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
                            .clip(SkinCornerShape(8.dp))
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
    val navigationStyle = navigationStyle(LocalMd3NavBar.current, LocalLiquidTabsNavBar.current, LocalLiquidGlass.current)
    val useKyantLiquidTabs = navigationStyle.liquid && !hideNavTabs && skinNav == null
    val navGlass = isLiquidGlassBackdropSupported()
    val parentGlassBackdrop = com.lastwave.app.ui.theme.LocalLiquidGlassBackdrop.current as? LayerBackdrop
    // Reuse PlayerHost's full-shell backdrop when active so HorizontalPager isn't recorded twice per frame.
    val ownNavigationBackdrop = if (parentGlassBackdrop == null && (useKyantLiquidTabs || navGlass || skinNav != null)) {
        rememberLayerBackdrop {
            drawRect(backgroundColor)
            drawContent()
        }
    } else null
    val navigationBackdrop = parentGlassBackdrop ?: ownNavigationBackdrop
    val glassCapable = isDeviceGlassCapable()
    val chromeCollapse = LocalChromeCollapse.current
    // Each tab keeps its own scroll offset: a compact bar carried onto a tab
    // resting at its top would have nothing to scroll back up to expand it.
    LaunchedEffect(chromeCollapse, pagerState.settledPage) { chromeCollapse?.expand() }

    Box(Modifier.fillMaxSize()) {
        val feedIndex = tabs.indexOf(MainTab.FEED)
        // Move the live Home tab under the tab being dismissed. Merely retaining an
        // adjacent pager page leaves it placed a full viewport outside the clip.
        var previewingHome by remember { mutableStateOf(false) }
        val homeBody by androidx.compose.runtime.rememberUpdatedState<@Composable () -> Unit> {
            com.lastwave.app.ui.skin.SkinPageSlot(com.lastwave.app.data.skin.SkinReplace.HOME) { FeedScreen(
                onOpenSettings = { showAccountMenu = true },
                onOpenSearch = onOpenSearch,
                onOpenDiscover = onOpenDiscover,
                onOpenGenres = onOpenGenres,
                onOpenPlaylist = onOpenPlaylist,
                onOpenFeedPlaylist = onOpenFeedPlaylist,
                onOpenNewReleases = onOpenNewReleases,
                onOpenDownloads = onOpenDownloads,
                onOpenPodcasts = onOpenPodcasts,
                onOpenPodcastShow = onOpenPodcastShow,
                onOpenYouTubeLogin = onOpenYouTubeLogin,
                feedTapEvents = feedTapEvents,
                tipEligible = isCurrent() && !launching && !previewingHome && !showAccountMenu &&
                    !shouldShowLoginPrompt && !shouldShowJoinSupport && pagerState.settledPage == feedIndex &&
                    !pagerState.isScrollInProgress,
            ) }
        }
        val home = remember { androidx.compose.runtime.movableContentOf { homeBody() } }
        // Warm sibling tabs right after launch so switching Feed ↔ Stats ↔ Library never cold-composes.
        var warmedTabCount by remember { mutableIntStateOf(0) }
        LaunchedEffect(tabs.size) {
            delay(250)
            warmedTabCount = (tabs.size - 1).coerceAtLeast(0)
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
                if (ownNavigationBackdrop != null && useKyantLiquidTabs && glassCapable) {
                    Modifier.layerBackdropCompat(ownNavigationBackdrop)
                } else {
                    Modifier.liquidGlassSource(if (navGlass) ownNavigationBackdrop else null)
                },
            ),
        ) { page ->
            // derivedStateOf: reading currentPage directly recomposed every
            // page's whole tab each time it flipped halfway through a swipe.
            val currentPage by remember(page) { derivedStateOf { page == pagerState.currentPage } }
            val pageShown by remember(page) {
                derivedStateOf { page == pagerState.currentPage || pagerState.isScrollInProgress }
            }
            AmbientAnimationsGate(visible = { pageShown && isCurrent() }) {
                BackDispatchGate(suppressed = !currentPage) {
                PredictiveBackScreen(
                    enabled = currentPage && tabs[page] != MainTab.FEED,
                    onProgress = { if (page != feedIndex) previewingHome = it > 0f },
                    preview = if (page == feedIndex || !previewingHome) null else ({
                        com.lastwave.app.ui.skin.SkinScreen(MainTab.FEED.name.lowercase()) { home() }
                    }),
                    backgroundColor = Color.Transparent,
                    cardBackgroundColor = backgroundColor.copy(alpha = 1f),
                    resetKey = pagerState.currentPage,
                    onBack = {
                        if (previewingHome) {
                            previewingHome = false
                            selectedTabIndex = feedIndex
                            pagerState.requestScrollToPage(feedIndex)
                        } else scope.launch { pagerState.animateScrollToPage(feedIndex) }
                    },
                    tab = tabs[page].name.lowercase(),
                ) {
                    when (tabs[page]) {
                        MainTab.FEED -> if (!previewingHome) home()
                        MainTab.STATS -> HomeScreen(
                            onOpenSettings = { showAccountMenu = true },
                            onOpenSearch = onOpenSearch,
                            onOpenDiscover = onOpenDiscover,
                            onOpenGenres = onOpenGenres,
                            onOpenListeningStats = onOpenListeningStats,
                            onOpenDownloads = onOpenDownloads,
                            avatarUrl = ytConnection.photoUrl.takeIf { ytConnection.isConnected },
                        )
                        MainTab.PLAYLISTS -> com.lastwave.app.ui.skin.SkinPageSlot(com.lastwave.app.data.skin.SkinReplace.LIBRARY) { PlaylistScreen(
                            onOpenDownloads = onOpenDownloads,
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenFeedPlaylist = onOpenFeedPlaylist,
                        ) }
                    }
                }
                }
            }
        }

        // The update prompt is the app-wide dialog (ui/update/AppUpdateDialog), opened on launch.

        val bottomNavSlot = com.lastwave.app.ui.player.LocalBottomNavSlot.current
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
        LaunchedEffect(Unit) {
            mainShellViewModel.routeNavigator.tabRequests.collect { tab ->
                onReturnToHome()
                currentOnScrubSelect(tabs.indexOf(tab))
            }
        }

        val currentIsCurrent by androidx.compose.runtime.rememberUpdatedState(isCurrent)
        val currentOpenPage by androidx.compose.runtime.rememberUpdatedState { page: com.lastwave.app.data.skin.SkinNavPage ->
            when (page) {
                com.lastwave.app.data.skin.SkinNavPage.SEARCH -> onOpenSearch()
                com.lastwave.app.data.skin.SkinNavPage.DISCOVER -> onOpenDiscover()
                com.lastwave.app.data.skin.SkinNavPage.SETTINGS -> onOpenSettings()
            }
        }
        androidx.compose.runtime.DisposableEffect(
            navigationBackdrop,
            navigationStyle,
            tabs,
            hideNavTabs,
            useKyantLiquidTabs,
            skin,
        ) {
            if (!hideNavTabs) {
                bottomNavSlot.value = { _ ->
                    // Placement follows the current destination so the dock returns
                    // immediately when a detail screen starts closing.
                    val collapse = LocalChromeCollapse.current
                    val collapseProgress = collapse?.progress ?: { 0f }
                    val horizontalSafeInsets = androidx.compose.foundation.layout.WindowInsets.safeDrawing.only(
                        androidx.compose.foundation.layout.WindowInsetsSides.Horizontal,
                    )
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    Box(
                        Modifier.fillMaxSize().layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val safeHorizontalPx = horizontalSafeInsets.getLeft(density, layoutDirection) +
                                horizontalSafeInsets.getRight(density, layoutDirection)
                            collapse?.safeWidthPx = (constraints.maxWidth - safeHorizontalPx).coerceAtLeast(0).toFloat()
                            layout(placeable.width, placeable.height) {
                                if (currentIsCurrent()) placeable.place(0, 0)
                            }
                        },
                    ) {
                        val barModifier = Modifier.align(Alignment.BottomCenter)
                        val expand = { collapse?.expand(); Unit }
                        if (skin != null && skinNav != null) {
                            SkinNavBar(
                                skin, skinNav, tabs, currentSelectedIndex, currentOnLiquidSelect, currentOnScrubSelect,
                                navigationBackdrop, barModifier.collapsingNavBar(collapseProgress),
                                onStandalone = { page -> currentOpenPage(page) },
                            )
                            // A merged mini player brings the tabs back itself.
                            if (!skinNav.mergeMini || com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance.current == 0.dp) {
                                SkinNavPill(skin, skinNav, tabs[currentSelectedIndex], expand, navigationBackdrop, Modifier.align(Alignment.BottomStart).collapsedNavPill(collapseProgress))
                            }
                        } else if (useKyantLiquidTabs && navigationBackdrop != null) {
                            LiquidBottomTabsBar(
                                compact = true,
                                backdrop = navigationBackdrop,
                                tabs = tabs,
                                selectedIndex = currentSelectedIndex,
                                onSelect = currentOnLiquidSelect,
                                onScrubSelect = currentOnScrubSelect,
                                modifier = barModifier,
                                collapseProgress = collapseProgress,
                            )
                        } else {
                            FloatingNavBar(
                                backdrop = navigationBackdrop,
                                tabs = tabs,
                                selectedIndex = currentSelectedIndex,
                                onSelect = currentOnSelect,
                                modifier = barModifier,
                                collapseProgress = collapseProgress,
                            )
                        }
                        // A skin's pill takes its own taps, and its merged bar has no pill to tap.
                        if (skinNav == null) {
                            CollapsedNavPillHitTarget(
                                progress = collapseProgress,
                                contentDescription = stringResource(tabs[currentSelectedIndex].labelRes),
                                onClick = expand,
                                modifier = Modifier.align(Alignment.BottomStart),
                            )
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
        val ytAccountName = ytConnection.accountName.takeIf { ytConnection.isConnected && it.isNotBlank() }
        val defaultProfileName = textContext.getString(R.string.profile_default_name)
        val connectedAccountName = ytAccountName
            ?: spotifyDisplayName?.takeIf { spotifyConnected && it.isNotBlank() }
            ?: if (spotifyConnected) "Spotify" else defaultProfileName
        // The first-run setup name is the default until the header name is edited.
        val setupName = remember { com.lastwave.app.data.local.FirstRun(context).name }
        val displayedAccountName = customDisplayName?.takeIf(String::isNotBlank)
            ?: setupName.ifBlank { connectedAccountName }
        val profilePhotoCd = textContext.getString(R.string.profile_photo_cd)
        val profilePhotoOptionsLabel = textContext.getString(R.string.profile_photo_options)
        val editDisplayNameLabel = textContext.getString(R.string.profile_edit_display_name)
        var showAvatarMenu by remember { mutableStateOf(false) }
        var showEditNameDialog by remember { mutableStateOf(false) }
        var draftDisplayName by remember { mutableStateOf("") }
        val avatarHaptics = LocalHapticFeedback.current

        LaunchedEffect(ytConnection.isConnected, spotifyConnected, spotifyDisplayName) {
            if (!ytConnection.isConnected && spotifyConnected && spotifyDisplayName.isNullOrBlank()) {
                mainShellViewModel.refreshSpotifyDisplayNameIfNeeded()
            }
        }

        ModalBottomSheet(
            onDismissRequest = { showAccountMenu = false },
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = SkinCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            dragHandle = {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 4.dp)
                        .size(width = 36.dp, height = 4.dp),
                ) {}
            },
        ) {
            val sheetColorScheme = MaterialTheme.colorScheme
            val actionContainerColor = if (sheetColorScheme.surfaceContainerHigh.luminance() < 0.5f) {
                androidx.compose.ui.graphics.lerp(
                    sheetColorScheme.surfaceContainerHigh,
                    sheetColorScheme.onSurface,
                    0.09f,
                )
            } else {
                androidx.compose.ui.graphics.lerp(
                    sheetColorScheme.surfaceContainerHigh,
                    sheetColorScheme.surfaceContainerLowest,
                    0.72f,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(com.lastwave.app.ui.common.GroupGap),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = textContext.getString(R.string.common_quick_actions),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .padding(top = 4.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.Start),
                ) {
                    Box {
                        com.lastwave.app.ui.home.ProfileAvatar(
                            avatarUrl = ytConnection.photoUrl.takeIf { ytConnection.isConnected },
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .semantics { contentDescription = profilePhotoCd }
                                .combinedClickable(
                                    onClick = {},
                                    onLongClickLabel = profilePhotoOptionsLabel,
                                    onLongClick = {
                                        avatarHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        showAvatarMenu = true
                                    },
                                ),
                        )
                        DropdownMenu(
                            expanded = showAvatarMenu,
                            onDismissRequest = { showAvatarMenu = false },
                            shape = SkinCornerShape(20.dp),
                            containerColor = sheetColorScheme.surfaceContainerHigh,
                            tonalElevation = 3.dp,
                            shadowElevation = 3.dp,
                        ) {
                            DropdownMenuItem(
                                text = { Text(textContext.getString(R.string.profile_picture_change)) },
                                leadingIcon = { Icon(Icons.Rounded.PhotoCamera, contentDescription = null) },
                                onClick = {
                                    showAvatarMenu = false
                                    com.lastwave.app.ui.common.launchSafely(profileImagePicker, arrayOf("image/*"), context)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(textContext.getString(R.string.common_reset)) },
                                leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                                enabled = customProfileImage != null,
                                onClick = {
                                    showAvatarMenu = false
                                    profileImageViewModel.resetImage(context)
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(SkinCornerShape(10.dp))
                            .clickable {
                                draftDisplayName = displayedAccountName
                                showEditNameDialog = true
                            }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = displayedAccountName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = sheetColorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = editDisplayNameLabel,
                            tint = sheetColorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                // Featured entry to native LastWave Wrapped 2026 story experience
                Surface(
                    onClick = {
                        showAccountMenu = false
                        onOpenWrapped()
                    },
                    shape = SkinCornerShape(20.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SkinCornerShape(20.dp))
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
                        val ribbonRequest = remember(context) {
                            coil.request.ImageRequest.Builder(context)
                                .data(R.drawable.wrapped_opening_ribbon)
                                .size(512, 160)
                                .build()
                        }
                        coil.compose.AsyncImage(
                            model = ribbonRequest,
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
                                    .background(if (LocalIosTheme.current) Color.Transparent else Color(0x2E67E8F9)),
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

                val ios = LocalIosTheme.current
                // 1. Settings
                val settingsPress = remember { MutableInteractionSource() }
                Surface(
                    interactionSource = settingsPress,
                    onClick = {
                        showAccountMenu = false
                        onOpenSettings()
                    },
                    shape = com.lastwave.app.ui.common.groupShape(com.lastwave.app.ui.common.GroupPosition.TOP),
                    color = actionContainerColor,
                    modifier = Modifier.fillMaxWidth().pressScale(settingsPress, 0.985f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (ios) 36.dp else 40.dp)
                                .background(if (ios) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = null,
                                tint = if (ios) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(if (ios) 24.dp else 20.dp),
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
                val jamPress = remember { MutableInteractionSource() }
                Surface(
                    interactionSource = jamPress,
                    onClick = {
                        showAccountMenu = false
                        showJamSheet = true
                    },
                    shape = com.lastwave.app.ui.common.groupShape(com.lastwave.app.ui.common.GroupPosition.MIDDLE),
                    color = actionContainerColor,
                    modifier = Modifier.fillMaxWidth().pressScale(jamPress, 0.985f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (ios) 36.dp else 40.dp)
                                .background(if (ios) Color.Transparent else MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Group,
                                contentDescription = null,
                                tint = if (ios) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(if (ios) 24.dp else 20.dp),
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
                val statsPress = remember { MutableInteractionSource() }
                Surface(
                    interactionSource = statsPress,
                    onClick = {
                        showAccountMenu = false
                        onOpenListeningStats()
                    },
                    shape = com.lastwave.app.ui.common.groupShape(com.lastwave.app.ui.common.GroupPosition.MIDDLE),
                    color = actionContainerColor,
                    modifier = Modifier.fillMaxWidth().pressScale(statsPress, 0.985f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (ios) 36.dp else 40.dp)
                                .background(if (ios) Color.Transparent else MaterialTheme.colorScheme.tertiaryContainer, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Leaderboard,
                                contentDescription = null,
                                tint = if (ios) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(if (ios) 24.dp else 20.dp),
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
                val castPlayback by musicPlayer.stateWithoutProgress.collectAsStateWithLifecycle()
                val casting = castPlayback.isCasting && !castPlayback.isDesktopSync
                val castPress = remember { MutableInteractionSource() }
                Surface(
                    interactionSource = castPress,
                    onClick = {
                        if (castAvailable && routeButton?.performClick() == true) showAccountMenu = false
                        else android.widget.Toast.makeText(context, context.getString(R.string.cast_unavailable), android.widget.Toast.LENGTH_SHORT).show()
                    },
                    shape = com.lastwave.app.ui.common.groupShape(com.lastwave.app.ui.common.GroupPosition.BOTTOM),
                    color = actionContainerColor,
                    modifier = Modifier.fillMaxWidth().semantics { selected = casting }.pressScale(castPress, 0.985f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (ios) 36.dp else 40.dp)
                                .background(if (ios) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            // Keep the route chooser attached, but let the row own the hit target.
                            // MediaRouteButton's framework padding clips its glyph in a 24dp slot.
                            if (castAvailable) {
                                androidx.compose.ui.viewinterop.AndroidView(
                                    modifier = Modifier.size(1.dp).clearAndSetSemantics { },
                                    factory = { viewContext ->
                                        androidx.mediarouter.app.MediaRouteButton(viewContext).apply {
                                            alpha = 0f
                                            isFocusable = false
                                            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                                            com.google.android.gms.cast.framework.CastButtonFactory.setUpMediaRouteButton(viewContext, this)
                                            routeButton = this
                                        }
                                    },
                                )
                            }
                            Icon(
                                if (casting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                contentDescription = null,
                                tint = when {
                                    !castAvailable -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.46f)
                                    casting -> MaterialTheme.colorScheme.primary
                                    ios -> MaterialTheme.colorScheme.onSurface
                                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.size(24.dp),
                            )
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

        if (showEditNameDialog) {
            AlertDialog(
                onDismissRequest = { showEditNameDialog = false },
                shape = SkinCornerShape(28.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = {
                    Text(
                        text = editDisplayNameLabel,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                text = {
                    OutlinedTextField(
                        value = draftDisplayName,
                        onValueChange = { draftDisplayName = it },
                        singleLine = true,
                        label = { Text(textContext.getString(R.string.profile_display_name)) },
                        placeholder = { Text(connectedAccountName) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            profileImageViewModel.setDisplayName(draftDisplayName)
                            showEditNameDialog = false
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(textContext.getString(R.string.common_save))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showEditNameDialog = false }) {
                        Text(textContext.getString(R.string.common_cancel))
                    }
                },
            )
        }
    }

    if (showJamSheet) {
        com.lastwave.app.ui.jam.LastWaveJamSheet(
            onDismiss = { showJamSheet = false },
        )
    }
}
