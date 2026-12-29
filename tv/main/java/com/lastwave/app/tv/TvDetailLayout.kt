@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.playback.PlayableTrack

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
    // The list starts 8 dp higher, which is the space around a song's cover, so both covers are level.
    Row(Modifier.fillMaxSize().padding(start = 100.dp, end = 40.dp, top = 19.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(Modifier.width(264.dp).fillMaxHeight().padding(top = 8.dp, bottom = 20.dp).focusRestorer().focusGroup()) {
            TvArtwork(artworkUrl, Modifier.size(200.dp), if (round) CircleShape else RoundedCornerShape(16.dp), sizePx = 640)
            Spacer(Modifier.height(14.dp))
            Text(title, style = type.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, Modifier.padding(top = 2.dp), style = type.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            TvButton("Play", onPlay, Modifier.padding(top = 14.dp).fillMaxWidth(), Icons.Rounded.PlayArrow, selected = true)
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                actions.forEach { action ->
                    TvIconButton(
                        action.icon, action.label, action.onClick,
                        Modifier.onFocusChanged { if (it.isFocused) hint = action.label else if (hint == action.label) hint = null },
                        size = 44.dp, filled = true,
                    )
                }
                // Beside the buttons, so naming the focused one moves nothing.
                hint?.let { Text(it, style = type.labelSmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            if (!about.isNullOrBlank()) {
                TvAction(
                    // The text lines up with the buttons; only its highlight reaches out.
                    "about", { reading = true }, Modifier.padding(top = 8.dp).weight(1f, fill = false).tvOutset(), focusScale = 1f, shape = RoundedCornerShape(12.dp),
                    color = Color.Transparent, focusedColor = colors.surfaceContainerHighest, focusedContentColor = colors.onSurface,
                ) { Text(about, Modifier.padding(8.dp), style = type.labelSmall, color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            }
        }
        LazyColumn(
            Modifier.weight(1f).focusRestorer(), verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 1.dp, bottom = 40.dp), content = content,
        )
    }
    if (reading && about != null) TvPlayerDialog(title, { reading = false }) {
        items(tvParagraphs(about)) { part ->
            // Focusable pieces, so the arrow keys can scroll a long text.
            TvAction(part.take(40), {}, Modifier.fillMaxWidth(), focusScale = 1f, color = Color.Transparent, focusedColor = colors.surfaceContainerHigh, focusedContentColor = colors.onSurface) {
                Text(part, Modifier.padding(12.dp), style = type.bodyLarge)
            }
        }
    }
}

/** A song of an album, artist or playlist: its number, the song, and its length. */
@Composable
internal fun TvDetailTrack(number: Int, track: PlayableTrack, onClick: () -> Unit, onHold: (() -> Unit)? = null, durationMs: Long? = track.durationMs) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$number", Modifier.widthIn(min = 28.dp), style = MaterialTheme.typography.bodySmall, color = quiet, textAlign = TextAlign.End, maxLines = 1)
        TvTrackRow(
            track.title, track.artist, track.artworkUrl, onClick, Modifier.weight(1f), track, onHold,
            trailing = if (durationMs == null || durationMs <= 0L) null else ({
                Text(tvTime(durationMs), Modifier.widthIn(min = 44.dp), style = MaterialTheme.typography.bodySmall, color = quiet, textAlign = TextAlign.End, maxLines = 1)
            }),
        )
    }
}

/** Cuts a long text into pieces short enough to be read one after another with the arrow keys. */
internal fun tvParagraphs(text: String, limit: Int = 300): List<String> = text.lines().map(String::trim).filter(String::isNotEmpty).flatMap { paragraph ->
    val pieces = mutableListOf<String>()
    var rest = paragraph
    while (rest.length > limit) {
        val cut = rest.lastIndexOf(". ", limit).takeIf { it > 0 } ?: rest.lastIndexOf(' ', limit).takeIf { it > 0 } ?: (limit - 1)
        pieces += rest.take(cut + 1).trim()
        rest = rest.drop(cut + 1).trim()
    }
    if (rest.isNotEmpty()) pieces += rest
    pieces
}
