package com.lastwave.app.ui.settings

import com.lastwave.app.ui.common.LocalPredictiveBackProgressSink
import com.lastwave.app.ui.common.LocalPredictiveBackCommitSink
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.DisposableEffect
import com.lastwave.app.SettingsFileActivity
import androidx.compose.material.icons.rounded.Share
import com.lastwave.app.ui.common.elasticEdges
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.Abc
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.ShortText
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import com.lastwave.app.ui.skin.SkinLocked
import com.lastwave.app.ui.skin.skinSettingsRows
import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.material3.HorizontalDivider
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.data.local.SeekbarStyle

import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.common.PredictiveBackScreen
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Vibration
import com.lastwave.app.data.local.CELLULAR_QUALITY_AUTO
import com.lastwave.app.data.local.DOWNLOAD_QUALITY_MATCH_PLAYING
import com.lastwave.app.data.local.DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME
import com.lastwave.app.data.local.musicHapticsConfig
import com.lastwave.app.playback.haptics.MusicHapticsConfig
import com.lastwave.app.playback.haptics.MusicHapticsEngineMode
import com.lastwave.app.playback.haptics.MusicHapticsIntensity
import com.lastwave.app.playback.haptics.MusicHapticsMode
import com.lastwave.app.ui.player.QualityGlyphs
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Computer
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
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
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Waves
import com.lastwave.app.data.local.LyricsProvider
import com.lastwave.app.data.local.RecommendationSource
import com.lastwave.app.ui.player.LyricsOffsetDialog
import com.lastwave.app.ui.player.LyricsSizeDialog
import androidx.compose.material.icons.rounded.FormatSize
import kotlin.math.roundToInt
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.SpeakerPhone
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.SpeakerPhone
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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Hub
import com.lastwave.app.ui.sdui.SduiSlot
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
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
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.common.ExpressiveSegmentedGroup
import com.lastwave.app.ui.common.ExpressiveSegmentedOptionRow
import com.lastwave.app.ui.common.GlassHeaderLayout
import com.lastwave.app.ui.common.groupPositionFor
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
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
    ROOT(
        titleRes = R.string.settings,
        subtitleRes = R.string.settings,
        title = "Settings",
        subtitle = "",
        icon = Icons.Rounded.Tune,
    ),
    AUDIO(
        titleRes = R.string.set_cat_audio,
        subtitleRes = R.string.set_cat_audio_sub,
        title = "Audio",
        subtitle = "Streaming quality, Audio engine, Output & Loudness",
        icon = Icons.Rounded.GraphicEq,
    ),
    APPEARANCE(
        titleRes = R.string.set_cat_appear,
        subtitleRes = R.string.set_cat_appear_sub,
        title = "Appearance",
        subtitle = "Themes, Colors, Artwork, Lyrics",
        icon = Icons.Rounded.Palette,
    ),
    ACCENT(
        titleRes = R.string.settings_section_accent,
        subtitleRes = R.string.settings_section_accent,
        title = "Accent color",
        subtitle = "Presets and custom color controls",
        icon = Icons.Rounded.Colorize,
    ),
    CONNECTORS(
        titleRes = R.string.settings_connectors,
        subtitleRes = R.string.settings_connectors_sub,
        title = "Connectors",
        subtitle = "YouTube Music, Spotify & Scrobblers",
        icon = Icons.Rounded.Hub,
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
        icon = SettingsServiceGlyphs.Scrobblers,
    ),
    INTEGRATIONS(
        titleRes = R.string.settings_integrations,
        subtitleRes = R.string.settings_integrations_sub,
        title = "Integrations",
        subtitle = "Discord Rich Presence & Wear OS",
        icon = Icons.Rounded.Devices,
    ),
    LIBRARY(
        titleRes = R.string.set_cat_lib,
        subtitleRes = R.string.set_cat_lib_sub,
        title = "Library",
        subtitle = "Home layout, Playlist imports, Downloads, Exclusions",
        icon = Icons.Rounded.LibraryMusic,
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
        icon = Icons.Rounded.FormatQuote,
    ),
    NOW_PLAYING(
        titleRes = R.string.settings_now_playing_title,
        subtitleRes = R.string.settings_now_playing_player_sub,
        title = "Now Playing",
        subtitle = "Background, Monet colors, seekbar and canvas",
        icon = Icons.Rounded.PlayCircle,
    ),
}

internal val connectorSettingsTabs = listOf(SettingsTab.YOUTUBE, SettingsTab.SPOTIFY, SettingsTab.SCROBBLERS)

