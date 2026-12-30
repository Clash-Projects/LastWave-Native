package com.lastwave.app.ui.player

import com.lastwave.app.ui.common.roundedViewport
import com.lastwave.app.ui.theme.LiquidSlider
import com.lastwave.app.ui.theme.floatingBackdrop
import com.lastwave.app.ui.theme.floatingGlass
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Share
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun LyricsOptionsMenuDialog(
    onDismiss: () -> Unit,
    onOpenLyricsSource: (() -> Unit)?,
    canShareLyrics: Boolean,
    onShareLyrics: () -> Unit,
    lyricsFontScale: Float,
    onLyricsFontScaleChange: (Float) -> Unit,
    onLyricsFontScalePreview: (Float) -> Unit,
    displayMode: LyricsDisplayMode,
    translationAvailable: Boolean,
    onToggleTranslation: () -> Unit,
    onToggleRomanization: () -> Unit,
    lyricsOffsetMs: Long,
    onOpenLyricsOffset: (() -> Unit)?,
    lyricsStyle: LyricsStyle = LocalLyricsStyleState.current.style,
    onLyricsStyleChange: (LyricsStyle) -> Unit = LocalLyricsStyleState.current.onStyleChange ?: {},
    showStyle: Boolean = true,
) {
    val textContext = LocalContext.current

    val onOpenLyricsSource = onOpenLyricsSource?.let { hapticClick(action = it) }
    val onShareLyrics = hapticClick(action = onShareLyrics)
    val translateOn by LyricsTranslateMemory.state(LocalContext.current)
    val onToggleTranslation = hapticClick(
        if (translateOn) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
        onToggleTranslation,
    )
    val onToggleRomanization = hapticClick(
        if (displayMode.showsRomanization) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
        onToggleRomanization,
    )
    val onOpenLyricsOffset = onOpenLyricsOffset?.let { hapticClick(action = it) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val source = floatingBackdrop()
        Surface(
            shape = SkinCornerShape(28.dp),
            color = if (source == null) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .padding(vertical = 16.dp)
                .floatingGlass(SkinCornerShape(28.dp), source),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .roundedViewport(gutter = 20.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = textContext.getString(R.string.player_lyrics_options),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp),
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = textContext.getString(R.string.common_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Provider and Share sit side by side as one connected pair.
                val actions = listOfNotNull(
                    onOpenLyricsSource?.let { Triple(Icons.Rounded.Lyrics, textContext.getString(R.string.details_provider), it) },
                    if (canShareLyrics) Triple(Icons.Rounded.Share, textContext.getString(R.string.lyshare_title), onShareLyrics) else null,
                )
                if (actions.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        actions.forEachIndexed { index, (icon, label, action) ->
                            LyricsOptionsPill(
                                selected = false,
                                shape = connectedShape(index, actions.size),
                                onClick = {
                                    onDismiss()
                                    action()
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    label,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                        }
                    }
                }

                var localScale by remember(lyricsFontScale) { mutableFloatStateOf(lyricsFontScale) }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(textContext.getString(R.string.player_text_size), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "${(localScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 16.dp),
                        )
                        if (localScale != 1.0f) {
                            TextButton(
                                onClick = {
                                    localScale = 1.0f
                                    onLyricsFontScalePreview(1.0f)
                                    onLyricsFontScaleChange(1.0f)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(32.dp),
                            ) {
                                Text(textContext.getString(R.string.common_reset), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("A", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LiquidSlider(
                            value = localScale,
                            onValueChange = {
                                localScale = it
                                onLyricsFontScalePreview(it)
                            },
                            onValueChangeFinished = {
                                onLyricsFontScaleChange(localScale)
                            },
                            valueRange = 0.7f..1.5f,
                            modifier = Modifier.weight(1f),
                        )
                        Text("A", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    }
                }

                val alignment = LocalLyricsAlignment.current
                val onCenteredChange = alignment.onCenteredChange
                if (onCenteredChange != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(textContext.getString(R.string.player_alignment), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(false to textContext.getString(R.string.video_quality_auto), true to textContext.getString(R.string.player_center)).forEachIndexed { index, (centered, label) ->
                                val selected = alignment.centered == centered
                                LyricsOptionsPill(
                                    selected = selected,
                                    shape = connectedShape(index, 2),
                                    onClick = hapticClick { onCenteredChange(centered) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (selected) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(label, style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }

                var showStyleDialog by rememberSaveable { mutableStateOf(false) }

                if (showStyle) LyricsOptionsRow(
                    Icons.Rounded.Palette,
                    textContext.getString(R.string.common_lyrics_style),
                    onClick = { showStyleDialog = true },
                ) {
                    Text(
                        lyricsStyle.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForwardIos,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }

                if (showStyleDialog) {
                    LyricsStyleDialog(
                        currentStyle = lyricsStyle,
                        onSelectStyle = { selectedStyle ->
                            onLyricsStyleChange(selectedStyle)
                            showStyleDialog = false
                        },
                        onDismiss = { showStyleDialog = false },
                    )
                }

                if (translationAvailable) {
                    LyricsOptionsRow(Icons.Rounded.Translate, textContext.getString(R.string.ly_translate_cd), onToggleTranslation) {
                        com.lastwave.app.ui.theme.ThemedSwitch(
                            checked = translateOn,
                            onCheckedChange = { onToggleTranslation() },
                        )
                    }
                    LyricsOptionsRow(Icons.Rounded.Language, textContext.getString(R.string.ly_romanize_cd), onToggleRomanization) {
                        com.lastwave.app.ui.theme.ThemedSwitch(
                            checked = displayMode.showsRomanization,
                            onCheckedChange = { onToggleRomanization() },
                        )
                    }
                }

                if (onOpenLyricsOffset != null) {
                    LyricsOptionsRow(
                        Icons.Rounded.Timer,
                        textContext.getString(R.string.player_sync_offset),
                        onClick = {
                            onDismiss()
                            onOpenLyricsOffset()
                        },
                    ) {
                        Text(
                            "$lyricsOffsetMs ms",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }

                com.lastwave.app.ui.theme.ThemedButton(
                    onClick = onDismiss,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                ) {
                    Text(textContext.getString(R.string.common_done), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Outer corners fully round, inner corners tight: one connected button group. */
@Composable
@ReadOnlyComposable
private fun connectedShape(index: Int, count: Int): RoundedCornerShape {
    val outer = 24.dp
    val inner = 6.dp
    return SkinCornerShape(
        topStart = if (index == 0) outer else inner,
        bottomStart = if (index == 0) outer else inner,
        topEnd = if (index == count - 1) outer else inner,
        bottomEnd = if (index == count - 1) outer else inner,
    )
}

@Composable
private fun LyricsOptionsPill(
    selected: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.height(38.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
private fun LyricsOptionsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SkinCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
        )
        trailing()
    }
}
