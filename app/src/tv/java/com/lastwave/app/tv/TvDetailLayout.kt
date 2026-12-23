@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal data class TvPageAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/** An album, artist or playlist: its cover and Play stay on the left while the songs scroll on the right. */
@Composable
internal fun TvDetailLayout(
    title: String,
    subtitle: String?,
    artworkUrl: String?,
    onPlay: () -> Unit,
    actions: List<TvPageAction>,
    about: String? = null,
    round: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var hint by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    TvBackdrop(artworkUrl)
    Row(Modifier.fillMaxSize().tvPage(), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
        Column(Modifier.width(264.dp).fillMaxHeight().padding(bottom = 27.dp).focusRestorer().focusGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TvArtwork(artworkUrl, Modifier.size(208.dp), if (round) CircleShape else RoundedCornerShape(16.dp), sizePx = 640)
            Spacer(Modifier.height(4.dp))
            Text(title, style = type.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = type.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            TvButton("Play", onPlay, Modifier.fillMaxWidth(), Icons.Rounded.PlayArrow, selected = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEach { action ->
                    TvIconButton(
                        action.icon, action.label, action.onClick,
                        Modifier.onFocusChanged { if (it.isFocused) hint = action.label else if (hint == action.label) hint = null },
                        size = 44.dp, filled = true,
                    )
                }
            }
            if (!about.isNullOrBlank()) {
                TvAction(
                    "about", { reading = true }, Modifier.fillMaxWidth(), focusScale = 1f, shape = RoundedCornerShape(12.dp),
                    color = colors.background.copy(alpha = 0f), focusedColor = colors.surfaceContainerHighest, focusedContentColor = colors.onSurface,
                ) { Text(about, Modifier.padding(6.dp), style = type.labelSmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            hint?.let { Text(it, style = type.labelSmall, color = colors.onSurfaceVariant, maxLines = 1) }
        }
        LazyColumn(
            Modifier.weight(1f).focusRestorer(), verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp), content = content,
        )
    }
    if (reading && about != null) TvPlayerDialog(title, { reading = false }) {
        about.split("\n").filter(String::isNotBlank).forEach { part ->
            item {
                // Focusable paragraphs, so the arrow keys can scroll a long text.
                TvAction(part.take(40), {}, Modifier.fillMaxWidth(), focusScale = 1f, color = colors.surfaceContainer, focusedColor = colors.surfaceContainerHigh, focusedContentColor = colors.onSurface) {
                    Text(part, Modifier.padding(12.dp), style = type.bodyLarge)
                }
            }
        }
    }
}
