package com.lastwave.app.ui.settings

import androidx.compose.material3.HorizontalDivider
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.local.SeekbarStyle

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Vibration
import com.lastwave.app.data.local.CELLULAR_QUALITY_AUTO
import com.lastwave.app.data.local.DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME
import com.lastwave.app.data.local.musicHapticsConfig
import com.lastwave.app.playback.haptics.MusicHapticsConfig
import com.lastwave.app.playback.haptics.MusicHapticsEngineMode
import com.lastwave.app.playback.haptics.MusicHapticsIntensity
import com.lastwave.app.playback.haptics.MusicHapticsMode
import com.lastwave.app.ui.player.QualityGlyphs
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.FolderOpen
import com.lastwave.app.ui.jam.LastWaveJamSheet
import com.lastwave.app.ui.jam.LastWaveJamViewModel
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import com.lastwave.app.ui.common.HeaderActionIcon
import com.google.android.gms.wearable.Node
import androidx.compose.material.icons.filled.Watch
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Shape
import kotlinx.coroutines.delay
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.SignalCellularAlt
import com.lastwave.app.util.BatteryOptimizationHelper
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterTiltShift
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Waves
import com.lastwave.app.data.local.LyricsProvider
import com.lastwave.app.data.local.RecommendationSource
import com.lastwave.app.ui.player.LyricsOffsetDialog
import com.lastwave.app.ui.player.LyricsSizeDialog
import androidx.compose.material.icons.rounded.FormatSize
import kotlin.math.roundToInt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.SpeakerPhone
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.blur
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.lastwave.app.ui.common.GlassHeaderLayout
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.lastwave.app.data.local.AppLanguage
import com.lastwave.app.data.local.nativeDisplayName
import com.lastwave.app.data.lyrics.TRANSLATION_LANGUAGES
import com.lastwave.app.data.lyrics.translationLanguageName
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import java.util.Locale

import com.lastwave.app.ui.player.LocalMiniPlayerScrollClearance
import com.lastwave.app.R
import com.lastwave.app.data.local.AccentMode
import com.lastwave.app.data.local.ThemeMode
import com.lastwave.app.data.local.AppIcon
import com.lastwave.app.data.local.EQ_BAND_FREQS_HZ
import com.lastwave.app.data.local.EQ_MAX_GAIN_DB
import com.lastwave.app.data.local.EqualizerPresets
import com.lastwave.app.data.local.EqualizerSettings
import com.lastwave.app.playback.ClarityPresets
import com.lastwave.app.playback.LoudnessMode
import com.lastwave.app.data.local.eqBandLabel
import com.lastwave.app.ui.common.ConnectedButtonGroup
import com.lastwave.app.ui.common.ConnectedButtonItem
import com.lastwave.app.ui.common.ExpressiveHeader
import com.lastwave.app.ui.common.safeDrawingBottomPadding
import com.lastwave.app.ui.common.safeHorizontalContentPadding
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.theme.ExpressivePillShape
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.tooling.preview.Preview
import kotlin.math.roundToInt
import kotlin.math.roundToLong



/**
 * Faithful port of settings.js (par 8): Last.fm account management, appearance
 * (AMOLED / Dynamic Color / Monochrome / accent presets / custom color
 * wheel), iTunes/ListenBrainz artwork toggles, data management (clear
 * recommendation exclusions, clear all data), backup & restore, and app info.
 *
 * Visuals only: restyled into a Material 3 Expressive presentation
 * (larger touch targets, per-row cards, tonal icon badges, spring-based
 * press feedback). Every setting, callback, and piece of state below is
 * unchanged from the original implementation.
 */

enum class SettingsTab(
    @androidx.annotation.StringRes val titleRes: Int,
    @androidx.annotation.StringRes val subtitleRes: Int,
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    AUDIO(
        titleRes = R.string.set_cat_audio,
        subtitleRes = R.string.set_cat_audio_sub,
        title = "Audio",
        subtitle = "Streaming quality, Audio engine, Equalizer, Output & Loudness",
        icon = Icons.Rounded.GraphicEq,
    ),
    APPEARANCE(
        titleRes = R.string.set_cat_appear,
        subtitleRes = R.string.set_cat_appear_sub,
        title = "Appearance",
        subtitle = "Themes, Colors, Artwork, Lyrics",
        icon = Icons.Rounded.Palette,
    ),
    WEAR_OS(
        titleRes = R.string.set_cat_wear,
        subtitleRes = R.string.set_cat_wear_sub,
        title = "Wear OS Watch",
        subtitle = "Connected smartwatches, Playlists & Radios sync, Real-time playback bridge",
        icon = Icons.Filled.Watch,
    ),
    YOUTUBE(
        titleRes = R.string.set_cat_yt,
        subtitleRes = R.string.set_cat_yt_sub,
        title = "YouTube",
        subtitle = "Account connection, 24/7 Library sync, Channels, History",
        icon = Icons.Rounded.CloudSync,
    ),
    SPOTIFY(
        titleRes = R.string.set_cat_spotify,
        subtitleRes = R.string.set_cat_spotify_sub,
        title = "Spotify",
        subtitle = "Account connection, Canvas, Playlist imports & Liked Songs sync",
        icon = QualityGlyphs.Spotify,
    ),
    SCROBBLERS(
        titleRes = R.string.set_cat_scrobblers,
        subtitleRes = R.string.set_cat_scrobblers_sub,
        title = "Scrobblers",
        subtitle = "ListenBrainz, Libre.fm & Last.fm",
        icon = Icons.Rounded.Album,
    ),
    LIBRARY(
        titleRes = R.string.set_cat_lib,
        subtitleRes = R.string.set_cat_lib_sub,
        title = "Library",
        subtitle = "Home layout, Playlist imports, Downloads, Exclusions",
        icon = Icons.Rounded.QueueMusic,
    ),
    DATA_BACKUP(
        titleRes = R.string.set_cat_data,
        subtitleRes = R.string.set_cat_data_sub,
        title = "Data",
        subtitle = "Cache cleanup, Export & Import settings, Database tools",
        icon = Icons.Rounded.Backup,
    ),
    ABOUT(
        titleRes = R.string.set_cat_about,
        subtitleRes = R.string.set_cat_about_sub,
        title = "About",
        subtitle = "Version info, Telegram community, GitHub repository",
        icon = Icons.Rounded.Info,
    ),
    LYRICS(
        titleRes = R.string.settings_lyrics_settings,
        subtitleRes = R.string.settings_lyrics_settings_sub,
        title = "Lyrics",
        subtitle = "Provider, style, sync offset, text size and display",
        icon = Icons.Rounded.Lyrics,
    ),
    NOW_PLAYING(
        titleRes = R.string.settings_now_playing_title,
        subtitleRes = R.string.settings_now_playing_player_sub,
        title = "Now Playing",
        subtitle = "Background, Monet colors, seekbar and canvas",
        icon = Icons.Rounded.PlayCircle,
    ),
}

