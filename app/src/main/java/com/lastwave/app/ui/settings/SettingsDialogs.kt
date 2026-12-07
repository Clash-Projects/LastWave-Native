package com.lastwave.app.ui.settings

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.input.pointer.pointerInput
import com.lastwave.app.data.local.SeekbarStyle
import com.lastwave.app.ui.player.WaveformSlider
import com.lastwave.app.ui.player.WavyProgressTrack
import kotlin.math.PI
import kotlin.math.sin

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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Vibration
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
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.SpeakerPhone
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Language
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import kotlin.math.roundToInt
import kotlin.math.roundToLong


/**
 * Bottom sheet to pick from 8 experimental lyrics animation physics profiles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsProviderDialog(
    current: LyricsProvider,
    onSelect: (LyricsProvider) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_lyrics_provider)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.settings_lyrics_provider_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                LyricsProvider.entries.forEach { provider ->
                    val selected = provider == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(provider) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = { onSelect(provider) })
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                androidx.compose.ui.res.stringResource(provider.titleRes),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            )
                            Text(
                                androidx.compose.ui.res.stringResource(provider.subtitleRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_done)) }
        },
    )
}

@Composable
internal fun LyricsAutoHideDialog(
    currentSeconds: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.set_lyrics_autohide_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.set_lyrics_autohide_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                SettingsRadioOption(
                    label = stringResource(R.string.set_lyrics_autohide_never),
                    selected = currentSeconds == 0,
                    onClick = { onSelect(0) },
                )
                for (seconds in 2..10) {
                    SettingsRadioOption(
                        label = stringResource(R.string.set_lyrics_autohide_seconds, seconds),
                        selected = currentSeconds == seconds,
                        onClick = { onSelect(seconds) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_done)) }
        },
    )
}

@Composable
internal fun RecommendationSourceDialog(
    current: RecommendationSource,
    spotifyConnected: Boolean,
    onSelect: (RecommendationSource) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_recommendations_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.settings_recommendations_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                RecommendationSource.entries.forEach { source ->
                    val needsSpotify = source == RecommendationSource.SPOTIFY && !spotifyConnected
                    SettingsRadioOption(
                        label = stringResource(source.titleRes),
                        selected = source == current,
                        onClick = { if (!needsSpotify) onSelect(source) },
                        enabled = !needsSpotify,
                        subtitle = if (needsSpotify) {
                            stringResource(R.string.settings_recommendations_connect_first)
                        } else {
                            stringResource(source.subtitleRes)
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_done)) }
        },
    )
}

@Composable
internal fun StatsProviderDialog(
    current: com.lastwave.app.ui.home.HomeStatsSource,
    lastFmConnected: Boolean,
    lastFmUsername: String,
    listenBrainzConnected: Boolean,
    listenBrainzUsername: String,
    libreFmConnected: Boolean,
    libreFmUsername: String,
    onSelect: (com.lastwave.app.ui.home.HomeStatsSource) -> Unit,
    onDismiss: () -> Unit,
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(localizationContext.getString(com.lastwave.app.R.string.ui_statistics_provider)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    localizationContext.getString(com.lastwave.app.R.string.ui_choose_which_source_powers_the_statistics_tab),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                val options = listOf(
                    Triple(
                        com.lastwave.app.ui.home.HomeStatsSource.LOCAL,
                        true,
                        "Plays recorded on this device",
                    ),
                    Triple(
                        com.lastwave.app.ui.home.HomeStatsSource.LAST_FM,
                        lastFmConnected,
                        if (lastFmConnected) com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.set_scrobbler_connected, (lastFmUsername).toString()) else "Connect Last.fm below to use",
                    ),
                    Triple(
                        com.lastwave.app.ui.home.HomeStatsSource.LISTENBRAINZ,
                        listenBrainzConnected,
                        if (listenBrainzConnected) com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.set_scrobbler_connected, (listenBrainzUsername).toString()) else "Connect ListenBrainz below to use",
                    ),
                    Triple(
                        com.lastwave.app.ui.home.HomeStatsSource.LIBREFM,
                        libreFmConnected,
                        if (libreFmConnected) com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.set_scrobbler_connected, (libreFmUsername).toString()) else "Connect Libre.fm below to use",
                    ),
                )
                options.forEach { (source, enabled, subtitle) ->
                    SettingsRadioOption(
                        label = androidx.compose.ui.res.stringResource(source.labelRes),
                        selected = source == current,
                        onClick = { if (enabled) onSelect(source) },
                        enabled = enabled,
                        subtitle = subtitle,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_done)) }
        },
    )
}

@Composable
internal fun SettingsRadioOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun TranslationLanguageDialog(
    current: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = remember { Locale.getDefault() }
    val languages = remember { TRANSLATION_LANGUAGES }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.set_translation_language_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.set_translation_language_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                SettingsRadioOption(
                    label = stringResource(R.string.set_translation_language_app),
                    selected = current.isBlank(),
                    onClick = { onSelect("") },
                )
                for (language in languages) {
                    SettingsRadioOption(
                        label = translationLanguageName(language.code, locale),
                        selected = current.equals(language.code, ignoreCase = true),
                        onClick = { onSelect(language.code) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_done)) }
        },
    )
}

/**
 * Modal style-selector dialog modeled after Resonix's player slider style chooser.
 * Allows choosing between Default (Material You), Wavy (fluid multi-layer waves),
 * and Waveform (Samsung One UI 6 waveform slider).
 *
 * Previews are live and interactive: users can scrub and test each slider style
 * directly in its card before applying their selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeekbarStyleDialog(
    current: SeekbarStyle,
    onSelect: (SeekbarStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedStyle by remember(current) { mutableStateOf(current) }
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary

    BasicAlertDialog(
        onDismissRequest = onDismiss,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_seekbar_style),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(18.dp))

                // Top row: 2 cards side by side (Default and Wavy)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SeekbarStyleLiveCard(
                        style = SeekbarStyle.DEFAULT,
                        title = stringResource(R.string.settings_seekbar_style_default),
                        selected = selectedStyle == SeekbarStyle.DEFAULT,
                        onSelect = { selectedStyle = SeekbarStyle.DEFAULT },
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        tertiaryColor = tertiaryColor,
                        modifier = Modifier.weight(1f),
                    )
                    SeekbarStyleLiveCard(
                        style = SeekbarStyle.WAVY,
                        title = stringResource(R.string.settings_seekbar_style_wavy),
                        selected = selectedStyle == SeekbarStyle.WAVY,
                        onSelect = { selectedStyle = SeekbarStyle.WAVY },
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        tertiaryColor = tertiaryColor,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Bottom row: 1 card centered (Waveform)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    SeekbarStyleLiveCard(
                        style = SeekbarStyle.WAVEFORM,
                        title = stringResource(R.string.settings_seekbar_style_waveform),
                        selected = selectedStyle == SeekbarStyle.WAVEFORM,
                        onSelect = { selectedStyle = SeekbarStyle.WAVEFORM },
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        tertiaryColor = tertiaryColor,
                        modifier = Modifier.fillMaxWidth(0.70f),
                    )
                }

                Spacer(Modifier.height(20.dp))

                // Action buttons: Cancel and Apply
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSelect(selectedStyle)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.common_apply),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeekbarStyleLiveCard(
    style: SeekbarStyle,
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    val borderWidth = if (selected) 2.dp else 1.dp
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.20f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .border(borderWidth, borderColor, RoundedCornerShape(20.dp))
            .background(containerColor)
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (style) {
                SeekbarStyle.DEFAULT -> {
                    LiveDefaultSeekbarPreview(
                        onSelect = onSelect,
                        primaryColor = primaryColor,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    )
                }
                SeekbarStyle.WAVY -> {
                    LiveWavySeekbarPreview(
                        onSelect = onSelect,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        tertiaryColor = tertiaryColor,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    )
                }
                SeekbarStyle.WAVEFORM -> {
                    LiveWaveformSeekbarPreview(
                        onSelect = onSelect,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        tertiaryColor = tertiaryColor,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun LiveDefaultSeekbarPreview(
    onSelect: () -> Unit,
    primaryColor: Color,
    modifier: Modifier = Modifier,
) {
    var fraction by remember { mutableFloatStateOf(0.48f) }
    var isDragging by remember { mutableStateOf(false) }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSelect()
                    if (size.width > 0) {
                        fraction = (offset.x / size.width).coerceIn(0f, 1f)
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        onSelect()
                        isDragging = true
                        if (size.width > 0) {
                            fraction = (offset.x / size.width).coerceIn(0f, 1f)
                        }
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { _, dragAmount ->
                        if (size.width > 0) {
                            fraction = (fraction + dragAmount / size.width).coerceIn(0f, 1f)
                        }
                    }
                )
            }
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val centerY = h / 2f

        val trackH = 8.dp.toPx()
        val cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
        val thumbW = 4.dp.toPx()
        val thumbH = 26.dp.toPx()
        val thumbClearance = 4.dp.toPx()

        val thumbCenterX = (fraction * w).coerceIn(thumbW / 2f, w - thumbW / 2f)
        val activeEndX = (thumbCenterX - thumbW / 2f - thumbClearance).coerceAtLeast(0f)
        val inactiveStartX = (thumbCenterX + thumbW / 2f + thumbClearance).coerceAtMost(w)

        // Inactive track capsule
        if (inactiveStartX < w) {
            drawRoundRect(
                color = primaryColor.copy(alpha = 0.22f),
                topLeft = Offset(inactiveStartX, centerY - trackH / 2f),
                size = Size(w - inactiveStartX, trackH),
                cornerRadius = cornerRadius,
            )
        }
        // Active track capsule
        if (activeEndX > 0f) {
            drawRoundRect(
                color = primaryColor,
                topLeft = Offset(0f, centerY - trackH / 2f),
                size = Size(activeEndX, trackH),
                cornerRadius = cornerRadius,
            )
        }
        // Small endpoint marker
        val endpointX = w - trackH / 2f
        if (inactiveStartX < endpointX) {
            drawCircle(
                color = primaryColor.copy(alpha = 0.85f),
                radius = 1.8.dp.toPx(),
                center = Offset(endpointX, centerY)
            )
        }
        // Tall vertical pill thumb
        drawRoundRect(
            color = primaryColor,
            topLeft = Offset(thumbCenterX - thumbW / 2f, centerY - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
        )
    }
}

@Composable
private fun LiveWavySeekbarPreview(
    onSelect: () -> Unit,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    modifier: Modifier = Modifier,
) {
    var fraction by remember { mutableFloatStateOf(0.52f) }
    var isDragging by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSelect()
                    if (size.width > 0) {
                        fraction = (offset.x / size.width).coerceIn(0f, 1f)
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        onSelect()
                        isDragging = true
                        if (size.width > 0) {
                            fraction = (offset.x / size.width).coerceIn(0f, 1f)
                        }
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { _, dragAmount ->
                        if (size.width > 0) {
                            fraction = (fraction + dragAmount / size.width).coerceIn(0f, 1f)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        WavyProgressTrack(
            fraction = { fraction },
            isPlaying = true,
            dragging = isDragging,
            isTranslucent = false,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            tertiaryColor = tertiaryColor,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun LiveWaveformSeekbarPreview(
    onSelect: () -> Unit,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    modifier: Modifier = Modifier,
) {
    var fraction by remember { mutableFloatStateOf(0.50f) }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        WaveformSlider(
            value = fraction,
            valueRange = 0f..1f,
            onValueChange = {
                onSelect()
                fraction = it
            },
            onValueChangeFinished = {},
            isPlaying = true,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            tertiaryColor = tertiaryColor,
            isTranslucent = false,
            trackHeight = 44.dp,
            enabled = true,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
internal fun NowPlayingBackgroundDialog(
    current: com.lastwave.app.data.local.NowPlayingBackgroundStyle,
    onSelect: (com.lastwave.app.data.local.NowPlayingBackgroundStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(localizationContext.getString(com.lastwave.app.R.string.settings_now_playing_background)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                com.lastwave.app.data.local.NowPlayingBackgroundStyle.entries.forEach { style ->
                    SettingsRadioOption(
                        label = androidx.compose.ui.res.stringResource(style.titleRes),
                        subtitle = androidx.compose.ui.res.stringResource(style.subtitleRes),
                        selected = current == style,
                        onClick = { onSelect(style) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_done)) }
        },
    )
}

@Composable
internal fun NowPlayingMonetDialog(
    currentMode: com.lastwave.app.data.local.NowPlayingMonetMode,
    currentHex: String,
    onSelectMode: (com.lastwave.app.data.local.NowPlayingMonetMode) -> Unit,
    onSelectCustomHex: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(localizationContext.getString(com.lastwave.app.R.string.player_background_monet_dynamic_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                com.lastwave.app.data.local.NowPlayingMonetMode.entries.forEach { mode ->
                    SettingsRadioOption(
                        label = androidx.compose.ui.res.stringResource(mode.titleRes),
                        subtitle = androidx.compose.ui.res.stringResource(mode.subtitleRes),
                        selected = currentMode == mode,
                        onClick = { onSelectMode(mode) },
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    localizationContext.getString(com.lastwave.app.R.string.settings_monet_color_presets),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ACCENT_PRESETS.take(3).forEach { preset ->
                        ColorTile(
                            label = preset.name,
                            selected = currentMode == com.lastwave.app.data.local.NowPlayingMonetMode.CUSTOM &&
                                currentHex.equals(preset.hex, ignoreCase = true),
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectCustomHex(preset.hex) },
                        ) {
                            PaletteTilePreview(preset.hex)
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ACCENT_PRESETS.drop(3).forEach { preset ->
                        ColorTile(
                            label = preset.name,
                            selected = currentMode == com.lastwave.app.data.local.NowPlayingMonetMode.CUSTOM &&
                                currentHex.equals(preset.hex, ignoreCase = true),
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectCustomHex(preset.hex) },
                        ) {
                            PaletteTilePreview(preset.hex)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_done)) }
        },
    )
}

@Composable
internal fun NowPlayingDesignDialog(
    current: com.lastwave.app.data.local.NowPlayingDesign,
    onSelect: (com.lastwave.app.data.local.NowPlayingDesign) -> Unit,
    onDismiss: () -> Unit,
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.playback_button_style)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                com.lastwave.app.data.local.NowPlayingDesign.entries.forEach { design ->
                    SettingsRadioOption(
                        label = androidx.compose.ui.res.stringResource(design.titleRes),
                        subtitle = androidx.compose.ui.res.stringResource(design.subtitleRes),
                        selected = current == design,
                        onClick = { onSelect(design) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_done)) } },
    )
}
