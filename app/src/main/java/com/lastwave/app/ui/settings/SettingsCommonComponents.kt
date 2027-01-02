package com.lastwave.app.ui.settings

import com.lastwave.app.ui.theme.SwitchIntent
import com.lastwave.app.ui.theme.rememberSwitchIntent
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.lastwave.app.ui.theme.segmentSurface
import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.theme.iosPressScale
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import com.lastwave.app.ui.common.ExpressiveGroup
import com.lastwave.app.ui.skin.LocalSettingLock
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.material3.HorizontalDivider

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
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.RadioButton
import com.lastwave.app.ui.theme.ThemedSwitch as Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.semantics.Role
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


data class SettingDetailInfo(
    val title: String,
    val subtitle: String,
    val checked: Boolean? = null,
    val value: String? = null,
)

val LocalSettingDetailViewer = staticCompositionLocalOf<((SettingDetailInfo) -> Unit)?> { null }

// -- Expressive shape scale used only within this screen --
internal val CardOuterShape @Composable @ReadOnlyComposable get() = SkinCornerShape(22.dp)
internal val IconBadgeShape @Composable @ReadOnlyComposable get() = SkinCornerShape(14.dp)

internal typealias GroupPosition = com.lastwave.app.ui.common.GroupPosition

@Composable
@ReadOnlyComposable
internal fun groupShape(position: GroupPosition): Shape = com.lastwave.app.ui.common.groupShape(position)

@Composable
internal fun SettingsGroup(rowCount: Int, content: @Composable (index: Int, position: GroupPosition) -> Unit) {
    ExpressiveGroup(rowCount, gap = if (LocalIosTheme.current) 5.dp else 2.dp, content = content)
}

/** Small tap-scale used across the row-style cards on this screen for a
 *  softer, springier press response than the plain ripple alone gives. */
@Composable
internal fun rememberPressScale(interactionSource: MutableInteractionSource): State<Float> {
    if (LocalIosTheme.current) return iosPressScale(interactionSource, 0.985f)
    val pressed by interactionSource.collectIsPressedAsState()
    // Returned as State so callers read it inside graphicsLayer, not in composition.
    return animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )
}