private enum class ScrobblerSettingsPage(val title: String, val service: ExtraService?) {
    LIBREFM("Libre.fm", ExtraService.LIBREFM),
    LISTENBRAINZ("ListenBrainz", ExtraService.LISTENBRAINZ),
    LASTFM("Last.fm", null),
    TRANSFER("Transfer", null),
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
    onOpenMarketplace: () -> Unit = {},
    onOpenHomeSections: () -> Unit = {},
    onOpenExcludedSongs: () -> Unit = {},
    onOpenYouTubeImport: () -> Unit = {},
    onOpenYouTubeLogin: () -> Unit = {},
    onOpenExternalImport: () -> Unit = {},
    onOpenSpotifyLogin: () -> Unit = {},
    onOpenSpotifyTokenImport: () -> Unit = {},
    onOpenJam: () -> Unit = {},
    onOpenCompanion: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    jamViewModel: LastWaveJamViewModel = hiltViewModel(),
) {
    val textContext = LocalContext.current

    val session by viewModel.session.collectAsStateWithLifecycle()
    val jamUiState by jamViewModel.uiState.collectAsStateWithLifecycle()
    val avatarUrl by viewModel.avatarUrl.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val savedAccentPresets by viewModel.savedAccentPresets.collectAsStateWithLifecycle()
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
    val bitPerfectDriver by viewModel.bitPerfectDriver.collectAsStateWithLifecycle()
    val showUsbBuffer = misc.isBitPerfectEnabled &&
        bitPerfectDriver == com.lastwave.app.playback.usb.UsbBitPerfectDriver.USB_DEVFS &&
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N
    val usbBufferDurationMs by viewModel.usbBufferDurationMs.collectAsStateWithLifecycle()
    val internalDirectEnabled by viewModel.internalDirectEnabled.collectAsStateWithLifecycle()
    val qualcommDirectEnabled by viewModel.qualcommDirectEnabled.collectAsStateWithLifecycle()
    val usbVolumeMode by viewModel.usbVolumeMode.collectAsStateWithLifecycle()
    val internalDirectAvailability by viewModel.internalDirectAvailability.collectAsStateWithLifecycle()
    val loudness by viewModel.loudness.collectAsStateWithLifecycle()
    val updateInfo by viewModel.updateInfo.collectAsStateWithLifecycle()
    val discordPresenceEnabled by viewModel.discordPresenceEnabled.collectAsStateWithLifecycle()
    val discordShowWhenPaused by viewModel.discordShowWhenPaused.collectAsStateWithLifecycle()
    val isLastFmConnected by viewModel.isLastFmConnected.collectAsStateWithLifecycle()
    val listenBrainzAccount by viewModel.listenBrainzAccount.collectAsStateWithLifecycle()
    val libreFmAccount by viewModel.libreFmAccount.collectAsStateWithLifecycle()
    val scrobblerConnections by viewModel.scrobblerConnections.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val lastFmKeyRejected by viewModel.lastFmKeyRejected.collectAsStateWithLifecycle()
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
    val lastFmStatsReady = session.username.isNotBlank() &&
        !session.username.equals("Guest User", ignoreCase = true) &&
        session.apiKey.isNotBlank()
    val activeStatsProvider = com.lastwave.app.ui.home.resolveStatsSource(
        preferredId = misc.statsProvider,
        lastFmConnected = lastFmStatsReady,
        listenBrainzConnected = listenBrainzAccount.connected,
        libreFmConnected = libreFmAccount.connected,
    )
    var showQualityDialog by remember { mutableStateOf(false) }
    var editingCellularQuality by remember { mutableStateOf(false) }
    var showDownloadQualityDialog by remember { mutableStateOf(false) }
    var showAutoSaveQualityDialog by remember { mutableStateOf(false) }
    var showHiResStartDialog by remember { mutableStateOf(false) }
    var showSeekbarStyleDialog by remember { mutableStateOf(false) }
    var showNowPlayingDesignDialog by remember { mutableStateOf(false) }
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
    var showBitPerfectDriverDialog by remember { mutableStateOf(false) }
    var pendingEnableBitPerfect by remember { mutableStateOf(false) }
    var showDsdOutputModeDialog by remember { mutableStateOf(false) }
    var showUsbVolumeModeDialog by remember { mutableStateOf(false) }
    var showSyncPlaylistsSheet by remember { mutableStateOf(false) }
    var showYtLibraryVisibilitySheet by remember { mutableStateOf(false) }
    var showYtChannelSheet by remember { mutableStateOf(false) }
    var showYtDisconnectConfirm by remember { mutableStateOf(false) }
    var showSpotifyDisconnectConfirm by remember { mutableStateOf(false) }
    var showRecommendationSourceDialog by remember { mutableStateOf(false) }
    var showStatsProviderDialog by remember { mutableStateOf(false) }
    var showCookieLoginDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showJamSheet by remember { mutableStateOf(false) }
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
        var activeTab by rememberSaveable { mutableStateOf<SettingsTab?>(null) }
        var activeScrobbler by rememberSaveable { mutableStateOf<ScrobblerSettingsPage?>(null) }
        var isSearchBarVisible by rememberSaveable { mutableStateOf(false) }
        var highlightedSettingId by remember { mutableStateOf<String?>(null) }
        val focusManager = LocalFocusManager.current
        val skinPages = com.lastwave.app.ui.skin.skinSettingsPages()
        LaunchedEffect(Unit) {
            com.lastwave.app.ui.skin.SkinSettingsLink.take()?.let { (tab, entry) ->
                activeTab = tab.takeUnless { it == SettingsTab.ROOT }
                highlightedSettingId = entry
            }
        }

        val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
        val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()

        LaunchedEffect(highlightedSettingId) {
            if (highlightedSettingId != null) {
                delay(3200L)
                highlightedSettingId = null
            }
        }

        val searching = isSearchBarVisible || searchQuery.isNotBlank()
        val layer = Triple(activeTab, activeScrobbler, searching)
        val innerBackEnabled = searching || activeScrobbler != null || activeTab != null
        // The button, predictive destination and commit use the same snapshot.
        // A second callback in the same frame cannot pop the next parent.
        val parent = when {
            searching -> activeTab to activeScrobbler
            activeScrobbler != null -> SettingsTab.SCROBBLERS to null
            activeTab in connectorSettingsTabs -> SettingsTab.CONNECTORS to null
            activeTab in listOf(SettingsTab.LYRICS, SettingsTab.NOW_PLAYING, SettingsTab.ACCENT) ->
                SettingsTab.APPEARANCE to null
            else -> null to null
        }
        val handleBack: () -> Unit = {
            if (searching) {
                focusManager.clearFocus()
                viewModel.clearSearch()
                isSearchBarVisible = false
            } else if (innerBackEnabled) {
                activeScrobbler = parent.second
                activeTab = parent.first
                highlightedSettingId = null
            } else {
                onBack()
            }
        }
        val scrollPositions = remember { mutableMapOf<Pair<SettingsTab?, ScrobblerSettingsPage?>, Pair<Int, Int>>() }
        var skipNextTabTransition by remember { mutableStateOf(false) }
        LaunchedEffect(activeTab, activeScrobbler, isSearchBarVisible, searchQuery) {
            if (skipNextTabTransition) {
                skipNextTabTransition = false
            }
        }

        @Composable
        fun SettingsPageBody(
            pageTab: SettingsTab?,
            pageScrobbler: ScrobblerSettingsPage?,
            allowSearch: Boolean,
            onHeaderBack: () -> Unit,
            useAnimatedContent: Boolean,
        ) {
        GlassHeaderLayout(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .adaptiveContentWidth(maxWidth = 760.dp),
            viewportGutter = if (allowSearch && (isSearchBarVisible || searchQuery.isNotBlank())) null else 16.dp,
            header = { headerModifier, headerBackdrop ->
        ExpressiveHeader(
            modifier = headerModifier,
            backdrop = headerBackdrop,
            title = if (allowSearch && searchQuery.isNotBlank()) {
                stringResource(R.string.settings_search_title)
            } else {
                pageScrobbler?.title ?: pageTab?.let { stringResource(it.titleRes) } ?: stringResource(R.string.settings)
            },
            onBack = onHeaderBack,
            actions = {
                HeaderActionIcon(
                    icon = if (allowSearch && (isSearchBarVisible || searchQuery.isNotBlank())) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = if (allowSearch && (isSearchBarVisible || searchQuery.isNotBlank())) stringResource(R.string.settings_search_clear) else stringResource(R.string.settings_search_title),
                    onClick = {
                        if (allowSearch && (isSearchBarVisible || searchQuery.isNotBlank())) {
                            viewModel.clearSearch()
                            isSearchBarVisible = false
                        } else if (allowSearch) {
                            isSearchBarVisible = true
                        }
                    },
                )
            },
        )
            },
        ) { headerInset ->
        // While searching, the search bar and results start below the header.
        val searching = allowSearch && (isSearchBarVisible || searchQuery.isNotBlank())
        val listTopInset = if (searching) 0.dp else headerInset
        Column(Modifier.fillMaxSize().padding(top = headerInset - listTopInset)) {
        AnimatedVisibility(
            visible = allowSearch && isSearchBarVisible,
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

        if (allowSearch && searchQuery.isNotBlank()) {
            SettingsSearchResultsList(
                query = searchQuery,
                results = searchResults.map { result ->
                    if (result.entry.id == "takeout.history_import") {
                        result.copy(
                            entry = result.entry.copy(
                                title = stringResource(R.string.takeout_history_import_title),
                                subtitle = stringResource(R.string.takeout_history_import_summary),
                                section = stringResource(R.string.takeout_history_transfer_section),
                            ),
                            // The static index matches English; its ranges do not apply to translations.
                            titleMatchedRanges = emptyList(),
                            subtitleMatchedRanges = emptyList(),
                        )
                    } else result
                },
                onResultClick = { entry ->
                    focusManager.clearFocus()
                    viewModel.clearSearch()
                    isSearchBarVisible = false
                    activeTab = entry.parentTab.takeUnless { it == SettingsTab.ROOT }
                    activeScrobbler = when (entry.id.substringBefore('.')) {
                        "librefm" -> ScrobblerSettingsPage.LIBREFM
                        "listenbrainz" -> ScrobblerSettingsPage.LISTENBRAINZ
                        "lastfm" -> ScrobblerSettingsPage.LASTFM
                        "takeout" -> ScrobblerSettingsPage.TRANSFER
                        else -> null
                    }
                    highlightedSettingId = entry.id
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val connectorBlockMinHeight = maxOf(
            148.dp,
            (maxHeight - (16.dp + listTopInset) -
                (32.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding()) - 14.dp * 2) / 3,
        )
        val renderTab: @Composable (SettingsTab?, ScrobblerSettingsPage?) -> Unit = { tab, scrobblerPage ->
            val listState = remember(tab, scrobblerPage) {
                val saved = scrollPositions[tab to scrobblerPage]
                LazyListState(saved?.first ?: 0, saved?.second ?: 0)
            }
            if (allowSearch) DisposableEffect(listState) {
                onDispose {
                    scrollPositions[tab to scrobblerPage] = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                }
            }

            LaunchedEffect(highlightedSettingId, tab, scrobblerPage) {
                if (allowSearch && highlightedSettingId != null) {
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
                overscrollEffect = null,
                state = listState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp + listTopInset,
                    bottom = 32.dp + LocalMiniPlayerScrollClearance.current + safeDrawingBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("settings_list_${tab ?: SettingsTab.ROOT}")
                    .background(MaterialTheme.colorScheme.background)
                    .safeHorizontalContentPadding().elasticEdges(),
            ) {
                when (tab) {
                    null, SettingsTab.ROOT -> {
                        item {
                            // Not an item of its own: search results scroll to sections by position.
                            SduiSlot("settings", PaddingValues(bottom = 12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(textContext.getString(R.string.set_collaboration_and_social))
                                SettingsGroup(rowCount = 2) { index, position ->
                                    if (index == 1) {
                                        SettingsActionCard(
                                            icon = Icons.Rounded.Computer,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.companion_title),
                                            subtitle = stringResource(R.string.companion_settings_subtitle),
                                            onClick = onOpenCompanion,
                                            position = position,
                                        )
                                    } else SettingsActionCard(
                                        icon = Icons.Rounded.Group,
                                        iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        title = stringResource(R.string.settings_jam_title),
                                        subtitle = if (jamUiState.isConnected) {
                                            textContext.getString(R.string.set_jam_session_info, (jamUiState.roomCode).toString(), (jamUiState.participants.size).toString())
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
                                SectionLabel(textContext.getString(R.string.set_services_and_add_ons))
                                SettingsGroup(rowCount = 3) { index, position ->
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
                                            icon = SettingsTab.CONNECTORS.icon,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.settings_connectors),
                                            subtitle = stringResource(R.string.settings_connectors_sub),
                                            onClick = { activeTab = SettingsTab.CONNECTORS },
                                            position = position,
                                        )
                                        2 -> SettingsActionCard(
                                            icon = SettingsTab.INTEGRATIONS.icon,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = stringResource(R.string.settings_integrations),
                                            subtitle = stringResource(R.string.settings_integrations_sub),
                                            onClick = { activeTab = SettingsTab.INTEGRATIONS },
                                            position = position,
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(stringResource(R.string.marketplace_title))
                                SettingsGroup(rowCount = 1) { _, position ->
                                    SettingsActionCard(
                                        icon = Icons.Rounded.Storefront,
                                        iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        title = stringResource(R.string.marketplace_title),
                                        subtitle = stringResource(R.string.marketplace_sub),
                                        onClick = onOpenMarketplace,
                                        position = position,
                                        isHighlighted = highlightedSettingId == "themes.skins" || highlightedSettingId == "sound.modules",
                                    )
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(textContext.getString(R.string.set_playback_and_ui))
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
                                            icon = Icons.Rounded.LibraryMusic,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = stringResource(R.string.set_cat_lib),
                                            subtitle = run {
                                                val count = downloadCount
                                                if (count > 0) textContext.getString(R.string.set_library_sub, (count).toString()) else textContext.getString(R.string.set_cat_lib_sub)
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
                                SectionLabel(textContext.getString(R.string.set_system_and_about))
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
                                            subtitle = if (updateInfo.isUpdateAvailable) textContext.getString(R.string.set_update_available_value_v_value, (updateInfo.latestVersion).toString(), (appVersionName(context)).toString()) else textContext.getString(R.string.set_about_sub, (appVersionName(context)).toString()),
                                            onClick = { activeTab = SettingsTab.ABOUT },
                                            position = position,
                                        )
                                    }
                                }
                            }
                        }
                        skinSettingsRows(skinPages)
                    }

                    SettingsTab.CONNECTORS -> {
                        items(connectorSettingsTabs) { connector ->
                            SettingsConnectorBlock(
                                title = if (connector == SettingsTab.YOUTUBE) {
                                    stringResource(R.string.settings_section_youtube)
                                } else stringResource(connector.titleRes),
                                subtitle = stringResource(connector.subtitleRes),
                                icon = connector.icon,
                                containerColor = when (connector) {
                                    SettingsTab.YOUTUBE -> MaterialTheme.colorScheme.secondaryContainer
                                    SettingsTab.SPOTIFY -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.tertiaryContainer
                                },
                                contentColor = when (connector) {
                                    SettingsTab.YOUTUBE -> MaterialTheme.colorScheme.onSecondaryContainer
                                    SettingsTab.SPOTIFY -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.onTertiaryContainer
                                },
                                onClick = { activeTab = connector },
                                modifier = Modifier.heightIn(min = connectorBlockMinHeight),
                            )
                        }
                    }

                    SettingsTab.INTEGRATIONS -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(stringResource(R.string.set_discord_title))
                                SettingsGroup(rowCount = if (discordPresenceEnabled) 2 else 1) { index, position ->
                                    when (index) {
                                        0 -> SettingsToggleCard(
                                            icon = SettingsServiceGlyphs.Discord,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.set_discord_title),
                                            subtitle = stringResource(
                                                if (discordPresenceEnabled) R.string.set_discord_on else R.string.set_discord_off,
                                            ),
                                            checked = discordPresenceEnabled,
                                            onCheckedChange = viewModel::setDiscordPresenceEnabled,
                                            position = position,
                                            isHighlighted = highlightedSettingId == "discord.presence",
                                        )
                                        else -> SettingsToggleCard(
                                            icon = Icons.Rounded.Pause,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = stringResource(R.string.set_discord_paused_title),
                                            subtitle = stringResource(
                                                if (discordShowWhenPaused) R.string.set_discord_paused_on else R.string.set_discord_paused_off,
                                            ),
                                            checked = discordShowWhenPaused,
                                            onCheckedChange = viewModel::setDiscordShowWhenPaused,
                                            position = position,
                                            isHighlighted = highlightedSettingId == "discord.paused",
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(stringResource(R.string.set_cat_wear))
                                WearOsSettingsPanel(viewModel)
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
                        28 -> textContext.getString(R.string.set_atmos_sub)
                        27 -> textContext.getString(R.string.set_hi_res_24_bit_192_khz_flac)
                        7 -> textContext.getString(R.string.set_hi_res_24_bit_96_khz_flac)
                        6 -> textContext.getString(R.string.dl_cd_quality)
                        5 -> textContext.getString(R.string.set_standard_320_kbps_mp3)
                        4 -> textContext.getString(R.string.set_data_saver_96_kbps_he_aac)
                        -1 -> "YouTube Music (AAC / Opus)"
                        else -> textContext.getString(R.string.set_hi_res_24_bit_192_khz_flac)
                    }

                    val isIgnored = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
                    val audioRows = buildList<@Composable (GroupPosition) -> Unit> {
                        add { position ->
                            SettingsActionCard(
                                icon = Icons.Rounded.Wifi,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = textContext.getString(R.string.set_wifi_streaming_quality_label),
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
                                title = textContext.getString(R.string.set_mobile_quality),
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
                                subtitle = textContext.getString(R.string.set_value_lossless_and_youtube, (downloadQualitySubtitle).toString()),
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
                                title = textContext.getString(R.string.set_auto_upgrade_hi_res),
                                subtitle = misc.hiResStart.title,
                                onClick = { showHiResStartDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.auto_upgrade_hi_res"),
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
                                        textContext.getString(R.string.set_automix_auto)
                                    } else {
                                        textContext.getString(R.string.set_active_custom_dj_blend_value_s, (hfSettings.targetDurationSeconds).toString())
                                    }
                                } else {
                                    textContext.getString(R.string.set_automix_sub)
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
                                    position = position,
                                )
                            }
                            add { position ->
                                SettingsToggleCard(
                                    icon = Icons.Rounded.FilterTiltShift,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = "Bass swap",
                                    subtitle = "Hands the low end over on the beat so basslines never stack",
                                    checked = hfSettings.spectralFilterSweepsEnabled,
                                    onCheckedChange = viewModel::setAutoMixSpectralSweeps,
                                    position = position,
                                )
                            }
                        }
                        add { position ->
                            SettingsToggleCard(
                                icon = QualityGlyphs.MusicHaptics,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = textContext.getString(R.string.common_music_haptics),
                                subtitle = if (misc.musicHapticsEnabled) {
                                    textContext.getString(R.string.set_haptics_active)
                                } else {
                                    textContext.getString(R.string.set_haptics_sub)
                                },
                                checked = misc.musicHapticsEnabled,
                                onCheckedChange = viewModel::setMusicHapticsEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.music_haptics"),
                            )
                        }
                        add { position ->
                            SettingsToggleCard(
                                icon = Icons.Rounded.PlaylistPlay,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = textContext.getString(R.string.set_autoplay_similar_songs),
                                subtitle = if (misc.autoplaySimilarEnabled) {
                                    textContext.getString(R.string.set_radio_on_sub)
                                } else {
                                    textContext.getString(R.string.set_radio_off_sub)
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
                                    textContext.getString(R.string.set_bit_perfect_paused)
                                } else if (misc.crossfadeEnabled) {
                                    textContext.getString(R.string.set_crossfade_time, (misc.crossfadeSeconds).toString())
                                } else {
                                    textContext.getString(R.string.settings_crossfade_sub)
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
                        add { position ->
                            SettingsToggleCard(
                                icon = Icons.Filled.Shuffle,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_persistent_shuffle),
                                subtitle = stringResource(R.string.settings_persistent_shuffle_desc),
                                checked = misc.persistentShuffle,
                                onCheckedChange = viewModel::setPersistentShuffle,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.persistent_shuffle"),
                            )
                        }
                        add { position ->
                            var releaseAlerts by remember {
                                mutableStateOf(com.lastwave.app.data.newreleases.NewReleaseNotifications.isUserEnabled(textContext))
                            }
                            SettingsToggleCard(
                                icon = Icons.Rounded.NotificationsActive,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.release_notifications_channel),
                                subtitle = stringResource(R.string.release_notifications_description),
                                checked = releaseAlerts,
                                onCheckedChange = { on ->
                                    releaseAlerts = on
                                    com.lastwave.app.data.newreleases.NewReleaseNotifications.setUserEnabled(textContext, on)
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.release_notifications"),
                            )
                        }
                        add { position ->
                            SettingsToggleCard(
                                icon = Icons.Filled.Downloading,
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
                        add { position ->
                            SettingsToggleCard(
                                icon = Icons.Rounded.Favorite,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_auto_save_liked),
                                subtitle = if (misc.autoSaveLikedOnPlay) {
                                    stringResource(R.string.settings_auto_save_liked_on)
                                } else {
                                    stringResource(R.string.settings_auto_save_liked_off)
                                },
                                checked = misc.autoSaveLikedOnPlay,
                                onCheckedChange = viewModel::setAutoSaveLikedOnPlay,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.auto_save_liked"),
                            )
                        }
                        if (misc.autoSaveLikedOnPlay) {
                            add { position ->
                                val autoSaveQualitySubtitle = when (misc.autoSaveLikedQuality) {
                                    DOWNLOAD_QUALITY_MATCH_PLAYING -> stringResource(R.string.settings_auto_save_liked_quality_match)
                                    28 -> textContext.getString(R.string.set_atmos_sub)
                                    27 -> textContext.getString(R.string.set_hi_res_24_bit_192_khz_flac)
                                    7 -> textContext.getString(R.string.set_hi_res_24_bit_96_khz_flac)
                                    6 -> textContext.getString(R.string.dl_cd_quality)
                                    5 -> textContext.getString(R.string.set_standard_320_kbps_mp3)
                                    4 -> textContext.getString(R.string.set_data_saver_96_kbps_he_aac)
                                    -1 -> "YouTube Music (AAC / Opus)"
                                    else -> stringResource(R.string.settings_auto_save_liked_quality_match)
                                }
                                SettingsActionCard(
                                    icon = Icons.Rounded.DownloadForOffline,
                                    iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    title = stringResource(R.string.settings_auto_save_liked_quality),
                                    subtitle = autoSaveQualitySubtitle,
                                    onClick = { showAutoSaveQualityDialog = true },
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "audio.auto_save_liked_quality"),
                                )
                            }
                        }
                        if (!isIgnored) {
                            add { position ->
                                SettingsActionCard(
                                    icon = Icons.Rounded.BatteryChargingFull,
                                    iconContainer = MaterialTheme.colorScheme.errorContainer,
                                    iconTint = MaterialTheme.colorScheme.onErrorContainer,
                                    title = stringResource(R.string.settings_battery_title),
                                    subtitle = stringResource(
                                        if (BatteryOptimizationHelper.isBackgroundRestricted(context)) {
                                            R.string.battery_restricted_warning
                                        } else {
                                            R.string.set_battery_restricted
                                        },
                                    ),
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
                    SectionLabel(textContext.getString(R.string.set_output_and_loudness))
                    val loudnessSubtitle = when (loudness.mode) {
                        LoudnessMode.TRACK -> textContext.getString(R.string.set_loud_row_track)
                        LoudnessMode.ALBUM -> textContext.getString(R.string.set_loud_row_album)
                        else -> textContext.getString(R.string.set_loud_row_off)
                    }
                    SettingsGroup(rowCount = if (showUsbBuffer) 11 else 10) { index, position ->
                        val row = if (!showUsbBuffer && index > 1) index + 1 else index
                        when (row) {
                            0 -> SettingsToggleCard(
                                icon = Icons.Rounded.Verified,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_bit_perfect),
                                subtitle = when {
                                    !misc.isBitPerfectEnabled ->
                                        stringResource(R.string.settings_bit_perfect_off_detail)
                                    bitPerfectDriver == com.lastwave.app.playback.usb.UsbBitPerfectDriver.USB_DEVFS ->
                                        stringResource(R.string.settings_bit_perfect_on_usb_exclusive)
                                    else ->
                                        stringResource(R.string.settings_bit_perfect_on_detail)
                                },
                                checked = misc.isBitPerfectEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                                        pendingEnableBitPerfect = true
                                        showBitPerfectDriverDialog = true
                                    } else {
                                        viewModel.setBitPerfectEnabled(enabled)
                                    }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.bit_perfect"),
                            )
                            1 -> SettingsActionCard(
                                icon = Icons.Rounded.Usb,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.set_usb_driver_title),
                                subtitle = if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.N) {
                                    stringResource(R.string.set_usb_old)
                                } else {
                                    textContext.getString(R.string.set_clarity_row, bitPerfectDriver.title, bitPerfectDriver.subtitle)
                                },
                                onClick = {
                                    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.N) {
                                        viewModel.showToast(textContext.getString(R.string.toast_usb_old))
                                    } else {
                                        pendingEnableBitPerfect = false
                                        showBitPerfectDriverDialog = true
                                    }
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.usb_exclusive"),
                            )
                            2 -> SettingsActionCard(
                                icon = Icons.Rounded.Storage,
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
                            3 -> {
                                // Probe what this output accepts only once the row is on screen.
                                LaunchedEffect(Unit) { viewModel.refreshInternalDirectAvailability() }
                                SettingsToggleCard(
                                icon = Icons.Rounded.Speaker,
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
                            4 -> SettingsToggleCard(
                                icon = Icons.Rounded.Memory,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_qualcomm_direct),
                                subtitle = when {
                                    android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q ->
                                        stringResource(R.string.settings_qualcomm_direct_old)
                                    !qualcommDirectEnabled ->
                                        stringResource(R.string.settings_qualcomm_direct_off)
                                    !internalDirectEnabled ->
                                        stringResource(R.string.settings_qualcomm_direct_needs_internal)
                                    else ->
                                        stringResource(R.string.settings_qualcomm_direct_on)
                                },
                                checked = qualcommDirectEnabled,
                                enabled = qualcommDirectEnabled || android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q,
                                onCheckedChange = viewModel::setQualcommDirectEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.qualcomm_direct"),
                            )
                            5 -> SettingsActionCard(
                                icon = Icons.Rounded.VolumeDown,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = textContext.getString(R.string.set_usb_dac_volume_mode),
                                subtitle = textContext.getString(R.string.set_clarity_row, (usbVolumeMode.title).toString(), (usbVolumeMode.subtitle).toString()),
                                onClick = { showUsbVolumeModeDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.force_software_volume"),
                            )
                            6 -> SettingsActionCard(
                                icon = Icons.Rounded.VolumeUp,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.set_loud_title),
                                subtitle = loudnessSubtitle,
                                onClick = { showLoudnessDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.loudness_normalization"),
                            )
                            7 -> SettingsToggleCard(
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
                            8 -> SettingsToggleCard(
                                icon = SettingsServiceGlyphs.StudioClarity,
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
                            9 -> SettingsToggleCard(
                                icon = Icons.Rounded.SpatialAudio,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_spatialisation),
                                subtitle = if (misc.spatialisation) {
                                    stringResource(R.string.settings_spatialisation_on)
                                } else {
                                    stringResource(R.string.settings_spatialisation_off)
                                },
                                checked = misc.spatialisation,
                                onCheckedChange = viewModel::setSpatialisation,
                                position = position,
                                isHighlighted = (highlightedSettingId == "audio.spatialisation"),
                            )
                            10 -> SettingsActionCard(
                                icon = Icons.Rounded.Equalizer,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = textContext.getString(R.string.set_dsd_output_mode),
                                subtitle = textContext.getString(R.string.set_clarity_row, (misc.dsdOutputMode.title).toString(), (if (misc.dsdOutputMode == com.lastwave.app.data.local.DsdOutputMode.NATIVE) textContext.getString(R.string.usb_direct_sub) else textContext.getString(R.string.set_decimate_to_32_bit_float_pcm)).toString()),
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
                    SettingsGroup(rowCount = 13) { index, position ->
                        when (index) {
                            0 -> SkinLocked("themeMode", card = false) { ThemeModeSelectorCard(
                                currentThemeMode = theme?.themeMode ?: ThemeMode.SYSTEM,
                                onSelectThemeMode = viewModel::setThemeMode,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.theme_mode"),
                            ) }
                            1 -> SettingsToggleCard(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_cupertino_logo_apple),
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_ios_theme),
                                subtitle = stringResource(R.string.settings_ios_theme_sub),
                                checked = theme?.iosTheme ?: false,
                                onCheckedChange = viewModel::setIosTheme,
                                position = position,
                                isHighlighted = highlightedSettingId == "appearance.ios_theme",
                            )
                            2 -> AppIconSelectorCard(
                                currentIcon = theme?.appIcon ?: AppIcon.DEFAULT,
                                onSelectAppIcon = viewModel::setAppIcon,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.app_icon"),
                            )
                            3 -> SkinLocked("lastWaveTheme") { SettingsToggleCard(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_logo),
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_lastwave_theme),
                                subtitle = stringResource(R.string.settings_lastwave_theme_sub),
                                checked = theme?.isLastWaveTheme ?: false,
                                onCheckedChange = viewModel::setLastWaveTheme,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lastwave_theme"),
                            ) }
                            4 -> SkinLocked("pureBlack") { SettingsToggleCard(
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
                            ) }
                            5 -> SkinLocked("colorMode") { SettingsToggleCard(
                                icon = Icons.Rounded.Wallpaper,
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
                            ) }
                            6 -> SkinLocked("glass") { SettingsToggleCard(
                                icon = Icons.Rounded.BubbleChart,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_liquid_glass),
                                subtitle = stringResource(R.string.settings_liquid_glass_sub),
                                checked = theme?.liquidGlass ?: false,
                                onCheckedChange = viewModel::setLiquidGlass,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.liquid_glass"),
                            ) }
                            7 -> SettingsToggleCard(
                                icon = Icons.Rounded.Bolt,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_performance_mode),
                                subtitle = stringResource(R.string.settings_performance_mode_sub),
                                checked = theme?.performanceMode ?: false,
                                onCheckedChange = viewModel::setPerformanceMode,
                                position = position,
                                isHighlighted = highlightedSettingId == "appearance.performance_mode",
                            )
                            8 -> SkinLocked("floatingNavBar") { SettingsToggleCard(
                                icon = Icons.Rounded.Apps,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_md3_nav_bar),
                                subtitle = stringResource(R.string.settings_md3_nav_bar_sub),
                                checked = theme?.md3NavBar ?: false,
                                onCheckedChange = viewModel::setMd3NavBar,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.md3_nav_bar"),
                            ) }
                            9 -> SkinLocked("liquidTabs") { SettingsToggleCard(
                                icon = Icons.Rounded.ViewCarousel,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_liquid_tabs_nav_bar),
                                subtitle = stringResource(R.string.settings_liquid_tabs_nav_bar_sub),
                                checked = theme?.liquidTabsNavBar ?: false,
                                onCheckedChange = viewModel::setLiquidTabsNavBar,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.liquid_tabs_nav_bar"),
                            ) }
                            10 -> SkinLocked("hideNavTabs") { SettingsToggleCard(
                                icon = Icons.Rounded.VisibilityOff,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_hide_nav_tabs),
                                subtitle = stringResource(R.string.settings_hide_nav_tabs_sub),
                                checked = theme?.hideNavTabs ?: false,
                                onCheckedChange = viewModel::setHideNavTabs,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.hide_nav_tabs"),
                            ) }
                            11 -> SkinLocked("appFont", card = false) { AppFontSelectorCard(
                                currentFont = misc.appFont,
                                onSelectFont = viewModel::setAppFont,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.app_font"),
                            ) }
                            12 -> HapticFeedbackSetting(
                                theme?.uiHaptics ?: true, viewModel::setUiHaptics, position,
                                highlightedSettingId == "appearance.ui_haptics",
                            )
                        }
                    }
                }
            }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(stringResource(R.string.settings_section_accent))
                                SettingsGroup(rowCount = 1) { _, position ->
                                    SkinLocked("accent") { SettingsActionCard(
                                        icon = Icons.Rounded.Colorize,
                                        iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        title = textContext.getString(R.string.set_accent_color_label),
                                        subtitle = textContext.getString(R.string.set_color_sub, (theme?.accentColorHex ?: "#006B58").toString()),
                                        onClick = { activeTab = SettingsTab.ACCENT },
                                        position = position,
                                        isHighlighted = highlightedSettingId == "appearance.accent_preset",
                                    ) }
                                }
                            }
                        }

                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_customization))
                    SettingsGroup(rowCount = 2) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.FormatQuote,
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
                    SectionLabel(stringResource(R.string.settings_section_navigation_menus))
                    SettingsGroup(rowCount = 3) { index, position ->
                        when (index) {
                            0 -> SkinLocked("collapsingNavBar") { SettingsToggleCard(
                                icon = Icons.Rounded.VerticalAlignBottom,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_collapsing_nav_bar),
                                subtitle = stringResource(R.string.settings_collapsing_nav_bar_sub),
                                checked = misc.collapsingNavBar,
                                onCheckedChange = viewModel::setCollapsingNavBar,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.collapsing_nav_bar"),
                            ) }
                            1 -> SettingsToggleCard(
                                icon = Icons.Rounded.BlurOn,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_predictive_back_blur),
                                subtitle = stringResource(R.string.settings_predictive_back_blur_sub),
                                checked = theme?.predictiveBackBlur ?: false,
                                onCheckedChange = viewModel::setPredictiveBackBlur,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.predictive_back_blur"),
                            )
                            else -> SkinLocked("classicTrackMenu") { SettingsToggleCard(
                                icon = Icons.Rounded.MoreVert,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_legacy_track_menu),
                                subtitle = stringResource(R.string.settings_legacy_track_menu_sub),
                                checked = misc.useLegacyTrackMenu,
                                onCheckedChange = viewModel::setLegacyTrackMenu,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.legacy_track_menu"),
                            ) }

                        }
                    }
                }
            }
                    }

                    SettingsTab.ACCENT -> {
                        item {
                            SkinLocked("accent", card = false) { AccentSettingsPage(
                                currentMode = theme?.mode ?: AccentMode.DYNAMIC,
                                currentHex = theme?.accentColorHex ?: "#006B58",
                                savedPresets = savedAccentPresets,
                                onApply = viewModel::setManualAccent,
                                onPickMonochrome = { viewModel.setAccentMode(AccentMode.MONOCHROME) },
                                onSavePreset = viewModel::saveAccentPreset,
                                onDeletePreset = viewModel::deleteAccentPreset,
                            ) }
                        }
                    }

                    SettingsTab.LYRICS -> {
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(textContext.getString(R.string.set_lyrics_and_sync))
                    SettingsGroup(rowCount = 10) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.Article,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_lyrics_provider),
                                subtitle = textContext.getString(R.string.set_clarity_row, (misc.lyricsProvider.title).toString(), (misc.lyricsProvider.subtitle).toString()),
                                onClick = { showLyricsProviderDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lyrics_provider"),
                            )
                            1 -> SkinLocked("lyricsStyle") { SettingsActionCard(
                                icon = Icons.Rounded.Animation,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = textContext.getString(R.string.common_lyrics_style),
                                subtitle = misc.lyricsStyle.displayName,
                                onClick = { showLyricsStyleDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lyrics_animation"),
                            ) }
                            2 -> SettingsToggleCard(
                                icon = Icons.Rounded.Subtitles,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = textContext.getString(R.string.set_lyrics_wbw),
                                subtitle = if (misc.wordByWordLyrics) {
                                    textContext.getString(R.string.set_karaoke_sub)
                                } else {
                                    textContext.getString(R.string.set_line_by_line_synced_lyrics)
                                },
                                checked = misc.wordByWordLyrics,
                                onCheckedChange = viewModel::setWordByWordLyrics,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.word_by_word_lyrics"),
                            )
                            3 -> SettingsToggleCard(
                                icon = Icons.Rounded.HourglassEmpty,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = textContext.getString(R.string.set_lyrics_estimated_wbw),
                                subtitle = textContext.getString(R.string.set_lyrics_estimated_wbw_sub),
                                checked = misc.estimatedWordByWordLyrics,
                                enabled = misc.wordByWordLyrics,
                                onCheckedChange = viewModel::setEstimatedWordByWordLyrics,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.estimated_word_by_word_lyrics"),
                            )
                            4 -> SkinLocked("lyricsCentered") { SettingsToggleCard(
                                icon = Icons.Rounded.FormatAlignCenter,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = textContext.getString(R.string.set_lyrics_center_alignment_label),
                                subtitle = if (misc.lyricsCentered) textContext.getString(R.string.set_centered_on_screen) else textContext.getString(R.string.set_aligned_by_singer_side),
                                checked = misc.lyricsCentered,
                                onCheckedChange = viewModel::setLyricsCentered,
                                position = position,
                            ) }
                            5 -> SkinLocked("playerMiniLyrics") { SettingsToggleCard(
                                icon = Icons.Rounded.ShortText,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_now_playing_mini_lyrics),
                                subtitle = stringResource(R.string.settings_now_playing_mini_lyrics_sub),
                                checked = misc.nowPlayingMiniLyricsEnabled,
                                onCheckedChange = viewModel::setNowPlayingMiniLyricsEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.now_playing_mini_lyrics"),
                            ) }
                            6 -> SettingsActionCard(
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
                            7 -> SettingsActionCard(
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
                            8 -> SettingsToggleCard(
                                icon = Icons.Rounded.Abc,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.set_always_romanize_title),
                                subtitle = if (misc.alwaysRomanizeLyrics) {
                                    stringResource(R.string.set_always_romanize_on)
                                } else {
                                    stringResource(R.string.set_always_romanize_off)
                                },
                                checked = misc.alwaysRomanizeLyrics,
                                onCheckedChange = viewModel::setAlwaysRomanizeLyrics,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.always_romanize_lyrics"),
                            )
                            else -> SettingsToggleCard(
                                icon = Icons.Rounded.CloudUpload,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = textContext.getString(R.string.lyrics_contribute),
                                subtitle = if (misc.contributeLyrics) {
                                    textContext.getString(R.string.lyrics_contribute_on)
                                } else {
                                    textContext.getString(R.string.lyrics_contribute_off)
                                },
                                checked = misc.contributeLyrics,
                                onCheckedChange = viewModel::setContributeLyrics,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.contribute_lyrics"),
                            )
                        }
                    }
                }
            }
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(textContext.getString(R.string.set_display_and_offline))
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
                            2 -> SkinLocked("lyricsMovingBackground") { SettingsActionCard(
                                icon = Icons.Rounded.ScreenRotation,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = textContext.getString(R.string.set_lyrics_rotating_bg),
                                subtitle = textContext.getString(R.string.ui_follows_player_1_s, (misc.nowPlayingBackgroundStyle.title).toString()),
                                onClick = { showNowPlayingBackgroundDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.lyrics_rotating_background"),
                            ) }
                            3 -> SettingsToggleCard(
                                icon = Icons.Rounded.LightMode,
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
                                    textContext.getString(R.string.settings_download_lyrics_on)
                                } else {
                                    textContext.getString(R.string.settings_download_lyrics_off)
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
                    SectionLabel(textContext.getString(R.string.set_bg_and_colors))
                    SettingsGroup(rowCount = 5) { index, position ->
                        when (index) {
                            0 -> SkinLocked("playerBackground") { SettingsActionCard(
                                icon = Icons.Rounded.Album,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = textContext.getString(R.string.set_bg_style),
                                subtitle = textContext.getString(R.string.set_clarity_row, (misc.nowPlayingBackgroundStyle.title).toString(), (misc.nowPlayingBackgroundStyle.subtitle).toString()),
                                onClick = { showNowPlayingBackgroundDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.rotating_background"),
                            ) }
                            1 -> SkinLocked("playerColors") { SettingsActionCard(
                                icon = Icons.Rounded.ColorLens,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = textContext.getString(R.string.set_monet_color),
                                subtitle = when (misc.nowPlayingMonetMode) {
                                    com.lastwave.app.data.local.NowPlayingMonetMode.CUSTOM ->
                                        textContext.getString(R.string.set_value_with_detail, (misc.nowPlayingMonetMode.title).toString(), (misc.nowPlayingMonetColorHex).toString())
                                    else -> misc.nowPlayingMonetMode.title
                                },
                                onClick = { showNowPlayingMonetDialog = true },
                                position = position,
                            ) }
                            2 -> SkinLocked("nowPlayingColors") { SettingsToggleCard(
                                icon = Icons.Rounded.PhotoLibrary,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_dynamic_now_playing),
                                subtitle = stringResource(R.string.settings_dynamic_now_playing_sub),
                                checked = misc.dynamicNowPlayingEnabled,
                                onCheckedChange = viewModel::setDynamicNowPlaying,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.dynamic_now_playing"),
                            ) }
                            3 -> SkinLocked("backgroundBeat") { SettingsToggleCard(
                                icon = Icons.Rounded.MonitorHeart,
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
                                enabled = misc.nowPlayingBackgroundStyle == com.lastwave.app.data.local.NowPlayingBackgroundStyle.FLUID,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.fluid_beat_sync"),
                            ) }
                            else -> SkinLocked("playerGlass") { SettingsToggleCard(
                                icon = Icons.Rounded.Opacity,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_now_playing_media_glass),
                                subtitle = stringResource(R.string.settings_now_playing_media_glass_sub),
                                checked = misc.nowPlayingMediaGlassEnabled,
                                onCheckedChange = viewModel::setNowPlayingMediaGlassEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "now_playing.media_glass"),
                            ) }
                        }
                    }
                }
            }
                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(textContext.getString(R.string.set_controls_and_layout))
                    SettingsGroup(rowCount = 7) { index, position ->
                        when (index) {
                            0 -> SkinLocked("playerStyle") { SettingsActionCard(
                                icon = Icons.Rounded.ViewQuilt,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = textContext.getString(R.string.set_player_design),
                                subtitle = textContext.getString(R.string.set_clarity_row, (misc.nowPlayingDesign.resolved(theme?.iosTheme == true).title).toString(), (misc.nowPlayingDesign.resolved(theme?.iosTheme == true).subtitle).toString()),
                                onClick = { showNowPlayingDesignDialog = true },
                                position = position,
                            ) }
                            1 -> SkinLocked("seekbar") { SettingsActionCard(
                                icon = Icons.Rounded.Waves,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_seekbar_style),
                                subtitle = stringResource(misc.seekbarStyle.labelRes()),
                                onClick = { showSeekbarStyleDialog = true },
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.wavy_seekbar"),
                            ) }
                            2 -> SkinLocked("miniPlayer") { SettingsToggleCard(
                                icon = Icons.Rounded.SmartButton,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = textContext.getString(R.string.set_button_player),
                                subtitle = if (misc.buttonNowPlayingEnabled) {
                                    textContext.getString(R.string.set_lyrics_button_mode)
                                } else {
                                    textContext.getString(R.string.set_classic_bottom_player_card)
                                },
                                checked = misc.buttonNowPlayingEnabled,
                                onCheckedChange = viewModel::setButtonNowPlayingEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.button_now_playing"),
                            ) }
                            3 -> SettingsToggleCard(
                                icon = Icons.Rounded.SwapHoriz,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_song_video_switch),
                                subtitle = stringResource(R.string.settings_song_video_switch_sub),
                                checked = misc.showSongVideoSwitch,
                                onCheckedChange = viewModel::setShowSongVideoSwitch,
                                position = position,
                                isHighlighted = (highlightedSettingId == "now_playing.song_video_switch"),
                            )
                            4 -> SkinLocked("videoFullBleed") { SettingsToggleCard(
                                icon = Icons.Rounded.AspectRatio,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = textContext.getString(R.string.set_music_video_full_bleed),
                                subtitle = textContext.getString(R.string.set_video_crop_sub),
                                checked = misc.musicVideoFullBleed,
                                onCheckedChange = viewModel::setMusicVideoFullBleed,
                                position = position,
                            ) }
                            5 -> SkinLocked("miniTimeline") { SettingsToggleCard(
                                icon = Icons.Rounded.LinearScale,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_mini_player_timeline),
                                subtitle = stringResource(
                                    if (theme?.liquidGlass == true) R.string.settings_mini_player_timeline_glass_disabled
                                    else R.string.settings_mini_player_timeline_sub,
                                ),
                                checked = misc.miniPlayerTimelineEnabled && theme?.liquidGlass != true,
                                onCheckedChange = viewModel::setMiniPlayerTimelineEnabled,
                                enabled = theme?.liquidGlass != true,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.mini_player_timeline"),
                            ) }
                            6 -> SettingsToggleCard(
                                icon = Icons.Rounded.MusicNote,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_show_best_part_button),
                                subtitle = stringResource(R.string.settings_show_best_part_button_sub),
                                checked = misc.showBestPartButton,
                                onCheckedChange = viewModel::setShowBestPartButton,
                                position = position,
                                isHighlighted = (highlightedSettingId == "now_playing.best_part_button"),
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
                                icon = Icons.Rounded.Videocam,
                                iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                title = stringResource(R.string.settings_canvas_enabled),
                                subtitle = stringResource(R.string.settings_canvas_enabled_sub),
                                checked = misc.canvasEnabled,
                                onCheckedChange = viewModel::setCanvasEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.canvas_enabled"),
                            )
                            1 -> SkinLocked("canvasFullBleed") { SettingsToggleCard(
                                icon = Icons.Rounded.Fullscreen,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_canvas_full_bleed),
                                subtitle = stringResource(R.string.settings_canvas_full_bleed_sub),
                                checked = misc.canvasFullBleed,
                                onCheckedChange = viewModel::setCanvasFullBleed,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.canvas_full_bleed"),
                            ) }
                            2 -> SkinLocked("canvasBlur") { SettingsToggleCard(
                                icon = Icons.Rounded.Gradient,
                                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                title = stringResource(R.string.settings_canvas_gradient_blur),
                                subtitle = stringResource(R.string.settings_canvas_gradient_blur_sub),
                                checked = misc.canvasGradientBlurEnabled,
                                onCheckedChange = viewModel::setCanvasGradientBlurEnabled,
                                position = position,
                                isHighlighted = (highlightedSettingId == "appearance.canvas_gradient_blur"),
                            ) }
                            3 -> SettingsToggleCard(
                                icon = Icons.Rounded.DataUsage,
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
                            textContext.getString(R.string.set_sync_playlist_progress, (sync.current).toString(), (sync.total).toString(), (sync.label).toString())
                        is com.lastwave.app.data.ytmusic.YtSyncState.Completed ->
                            textContext.getString(R.string.set_sync_status, (relativeTime(sync.atMillis)).toString())
                        is com.lastwave.app.data.ytmusic.YtSyncState.Failed ->
                            textContext.getString(R.string.set_sync_retry)
                        else ->
                            if (!ytConnected) textContext.getString(R.string.set_connect_an_account_first)
                            else if (ytSyncEnabled) textContext.getString(R.string.set_sync_playlists_sub) + lastSyncSuffix(ytLastSyncAt)
                            else textContext.getString(R.string.set_sync_library_sub)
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
                                    icon = SettingsServiceGlyphs.YouTube,
                                    iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    title = stringResource(R.string.settings_connect_yt),
                                    subtitle = stringResource(R.string.settings_connect_yt_sub),
                                    onClick = onOpenYouTubeLogin,
                                    position = position,
                                    isHighlighted = (highlightedSettingId == "youtube.account"),
                                )
                                1 -> SettingsActionCard(
                                    icon = Icons.Rounded.Cookie,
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
                                    icon = Icons.Rounded.Checklist,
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
                                    icon = Icons.Rounded.MoveToInbox,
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
                                icon = Icons.Rounded.MoveToInbox,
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
                                                title = textContext.getString(R.string.set_account),
                                                subtitle = textContext.getString(R.string.set_account_sub),
                                                onClick = onOpenSpotifyLogin,
                                                position = position,
                                                isHighlighted = (highlightedSettingId == "spotify.account"),
                                            )
                                        }
                                        1 -> SettingsActionCard(
                                            icon = Icons.Rounded.PlaylistAdd,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = textContext.getString(R.string.set_import),
                                            subtitle = textContext.getString(R.string.set_import_sub),
                                            onClick = onOpenExternalImport,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "spotify.import"),
                                        )
                                        2 -> SettingsToggleCard(
                                            icon = Icons.Rounded.VideoLibrary,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = textContext.getString(R.string.set_canvas),
                                            subtitle = textContext.getString(R.string.set_canvas_sub),
                                            checked = spotifyCanvasEnabled,
                                            onCheckedChange = viewModel::setSpotifyCanvasEnabled,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "spotify.canvas"),
                                        )
                                        3 -> SettingsToggleCard(
                                            icon = Icons.Rounded.Star,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = textContext.getString(R.string.set_prefer_canvas),
                                            subtitle = textContext.getString(R.string.set_prefer_canvas_sub),
                                            checked = spotifyPreferCanvas,
                                            onCheckedChange = viewModel::setSpotifyPreferCanvas,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "spotify.prefer_canvas"),
                                        )
                                        4 -> SettingsToggleCard(
                                            icon = Icons.Rounded.Sync,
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
                                            textContext.getString(R.string.set_clarity_row, (stringResource(misc.recommendationSource.titleRes)).toString(), (stringResource(misc.recommendationSource.subtitleRes)).toString())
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
                                SectionLabel(textContext.getString(R.string.set_session_token))
                                SettingsGroup(rowCount = 1) { _, position ->
                                    SettingsActionCard(
                                        icon = Icons.Rounded.Key,
                                        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        title = textContext.getString(R.string.set_token),
                                        subtitle = textContext.getString(R.string.set_token_sub),
                                        onClick = onOpenSpotifyTokenImport,
                                        position = position,
                                        isHighlighted = (highlightedSettingId == "spotify.token"),
                                    )
                                }
                            }
                        }
                    }

                    SettingsTab.SCROBBLERS -> {
                        if (scrobblerPage == null) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SectionLabel(textContext.getString(R.string.common_statistics))
                                    SettingsGroup(rowCount = 1) { _, position ->
                                        val providerSubtitle = when (activeStatsProvider) {
                                            com.lastwave.app.ui.home.HomeStatsSource.LOCAL -> activeStatsProvider.label
                                            com.lastwave.app.ui.home.HomeStatsSource.LAST_FM ->
                                                if (session.username.isNotBlank()) textContext.getString(R.string.set_clarity_row, (activeStatsProvider.label).toString(), (session.username).toString())
                                                else activeStatsProvider.label
                                            com.lastwave.app.ui.home.HomeStatsSource.LISTENBRAINZ ->
                                                if (listenBrainzAccount.user.isNotBlank()) textContext.getString(R.string.set_clarity_row, (activeStatsProvider.label).toString(), (listenBrainzAccount.user).toString())
                                                else activeStatsProvider.label
                                            com.lastwave.app.ui.home.HomeStatsSource.LIBREFM ->
                                                if (libreFmAccount.user.isNotBlank()) textContext.getString(R.string.set_clarity_row, (activeStatsProvider.label).toString(), (libreFmAccount.user).toString())
                                                else activeStatsProvider.label
                                        }
                                        SettingsActionCard(
                                            icon = Icons.Rounded.BarChart,
                                            iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            title = textContext.getString(R.string.set_stats_provider),
                                            subtitle = providerSubtitle,
                                            onClick = { showStatsProviderDialog = true },
                                            position = position,
                                            isHighlighted = highlightedSettingId == "scrobblers.stats_provider",
                                        )
                                    }
                                }
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SectionLabel(stringResource(R.string.set_cat_scrobblers))
                                    SettingsGroup(rowCount = ScrobblerSettingsPage.entries.size) { index, position ->
                                        val page = ScrobblerSettingsPage.entries[index]
                                        val account = when (page) {
                                            ScrobblerSettingsPage.LIBREFM -> libreFmAccount
                                            ScrobblerSettingsPage.LISTENBRAINZ -> listenBrainzAccount
                                            ScrobblerSettingsPage.LASTFM, ScrobblerSettingsPage.TRANSFER -> null
                                        }
                                        val connected = account?.connected ?: isLastFmConnected
                                        val username = account?.user ?: session.username
                                        val updating = if (page.service != null) scrobblerConnections[page.service]?.busy == true else lastFmConnecting
                                        SettingsActionCard(
                                            icon = when (page) {
                                                ScrobblerSettingsPage.LASTFM -> QualityGlyphs.LastFm
                                                ScrobblerSettingsPage.LISTENBRAINZ -> SettingsServiceGlyphs.ListenBrainz
                                                ScrobblerSettingsPage.LIBREFM -> Icons.Rounded.Album
                                                ScrobblerSettingsPage.TRANSFER -> Icons.Rounded.SwapHoriz
                                            },
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = page.title,
                                            subtitle = when {
                                                page == ScrobblerSettingsPage.TRANSFER -> textContext.getString(R.string.set_import_lastfm_sub)
                                                updating -> stringResource(R.string.set_scrobbler_connecting, page.title)
                                                connected && username.isNotBlank() -> stringResource(R.string.set_scrobbler_connected, username)
                                                connected -> stringResource(R.string.pl_yt_connected)
                                                else -> stringResource(R.string.set_scrobbler_not_connected)
                                            },
                                            onClick = { activeScrobbler = page },
                                            position = position,
                                        )
                                    }
                                }
                            }
                        } else {
                            item {
                                when (scrobblerPage) {
                                    ScrobblerSettingsPage.LIBREFM -> {
                                        ScrobblerIntegrationCard(
                                            service = ExtraService.LIBREFM,
                                            account = libreFmAccount,
                                            connection = scrobblerConnections[ExtraService.LIBREFM] ?: ScrobblerConnectionState(),
                                            isHighlighted = highlightedSettingId == "librefm.connect",
                                            onConnect = viewModel::connectLibreFm,
                                            onDisconnect = { viewModel.disconnectScrobbler(ExtraService.LIBREFM) },
                                        )
                                    }
                                    ScrobblerSettingsPage.LISTENBRAINZ -> {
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
                                    }
                                    ScrobblerSettingsPage.TRANSFER -> {
                                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                            TakeoutHistoryImportCard(
                                                isHighlighted = highlightedSettingId == "takeout.history_import",
                                            )
                                            LastFmTransferCard(
                                                listenBrainz = listenBrainzAccount,
                                                onConnectListenBrainz = { activeScrobbler = ScrobblerSettingsPage.LISTENBRAINZ },
                                            )
                                        }
                                    }
                                    ScrobblerSettingsPage.LASTFM -> {
                                        LastFmIntegrationCard(
                                            isConnected = isLastFmConnected,
                                            username = session.username,
                                            avatarUrl = avatarUrl,
                                            connecting = lastFmConnecting,
                                            awaitingApproval = lastFmAuthUrl != null,
                                            hasApiKey = hasApiKey,
                                            keyRejected = lastFmKeyRejected,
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
                                    }
                                }
                            }
                        }
                    }

                    SettingsTab.LIBRARY -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionLabel(textContext.getString(R.string.set_home_and_organization))
                                SettingsGroup(rowCount = 2) { index, position ->
                                    when (index) {
                                        0 -> SettingsActionCard(
                                            icon = Icons.Rounded.Dashboard,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.settings_home_sections),
                                            subtitle = run {
                                                val hidden = misc.hiddenHomeSections + misc.ytMusicHiddenSections.map { "yt:$it" }
                                                stringResource(R.string.home_sections_visible, visibleHomeSectionCount(hidden), ALL_DEFAULT_UNIVERSAL_SECTIONS.size)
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
                                            icon = Icons.Rounded.MoveToInbox,
                                            iconContainer = MaterialTheme.colorScheme.primaryContainer,
                                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            title = stringResource(R.string.set_import_yt),
                                            subtitle = stringResource(R.string.set_import_yt_sub),
                                            onClick = onOpenYouTubeImport,
                                            position = position,
                                            isHighlighted = (highlightedSettingId == "library.import_yt"),
                                        )
                                        1 -> SettingsActionCard(
                                            icon = Icons.Rounded.Link,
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
                            SettingsTransferGroup(highlightedSettingId) { action ->
                                context.startActivity(android.content.Intent(context, SettingsFileActivity::class.java)
                                    .setAction(action))
                            }
                        }

                        item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel(stringResource(R.string.settings_section_backup))
                    SettingsGroup(rowCount = 2) { index, position ->
                        when (index) {
                            0 -> SettingsActionCard(
                                icon = Icons.Rounded.Save,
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
                                icon = Icons.Rounded.Restore,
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
                    var crashReporting by remember { mutableStateOf(com.lastwave.app.diagnostics.SentryReporting.isEnabled(context)) }
                    SettingsGroup(rowCount = 5) { index, position ->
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
                                icon = Icons.Rounded.Forum,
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
                                icon = Icons.Rounded.Widgets,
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
                                icon = Icons.Rounded.Troubleshoot,
                                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                title = stringResource(R.string.settings_diagnostics),
                                subtitle = stringResource(R.string.settings_diagnostics_sub),
                                onClick = { viewModel.exportDiagnostics() },
                                position = position,
                                isHighlighted = (highlightedSettingId == "about.diagnostics"),
                            )
                            4 -> SettingsToggleCard(
                                icon = Icons.Rounded.BugReport,
                                iconContainer = MaterialTheme.colorScheme.errorContainer,
                                iconTint = MaterialTheme.colorScheme.onErrorContainer,
                                title = stringResource(R.string.settings_crash_reporting),
                                subtitle = stringResource(R.string.reporting_summary),
                                detailDescription = stringResource(R.string.settings_crash_reporting_sub) + "\n\n" +
                                    stringResource(R.string.settings_usage_statistics_note),
                                checked = crashReporting,
                                onCheckedChange = { enabled ->
                                    crashReporting = enabled
                                    com.lastwave.app.diagnostics.SentryReporting.setEnabled(context, enabled)
                                },
                                position = position,
                                isHighlighted = (highlightedSettingId == "about.crash_reporting"),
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
                                        text = textContext.getString(R.string.set_update_available),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        text = textContext.getString(R.string.update_install_ready, (updateInfo.latestVersion).toString()),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    )
                                }
                                Surface(
                                    shape = SkinCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                ) {
                                    Text(
                                        text = textContext.getString(R.string.update),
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
                                icon = Icons.Rounded.SystemUpdate,
                                iconContainer = if (updateInfo.isUpdateAvailable) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                iconTint = if (updateInfo.isUpdateAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                                title = if (updateInfo.isUpdateAvailable) textContext.getString(R.string.set_update_ready_value, (updateInfo.latestVersion).toString()) else textContext.getString(R.string.settings_check_updates),
                                subtitle = when {
                                    updateInfo.isChecking -> textContext.getString(R.string.set_checking_github_releases)
                                    updateInfo.isUpdateAvailable -> {
                                        val fileName = updateInfo.downloadFileName
                                        if (!fileName.isNullOrBlank()) textContext.getString(R.string.set_tap_to_download_value, (fileName).toString()) else textContext.getString(R.string.set_tap_to_download_new_version)
                                    }
                                    !updateInfo.message.isNullOrBlank() -> updateInfo.message.orEmpty()
                                    else -> textContext.getString(R.string.set_current_version_value, (appVersionName(context)).toString())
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
                    SectionLabel(textContext.getString(R.string.set_more_from_us))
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
        if (useAnimatedContent) {
            AnimatedContent(
                targetState = pageTab to pageScrobbler,
                transitionSpec = {
                    if (skipNextTabTransition) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val (initialTab, initialScrobbler) = initialState
                        val (targetTab, targetScrobbler) = targetState
                        val isForward = (initialTab == null && targetTab != null) ||
                            (initialTab == SettingsTab.CONNECTORS && targetTab in connectorSettingsTabs) ||
                            (initialTab == SettingsTab.SCROBBLERS && targetTab == SettingsTab.SCROBBLERS && initialScrobbler == null && targetScrobbler != null) ||
                            (initialTab == SettingsTab.APPEARANCE && (targetTab == SettingsTab.LYRICS || targetTab == SettingsTab.NOW_PLAYING || targetTab == SettingsTab.ACCENT))
                        val isBack = (initialTab != null && targetTab == null) ||
                            (initialTab in connectorSettingsTabs && targetTab == SettingsTab.CONNECTORS) ||
                            (initialTab == SettingsTab.SCROBBLERS && targetTab == SettingsTab.SCROBBLERS && initialScrobbler != null && targetScrobbler == null) ||
                            ((initialTab == SettingsTab.LYRICS || initialTab == SettingsTab.NOW_PLAYING || initialTab == SettingsTab.ACCENT) && targetTab == SettingsTab.APPEARANCE)
                        fun tabDepth(tab: SettingsTab?, scrobbler: ScrobblerSettingsPage?): Float = when {
                            tab == null -> 0f
                            tab == SettingsTab.LYRICS || tab == SettingsTab.NOW_PLAYING || tab == SettingsTab.ACCENT -> 2f
                            tab in connectorSettingsTabs -> 2f
                            tab == SettingsTab.SCROBBLERS && scrobbler != null -> 3f
                            else -> 1f
                        }
                        if (isForward) {
                            ExpressiveMotion.forwardEnter().togetherWith(ExpressiveMotion.forwardExit()).apply {
                                targetContentZIndex = tabDepth(targetTab, targetScrobbler)
                            }
                        } else if (isBack) {
                            ExpressiveMotion.backEnter().togetherWith(ExpressiveMotion.backExit()).apply {
                                targetContentZIndex = tabDepth(targetTab, targetScrobbler)
                            }
                        } else {
                            fadeIn(ExpressiveMotion.effectsFast()).togetherWith(fadeOut(ExpressiveMotion.effectsFast()))
                        }
                    }
                },
                label = "SettingsTabTransition",
                modifier = Modifier.fillMaxSize(),
            ) { (tab, scrobblerPage) ->
                renderTab(tab, scrobblerPage)
            }
        } else {
            renderTab(pageTab, pageScrobbler)
        }
        }
        }
        }
        }
        }
        // One handler stays registered across root, tabs, search and scrobblers.
        // Only leaving the root may reveal/commit the underlying shell. BackPreview
        // isolates the destination dispatcher and applies blur to that layer only.
        // Hold the destination through the two commit frames, even after
        // changing the tab. The preview never becomes a second active page.
        var lockedParent by remember { mutableStateOf<Pair<SettingsTab?, ScrobblerSettingsPage?>?>(null) }
        val destination = lockedParent ?: parent.takeIf { innerBackEnabled }
        val rootProgress = LocalPredictiveBackProgressSink.current
        val rootCommit = LocalPredictiveBackCommitSink.current
        CompositionLocalProvider(
            LocalPredictiveBackProgressSink provides if (innerBackEnabled) null else rootProgress,
            LocalPredictiveBackCommitSink provides if (innerBackEnabled) null else rootCommit,
        ) {
            PredictiveBackScreen(
                backgroundColor = Color.Transparent,
                cardBackgroundColor = MaterialTheme.colorScheme.background,
                resetKey = layer,
                onProgress = { p ->
                    if (p == 0f) lockedParent = null
                    else if (lockedParent == null && innerBackEnabled) lockedParent = parent
                },
                preview = if (destination != null) ({
                    SettingsPageBody(destination.first, destination.second, false, {}, false)
                }) else null,
                onPredictiveCommit = { skipNextTabTransition = innerBackEnabled },
                onBack = handleBack,
            ) {
                SettingsPageBody(activeTab, activeScrobbler, true, handleBack, true)
            }
        }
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

    if (showStatsProviderDialog) {
        StatsProviderDialog(
            current = activeStatsProvider,
            lastFmConnected = lastFmStatsReady,
            lastFmUsername = session.username,
            listenBrainzConnected = listenBrainzAccount.connected,
            listenBrainzUsername = listenBrainzAccount.user,
            libreFmConnected = libreFmAccount.connected,
            libreFmUsername = libreFmAccount.user,
            onSelect = { source ->
                viewModel.setStatsProvider(source.name)
                showStatsProviderDialog = false
            },
            onDismiss = { showStatsProviderDialog = false },
        )
    }

    // -- Spotify disconnect confirm --
    if (showSpotifyDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showSpotifyDisconnectConfirm = false },
            title = { Text(textContext.getString(R.string.set_disconnect_spotify)) },
            text = { Text(textContext.getString(R.string.spotify_disconnect_confirm)) },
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
            title = { Text(if (isPlaylistMirror) textContext.getString(R.string.set_sync_playlist_json) else textContext.getString(R.string.set_restore_backup)) },
            text = {
                Text(
                    if (isPlaylistMirror) {
                        textContext.getString(R.string.pl_merge_confirm, (state.pendingRestorePlaylistCount ?: 0).toString())
                    } else {
                        textContext.getString(R.string.set_backup_replace_confirmation, (state.pendingRestorePlaylistCount ?: 0).toString())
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
        val languages = AppLanguage.SELECTABLE
        ExpressiveModalSheet(
            title = stringResource(R.string.settings_language_dialog_title),
            icon = Icons.Rounded.Language,
            onDismiss = { showLanguageDialog = false },
            scrollable = true,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ExpressiveSegmentedGroup {
                    languages.forEachIndexed { index, language ->
                        val isSelected = language == selectedLanguage
                        val flag = when (language) {
                            AppLanguage.ENGLISH -> "🇺🇸"
                            AppLanguage.TURKISH -> "🇹🇷"
                            AppLanguage.CHINESE_SIMPLIFIED -> "🇨🇳"
                            AppLanguage.RUSSIAN -> "🇷🇺"
                            AppLanguage.PORTUGUESE_BRAZIL -> "🇧🇷"
                            AppLanguage.SPANISH -> "🇪🇸"
                            AppLanguage.INDONESIAN -> "🇮🇩"
                            AppLanguage.HINDI, AppLanguage.BENGALI -> "🇮🇳"
                            AppLanguage.GERMAN -> "🇩🇪"
                            AppLanguage.FRENCH -> "🇫🇷"
                            AppLanguage.ITALIAN -> "🇮🇹"
                            AppLanguage.JAPANESE -> "🇯🇵"
                            AppLanguage.KOREAN -> "🇰🇷"
                            AppLanguage.ARABIC -> "🇸🇦"
                            AppLanguage.VIETNAMESE -> "🇻🇳"
                            else -> "🌐"
                        }
                        ExpressiveSegmentedOptionRow(
                            selected = isSelected,
                            position = groupPositionFor(index, languages.size),
                            title = language.nativeDisplayName(),
                            leadingContent = {
                                if (language == AppLanguage.SYSTEM) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Android,
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            flag,
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                }
                            },
                            onClick = { selectedLanguage = language },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalButton(
                        onClick = { showLanguageDialog = false },
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text(
                            stringResource(R.string.common_cancel),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Button(
                        onClick = {
                            viewModel.setAppLanguage(selectedLanguage)
                            showLanguageDialog = false
                        },
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text(
                            stringResource(android.R.string.ok),
                            fontWeight = FontWeight.Bold,
                        )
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
                        textContext.getString(R.string.auth_lastfm_password_privacy_sub),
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

    if (showJamSheet) {
        LastWaveJamSheet(
            viewModel = jamViewModel,
            onDismiss = { showJamSheet = false },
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

    if (showNowPlayingDesignDialog) {
        NowPlayingDesignDialog(
            current = misc.nowPlayingDesign.resolved(theme?.iosTheme == true),
            onSelect = {
                viewModel.setNowPlayingDesign(it)
                showNowPlayingDesignDialog = false
            },
            onDismiss = { showNowPlayingDesignDialog = false },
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

    if (showBitPerfectDriverDialog) {
        BitPerfectDriverDialog(
            current = bitPerfectDriver,
            onSelect = { driver ->
                if (pendingEnableBitPerfect) {
                    viewModel.enableBitPerfectWithDriver(driver)
                } else {
                    viewModel.setBitPerfectDriver(driver)
                }
                pendingEnableBitPerfect = false
                showBitPerfectDriverDialog = false
            },
            onDismiss = {
                pendingEnableBitPerfect = false
                showBitPerfectDriverDialog = false
            },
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

    if (showQualityDialog) {
        val tiers = listOfNotNull(
            Triple(
                CELLULAR_QUALITY_AUTO,
                textContext.getString(R.string.video_quality_auto),
                textContext.getString(R.string.set_auto_quality_sub) to "AUTO",
            ).takeIf { editingCellularQuality },
            Triple(28, "Dolby Atmos", textContext.getString(R.string.set_spatial_audio_sub) to "ATMOS"),
            Triple(27, textContext.getString(R.string.set_hi_res_lossless), textContext.getString(R.string.dl_hires_quality_sub) to "HI-RES"),
            Triple(6, textContext.getString(R.string.menu_quality_cd), "16-bit / 44.1 kHz • Lossless FLAC" to "CD"),
            Triple(5, textContext.getString(R.string.set_standard_quality), textContext.getString(R.string.set_up_to_320_kbps_mp3_aac) to "320 kbps"),
            Triple(-1, textContext.getString(R.string.settings_section_youtube), "128-256 kbps • YouTube Music AAC / Opus stream" to "YOUTUBE"),
            Triple(4, textContext.getString(R.string.menu_quality_saver), textContext.getString(R.string.set_data_saver_sub) to "DATA SAVER"),
        )
        val selectedQuality = if (editingCellularQuality) misc.cellularStreamingQuality else misc.wifiStreamingQuality
        ExpressiveQualityPickerSheet(
            title = if (editingCellularQuality) textContext.getString(R.string.set_mobile_quality) else textContext.getString(R.string.set_wifi_streaming_quality_label),
            subtitle = textContext.getString(R.string.set_quality_hint),
            note = textContext.getString(R.string.set_streaming_quality_fallback_sub),
            icon = Icons.Rounded.HighQuality,
            tiers = tiers,
            selectedId = selectedQuality,
            onSelect = { qualityId ->
                if (editingCellularQuality) {
                    viewModel.setCellularStreamingQuality(qualityId)
                } else {
                    viewModel.setWifiStreamingQuality(qualityId)
                }
                showQualityDialog = false
            },
            onDismiss = { showQualityDialog = false },
        )
    }

    if (showHiResStartDialog) {
        val modes = com.lastwave.app.data.local.HiResStart.entries
        ExpressiveModalSheet(
            title = textContext.getString(R.string.set_auto_upgrade_hi_res),
            icon = Icons.Rounded.HighQuality,
            onDismiss = { showHiResStartDialog = false },
        ) {
            ExpressiveSegmentedGroup {
                modes.forEachIndexed { index, mode ->
                    ExpressiveSegmentedOptionRow(
                        selected = misc.hiResStart == mode,
                        position = groupPositionFor(index, modes.size),
                        title = mode.title,
                        subtitle = mode.subtitle,
                        onClick = {
                            viewModel.setHiResStart(mode)
                            showHiResStartDialog = false
                        },
                    )
                }
            }
        }
    }

    if (showDownloadQualityDialog || showAutoSaveQualityDialog) {
        val isAutoSavePicker = showAutoSaveQualityDialog
        val pickerTiers = listOf(
            if (isAutoSavePicker) {
                Triple(
                    DOWNLOAD_QUALITY_MATCH_PLAYING,
                    stringResource(R.string.settings_auto_save_liked_quality_match),
                    stringResource(R.string.settings_auto_save_liked_quality_match_sub) to "AUTO",
                )
            } else {
                Triple(
                    DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME,
                    stringResource(R.string.settings_download_quality_select),
                    textContext.getString(R.string.dl_quality_ask_sub) to "SELECT",
                )
            },
            Triple(28, "Dolby Atmos", textContext.getString(R.string.set_spatial_audio_sub) to "ATMOS"),
            Triple(27, textContext.getString(R.string.set_hi_res_audio_max), textContext.getString(R.string.dl_studio_quality_sub) to "24-BIT / 192k"),
            Triple(7, textContext.getString(R.string.set_hi_res_audio), "24-bit / 96 kHz • Studio FLAC" to "24-BIT / 96k"),
            Triple(6, textContext.getString(R.string.menu_quality_cd), "16-bit / 44.1 kHz • Bit-Exact CD FLAC" to "16-BIT / 44.1k"),
            Triple(5, textContext.getString(R.string.set_standard_quality), textContext.getString(R.string.settings_download_quality_standard_sub) to "320 kbps"),
            Triple(4, textContext.getString(R.string.menu_quality_saver), "96 kbps • High Efficiency AAC" to "96 kbps"),
            Triple(-1, textContext.getString(R.string.settings_section_youtube), "128-256 kbps • YouTube Music AAC / Opus stream" to "YOUTUBE"),
        )
        val activeSelectedQuality = if (isAutoSavePicker) misc.autoSaveLikedQuality else misc.downloadQuality
        ExpressiveQualityPickerSheet(
            title = if (isAutoSavePicker) {
                stringResource(R.string.settings_auto_save_liked_quality)
            } else {
                textContext.getString(R.string.settings_download_quality)
            },
            subtitle = if (isAutoSavePicker) {
                stringResource(R.string.settings_auto_save_liked_quality_sub)
            } else {
                textContext.getString(R.string.set_download_format_sub)
            },
            note = textContext.getString(R.string.set_download_quality_fallback_sub),
            icon = Icons.Rounded.CloudDownload,
            tiers = pickerTiers,
            selectedId = activeSelectedQuality,
            onSelect = { qualityId ->
                if (isAutoSavePicker) {
                    viewModel.setAutoSaveLikedQuality(qualityId)
                    showAutoSaveQualityDialog = false
                } else {
                    viewModel.setDownloadQuality(qualityId)
                    showDownloadQualityDialog = false
                }
            },
            onDismiss = {
                showDownloadQualityDialog = false
                showAutoSaveQualityDialog = false
            },
        )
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
                SkinCard(
                    shape = SkinCornerShape(28.dp),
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
                                shape = SkinCornerShape(12.dp),
                                color = if (emphasized) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                            ) {
                                Text(
                                    text = detail.value ?: if (detail.checked == true) textContext.getString(R.string.set_enabled) else textContext.getString(R.string.set_disabled),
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
                            Text(textContext.getString(R.string.common_close), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressiveQualityPickerSheet(
    title: String,
    subtitle: String,
    note: String,
    icon: ImageVector,
    tiers: List<Triple<Int, String, Pair<String, String>>>,
    selectedId: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ExpressiveModalSheet(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onDismiss = onDismiss,
        scrollable = true,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
            ExpressiveSegmentedGroup {
                tiers.forEachIndexed { index, (qualityId, tierTitle, meta) ->
                    val (tierSubtitle, badge) = meta
                    ExpressiveSegmentedOptionRow(
                        selected = selectedId == qualityId,
                        position = groupPositionFor(index, tiers.size),
                        title = tierTitle,
                        subtitle = tierSubtitle,
                        badge = badge,
                        onClick = { onSelect(qualityId) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsTransferGroup(highlightedId: String?, launch: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(stringResource(R.string.settings_transfer_section))
        SettingsGroup(rowCount = 2) { index, position ->
            val share = index == 0
            SettingsActionCard(
                icon = if (share) Icons.Rounded.Share else Icons.Rounded.FileDownload,
                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                title = stringResource(if (share) R.string.settings_share_preferences else R.string.settings_import_preferences),
                subtitle = stringResource(if (share) R.string.settings_share_preferences_sub else R.string.settings_import_preferences_sub),
                position = position,
                isHighlighted = highlightedId == (if (share) "settings.share" else "settings.import"),
                onClick = { launch(if (share) SettingsFileActivity.EXPORT else SettingsFileActivity.IMPORT) },
            )
        }
    }
}

@Composable
internal fun HapticFeedbackSetting(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    position: GroupPosition = GroupPosition.SINGLE,
    highlighted: Boolean = false,
) {
    SettingsToggleCard(
        icon = Icons.Rounded.Vibration,
        iconContainer = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
        title = stringResource(R.string.settings_ui_haptics),
        subtitle = stringResource(R.string.settings_ui_haptics_sub),
        checked = checked,
        onCheckedChange = onCheckedChange,
        position = position,
        isHighlighted = highlighted,
    )
}