private fun streamingQualityLabel(quality: Int): String = when (quality) {
    CELLULAR_QUALITY_AUTO -> "Auto"
    28 -> "Dolby Atmos"
    27, 7 -> "Hi-Res Lossless"
    6 -> "CD Lossless"
    5 -> "Standard (320 kbps)"
    4 -> "Data Saver"
    -1 -> "YouTube Music"
    else -> "Hi-Res Lossless"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit = {},
    onLoggedOut: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenStorage: () -> Unit = {},
    onOpenModules: () -> Unit = {},
    onOpenHomeSections: () -> Unit = {},
    onOpenExcludedSongs: () -> Unit = {},
    onOpenYouTubeImport: () -> Unit = {},
    onOpenYouTubeLogin: () -> Unit = {},
    onOpenExternalImport: () -> Unit = {},
    onOpenSpotifyLogin: () -> Unit = {},
    onOpenSpotifyTokenImport: () -> Unit = {},
    onOpenJam: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    jamViewModel: LastWaveJamViewModel = hiltViewModel(),
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val jamUiState by jamViewModel.uiState.collectAsStateWithLifecycle()
    val avatarUrl by viewModel.avatarUrl.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val matchProgress by viewModel.matchProgress.collectAsStateWithLifecycle()
    val downloadCount by viewModel.downloadCount.collectAsStateWithLifecycle()
    val downloadTotalBytes by viewModel.downloadTotalBytes.collectAsStateWithLifecycle()
    val ytConnection by viewModel.ytConnection.collectAsStateWithLifecycle()
    val ytSyncEnabled by viewModel.ytSyncEnabled.collectAsStateWithLifecycle()
    val ytHistorySyncEnabled by viewModel.ytHistorySyncEnabled.collectAsStateWithLifecycle()
    val ytSyncState by viewModel.ytSyncState.collectAsStateWithLifecycle()
    val ytLastSyncAt by viewModel.ytLastSyncAt.collectAsStateWithLifecycle()
    val syncedPlaylistIds by viewModel.syncedPlaylistIds.collectAsStateWithLifecycle()
    val allPlaylists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val ytAccountPlaylists by viewModel.ytAccountPlaylists.collectAsStateWithLifecycle()
    val hiddenYtLibraryPlaylistIds by viewModel.hiddenYtLibraryPlaylistIds.collectAsStateWithLifecycle()
    val ytChannels by viewModel.ytChannels.collectAsStateWithLifecycle()
    val ytChannelsLoading by viewModel.ytChannelsLoading.collectAsStateWithLifecycle()
    val spotifyConnected by viewModel.spotifyConnected.collectAsStateWithLifecycle()
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    val usbExclusiveEnabled by viewModel.usbExclusiveEnabled.collectAsStateWithLifecycle()
    val showUsbBuffer = usbExclusiveEnabled &&
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
    val usbBufferDurationMs by viewModel.usbBufferDurationMs.collectAsStateWithLifecycle()
    val internalDirectEnabled by viewModel.internalDirectEnabled.collectAsStateWithLifecycle()
    val usbVolumeMode by viewModel.usbVolumeMode.collectAsStateWithLifecycle()
    val internalDirectAvailability by viewModel.internalDirectAvailability.collectAsStateWithLifecycle()
    val loudness by viewModel.loudness.collectAsStateWithLifecycle()
    val updateInfo by viewModel.updateInfo.collectAsStateWithLifecycle()
    val discordPresenceEnabled by viewModel.discordPresenceEnabled.collectAsStateWithLifecycle()
    val isLastFmConnected by viewModel.isLastFmConnected.collectAsStateWithLifecycle()
    val listenBrainzAccount by viewModel.listenBrainzAccount.collectAsStateWithLifecycle()
    val libreFmAccount by viewModel.libreFmAccount.collectAsStateWithLifecycle()
    val scrobblerConnections by viewModel.scrobblerConnections.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val lastFmAuthUrl by viewModel.lastFmAuthUrl.collectAsStateWithLifecycle()
    val lastFmConnecting by viewModel.lastFmConnecting.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Last.fm web auth (Settings → Integrations): open the auth URL in Custom
    // Tabs the moment SettingsViewModel produces one.
    androidx.compose.runtime.LaunchedEffect(lastFmAuthUrl) {
        lastFmAuthUrl?.let { url ->
            runCatching {
                androidx.browser.customtabs.CustomTabsIntent.Builder().build()
                    .launchUrl(context, android.net.Uri.parse(url))
            }.onFailure {
                viewModel.showToast(context.getString(R.string.toast_no_browser_lfm))
                viewModel.cancelLastFmConnect()
            }
        }
    }
    var showQualityDialog by remember { mutableStateOf(false) }
    var editingCellularQuality by remember { mutableStateOf(false) }
    var showDownloadQualityDialog by remember { mutableStateOf(false) }
    var showHiResStartDialog by remember { mutableStateOf(false) }
    var showEqSheet by remember { mutableStateOf(false) }
    var showAutoEq by remember { mutableStateOf(false) }
    var showSeekbarStyleDialog by remember { mutableStateOf(false) }
    var showNowPlayingBackgroundDialog by remember { mutableStateOf(false) }
    var showNowPlayingMonetDialog by remember { mutableStateOf(false) }
    var showLyricsStyleDialog by remember { mutableStateOf(false) }
    var showLyricsProviderDialog by remember { mutableStateOf(false) }
    var showLyricsOffsetDialog by remember { mutableStateOf(false) }
    var showLyricsSizeDialog by remember { mutableStateOf(false) }
    var showLyricsAutoHideDialog by remember { mutableStateOf(false) }
    var showTranslationLanguageDialog by remember { mutableStateOf(false) }
    var showLoudnessDialog by remember { mutableStateOf(false) }
    var showUsbBufferDialog by rememberSaveable(showUsbBuffer) { mutableStateOf(false) }
    var showDsdOutputModeDialog by remember { mutableStateOf(false) }
    var showUsbVolumeModeDialog by remember { mutableStateOf(false) }
    var showSyncPlaylistsSheet by remember { mutableStateOf(false) }
    var showYtLibraryVisibilitySheet by remember { mutableStateOf(false) }
    var showYtChannelSheet by remember { mutableStateOf(false) }
    var showYtDisconnectConfirm by remember { mutableStateOf(false) }
    var showSpotifyDisconnectConfirm by remember { mutableStateOf(false) }
    var showRecommendationSourceDialog by remember { mutableStateOf(false) }
    var showCookieLoginDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showJamSheet by remember { mutableStateOf(false) }
    val connectedWatches by viewModel.connectedWatches.collectAsStateWithLifecycle()
    val watchLastSyncTimestamp by viewModel.watchLastSyncTimestamp.collectAsStateWithLifecycle()
    val watchStorageCap by viewModel.watchStorageCap.collectAsStateWithLifecycle()
    val availableWatchPlaylists by viewModel.availableWatchPlaylists.collectAsStateWithLifecycle()
    val watchSyncedPlaylistIds by viewModel.watchSyncedPlaylistIds.collectAsStateWithLifecycle()

    var selectedWatchForDiagnostics by remember { mutableStateOf<Node?>(null) }
    var showWatchStorageCapDialog by remember { mutableStateOf(false) }
    var showWatchPlaylistsDialog by remember { mutableStateOf(false) }
    var activeSettingDetail by remember { mutableStateOf<SettingDetailInfo?>(null) }
    val currentLanguage = remember(misc.appLanguageTag) { AppLanguage.fromTag(misc.appLanguageTag) }

    // Sends the user to Android's own Notification Listener access screen
    // — the one permission this feature needs that the app can never grant

    // "*/*" rather than "application/json": many document providers (Drive,
    // Downloads, some file managers) report a .json file as
    // application/octet-stream or text/plain, and GetContent's mime filter
    // hides anything that doesn't match — the user's own backup file would
    // silently not show up. Real validation happens right after the file is
    // read (stagePendingRestore), so being permissive here is safe.
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.handleRestorePicked(uri)
        }
    }

    val csvPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.handleCsvPicked(uri)
        }
    }

    var showYouTubeImportSheet by remember { mutableStateOf(false) }

    // Lets the user pick exactly where the backup file is saved (SAF), so
    // it's guaranteed to be somewhere restoreLauncher's picker can browse
    // back to later — unlike a silent write into app-private storage.
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportBackup(uri, appVersionName(context))
    }

    CompositionLocalProvider(
        LocalSettingDetailViewer provides { activeSettingDetail = it },
    ) {
        var activeTab by remember { mutableStateOf<SettingsTab?>(null) }
        var isSearchBarVisible by rememberSaveable { mutableStateOf(false) }
        var highlightedSettingId by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(activeTab) {
            if (activeTab == SettingsTab.WEAR_OS) {
                viewModel.refreshWatches()
            }
        }
        val focusManager = LocalFocusManager.current

        val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
        val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()

        LaunchedEffect(highlightedSettingId) {
            if (highlightedSettingId != null) {
                delay(3200L)
                highlightedSettingId = null
            }
        }

        BackHandler(enabled = searchQuery.isNotBlank() || isSearchBarVisible || activeTab != null) {
            if (searchQuery.isNotBlank() || isSearchBarVisible) {
                viewModel.clearSearch()
                isSearchBarVisible = false
            } else if (activeTab == SettingsTab.LYRICS || activeTab == SettingsTab.NOW_PLAYING) {
                activeTab = SettingsTab.APPEARANCE
            } else if (activeTab != null) {
                activeTab = null
            }
        }

        GlassHeaderLayout(
            Modifier
                .fillMaxSize()
                .adaptiveContentWidth(maxWidth = 760.dp),
            header = { headerModifier, headerBackdrop ->
        ExpressiveHeader(
            modifier = headerModifier,
            backdrop = headerBackdrop,
            title = if (searchQuery.isNotBlank()) {
                stringResource(R.string.settings_search_title)
            } else {
                activeTab?.let { stringResource(it.titleRes) } ?: stringResource(R.string.settings)
            },
            onBack = {
                if (searchQuery.isNotBlank() || isSearchBarVisible) {
                    viewModel.clearSearch()
                    isSearchBarVisible = false
                } else if (activeTab == SettingsTab.LYRICS || activeTab == SettingsTab.NOW_PLAYING) {
                    activeTab = SettingsTab.APPEARANCE
                } else if (activeTab != null) {
                    activeTab = null
                } else {
                    onBack()
                }
            },
            actions = {
                HeaderActionIcon(
                    icon = if (isSearchBarVisible || searchQuery.isNotBlank()) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = if (isSearchBarVisible || searchQuery.isNotBlank()) stringResource(R.string.settings_search_clear) else stringResource(R.string.settings_search_title),
                    onClick = {
                        if (isSearchBarVisible || searchQuery.isNotBlank()) {
                            viewModel.clearSearch()
                            isSearchBarVisible = false
                        } else {
                            isSearchBarVisible = true
                        }
                    },
                )
            },
        )
            },
        ) { headerInset ->
        // While searching, the search bar and results start below the header.
        val searching = isSearchBarVisible || searchQuery.isNotBlank()
        val listTopInset = if (searching) 0.dp else headerInset
        Column(Modifier.fillMaxSize().padding(top = headerInset - listTopInset)) {
        AnimatedVisibility(
            visible = isSearchBarVisible,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            SettingsSearchBar(
                query = searchQuery,
                onQueryChange = viewModel::onSearchQueryChange,
                onClear = {
                    if (searchQuery.isNotBlank()) {
                        viewModel.clearSearch()
                    } else {
                        isSearchBarVisible = false
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        if (searchQuery.isNotBlank()) {
            SettingsSearchResultsList(
                query = searchQuery,
                results = searchResults,
                onResultClick = { entry ->
                    focusManager.clearFocus()
                    viewModel.clearSearch()
                    isSearchBarVisible = false
                    activeTab = entry.parentTab
                    highlightedSettingId = entry.id
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                val isForward = (initialState == null && targetState != null) ||
                    (initialState == SettingsTab.APPEARANCE && (targetState == SettingsTab.LYRICS || targetState == SettingsTab.NOW_PLAYING))
                val isBack = (initialState != null && targetState == null) ||
                    ((initialState == SettingsTab.LYRICS || initialState == SettingsTab.NOW_PLAYING) && targetState == SettingsTab.APPEARANCE)
                if (isForward) {
                    (slideInHorizontally { width -> width / 4 } + fadeIn()).togetherWith(
                        slideOutHorizontally { width -> -width / 4 } + fadeOut(),
                    )
                } else if (isBack) {
                    (slideInHorizontally { width -> -width / 4 } + fadeIn()).togetherWith(
                        slideOutHorizontally { width -> width / 4 } + fadeOut(),
                    )
                } else {
                    fadeIn().togetherWith(fadeOut())
                }
            },
            label = "SettingsTabTransition",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { tab ->
            val listState = remember(tab) { LazyListState() }

            LaunchedEffect(highlightedSettingId, tab) {
                if (highlightedSettingId != null && tab != null) {
                    val targetIndex = getTargetSectionIndex(highlightedSettingId)
                    if (targetIndex > 0) {
                        delay(80L)
                        listState.animateScrollToItem(targetIndex)
                    } else if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                        delay(80L)
                        listState.animateScrollToItem(0)
                    }
                }
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp + listTopInset,
                    bottom = 32.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize().safeHorizontalContentPadding(),
            ) {
                when (tab) {
                    null -> {
                        if (connectedWatches.isNotEmpty()) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionLabel("Connected Device")
                                    SettingsGroup(rowCount = 1) { _, position ->
                                        SettingsActionCard(
                                            icon = Icons.Filled.Watch,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = "Wear OS: ${connectedWatches.first().displayName.ifBlank { "Smartwatch" }}",
                                            subtitle = "Connected \u2022 Tap to configure synced playlists, radios & remote control",
                                            onClick = { activeTab = SettingsTab.WEAR_OS },
                                            position = position,
                                            isHighlighted = true,
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel("Collaboration & Social")
                                SettingsGroup(rowCount = 1) { _, position ->
                                    SettingsActionCard(
                                        icon = Icons.Rounded.Group,
                                        iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        title = stringResource(R.string.settings_jam_title),
                                        subtitle = if (jamUiState.isConnected) {
                                            "In Session: #${jamUiState.roomCode} \u2022 ${jamUiState.participants.size} listening together"
                                        } else {
                                            stringResource(R.string.settings_jam_sub)
                                        },
                                        onClick = onOpenJam,
                                        position = position,
                                    )
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel("Services & Add-ons")
                                SettingsGroup(rowCount = 5) { index, position ->
                                    when (index) {
                                        0 -> SettingsActionCard(
                                            icon = Icons.Rounded.Extension,
                                            iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            title = stringResource(R.string.settings_modules_title),
                                            subtitle = stringResource(R.string.settings_modules_sub),
                                            onClick = onOpenModules,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "services.modules" || highlightedSettingId == "library.modules"),
                                        )
                                        1 -> SettingsActionCard(
                                            icon = Icons.Filled.Watch,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.set_cat_wear),
                                            subtitle = if (connectedWatches.isNotEmpty()) {
                                                "${connectedWatches.first().displayName.ifBlank { "Smartwatch" }} Connected \u2022 Synced Playlists & Remote"
                                            } else {
                                                stringResource(R.string.set_cat_wear_sub)
                                            },
                                            onClick = { activeTab = SettingsTab.WEAR_OS },
                                            position = position,
                                            isHighlighted = (highlightedSettingId?.startsWith("wear") == true),
                                        )
                                        2 -> SettingsActionCard(
                                            icon = Icons.Rounded.Album,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.set_cat_scrobblers),
                                            subtitle = stringResource(R.string.set_cat_scrobblers_sub),
                                            onClick = { activeTab = SettingsTab.SCROBBLERS },
                                            position = position,
                                        )
                                        3 -> SettingsActionCard(
                                            icon = Icons.Rounded.CloudSync,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = stringResource(R.string.set_cat_yt),
                                            subtitle = if (ytConnection.isConnected) {
                                                "Connected as ${ytConnection.accountName} • 24/7 library sync"
                                            } else {
                                                "YouTube Music account, channels, history & 24/7 sync"
                                            },
                                            onClick = { activeTab = SettingsTab.YOUTUBE },
                                            position = position,
                                        )
                                        else -> SettingsActionCard(
                                            icon = QualityGlyphs.Spotify,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.set_cat_spotify),
                                            subtitle = if (spotifyConnected) {
                                                "Connected (sp_dc) • Canvas, playlist imports & Liked Songs sync"
                                            } else {
                                                "Account connection, Canvas, playlist imports & Liked Songs sync"
                                            },
                                            onClick = { activeTab = SettingsTab.SPOTIFY },
                                            position = position,
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel("Playback & UI")
                                SettingsGroup(rowCount = 3) { index, position ->
                                    when (index) {
                                        0 -> SettingsActionCard(
                                            icon = Icons.Rounded.Palette,
                                            iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            title = stringResource(R.string.set_cat_appear),
                                            subtitle = stringResource(R.string.set_cat_appear_sub),
                                            onClick = { activeTab = SettingsTab.APPEARANCE },
                                            position = position,
                                        )
                                        1 -> SettingsActionCard(
                                            icon = Icons.Rounded.GraphicEq,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.set_cat_audio),
                                            subtitle = stringResource(R.string.set_cat_audio_sub),
                                            onClick = { activeTab = SettingsTab.AUDIO },
                                            position = position,
                                        )
                                        else -> SettingsActionCard(
                                            icon = Icons.Rounded.QueueMusic,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = stringResource(R.string.set_cat_lib),
                                            subtitle = run {
                                                val count = downloadCount
                                                if (count > 0) "$count songs downloaded • Imports, Home layout" else "Home layout, Playlist imports, Downloads, Exclusions"
                                            },
                                            onClick = { activeTab = SettingsTab.LIBRARY },
                                            position = position,
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel("System & About")
                                SettingsGroup(rowCount = 2) { index, position ->
                                    when (index) {
                                        0 -> SettingsActionCard(
                                            icon = Icons.Rounded.Backup,
                                            iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            title = stringResource(R.string.set_cat_data),
                                            subtitle = stringResource(R.string.set_cat_data_sub),
                                            onClick = { activeTab = SettingsTab.DATA_BACKUP },
                                            position = position,
                                        )
                                        else -> SettingsActionCard(
                                            icon = Icons.Rounded.Info,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.set_cat_about),
                                            subtitle = if (updateInfo.isUpdateAvailable) "Update Available (${updateInfo.latestVersion}) \u2022 v${appVersionName(context)}" else "v${appVersionName(context)} \u2022 Language, Community, Source code",
                                            onClick = { activeTab = SettingsTab.ABOUT },
                                            position = position,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingsTab.AUDIO -> {
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_audio))
                    val wifiQualitySubtitle = streamingQualityLabel(misc.wifiStreamingQuality)
                    val cellularQualitySubtitle = streamingQualityLabel(misc.cellularStreamingQuality)
                    val downloadQualitySubtitle = when (misc.downloadQuality) {
                        DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME -> stringResource(R.string.settings_download_quality_select)
                        28 -> "Dolby Atmos (Spatial Immersive Audio)"
                        27 -> "Hi-Res (24-bit / 192 kHz FLAC)"
                        7 -> "Hi-Res (24-bit / 96 kHz FLAC)"
                        6 -> "CD Lossless (16-bit / 44.1 kHz FLAC)"
                        5 -> "Standard (320 kbps MP3)"
                        4 -> "Data Saver (96 kbps HE-AAC)"
                        -1 -> "YouTube Music (AAC / Opus)"
                        else -> "Hi-Res (24-bit / 192 kHz FLAC)"
                    }

                    val isIgnored = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
                    val audioRows = buildList<@Composable (GroupPosition) -> Unit> {
                        add { position ->
                            SettingsActionCard(
                                icon = Icons.Rounded.Wifi,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = "Wi-Fi streaming quality",
                                subtitle = wifiQualitySubtitle,
                                onClick = {
                                    editingCellularQuality = false
                                    showQualityDialog = true
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.streaming_quality" || highlightedSettingId == "audio.wifi_streaming_quality"),
                            )
                        }
                        add { position ->
                            SettingsActionCard(
                                icon = Icons.Rounded.SignalCellularAlt,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = "Cellular streaming quality",
                                subtitle = cellularQualitySubtitle,
                                onClick = {
                                    editingCellularQuality = true
                                    showQualityDialog = true
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.cellular_streaming_quality"),
                            )
                        }
                        add { position ->
                            SettingsActionCard(
                                icon = Icons.Rounded.CloudDownload,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_download_quality),
                                subtitle = "$downloadQualitySubtitle \u2022 Lossless & YouTube",
                                onClick = { showDownloadQualityDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.download_quality"),
                            )
                        }
                        add { position ->
                            SettingsActionCard(
                                icon = Icons.Rounded.HighQuality,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = "Playback start",
                                subtitle = misc.hiResStart.title,
                                onClick = { showHiResStartDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.auto_upgrade_hi_res"),
                            )
                        }
                        add { position ->
                            SettingsToggleCard(
                                icon = Icons.Rounded.Tune,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_bit_perfect),
                                subtitle = if (misc.isBitPerfectEnabled) {
                                    stringResource(R.string.settings_bit_perfect_on_detail)
                                } else {
                                    stringResource(R.string.settings_bit_perfect_off_detail)
                                },
                                checked = misc.isBitPerfectEnabled,
                                onCheckedChange = viewModel::setBitPerfectEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.bit_perfect"),
                            )
                        }
                        val hfSettings by viewModel.autoMixSettings.collectAsStateWithLifecycle()
                        add { position ->
                            SettingsToggleCard(
                                icon = QualityGlyphs.AutoMix,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = "AutoMix",
                                subtitle = if (hfSettings.autoMixEnabled) {
                                    if (hfSettings.durationMode == com.lastwave.app.playback.automix.api.TransitionDurationMode.AUTO) {
                                        "Active \u2022 Phrase-matched transition (Auto)"
                                    } else {
                                        "Active \u2022 Custom DJ blend (${hfSettings.targetDurationSeconds}s)"
                                    }
                                } else {
                                    "Beat-matched mixes when the songs allow, clean fades when not"
                                },
                                checked = hfSettings.autoMixEnabled,
                                onCheckedChange = viewModel::setAutoMixEnabled,
                                position = position,
                            )
                        }
                        if (hfSettings.autoMixEnabled) {
                            add { position ->
                                AutoMixControlsCard(
                                    settings = hfSettings,
                                    onDurationModeChange = viewModel::setAutoMixDurationMode,
                                    onSecondsChange = viewModel::setAutoMixTargetSeconds,
                                    onSpectralSweepsChange = viewModel::setAutoMixSpectralSweeps,
                                    position = position,
                                )
                            }
                        }
                        add { position ->
                            SettingsToggleCard(
                                icon = QualityGlyphs.MusicHaptics,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = "Music Haptics",
                                subtitle = if (misc.musicHapticsEnabled) {
                                    "Physical rhythm synchronization via phone's haptic motor (Active)"
                                } else {
                                    "Physical rhythm synchronization via phone's haptic motor"
                                },
                                checked = misc.musicHapticsEnabled,
                                onCheckedChange = viewModel::setMusicHapticsEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.music_haptics"),
                            )
                        }
                        add { position ->
                            SettingsToggleCard(
                                icon = Icons.Rounded.QueuePlayNext,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = "Autoplay similar songs",
                                subtitle = if (misc.autoplaySimilarEnabled) {
                                    "When the queue ends, keep playing similar songs"
                                } else {
                                    "Stop when the queue ends; nothing is added automatically"
                                } ,
                                checked = misc.autoplaySimilarEnabled,
                                onCheckedChange = viewModel::setAutoplaySimilarEnabled,
                                position = position,
                            )
                        }
                        add { position ->
                            SettingsToggleCard(
                                icon = QualityGlyphs.Crossfade,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_crossfade),
                                subtitle = if (misc.crossfadeEnabled && misc.isBitPerfectEnabled) {
                                    "Paused while Bit-Perfect is enabled"
                                } else if (misc.crossfadeEnabled) {
                                    "Smooth transition between tracks \u2022 ${misc.crossfadeSeconds} sec"
                                } else {
                                    "Blend the end of a track into the next one"
                                },
                                checked = misc.crossfadeEnabled,
                                onCheckedChange = viewModel::setCrossfadeEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.crossfade"),
                            )
                        }
                        if (misc.crossfadeEnabled) {
                            add { position ->
                                CrossfadeDurationRow(
                                    seconds = misc.crossfadeSeconds,
                                    onSecondsChange = viewModel::setCrossfadeSeconds,
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "audio.crossfade_duration"),
                                )
                            }
                        }
                        add { position ->
                            SettingsToggleCard(
                                icon = Icons.Rounded.StopCircle,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_stop_on_recents),
                                subtitle = if (misc.stopPlaybackOnTaskRemoved) {
                                    stringResource(R.string.settings_stop_on_recents_on)
                                } else {
                                    stringResource(R.string.settings_stop_on_recents_off)
                                },
                                checked = misc.stopPlaybackOnTaskRemoved,
                                onCheckedChange = viewModel::setStopPlaybackOnTaskRemoved,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.stop_on_recents"),
                            )
                        }
                        add { position ->
                            SettingsToggleCard(
                                icon = Icons.AutoMirrored.Rounded.VolumeOff,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_pause_on_zero_volume),
                                subtitle = stringResource(R.string.settings_pause_on_zero_volume_desc),
                                checked = misc.pauseOnZeroVolume,
                                onCheckedChange = viewModel::setPauseOnZeroVolume,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.pause_on_zero_volume"),
                            )
                        }
                        if (!isIgnored) {
                            add { position ->
                                SettingsActionCard(
                                    icon = Icons.Rounded.Bolt,
                                    iconContainer = MaterialTheme.colorScheme.errorContainer,
                                    iconTint = MaterialTheme.colorScheme.onErrorContainer,
                                    title = stringResource(R.string.settings_battery_title),
                                    subtitle = stringResource(R.string.set_battery_restricted),
                                    onClick = { BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context) },
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "audio.battery_optimization"),
                                )
                            }
                        }
                    }
                    SettingsGroup(rowCount = audioRows.size) { index, position ->
                        audioRows[index](position)
                    }
                }
            }

                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Output & Loudness")
                    val loudnessSubtitle = when (loudness.mode) {
                        LoudnessMode.TRACK -> "Track \u2022 Match every track to -14 LUFS"
                        LoudnessMode.ALBUM -> "Album \u2022 Keep intentional album dynamics"
                        else -> "Off \u2022 Play tagged tracks at original level"
                    }
                    SettingsGroup(rowCount = if (showUsbBuffer) 11 else 10) { index, position ->
                        val row = if (!showUsbBuffer && index > 0) index + 1 else index
                        when (row) {
                            0 -> SettingsToggleCard(
                                icon = Icons.Rounded.Usb,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.set_usb_title),
                                subtitle = if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
                                    stringResource(R.string.set_usb_old)
                                } else if (usbExclusiveEnabled || misc.isBitPerfectEnabled) {
                                    stringResource(R.string.set_usb_on)
                                } else {
                                    stringResource(R.string.set_usb_off)
                                },
                                checked = usbExclusiveEnabled,
                                onCheckedChange = viewModel::setUsbExclusiveEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.usb_exclusive"),
                            )
                            1 -> SettingsActionCard(
                                icon = Icons.Rounded.Tune,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.set_usb_buffer_title),
                                subtitle = stringResource(R.string.set_usb_buffer_ms, usbBufferDurationMs),
                                onClick = { showUsbBufferDialog = true },
                                position = position,
                                detailDescription = stringResource(
                                    R.string.set_usb_buffer_description,
                                    com.lastwave.app.playback.usb.UsbExclusivePrefs.DEFAULT_BUFFER_MS,
                                ),
                            )
                            2 -> {
                                // Probe what this output accepts only once the row is on screen.
                                LaunchedEffect(Unit) { viewModel.refreshInternalDirectAvailability() }
                                SettingsToggleCard(
                                icon = Icons.Rounded.SpeakerPhone,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_internal_direct),
                                subtitle = when {
                                    !internalDirectEnabled -> stringResource(R.string.settings_internal_direct_off)
                                    internalDirectAvailability.available ->
                                        stringResource(R.string.settings_internal_direct_on)
                                    else -> stringResource(
                                        R.string.settings_internal_direct_inactive,
                                        stringResource(com.lastwave.app.playback.internalFailureDetail(internalDirectAvailability.reason)),
                                    )
                                },
                                checked = internalDirectEnabled,
                                // Greyed out only when this device can never bypass the mixer.
                                // A route- or format-specific refusal must not lock the toggle:
                                // turning it off used to grey it out until the app restarted.
                                enabled = internalDirectEnabled || internalDirectAvailability.canEnable,
                                onCheckedChange = viewModel::setInternalDirectEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.internal_direct"),
                            )
                            }
                            3 -> SettingsActionCard(
                                icon = Icons.Rounded.VolumeDown,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = "USB DAC Volume Mode",
                                subtitle = "${usbVolumeMode.title} \u2022 ${usbVolumeMode.subtitle}",
                                onClick = { showUsbVolumeModeDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.force_software_volume"),
                            )
                            4 -> SettingsActionCard(
                                icon = Icons.Rounded.VolumeUp,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.set_loud_title),
                                subtitle = loudnessSubtitle,
                                onClick = { showLoudnessDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.loudness_normalization"),
                            )
                            5 -> SettingsActionCard(
                                icon = Icons.Rounded.GraphicEq,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_equalizer),
                                subtitle = if (misc.isBitPerfectEnabled && eq.enabled) {
                                    stringResource(R.string.set_eq_on_preset, eq.presetName)
                                } else if (eq.enabled) {
                                    stringResource(R.string.set_eq_on_band, eq.presetName)
                                } else {
                                    "Shape your sound across 15 frequencies"
                                },
                                onClick = { showEqSheet = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.equalizer"),
                            )
                            6 -> SettingsToggleCard(
                                icon = Icons.Rounded.SurroundSound,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.set_sys_fx_title),
                                subtitle = if (misc.systemEffectsMode) {
                                    stringResource(R.string.set_sys_fx_on)
                                } else {
                                    stringResource(R.string.set_sys_fx_off)
                                },
                                checked = misc.systemEffectsMode,
                                onCheckedChange = viewModel::setSystemEffectsMode,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.system_audio_effects"),
                            )
                            7 -> SettingsToggleCard(
                                icon = Icons.Rounded.Waves,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_studio_clarity),
                                subtitle = if (misc.isStudioMasterClarityEnabled) {
                                    stringResource(R.string.settings_studio_clarity_on)
                                } else {
                                    stringResource(R.string.settings_studio_clarity_off)
                                },
                                checked = misc.isStudioMasterClarityEnabled,
                                onCheckedChange = viewModel::setStudioMasterClarity,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.studio_clarity"),
                            )
                            8 -> SettingsActionCard(
                                icon = Icons.Rounded.Headphones,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.autoeq_title),
                                subtitle = com.lastwave.app.ui.settings.autoeq.autoEqSummary(),
                                onClick = { showAutoEq = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.autoeq"),
                            )
                            9 -> SettingsToggleCard(
                                icon = Icons.Rounded.LinearScale,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = "Show Auto EQ in volume panel",
                                subtitle = "Show AutoEQ and Parametric EQ shortcut in Now Playing audio controls sheet",
                                checked = misc.showAutoEqInVolumePanel,
                                onCheckedChange = viewModel::setShowAutoEqInVolumePanel,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.show_autoeq_in_volume_panel"),
                            )
                            10 -> SettingsActionCard(
                                icon = Icons.Rounded.Tune,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = "DSD Output Mode",
                                subtitle = "${misc.dsdOutputMode.title} \u2022 ${if (misc.dsdOutputMode == com.lastwave.app.data.local.DsdOutputMode.NATIVE) "Direct bit-perfect stream to USB DACs" else "Decimate to 32-bit Float PCM"}",
                                onClick = { showDsdOutputModeDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.dsd_output_mode"),
                            )
                        }
                    }
                }
            }
                    }

                    SettingsTab.APPEARANCE -> {
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_appearance))
                    SettingsGroup(rowCount = 11) { index, position ->
                        when (index) {
                            0 -> ThemeModeSelectorCard(
                                currentThemeMode = theme?.themeMode ?: ThemeMode.SYSTEM,
                                onSelectThemeMode = viewModel::setThemeMode,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.theme_mode"),
                            )
                            1 -> AppIconSelectorCard(
                                currentIcon = theme?.appIcon ?: AppIcon.DEFAULT,
                                onSelectAppIcon = viewModel::setAppIcon,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.app_icon"),
                            )
                            2 -> SettingsToggleCard(
                                icon = Icons.Rounded.AutoAwesome,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_lastwave_theme),
                                subtitle = stringResource(R.string.settings_lastwave_theme_sub),
                                checked = theme?.isLastWaveTheme ?: false,
                                onCheckedChange = viewModel::setLastWaveTheme,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lastwave_theme"),
                            )
                            3 -> SettingsToggleCard(
                                icon = Icons.Rounded.Contrast,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_amoled),
                                subtitle = stringResource(R.string.settings_amoled_sub),
                                checked = theme?.amoled ?: false,
                                enabled = theme?.themeMode != ThemeMode.LIGHT,
                                onCheckedChange = viewModel::setAmoled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.amoled"),
                            )
                            4 -> SettingsToggleCard(
                                icon = Icons.Rounded.Palette,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_dynamic_color),
                                subtitle = stringResource(R.string.settings_dynamic_color_sub),
                                checked = theme?.mode == AccentMode.DYNAMIC && !(theme?.isLastWaveTheme ?: false),
                                onCheckedChange = { enabled ->
                                    if (enabled && (theme?.isLastWaveTheme == true)) {
                                        viewModel.setLastWaveTheme(false)
                                    }
                                    viewModel.setAccentMode(if (enabled) AccentMode.DYNAMIC else AccentMode.MANUAL)
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.dynamic_color"),
                            )
                            5 -> SettingsToggleCard(
                                icon = Icons.Rounded.BubbleChart,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_liquid_glass),
                                subtitle = stringResource(R.string.settings_liquid_glass_sub),
                                checked = theme?.liquidGlass ?: false,
                                onCheckedChange = viewModel::setLiquidGlass,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.liquid_glass"),
                            )
                            6 -> SettingsToggleCard(
                                icon = Icons.Rounded.Apps,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_md3_nav_bar),
                                subtitle = stringResource(R.string.settings_md3_nav_bar_sub),
                                checked = theme?.md3NavBar ?: false,
                                onCheckedChange = viewModel::setMd3NavBar,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.md3_nav_bar"),
                            )
                            7 -> SettingsToggleCard(
                                icon = Icons.Rounded.VisibilityOff,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_hide_nav_tabs),
                                subtitle = stringResource(R.string.settings_hide_nav_tabs_sub),
                                checked = theme?.hideNavTabs ?: false,
                                onCheckedChange = viewModel::setHideNavTabs,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.hide_nav_tabs"),
                            )
                            8 -> SettingsToggleCard(
                                icon = Icons.Rounded.TextFields,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_app_font),
                                subtitle = stringResource(R.string.settings_app_font_sub),
                                checked = misc.useCustomFont,
                                onCheckedChange = viewModel::setUseCustomFont,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.app_font"),
                            )
                            9 -> SettingsToggleCard(
                                icon = Icons.Rounded.FormatBold,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_bold_font),
                                subtitle = stringResource(R.string.settings_bold_font_sub),
                                checked = misc.useBoldFont,
                                onCheckedChange = viewModel::setUseBoldFont,
                                position = position,
                            )
                            10 -> SettingsToggleCard(
                                icon = Icons.Rounded.Vibration,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_ui_haptics),
                                subtitle = stringResource(R.string.settings_ui_haptics_sub),
                                checked = theme?.uiHaptics ?: true,
                                onCheckedChange = viewModel::setUiHaptics,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.ui_haptics"),
                            )
                        }
                    }
                }
            }

                        item {
                Column {
                    SectionLabel(stringResource(R.string.settings_section_accent))
                    Spacer(Modifier.height(10.dp))
                    Card(
                        shape = CardOuterShape,
                        colors = CardDefaults.cardColors(
                            containerColor = if (highlightedSettingId == "appearance.accent_preset") MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainer
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .settingHighlightGlow(
                                isHighlighted = (highlightedSettingId == "appearance.accent_preset"),
                                shape = CardOuterShape,
                            ),
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            AccentPresetGrid(
                                currentMode = theme?.mode ?: AccentMode.MANUAL,
                                selectedHex = theme?.accentColorHex,
                                onPickPreset = { hex ->
                                    if (theme?.isLastWaveTheme == true) {
                                        viewModel.setLastWaveTheme(false)
                                    }
                                    viewModel.setManualAccent(Color(android.graphics.Color.parseColor(hex)))
                                },
                                onPickMono = {
                                    if (theme?.isLastWaveTheme == true) {
                                        viewModel.setLastWaveTheme(false)
                                    }
                                    viewModel.setAccentMode(AccentMode.MONOCHROME)
                                },
                                onPickCustom = viewModel::openColorWheel,
                            )
                        }
                    }
                }
            }

                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsGroup(rowCount = 2) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.Lyrics,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_lyrics_settings),
                                subtitle = stringResource(R.string.settings_lyrics_settings_sub),
                                onClick = { activeTab = SettingsTab.LYRICS },
                                position = position,
                            )
                            else -> SettingsActionCard(
                                icon = Icons.Rounded.PlayCircle,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_now_playing_title),
                                subtitle = stringResource(R.string.settings_now_playing_player_sub),
                                onClick = { activeTab = SettingsTab.NOW_PLAYING },
                                position = position,
                            )
                        }
                    }
                }
            }

                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_experimental))
                    SettingsGroup(rowCount = 3) { index, position ->
                        when (index) {
                            0 -> SettingsToggleCard(
                                icon = Icons.Rounded.VerticalAlignBottom,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_collapsing_nav_bar),
                                subtitle = stringResource(R.string.settings_collapsing_nav_bar_sub),
                                checked = misc.collapsingNavBar,
                                onCheckedChange = viewModel::setCollapsingNavBar,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.collapsing_nav_bar"),
                            )
                            1 -> SettingsToggleCard(
                                icon = Icons.Rounded.MoreVert,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_legacy_track_menu),
                                subtitle = stringResource(R.string.settings_legacy_track_menu_sub),
                                checked = misc.useLegacyTrackMenu,
                                onCheckedChange = viewModel::setLegacyTrackMenu,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.legacy_track_menu"),
                            )
                            else -> SettingsToggleCard(
                                icon = Icons.Rounded.FilterTiltShift,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = "Song menu blur",
                                subtitle = "Blur background behind song options sheet",
                                checked = misc.useMenuBlur,
                                onCheckedChange = viewModel::setMenuBlur,
                                position = position,
                            )
                        }
                    }
                }
            }
                    }

                    SettingsTab.LYRICS -> {
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Lyrics & Sync")
                    SettingsGroup(rowCount = 6) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.Lyrics,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_lyrics_provider),
                                subtitle = "${misc.lyricsProvider.title} \u2022 ${misc.lyricsProvider.subtitle}",
                                onClick = { showLyricsProviderDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lyrics_provider"),
                            )
                            1 -> SettingsActionCard(
                                icon = Icons.Rounded.AutoAwesome,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = "Lyrics style",
                                subtitle = misc.lyricsStyle.displayName,
                                onClick = { showLyricsStyleDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lyrics_animation"),
                            )
                            2 -> SettingsToggleCard(
                                icon = Icons.Rounded.Subtitles,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = "Word-by-word lyrics",
                                subtitle = if (misc.wordByWordLyrics) {
                                    "Real-time syllable sync & karaoke highlight"
                                } else {
                                    "Line-by-line synced lyrics"
                                },
                                checked = misc.wordByWordLyrics,
                                onCheckedChange = viewModel::setWordByWordLyrics,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.word_by_word_lyrics"),
                            )
                            3 -> SettingsToggleCard(
                                icon = Icons.Rounded.FormatListBulleted,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = "Center-aligned lyrics",
                                subtitle = if (misc.lyricsCentered) "Centered on screen" else "Aligned by singer side",
                                checked = misc.lyricsCentered,
                                onCheckedChange = viewModel::setLyricsCentered,
                                position = position,
                            )
                            4 -> SettingsActionCard(
                                icon = Icons.Rounded.Timer,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.set_lyrics_offset_title),
                                subtitle = if (misc.lyricsOffsetMs == 0L) {
                                    stringResource(R.string.set_offset_off)
                                } else {
                                    stringResource(
                                        R.string.set_offset_value,
                                        if (misc.lyricsOffsetMs > 0) "+" else "",
                                        misc.lyricsOffsetMs,
                                    )
                                },
                                onClick = { showLyricsOffsetDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lyrics_offset"),
                            )
                            else -> SettingsActionCard(
                                icon = Icons.Rounded.Translate,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.set_translation_language_title),
                                subtitle = if (misc.translationLanguage.isBlank()) {
                                    stringResource(R.string.set_translation_language_follows)
                                } else {
                                    translationLanguageName(misc.translationLanguage, Locale.getDefault())
                                },
                                onClick = { showTranslationLanguageDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.translation_language"),
                            )
                        }
                    }
                }
            }
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Display & Offline")
                    SettingsGroup(rowCount = 5) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.FormatSize,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.set_lyrics_size_title),
                                subtitle = stringResource(
                                    R.string.set_size_value,
                                    (misc.lyricsFontScale * 100).roundToInt(),
                                    when {
                                        misc.lyricsFontScale < 0.85f -> stringResource(R.string.set_size_small)
                                        misc.lyricsFontScale in 0.85f..1.15f -> stringResource(R.string.set_size_standard)
                                        misc.lyricsFontScale in 1.16f..1.35f -> stringResource(R.string.set_size_large)
                                        else -> stringResource(R.string.set_size_xlarge)
                                    },
                                ),
                                onClick = { showLyricsSizeDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lyrics_size"),
                            )
                            1 -> SettingsActionCard(
                                icon = Icons.Rounded.VisibilityOff,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.set_lyrics_autohide_title),
                                subtitle = if (misc.lyricsButtonsAutoHideSeconds == 0) {
                                    stringResource(R.string.set_lyrics_autohide_never)
                                } else {
                                    stringResource(
                                        R.string.set_lyrics_autohide_value,
                                        misc.lyricsButtonsAutoHideSeconds,
                                    )
                                },
                                onClick = { showLyricsAutoHideDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lyrics_autohide"),
                            )
                            2 -> SettingsToggleCard(
                                icon = Icons.Rounded.Animation,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_lyrics_rotating_background),
                                subtitle = if (misc.lyricsRotatingBackgroundEnabled) {
                                    stringResource(R.string.settings_lyrics_rotating_background_on)
                                } else {
                                    stringResource(R.string.settings_lyrics_rotating_background_off)
                                },
                                checked = misc.lyricsRotatingBackgroundEnabled,
                                onCheckedChange = viewModel::setLyricsRotatingBackgroundEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lyrics_rotating_background"),
                            )
                            3 -> SettingsToggleCard(
                                icon = Icons.Rounded.StayCurrentPortrait,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_keep_lyrics_screen_awake),
                                subtitle = stringResource(R.string.settings_keep_lyrics_screen_awake_desc),
                                checked = misc.keepLyricsScreenAwake,
                                onCheckedChange = viewModel::setKeepLyricsScreenAwake,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.keep_lyrics_screen_awake"),
                            )
                            else -> SettingsToggleCard(
                                icon = Icons.Rounded.Downloading,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_download_lyrics),
                                subtitle = if (misc.downloadLyrics) {
                                    "Save .lrc companion files & embed lyrics in downloads"
                                } else {
                                    "Do not fetch or save lyrics when downloading"
                                },
                                checked = misc.downloadLyrics,
                                onCheckedChange = viewModel::setDownloadLyrics,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.download_lyrics"),
                            )
                        }
                    }
                }
            }
                    }

                    SettingsTab.NOW_PLAYING -> {
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Background & Colors")
                    SettingsGroup(rowCount = 4) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.Palette,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = "Now Playing Background",
                                subtitle = "${misc.nowPlayingBackgroundStyle.title} \u2022 ${misc.nowPlayingBackgroundStyle.subtitle}",
                                onClick = { showNowPlayingBackgroundDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.rotating_background"),
                            )
                            1 -> SettingsActionCard(
                                icon = Icons.Rounded.ColorLens,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = "Monet Dynamic Color",
                                subtitle = when (misc.nowPlayingMonetMode) {
                                    com.lastwave.app.data.local.NowPlayingMonetMode.CUSTOM ->
                                        "${misc.nowPlayingMonetMode.title} (${misc.nowPlayingMonetColorHex})"
                                    else -> misc.nowPlayingMonetMode.title
                                },
                                onClick = { showNowPlayingMonetDialog = true },
                                position = position,
                            )
                            2 -> SettingsToggleCard(
                                icon = Icons.Rounded.ColorLens,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_dynamic_now_playing),
                                subtitle = stringResource(R.string.settings_dynamic_now_playing_sub),
                                checked = misc.dynamicNowPlayingEnabled,
                                onCheckedChange = viewModel::setDynamicNowPlaying,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.dynamic_now_playing"),
                            )
                            else -> SettingsToggleCard(
                                icon = Icons.Rounded.Waves,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_fluid_beat_sync),
                                subtitle = if (misc.fluidBeatSyncEnabled) {
                                    stringResource(R.string.settings_fluid_beat_sync_on)
                                } else {
                                    stringResource(R.string.settings_fluid_beat_sync_off)
                                },
                                checked = misc.fluidBeatSyncEnabled,
                                onCheckedChange = viewModel::setFluidBeatSyncEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.fluid_beat_sync"),
                            )
                        }
                    }
                }
            }
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Controls & Layout")
                    SettingsGroup(rowCount = 2) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.Waves,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_seekbar_style),
                                subtitle = when (misc.seekbarStyle) {
                                    SeekbarStyle.DEFAULT -> stringResource(R.string.settings_seekbar_style_default)
                                    SeekbarStyle.WAVY -> stringResource(R.string.settings_seekbar_style_wavy)
                                    SeekbarStyle.WAVEFORM -> stringResource(R.string.settings_seekbar_style_waveform)
                                },
                                onClick = { showSeekbarStyleDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.wavy_seekbar"),
                            )
                            else -> SettingsToggleCard(
                                icon = Icons.Rounded.PlayCircle,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = "Button Now playing",
                                subtitle = if (misc.buttonNowPlayingEnabled) {
                                    "Floating button mode active • Card hidden"
                                } else {
                                    "Classic bottom now playing card"
                                },
                                checked = misc.buttonNowPlayingEnabled,
                                onCheckedChange = viewModel::setButtonNowPlayingEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.button_now_playing"),
                            )
                        }
                    }
                }
            }
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_canvas_enabled))
                    val canvasRowCount = if (misc.canvasEnabled) 4 else 2
                    SettingsGroup(rowCount = canvasRowCount) { index, position ->
                        when (index) {
                            0 -> SettingsToggleCard(
                                icon = Icons.Rounded.SmartDisplay,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_canvas_enabled),
                                subtitle = stringResource(R.string.settings_canvas_enabled_sub),
                                checked = misc.canvasEnabled,
                                onCheckedChange = viewModel::setCanvasEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.canvas_enabled"),
                            )
                            1 -> SettingsToggleCard(
                                icon = Icons.Rounded.Visibility,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_canvas_full_bleed),
                                subtitle = stringResource(R.string.settings_canvas_full_bleed_sub),
                                checked = misc.canvasFullBleed,
                                onCheckedChange = viewModel::setCanvasFullBleed,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.canvas_full_bleed"),
                            )
                            2 -> SettingsToggleCard(
                                icon = Icons.Rounded.AutoAwesome,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_canvas_gradient_blur),
                                subtitle = stringResource(R.string.settings_canvas_gradient_blur_sub),
                                checked = misc.canvasGradientBlurEnabled,
                                onCheckedChange = viewModel::setCanvasGradientBlurEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.canvas_gradient_blur"),
                            )
                            3 -> SettingsToggleCard(
                                icon = Icons.Rounded.CloudDownload,
                                iconContainer = MaterialTheme.colorScheme.surfaceVariant,
                                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                                title = stringResource(R.string.settings_canvas_cellular),
                                subtitle = stringResource(R.string.settings_canvas_cellular_sub),
                                checked = misc.canvasOverCellular,
                                onCheckedChange = viewModel::setCanvasOverCellular,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.canvas_cellular"),
                            )
                        }
                    }
                }
            }
                    }

                    SettingsTab.YOUTUBE -> {
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_youtube))
                    val ytConnected = ytConnection.isConnected
                    val syncSubtitle = when (val sync = ytSyncState) {
                        is com.lastwave.app.data.ytmusic.YtSyncState.Running ->
                            "Syncing ${sync.current}/${sync.total} \u2022 ${sync.label}"
                        is com.lastwave.app.data.ytmusic.YtSyncState.Completed ->
                            "Playlists mirror to your account \u2022 synced ${relativeTime(sync.atMillis)}"
                        is com.lastwave.app.data.ytmusic.YtSyncState.Failed ->
                            "Last pass failed \u2014 will retry automatically"
                        else ->
                            if (!ytConnected) "Connect an account first"
                            else if (ytSyncEnabled) "Selected playlists mirror to your account, 24/7" + lastSyncSuffix(ytLastSyncAt)
                            else "Keep your YT Music library in sync with LastWave"
                    }
                    // Display name of the active channel: the picked entry when
                    // the channel list was loaded, otherwise the stored name.
                    val currentChannelName = ytChannels.firstOrNull {
                        it.channelId == ytConnection.onBehalfOfUser &&
                            it.authUserIndex == ytConnection.authUserIndex &&
                            it.pageId == ytConnection.pageId
                    }?.accountName ?: ytConnection.accountName
                    val ytRowCount = if (ytConnected) 7 else 3
                    SettingsGroup(rowCount = ytRowCount) { index, position ->
                        if (!ytConnected) {
                            when (index) {
                                0 -> SettingsActionCard(
                                    icon = Icons.Rounded.CloudSync,
                                    iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    title = stringResource(R.string.settings_connect_yt),
                                    subtitle = stringResource(R.string.settings_connect_yt_sub),
                                    onClick = onOpenYouTubeLogin,
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.account"),
                                )
                                1 -> SettingsActionCard(
                                    icon = Icons.Rounded.Key,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = stringResource(R.string.settings_cookie_login),
                                    subtitle = stringResource(R.string.settings_cookie_login_sub),
                                    onClick = { showCookieLoginDialog = true },
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.cookie_login"),
                                )
                                2 -> SettingsToggleCard(
                                    icon = Icons.Rounded.CloudSync,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = stringResource(R.string.settings_yt_sync),
                                    subtitle = syncSubtitle,
                                    checked = false,
                                    onCheckedChange = viewModel::setYtSyncEnabled,
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.sync"),
                                )
                            }
                        } else {
                            when (index) {
                                0 -> YouTubeAccountRow(
                                    accountName = ytConnection.accountName,
                                    channelHandle = ytConnection.channelHandle,
                                    onDisconnect = { showYtDisconnectConfirm = true },
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.account"),
                                )
                                1 -> SettingsToggleCard(
                                    icon = Icons.Rounded.CloudSync,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = stringResource(R.string.settings_yt_sync),
                                    subtitle = syncSubtitle,
                                    checked = ytSyncEnabled,
                                    onCheckedChange = viewModel::setYtSyncEnabled,
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.sync"),
                                )
                                2 -> SettingsActionCard(
                                    icon = Icons.Rounded.SwitchAccount,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = stringResource(R.string.set_yt_channel_row),
                                    subtitle = currentChannelName.ifBlank { stringResource(R.string.set_channel_default) },
                                    onClick = {
                                        viewModel.loadYtChannels()
                                        showYtChannelSheet = true
                                    },
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.channel"),
                                )
                            3 -> if (ytConnected) {
                                val selectedCount = syncedPlaylistIds?.size ?: allPlaylists.size
                                val syncCountText = if (syncedPlaylistIds == null || selectedCount == allPlaylists.size) {
                                    stringResource(R.string.set_sync_all, allPlaylists.size)
                                } else {
                                    stringResource(R.string.set_sync_partial, selectedCount, allPlaylists.size)
                                }
                                SettingsActionCard(
                                    icon = Icons.Rounded.FormatListBulleted,
                                    iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    title = stringResource(R.string.settings_select_playlists),
                                    subtitle = syncCountText,
                                    onClick = { showSyncPlaylistsSheet = true },
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.select_playlists"),
                                )
                            } else {
                                SettingsActionCard(
                                    icon = Icons.Rounded.QueueMusic,
                                    iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    title = stringResource(R.string.set_import_yt),
                                    subtitle = stringResource(R.string.set_import_yt_sub),
                                    onClick = onOpenYouTubeImport,
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.import"),
                                )
                            }
                            4 -> if (ytConnected) {
                                val shownCount = ytAccountPlaylists.count { it.id !in hiddenYtLibraryPlaylistIds }
                                val visibilitySubtitle = if (shownCount == ytAccountPlaylists.size) {
                                    stringResource(R.string.set_yt_shown_all, ytAccountPlaylists.size)
                                } else {
                                    stringResource(R.string.set_yt_shown_partial, shownCount, ytAccountPlaylists.size)
                                }
                                SettingsActionCard(
                                    icon = Icons.Rounded.Visibility,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = stringResource(R.string.settings_yt_shown),
                                    subtitle = visibilitySubtitle,
                                    onClick = { showYtLibraryVisibilitySheet = true },
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.shown_playlists"),
                                )
                            }
                            5 -> SettingsActionCard(
                                icon = Icons.Rounded.QueueMusic,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_make_local),
                                subtitle = stringResource(R.string.settings_make_local_sub),
                                onClick = onOpenYouTubeImport,
                                position = position,
                                isHighlighted = (highlightedSettingId == "youtube.import"),
                            )
                            6 -> if (ytConnected) {
                                SettingsToggleCard(
                                    icon = Icons.Rounded.History,
                                    iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    title = stringResource(R.string.settings_yt_history),
                                    subtitle = if (ytHistorySyncEnabled) {
                                        stringResource(R.string.set_yt_hist_on)
                                    } else {
                                        stringResource(R.string.set_yt_hist_off)
                                    },
                                    checked = ytHistorySyncEnabled,
                                    onCheckedChange = viewModel::setYtHistorySyncEnabled,
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.history"),
                                )
                            }
                        }
                    }
                }
            }
        }

        }

                    SettingsTab.WEAR_OS -> {
                        wearOsSettingsItems(
                            connectedWatches = connectedWatches,
                            watchLastSyncTimestamp = watchLastSyncTimestamp,
                            watchSyncedCount = watchSyncedPlaylistIds.size,
                            watchStorageCap = watchStorageCap,
                            onRefreshWatches = { viewModel.refreshWatches() },
                            onSelectWatch = { selectedWatchForDiagnostics = it },
                            onOpenPlaylists = {
                                viewModel.loadAvailableWatchPlaylists()
                                showWatchPlaylistsDialog = true
                            },
                            onOpenStorageCap = { showWatchStorageCapDialog = true },
                            onSyncNow = { viewModel.syncWatchNow() },
                        )
                    }

                    SettingsTab.SPOTIFY -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel("Spotify")
                                val spotifyCanvasEnabled by viewModel.spotifyCanvasEnabled.collectAsStateWithLifecycle()
                                val spotifyPreferCanvas by viewModel.spotifyPreferCanvas.collectAsStateWithLifecycle()
                                SettingsGroup(rowCount = if (spotifyConnected) 5 else 3) { index, position ->
                                    when (index) {
                                        0 -> if (spotifyConnected) {
                                            SpotifyAccountRow(
                                                onDisconnect = { showSpotifyDisconnectConfirm = true },
                                                onClick = onOpenSpotifyLogin,
                                                position = position,
                                                isHighlighted = (highlightedSettingId == "spotify.account"),
                                            )
                                        } else {
                                            SettingsActionCard(
                                                icon = QualityGlyphs.Spotify,
                                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                title = "Connect Spotify Account",
                                                subtitle = "Sign in to enable official Spotify Canvas video loops & library sync",
                                                onClick = onOpenSpotifyLogin,
                                                position = position,
                                                isHighlighted = (highlightedSettingId == "spotify.account"),
                                            )
                                        }
                                        1 -> SettingsActionCard(
                                            icon = Icons.Rounded.QueueMusic,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = "Your Spotify Playlists",
                                            subtitle = "Import your Spotify playlists and Liked Songs into this app's library",
                                            onClick = onOpenExternalImport,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "spotify.import"),
                                        )
                                        2 -> SettingsToggleCard(
                                            icon = Icons.Rounded.VideoLibrary,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = "Spotify Canvas (Looping background videos)",
                                            subtitle = "Fetch and play Spotify's looping visual videos in background",
                                            checked = spotifyCanvasEnabled,
                                            onCheckedChange = viewModel::setSpotifyCanvasEnabled,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "spotify.canvas"),
                                        )
                                        3 -> SettingsToggleCard(
                                            icon = Icons.Rounded.Star,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = "Prefer Spotify Canvas",
                                            subtitle = "Ask Spotify first, before Apple Music, Tidal and community artwork",
                                            checked = spotifyPreferCanvas,
                                            onCheckedChange = viewModel::setSpotifyPreferCanvas,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "spotify.prefer_canvas"),
                                        )
                                        4 -> SettingsToggleCard(
                                            icon = Icons.Rounded.CloudSync,
                                            iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            title = stringResource(R.string.settings_spotify_live_playlists_title),
                                            subtitle = stringResource(R.string.settings_spotify_live_playlists_sub),
                                            checked = misc.spotifyPlaylistsSyncEnabled,
                                            onCheckedChange = viewModel::setSpotifyPlaylistsSyncEnabled,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "spotify.live_playlists"),
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(stringResource(R.string.settings_section_recommendations))
                                SettingsGroup(rowCount = 1) { _, position ->
                                    SettingsActionCard(
                                        icon = Icons.Rounded.AutoAwesome,
                                        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        title = stringResource(R.string.settings_recommendations_title),
                                        subtitle = if (spotifyConnected) {
                                            "${stringResource(misc.recommendationSource.titleRes)} • ${stringResource(misc.recommendationSource.subtitleRes)}"
                                        } else {
                                            stringResource(R.string.settings_recommendations_sub_disconnected)
                                        },
                                        onClick = { showRecommendationSourceDialog = true },
                                        position = position,
                                        isHighlighted = (highlightedSettingId == "spotify.recommendations"),
                                    )
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel("Session Token")
                                SettingsGroup(rowCount = 1) { _, position ->
                                    SettingsActionCard(
                                        icon = Icons.Rounded.Key,
                                        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        title = "Import sp_dc token",
                                        subtitle = "Paste a session cookie from your browser instead of signing in here",
                                        onClick = onOpenSpotifyTokenImport,
                                        position = position,
                                        isHighlighted = (highlightedSettingId == "spotify.token"),
                                    )
                                }
                            }
                        }
                    }

                    SettingsTab.SCROBBLERS -> {
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel(stringResource(R.string.set_cat_scrobblers))
                    ScrobblerIntegrationCard(
                        service = ExtraService.LISTENBRAINZ,
                        account = listenBrainzAccount,
                        connection = scrobblerConnections[ExtraService.LISTENBRAINZ] ?: ScrobblerConnectionState(),
                        isHighlighted = highlightedSettingId == "listenbrainz.connect",
                        onConnect = { _, token, server -> viewModel.connectListenBrainz(token, server) },
                        onDisconnect = { viewModel.disconnectScrobbler(ExtraService.LISTENBRAINZ) },
                        onOpenTokenPage = {
                            runCatching {
                                androidx.browser.customtabs.CustomTabsIntent.Builder().build()
                                    .launchUrl(context, android.net.Uri.parse("https://listenbrainz.org/settings/"))
                            }.onFailure {
                                viewModel.showToast(context.getString(R.string.set_scrobbler_browser_error))
                            }
                        },
                    )
                    ScrobblerIntegrationCard(
                        service = ExtraService.LIBREFM,
                        account = libreFmAccount,
                        connection = scrobblerConnections[ExtraService.LIBREFM] ?: ScrobblerConnectionState(),
                        isHighlighted = highlightedSettingId == "librefm.connect",
                        onConnect = viewModel::connectLibreFm,
                        onDisconnect = { viewModel.disconnectScrobbler(ExtraService.LIBREFM) },
                    )
                    LastFmIntegrationCard(
                        isConnected = isLastFmConnected,
                        username = session.username,
                        avatarUrl = avatarUrl,
                        connecting = lastFmConnecting,
                        awaitingApproval = lastFmAuthUrl != null,
                        hasApiKey = hasApiKey,
                        isHighlighted = (highlightedSettingId in listOf("lastfm.connect", "lastfm.api_credentials")),
                        onConnect = { viewModel.beginLastFmConnect() },
                        onCancel = viewModel::cancelLastFmConnect,
                        onDisconnect = viewModel::disconnectLastFm,
                        onSaveKeys = viewModel::saveApiCredentials,
                        onRemoveKey = viewModel::clearApiKey,
                        onOpenCreateKeyPage = {
                            runCatching {
                                androidx.browser.customtabs.CustomTabsIntent.Builder().build()
                                    .launchUrl(context, android.net.Uri.parse(LAST_FM_CREATE_KEY_URL))
                            }.onFailure {
                                viewModel.showToast(context.getString(R.string.toast_no_browser_open_lfm))
                            }
                        },
                    )
                    SettingsToggleCard(
                        icon = Icons.Rounded.Public,
                        iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        title = stringResource(R.string.set_discord_title),
                        subtitle = if (discordPresenceEnabled) {
                            stringResource(R.string.set_discord_on)
                        } else {
                            stringResource(R.string.set_discord_off)
                        },
                        checked = discordPresenceEnabled,
                        onCheckedChange = viewModel::setDiscordPresenceEnabled,
                        isHighlighted = (highlightedSettingId == "discord.presence"),
                    )
                }
            }
                    }



                    SettingsTab.LIBRARY -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel("Home & Organization")
                                SettingsGroup(rowCount = 2) { index, position ->
                                    when (index) {
                                        0 -> SettingsActionCard(
                                            icon = Icons.Rounded.Dashboard,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.settings_home_sections),
                                            subtitle = run {
                                                val total = com.lastwave.app.ui.settings.ALL_DEFAULT_UNIVERSAL_SECTIONS.size
                                                val hiddenCount = (misc.hiddenHomeSections + misc.ytMusicHiddenSections.map { "yt:$it" }).size
                                                val visible = (total - hiddenCount).coerceAtLeast(0)
                                                stringResource(R.string.home_sections_visible, visible, total)
                                            },
                                            onClick = onOpenHomeSections,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "library.home_sections"),
                                        )
                                        else -> SettingsActionCard(
                                            icon = Icons.Rounded.Block,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = stringResource(R.string.settings_excluded_songs),
                                            subtitle = stringResource(R.string.set_excl_count, state.recommendationExclusionCount),
                                            onClick = onOpenExcludedSongs,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "library.excluded_songs"),
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(stringResource(R.string.settings_section_content))
                                SettingsGroup(rowCount = 1) { _, position ->
                                    SettingsToggleCard(
                                        icon = Icons.Rounded.Mic,
                                        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        title = stringResource(R.string.settings_podcasts),
                                        subtitle = if (misc.podcastsEnabled) {
                                            stringResource(R.string.settings_podcasts_sub_on)
                                        } else {
                                            stringResource(R.string.settings_podcasts_sub_off)
                                        },
                                        checked = misc.podcastsEnabled,
                                        onCheckedChange = viewModel::setPodcastsEnabled,
                                        position = position,
                                        isHighlighted = (highlightedSettingId == "library.podcasts"),
                                    )
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(stringResource(R.string.settings_section_imports))
                                SettingsGroup(rowCount = 3) { index, position ->
                                    when (index) {
                                        0 -> SettingsActionCard(
                                            icon = Icons.Rounded.QueueMusic,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.set_import_yt),
                                            subtitle = stringResource(R.string.set_import_yt_sub),
                                            onClick = onOpenYouTubeImport,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "library.import_yt"),
                                        )
                                        1 -> SettingsActionCard(
                                            icon = Icons.Rounded.QueueMusic,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = stringResource(R.string.set_import_spotify),
                                            subtitle = stringResource(R.string.set_import_spotify_sub),
                                            onClick = onOpenExternalImport,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "library.import_external"),
                                        )
                                        else -> SettingsActionCard(
                                            icon = Icons.Rounded.FileDownload,
                                            iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            title = stringResource(R.string.settings_import_file),
                                            subtitle = stringResource(R.string.settings_import_file_sub),
                                            onClick = {
                                                runCatching {
                                                    csvPickerLauncher.launch(arrayOf("text/*", "text/csv", "application/csv", "audio/x-mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl", "*/*"))
                                                }.onFailure { viewModel.showToast(context.getString(R.string.toast_no_picker)) }
                                            },
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "library.import_file"),
                                            progress = matchProgress,
                                        )
                                    }
                                }
                            }
                        }



                    }

                    SettingsTab.DATA_BACKUP -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(stringResource(R.string.settings_section_storage))
                                SettingsGroup(rowCount = 1) { _, position ->
                                    SettingsActionCard(
                                        icon = Icons.Rounded.FolderOpen,
                                        iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        title = stringResource(R.string.settings_storage_title),
                                        subtitle = stringResource(R.string.settings_storage_sub),
                                        onClick = onOpenStorage,
                                        position = position,
                                    )
                                }
                            }
                        }

                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_backup))
                    SettingsGroup(rowCount = 2) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.Backup,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_backup),
                                subtitle = stringResource(R.string.settings_backup_sub),
                                onClick = {
                                    runCatching { backupLauncher.launch("lastwave-backup-${System.currentTimeMillis()}.json") }
                                        .onFailure { viewModel.showToast(context.getString(R.string.toast_no_picker)) }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "backup.create"),
                            )
                            1 -> SettingsActionCard(
                                icon = Icons.Rounded.CloudDownload,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_restore),
                                subtitle = stringResource(R.string.settings_restore_sub),
                                onClick = {
                                    runCatching { restoreLauncher.launch(arrayOf("*/*")) }
                                        .onFailure { viewModel.showToast(context.getString(R.string.toast_no_picker)) }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "backup.restore"),
                            )
                        }
                    }
                }
            }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(stringResource(R.string.settings_section_data))
                                SettingsGroup(rowCount = 1) { index, position ->
                                    when (index) {
                                        0 -> SettingsActionCard(
                                            icon = Icons.Rounded.Delete,
                                            iconContainer = MaterialTheme.colorScheme.errorContainer,
                                            iconTint = MaterialTheme.colorScheme.onErrorContainer,
                                            title = stringResource(R.string.settings_clear_all),
                                            subtitle = stringResource(R.string.settings_clear_all_sub),
                                            danger = true,
                                            onClick = viewModel::requestClearAllData,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "backup.clear_all"),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingsTab.ABOUT -> {
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_language))
                    SettingsGroup(rowCount = 1) { _, position ->
                        SettingsActionCard(
                            icon = Icons.Rounded.Language,
                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                            title = stringResource(R.string.settings_language_title),
                            subtitle = currentLanguage.nativeDisplayName(),
                            onClick = { showLanguageDialog = true },
                            position = position,
                            isHighlighted = (highlightedSettingId == "about.language"),
                        )
                    }
                }
            }

                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_about))
                    SettingsGroup(rowCount = 4) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.AutoMirrored.Rounded.Send,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_updates_support),
                                subtitle = stringResource(R.string.set_tg_sub),
                                onClick = {
                                    if (!openTelegramChannel(context, "clashprojects")) {
                                        viewModel.showToast(context.getString(R.string.toast_no_browser_tg))
                                    }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "about.telegram_support"),
                            )
                            1 -> SettingsActionCard(
                                icon = Icons.Rounded.Group,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.set_discord_support),
                                subtitle = stringResource(R.string.set_discord_support_sub),
                                onClick = {
                                    val discordIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://discord.gg/TMCEPSUNk2"))
                                    if (!startActivitySafely(context, discordIntent)) {
                                        viewModel.showToast(context.getString(R.string.toast_no_browser))
                                    }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "about.discord_support"),
                            )
                            2 -> SettingsActionCard(
                                icon = Icons.Rounded.AutoAwesome,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_more_from_us),
                                subtitle = stringResource(R.string.set_more_apps_sub),
                                onClick = {
                                    if (!openTelegramChannel(context, "MaterialYouApp")) {
                                        viewModel.showToast(context.getString(R.string.toast_no_browser_tg))
                                    }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "about.more_apps"),
                            )
                            3 -> SettingsActionCard(
                                icon = Icons.Rounded.Code,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_diagnostics),
                                subtitle = stringResource(R.string.settings_diagnostics_sub),
                                onClick = { viewModel.exportDiagnostics() },
                                position = position,
                                isHighlighted = (highlightedSettingId == "about.diagnostics"),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))

                    // Prominent Update Available Banner Card (if newer version detected)
                    if (updateInfo.isUpdateAvailable) {
                        Surface(
                            shape = CardOuterShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shadowElevation = 3.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CardOuterShape)
                                .clickable { viewModel.openUpdate(context) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudDownload,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Update Available!",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        text = "Version ${updateInfo.latestVersion} is ready to install",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                ) {
                                    Text(
                                        text = "Update",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    AboutCard(
                        versionName = appVersionName(context),
                        appIcon = theme?.appIcon ?: AppIcon.DEFAULT,
                    )

                    Spacer(Modifier.height(10.dp))

                    SettingsGroup(rowCount = 3) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.CloudDownload,
                                iconContainer = if (updateInfo.isUpdateAvailable) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = if (updateInfo.isUpdateAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                                title = if (updateInfo.isUpdateAvailable) "Update Ready (${updateInfo.latestVersion})" else "Check for Updates",
                                subtitle = when {
                                    updateInfo.isChecking -> "Checking GitHub releases..."
                                    updateInfo.isUpdateAvailable -> {
                                        val fileName = updateInfo.downloadFileName
                                        if (!fileName.isNullOrBlank()) "Tap to download $fileName" else "Tap to download new version"
                                    }
                                    !updateInfo.message.isNullOrBlank() -> updateInfo.message.orEmpty()
                                    else -> "Current version: ${appVersionName(context)}"
                                },
                                onClick = {
                                    if (updateInfo.isUpdateAvailable) {
                                        viewModel.openUpdate(context)
                                    } else {
                                        viewModel.checkForUpdates()
                                    }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "about.check_updates"),
                            )
                            1 -> SettingsActionCard(
                                icon = Icons.Rounded.Code,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_source_code),
                                subtitle = "github.com/Clash-Projects/LastWave-native",
                                onClick = {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Clash-Projects/LastWave-native"))
                                    if (!startActivitySafely(context, intent)) {
                                        viewModel.showToast(context.getString(R.string.toast_no_browser_plain))
                                    }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "about.source_code"),
                            )
                            else -> SettingsActionCard(
                                icon = Icons.Rounded.Download,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_desktop_app),
                                subtitle = "github.com/Clash-Projects/LastWave-Desktop",
                                onClick = {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Clash-Projects/LastWave-Desktop"))
                                    if (!startActivitySafely(context, intent)) {
                                        viewModel.showToast(context.getString(R.string.toast_no_browser_plain))
                                    }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "about.desktop_app"),
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    SectionLabel("More from us")
                    Spacer(Modifier.height(8.dp))
                    MoreFromUsCard(
                        onOpenUrl = { url ->
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            if (!startActivitySafely(context, intent)) {
                                viewModel.showToast(context.getString(R.string.toast_no_browser_plain))
                            }
                        }
                    )
                }
            }
                    }
                }
            }
        }
        }
        }
    }
    }

    // -- Custom color wheel dialog (par 8.4) --
    if (state.showColorWheel) {
        ColorWheelSheet(onDismiss = viewModel::dismissColorWheel, onApply = viewModel::applyCustomColor)
    }

    // -- Clear-all-data confirm --
    if (state.showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::dismissClearAllConfirm,
            title = { Text(stringResource(R.string.dialog_clear_all_title)) },
            text = { Text(stringResource(R.string.dialog_clear_all_text)) },
            confirmButton = { TextButton(onClick = { viewModel.confirmClearAllData(onLoggedOut) }) { Text(stringResource(R.string.dialog_clear_all_confirm)) } },
            dismissButton = { TextButton(onClick = viewModel::dismissClearAllConfirm) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    // -- YouTube Music disconnect confirm --
    if (showYtDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showYtDisconnectConfirm = false },
            title = { Text(stringResource(R.string.dialog_disconnect_yt_title)) },
            text = { Text(stringResource(R.string.dialog_disconnect_yt_text)) },
            confirmButton = {
                TextButton(onClick = {
                    showYtDisconnectConfirm = false
                    viewModel.disconnectYouTube()
                }) { Text(stringResource(R.string.common_disconnect)) }
            },
            dismissButton = {
                TextButton(onClick = { showYtDisconnectConfirm = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    if (showRecommendationSourceDialog) {
        RecommendationSourceDialog(
            current = if (spotifyConnected) misc.recommendationSource else RecommendationSource.YOUTUBE_MUSIC,
            spotifyConnected = spotifyConnected,
            onSelect = {
                viewModel.setRecommendationSource(it)
                showRecommendationSourceDialog = false
            },
            onDismiss = { showRecommendationSourceDialog = false },
        )
    }

    // -- Spotify disconnect confirm --
    if (showSpotifyDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showSpotifyDisconnectConfirm = false },
            title = { Text("Disconnect Spotify?") },
            text = { Text("This will remove your Spotify session and log you out. Spotify Canvas loops and synced playlists will be disabled until you reconnect.") },
            confirmButton = {
                TextButton(onClick = {
                    showSpotifyDisconnectConfirm = false
                    viewModel.disconnectSpotify()
                    runCatching {
                        val cm = android.webkit.CookieManager.getInstance()
                        for (domain in listOf("https://spotify.com", "https://accounts.spotify.com", "https://open.spotify.com")) {
                            val cookies = cm.getCookie(domain) ?: continue
                            for (cookie in cookies.split(";")) {
                                val name = cookie.substringBefore("=").trim()
                                if (name.isNotEmpty()) {
                                    cm.setCookie(domain, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/")
                                }
                            }
                        }
                        cm.flush()
                    }
                }) { Text(stringResource(R.string.common_disconnect)) }
            },
            dismissButton = {
                TextButton(onClick = { showSpotifyDisconnectConfirm = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    if (showCookieLoginDialog) {
        CookieLoginDialog(
            onDismiss = { showCookieLoginDialog = false },
            onConnect = { cookies ->
                viewModel.connectWithCookies(cookies) { success, _ ->
                    if (success) showCookieLoginDialog = false
                }
            },
        )
    }

    // -- Restore confirm --
    if (state.showRestoreConfirm) {        val isPlaylistMirror = state.pendingRestoreKind == PendingRestoreKind.PLAYLIST_MIRROR
        AlertDialog(
            onDismissRequest = viewModel::dismissRestoreConfirm,
            title = { Text(if (isPlaylistMirror) "Sync playlist JSON?" else "Restore backup?") },
            text = {
                Text(
                    if (isPlaylistMirror) {
                        "This will merge ${state.pendingRestorePlaylistCount ?: 0} playlist(s) from the local JSON file and reconnect automatic syncing."
                    } else {
                        "This will replace your current data with ${state.pendingRestorePlaylistCount ?: 0} playlist(s) and all settings from the backup file."
                    },
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.confirmRestore(onBack) }) { Text(if (isPlaylistMirror) stringResource(R.string.common_sync) else stringResource(R.string.common_restore)) } },
            dismissButton = { TextButton(onClick = viewModel::dismissRestoreConfirm) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    // -- App language picker (Settings -> Language) styled like reference screenshot --
    if (showLanguageDialog) {
        var selectedLanguage by remember(currentLanguage) { mutableStateOf(currentLanguage) }
        androidx.compose.ui.window.Dialog(onDismissRequest = { showLanguageDialog = false }) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Rounded.Language,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.settings_language_dialog_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(18.dp))

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp),
                        ) {
                            items(AppLanguage.SELECTABLE) { language ->
                                val isSelected = language == selectedLanguage
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                            else Color.Transparent
                                        )
                                        .clickable { selectedLanguage = language }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (language == AppLanguage.SYSTEM) {
                                        Icon(
                                            Icons.Rounded.Android,
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                                   else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    } else {
                                        val flag = when (language) {
                                            AppLanguage.ENGLISH -> "🇺🇸"
                                            AppLanguage.TURKISH -> "🇹🇷"
                                            AppLanguage.CHINESE_SIMPLIFIED -> "🇨🇳"
                                            AppLanguage.RUSSIAN -> "🇷🇺"
                                            AppLanguage.PORTUGUESE_BRAZIL -> "🇧🇷"
                                            AppLanguage.SPANISH -> "🇪🇸"
                                            AppLanguage.INDONESIAN -> "🇮🇩"
                                            AppLanguage.HINDI -> "🇮🇳"
                                            AppLanguage.GERMAN -> "🇩🇪"
                                            AppLanguage.FRENCH -> "🇫🇷"
                                            AppLanguage.ITALIAN -> "🇮🇹"
                                            AppLanguage.JAPANESE -> "🇯🇵"
                                            AppLanguage.KOREAN -> "🇰🇷"
                                            AppLanguage.ARABIC -> "🇸🇦"
                                            AppLanguage.VIETNAMESE -> "🇻🇳"
                                            else -> "🌐"
                                        }
                                        Text(
                                            flag,
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Text(
                                        language.nativeDisplayName(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface
                                               else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { selectedLanguage = language },
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { showLanguageDialog = false },
                            shape = CircleShape,
                        ) {
                            Text(
                                stringResource(R.string.common_cancel),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                viewModel.setAppLanguage(selectedLanguage)
                                showLanguageDialog = false
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                        ) {
                            Text(
                                stringResource(android.R.string.ok),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }

    // -- Enable Scrobbling password dialog --
    if (state.showSessionKeyDialog) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = viewModel::dismissSessionKeyDialog,
            title = { Text(stringResource(R.string.set_scrobble_title)) },
            text = {
                Column {
                    Text(
                        "Last.fm only allows scrobbling through a signed session, and the only way to get one without a browser is with your password. It's sent once, directly to Last.fm over HTTPS, and never stored.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(16.dp))
                    androidx.compose.material3.OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.set_scrobble_pass)) },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        isError = state.sessionKeyError != null,
                        supportingText = state.sessionKeyError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.submitPassword(password) },
                    enabled = !state.sessionKeyLoading,
                ) {
                    if (state.sessionKeyLoading) {
                        com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator(size = 18.dp)
                    } else {
                        Text(stringResource(R.string.set_scrobble_enable))
                    }
                }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissSessionKeyDialog) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    if (showAutoEq) {
        com.lastwave.app.ui.settings.autoeq.AutoEqDialog(
            onDismiss = { showAutoEq = false },
            onOpenGraphicEq = {
                showAutoEq = false
                showEqSheet = true
            },
        )
    }

    if (showJamSheet) {
        LastWaveJamSheet(
            viewModel = jamViewModel,
            onDismiss = { showJamSheet = false },
        )
    }

    // -- Experimental 15-band equalizer --
    if (showEqSheet) {
        EqualizerSheet(
            eq = eq,
            onDismiss = { showEqSheet = false },
            onSetEnabled = viewModel::setEqualizerEnabled,
            onPickPreset = viewModel::applyEqPreset,
            onBandPreview = viewModel::previewEqBandGain,
            onBandChange = viewModel::setEqBandGain,
            onOpenAutoEq = {
                showEqSheet = false
                showAutoEq = true
            },
            onSavePreset = viewModel::saveEqPreset,
            onRenamePreset = viewModel::renameEqPreset,
            onDeletePreset = viewModel::deleteEqPreset,
        )
    }



    if (showLyricsStyleDialog) {
        com.lastwave.app.ui.player.LyricsStyleDialog(
            currentStyle = misc.lyricsStyle,
            onSelectStyle = {
                viewModel.setLyricsStyle(it)
                showLyricsStyleDialog = false
            },
            onDismiss = { showLyricsStyleDialog = false },
        )
    }

    if (showNowPlayingBackgroundDialog) {
        NowPlayingBackgroundDialog(
            current = misc.nowPlayingBackgroundStyle,
            onSelect = {
                viewModel.setNowPlayingBackgroundStyle(it)
                showNowPlayingBackgroundDialog = false
            },
            onDismiss = { showNowPlayingBackgroundDialog = false },
        )
    }

    if (showNowPlayingMonetDialog) {
        NowPlayingMonetDialog(
            currentMode = misc.nowPlayingMonetMode,
            currentHex = misc.nowPlayingMonetColorHex,
            onSelectMode = {
                viewModel.setNowPlayingMonetMode(it)
            },
            onSelectCustomHex = {
                viewModel.setNowPlayingMonetColorHex(it)
            },
            onDismiss = { showNowPlayingMonetDialog = false },
        )
    }

    // -- Seekbar visual style selector (Default, Wavy, Waveform) --
    if (showSeekbarStyleDialog) {
        SeekbarStyleDialog(
            current = misc.seekbarStyle,
            onSelect = {
                viewModel.setSeekbarStyle(it)
                showSeekbarStyleDialog = false
            },
            onDismiss = { showSeekbarStyleDialog = false },
        )
    }

    // -- Lyrics provider picker: preferred source first, automatic
    // fallback to the rest when it returns nothing --
    if (showLyricsProviderDialog) {
        LyricsProviderDialog(
            current = misc.lyricsProvider,
            onSelect = {
                viewModel.setLyricsProvider(it)
                showLyricsProviderDialog = false
            },
            onDismiss = { showLyricsProviderDialog = false },
        )
    }

    // -- Lyrics sync offset stepper: shifts highlight/focus only --
    if (showLyricsOffsetDialog) {
        LyricsOffsetDialog(
            currentMs = misc.lyricsOffsetMs,
            onSelect = { viewModel.setLyricsOffsetMs(it) },
            onDismiss = { showLyricsOffsetDialog = false },
        )
    }

    // -- Lyrics text size dialog: scales font size with live preview --
    if (showLyricsSizeDialog) {
        LyricsSizeDialog(
            currentScale = misc.lyricsFontScale,
            onSelect = { viewModel.setLyricsFontScale(it) },
            onDismiss = { showLyricsSizeDialog = false },
        )
    }

    // -- Floating lyrics buttons: idle time before they fade out --
    if (showLyricsAutoHideDialog) {
        LyricsAutoHideDialog(
            currentSeconds = misc.lyricsButtonsAutoHideSeconds,
            onSelect = {
                viewModel.setLyricsButtonsAutoHideSeconds(it)
                showLyricsAutoHideDialog = false
            },
            onDismiss = { showLyricsAutoHideDialog = false },
        )
    }

    // -- Language the lyrics translate button turns songs into --
    if (showTranslationLanguageDialog) {
        TranslationLanguageDialog(
            current = misc.translationLanguage,
            onSelect = {
                viewModel.setTranslationLanguage(it)
                showTranslationLanguageDialog = false
            },
            onDismiss = { showTranslationLanguageDialog = false },
        )
    }

    if (showUsbBuffer && showUsbBufferDialog) {
        UsbBufferDurationDialog(
            bufferMs = usbBufferDurationMs,
            onSave = {
                viewModel.setUsbBufferDuration(it)
                showUsbBufferDialog = false
            },
            onDismiss = { showUsbBufferDialog = false },
        )
    }

    if (showLoudnessDialog) {
        LoudnessModeDialog(
            current = loudness.mode,
            onSelect = {
                viewModel.setLoudnessMode(it)
                showLoudnessDialog = false
            },
            onDismiss = { showLoudnessDialog = false },
        )
    }

    if (showDsdOutputModeDialog) {
        DsdOutputModeDialog(
            current = misc.dsdOutputMode,
            onSelect = {
                viewModel.setDsdOutputMode(it)
                showDsdOutputModeDialog = false
            },
            onDismiss = { showDsdOutputModeDialog = false },
        )
    }

    if (showUsbVolumeModeDialog) {
        UsbVolumeModeDialog(
            current = usbVolumeMode,
            onSelect = {
                viewModel.setUsbVolumeMode(it)
                showUsbVolumeModeDialog = false
            },
            onDismiss = { showUsbVolumeModeDialog = false },
        )
    }

    // -- Selective Playlist Sync sheet --
    if (showSyncPlaylistsSheet) {
        SyncPlaylistsSheet(
            playlists = allPlaylists,
            syncedIds = syncedPlaylistIds,
            onToggleSync = viewModel::togglePlaylistSync,
            onSelectAll = viewModel::selectAllPlaylistsForSync,
            onDismiss = { showSyncPlaylistsSheet = false },
        )
    }

    if (showYtLibraryVisibilitySheet) {
        YouTubeLibraryVisibilitySheet(
            playlists = ytAccountPlaylists,
            hiddenIds = hiddenYtLibraryPlaylistIds,
            onSetVisible = viewModel::setYtLibraryPlaylistVisible,
            onSetAllVisible = viewModel::setAllYtLibraryPlaylistsVisible,
            onDismiss = { showYtLibraryVisibilitySheet = false },
        )
    }

    if (showYtChannelSheet) {
        YouTubeChannelSheet(
            channels = ytChannels,
            isLoading = ytChannelsLoading,
            selectedChannelId = ytConnection.onBehalfOfUser,
            selectedAuthUser = ytConnection.authUserIndex,
            selectedPageId = ytConnection.pageId,
            onReload = viewModel::loadYtChannels,
            onSelect = {
                viewModel.selectYtChannel(it)
                showYtChannelSheet = false
            },
            onDismiss = { showYtChannelSheet = false },
        )
    }

    selectedWatchForDiagnostics?.let { watchNode ->
        WatchDiagnosticsDialog(
            node = watchNode,
            onPing = { viewModel.pingWatch(watchNode.id) },
            onSync = { viewModel.syncWatchNow() },
            onDismiss = { selectedWatchForDiagnostics = null },
        )
    }

    if (showWatchPlaylistsDialog) {
        WatchPlaylistsPickerDialog(
            available = availableWatchPlaylists,
            syncedIds = watchSyncedPlaylistIds,
            onToggle = { viewModel.toggleWatchPlaylistSynced(it) },
            onSave = { selectedIds ->
                viewModel.setAllWatchPlaylistsSynced(selectedIds)
                showWatchPlaylistsDialog = false
            },
            onDismiss = { showWatchPlaylistsDialog = false },
        )
    }

    if (showWatchStorageCapDialog) {
        WatchStorageCapDialog(
            currentCapBytes = watchStorageCap,
            onSelectCap = { newCap ->
                viewModel.setWatchStorageCap(newCap)
                showWatchStorageCapDialog = false
            },
            onDismiss = { showWatchStorageCapDialog = false },
        )
    }

    if (showQualityDialog) {
        val tiers = listOfNotNull(
            Triple(
                CELLULAR_QUALITY_AUTO,
                "Auto",
                "Adapts to your connection • Up to your Wi-Fi quality" to "AUTO",
            ).takeIf { editingCellularQuality },
            Triple(28, "Dolby Atmos", "Spatial Immersive Audio • Master Audio" to "ATMOS"),
            Triple(27, "Hi-Res Lossless", "Up to 24-bit / 192 kHz • Lossless FLAC" to "HI-RES"),
            Triple(6, "CD Lossless", "16-bit / 44.1 kHz • Lossless FLAC" to "CD"),
            Triple(5, "Standard Quality", "Up to 320 kbps • MP3 / AAC" to "320 kbps"),
            Triple(-1, "YouTube Music", "128-256 kbps • YouTube Music AAC / Opus stream" to "YOUTUBE"),
            Triple(4, "Data Saver", "Low-bitrate audio to reduce mobile data use" to "DATA SAVER"),
        )
        val selectedQuality = if (editingCellularQuality) misc.cellularStreamingQuality else misc.wifiStreamingQuality
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

        ModalBottomSheet(
            onDismissRequest = { showQualityDialog = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 8.dp)
                        .size(width = 36.dp, height = 4.dp),
                ) {}
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .adaptiveContentWidth(maxWidth = 640.dp)
                    .align(Alignment.CenterHorizontally)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp + safeDrawingBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.HighQuality,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            if (editingCellularQuality) "Cellular streaming quality" else "Wi-Fi streaming quality",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Choose the preferred quality for this connection",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    "YouTube Music plays strictly as-is (never upgrades). Dolby Atmos plays only when selected — otherwise it never plays. Atmos falls back to Hi-Res → CD → 320 kbps → YouTube. Hi-Res steps down to lower lossless tiers, then YouTube last.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tiers.forEach { (qualityId, title, meta) ->
                        val (subtitle, badge) = meta
                        val isSelected = selectedQuality == qualityId
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                                if (editingCellularQuality) {
                                    viewModel.setCellularStreamingQuality(qualityId)
                                } else {
                                    viewModel.setWifiStreamingQuality(qualityId)
                                }
                                showQualityDialog = false
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                            shadowElevation = if (isSelected) 3.dp else 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                        ) {
                                            Text(
                                                badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = stringResource(R.string.set_selected_cd),
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHiResStartDialog) {
        AlertDialog(
            onDismissRequest = { showHiResStartDialog = false },
            title = { Text("Playback start") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    com.lastwave.app.data.local.HiResStart.entries.forEach { mode ->
                        SettingsRadioOption(
                            label = mode.title,
                            subtitle = mode.subtitle,
                            selected = misc.hiResStart == mode,
                            onClick = {
                                viewModel.setHiResStart(mode)
                                showHiResStartDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHiResStartDialog = false }) { Text(stringResource(R.string.common_done)) }
            },
        )
    }

    if (showDownloadQualityDialog) {
        val downloadTiers = listOf(
            Triple(DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME, stringResource(R.string.settings_download_quality_select), "Choose a quality before each download" to "SELECT"),
            Triple(28, "Dolby Atmos", "Spatial Immersive Audio • Master Audio" to "ATMOS"),
            Triple(27, "Hi-Res Audio (Max)", "Up to 24-bit / 192 kHz • Studio Master FLAC" to "24-BIT / 192k"),
            Triple(7, "Hi-Res Audio", "24-bit / 96 kHz • Studio FLAC" to "24-BIT / 96k"),
            Triple(6, "CD Lossless", "16-bit / 44.1 kHz • Bit-Exact CD FLAC" to "16-BIT / 44.1k"),
            Triple(5, "Standard Quality", "320 kbps • High-Bitrate MP3 / AAC" to "320 kbps"),
            Triple(4, "Data Saver", "96 kbps • High Efficiency AAC" to "96 kbps"),
            Triple(-1, "YouTube Music", "128-256 kbps • YouTube Music AAC / Opus stream" to "YOUTUBE"),
        )
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

        ModalBottomSheet(
            onDismissRequest = { showDownloadQualityDialog = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 8.dp)
                        .size(width = 36.dp, height = 4.dp),
                ) {}
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .adaptiveContentWidth(maxWidth = 640.dp)
                    .align(Alignment.CenterHorizontally)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp + safeDrawingBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            "Download Quality",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Select offline audio resolution & bit depth",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    "YouTube Music downloads strictly as-is (never upgrades). Dolby Atmos downloads only when selected — otherwise it never downloads. Atmos falls back to Hi-Res → CD → 320 kbps → YouTube. Hi-Res steps down to lower tiers, then YouTube last.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    downloadTiers.forEach { (qualityId, title, meta) ->
                        val (subtitle, badge) = meta
                        val isSelected = misc.downloadQuality == qualityId
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                                viewModel.setDownloadQuality(qualityId)
                                showDownloadQualityDialog = false
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (isSelected) androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                            shadowElevation = if (isSelected) 3.dp else 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                        ) {
                                            Text(
                                                badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = stringResource(R.string.set_selected_cd),
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showYouTubeImportSheet) {
        YouTubeImportSheet(
            onDismiss = { showYouTubeImportSheet = false },
            innerTube = viewModel.innerTube,
            importManager = viewModel.playlistImportManager,
            onImportSuccess = { saved ->
                viewModel.showToast(context.getString(R.string.toast_imported, saved.title, saved.tracks.size))
            },
        )
    }

    state.toastMessage?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(3000)
            viewModel.dismissToast()
        }
        Box(
            Modifier
                .fillMaxSize()
                .safeHorizontalContentPadding()
                .padding(
                    bottom = 24.dp +
                        LocalMiniPlayerScrollClearance.current +
                        safeDrawingBottomPadding(),
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(shape = ExpressivePillShape, color = MaterialTheme.colorScheme.inverseSurface, tonalElevation = 6.dp) {
                Text(msg, color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
        }
    }

    if (activeSettingDetail != null) {
        val detail = activeSettingDetail!!
        val emphasized = detail.checked != false
        Dialog(
            onDismissRequest = { activeSettingDetail = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                // Scrim background (unblurred content on top)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { activeSettingDetail = null },
                        ),
                )
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .widthIn(max = 420.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (emphasized) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(
                                        imageVector = if (detail.checked == true) Icons.Rounded.Check else Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (emphasized) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                            ) {
                                Text(
                                    text = detail.value ?: if (detail.checked == true) "Enabled" else "Disabled",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = detail.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = detail.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 22.sp,
                        )
                        Spacer(Modifier.height(20.dp))
                        FilledTonalButton(
                            onClick = { activeSettingDetail = null },
                            modifier = Modifier.align(Alignment.End),
                            shape = CircleShape,
                        ) {
                            Text("Close", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WearWatchNodeCard(
    node: Node,
    lastSyncTime: Long?,
    position: GroupPosition,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interactionSource)
    val shape = groupShape(position)

    Card(
        onClick = onClick,
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                icon = Icons.Filled.Watch,
                container = MaterialTheme.colorScheme.primaryContainer,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    node.displayName.ifBlank { "Wear OS Watch" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val syncStr = if (lastSyncTime != null && lastSyncTime > 0) {
                    val diffSec = (System.currentTimeMillis() - lastSyncTime) / 1000
                    if (diffSec < 60) "Synced just now" else "Synced ${diffSec / 60}m ago"
                } else "Connected"
                Text(
                    syncStr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun WatchDiagnosticsDialog(
    node: Node,
    onPing: () -> Unit,
    onSync: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(node.displayName.ifBlank { "Wear OS watch" }) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    if (node.isNearby) "Connected directly" else "Connected via cloud",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = onPing,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Ping")
                    }
                    Button(
                        onClick = onSync,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Sync now")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun WatchPlaylistsPickerDialog(
    available: List<com.lastwave.core.sync.WearPlaylistItem>,
    syncedIds: Set<String>,
    onToggle: (String) -> Unit,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedIds by remember(syncedIds) { mutableStateOf(syncedIds.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Synced playlists") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "Choose which playlists appear on your watch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                if (available.isEmpty()) {
                    Text(
                        "No playlists available yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    available.forEach { item ->
                        val checked = selectedIds.contains(item.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedIds = if (checked) {
                                        selectedIds - item.id
                                    } else {
                                        selectedIds + item.id
                                    }
                                }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedIds = if (isChecked) {
                                        selectedIds + item.id
                                    } else {
                                        selectedIds - item.id
                                    }
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                Text(
                                    item.subtitle.ifBlank { item.source },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(selectedIds) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun WatchStorageCapDialog(
    currentCapBytes: Long,
    onSelectCap: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(
        com.lastwave.core.sync.WearCachePreferences.CAP_250_MB to "250 MB",
        com.lastwave.core.sync.WearCachePreferences.CAP_500_MB to "500 MB",
        com.lastwave.core.sync.WearCachePreferences.CAP_1_GB to "1 GB",
        com.lastwave.core.sync.WearCachePreferences.CAP_2_GB to "2 GB",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Watch cache limit") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "Maximum storage for cached audio on your watch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                options.forEach { (cap, label) ->
                    val selected = currentCapBytes == cap
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectCap(cap) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = { onSelectCap(cap) })
                        Spacer(Modifier.width(8.dp))
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

private fun androidx.compose.foundation.lazy.LazyListScope.wearOsSettingsItems(
    connectedWatches: List<Node>,
    watchLastSyncTimestamp: Long?,
    watchSyncedCount: Int,
    watchStorageCap: Long,
    onRefreshWatches: () -> Unit,
    onSelectWatch: (Node) -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenStorageCap: () -> Unit,
    onSyncNow: () -> Unit,
) {
    item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Watch")
            if (connectedWatches.isEmpty()) {
                Card(
                    shape = groupShape(GroupPosition.SINGLE),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Filled.Watch,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(26.dp),
                            )
                            Column {
                                Text(
                                    "No watch connected",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "Pair a Wear OS watch to sync playback and playlists",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = onRefreshWatches,
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text("Refresh")
                        }
                    }
                }
            } else {
                SettingsGroup(rowCount = connectedWatches.size) { index, position ->
                    val node = connectedWatches[index]
                    WearWatchNodeCard(
                        node = node,
                        lastSyncTime = watchLastSyncTimestamp ?: 0L,
                        position = position,
                        onClick = { onSelectWatch(node) },
                    )
                }
            }
        }
    }

    item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("Sync")
            val capLabel = when (watchStorageCap) {
                com.lastwave.core.sync.WearCachePreferences.CAP_250_MB -> "250 MB"
                com.lastwave.core.sync.WearCachePreferences.CAP_500_MB -> "500 MB"
                com.lastwave.core.sync.WearCachePreferences.CAP_1_GB -> "1 GB"
                com.lastwave.core.sync.WearCachePreferences.CAP_2_GB -> "2 GB"
                else -> "${watchStorageCap / 1_000_000L} MB"
            }
            SettingsGroup(rowCount = 3) { index, position ->
                when (index) {
                    0 -> SettingsActionCard(
                        icon = Icons.Rounded.QueueMusic,
                        iconContainer = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                        title = "Synced playlists",
                        subtitle = "$watchSyncedCount selected",
                        onClick = onOpenPlaylists,
                        position = position,
                    )
                    1 -> SettingsActionCard(
                        icon = Icons.Rounded.CloudDownload,
                        iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        title = "Cache limit",
                        subtitle = capLabel,
                        onClick = onOpenStorageCap,
                        position = position,
                    )
                    2 -> SettingsActionCard(
                        icon = Icons.Filled.Sync,
                        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                        title = "Sync now",
                        subtitle = "Push current playback and playlists to watch",
                        onClick = onSyncNow,
                        position = position,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0C0C0E, widthDp = 412, heightDp = 820)
@Composable
internal fun WearOsSettingsScreenPreview() {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFFF6B6B),
            onPrimary = Color(0xFF280505),
            primaryContainer = Color(0xFF4D1A1A),
            onPrimaryContainer = Color(0xFFFFDAD6),
            secondary = Color(0xFFE6B8B8),
            secondaryContainer = Color(0xFF332121),
            onSecondaryContainer = Color(0xFFF5DEDE),
            tertiary = Color(0xFFFFB4A2),
            tertiaryContainer = Color(0xFF3D241E),
            onTertiaryContainer = Color(0xFFFFDAD3),
            background = Color(0xFF0C0C0E),
            surface = Color(0xFF0C0C0E),
            surfaceContainer = Color(0xFF161619),
            surfaceContainerHigh = Color(0xFF1C1C20),
            onSurface = Color(0xFFF3F4F6),
            onSurfaceVariant = Color(0xFFA6ACB6),
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0C0C0E),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Wear OS",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    wearOsSettingsItems(
                        connectedWatches = emptyList(),
                        watchLastSyncTimestamp = null,
                        watchSyncedCount = 4,
                        watchStorageCap = com.lastwave.core.sync.WearCachePreferences.CAP_500_MB,
                        onRefreshWatches = {},
                        onSelectWatch = {},
                        onOpenPlaylists = {},
                        onOpenStorageCap = {},
                        onSyncNow = {},
                    )
                }
            }
        }
    }
}
