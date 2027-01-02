package com.lastwave.app.ui.player

import com.lastwave.app.ui.theme.floatingBackdrop
import com.lastwave.app.ui.theme.floatingGlass
import com.lastwave.app.ui.theme.oledPanel
import androidx.compose.ui.graphics.Color
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lastwave.app.R

/**
 * Small modal popup for selecting a [LyricsStyle].
 * Tapping any row immediately applies the selection without triggering a second blurred sheet.
 */
@Composable
fun LyricsStyleDialog(
    currentStyle: LyricsStyle,
    onSelectStyle: (LyricsStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val textContext = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val source = floatingBackdrop()
        val panel = SkinCornerShape(28.dp)
        val scheme = MaterialTheme.colorScheme
        Surface(
            shape = panel,
            color = when {
                source != null -> Color.Transparent
                scheme.background == Color.Black -> scheme.oledPanel
                else -> scheme.surfaceContainerHigh
            },
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .padding(vertical = 16.dp).floatingGlass(panel, source),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = textContext.getString(R.string.common_lyrics_style),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = textContext.getString(R.string.common_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                LyricsStyle.entries.forEach { style ->
                    val selected = style == currentStyle
                    Surface(
                        onClick = { onSelectStyle(style) },
                        shape = SkinCornerShape(16.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = style.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