@Composable
internal fun SectionLabel(text: String) {
    if (LocalIosTheme.current) {
        Text(
            text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 4.dp),
        )
        return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

// Settings-only filled variants from the same MIT Ionicons set as the outline symbols.
// Keep the original renderer for official marks, service artwork and line-only actions.
@androidx.annotation.DrawableRes
internal fun filledSettingsSymbol(name: String): Int? = when (name) {
    "Devices" -> R.drawable.ic_cupertino_settings_device
    "Group", "People" -> R.drawable.ic_cupertino_people
    "Computer" -> R.drawable.ic_cupertino_desktop
    "Extension" -> R.drawable.ic_cupertino_extension_puzzle
    "Hub" -> R.drawable.ic_cupertino_git_network
    "Storefront" -> R.drawable.ic_cupertino_storefront
    "Backup", "CloudUpload" -> R.drawable.ic_cupertino_cloud_upload
    "CloudDownload" -> R.drawable.ic_cupertino_cloud_download
    "GraphicEq" -> R.drawable.ic_cupertino_pulse
    "Info" -> R.drawable.ic_cupertino_information_circle
    "Bolt" -> R.drawable.ic_cupertino_flash
    "Apps" -> R.drawable.ic_cupertino_apps
    "ViewCarousel" -> R.drawable.ic_cupertino_layers
    "ViewQuilt" -> R.drawable.ic_cupertino_grid
    "Wallpaper" -> R.drawable.ic_cupertino_image
    "PhotoLibrary" -> R.drawable.ic_cupertino_images
    "LightMode" -> R.drawable.ic_cupertino_sunny
    "VisibilityOff" -> R.drawable.ic_cupertino_eye_off
    "Visibility" -> R.drawable.ic_cupertino_eye
    "Memory" -> R.drawable.ic_cupertino_hardware_chip
    "Storage" -> R.drawable.ic_cupertino_server
    "Mic" -> R.drawable.ic_cupertino_mic
    "VolumeUp" -> R.drawable.ic_cupertino_volume_high
    "VolumeDown" -> R.drawable.ic_cupertino_volume_low
    "VolumeOff" -> R.drawable.ic_cupertino_volume_mute
    "Article" -> R.drawable.ic_cupertino_document_text
    "Opacity" -> R.drawable.ic_cupertino_water
    "Gradient" -> R.drawable.ic_cupertino_partly_sunny
    "Send" -> R.drawable.ic_cupertino_paper_plane
    "Videocam" -> R.drawable.ic_cupertino_videocam
    "VideoLibrary" -> R.drawable.ic_cupertino_film
    "FolderOpen" -> R.drawable.ic_cupertino_folder_open
    "BarChart" -> R.drawable.ic_cupertino_bar_chart
    "SwitchAccount" -> R.drawable.ic_cupertino_people_circle
    "PlaylistAdd" -> R.drawable.ic_cupertino_add_circle
    "Downloading" -> R.drawable.ic_cupertino_arrow_down_circle
    "Album" -> R.drawable.ic_cupertino_disc
    "FilterTiltShift" -> R.drawable.ic_cupertino_aperture
    "HourglassEmpty" -> R.drawable.ic_cupertino_hourglass
    else -> null
}

@Composable
private fun SettingsSymbol(icon: ImageVector, modifier: Modifier, tint: Color) {
    val filled = filledSettingsSymbol(icon.name.substringAfterLast('.'))
    if (filled != null) Icon(painterResource(filled), null, modifier, tint)
    else Icon(icon, null, modifier, tint)
}

@Composable
internal fun IconBadge(icon: ImageVector, container: Color, tint: Color, modifier: Modifier = Modifier) {
    if (LocalIosTheme.current) {
        SettingsSymbol(icon, modifier.size(24.dp), MaterialTheme.colorScheme.primary)
        return
    }
    Box(
        modifier
            .size(46.dp)
            .clip(IconBadgeShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun IconBadge(painter: Painter, container: Color, tint: Color, modifier: Modifier = Modifier) {
    if (LocalIosTheme.current) {
        Icon(painter, null, modifier.size(24.dp), MaterialTheme.colorScheme.primary)
        return
    }
    Box(
        modifier
            .size(46.dp)
            .clip(IconBadgeShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painter, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun lastWaveSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    checkedBorderColor = MaterialTheme.colorScheme.primary,
    uncheckedThumbColor = MaterialTheme.colorScheme.outline,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    uncheckedBorderColor = MaterialTheme.colorScheme.outline,
    disabledCheckedThumbColor = MaterialTheme.colorScheme.surface,
    disabledCheckedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    disabledUncheckedThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    disabledUncheckedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
)

@Composable
internal fun lastWaveSliderColors(): SliderColors = SliderDefaults.colors(
    thumbColor = MaterialTheme.colorScheme.primary,
    activeTrackColor = MaterialTheme.colorScheme.primary,
    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    activeTickColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f),
    inactiveTickColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
)

@Composable
internal fun SettingsToggleCard(
    painter: Painter,
    iconContainer: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    position: GroupPosition = GroupPosition.SINGLE,
    enabled: Boolean = true,
    isHighlighted: Boolean = false,
) {
    val lock = LocalSettingLock.current
    @Suppress("NAME_SHADOWING")
    val enabled = enabled && lock == null
    @Suppress("NAME_SHADOWING")
    val subtitle = lock ?: subtitle
    if (LocalIosTheme.current) {
        IosPreferenceRow(
            title, subtitle, position, enabled, isHighlighted, checked = checked,
            onToggle = onCheckedChange,
            leading = { tint -> Icon(painter, null, Modifier.size(24.dp), tint) },
        )
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val scale by rememberPressScale(interactionSource)
    val shape = groupShape(position)
    val haptic = LocalHapticFeedback.current
    val detailViewer = LocalSettingDetailViewer.current
    @Suppress("NAME_SHADOWING")
    val onCheckedChange: (Boolean) -> Unit = { value ->
        haptic.performHapticFeedback(if (value) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        onCheckedChange(value)
    }

    SkinCard(
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (isHighlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = if (enabled) scale else 1f
                scaleX = s
                scaleY = s
            }
            .settingHighlightGlow(isHighlighted = isHighlighted, shape = shape)
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                onClick = { onCheckedChange(!checked) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    detailViewer?.invoke(SettingDetailInfo(title, subtitle, checked))
                },
            ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                painter = painter,
                container = if (enabled) iconContainer else iconContainer.copy(alpha = 0.5f),
                tint = if (enabled) iconTint else iconTint.copy(alpha = 0.45f),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = if (enabled) onCheckedChange else null,
                colors = lastWaveSwitchColors(),
                thumbContent = {
                    Icon(
                        imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
            )
        }
    }
}

@Composable
internal fun SettingsToggleCard(
    icon: ImageVector,
    iconContainer: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    position: GroupPosition = GroupPosition.SINGLE,
    enabled: Boolean = true,
    isHighlighted: Boolean = false,
    detailDescription: String? = null,
) {
    val lock = LocalSettingLock.current
    @Suppress("NAME_SHADOWING")
    val enabled = enabled && lock == null
    @Suppress("NAME_SHADOWING")
    val subtitle = lock ?: subtitle
    if (LocalIosTheme.current) {
        IosPreferenceRow(
            title, subtitle, position, enabled, isHighlighted, checked = checked,
            onToggle = onCheckedChange, detailDescription = detailDescription,
            leading = { tint -> SettingsSymbol(icon, Modifier.size(24.dp), tint) },
        )
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val scale by rememberPressScale(interactionSource)
    val shape = groupShape(position)
    val haptic = LocalHapticFeedback.current
    val detailViewer = LocalSettingDetailViewer.current
    @Suppress("NAME_SHADOWING")
    val onCheckedChange: (Boolean) -> Unit = { value ->
        haptic.performHapticFeedback(if (value) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        onCheckedChange(value)
    }

    SkinCard(
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (isHighlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = if (enabled) scale else 1f
                scaleX = s
                scaleY = s
            }
            .settingHighlightGlow(isHighlighted = isHighlighted, shape = shape)
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                onClick = { onCheckedChange(!checked) },
                onLongClickLabel = if (detailDescription != null) stringResource(R.string.reporting_details) else null,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    detailViewer?.invoke(SettingDetailInfo(title, detailDescription ?: subtitle, checked))
                },
            ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                icon = icon,
                container = if (enabled) iconContainer else iconContainer.copy(alpha = 0.5f),
                tint = if (enabled) iconTint else iconTint.copy(alpha = 0.45f),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = if (enabled) onCheckedChange else null,
                colors = lastWaveSwitchColors(),
                thumbContent = {
                    Icon(
                        imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
            )
        }
    }
}

@Composable
internal fun SettingsActionCard(
    icon: ImageVector,
    iconContainer: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    danger: Boolean = false,
    onClick: () -> Unit,
    position: GroupPosition = GroupPosition.SINGLE,
    isHighlighted: Boolean = false,
    detailDescription: String? = null,
    progress: com.lastwave.app.data.playlist.MatchProgress? = null,
) {
    val lock = LocalSettingLock.current
    val enabled = lock == null
    @Suppress("NAME_SHADOWING")
    val subtitle = lock ?: subtitle
    if (LocalIosTheme.current) {
        IosPreferenceRow(
            title, subtitle, position, enabled, isHighlighted, danger = danger, onClick = onClick,
            detailDescription = detailDescription, progress = progress,
            leading = { tint -> SettingsSymbol(icon, Modifier.size(24.dp), tint) },
        )
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val scale by rememberPressScale(interactionSource)
    val titleColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val shape = groupShape(position)

    val haptic = LocalHapticFeedback.current
    val detailViewer = LocalSettingDetailViewer.current
    val showDetails: (() -> Unit)? = if (detailDescription != null && detailViewer != null) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            detailViewer(SettingDetailInfo(title, detailDescription, value = subtitle))
        }
    } else null

    SkinCard(
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (isHighlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .settingHighlightGlow(isHighlighted = isHighlighted, shape = shape)
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
                onLongClick = showDetails,
            ),
    ) {
        Row(
            Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                icon = icon,
                container = if (danger) MaterialTheme.colorScheme.errorContainer else iconContainer,
                tint = if (danger) MaterialTheme.colorScheme.onErrorContainer else iconTint,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = titleColor, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                progress?.let { ImportProgressBar(it, Modifier.padding(top = 6.dp)) }
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// Rapleify's PreferenceRow with LastWave's locks, search highlight, long press details and import progress.
@Composable
private fun IosPreferenceRow(
    title: String,
    subtitle: String,
    position: GroupPosition,
    enabled: Boolean,
    highlighted: Boolean,
    checked: Boolean? = null,
    onToggle: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    danger: Boolean = false,
    detailDescription: String? = null,
    progress: com.lastwave.app.data.playlist.MatchProgress? = null,
    leading: @Composable (Color) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by iosPressScale(source, 0.985f)
    val colors = MaterialTheme.colorScheme
    val shape = groupShape(position)
    val background by animateColorAsState(
        when {
            highlighted -> colors.primaryContainer
            pressed -> colors.surfaceContainerHigh
            else -> colors.segmentSurface
        },
        label = "switchRow",
    )
    val ink by animateColorAsState(
        when {
            danger -> colors.error
            highlighted -> colors.primary
            checked == false -> colors.onSurfaceVariant
            else -> colors.onSurface
        },
        label = "preferenceIcon",
    )
    val haptic = LocalHapticFeedback.current
    val details = LocalSettingDetailViewer.current
    val intent = rememberSwitchIntent(checked == true, enabled)
    val commit: (Boolean) -> Unit = { next ->
        if (enabled && checked != null && intent.value(checked) != next) {
            intent.request = SwitchIntent.Request(next, checked)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle?.invoke(next)
        }
    }
    SkinCard(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = background),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.58f
            }
            .settingHighlightGlow(isHighlighted = highlighted, shape = shape)
            .clip(shape)
            .then(if (checked != null) Modifier.semantics { toggleableState = ToggleableState(intent.value(checked)) } else Modifier)
            .combinedClickable(
                enabled = enabled,
                interactionSource = source,
                indication = null,
                role = if (checked != null) Role.Switch else Role.Button,
                onClick = {
                    if (checked != null) commit(!intent.value(checked)) else {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick?.invoke()
                    }
                },
                onLongClickLabel = if (checked != null && detailDescription != null) stringResource(R.string.reporting_details) else null,
                onLongClick = if (details == null) null else ({
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (checked != null) details(SettingDetailInfo(title, detailDescription ?: subtitle, checked))
                    else details(SettingDetailInfo(title, detailDescription.orEmpty(), value = subtitle))
                }),
            ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading(ink)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, color = if (danger) colors.error else colors.onSurface)
                Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                progress?.let { ImportProgressBar(it, Modifier.padding(top = 6.dp)) }
            }
            if (checked != null) {
                // The thumb owns holds and drags. Keep one accessible switch
                // on the row and reserve long-press details for its label.
                Switch(checked, commit, modifier = Modifier.clearAndSetSemantics { }, enabled = enabled,
                    rowIntent = intent)
            } else {
                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(17.dp), colors.onSurfaceVariant)
            }
        }
    }
}
